package world.bentobox.boxed.workshop;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.IntConsumer;
import java.util.stream.Stream;

import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.ChunkSnapshot;
import org.bukkit.Difficulty;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.World.Environment;
import org.bukkit.WorldCreator;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.entity.SpawnCategory;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.Entity;
import org.bukkit.generator.structure.Structure;
import io.papermc.paper.registry.RegistryAccess;
import io.papermc.paper.registry.RegistryKey;
import java.util.Objects;
import world.bentobox.boxed.listeners.NewAreaListener;
import world.bentobox.boxed.objects.ToBePlacedStructures.StructureRecord;
import org.bukkit.WorldBorder;
import org.bukkit.generator.BiomeProvider;
import world.bentobox.bentobox.api.localization.TextVariables;
import world.bentobox.bentobox.api.user.User;
import world.bentobox.boxed.reach.FortressFinder;
import world.bentobox.boxed.reach.FortressSpot;
import world.bentobox.boxed.reach.LandSurvey;
import world.bentobox.boxed.areas.BoxHeight;
import world.bentobox.boxed.areas.BoxStart;
import world.bentobox.boxed.reach.StarterBounty;
import world.bentobox.boxed.reach.SpotFinder;
import world.bentobox.boxed.reach.SpotFinder.Candidate;
import world.bentobox.boxed.reach.SpotScorer;
import org.bukkit.HeightMap;
import org.bukkit.Tag;
import org.bukkit.block.Block;
import net.kyori.adventure.text.Component;
import world.bentobox.bentobox.api.commands.CompositeCommand;
import org.eclipse.jdt.annotation.Nullable;

import org.bukkit.block.data.BlockData;
import org.bukkit.util.Vector;
import world.bentobox.bentobox.blueprints.Blueprint;
import world.bentobox.bentobox.blueprints.dataobjects.BlueprintBlock;
import world.bentobox.boxed.Boxed;
import world.bentobox.boxed.areas.Area;
import world.bentobox.boxed.generators.biomes.AbstractSeedBiomeProvider;
import world.bentobox.boxed.generators.biomes.BiomePatch;
import world.bentobox.boxed.generators.biomes.NetherSeedBiomeGenerator;
import world.bentobox.boxed.generators.biomes.SeedBiomeGenerator;
import world.bentobox.boxed.generators.chunks.BoxedSeedChunkGenerator;

/**
 * Runs the workshop: the worlds where an admin tries out a seed and a biome style, picks
 * the place that will be the middle of every box and shapes the land before it becomes an
 * area. There is one workshop at a time. It stays, with its worlds, until it is thrown away
 * or made into an area, including over restarts.
 *
 * @author tastybento
 */
public class WorkshopManager {

    /**
     * Name of the workshop's overworld inside the game world's folder
     */
    public static final String WORLD = "workshop";
    private static final String NETHER = "_nether";
    private static final String END = "_the_end";
    /**
     * The dimensions a workshop can have, in the order they are made
     */
    private static final List<Environment> DIMENSIONS = List.of(Environment.NORMAL, Environment.NETHER,
            Environment.THE_END);
    private static final String SPOTS_PREFIX = "boxed.commands.boxadmin.areas.spots.";
    /**
     * How far from 0,0 places to start are looked for, in blocks
     */
    private static final int SCAN_RADIUS = 5000;
    private static final int SCAN_STEP = 64;
    /**
     * How many places are looked at
     */
    private static final int SCAN_SPOTS = 12;
    private static final String FOUND = "found";
    private static final String TOTAL = "[total]";
    /**
     * How many blocks away from a place a player may be put to keep them out of a tree
     */
    private static final int STAND_SEARCH = 5;
    private static final int NETHER_FLOOR = 32;
    private static final int NETHER_ROOF = 110;
    /**
     * Start of the name of a world that land is generated in to be copied, and then thrown away
     */
    private static final String SCRATCH = "_tmp_";
    /**
     * How far outside a structure's box a block can be and still count as part of it
     */
    private static final int LOOK_MARGIN = 1;
    private static final int WOOD_DEPTH = 6;
    private static final int WOOD_HEIGHT = 24;
    private static final String CANNOT_CHANGE = "The workshop cannot be changed now";
    /**
     * Section of a structures file that lists whole structures, and the one for their monsters
     */
    private static final String CHUNK_LOGGER = "net.minecraft.world.level.chunk.ChunkAccess";
    public static final String WHOLE = "whole";
    public static final String MOBS = "mobs";
    /**
     * How far around a place the land is loaded before the game builds a whole structure
     * there, in chunks. Villages and mansions reach about a hundred blocks.
     */
    private static final int WHOLE_REACH = 9;
    /**
     * How far a structure is taken to reach from where it starts if it cannot be measured
     */
    private static final int DEFAULT_REACH = 48;
    /**
     * Biomes that are not for the overworld
     */
    private static final Set<String> OTHER_DIMENSIONS = Set.of("nether_wastes", "crimson_forest",
            "warped_forest", "soul_sand_valley", "basalt_deltas", "the_end", "end_highlands", "end_midlands",
            "small_end_islands", "end_barrens", "the_void");

    private final Boxed addon;
    private final File areasFolder;
    private final File file;
    private final File displacedFile;
    private final Map<Environment, World> worlds = new EnumMap<>(Environment.class);
    private final Map<Environment, AbstractSeedBiomeProvider> biomes = new EnumMap<>(Environment.class);
    private final Map<UUID, GameMode> displaced = new HashMap<>();
    private Workshop workshop;
    private boolean closing;
    private boolean busy;

    /**
     * @param addon Boxed
     */
    public WorkshopManager(Boxed addon) {
        this.addon = addon;
        this.areasFolder = new File(addon.getDataFolder(), "areas");
        this.file = new File(areasFolder, "workshop.yml");
        this.displacedFile = new File(areasFolder, "displaced.yml");
    }

    /**
     * Brings back the workshop that was in progress when the server stopped, with its worlds.
     * Call once the game worlds exist.
     */
    public void load() {
        YamlConfiguration config = YamlConfiguration.loadConfiguration(displacedFile);
        for (String key : config.getKeys(false)) {
            try {
                displaced.put(UUID.fromString(key), GameMode.valueOf(config.getString(key, "")));
            } catch (IllegalArgumentException _) {
                // Not a player entry
            }
        }
        deleteScratchWorlds();
        workshop = Workshop.load(file);
        if (workshop == null) {
            return;
        }
        addon.log("An area is being worked on (seed " + workshop.getSeed() + "). Loading its worlds...");
        for (Environment env : DIMENSIONS) {
            File folder = worldFolder(env);
            if (folder != null && folder.isDirectory()) {
                getWorld(env);
            }
        }
    }

    /**
     * @return the area being worked on, if there is one
     */
    public Optional<Workshop> get() {
        return closing ? Optional.empty() : Optional.ofNullable(workshop);
    }

    /**
     * @param world a world
     * @return true if it is one of the workshop's worlds
     */
    public boolean isWorkshopWorld(@Nullable World world) {
        return world != null && worlds.containsValue(world);
    }

    /**
     * @param env dimension
     * @return true if the workshop can have this dimension
     */
    public boolean hasDimension(Environment env) {
        return switch (env) {
        case NORMAL -> true;
        case NETHER -> addon.getSettings().isNetherGenerate();
        case THE_END -> addon.getSettings().isEndGenerate();
        default -> false;
        };
    }

    private static String suffix(Environment env) {
        return switch (env) {
        case NETHER -> NETHER;
        case THE_END -> END;
        default -> "";
        };
    }

    private String worldName(Environment env) {
        return addon.getSettings().getWorldName().toLowerCase(Locale.ENGLISH) + "/" + WORLD + suffix(env);
    }

    /**
     * Worlds made by Boxed are kept in folders inside the game world's own folder.
     * @return where a workshop world is kept, or null if the game world is not loaded
     */
    @Nullable
    private File worldFolder(Environment env) {
        World overWorld = addon.getOverWorld();
        return overWorld == null ? null : new File(overWorld.getWorldFolder(), WORLD + suffix(env));
    }

    /**
     * Starts work on an area.
     * @param seed world seed of the land
     * @param biomesFile the biomes file to use, relative to the addon's folder
     * @param area an existing area to start from, or null for a new one. If the seed and
     *             biomes are the area's own, the workshop starts as a copy of the land the
     *             area was built from, so changes made to it by hand are kept.
     * @return the new workshop
     * @throws IOException if the workshop cannot be saved
     * @throws IllegalStateException if an area is already being worked on
     */
    public Workshop start(long seed, String biomesFile, @Nullable Area area) throws IOException {
        if (workshop != null) {
            throw new IllegalStateException("An area is already being worked on");
        }
        Workshop w = new Workshop(seed, biomesFile, area == null ? null : area.id());
        if (area != null) {
            w.setCentre(Environment.NORMAL, area.centreX(), area.centreZ());
            w.setCentre(Environment.NETHER, area.netherCentreX(), area.netherCentreZ());
            if (seed == area.seed() && biomesFile.equals(area.biomes())) {
                copySeedWorld(area, Environment.NORMAL);
                copySeedWorld(area, Environment.NETHER);
            }
            if (seed == area.seed()) {
                // Patches belong to places in the seed, so they only carry over with it
                w.setPatches(Environment.NORMAL, addon.getAreas().getPatches(area.id(), Environment.NORMAL));
                w.setPatches(Environment.NETHER, addon.getAreas().getPatches(area.id(), Environment.NETHER));
                // So do the structures. They are put in the worlds when the worlds are made.
                YamlConfiguration listed = YamlConfiguration
                        .loadConfiguration(new File(addon.getDataFolder(), area.structures()));
                for (Environment env : List.of(Environment.NORMAL, Environment.NETHER)) {
                    List<PlacedStructure> list = readStructures(listed, env, w.getCentre(env));
                    w.setStructures(env, list);
                    w.setToShow(env, !list.isEmpty());
                    // Whole structures are part of the land, so they only come with land that
                    // is copied. Land that is made again from the seed does not have them.
                    if (biomesFile.equals(area.biomes())) {
                        w.setWholeStructures(env, readWholeStructures(listed, env, w.getCentre(env)));
                    }
                }
            }
        }
        w.save(file);
        workshop = w;
        return w;
    }

    private void copySeedWorld(Area area, Environment env) {
        File to = worldFolder(env);
        if (to == null || to.exists()) {
            return;
        }
        String name = area.seedWorldName("", env == Environment.NETHER).substring(1);
        File from = new File(to.getParentFile(), name);
        if (!from.isDirectory() || Bukkit.getWorld(area.seedWorldName(
                addon.getSettings().getWorldName().toLowerCase(Locale.ENGLISH), env == Environment.NETHER)) != null) {
            return;
        }
        try {
            copyFolder(from, to);
        } catch (IOException e) {
            addon.logWarning("Could not copy the land of area " + area.id() + ", so it will be generated again: "
                    + e.getMessage());
        }
    }

    /**
     * Gets a world of the workshop, making or loading it if needed. This can take a few
     * seconds the first time. Call on the main thread.
     * @param env dimension
     * @return the world, or null if there is no workshop or the world could not be made
     */
    @Nullable
    public World getWorld(Environment env) {
        if (workshop == null || closing || !hasDimension(env)) {
            return null;
        }
        World world = worlds.get(env);
        if (world != null) {
            return world;
        }
        // The End keeps the biomes the game gives it
        AbstractSeedBiomeProvider provider = env == Environment.THE_END ? null : newProvider(env);
        world = WorldCreator.name(worldName(env))
                .generator(provider == null ? new BoxedSeedChunkGenerator(addon, env)
                        : new BoxedSeedChunkGenerator(addon, env, provider))
                .environment(env).seed(workshop.getSeed()).createWorld();
        if (world == null) {
            addon.logError("Could not make the workshop world " + worldName(env));
            return null;
        }
        // Nothing should change the land except the admin. The world cannot be peaceful,
        // because the game then throws away the monsters that structures are made with, and
        // boxes would get a bastion with nobody in it. WorkshopListener keeps them still.
        world.setDifficulty(Difficulty.EASY);
        for (SpawnCategory category : SpawnCategory.values()) {
            if (category != SpawnCategory.MISC) {
                world.setSpawnLimit(category, 0);
            }
        }
        worlds.put(env, world);
        if (provider != null) {
            biomes.put(env, provider);
        }
        if (env == Environment.NORMAL) {
            scan(workshop, world, provider);
        } else if (env == Environment.NETHER && workshop.getSpots(env).isEmpty()) {
            scanNether(workshop, world, provider);
        }
        if (workshop.isToShow(env)) {
            showStructures(workshop, env, world);
        }
        return world;
    }

    /**
     * Makes the biomes of a workshop world: the style laid out around every place that was
     * found, with the admin's patches on top.
     */
    private AbstractSeedBiomeProvider newProvider(Environment env) {
        int[] centre = workshop.getCentre(env);
        AbstractSeedBiomeProvider provider = env == Environment.NETHER
                ? new NetherSeedBiomeGenerator(addon, workshop.getBiomes(), centre[0], centre[1])
                : new SeedBiomeGenerator(addon, workshop.getBiomes(), centre[0], centre[1]);
        if (env == Environment.NORMAL && !workshop.getSpots().isEmpty()) {
            // The biomes were laid out around every place that was found, and have to stay that way
            provider.setCentres(workshop.getSpots().stream().map(s -> new int[] { s.x(), s.z() }).toList());
        }
        if (env == Environment.NETHER && !workshop.getNetherLayout().isEmpty()) {
            provider.setCentres(workshop.getNetherLayout());
        }
        provider.setPatches(workshop.getPatches(env));
        return provider;
    }

    /**
     * @param env dimension
     * @return the names of the biomes a patch can have in a dimension, in order. Empty if the
     *         dimension's world has not been made.
     */
    public List<String> getPatchBiomes(Environment env) {
        World world = worlds.get(env);
        AbstractSeedBiomeProvider provider = biomes.get(env);
        if (world == null || provider == null) {
            return List.of();
        }
        // The overworld's list is every biome on the server, and those of other dimensions do not belong
        return provider.getBiomes(world).stream().map(b -> b.getKey().getKey())
                .filter(name -> env != Environment.NORMAL || !OTHER_DIMENSIONS.contains(name)).sorted().toList();
    }

    /**
     * Puts a patch of biome on the land and makes the land under it again, so that it has the
     * ground, plants and trees of the biome. Anything built there is lost.
     * @param env dimension. Its world must have been made.
     * @param patch the patch
     * @return how many blocks changed. Completes on the main thread.
     */
    public CompletableFuture<Integer> addPatch(Environment env, BiomePatch patch) {
        List<BiomePatch> list = new ArrayList<>(workshop.getPatches(env));
        // The same patch again would change nothing, but putting it last makes it win
        list.remove(patch);
        list.add(patch);
        return setPatches(env, list, patch);
    }

    /**
     * Takes a patch of biome away and makes the land under it again.
     * @param env dimension. Its world must have been made.
     * @param index position of the patch in the list of patches
     * @return how many blocks changed. Completes on the main thread.
     */
    public CompletableFuture<Integer> removePatch(Environment env, int index) {
        List<BiomePatch> list = new ArrayList<>(workshop.getPatches(env));
        BiomePatch patch = list.remove(index);
        return setPatches(env, list, patch);
    }

    /**
     * Puts several patches of biome on the land at once and makes the land under each again.
     * @param env dimension. Its world must have been made.
     * @param added the patches
     * @param progress told how many patches are done as the number goes up
     * @return how many blocks changed. Completes on the main thread.
     */
    public CompletableFuture<Integer> addPatches(Environment env, List<BiomePatch> added, IntConsumer progress) {
        List<BiomePatch> list = new ArrayList<>(workshop.getPatches(env));
        list.removeAll(added);
        list.addAll(added);
        return setPatches(env, list, added, progress);
    }

    /**
     * Takes every patch of biome away and makes the land under each again.
     * @param env dimension. Its world must have been made.
     * @param progress told how many patches are done as the number goes up
     * @return how many blocks changed. Completes on the main thread.
     */
    public CompletableFuture<Integer> clearPatches(Environment env, IntConsumer progress) {
        return setPatches(env, List.of(), workshop.getPatches(env), progress);
    }

    /**
     * Changes the patches of a dimension and makes the land around one of them again.
     */
    private CompletableFuture<Integer> setPatches(Environment env, List<BiomePatch> list, BiomePatch changed) {
        return setPatches(env, list, List.of(changed), done -> { });
    }

    /**
     * Changes the patches of a dimension and makes the land around some of them again.
     */
    private CompletableFuture<Integer> setPatches(Environment env, List<BiomePatch> list, List<BiomePatch> changed,
            IntConsumer progress) {
        if (worlds.get(env) == null || busy || closing) {
            return CompletableFuture.failedFuture(new IllegalStateException(CANNOT_CHANGE));
        }
        workshop.setPatches(env, list);
        save();
        // Land that is generated from now on has the new biomes
        biomes.get(env).setPatches(list);
        return remake(env, changed.stream().map(p -> Region.around(p.x(), p.z(), p.reach())).toList(), progress);
    }

    /**
     * A square of chunks
     */
    private record Region(int minX, int minZ, int maxX, int maxZ) {

        /**
         * @return the chunks within reach of a block, and one chunk more all round, so that
         *         trees on the edge are whole
         */
        static Region around(int x, int z, int reach) {
            return new Region(((x - reach) >> 4) - 1, ((z - reach) >> 4) - 1, ((x + reach) >> 4) + 1,
                    ((z + reach) >> 4) + 1);
        }

        boolean touches(PlacedStructure s, int reach) {
            return s.x() + reach >= minX << 4 && s.x() - reach <= (maxX << 4) + 15 && s.z() + reach >= minZ << 4
                    && s.z() - reach <= (maxZ << 4) + 15;
        }
    }

    /**
     * Makes the land around a place again as the seed and the biomes have it, then puts back
     * the structures that stand there.
     * @param env dimension
     * @param x block x of the place
     * @param z block z of the place
     * @param reach how far from the place the land is made again
     * @return how many blocks changed. Completes on the main thread.
     */
    private CompletableFuture<Integer> remake(Environment env, int x, int z, int reach) {
        return remake(env, List.of(Region.around(x, z, reach)), done -> { });
    }

    /**
     * Makes squares of land again as the seed and the biomes have them, one after another,
     * then puts back the structures that stand there. The land is generated in a world of its
     * own and copied over, because land cannot be generated again where it is.
     * @param env dimension
     * @param regions the squares
     * @param progress told how many squares are done as the number goes up
     * @return how many blocks changed. Completes on the main thread.
     */
    private CompletableFuture<Integer> remake(Environment env, List<Region> regions, IntConsumer progress) {
        World target = worlds.get(env);
        if (target == null || busy || closing) {
            return CompletableFuture.failedFuture(new IllegalStateException(CANNOT_CHANGE));
        }
        if (regions.isEmpty()) {
            return CompletableFuture.completedFuture(0);
        }
        World scratch = WorldCreator.name(worldName(env) + SCRATCH + System.currentTimeMillis())
                .generator(env == Environment.THE_END ? new BoxedSeedChunkGenerator(addon, env)
                        : new BoxedSeedChunkGenerator(addon, env, newProvider(env)))
                .environment(env)
                .seed(workshop.getSeed()).createWorld();
        if (scratch == null) {
            return CompletableFuture.failedFuture(new IllegalStateException("Could not make a world to generate in"));
        }
        scratch.setAutoSave(false);
        busy = true;
        Workshop w = workshop;
        CompletableFuture<Integer> copied = new CompletableFuture<>();
        copyNext(scratch, target, regions, 0, 0, progress, copied);
        return copied.whenComplete((result, error) -> {
            busy = false;
            File folder = scratch.getWorldFolder();
            if (Bukkit.unloadWorld(scratch, false)) {
                Bukkit.getScheduler().runTaskAsynchronously(addon.getPlugin(), () -> delete(folder));
            }
            if (error == null && workshop == w && worlds.get(env) == target) {
                // The copy took away any structure that stood on this land
                w.getStructures(env).stream().filter(s -> {
                    int reach = reach(s);
                    return regions.stream().anyMatch(r -> r.touches(s, reach));
                }).forEach(s -> put(target, s));
            }
        });
    }

    /**
     * Copies one square and then the next, so that only one square of land is held at a time.
     */
    private void copyNext(World scratch, World target, List<Region> regions, int index, int blocks,
            IntConsumer progress, CompletableFuture<Integer> result) {
        if (index >= regions.size()) {
            result.complete(blocks);
            return;
        }
        Region r = regions.get(index);
        new LandCopier(addon.getPlugin(), scratch, target).copy(r.minX(), r.minZ(), r.maxX(), r.maxZ())
                .whenComplete((copy, error) -> {
                    if (error != null) {
                        result.completeExceptionally(error);
                        return;
                    }
                    progress.accept(index + 1);
                    copyNext(scratch, target, regions, index + 1, blocks + copy.blocks(), progress, result);
                });
    }

    /**
     * @param env dimension
     * @return the structures the admin has put on the land, oldest first
     */
    public List<PlacedStructure> getStructures(Environment env) {
        return workshop == null ? List.of() : workshop.getStructures(env);
    }

    /**
     * Puts a structure on the land and lists it, so that every box of the area gets it. A
     * structure listed at the same block is replaced. The structure's mobs are not made
     * here: they come when a box is made.
     * @param env dimension. Its world must have been made.
     * @param structure the structure
     * @return false if there is no such structure or the workshop cannot be changed now
     */
    public boolean placeStructure(Environment env, PlacedStructure structure) {
        World world = worlds.get(env);
        if (world == null || busy || closing || !put(world, structure)) {
            return false;
        }
        List<PlacedStructure> list = new ArrayList<>(workshop.getStructures(env));
        list.removeIf(structure::samePlace);
        list.add(structure);
        workshop.setStructures(env, list);
        save();
        return true;
    }

    /**
     * Takes a structure off the list and makes the land it stood on again.
     * @param env dimension. Its world must have been made.
     * @param index position of the structure in the list of structures
     * @return how many blocks changed. Completes on the main thread.
     */
    public CompletableFuture<Integer> removeStructure(Environment env, int index) {
        if (worlds.get(env) == null || busy || closing) {
            return CompletableFuture.failedFuture(new IllegalStateException(CANNOT_CHANGE));
        }
        List<PlacedStructure> list = new ArrayList<>(workshop.getStructures(env));
        PlacedStructure removed = list.remove(index);
        workshop.setStructures(env, list);
        save();
        return remake(env, removed.x(), removed.z(), reach(removed));
    }

    /**
     * @return the game's names for the whole structures it can build, without a namespace
     */
    public static List<String> getWholeStructureIds() {
        return RegistryAccess.registryAccess().getRegistry(RegistryKey.STRUCTURE).stream()
                .map(s -> RegistryAccess.registryAccess().getRegistry(RegistryKey.STRUCTURE).getKey(s))
                .filter(Objects::nonNull).map(NamespacedKey::getKey).sorted().toList();
    }

    /**
     * @param env dimension
     * @return the whole structures the game has built on the land, oldest first
     */
    public List<WholeStructure> getWholeStructures(Environment env) {
        return workshop == null ? List.of() : workshop.getWholeStructures(env);
    }

    /**
     * Has the game build a whole structure, such as a village, the way it does when it makes
     * a world: the pieces are chosen and fitted to the land by the game's own rules. The
     * land around the place is loaded first, which takes a few seconds.
     * @param env dimension. Its world must have been made.
     * @param id the game's name for the structure, for example village_plains
     * @param x block x
     * @param y block y. The game decides the height of most structures itself.
     * @param z block z
     * @return the structure that was built. Completes on the main thread, with an error if
     *         the game would not build it there.
     */
    public CompletableFuture<WholeStructure> placeWhole(Environment env, String id, int x, int y, int z) {
        World world = worlds.get(env);
        NamespacedKey key = NamespacedKey.fromString(id.toLowerCase(Locale.ENGLISH));
        Structure structure = key == null ? null
                : RegistryAccess.registryAccess().getRegistry(RegistryKey.STRUCTURE).get(key);
        if (world == null || busy || closing || structure == null) {
            return CompletableFuture.failedFuture(new IllegalStateException(
                    structure == null ? "There is no structure called " + id : CANNOT_CHANGE));
        }
        busy = true;
        Workshop w = workshop;
        List<int[]> held = new ArrayList<>();
        List<CompletableFuture<Chunk>> chunks = hold(world, x >> 4, z >> 4, held);
        CompletableFuture<WholeStructure> result = new CompletableFuture<>();
        result.whenComplete((s, error) -> {
            busy = false;
            held.forEach(c -> world.removePluginChunkTicket(c[0], c[1], addon.getPlugin()));
        });
        CompletableFuture.allOf(chunks.toArray(CompletableFuture[]::new))
                .whenComplete((v, error) -> Bukkit.getScheduler().runTask(addon.getPlugin(), () -> {
                    if (error != null || workshop != w || worlds.get(env) != world) {
                        result.completeExceptionally(error != null ? error : new IllegalStateException(CANNOT_CHANGE));
                        return;
                    }
                    build(w, env, world, key, new int[] { x, y, z }, held, result);
                }));
        return result;
    }

    /**
     * Has the game build the structure and works out where it put it. The game does not
     * say, so the land is compared with how it was. Call on the main thread with the land
     * loaded.
     */
    private void build(Workshop w, Environment env, World world, NamespacedKey structure, int[] at,
            List<int[]> chunks, CompletableFuture<WholeStructure> result) {
        String id = structure.getKey();
        Map<Long, ChunkSnapshot> before = snapshots(world, chunks);
        // The game builds on bare ground when it makes a world. Here it would take grass and
        // flowers for the ground and lay its paths on top of them, so they are taken off first.
        List<SurfacePlants.Plant> plants = SurfacePlants.find(before.values(), world.getMinHeight(),
                world.getMaxHeight());
        SurfacePlants.clear(world, plants);
        // The monsters that come with the structure are noted and taken out: a box makes
        // them again. The ones that were already in the world belong to the land.
        List<WholeStructure.Mob> monsters = new ArrayList<>();
        Set<UUID> already = new HashSet<>();
        world.getEntities().forEach(e -> already.add(e.getUniqueId()));
        Level before0 = quieten(Level.ERROR);
        try {
            // There is no other way to ask the game to do this than its own command
            Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "execute in " + world.getKey()
                    + " run place structure " + structure + " " + at[0] + " " + at[1] + " " + at[2]);
            for (Entity e : world.getEntities()) {
                if (e instanceof Enemy && !already.contains(e.getUniqueId())) {
                    monsters.add(new WholeStructure.Mob(e.getType().getKey().getKey(), e.getLocation().getBlockX(),
                            e.getLocation().getBlockY(), e.getLocation().getBlockZ()));
                    e.remove();
                }
            }
        } finally {
            quieten(before0);
            // Back go the plants, wherever nothing was built
            int back = SurfacePlants.restore(world, plants);
            addon.log("Took " + plants.size() + " plants off the land for " + id + " and put " + back + " back");
        }
        Map<Long, ChunkSnapshot> after = snapshots(world, chunks);
        int minY = world.getMinHeight();
        int maxY = world.getMaxHeight();
        Bukkit.getScheduler().runTaskAsynchronously(addon.getPlugin(), () -> {
            int[] box = LandDiff.changed(before, after, minY, maxY);
            Bukkit.getScheduler().runTask(addon.getPlugin(), () -> {
                if (box == null) {
                    result.completeExceptionally(new IllegalStateException("The game would not build " + id + " there"));
                    return;
                }
                WholeStructure whole = new WholeStructure(id, box[0], box[1], box[2], box[3], box[4], box[5],
                        monsters.stream().filter(m -> m.x() >= box[0] && m.x() <= box[3] && m.z() >= box[2]
                                && m.z() <= box[5]).toList());
                if (workshop == w) {
                    List<WholeStructure> list = new ArrayList<>(w.getWholeStructures(env));
                    list.add(whole);
                    w.setWholeStructures(env, list);
                    save();
                }
                result.complete(whole);
            });
        });
    }

    /**
     * Loads the land around a chunk and holds it there.
     * @param held filled with the chunks that are held, so that they can be let go
     * @return the chunks as they load
     */
    private List<CompletableFuture<Chunk>> hold(World world, int chunkX, int chunkZ, List<int[]> held) {
        List<CompletableFuture<Chunk>> chunks = new ArrayList<>();
        for (int cx = chunkX - WHOLE_REACH; cx <= chunkX + WHOLE_REACH; cx++) {
            for (int cz = chunkZ - WHOLE_REACH; cz <= chunkZ + WHOLE_REACH; cz++) {
                world.addPluginChunkTicket(cx, cz, addon.getPlugin());
                held.add(new int[] { cx, cz });
                chunks.add(world.getChunkAtAsync(cx, cz));
            }
        }
        return chunks;
    }

    /**
     * Building a structure on finished land makes the game warn, once for every block that
     * would have been tidied up later in a new chunk ("Trying to mark a block for post
     * processing"), which can be hundreds of lines. They mean nothing here, so they are
     * turned off while the game builds.
     * @param level the level to log chunk messages at, or null to leave it
     * @return the level it was at, or null if it could not be changed
     */
    private static Level quieten(@Nullable Level level) {
        if (level == null) {
            return null;
        }
        try {
            Level was = LogManager.getLogger(CHUNK_LOGGER).getLevel();
            // The server has this class, but it is not something a plugin is built against
            Class.forName("org.apache.logging.log4j.core.config.Configurator")
                    .getMethod("setLevel", String.class, Level.class).invoke(null, CHUNK_LOGGER, level);
            return was;
        } catch (ReflectiveOperationException | RuntimeException _) {
            return null;
        }
    }

    private static Map<Long, ChunkSnapshot> snapshots(World world, List<int[]> chunks) {
        Map<Long, ChunkSnapshot> map = new HashMap<>();
        chunks.forEach(c -> map.put(LandDiff.key(c[0], c[1]),
                world.getChunkAt(c[0], c[1]).getChunkSnapshot(true, false, false)));
        return map;
    }

    /**
     * Takes a whole structure away: the land it stood on is made again as the seed has it.
     * @param env dimension. Its world must have been made.
     * @param index position of the structure in the list of whole structures
     * @return how many blocks changed. Completes on the main thread.
     */
    public CompletableFuture<Integer> removeWhole(Environment env, int index) {
        if (worlds.get(env) == null || busy || closing) {
            return CompletableFuture.failedFuture(new IllegalStateException(CANNOT_CHANGE));
        }
        List<WholeStructure> list = new ArrayList<>(workshop.getWholeStructures(env));
        WholeStructure removed = list.remove(index);
        workshop.setWholeStructures(env, list);
        save();
        return remake(env, removed.centreX(), removed.centreZ(), removed.reach());
    }

    /**
     * Lists the structures as a structures file has them: places are measured from the
     * middle of the box. Structures outside the box are left out, which happens when the
     * middle is moved after they were placed.
     * @return the list, with a section for each dimension that has structures
     */
    public YamlConfiguration getStructuresConfig() {
        YamlConfiguration config = new YamlConfiguration();
        if (workshop == null) {
            return config;
        }
        int distance = addon.getSettings().getIslandDistance();
        for (Environment env : List.of(Environment.NORMAL, Environment.NETHER)) {
            int[] origin = origin(workshop.getCentre(env));
            String name = env.name().toLowerCase(Locale.ENGLISH);
            for (PlacedStructure s : workshop.getStructures(env)) {
                if (Math.abs(s.x() - origin[0]) <= distance && Math.abs(s.z() - origin[1]) <= distance) {
                    config.set(name + "." + s.key(origin[0], origin[1]), s.value());
                }
            }
            // Whole structures are part of the land. What is listed is where each is and the
            // monsters that live in it.
            List<WholeStructure> inBox = workshop.getWholeStructures(env).stream()
                    .filter(s -> Math.abs(s.centreX() - origin[0]) <= distance
                            && Math.abs(s.centreZ() - origin[1]) <= distance)
                    .toList();
            if (!inBox.isEmpty()) {
                config.set(WHOLE + "." + name, inBox.stream().map(s -> s.zone(origin[0], origin[1])).toList());
                config.set(MOBS + "." + name,
                        inBox.stream().flatMap(s -> s.mobLines(origin[0], origin[1]).stream()).toList());
            }
        }
        return config;
    }

    /**
     * Reads one dimension of a structures file.
     */
    private static List<PlacedStructure> readStructures(YamlConfiguration config, Environment env, int[] centre) {
        var section = config.getConfigurationSection(env.name().toLowerCase(Locale.ENGLISH));
        if (section == null) {
            return List.of();
        }
        int[] origin = origin(centre);
        List<PlacedStructure> list = new ArrayList<>();
        for (String key : section.getKeys(false)) {
            PlacedStructure s = PlacedStructure.of(key, section.getString(key, ""), origin[0], origin[1]);
            if (s != null) {
                list.add(s);
            }
        }
        return list;
    }

    /**
     * Reads the whole structures of one dimension from a structures file, each with the
     * monsters that are inside it.
     */
    static List<WholeStructure> readWholeStructures(YamlConfiguration config, Environment env, int[] centre) {
        String name = env.name().toLowerCase(Locale.ENGLISH);
        int[] origin = origin(centre);
        List<WholeStructure.Mob> mobs = new ArrayList<>();
        for (String line : config.getStringList(MOBS + "." + name)) {
            String[] p = line.split(",");
            try {
                mobs.add(new WholeStructure.Mob(p[0].strip(), Integer.parseInt(p[1].strip()) + origin[0],
                        Integer.parseInt(p[2].strip()), Integer.parseInt(p[3].strip()) + origin[1]));
            } catch (NumberFormatException | ArrayIndexOutOfBoundsException _) {
                // Not a monster
            }
        }
        List<WholeStructure> list = new ArrayList<>();
        for (String zone : config.getStringList(WHOLE + "." + name)) {
            WholeStructure bare = WholeStructure.ofZone(zone, origin[0], origin[1], List.of());
            if (bare != null) {
                list.add(WholeStructure.ofZone(zone, origin[0], origin[1],
                        mobs.stream().filter(m -> bare.contains(m.x(), m.z())).toList()));
            }
        }
        return list;
    }

    /**
     * The middle of a box in the game world is the corner of a chunk, so that is the place
     * structures are measured from here too.
     */
    private static int[] origin(int[] centre) {
        return new int[] { (centre[0] >> 4) << 4, (centre[1] >> 4) << 4 };
    }

    /**
     * Places a structure in a world, without its mobs. Call on the main thread.
     * @return false if there is no such structure
     */
    private boolean put(World world, PlacedStructure s) {
        org.bukkit.structure.Structure structure = load(s);
        if (structure == null) {
            addon.logWarning("There is no structure called " + s.name());
            return false;
        }
        Location at = new Location(world, s.x(), s.y(), s.z());
        structure.place(at, false, s.rotation(), s.mirror(), -1, 1F, new Random());
        NewAreaListener.removeJigsaw(
                new StructureRecord(s.name(), NamespacedKey.MINECRAFT + ":" + s.name(), at, s.rotation(), s.mirror(), true, Map.of()));
        return true;
    }

    private static org.bukkit.structure.@Nullable Structure load(PlacedStructure s) {
        NamespacedKey key = NamespacedKey.fromString(s.name());
        return key == null ? null : Bukkit.getStructureManager().loadStructure(key);
    }

    /**
     * @return how far the structure can reach from where it starts, whichever way it is turned
     */
    private static int reach(PlacedStructure s) {
        org.bukkit.structure.Structure structure = load(s);
        return structure == null ? DEFAULT_REACH
                : Math.max(structure.getSize().getBlockX(), structure.getSize().getBlockZ());
    }

    /**
     * Finds the structure that a block belongs to. Whole structures are looked at first,
     * smallest first, because a small one can stand inside the box of a large one.
     * @param env dimension
     * @param x block x in the workshop world
     * @param y block y
     * @param z block z
     * @return the number of the structure as {@code /boxadmin areas structures} lists it,
     *         single ones first, or 0 if the block is in none
     */
    public int getStructureAt(Environment env, int x, int y, int z) {
        List<PlacedStructure> singles = getStructures(env);
        List<WholeStructure> wholes = getWholeStructures(env);
        int best = 0;
        long bestVolume = Long.MAX_VALUE;
        for (int i = 0; i < wholes.size(); i++) {
            WholeStructure w = wholes.get(i);
            long volume = (long) (w.maxX() - w.minX() + 1) * (w.maxY() - w.minY() + 1) * (w.maxZ() - w.minZ() + 1);
            if (w.contains(x, y, z, LOOK_MARGIN) && volume < bestVolume) {
                best = singles.size() + i + 1;
                bestVolume = volume;
            }
        }
        if (best > 0) {
            return best;
        }
        // A single structure may be turned, so anything within its reach of where it starts counts
        long nearest = Long.MAX_VALUE;
        for (int i = 0; i < singles.size(); i++) {
            PlacedStructure s = singles.get(i);
            org.bukkit.structure.Structure structure = load(s);
            int reach = reach(s);
            int height = structure == null ? DEFAULT_REACH : structure.getSize().getBlockY();
            long dx = (long) x - s.x();
            long dz = (long) z - s.z();
            if (Math.abs(dx) <= reach && Math.abs(dz) <= reach && y >= s.y() - LOOK_MARGIN
                    && y <= s.y() + height + LOOK_MARGIN && dx * dx + dz * dz < nearest) {
                best = i + 1;
                nearest = dx * dx + dz * dz;
            }
        }
        return best;
    }

    /**
     * Puts the listed structures in a world that does not have them yet, which is so when
     * work starts from an area. The land under each is loaded first, without stopping the
     * server.
     */
    private void showStructures(Workshop w, Environment env, World world) {
        List<CompletableFuture<Void>> all = new ArrayList<>();
        for (PlacedStructure s : w.getStructures(env)) {
            int reach = reach(s);
            List<CompletableFuture<?>> chunks = new ArrayList<>();
            for (int x = (s.x() - reach) >> 4; x <= (s.x() + reach) >> 4; x++) {
                for (int z = (s.z() - reach) >> 4; z <= (s.z() + reach) >> 4; z++) {
                    chunks.add(world.getChunkAtAsync(x, z));
                }
            }
            all.add(CompletableFuture.allOf(chunks.toArray(CompletableFuture[]::new)).thenRun(() -> {
                if (workshop == w && worlds.get(env) == world) {
                    put(world, s);
                }
            }));
        }
        CompletableFuture.allOf(all.toArray(CompletableFuture[]::new)).whenComplete((v, error) -> {
            if (error != null) {
                addon.logError("Could not put the structures in the workshop: " + error);
            } else if (workshop == w) {
                w.setToShow(env, false);
                save();
            }
        });
    }

    /**
     * Finds which biomes the box has in a dimension. The land of the box is generated if it
     * has not been, which takes a while.
     * @param env dimension. Its world must have been made.
     * @param progress told the percentage done as it goes up
     * @return a survey that holds the biomes. Completes on the main thread.
     */
    public CompletableFuture<LandSurvey> surveyBiomes(Environment env, IntConsumer progress) {
        World world = worlds.get(env);
        if (world == null || closing) {
            return CompletableFuture.failedFuture(new IllegalStateException("There is no world to look at"));
        }
        int[] centre = workshop.getCentre(env);
        return new BiomeSurveyor(world, centre[0], centre[1], addon.getSettings().getIslandDistance(), progress).run();
    }

    /**
     * Worlds that land was being generated in when the server stopped are no use any more.
     */
    private void deleteScratchWorlds() {
        World overWorld = addon.getOverWorld();
        File[] left = overWorld == null ? null
                : overWorld.getWorldFolder().listFiles((dir, name) -> name.startsWith(WORLD) && name.contains(SCRATCH));
        if (left != null && left.length > 0) {
            Bukkit.getScheduler().runTaskAsynchronously(addon.getPlugin(), () -> List.of(left).forEach(this::delete));
        }
    }

    /**
     * Takes a player to the middle of the workshop.
     * @param player player
     * @param env dimension
     * @return true once the player is there, false if they could not be taken
     */
    public CompletableFuture<Boolean> enter(Player player, Environment env) {
        World world = getWorld(env);
        if (world == null) {
            return CompletableFuture.completedFuture(false);
        }
        int[] centre = workshop.getCentre(env);
        return world.getChunkAtAsync(centre[0] >> 4, centre[1] >> 4)
                .thenCompose(chunk -> player.teleportAsync(standingPlace(world, centre[0], centre[1])))
                .thenApply(ok -> {
                    if (Boolean.TRUE.equals(ok)) {
                        // The marker is sent after the player has the chunk, or it would be overwritten
                        Bukkit.getScheduler().runTaskLater(addon.getPlugin(), () -> {
                            showCentre(player, true);
                            showStarter(player);
                        }, 10L);
                    }
                    return ok;
                });
    }

    /**
     * Looks for places that could be the middle of every box. The seed's biomes are searched
     * first, which needs no land. The chosen biomes are then laid out around every place
     * found, and the land at each is generated and scored, one at a time. Players in the
     * workshop are told as each one is ready.
     */
    private void scan(Workshop w, World world, AbstractSeedBiomeProvider provider) {
        if (!w.getSpots().isEmpty()) {
            // Carry on where the server stopped
            scoreNext(w, world, false);
            return;
        }
        BiomeProvider vanilla = world.vanillaBiomeProvider();
        int seaLevel = world.getSeaLevel();
        int land = addon.getSettings().getIslandDistance();
        int[] start = w.getCentre(Environment.NORMAL);
        SpotFinder finder = new SpotFinder((x, z) -> vanilla.getBiome(world, x, seaLevel, z).getKey().getKey(), land);
        // A box that is given a tree can start where there are none
        finder.setNeedWood(!getBounty(w).hasWood());
        Bukkit.getScheduler().runTaskAsynchronously(addon.getPlugin(), () -> {
            // The place the workshop starts at is always the first choice. The others are kept
            // far enough from it, and from each other, that their biomes do not overlap.
            List<Workshop.Spot> found = new ArrayList<>();
            found.add(unscored(finder.at(start[0], start[1])));
            long apart = land * 4L;
            for (Candidate c : finder.find(SCAN_RADIUS, SCAN_STEP, SCAN_SPOTS, land * 4)) {
                long dx = (long) c.x() - start[0];
                long dz = (long) c.z() - start[1];
                if (dx * dx + dz * dz >= apart * apart) {
                    found.add(unscored(c));
                }
            }
            Bukkit.getScheduler().runTask(addon.getPlugin(), () -> {
                if (workshop != w || closing) {
                    return;
                }
                w.setSpots(found);
                save();
                provider.setCentres(found.stream().map(s -> new int[] { s.x(), s.z() }).toList());
                scoreNext(w, world, false);
            });
        });
    }

    /**
     * Looks for places in the Nether that give the box a fortress. A fortress cannot be
     * placed like other structures, so it has to come with the land. The fortresses of the
     * seed are found, the land around each is generated, and a place is picked on open
     * ground just clear of a blaze spawner. The place the Nether started with is looked at
     * too and is always first in the list. Nothing is saved until every place has been
     * looked at, so a search that is cut short starts again.
     */
    private void scanNether(Workshop w, World world, AbstractSeedBiomeProvider provider) {
        int[] start = w.getCentre(Environment.NETHER);
        List<int[]> fortresses = FortressFinder.locate(world);
        // The biomes are laid out around the start and around every fortress, and stay that way
        // unless they are so close that the layouts would cut into each other
        List<int[]> layout = new ArrayList<>();
        layout.add(start);
        long apart = addon.getSettings().getIslandDistance() * 4L;
        for (int[] f : fortresses) {
            int[] at = { f[0] << 4, f[1] << 4 };
            if (layout.stream().allMatch(c -> Math.hypot((double) c[0] - at[0], (double) c[1] - at[1]) >= apart)) {
                layout.add(at);
            }
        }
        w.setNetherLayout(layout);
        save();
        provider.setCentres(layout);
        List<Workshop.Spot> found = new ArrayList<>();
        FortressFinder.look(addon.getPlugin(), world, start[0] >> 4, start[1] >> 4, false)
                .whenComplete((land, error) -> {
                    if (workshop != w || closing) {
                        return;
                    }
                    found.add(error == null
                            ? netherSpot(world, land.measure(start[0], start[1]),
                                    land.nearestSpawner(start[0], start[1]))
                            : netherSpot(world, new FortressSpot.Spot(start[0], start[1], Integer.MAX_VALUE,
                                    Integer.MAX_VALUE), null));
                    lookAtFortress(w, world, fortresses, 0, found);
                });
    }

    private void lookAtFortress(Workshop w, World world, List<int[]> fortresses, int index, List<Workshop.Spot> found) {
        if (index >= fortresses.size()) {
            // The start stays first. The rest are in order of how soon the box reaches a spawner.
            found.subList(1, found.size()).sort(Comparator.comparingInt(Workshop.Spot::score).reversed());
            w.setNetherSpots(found);
            save();
            tell(SPOTS_PREFIX + "nether-finished", found.size(), found.size());
            return;
        }
        int[] fortress = fortresses.get(index);
        FortressFinder.look(addon.getPlugin(), world, fortress[0], fortress[1], false).whenComplete((land, error) -> {
            if (workshop != w || closing) {
                return;
            }
            if (error != null) {
                addon.logError("Could not generate the fortress at chunk " + fortress[0] + "," + fortress[1] + ": " + error);
            } else {
                land.choose().filter(s -> found.stream().noneMatch(f -> f.x() == s.x() && f.z() == s.z()))
                        .ifPresent(s -> found.add(netherSpot(world, s, land.nearestSpawner(s.x(), s.z()))));
            }
            lookAtFortress(w, world, fortresses, index + 1, found);
        });
    }

    /**
     * Writes up a place in the Nether. The score is highest when the box reaches a blaze
     * spawner soon. A fortress is often walled in by netherrack or well above or below the
     * place, so the write-up says which way the nearest spawner is and where.
     * @param world the Nether
     * @param spot the place
     * @param spawner block x, z and y of the nearest blaze spawner, or null if there is none
     */
    static Workshop.Spot netherSpot(World world, FortressSpot.Spot spot, @Nullable int[] spawner) {
        String biome = world.getBiome(spot.x(), NETHER_FLOOR + 32, spot.z()).getKey().getKey();
        if (spawner == null || spot.spawnerSize() == Integer.MAX_VALUE) {
            return new Workshop.Spot(spot.x(), spot.z(), biome, 0,
                    spot.fortressSize() == Integer.MAX_VALUE ? "no fortress nearby"
                            : "fortress at size " + spot.fortressSize() + ", but no blaze spawner nearby");
        }
        int blocks = (int) Math.round(Math.hypot((double) spawner[0] - spot.x(), (double) spawner[1] - spot.z()));
        return new Workshop.Spot(spot.x(), spot.z(), biome, Math.max(1, 100 - spot.spawnerSize() / 2),
                "fortress at size " + spot.fortressSize() + ", blaze spawner at size " + spot.spawnerSize() + ": "
                        + blocks + " blocks " + compass(spawner[0] - spot.x(), spawner[1] - spot.z()) + " at "
                        + spawner[0] + "," + spawner[2] + "," + spawner[1]);
    }

    /**
     * @param dx blocks east
     * @param dz blocks south
     * @return the compass point that way, for example north-east
     */
    static String compass(int dx, int dz) {
        String[] points = { "east", "south-east", "south", "south-west", "west", "north-west", "north", "north-east" };
        return points[Math.floorMod((int) Math.round(Math.atan2(dz, dx) / (Math.PI / 4)), 8)];
    }

    /**
     * Works out what a new box of the area being worked on will be given: the starter
     * blueprint of the area the work started from, or of the default area for a new one.
     */
    private StarterBounty getBounty(Workshop w) {
        Area area = w.getArea() == null ? null : addon.getAreas().getArea(w.getArea());
        return new BoxHeight(addon).getBounty(area == null ? addon.getAreas().getDefaultArea() : area,
                StarterBounty.NEAR_SIGN);
    }

    private static Workshop.Spot unscored(Candidate c) {
        return new Workshop.Spot(c.x(), c.z(), c.biome(), -1, "");
    }

    /**
     * Scores the next place that has not been looked at yet.
     * @param told true if players have been told about a place since the scan last began
     */
    private void scoreNext(Workshop w, World world, boolean told) {
        List<Workshop.Spot> spots = w.getSpots();
        int index = 0;
        while (index < spots.size() && spots.get(index).scored()) {
            index++;
        }
        if (index == spots.size()) {
            if (told) {
                tell(SPOTS_PREFIX + "finished", spots.size(), spots.size());
            }
            return;
        }
        int i = index;
        Workshop.Spot spot = spots.get(i);
        SpotScorer.score(addon.getPlugin(), world, spot.x(), spot.z(), false, getBounty(w)).whenComplete((score, error) -> {
            if (workshop != w || closing) {
                return;
            }
            if (error != null) {
                addon.logError("Could not generate the land at " + spot.x() + "," + spot.z() + ": " + error);
            }
            w.setSpot(i, new Workshop.Spot(spot.x(), spot.z(), spot.biome(), error == null ? score.score() : 0,
                    error == null ? score.describe() : "?"));
            save();
            tell(SPOTS_PREFIX + FOUND, i + 1, spots.size());
            scoreNext(w, world, true);
        });
    }

    /**
     * Tells everyone in the workshop how the search is going. Chat is only used for the
     * first place and the last; the ones in between are shown above the hotbar.
     */
    private void tell(String message, int number, int total) {
        String label = addon.getAdminCommand().map(CompositeCommand::getTopLabel).orElse("boxadmin");
        for (World world : worlds.values()) {
            for (Player p : world.getPlayers()) {
                User user = User.getInstance(p);
                if (message.endsWith(FOUND) && number > 1) {
                    p.sendActionBar(user.getTranslationAsComponent(SPOTS_PREFIX + "progress", TextVariables.NUMBER,
                            String.valueOf(number), TOTAL, String.valueOf(total)));
                } else {
                    user.sendMessage(message, TextVariables.NUMBER, String.valueOf(number), TOTAL,
                            String.valueOf(total), TextVariables.LABEL, label);
                }
            }
        }
    }

    /**
     * Makes a place the middle of every box and takes the player there.
     * @param player player who picked it, or null if it was picked from the console
     * @param index position of the place in the list of places found
     * @return true once the player is there, false if there is no such place
     */
    public CompletableFuture<Boolean> select(@Nullable Player player, int index) {
        return select(player, Environment.NORMAL, index);
    }

    /**
     * Makes a place the middle of a dimension of every box and takes the player there.
     * @param player player who picked it, or null if it was picked from the console
     * @param env dimension
     * @param index position of the place in the list of places found for the dimension
     * @return true once the player is there, false if there is no such place
     */
    public CompletableFuture<Boolean> select(@Nullable Player player, Environment env, int index) {
        Workshop w = workshop;
        List<Workshop.Spot> spots = w == null ? List.of() : w.getSpots(env);
        if (w == null || closing || index < 0 || index >= spots.size() || !spots.get(index).scored()) {
            return CompletableFuture.completedFuture(false);
        }
        w.setCentre(env, spots.get(index).x(), spots.get(index).z());
        save();
        // The console can pick a place but cannot go there
        return player == null ? CompletableFuture.completedFuture(true) : enter(player, env);
    }

    /**
     * @param env dimension
     * @return the name of the blueprint a new box of the area being worked on is given in
     *         that dimension: the one chosen in the workshop, or else that of the area the
     *         work started from, or else the usual one. Null if there is none.
     */
    @Nullable
    public String getBlueprintName(Environment env) {
        if (workshop == null) {
            return null;
        }
        String chosen = workshop.getBlueprint(env);
        if (chosen != null) {
            return chosen;
        }
        Area area = workshop.getArea() == null ? null : addon.getAreas().getArea(workshop.getArea());
        return new BoxHeight(addon).getBlueprintName(area == null ? addon.getAreas().getDefaultArea() : area, env);
    }

    /**
     * Chooses the blueprint that new boxes of the area being worked on are given.
     * @param env dimension
     * @param name name of a blueprint, or null to go back to the usual one
     */
    public void setBlueprint(Environment env, @Nullable String name) {
        if (workshop != null) {
            workshop.setBlueprint(env, name);
            Workshop.Starter starter = workshop.getStarter(env);
            if (name != null && starter != null && starter.simple()) {
                // The box still starts there, with the blueprint instead of the simple starter
                workshop.setStarter(env, starter.withBlueprint());
            }
            save();
        }
    }

    /**
     * Shows a player the blueprint where a new box would get it, with blocks that only they
     * can see. Nothing in the world changes. The blocks go when the player touches them or
     * comes back to the land later.
     * @param player player in a workshop world, in a dimension where a place has been picked
     * @return how many blocks were shown, or -1 if there is nothing to show
     */
    public int showBlueprint(Player player) {
        World world = player.getWorld();
        Environment env = world.getEnvironment();
        if (workshop == null || !isWorkshopWorld(world) || !hasMiddle(env) || getWorld(Environment.NORMAL) == null) {
            return -1;
        }
        Blueprint bp = getBlueprint(env, "preview");
        if (bp == null) {
            return -1;
        }
        int[] origin = origin(env);
        Vector bedrock = bp.getBedrock() == null ? new Vector(0, 0, 0) : bp.getBedrock();
        Map<io.papermc.paper.math.Position, BlockData> ghost = new HashMap<>();
        for (Map<Vector, BlueprintBlock> blocks : List.of(nullToEmpty(bp.getBlocks()), nullToEmpty(bp.getAttached()))) {
            blocks.forEach((at, block) -> {
                try {
                    ghost.put(io.papermc.paper.math.Position.block(origin[0] + at.getBlockX() - bedrock.getBlockX(),
                            origin[1] + at.getBlockY() - bedrock.getBlockY(),
                            origin[2] + at.getBlockZ() - bedrock.getBlockZ()),
                            Bukkit.createBlockData(block.getBlockData()));
                } catch (IllegalArgumentException _) {
                    // A block this version of the game does not have
                }
            });
        }
        player.sendMultiBlockChange(ghost);
        return ghost.size();
    }

    /**
     * The End always has a middle: its main island.
     */
    private boolean hasMiddle(Environment env) {
        return env == Environment.THE_END || workshop.hasCentre(env);
    }

    /**
     * Gets the blueprint a new box of the area being worked on is given in a dimension.
     * @param env dimension
     * @param name the name to give a starter that is made on the spot
     * @return the simple starter if one was made there, or else the blueprint chosen for the
     *         area. Null if there is none.
     */
    @Nullable
    public Blueprint getBlueprint(Environment env, String name) {
        if (workshop == null) {
            return null;
        }
        Workshop.Starter starter = workshop.getStarter(env);
        if (starter != null && starter.simple()) {
            int[] origin = origin(env);
            return StarterMaker.build(name, starter, origin[0], origin[1], origin[2]);
        }
        String chosen = getBlueprintName(env);
        return chosen == null ? null : new BoxHeight(addon).getBlueprint(chosen);
    }

    /**
     * Works out where a new box's blueprint is pasted, in the blocks of a workshop world.
     * A box has one such place: the same x and z from the middle and the same height in
     * every dimension, set by where the box starts in the overworld.
     * @param env dimension
     * @return block x, height and block z
     */
    public int[] origin(Environment env) {
        if (workshop == null) {
            return new int[] { 0, addon.getSettings().getIslandHeight(), 0 };
        }
        BoxStart start = getBoxStart();
        // In the game the middle of a box is the corner of a chunk
        int[] centre = origin(workshop.getCentre(env));
        if (start != null) {
            return new int[] { centre[0] + start.dx(), start.y(), centre[1] + start.dz() };
        }
        World overWorld = getWorld(Environment.NORMAL);
        return new int[] { centre[0], overWorld == null ? addon.getSettings().getIslandHeight()
                : boxHeight(new BoxHeight(addon), overWorld), centre[1] };
    }

    /**
     * @return where a new box of the area being worked on starts, measured from the middle
     *         of its land, or null if nothing has been said about it, in which case it starts
     *         in the middle at the height its blueprint and its land give
     */
    @Nullable
    public BoxStart getBoxStart() {
        if (workshop == null) {
            return null;
        }
        Workshop.Starter first = workshop.getStarter(Environment.NORMAL);
        boolean made = List.of(Environment.NETHER, Environment.THE_END).stream().map(workshop::getStarter)
                .anyMatch(s -> s != null && s.simple());
        World overWorld = getWorld(Environment.NORMAL);
        if (first == null) {
            // A starter made in another dimension is measured from the box's height, so the
            // height has to be fixed
            return made && overWorld != null ? new BoxStart(0, boxHeight(new BoxHeight(addon), overWorld), 0) : null;
        }
        int[] centre = origin(workshop.getCentre(Environment.NORMAL));
        // A blueprint someone built is pasted so that its spawn sign is at the player's feet
        int y = first.simple() ? first.y() : first.y() - signAboveBedrock();
        int[] at = startOf(first);
        return new BoxStart(at[0] - centre[0], y, at[1] - centre[1]);
    }

    /**
     * A box of size s reaches from s blocks below its start to s - 1 above it, so the
     * smallest box is the start block and the one to its north and west. A chest to the
     * south or east of the player would be just outside it. The start is then the chest's
     * block, which puts both in the box.
     * @param starter where the player stands and where the chest is
     * @return block x and z of the start of the box
     */
    static int[] startOf(Workshop.Starter starter) {
        if (!starter.simple() || !starter.chest()) {
            return new int[] { starter.x(), starter.z() };
        }
        return new int[] { Math.max(starter.x(), starter.chestX()), Math.max(starter.z(), starter.chestZ()) };
    }

    /**
     * @return how far the spawn sign of the overworld blueprint is above its bedrock, or 0
     *         if it has no sign
     */
    private int signAboveBedrock() {
        String name = getBlueprintName(Environment.NORMAL);
        Blueprint bp = name == null ? null : new BoxHeight(addon).getBlueprint(name);
        Vector sign = bp == null ? null : BoxHeight.getSpawnSign(bp);
        if (sign == null) {
            return 0;
        }
        return sign.getBlockY() - (bp.getBedrock() == null ? 0 : bp.getBedrock().getBlockY());
    }

    /**
     * Makes the place a player stands the middle of every box in the dimension they are in.
     * @param player a player in a workshop world
     * @param env dimension
     * @param x block x
     * @param z block z
     */
    public void setCentre(@Nullable Player player, Environment env, int x, int z) {
        if (workshop == null || closing) {
            return;
        }
        workshop.setCentre(env, x, z);
        // A start that is no longer in the box cannot be kept
        Workshop.Starter starter = workshop.getStarter(env);
        if (starter != null && !isInBox(env, starter.x(), starter.z())) {
            workshop.setStarter(env, null);
        }
        save();
        if (player != null && player.getWorld().equals(worlds.get(env))) {
            showCentre(player, true);
        }
    }

    /**
     * @param env dimension
     * @param x block x in the workshop world
     * @param z block z
     * @return true if the block is in the land of the box
     */
    public boolean isInBox(Environment env, int x, int z) {
        if (workshop == null || !hasMiddle(env)) {
            return false;
        }
        int[] centre = workshop.getCentre(env);
        int distance = addon.getSettings().getIslandDistance();
        return Math.abs(x - centre[0]) < distance && Math.abs(z - centre[1]) < distance;
    }

    /**
     * Makes the place a player stands the place a new box starts, in the dimension they are in.
     * @param player a player in a workshop world, standing in the land of the box
     * @param simple true to give new boxes a starter made on the spot, false to keep the
     *               blueprint chosen for the area and only start here
     * @param chest true to put a chest in front of the player. Only for a simple starter.
     * @param fill true to put the welcome book in the chest, and the means to grow a tree if
     *             the land has none nearby
     * @return the start, or null if the player is not in the land of the box
     */
    public Workshop.@Nullable Starter makeStart(Player player, boolean simple, boolean chest, boolean fill) {
        World world = player.getWorld();
        Environment env = world.getEnvironment();
        Location at = player.getLocation();
        int x = at.getBlockX();
        int y = at.getBlockY();
        int z = at.getBlockZ();
        if (workshop == null || closing || !isWorkshopWorld(world) || !isInBox(env, x, z)) {
            return null;
        }
        String facing = StarterMaker.facing(at.getYaw());
        org.bukkit.block.BlockFace face = StarterMaker.face(facing);
        int chestX = x + face.getModX();
        int chestZ = z + face.getModZ();
        // The chest stands on the ground in front of the player: a step up or down if need be
        int chestY = y;
        if (!world.getBlockAt(chestX, chestY, chestZ).isPassable() && world.getBlockAt(chestX, y + 1, chestZ).isPassable()) {
            chestY = y + 1;
        }
        while (chestY > y - 2 && world.getBlockAt(chestX, chestY - 1, chestZ).isPassable()) {
            chestY--;
        }
        Workshop.Starter starter = new Workshop.Starter(x, y, z, facing, simple, simple && chest, chestX, chestY, chestZ,
                Map.of());
        // Only the overworld's chest has anything that is needed: that is where a box begins
        if (simple && chest && fill && env == Environment.NORMAL) {
            int[] start = startOf(starter);
            starter = starter.withItems(StarterMaker.kit(hasWood(world, start[0], y, start[1])));
        }
        workshop.setStarter(env, starter);
        if (simple) {
            workshop.setBlueprint(env, null);
        }
        save();
        return starter;
    }

    /**
     * Puts iron and coal ore under the place a new box starts in the overworld, if a small
     * box would have too little. Does nothing when there is enough, so it can be called
     * again whenever the start or the land may have changed.
     * @return what was added
     */
    public StartVein.Added addStartOre() {
        World overWorld = getWorld(Environment.NORMAL);
        if (workshop == null || closing || overWorld == null || !workshop.hasCentre(Environment.NORMAL)) {
            return StartVein.Added.NONE;
        }
        int[] origin = origin(Environment.NORMAL);
        Workshop.Starter starter = workshop.getStarter(Environment.NORMAL);
        return StartVein.add(overWorld, origin[0], starter == null ? origin[1] : starter.y(), origin[2]);
    }

    /**
     * @param x block x of the start of a box
     * @param y height of the start
     * @param z block z
     * @return true if there is a log a player can reach from the start: one in the box as
     *         it is when it is new. A tree whose trunk is a block outside is no use to them.
     */
    private boolean hasWood(World world, int x, int y, int z) {
        int reach = Math.max(1, addon.getSettings().getIslandProtectionRange());
        for (int dx = -reach; dx < reach; dx++) {
            for (int dz = -reach; dz < reach; dz++) {
                for (int dy = -WOOD_DEPTH; dy <= WOOD_HEIGHT; dy++) {
                    if (Tag.LOGS.isTagged(world.getBlockAt(x + dx, y + dy, z + dz).getType())) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    /**
     * @param env dimension
     * @return the starter made on the spot there if it has a chest, or else null
     */
    public Workshop.@Nullable Starter getChestStarter(Environment env) {
        Workshop.Starter starter = workshop == null ? null : workshop.getStarter(env);
        return starter != null && starter.simple() && starter.chest() ? starter : null;
    }

    /**
     * @param block a block
     * @return true if the chest of the starter made on the spot goes there. The chest is
     *         not in the world: players are only shown it.
     */
    public boolean isStarterChest(Block block) {
        if (!isWorkshopWorld(block.getWorld())) {
            return false;
        }
        Workshop.Starter starter = getChestStarter(block.getWorld().getEnvironment());
        return starter != null && starter.chestX() == block.getX() && starter.chestY() == block.getY()
                && starter.chestZ() == block.getZ();
    }

    /**
     * Opens the chest of the starter made on the spot, in the dimension the player is in,
     * so that they can put in it what a new box is to be given. What is in it when they
     * close it is kept ({@link #setChest}).
     * @param player a player in a workshop world
     * @param title what the chest is called
     * @return false if there is no such chest there
     */
    public boolean openChest(Player player, Component title) {
        if (closing || !isWorkshopWorld(player.getWorld())) {
            return false;
        }
        Environment env = player.getWorld().getEnvironment();
        Workshop.Starter starter = getChestStarter(env);
        if (starter == null) {
            return false;
        }
        player.openInventory(new StarterChest(env, starter, title).getInventory());
        return true;
    }

    /**
     * Keeps what was put in a starter's chest.
     * @param chest the chest that was open
     * @return the starter with those things, or null if that chest is not the starter's
     *         any more: the start was moved or cleared while it was open
     */
    public Workshop.@Nullable Starter setChest(StarterChest chest) {
        Workshop.Starter starter = getChestStarter(chest.getEnv());
        Workshop.Starter opened = chest.getStarter();
        if (starter == null || starter.chestX() != opened.chestX() || starter.chestY() != opened.chestY()
                || starter.chestZ() != opened.chestZ()) {
            return null;
        }
        Workshop.Starter changed = starter.withItems(chest.contents());
        workshop.setStarter(chest.getEnv(), changed);
        save();
        return changed;
    }

    /**
     * Shows a player the starter made on the spot, if the dimension they are in has one.
     * @param player a player in a workshop world
     */
    public void showStarter(Player player) {
        Workshop.Starter starter = workshop == null ? null : workshop.getStarter(player.getWorld().getEnvironment());
        if (starter != null && starter.simple()) {
            showBlueprint(player);
        }
    }

    /**
     * Puts the start of new boxes back in the middle, in one dimension.
     * @param env dimension
     */
    public void clearStart(Environment env) {
        if (workshop != null) {
            workshop.setStarter(env, null);
            save();
        }
    }

    private static Map<Vector, BlueprintBlock> nullToEmpty(@Nullable Map<Vector, BlueprintBlock> map) {
        return map == null ? Map.of() : map;
    }

    /**
     * Works out the height a new box would have its middle at, which is where its blueprint
     * is pasted in every dimension: the overworld blueprint's spawn sign lands on the ground.
     */
    private int boxHeight(BoxHeight heights, World overWorld) {
        String name = getBlueprintName(Environment.NORMAL);
        Blueprint bp = name == null ? null : heights.getBlueprint(name);
        Vector sign = bp == null ? null : BoxHeight.getSpawnSign(bp);
        if (sign == null || !workshop.hasCentre(Environment.NORMAL)) {
            return addon.getSettings().getIslandHeight();
        }
        Vector bedrock = bp.getBedrock() == null ? new Vector(0, 0, 0) : bp.getBedrock();
        int[] centre = workshop.getCentre(Environment.NORMAL);
        int ground = groundHeight(overWorld, centre[0] + sign.getBlockX() - bedrock.getBlockX(),
                centre[1] + sign.getBlockZ() - bedrock.getBlockZ());
        return Math.max(overWorld.getMinHeight(), ground + 1 - (sign.getBlockY() - bedrock.getBlockY()));
    }

    /**
     * Shows a player where the middle of the box is, with a diamond block that only they can
     * see, and how far the box can reach, with a world border that only they can see.
     * Nothing is shown in a dimension where no place has been picked yet.
     * @param player player in a workshop world
     * @param border true to show the border, false to take it away
     */
    public void showCentre(Player player, boolean border) {
        World world = player.getWorld();
        if (workshop == null || !isWorkshopWorld(world) || !workshop.hasCentre(world.getEnvironment())) {
            player.setWorldBorder(null);
            return;
        }
        int[] centre = workshop.getCentre(world.getEnvironment());
        // A player who is far away does not have the land the marker goes on
        if (world.isChunkLoaded(centre[0] >> 4, centre[1] >> 4)) {
            player.sendBlockChange(
                    new Location(world, centre[0], groundHeight(world, centre[0], centre[1]), centre[1]),
                    Material.DIAMOND_BLOCK.createBlockData());
        }
        if (border) {
            WorldBorder limit = Bukkit.createWorldBorder();
            limit.setCenter(centre[0], centre[1]);
            limit.setSize(addon.getSettings().getIslandDistance() * 2D);
            limit.setWarningDistance(0);
            player.setWorldBorder(limit);
        } else {
            player.setWorldBorder(null);
        }
    }

    /**
     * Finds the ground at a place: the soil under any trees and the bed under any water.
     * @return y of the ground block
     */
    static int groundHeight(World world, int x, int z) {
        if (world.getEnvironment() == Environment.NETHER) {
            // The Nether has a roof, so look for a floor with room above it instead
            for (int y = NETHER_ROOF; y > NETHER_FLOOR; y--) {
                if (world.getBlockAt(x, y, z).getType().isSolid() && world.getBlockAt(x, y + 1, z).getType().isAir()
                        && world.getBlockAt(x, y + 2, z).getType().isAir()) {
                    return y;
                }
            }
            return 63;
        }
        int y = world.getHighestBlockYAt(x, z, HeightMap.OCEAN_FLOOR);
        // Go down through trees to the soil they grow in
        while (y > world.getMinHeight() && isTree(world.getBlockAt(x, y, z).getType())) {
            y--;
        }
        return y;
    }

    private static boolean isTree(Material m) {
        return Tag.LOGS.isTagged(m) || Tag.LEAVES.isTagged(m);
    }

    /**
     * Finds somewhere to stand at a place: on the ground, under the trees, and next to a
     * tree trunk if one is in the way. Over water it is the surface.
     * @return where a player can be put
     */
    static Location standingPlace(World world, int x, int z) {
        // The place is the corner of a chunk, so looking this way stays inside the chunk
        for (int reach = 0; reach <= STAND_SEARCH; reach++) {
            for (int dx = 0; dx <= reach; dx++) {
                for (int dz = 0; dz <= reach; dz++) {
                    Location at = Math.max(dx, dz) == reach ? openGround(world, x + dx, z + dz) : null;
                    if (at != null) {
                        return at;
                    }
                }
            }
        }
        return new Location(world, x + 0.5, world.getHighestBlockYAt(x, z) + 1D, z + 0.5);
    }

    /**
     * @return a place to stand on the ground of a column, or null if something is in the way
     */
    @Nullable
    private static Location openGround(World world, int x, int z) {
        int y = groundHeight(world, x, z);
        Block feet = world.getBlockAt(x, y + 1, z);
        Block head = world.getBlockAt(x, y + 2, z);
        return feet.isPassable() && head.isPassable() && !feet.isLiquid()
                ? new Location(world, x + 0.5, y + 1D, z + 0.5)
                : null;
    }

    /**
     * Notes that a player has come into the workshop.
     * @param player player
     * @param mode the game mode they had outside
     */
    public void playerEntered(Player player, GameMode mode) {
        if (workshop != null) {
            workshop.addPlayer(player.getUniqueId(), mode);
            save();
        }
    }

    /**
     * Notes that a player has left the workshop.
     * @param player player
     * @return the game mode they had outside, or null if it is not known
     */
    @Nullable
    public GameMode playerLeft(Player player) {
        GameMode mode = workshop == null ? null : workshop.removePlayer(player.getUniqueId());
        if (mode != null) {
            save();
        }
        return mode;
    }

    /**
     * Checks whether a player was in the workshop when it was removed while they were away.
     * @param uuid player
     * @return the game mode they had before they went in, or null if they were not
     */
    @Nullable
    public GameMode takeDisplaced(UUID uuid) {
        GameMode mode = displaced.remove(uuid);
        if (mode != null) {
            saveDisplaced();
        }
        return mode;
    }

    /**
     * Sends a player out of the workshop: to their box if they have one, otherwise to the
     * game's spawn, otherwise to the server's.
     * @param player player
     * @return completes when the player has been moved
     */
    public CompletableFuture<Boolean> sendOut(Player player) {
        World overWorld = addon.getOverWorld();
        if (overWorld != null && addon.getIslands().hasIsland(overWorld, player.getUniqueId())) {
            return addon.getIslands().homeTeleportAsync(overWorld, player);
        }
        Location spawn = overWorld == null ? null : addon.getIslands().getSpawnPoint(overWorld);
        return player.teleportAsync(spawn == null ? Bukkit.getWorlds().get(0).getSpawnLocation() : spawn);
    }

    /**
     * Closes the workshop. Everyone in it is sent out first. If areas were made from it, its
     * worlds are kept as their seed worlds, so their land can be built again with everything
     * that was changed by hand. Otherwise the worlds are deleted.
     * @return completes with true when it has gone, or false if there was nothing to remove
     */
    public CompletableFuture<Boolean> discard() {
        if (workshop == null || closing || busy) {
            return CompletableFuture.completedFuture(false);
        }
        closing = true;
        List<CompletableFuture<Boolean>> moves = new ArrayList<>();
        for (World world : worlds.values()) {
            world.getPlayers().forEach(p -> moves.add(sendOut(p)));
        }
        CompletableFuture<Boolean> done = new CompletableFuture<>();
        CompletableFuture.allOf(moves.toArray(CompletableFuture[]::new)).whenComplete(
                (v, error) -> Bukkit.getScheduler().runTask(addon.getPlugin(), () -> done.complete(remove())));
        return done;
    }

    /**
     * Notes that an area has been made from the workshop. The workshop stays open, so that
     * the land can be worked on further or another place in the same seed made into an area.
     * @param area the area that was made
     */
    public void made(Area area) {
        if (workshop != null) {
            workshop.addMade(area.id());
            save();
        }
    }

    /**
     * @return true if the workshop is in the middle of something that must not be interrupted
     */
    public boolean isBusy() {
        return busy;
    }

    /**
     * @param busy true while the workshop's land is being turned into an area
     */
    public void setBusy(boolean busy) {
        this.busy = busy;
    }

    /**
     * Unloads the worlds and forgets the workshop. The worlds become the seed worlds of the
     * areas made from them and are then deleted. Call on the main thread.
     */
    private boolean remove() {
        // Players who could not be sent anywhere better go to the server's spawn
        Location fallback = Bukkit.getWorlds().get(0).getSpawnLocation();
        List<Area> made = workshop.getMade().stream().map(addon.getAreas()::getArea).filter(Objects::nonNull).toList();
        List<File> folders = new ArrayList<>();
        boolean unloaded = true;
        for (World world : worlds.values()) {
            List.copyOf(world.getPlayers()).forEach(p -> p.teleport(fallback));
            File folder = world.getWorldFolder();
            if (Bukkit.unloadWorld(world, !made.isEmpty())) {
                folders.add(folder);
            } else {
                addon.logWarning("Could not unload " + world.getName() + ". Delete its folder when the server is stopped.");
                unloaded = false;
            }
        }
        // A world that was copied from an area and never gone to is only a folder
        for (Environment env : DIMENSIONS) {
            File folder = worlds.containsKey(env) ? null : worldFolder(env);
            if (folder != null && folder.isDirectory()) {
                folders.add(folder);
            }
        }
        // Players who are away will find the world gone when they come back
        displaced.putAll(workshop.getPlayers());
        Bukkit.getOnlinePlayers().forEach(p -> displaced.remove(p.getUniqueId()));
        saveDisplaced();
        worlds.clear();
        biomes.clear();
        workshop = null;
        closing = false;
        try {
            Files.deleteIfExists(file.toPath());
        } catch (IOException e) {
            addon.logError("Could not delete " + file + ": " + e.getMessage());
        }
        busy = false;
        Bukkit.getScheduler().runTaskAsynchronously(addon.getPlugin(), () -> folders.forEach(f -> {
            made.forEach(area -> keep(f, area));
            delete(f);
        }));
        return unloaded;
    }

    /**
     * Copies a workshop world to be the seed world of an area.
     */
    private void keep(File folder, Area area) {
        File seed = new File(folder.getParentFile(), area.seedWorldName("", dimensionOf(folder)).substring(1));
        // Be very sure of what is being replaced and what is being copied
        if (!seed.getName().startsWith("seed") || !folder.getName().startsWith(WORLD)) {
            return;
        }
        try {
            if (seed.isDirectory()) {
                try (Stream<Path> files = Files.walk(seed.toPath())) {
                    for (Path path : files.sorted(Comparator.reverseOrder()).toList()) {
                        Files.delete(path);
                    }
                }
            }
            copyFolder(folder, seed);
        } catch (IOException e) {
            addon.logWarning("Could not keep " + folder + " as the seed world of area " + area.id() + ": "
                    + e.getMessage());
        }
    }

    private static Environment dimensionOf(File folder) {
        if (folder.getName().endsWith(END)) {
            return Environment.THE_END;
        }
        return folder.getName().endsWith(NETHER) ? Environment.NETHER : Environment.NORMAL;
    }

    private static void copyFolder(File from, File to) throws IOException {
        try (Stream<Path> files = Files.walk(from.toPath())) {
            for (Path path : files.toList()) {
                Path target = to.toPath().resolve(from.toPath().relativize(path).toString());
                if (Files.isDirectory(path)) {
                    Files.createDirectories(target);
                } else if (!path.getFileName().toString().equals("session.lock")) {
                    Files.copy(path, target);
                }
            }
        }
    }

    private void delete(File folder) {
        // Be very sure this is a workshop world before deleting anything
        if (!folder.getName().startsWith(WORLD) || !folder.isDirectory()) {
            return;
        }
        try (Stream<Path> files = Files.walk(folder.toPath())) {
            for (Path path : files.sorted(Comparator.reverseOrder()).toList()) {
                Files.delete(path);
            }
        } catch (IOException e) {
            addon.logWarning("Could not delete " + folder + ": " + e.getMessage());
        }
    }

    private void save() {
        try {
            workshop.save(file);
        } catch (IOException e) {
            addon.logError("Could not save " + file + ": " + e.getMessage());
        }
    }

    private void saveDisplaced() {
        YamlConfiguration config = new YamlConfiguration();
        displaced.forEach((uuid, mode) -> config.set(uuid.toString(), mode.name()));
        try {
            if (displaced.isEmpty()) {
                Files.deleteIfExists(displacedFile.toPath());
            } else {
                Files.createDirectories(areasFolder.toPath());
                config.save(displacedFile);
            }
        } catch (IOException e) {
            addon.logError("Could not save " + displacedFile + ": " + e.getMessage());
        }
    }
}
