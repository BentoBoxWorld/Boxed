package world.bentobox.boxed.workshop;

import java.io.File;
import java.io.IOException;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;

import org.bukkit.GameMode;
import org.bukkit.World.Environment;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.inventory.ItemStack;
import org.eclipse.jdt.annotation.Nullable;

import com.google.common.base.Enums;

import world.bentobox.boxed.generators.biomes.BiomePatch;

/**
 * An area that an admin is working on. It is saved every time it changes, so it is still
 * there after a restart.
 *
 * @author tastybento
 */
public class Workshop {

    private static final String PLAYERS_KEY = "players";
    private static final String BIOMES_KEY = "biomes";
    private static final String CENTRES_KEY = "centres";

    private static final String SPOTS_KEY = "spots";
    private static final String PATCHES_KEY = "patches";
    private static final String NETHER_SPOTS_KEY = "nether-spots";
    private static final String NETHER_LAYOUT_KEY = "nether-layout";
    private static final String STRUCTURES_KEY = "structures";
    private static final String SHOW_KEY = "structures-to-show";
    private static final String WHOLE_KEY = "whole-structures";
    private static final String MADE_KEY = "made";
    private static final String BLUEPRINTS_KEY = "blueprints";
    private static final String STARTERS_KEY = "starters";
    private static final String ITEMS_KEY = "items";

    /**
     * A place that could be the middle of every box.
     * @param x block x
     * @param z block z
     * @param biome the biome the seed has there
     * @param score how good a start it gives out of 100, or -1 if its land has not been looked at yet
     * @param description what the score is made of
     */
    public record Spot(int x, int z, String biome, int score, String description) {
        /**
         * @return true if the land has been looked at
         */
        public boolean scored() {
            return score >= 0;
        }
    }

    /**
     * Where a new box starts in one dimension, and what it is given there if the starter is
     * the simple kind that is made on the spot instead of a blueprint someone built.
     * @param x block x in the workshop world where the player stands
     * @param y height of the player's feet
     * @param z block z
     * @param facing the way the player faces: NORTH, EAST, SOUTH or WEST
     * @param simple true if the box is given a starter made on the spot, false if it is given
     *               the blueprint chosen for the area and only starts here
     * @param chest true if there is a chest in front of the player
     * @param chestX block x of the chest
     * @param chestY height of the chest
     * @param chestZ block z of the chest
     * @param items what is in the chest, by its place in the chest (0 to 26)
     */
    public record Starter(int x, int y, int z, String facing, boolean simple, boolean chest, int chestX, int chestY,
            int chestZ, Map<Integer, ItemStack> items) {

        /**
         * @param newItems what is in the chest, by its place in the chest
         * @return the same start with other things in its chest
         */
        public Starter withItems(Map<Integer, ItemStack> newItems) {
            return new Starter(x, y, z, facing, simple, chest, chestX, chestY, chestZ, Map.copyOf(newItems));
        }

        /**
         * @return the same start with a blueprint that someone built
         */
        public Starter withBlueprint() {
            return new Starter(x, y, z, facing, false, false, chestX, chestY, chestZ, Map.of());
        }
    }

    private final long seed;
    private final String biomes;
    private final String area;
    private final Map<Environment, int[]> centres = new EnumMap<>(Environment.class);
    private final Map<UUID, GameMode> players = new HashMap<>();
    private final List<Spot> spots = new ArrayList<>();
    private final List<Spot> netherSpots = new ArrayList<>();
    private final List<int[]> netherLayout = new ArrayList<>();
    private final Map<Environment, List<BiomePatch>> patches = new EnumMap<>(Environment.class);
    private final Map<Environment, List<PlacedStructure>> structures = new EnumMap<>(Environment.class);
    private final Set<Environment> toShow = EnumSet.noneOf(Environment.class);
    private final Map<Environment, List<WholeStructure>> wholes = new EnumMap<>(Environment.class);
    private final List<String> made = new ArrayList<>();
    private final Map<Environment, String> blueprints = new EnumMap<>(Environment.class);
    private final Map<Environment, Starter> starters = new EnumMap<>(Environment.class);

    /**
     * @param seed world seed of the land
     * @param biomes name of the biomes file, relative to the addon's folder
     * @param area name of the existing area this started from, or null if it is a new one
     */
    public Workshop(long seed, String biomes, @Nullable String area) {
        this.seed = seed;
        this.biomes = biomes;
        this.area = area;
    }

    /**
     * @return world seed of the land
     */
    public long getSeed() {
        return seed;
    }

    /**
     * @return name of the biomes file, relative to the addon's folder
     */
    public String getBiomes() {
        return biomes;
    }

    /**
     * @return name of the existing area this started from, or null if it is a new one
     */
    @Nullable
    public String getArea() {
        return area;
    }

    /**
     * @param env dimension
     * @return block x and z of the place that will be the middle of every box
     */
    public int[] getCentre(Environment env) {
        return centres.getOrDefault(env, new int[] { 0, 0 }).clone();
    }

    /**
     * @param env dimension
     * @param x block x of the place that will be the middle of every box
     * @param z block z
     */
    public void setCentre(Environment env, int x, int z) {
        centres.put(env, new int[] { x, z });
    }

    /**
     * @param env dimension
     * @return true if a place has been picked for the middle of every box
     */
    public boolean hasCentre(Environment env) {
        return centres.containsKey(env);
    }

    /**
     * @return the places found so far that could be the middle of every box. Their order
     *         never changes, so a place can be named by its position in the list.
     */
    public List<Spot> getSpots() {
        return List.copyOf(spots);
    }

    /**
     * @param env dimension
     * @return the places found so far that could be the middle of the dimension's land. In
     *         the Nether these are places that give the box a fortress.
     */
    public List<Spot> getSpots(Environment env) {
        return env == Environment.NETHER ? List.copyOf(netherSpots) : getSpots();
    }

    /**
     * @param found the places in the Nether to choose from
     */
    public void setNetherSpots(List<Spot> found) {
        netherSpots.clear();
        netherSpots.addAll(found);
    }

    /**
     * @return the places the Nether's biomes are laid out around, as block x and z. Empty
     *         until the Nether has been searched.
     */
    public List<int[]> getNetherLayout() {
        return netherLayout.stream().map(int[]::clone).toList();
    }

    /**
     * @param centres the places the Nether's biomes are laid out around, as block x and z
     */
    public void setNetherLayout(List<int[]> centres) {
        netherLayout.clear();
        centres.forEach(c -> netherLayout.add(c.clone()));
    }

    /**
     * @param found the places to choose from
     */
    public void setSpots(List<Spot> found) {
        spots.clear();
        spots.addAll(found);
    }

    /**
     * @param index position in the list
     * @param spot the place, now that its land has been looked at
     */
    public void setSpot(int index, Spot spot) {
        spots.set(index, spot);
    }

    /**
     * Notes a player who has come in, and the game mode to give back when they leave.
     * @param uuid player
     * @param mode the game mode they had outside
     */
    public void addPlayer(UUID uuid, GameMode mode) {
        players.putIfAbsent(uuid, mode);
    }

    /**
     * @param uuid player who has left
     * @return the game mode they had outside, or null if they were not known to be inside
     */
    @Nullable
    public GameMode removePlayer(UUID uuid) {
        return players.remove(uuid);
    }

    /**
     * @return the players who are inside, online or not, and the game mode each had outside
     */
    public Map<UUID, GameMode> getPlayers() {
        return Map.copyOf(players);
    }

    /**
     * @param env dimension
     * @return the patches of biome the admin has put on the land, oldest first
     */
    public List<BiomePatch> getPatches(Environment env) {
        return List.copyOf(patches.getOrDefault(env, List.of()));
    }

    /**
     * @param env dimension
     * @param list the patches of biome on the land, oldest first
     */
    public void setPatches(Environment env, List<BiomePatch> list) {
        patches.put(env, new ArrayList<>(list));
    }

    /**
     * @param env dimension
     * @return the structures the admin has put on the land, oldest first
     */
    public List<PlacedStructure> getStructures(Environment env) {
        return List.copyOf(structures.getOrDefault(env, List.of()));
    }

    /**
     * @param env dimension
     * @param list the structures on the land, oldest first
     */
    public void setStructures(Environment env, List<PlacedStructure> list) {
        structures.put(env, new ArrayList<>(list));
    }

    /**
     * @param env dimension
     * @return the whole structures the game has built on the land, oldest first
     */
    public List<WholeStructure> getWholeStructures(Environment env) {
        return List.copyOf(wholes.getOrDefault(env, List.of()));
    }

    /**
     * @param env dimension
     * @param list the whole structures on the land, oldest first
     */
    public void setWholeStructures(Environment env, List<WholeStructure> list) {
        wholes.put(env, new ArrayList<>(list));
    }

    /**
     * @param env dimension
     * @return true if the structures of the dimension are listed but have not been put in
     *         its world yet. This is so when work starts from an area.
     */
    public boolean isToShow(Environment env) {
        return toShow.contains(env);
    }

    /**
     * @param env dimension
     * @param show true if the structures of the dimension still have to be put in its world
     */
    public void setToShow(Environment env, boolean show) {
        if (show) {
            toShow.add(env);
        } else {
            toShow.remove(env);
        }
    }

    /**
     * @return names of the areas that have been made from this workshop, oldest first. Its
     *         worlds become their seed worlds when the workshop closes.
     */
    public List<String> getMade() {
        return List.copyOf(made);
    }

    /**
     * @param name name of an area that has been made from this workshop
     */
    public void addMade(String name) {
        made.remove(name);
        made.add(name);
    }

    /**
     * @param env dimension
     * @return name of the blueprint chosen for new boxes in that dimension, or null if none
     *         has been chosen, in which case the area keeps the one it has or gets the usual one
     */
    @Nullable
    public String getBlueprint(Environment env) {
        return blueprints.get(env);
    }

    /**
     * @param env dimension
     * @param name name of the blueprint new boxes are given in that dimension, or null for the usual one
     */
    public void setBlueprint(Environment env, @Nullable String name) {
        if (name == null || name.isBlank()) {
            blueprints.remove(env);
        } else {
            blueprints.put(env, name);
        }
    }

    /**
     * @param env dimension
     * @return where a new box starts in that dimension, or null if it starts in the middle
     */
    @Nullable
    public Starter getStarter(Environment env) {
        return starters.get(env);
    }

    /**
     * @param env dimension
     * @param starter where a new box starts in that dimension, or null for the middle
     */
    public void setStarter(Environment env, @Nullable Starter starter) {
        if (starter == null) {
            starters.remove(env);
        } else {
            starters.put(env, starter);
        }
    }

    /**
     * @param file file to save to
     * @throws IOException if the file cannot be written
     */
    public void save(File file) throws IOException {
        YamlConfiguration config = new YamlConfiguration();
        config.set("seed", seed);
        config.set(BIOMES_KEY, biomes);
        config.set("area", area);
        centres.forEach((env, c) -> config.set(CENTRES_KEY + "." + env.name().toLowerCase(Locale.ENGLISH), c[0] + "," + c[1]));
        players.forEach((uuid, mode) -> config.set(PLAYERS_KEY + "." + uuid, mode.name()));
        config.set(SPOTS_KEY, toMaps(spots));
        config.set(NETHER_SPOTS_KEY, toMaps(netherSpots));
        config.set(NETHER_LAYOUT_KEY, netherLayout.stream().map(c -> c[0] + "," + c[1]).toList());
        patches.forEach((env, p) -> config.set(PATCHES_KEY + "." + env.name().toLowerCase(Locale.ENGLISH),
                p.stream().map(BiomePatch::text).toList()));
        structures.forEach((env, p) -> config.set(STRUCTURES_KEY + "." + env.name().toLowerCase(Locale.ENGLISH),
                p.stream().map(PlacedStructure::text).toList()));
        config.set(SHOW_KEY, toShow.stream().map(Environment::name).toList());
        config.set(MADE_KEY, made);
        starters.forEach((env, s) -> {
            String path = STARTERS_KEY + "." + env.name().toLowerCase(Locale.ENGLISH) + ".";
            config.set(path + "at", s.x() + "," + s.y() + "," + s.z());
            config.set(path + "facing", s.facing());
            config.set(path + "simple", s.simple());
            config.set(path + "chest", s.chest());
            config.set(path + "chest-at", s.chestX() + "," + s.chestY() + "," + s.chestZ());
            new TreeMap<>(s.items()).forEach((slot, item) -> config.set(path + ITEMS_KEY + "." + slot, item));
        });
        blueprints.forEach((env, name) -> config.set(BLUEPRINTS_KEY + "." + env.name().toLowerCase(Locale.ENGLISH), name));
        wholes.forEach((env, list) -> config.set(WHOLE_KEY + "." + env.name().toLowerCase(Locale.ENGLISH),
                list.stream().map(WholeStructure::text).toList()));
        File parent = file.getParentFile();
        if (parent != null) {
            parent.mkdirs();
        }
        config.save(file);
    }

    /**
     * @return three whole numbers from text like 1,2,3, or nothing if the text is not that
     */
    private static int[] xyz(@Nullable String text) {
        String[] parts = text == null ? new String[0] : text.split(",");
        if (parts.length != 3) {
            return new int[0];
        }
        try {
            return new int[] { Integer.parseInt(parts[0].trim()), Integer.parseInt(parts[1].trim()),
                    Integer.parseInt(parts[2].trim()) };
        } catch (NumberFormatException _) {
            return new int[0];
        }
    }

    /**
     * @return what a saved starter has in its chest
     */
    private static Map<Integer, ItemStack> items(ConfigurationSection starter) {
        ConfigurationSection saved = starter.getConfigurationSection(ITEMS_KEY);
        if (saved == null) {
            // Until the chest could be opened its contents were a list of names
            return Map.copyOf(StarterMaker.inventory(starter.getStringList("kit")));
        }
        Map<Integer, ItemStack> items = new HashMap<>();
        for (String slot : saved.getKeys(false)) {
            ItemStack item = saved.getItemStack(slot);
            try {
                if (item != null) {
                    items.put(Integer.parseInt(slot), item);
                }
            } catch (NumberFormatException _) {
                // Not a place in a chest
            }
        }
        return Map.copyOf(items);
    }

    private void loadStarters(@Nullable ConfigurationSection started) {
        if (started == null) {
            return;
        }
        for (String key : started.getKeys(false)) {
            ConfigurationSection s = started.getConfigurationSection(key);
            Environment env = Enums.getIfPresent(Environment.class, key.toUpperCase(Locale.ENGLISH)).orNull();
            if (s == null || env == null) {
                continue;
            }
            int[] at = xyz(s.getString("at"));
            int[] chestAt = xyz(s.getString("chest-at"));
            if (at.length == 3 && chestAt.length == 3) {
                setStarter(env, new Starter(at[0], at[1], at[2], s.getString("facing", "NORTH"), s.getBoolean("simple"),
                        s.getBoolean("chest"), chestAt[0], chestAt[1], chestAt[2], items(s)));
            }
        }
    }

    /**
     * @param file file written by {@link #save(File)}
     * @return the workshop, or null if the file does not exist or does not hold one
     */
    @Nullable
    public static Workshop load(File file) {
        if (!file.exists()) {
            return null;
        }
        YamlConfiguration config = YamlConfiguration.loadConfiguration(file);
        if (!config.contains("seed") || config.getString(BIOMES_KEY) == null) {
            return null;
        }
        Workshop workshop = new Workshop(config.getLong("seed"), config.getString(BIOMES_KEY), config.getString("area"));
        workshop.loadCentres(config.getConfigurationSection(CENTRES_KEY));
        workshop.loadPlayers(config.getConfigurationSection(PLAYERS_KEY));
        workshop.setSpots(fromMaps(config.getMapList(SPOTS_KEY)));
        workshop.setNetherSpots(fromMaps(config.getMapList(NETHER_SPOTS_KEY)));
        for (String text : config.getStringList(NETHER_LAYOUT_KEY)) {
            String[] xz = text.split(",");
            try {
                workshop.netherLayout.add(new int[] { Integer.parseInt(xz[0].trim()), Integer.parseInt(xz[1].trim()) });
            } catch (NumberFormatException | ArrayIndexOutOfBoundsException _) {
                // Not a place
            }
        }
        workshop.made.addAll(config.getStringList(MADE_KEY));
        workshop.loadStarters(config.getConfigurationSection(STARTERS_KEY));
        ConfigurationSection chosen = config.getConfigurationSection(BLUEPRINTS_KEY);
        if (chosen != null) {
            for (String key : chosen.getKeys(false)) {
                Enums.getIfPresent(Environment.class, key.toUpperCase(Locale.ENGLISH)).toJavaUtil()
                        .ifPresent(env -> workshop.setBlueprint(env, chosen.getString(key)));
            }
        }
        workshop.loadPatches(config.getConfigurationSection(PATCHES_KEY));
        workshop.loadStructures(config.getConfigurationSection(STRUCTURES_KEY));
        ConfigurationSection whole = config.getConfigurationSection(WHOLE_KEY);
        if (whole != null) {
            for (String key : whole.getKeys(false)) {
                Enums.getIfPresent(Environment.class, key.toUpperCase(Locale.ENGLISH)).toJavaUtil()
                        .ifPresent(env -> workshop.setWholeStructures(env, whole.getStringList(key).stream()
                                .map(WholeStructure::parse).filter(Objects::nonNull).toList()));
            }
        }
        for (String name : config.getStringList(SHOW_KEY)) {
            Enums.getIfPresent(Environment.class, name).toJavaUtil().ifPresent(workshop.toShow::add);
        }
        return workshop;
    }

    private static List<Map<String, Object>> toMaps(List<Spot> spots) {
        List<Map<String, Object>> list = new ArrayList<>();
        for (Spot spot : spots) {
            Map<String, Object> map = new LinkedHashMap<>();
            map.put("x", spot.x());
            map.put("z", spot.z());
            map.put("biome", spot.biome());
            map.put("score", spot.score());
            map.put("description", spot.description());
            list.add(map);
        }
        return list;
    }

    private static List<Spot> fromMaps(List<Map<?, ?>> maps) {
        List<Spot> found = new ArrayList<>();
        for (Map<?, ?> map : maps) {
            if (map.get("x") instanceof Number x && map.get("z") instanceof Number z
                    && map.get("score") instanceof Number score) {
                found.add(new Spot(x.intValue(), z.intValue(), String.valueOf(map.get("biome")), score.intValue(),
                        String.valueOf(map.get("description"))));
            }
        }
        return found;
    }

    private void loadCentres(@Nullable ConfigurationSection c) {
        if (c == null) {
            return;
        }
        for (String key : c.getKeys(false)) {
            String[] xz = c.getString(key, "").split(",");
            try {
                setCentre(Environment.valueOf(key.toUpperCase(Locale.ENGLISH)), Integer.parseInt(xz[0].trim()),
                        Integer.parseInt(xz[1].trim()));
            } catch (IllegalArgumentException | ArrayIndexOutOfBoundsException _) {
                // A centre that cannot be read is left at 0,0
            }
        }
    }

    private void loadPatches(@Nullable ConfigurationSection p) {
        if (p == null) {
            return;
        }
        for (String key : p.getKeys(false)) {
            try {
                setPatches(Environment.valueOf(key.toUpperCase(Locale.ENGLISH)),
                        p.getStringList(key).stream().map(BiomePatch::parse).filter(Objects::nonNull).toList());
            } catch (IllegalArgumentException _) {
                // Not a dimension
            }
        }
    }

    private void loadStructures(@Nullable ConfigurationSection p) {
        if (p == null) {
            return;
        }
        for (String key : p.getKeys(false)) {
            Enums.getIfPresent(Environment.class, key.toUpperCase(Locale.ENGLISH)).toJavaUtil()
                    .ifPresent(env -> setStructures(env,
                            p.getStringList(key).stream().map(PlacedStructure::parse).filter(Objects::nonNull).toList()));
        }
    }

    private void loadPlayers(@Nullable ConfigurationSection p) {
        if (p == null) {
            return;
        }
        for (String key : p.getKeys(false)) {
            try {
                addPlayer(UUID.fromString(key), GameMode.valueOf(p.getString(key, "")));
            } catch (IllegalArgumentException _) {
                // Not a player entry
            }
        }
    }
}
