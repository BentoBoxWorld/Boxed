package world.bentobox.boxed.commands;

import java.io.File;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

import org.bukkit.configuration.file.YamlConfiguration;

import world.bentobox.boxed.reach.Requirements;
import world.bentobox.boxed.workshop.AutoPlacer;
import world.bentobox.boxed.workshop.StructureCatalogue;
import world.bentobox.boxed.workshop.StructureCatalogue.Importance;
import world.bentobox.boxed.workshop.StructureCatalogue.Rating;
import java.util.List;
import java.util.Optional;
import java.util.stream.IntStream;

import org.bukkit.World.Environment;

import world.bentobox.bentobox.api.commands.CompositeCommand;
import world.bentobox.bentobox.api.localization.TextVariables;
import world.bentobox.bentobox.api.user.User;
import world.bentobox.bentobox.util.Util;
import world.bentobox.boxed.Boxed;
import world.bentobox.boxed.workshop.PlacedStructure;
import world.bentobox.boxed.workshop.WholeStructure;
import world.bentobox.boxed.workshop.WorkshopManager;

/**
 * Lists the structures placed on the land of the area being worked on, and takes them away.
 * They are placed with the place command.
 *
 * @author tastybento
 */
public class AdminAreasStructuresCommand extends CompositeCommand {

    private static final String PREFIX = "boxed.commands.boxadmin.areas.structures.";
    private static final String REMOVE = "remove";
    private static final int LOOK_DISTANCE = 120;
    private static final String BIOMES = "biomes";
    private static final String AUTO = "auto";
    private static final String PLACES_FILE = "structure-places.yml";
    private static final String REQUIREMENTS_FILE = "requirements.yml";
    private static final String GROUP = "[group]";
    private AutoPlacer placer;
    private StructureCatalogue catalogue;

    /**
     * @param parent the areas command
     */
    public AdminAreasStructuresCommand(CompositeCommand parent) {
        super(parent, "structures", "structure");
    }

    @Override
    public void setup() {
        this.setPermission("admin.areas.structures");
        this.setOnlyPlayer(false);
        this.setParametersHelp(PREFIX + "parameters");
        this.setDescription(PREFIX + "description");
    }

    @Override
    public boolean execute(User user, String label, List<String> args) {
        WorkshopManager manager = this.<Boxed>getAddon().getWorkshop();
        if (manager.get().isEmpty()) {
            user.sendMessage("boxed.commands.boxadmin.areas.edit.none", TextVariables.LABEL, getTopLabel());
            return false;
        }
        Environment env = environment(user, manager);
        List<PlacedStructure> list = manager.getStructures(env);
        List<WholeStructure> wholes = manager.getWholeStructures(env);
        if (args.isEmpty()) {
            list(user, list, wholes);
            return true;
        }
        if (AUTO.equalsIgnoreCase(args.get(0))) {
            return auto(user, manager, args.subList(1, args.size()));
        }
        int number = numberOf(user, manager, env, args, list.size() + wholes.size());
        if (number <= 0) {
            return false;
        }
        if (manager.isBusy() || manager.getWorld(env) == null) {
            user.sendMessage("boxed.commands.boxadmin.areas.biome.busy");
            return false;
        }
        user.sendMessage(PREFIX + "removing", TextVariables.NUMBER, String.valueOf(number));
        // Whole structures are numbered after the single ones
        (number <= list.size() ? manager.removeStructure(env, number - 1)
                : manager.removeWhole(env, number - 1 - list.size())).whenComplete((changed, error) -> {
            if (error != null) {
                getAddon().logError("Could not make the land again: " + error);
                user.sendMessage("boxed.commands.boxadmin.areas.edit.failed");
            } else {
                user.sendMessage(PREFIX + "removed");
            }
        });
        return true;
    }

    /**
     * Works out which structure is to be taken away, and says so if there is none.
     * @param count how many structures are listed
     * @return its number in the list, or 0 if nothing can be taken away
     */
    private int numberOf(User user, WorkshopManager manager, Environment env, List<String> args, int count) {
        boolean remove = REMOVE.equalsIgnoreCase(args.get(0));
        if (remove && args.size() == 1 && user.isPlayer() && manager.isWorkshopWorld(user.getWorld())) {
            int number = lookedAt(user, manager, env);
            if (number == 0) {
                user.sendMessage(PREFIX + "not-looking");
            }
            return number;
        }
        if (!remove || args.size() != 2 || !Util.isInteger(args.get(1), true)) {
            this.showHelp(this, user);
            return 0;
        }
        int number = Integer.parseInt(args.get(1));
        if (number < 1 || number > count) {
            user.sendMessage(PREFIX + "no-structure");
            return 0;
        }
        return number;
    }

    /**
     * Finds the structure a player means without a number: the one they are looking at, or
     * else the one they are standing in.
     * @return its number in the list, or 0 if there is none
     */
    private int lookedAt(User user, WorkshopManager manager, Environment env) {
        org.bukkit.block.Block target = user.getPlayer().getTargetBlockExact(LOOK_DISTANCE);
        int number = target == null ? 0 : manager.getStructureAt(env, target.getX(), target.getY(), target.getZ());
        if (number == 0) {
            org.bukkit.Location at = user.getLocation();
            number = manager.getStructureAt(env, at.getBlockX(), at.getBlockY(), at.getBlockZ());
        }
        return number;
    }

    /**
     * Places structures by itself. With nothing after it, a player gets a dialog to choose
     * from and the console gets the list of what there is.
     */
    private boolean auto(User user, WorkshopManager manager, List<String> args) {
        if (placer == null) {
            catalogue = new StructureCatalogue(load(PLACES_FILE));
            placer = new AutoPlacer(getAddon(), manager, catalogue);
        }
        Map<String, Rating> ratings = ratings();
        if (args.isEmpty()) {
            if (user.isPlayer()) {
                // A player in the workshop is offered what belongs in the dimension they are in
                Environment here = manager.isWorkshopWorld(user.getWorld()) ? user.getWorld().getEnvironment() : null;
                WorkshopDialogs.showAuto(getPlugin(), user, offers(ratings, here), here,
                        (wanted, fill) -> run(user, manager, wanted, ratings, Boolean.TRUE.equals(fill)));
            } else {
                offers(ratings, null).forEach(o -> user.sendMessage(PREFIX + "auto.entry", GROUP, o.group(), "[importance]",
                        user.getTranslation(PREFIX + "auto." + o.rating().importance().name().toLowerCase(Locale.ENGLISH),
                                TextVariables.NUMBER, String.valueOf(o.rating().essential() + o.rating().optional())),
                        TextVariables.NUMBER, String.valueOf(o.placed())));
            }
            return true;
        }
        // The word biomes asks for a small structure in every biome that has none
        boolean fill = args.stream().anyMatch(BIOMES::equalsIgnoreCase);
        List<String> names = args.stream().filter(a -> !BIOMES.equalsIgnoreCase(a)).toList();
        Map<String, Integer> wanted = parseWanted(user, names);
        return (names.isEmpty() || !wanted.isEmpty()) && run(user, manager, wanted, ratings, fill);
    }

    /**
     * @return how many of each group were asked for, from words like village:3. Empty if a
     *         word is wrong, which the user has then been told.
     */
    private Map<String, Integer> parseWanted(User user, List<String> args) {
        Map<String, Integer> wanted = new LinkedHashMap<>();
        for (String arg : args) {
            String[] parts = arg.toLowerCase(Locale.ENGLISH).split(":");
            boolean number = parts.length == 1 || (parts.length == 2 && Util.isInteger(parts[1], true));
            if (!number || catalogue.getEntries(parts[0]).isEmpty()) {
                user.sendMessage(PREFIX + "auto.unknown", TextVariables.NAME, arg);
                return Map.of();
            }
            wanted.merge(parts[0], parts.length == 1 ? 1 : Math.max(0, Integer.parseInt(parts[1])), Integer::sum);
        }
        return wanted;
    }

    private boolean run(User user, WorkshopManager manager, Map<String, Integer> wanted, Map<String, Rating> ratings,
            boolean fill) {
        int total = wanted.values().stream().mapToInt(Integer::intValue).sum();
        if (total == 0 && !fill) {
            user.sendMessage(PREFIX + "auto.nothing");
            return false;
        }
        if (placer.isRunning() || manager.isBusy()) {
            user.sendMessage("boxed.commands.boxadmin.areas.biome.busy");
            return false;
        }
        if (total > 0) {
            user.sendMessage(PREFIX + "auto.started", TextVariables.NUMBER, String.valueOf(total));
        }
        // A player in the workshop fills the dimension they are in, like everything else here
        List<Environment> where = List.of();
        if (fill) {
            user.sendMessage(PREFIX + "auto.filling");
            Environment here = user.isPlayer() && manager.isWorkshopWorld(user.getWorld())
                    ? user.getWorld().getEnvironment()
                    : null;
            where = here == null ? List.of(Environment.NORMAL, Environment.NETHER) : List.of(here);
        }
        Map<String, Importance> importance = new HashMap<>();
        ratings.forEach((group, rating) -> importance.put(group, rating.importance()));
        placer.place(wanted, importance, where, done -> user.sendMessage(PREFIX + "auto.placed", TextVariables.NAME, done.id(),
                TextVariables.XYZ, done.x() + "," + done.z())).whenComplete((outcome, error) -> {
                    if (error != null) {
                        getAddon().logError("Could not place structures: " + error);
                        user.sendMessage("boxed.commands.boxadmin.areas.edit.failed");
                        return;
                    }
                    report(user, outcome, total);
                });
        return true;
    }

    private void report(User user, AutoPlacer.Outcome outcome, int total) {
        // How many there will be is not known beforehand when it is one for each bare biome
        int most = Math.max(total, outcome.done().size());
        user.sendMessage(PREFIX + "auto.done", TextVariables.NUMBER, String.valueOf(outcome.done().size()), "[total]",
                String.valueOf(most), TextVariables.LABEL, getTopLabel());
        // One line for each thing and reason, however many times it was asked for
        Map<String, Integer> missed = new LinkedHashMap<>();
        outcome.missed().forEach(m -> missed.merge(m.group() + ":" + m.reason().name(), 1, Integer::sum));
        missed.forEach((key, count) -> {
            String[] parts = key.split(":");
            user.sendMessage(PREFIX + "auto.missed", GROUP, parts[0], TextVariables.NUMBER, String.valueOf(count),
                    "[reason]", user.getTranslation(PREFIX + "auto.reason." + parts[1].toLowerCase(Locale.ENGLISH)));
        });
        if (!outcome.bare().isEmpty()) {
            user.sendMessage(PREFIX + "auto.bare", TextVariables.DESCRIPTION, String.join(", ", outcome.bare()));
        }
    }

    /**
     * Something the dialog offers.
     * @param group its name
     * @param rating what it does for the growth of a box
     * @param placed how many are on the land already
     */
    record Offer(String group, Rating rating, int placed) {
    }

    /**
     * @param only the dimension to list, or null for every dimension the workshop has
     * @return what can be placed, the ones that matter most first
     */
    private List<Offer> offers(Map<String, Rating> ratings, Environment only) {
        WorkshopManager manager = this.<Boxed>getAddon().getWorkshop();
        Map<String, Integer> placed = new HashMap<>();
        for (Environment env : Environment.values()) {
            if (env != Environment.CUSTOM && manager.hasDimension(env) && (only == null || only == env)) {
                placer.countPlaced(env).forEach((g, n) -> placed.merge(g, n, Integer::sum));
            }
        }
        return catalogue.getGroups().stream()
                // Nothing can be put in a dimension the workshop does not have
                .filter(g -> manager.hasDimension(catalogue.getEntries(g).get(0).env()))
                .filter(g -> only == null || catalogue.getEntries(g).get(0).env() == only)
                .map(g -> new Offer(g, ratings.get(g), placed.getOrDefault(g, 0)))
                .sorted(Comparator.comparing(o -> o.rating().importance())).toList();
    }

    private Map<String, Rating> ratings() {
        Requirements requirements = new Requirements(load(REQUIREMENTS_FILE), getAddon()::logWarning);
        Map<String, Rating> ratings = new LinkedHashMap<>();
        catalogue.getGroups().forEach(g -> ratings.put(g, catalogue.rate(g, requirements)));
        return ratings;
    }

    private YamlConfiguration load(String name) {
        File file = new File(getAddon().getDataFolder(), name);
        if (!file.exists()) {
            getAddon().saveResource(name, false);
        }
        return YamlConfiguration.loadConfiguration(file);
    }

    private static Environment environment(User user, WorkshopManager manager) {
        return user.isPlayer() && manager.isWorkshopWorld(user.getWorld())
                && user.getWorld().getEnvironment() == Environment.NETHER ? Environment.NETHER : Environment.NORMAL;
    }

    private void list(User user, List<PlacedStructure> list, List<WholeStructure> wholes) {
        if (list.isEmpty() && wholes.isEmpty()) {
            user.sendMessage(PREFIX + "none", TextVariables.LABEL, getTopLabel());
            return;
        }
        user.sendMessage(PREFIX + "header");
        for (int i = 0; i < list.size(); i++) {
            PlacedStructure s = list.get(i);
            user.sendMessage(PREFIX + "entry", TextVariables.NUMBER, String.valueOf(i + 1), TextVariables.NAME,
                    s.name(), TextVariables.XYZ, s.x() + "," + s.y() + "," + s.z());
        }
        for (int i = 0; i < wholes.size(); i++) {
            WholeStructure s = wholes.get(i);
            user.sendMessage(PREFIX + "entry-whole", TextVariables.NUMBER, String.valueOf(list.size() + i + 1),
                    TextVariables.NAME, s.id(), TextVariables.XYZ, s.centreX() + "," + s.centreZ(), "[size]",
                    String.valueOf(s.reach() * 2), "[mobs]", String.valueOf(s.mobs().size()));
        }
    }

    @Override
    public Optional<List<String>> tabComplete(User user, String alias, List<String> args) {
        WorkshopManager manager = this.<Boxed>getAddon().getWorkshop();
        String last = args.isEmpty() ? "" : args.get(args.size() - 1);
        int parameter = AdminAreasCommand.parameter(this, args);
        if (parameter == 1) {
            return Optional.of(Util.tabLimit(List.of(REMOVE, AUTO), last));
        }
        if (parameter >= 2 && AUTO.equalsIgnoreCase(args.get(args.size() - parameter))) {
            if (catalogue == null) {
                catalogue = new StructureCatalogue(load(PLACES_FILE));
            }
            List<String> words = new java.util.ArrayList<>(catalogue.getGroups());
            words.add(0, BIOMES);
            return Optional.of(Util.tabLimit(words, last));
        }
        if (parameter == 2 && REMOVE.equalsIgnoreCase(args.get(args.size() - 2))) {
            Environment env = environment(user, manager);
            int count = manager.getStructures(env).size() + manager.getWholeStructures(env).size();
            return Optional.of(Util.tabLimit(IntStream.rangeClosed(1, count).mapToObj(String::valueOf).toList(), last));
        }
        return Optional.empty();
    }
}
