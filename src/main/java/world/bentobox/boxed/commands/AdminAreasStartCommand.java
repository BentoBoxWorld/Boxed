package world.bentobox.boxed.commands;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

import org.bukkit.Registry;
import org.bukkit.World.Environment;

import world.bentobox.bentobox.api.commands.CompositeCommand;
import world.bentobox.bentobox.api.localization.TextVariables;
import world.bentobox.bentobox.api.user.User;
import world.bentobox.bentobox.util.Util;
import world.bentobox.boxed.Boxed;
import world.bentobox.boxed.workshop.StarterMaker;
import world.bentobox.boxed.workshop.Workshop;
import world.bentobox.boxed.workshop.WorkshopManager;

/**
 * Sets where a new box of the area being worked on starts: the place the admin stands. A
 * box need not start in the middle of its land. With it comes a simple starter, made on the
 * spot: the player appears where the admin stood, facing the same way, with a chest in
 * front of them if wanted.
 *
 * @author tastybento
 */
public class AdminAreasStartCommand extends CompositeCommand {

    private static final String PREFIX = "boxed.commands.boxadmin.areas.start.";
    private static final String HERE = "here";
    private static final String ONLY = "only";
    private static final String CLEAR = "clear";
    private static final String SHOW = "show";
    private static final String NO_CHEST = "nochest";
    private static final String NO_FILL = "nofill";
    private static final String KIT = "kit";
    private static final String NONE = "none";
    /**
     * A chest has 27 places
     */
    private static final int MOST = 27;

    /**
     * @param parent the areas command
     */
    public AdminAreasStartCommand(CompositeCommand parent) {
        super(parent, "start");
    }

    @Override
    public void setup() {
        this.setPermission("admin.areas.start");
        this.setOnlyPlayer(false);
        this.setParametersHelp(PREFIX + "parameters");
        this.setDescription(PREFIX + "description");
    }

    @Override
    public boolean execute(User user, String label, List<String> args) {
        WorkshopManager manager = this.<Boxed>getAddon().getWorkshop();
        Optional<Workshop> workshop = manager.get();
        if (workshop.isEmpty()) {
            user.sendMessage("boxed.commands.boxadmin.areas.edit.none", TextVariables.LABEL, getTopLabel());
            return false;
        }
        boolean inside = user.isPlayer() && manager.isWorkshopWorld(user.getWorld());
        Environment env = inside ? user.getWorld().getEnvironment() : Environment.NORMAL;
        if (args.isEmpty()) {
            status(user, manager, workshop.get(), env, inside);
            return true;
        }
        List<String> words = args.stream().map(a -> a.toLowerCase(Locale.ENGLISH)).toList();
        String action = words.get(0);
        if (CLEAR.equals(action) && words.size() == 1) {
            manager.clearStart(env);
            user.sendMessage(PREFIX + "cleared");
            return true;
        }
        if (KIT.equals(action)) {
            return kit(user, manager, workshop.get(), env, words.subList(1, words.size()));
        }
        if (!inside) {
            user.sendMessage(PREFIX + "not-here");
            return false;
        }
        return act(user, manager, words);
    }

    /**
     * Shows where boxes start: the dialog for a player in the workshop, a line for anyone else.
     */
    private void status(User user, WorkshopManager manager, Workshop workshop, Environment env, boolean inside) {
        if (inside) {
            WorkshopDialogs.showStart(getPlugin(), user, describe(user, workshop, env),
                    (chest, fill) -> make(user, manager, true, chest, fill),
                    () -> make(user, manager, false, false, false), () -> execute(user, getLabel(), List.of(CLEAR)));
        } else {
            user.sendMessage(PREFIX + "status", TextVariables.DESCRIPTION, describe(user, workshop, env));
        }
    }

    /**
     * Does what a player in the workshop asked for.
     */
    private boolean act(User user, WorkshopManager manager, List<String> words) {
        String action = words.get(0);
        if (SHOW.equals(action) && words.size() == 1) {
            return show(user, manager);
        }
        if (ONLY.equals(action) && words.size() == 1) {
            return make(user, manager, false, false, false);
        }
        List<String> options = words.subList(1, words.size());
        if (!HERE.equals(action) || !List.of(NO_CHEST, NO_FILL).containsAll(options)) {
            this.showHelp(this, user);
            return false;
        }
        return make(user, manager, true, !options.contains(NO_CHEST), !options.contains(NO_FILL));
    }

    private boolean make(User user, WorkshopManager manager, boolean simple, boolean chest, boolean fill) {
        Workshop.Starter starter = manager.makeStart(user.getPlayer(), simple, chest, fill);
        if (starter == null) {
            user.sendMessage(PREFIX + "outside");
            return false;
        }
        String key = "made-only";
        if (simple) {
            key = starter.chest() ? "made-chest" : "made";
        }
        user.sendMessage(PREFIX + key, TextVariables.XYZ, starter.x() + "," + starter.y() + "," + starter.z(),
                TextVariables.DESCRIPTION, kitText(user, starter),
                TextVariables.LABEL, getTopLabel());
        AdminAreasCommand.sendOreAdded(user, manager.addStartOre());
        show(user, manager);
        return true;
    }

    /**
     * Shows or sets what is in the chest of the starter made on the spot.
     */
    private boolean kit(User user, WorkshopManager manager, Workshop workshop, Environment env, List<String> entries) {
        Workshop.Starter starter = workshop.getStarter(env);
        if (starter == null || !starter.simple() || !starter.chest()) {
            user.sendMessage(PREFIX + "kit-no-chest", TextVariables.LABEL, getTopLabel());
            return false;
        }
        if (entries.isEmpty()) {
            user.sendMessage(PREFIX + "kit", TextVariables.DESCRIPTION, kitText(user, starter), TextVariables.LABEL,
                    getTopLabel());
            return true;
        }
        List<String> kit = entries.equals(List.of(NONE)) ? List.of() : entries;
        Optional<String> bad = kit.stream().filter(entry -> !StarterMaker.isKitEntry(entry)).findFirst();
        if (bad.isPresent() || kit.size() > MOST) {
            user.sendMessage(PREFIX + (bad.isPresent() ? "kit-unknown" : "kit-too-many"), TextVariables.NAME,
                    bad.orElse(""), TextVariables.NUMBER, String.valueOf(MOST));
            return false;
        }
        user.sendMessage(PREFIX + "kit-set", TextVariables.DESCRIPTION, kitText(user, manager.setKit(env, kit)));
        return true;
    }

    private String kitText(User user, Workshop.Starter starter) {
        return starter.kit().isEmpty() ? user.getTranslation(PREFIX + "empty") : String.join(", ", starter.kit());
    }

    private boolean show(User user, WorkshopManager manager) {
        int blocks = manager.showBlueprint(user.getPlayer());
        if (blocks >= 0) {
            user.sendMessage(PREFIX + "shown");
        }
        return blocks >= 0;
    }

    /**
     * @return where boxes start in a dimension, in words
     */
    private String describe(User user, Workshop workshop, Environment env) {
        Workshop.Starter starter = workshop.getStarter(env);
        if (starter == null) {
            return user.getTranslation(PREFIX + "in-the-middle");
        }
        return user.getTranslation(PREFIX + (starter.simple() ? "at-simple" : "at-blueprint"), TextVariables.XYZ,
                starter.x() + "," + starter.y() + "," + starter.z());
    }

    @Override
    public Optional<List<String>> tabComplete(User user, String alias, List<String> args) {
        int parameter = AdminAreasCommand.parameter(this, args);
        String last = args.isEmpty() ? "" : args.get(args.size() - 1);
        if (parameter == 1) {
            return Optional.of(Util.tabLimit(List.of(HERE, ONLY, SHOW, CLEAR, KIT), last));
        }
        if (KIT.equalsIgnoreCase(args.get(args.size() - parameter))) {
            List<String> names = new ArrayList<>(List.of(StarterMaker.BOOK, NONE));
            Registry.MATERIAL.stream().filter(m -> m.isItem() && !m.isAir()).map(m -> m.getKey().getKey())
                    .forEach(names::add);
            return Optional.of(Util.tabLimit(names, last));
        }
        if (HERE.equalsIgnoreCase(args.get(args.size() - parameter))) {
            return Optional.of(Util.tabLimit(List.of(NO_CHEST, NO_FILL), last));
        }
        return Optional.empty();
    }
}
