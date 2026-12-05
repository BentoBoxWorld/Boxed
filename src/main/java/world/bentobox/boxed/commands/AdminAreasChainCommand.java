package world.bentobox.boxed.commands;

import java.io.File;
import java.io.IOException;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

import org.bukkit.configuration.file.YamlConfiguration;

import world.bentobox.bentobox.api.commands.CompositeCommand;
import world.bentobox.bentobox.api.localization.TextVariables;
import world.bentobox.bentobox.api.user.User;
import world.bentobox.bentobox.util.Util;
import world.bentobox.boxed.Boxed;
import world.bentobox.boxed.areas.Area;
import world.bentobox.boxed.areas.AreaManager;

/**
 * Puts areas in a chain: a player has to grow a box in one area to a size before a box can
 * be made in the next. It takes effect at once and is written to areas.yml.
 *
 * @author tastybento
 */
public class AdminAreasChainCommand extends CompositeCommand {

    private static final String PREFIX = "boxed.commands.boxadmin.areas.chain.";
    private static final String NONE = "none";
    private static final String AREAS = "areas.";
    private static final String AREA = "[area]";

    /**
     * @param parent the areas command
     */
    public AdminAreasChainCommand(CompositeCommand parent) {
        super(parent, "chain");
    }

    @Override
    public void setup() {
        this.setPermission("admin.areas.chain");
        this.setOnlyPlayer(false);
        this.setParametersHelp(PREFIX + "parameters");
        this.setDescription(PREFIX + "description");
    }

    @Override
    public boolean execute(User user, String label, List<String> args) {
        AreaManager areas = this.<Boxed>getAddon().getAreas();
        if (args.isEmpty()) {
            return list(user, areas);
        }
        List<String> words = args.stream().map(a -> a.toLowerCase(Locale.ENGLISH)).toList();
        Area area = areas.getArea(words.get(0));
        if (area == null) {
            user.sendMessage("boxed.commands.boxadmin.areas.unknown-area");
            return false;
        }
        if (words.size() == 2 && NONE.equals(words.get(1))) {
            return save(user, area.withRequires(null), null, PREFIX + "free", area.id(), "", 0);
        }
        if (words.size() != 3 || !Util.isInteger(words.get(2), true) || Integer.parseInt(words.get(2)) < 0) {
            this.showHelp(this, user);
            return false;
        }
        Area first = areas.getArea(words.get(1));
        if (first == null) {
            user.sendMessage("boxed.commands.boxadmin.areas.unknown-area");
            return false;
        }
        if (comesAfter(areas, first, area)) {
            user.sendMessage(PREFIX + "loop", TextVariables.NAME, area.id(), AREA, first.id());
            return false;
        }
        int size = Integer.parseInt(words.get(2));
        return save(user, area.withRequires(first.id()), first.withUnlockSize(size), PREFIX + "set", area.id(),
                first.id(), size);
    }

    /**
     * @return true if an area is the other one, or can only be reached through it
     */
    private static boolean comesAfter(AreaManager areas, Area area, Area other) {
        Set<String> seen = new HashSet<>();
        Area at = area;
        while (at != null && seen.add(at.id())) {
            if (at.id().equals(other.id())) {
                return true;
            }
            at = areas.getArea(at.requires());
        }
        return false;
    }

    private boolean list(User user, AreaManager areas) {
        user.sendMessage(PREFIX + "header");
        for (Area area : areas.getAreas()) {
            Area first = areas.getArea(area.requires());
            if (first == null) {
                user.sendMessage(PREFIX + "entry-free", TextVariables.NAME, area.id());
            } else {
                user.sendMessage(PREFIX + "entry", TextVariables.NAME, area.id(), AREA, first.id(),
                        TextVariables.NUMBER, String.valueOf(first.unlockSize()));
            }
        }
        user.sendMessage(PREFIX + "how", TextVariables.LABEL, getTopLabel());
        return true;
    }

    /**
     * Writes the rule to areas.yml and then puts it to use.
     * @param next the area that is unlocked, as it should be
     * @param first the area that unlocks it, as it should be, or null if there is none
     */
    private boolean save(User user, Area next, Area first, String message, String name, String firstName, int size) {
        File file = new File(getAddon().getDataFolder(), "areas.yml");
        YamlConfiguration config = YamlConfiguration.loadConfiguration(file);
        config.set(AREAS + next.id() + ".requires", next.requires());
        if (first != null) {
            config.set(AREAS + first.id() + ".unlocks-next-at", first.unlockSize());
        }
        try {
            config.save(file);
        } catch (IOException e) {
            getAddon().logError("Could not write areas.yml: " + e.getMessage());
            user.sendMessage(PREFIX + "failed");
            return false;
        }
        AreaManager areas = this.<Boxed>getAddon().getAreas();
        areas.replace(next);
        if (first != null) {
            areas.replace(first);
        }
        user.sendMessage(message, TextVariables.NAME, name, AREA, firstName, TextVariables.NUMBER,
                String.valueOf(size));
        return true;
    }

    @Override
    public Optional<List<String>> tabComplete(User user, String alias, List<String> args) {
        int parameter = AdminAreasCommand.parameter(this, args);
        String last = args.isEmpty() ? "" : args.get(args.size() - 1);
        List<String> names = new java.util.ArrayList<>(
                this.<Boxed>getAddon().getAreas().getAreas().stream().map(Area::id).toList());
        if (parameter == 1) {
            return Optional.of(Util.tabLimit(names, last));
        }
        if (parameter == 2) {
            names.add(NONE);
            return Optional.of(Util.tabLimit(names, last));
        }
        return Optional.empty();
    }
}
