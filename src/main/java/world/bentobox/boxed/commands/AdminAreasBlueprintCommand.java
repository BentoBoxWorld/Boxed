package world.bentobox.boxed.commands;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

import org.bukkit.World.Environment;

import world.bentobox.bentobox.api.commands.CompositeCommand;
import world.bentobox.bentobox.api.localization.TextVariables;
import world.bentobox.bentobox.api.user.User;
import world.bentobox.bentobox.blueprints.Blueprint;
import world.bentobox.bentobox.util.Util;
import world.bentobox.boxed.Boxed;
import world.bentobox.boxed.areas.BoxHeight;
import world.bentobox.boxed.workshop.Workshop;
import world.bentobox.boxed.workshop.WorkshopManager;

/**
 * Chooses the blueprint that new boxes of the area being worked on are given, and shows a
 * player what it looks like where a box would get it. The choice goes into the area's
 * blueprint bundle when the area is saved.
 *
 * @author tastybento
 */
public class AdminAreasBlueprintCommand extends CompositeCommand {

    private static final String PREFIX = "boxed.commands.boxadmin.areas.blueprint.";
    private static final String SHOW = "show";
    private static final String USUAL = "default";

    /**
     * @param parent the areas command
     */
    public AdminAreasBlueprintCommand(CompositeCommand parent) {
        super(parent, "blueprint", "bp");
    }

    @Override
    public void setup() {
        this.setPermission("admin.areas.blueprint");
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
        Environment env = environment(user, manager);
        if (env == Environment.THE_END) {
            user.sendMessage(PREFIX + "end");
            return false;
        }
        if (args.size() > 1) {
            this.showHelp(this, user);
            return false;
        }
        if (args.isEmpty()) {
            return list(user, manager, env);
        }
        String word = args.get(0).toLowerCase(Locale.ENGLISH);
        if (SHOW.equals(word)) {
            return show(user, manager);
        }
        if (USUAL.equals(word)) {
            manager.setBlueprint(env, null);
            user.sendMessage(PREFIX + "usual", TextVariables.NAME, String.valueOf(manager.getBlueprintName(env)));
            show(user, manager);
            return true;
        }
        Blueprint bp = new BoxHeight(getAddon()).getBlueprint(word);
        if (bp == null) {
            user.sendMessage(PREFIX + "unknown", TextVariables.NAME, word, TextVariables.DESCRIPTION,
                    String.join(", ", names()));
            return false;
        }
        manager.setBlueprint(env, word);
        user.sendMessage(PREFIX + (env == Environment.NETHER ? "chosen-nether" : "chosen"), TextVariables.NAME, word,
                TextVariables.LABEL, getTopLabel());
        if (env == Environment.NORMAL && BoxHeight.getSpawnSign(bp) == null) {
            // Without the sign, a box cannot be set on the ground
            user.sendMessage(PREFIX + "no-sign");
        }
        show(user, manager);
        return true;
    }

    private boolean list(User user, WorkshopManager manager, Environment env) {
        String current = manager.getBlueprintName(env);
        if (user.isPlayer()) {
            WorkshopDialogs.showBlueprints(getPlugin(), user, names(), current, env,
                    name -> execute(user, getLabel(), List.of(name)));
            return true;
        }
        user.sendMessage(PREFIX + "current", TextVariables.NAME, String.valueOf(current));
        user.sendMessage(PREFIX + "list", TextVariables.DESCRIPTION, String.join(", ", names()));
        return true;
    }

    /**
     * Shows a player in the workshop the blueprint where a box would get it.
     */
    private boolean show(User user, WorkshopManager manager) {
        if (!user.isPlayer() || !manager.isWorkshopWorld(user.getWorld())) {
            return false;
        }
        int blocks = manager.showBlueprint(user.getPlayer());
        user.sendMessage(PREFIX + (blocks < 0 ? "nothing-to-show" : "shown"), TextVariables.NUMBER,
                String.valueOf(blocks), TextVariables.LABEL, getTopLabel());
        return blocks >= 0;
    }

    private List<String> names() {
        return this.<Boxed>getAddon().getPlugin().getBlueprintsManager().getBlueprints(getAddon()).keySet().stream()
                .sorted().toList();
    }

    private static Environment environment(User user, WorkshopManager manager) {
        return user.isPlayer() && manager.isWorkshopWorld(user.getWorld()) ? user.getWorld().getEnvironment()
                : Environment.NORMAL;
    }

    @Override
    public Optional<List<String>> tabComplete(User user, String alias, List<String> args) {
        if (AdminAreasCommand.parameter(this, args) != 1) {
            return Optional.empty();
        }
        List<String> words = new ArrayList<>(names());
        words.add(SHOW);
        words.add(USUAL);
        return Optional.of(Util.tabLimit(words, args.isEmpty() ? "" : args.get(args.size() - 1)));
    }
}
