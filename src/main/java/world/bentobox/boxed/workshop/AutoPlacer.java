package world.bentobox.boxed.workshop;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

import org.bukkit.Bukkit;
import org.bukkit.HeightMap;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.World.Environment;
import org.bukkit.block.structure.Mirror;
import org.bukkit.block.structure.StructureRotation;

import world.bentobox.boxed.Boxed;
import world.bentobox.boxed.workshop.AutoPlan.Choice;
import world.bentobox.boxed.workshop.AutoPlan.Site;
import world.bentobox.boxed.workshop.AutoPlan.Zone;
import world.bentobox.boxed.workshop.StructureCatalogue.Entry;
import world.bentobox.boxed.workshop.StructureCatalogue.Importance;

/**
 * Places structures on the workshop's land by itself: looks at the land once, then takes
 * what was asked for in the order {@link AutoPlan#order} gives and puts each thing where
 * {@link AutoPlan#choose} says. What has nowhere to go is left out and reported.
 *
 * @author tastybento
 */
public class AutoPlacer {

    /**
     * How far apart the places that are looked at are, in blocks
     */
    static final int STEP = 32;
    /**
     * Height the biome under the ground is read at, which is where an ancient city is built
     */
    private static final int DEEP = -27;

    /**
     * Why something was not placed
     */
    public enum Reason {
        /** The land has none of the biomes it belongs in */
        NO_BIOME,
        /** There is no room left for it */
        NO_ROOM,
        /** It belongs on the outer islands of the End, which are outside a box */
        OUTER_END,
        /** The workshop has no world for the dimension it belongs in */
        NO_WORLD,
        /** The game would not build it */
        REFUSED
    }

    /**
     * Something that was placed.
     * @param id the structure
     * @param env the dimension
     * @param x block x in the workshop world
     * @param z block z
     */
    public record Done(String id, Environment env, int x, int z) {
    }

    /**
     * Something that was not placed.
     * @param group what was asked for
     * @param reason why not
     */
    public record Missed(String group, Reason reason) {
    }

    /**
     * What a run did.
     * @param done what was placed, in order
     * @param missed what was not
     * @param bare biomes that were to be given a small structure and have none, because
     *        nothing small belongs there or there was no room
     */
    public record Outcome(List<Done> done, List<Missed> missed, List<String> bare) {
    }

    private final Boxed addon;
    private final WorkshopManager manager;
    private final StructureCatalogue catalogue;
    private final Random random = new Random();
    private boolean running;

    /**
     * @param addon Boxed
     * @param manager the workshop
     * @param catalogue what can be placed
     */
    public AutoPlacer(Boxed addon, WorkshopManager manager, StructureCatalogue catalogue) {
        this.addon = addon;
        this.manager = manager;
        this.catalogue = catalogue;
    }

    /**
     * @return true while structures are being placed
     */
    public boolean isRunning() {
        return running;
    }

    /**
     * @param env dimension
     * @return how many of each group are on the land of the box now. The workshop may hold
     *         structures placed for other areas, around other places: those are not counted.
     */
    public Map<String, Integer> countPlaced(Environment env) {
        Map<String, Integer> counts = new java.util.HashMap<>();
        manager.getWholeStructures(env).stream().filter(s -> manager.isInBox(env, s.centreX(), s.centreZ()))
                .forEach(s -> count(counts, s.id()));
        manager.getStructures(env).stream().filter(s -> manager.isInBox(env, s.x(), s.z()))
                .forEach(s -> count(counts, s.name()));
        return counts;
    }

    private void count(Map<String, Integer> counts, String id) {
        String group = catalogue.groupOf(id);
        if (group != null) {
            counts.merge(group, 1, Integer::sum);
        }
    }

    /**
     * Places structures.
     * @param wanted how many of each group
     * @param importance what each group does for the growth of a box
     * @param fill the dimensions in which every biome that has no structure on it is then
     *        given a small one, so that no part of the land is bare
     * @param progress told about each thing as it is placed, on the main thread
     * @return what was done. Completes on the main thread.
     */
    public CompletableFuture<Outcome> place(Map<String, Integer> wanted, Map<String, Importance> importance,
            List<Environment> fill, Consumer<Done> progress) {
        if (running || manager.isBusy() || manager.get().isEmpty()) {
            return CompletableFuture.failedFuture(new IllegalStateException("The workshop cannot be changed now"));
        }
        running = true;
        Run run = new Run(AutoPlan.order(wanted, importance), importance, fill, progress);
        run.result.whenComplete((o, e) -> running = false);
        run.next(0);
        return run.result;
    }

    /**
     * One go at placing a list of things
     */
    private class Run {
        private final List<String> order;
        private final Map<String, Importance> importance;
        private final Consumer<Done> progress;
        private final CompletableFuture<Outcome> result = new CompletableFuture<>();
        private final List<Done> done = new ArrayList<>();
        private final List<Missed> missed = new ArrayList<>();
        private final Map<Environment, List<Site>> sites = new EnumMap<>(Environment.class);
        private final Map<Environment, List<Zone>> taken = new EnumMap<>(Environment.class);
        private final Set<String> placed = new HashSet<>();
        // A group that had nowhere to go will have nowhere the next time either
        private final Map<String, Reason> hopeless = new java.util.HashMap<>();
        // Filling the biomes that have nothing: the dimensions still to do, the one being
        // done, its biomes still to do, and the ones that could not be given anything
        private final Deque<Environment> fill;
        private Environment filling;
        private final Deque<String> biomes = new ArrayDeque<>();
        private final List<String> bare = new ArrayList<>();

        Run(List<String> order, Map<String, Importance> importance, List<Environment> fill, Consumer<Done> progress) {
            this.order = order;
            this.importance = importance;
            this.fill = new ArrayDeque<>(fill);
            this.progress = progress;
        }

        private void complete() {
            result.complete(new Outcome(done, missed, bare));
        }

        void next(int index) {
            if (manager.get().isEmpty()) {
                complete();
                return;
            }
            if (index >= order.size()) {
                fillNext();
                return;
            }
            String group = order.get(index);
            List<Entry> entries = catalogue.getEntries(group);
            Reason known = hopeless.get(group);
            if (entries.isEmpty() || known != null) {
                miss(group, known == null ? Reason.NO_BIOME : known, index);
                return;
            }
            Environment env = entries.get(0).env();
            World world = manager.hasDimension(env) ? manager.getWorld(env) : null;
            if (world == null) {
                miss(group, Reason.NO_WORLD, index);
                return;
            }
            look(env, world).whenComplete((list, error) -> {
                if (error != null) {
                    result.completeExceptionally(error);
                    return;
                }
                try {
                    place(group, entries, env, list, index);
                } catch (RuntimeException e) {
                    result.completeExceptionally(e);
                }
            });
        }

        private void miss(String group, Reason reason, int index) {
            hopeless.put(group, reason);
            missed.add(new Missed(group, reason));
            next(index + 1);
        }

        private void place(String group, List<Entry> entries, Environment env, List<Site> list, int index) {
            List<Zone> zones = taken.get(env);
            boolean near = importance.getOrDefault(group, Importance.NONE) != Importance.NONE;
            Choice choice = AutoPlan.choose(entries, list, zones, placed, radius(), near, random);
            if (choice == null) {
                Reason noBiome = env == Environment.THE_END ? Reason.OUTER_END : Reason.NO_BIOME;
                miss(group, AutoPlan.why(entries, list) == AutoPlan.Failure.NO_BIOME ? noBiome : Reason.NO_ROOM, index);
                return;
            }
            put(choice, env, () -> next(index + 1));
        }

        /**
         * Goes on to the next dimension whose bare biomes are to be given a structure
         */
        private void fillNext() {
            Environment env = fill.poll();
            World world = env != null && manager.hasDimension(env) ? manager.getWorld(env) : null;
            if (env == null || manager.get().isEmpty()) {
                complete();
            } else if (world == null) {
                fillNext();
            } else {
                look(env, world).whenComplete((list, error) -> {
                    if (error != null) {
                        result.completeExceptionally(error);
                        return;
                    }
                    filling = env;
                    biomes.addAll(AutoPlan.bare(list, taken.get(env)));
                    fillBiome();
                });
            }
        }

        /**
         * Gives the next bare biome a small structure
         */
        private void fillBiome() {
            String biome = biomes.poll();
            if (biome == null || manager.get().isEmpty()) {
                fillNext();
                return;
            }
            try {
                Environment env = filling;
                List<Entry> entries = catalogue.getGroups().stream().flatMap(g -> catalogue.getEntries(g).stream())
                        .filter(e -> e.env() == env).toList();
                Choice choice = AutoPlan.fill(biome, entries, sites.get(env), taken.get(env), countPlaced(env),
                        radius(), random);
                if (choice == null) {
                    bare.add(biome);
                    fillBiome();
                } else {
                    put(choice, env, this::fillBiome);
                }
            } catch (RuntimeException e) {
                result.completeExceptionally(e);
            }
        }

        /**
         * Places what was chosen, then carries on
         */
        private void put(Choice choice, Environment env, Runnable then) {
            Entry entry = choice.entry();
            Site site = choice.site();
            int[] centre = manager.get().orElseThrow().getCentre(env);
            int x = centre[0] + site.x();
            int z = centre[1] + site.z();
            if (entry.piece()) {
                boolean ok = manager.placeStructure(env, new PlacedStructure(x, site.y() + 1, z, entry.id(),
                        StructureRotation.NONE, Mirror.NONE, false));
                finish(ok, entry, env, new Zone(site.x(), site.z(), entry.reach(), false), then);
                return;
            }
            // The next one waits a tick, because the workshop is still marked as busy while this is told
            manager.placeWhole(env, entry.id(), x, site.y(), z).whenComplete((whole, error) -> Bukkit.getScheduler()
                    .runTask(addon.getPlugin(), () -> {
                if (error != null) {
                    addon.logWarning("Could not place " + entry.id() + " at " + x + "," + z + ": " + error.getMessage());
                }
                // The land is taken as far as the structure really went, wherever it was started
                Zone zone = whole == null ? new Zone(site.x(), site.z(), entry.reach(), entry.underground())
                        : new Zone(whole.centreX() - centre[0], whole.centreZ() - centre[1], whole.reach(),
                                entry.underground());
                finish(whole != null, entry, env, zone, then);
            }));
        }

        private void finish(boolean ok, Entry entry, Environment env, Zone zone, Runnable then) {
            // A place the game refused is not tried again
            taken.get(env).add(zone);
            if (ok) {
                placed.add(entry.id());
                int[] centre = manager.get().map(w -> w.getCentre(env)).orElse(new int[] { 0, 0 });
                Done d = new Done(entry.id(), env, centre[0] + zone.x(), centre[1] + zone.z());
                done.add(d);
                progress.accept(d);
            } else {
                missed.add(new Missed(entry.group(), Reason.REFUSED));
            }
            then.run();
        }

        /**
         * Looks at the land of a dimension, once: the biome and height at places a step apart
         * across the box, and what is already there.
         */
        private CompletableFuture<List<Site>> look(Environment env, World world) {
            List<Site> known = sites.get(env);
            if (known != null) {
                return CompletableFuture.completedFuture(known);
            }
            int[] centre = manager.get().orElseThrow().getCentre(env);
            List<Zone> zones = new ArrayList<>();
            manager.getWholeStructures(env).forEach(s -> {
                String group = catalogue.groupOf(s.id());
                boolean under = group == null ? s.maxY() < 40 : catalogue.getEntries(group).get(0).underground();
                zones.add(new Zone(s.centreX() - centre[0], s.centreZ() - centre[1], s.reach(), under));
                placed.add(s.id());
            });
            manager.getStructures(env).forEach(s -> {
                zones.add(new Zone(s.x() - centre[0], s.z() - centre[1], 8, false));
                placed.add(s.name());
            });
            taken.put(env, zones);
            int radius = radius();
            List<CompletableFuture<Site>> all = new ArrayList<>();
            for (int dx = -radius + STEP / 2; dx < radius; dx += STEP) {
                for (int dz = -radius + STEP / 2; dz < radius; dz += STEP) {
                    int ox = dx;
                    int oz = dz;
                    int x = centre[0] + dx;
                    int z = centre[1] + dz;
                    all.add(world.getChunkAtAsync(x >> 4, z >> 4).thenApply(chunk -> site(world, x, z, ox, oz)));
                }
            }
            CompletableFuture<List<Site>> future = new CompletableFuture<>();
            CompletableFuture.allOf(all.toArray(CompletableFuture[]::new))
                    .whenComplete((v, error) -> Bukkit.getScheduler().runTask(addon.getPlugin(), () -> {
                        if (error != null) {
                            future.completeExceptionally(error);
                            return;
                        }
                        List<Site> list = all.stream().map(CompletableFuture::join).toList();
                        sites.put(env, list);
                        future.complete(list);
                    }));
            return future;
        }

        private Site site(World world, int x, int z, int dx, int dz) {
            boolean nether = world.getEnvironment() == Environment.NETHER;
            // The Nether has a roof, so its height says nothing
            int y = nether ? 64 : world.getHighestBlockYAt(x, z, HeightMap.MOTION_BLOCKING_NO_LEAVES);
            String surface = world.getBiome(x, y, z).getKey().getKey();
            String deep = nether ? surface : world.getBiome(x, Math.max(world.getMinHeight(), DEEP), z).getKey().getKey();
            // Ice is the top of a frozen sea
            Material top = world.getBlockAt(x, y, z).getType();
            return new Site(dx, y, dz, surface, deep, !nether && (top == Material.WATER || top == Material.ICE));
        }

        private int radius() {
            return addon.getChunkGenerator(Environment.NORMAL).getSize() * 16;
        }
    }
}
