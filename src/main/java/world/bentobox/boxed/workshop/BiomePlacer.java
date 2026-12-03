package world.bentobox.boxed.workshop;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.IntConsumer;

import org.bukkit.Bukkit;
import org.bukkit.HeightMap;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.World.Environment;

import world.bentobox.boxed.Boxed;
import world.bentobox.boxed.generators.biomes.BiomePatch;
import world.bentobox.boxed.workshop.BiomePlan.Plan;
import world.bentobox.boxed.workshop.BiomePlan.Site;
import world.bentobox.boxed.workshop.BiomePlan.Zone;

/**
 * Puts patches of biome on the workshop's land by itself: looks at the land, asks
 * {@link BiomePlan#plan} where each biome goes and has the land under every patch made again.
 *
 * @author tastybento
 */
public class BiomePlacer {

    /**
     * How far apart the places that are looked at are, in blocks
     */
    static final int STEP = 32;
    private static final int PIECE_REACH = 8;

    /**
     * What a run did.
     * @param radius the size of the patches
     * @param added the patches that were put on the land, in workshop world blocks
     * @param left the biomes there was no room for
     * @param blocks how many blocks changed
     */
    public record Outcome(int radius, List<BiomePatch> added, List<String> left, int blocks) {
    }

    private final Boxed addon;
    private final WorkshopManager manager;
    private boolean running;

    /**
     * @param addon Boxed
     * @param manager the workshop
     */
    public BiomePlacer(Boxed addon, WorkshopManager manager) {
        this.addon = addon;
        this.manager = manager;
    }

    /**
     * @return true while biomes are being added
     */
    public boolean isRunning() {
        return running;
    }

    /**
     * Adds a patch of each biome.
     * @param env dimension
     * @param biomes the biomes, the ones that matter most first
     * @param radius the largest size a patch may be
     * @param progress told how many patches are made as the number goes up, on the main thread
     * @return what was done. Completes on the main thread.
     */
    public CompletableFuture<Outcome> place(Environment env, List<String> biomes, int radius, IntConsumer progress) {
        World world = manager.getWorld(env);
        if (running || manager.isBusy() || manager.get().isEmpty() || world == null) {
            return CompletableFuture.failedFuture(new IllegalStateException("The workshop cannot be changed now"));
        }
        running = true;
        CompletableFuture<Outcome> result = new CompletableFuture<>();
        result.whenComplete((o, e) -> running = false);
        look(env, world).whenComplete((sites, error) -> {
            if (error != null) {
                result.completeExceptionally(error);
                return;
            }
            try {
                apply(env, biomes, radius, sites, progress, result);
            } catch (RuntimeException e) {
                result.completeExceptionally(e);
            }
        });
        return result;
    }

    private void apply(Environment env, List<String> biomes, int radius, List<Site> sites, IntConsumer progress,
            CompletableFuture<Outcome> result) {
        Workshop workshop = manager.get().orElseThrow();
        int[] centre = workshop.getCentre(env);
        List<Zone> zones = new ArrayList<>();
        manager.getWholeStructures(env)
                .forEach(s -> zones.add(new Zone(s.centreX() - centre[0], s.centreZ() - centre[1], s.reach())));
        manager.getStructures(env).forEach(s -> zones.add(new Zone(s.x() - centre[0], s.z() - centre[1], PIECE_REACH)));
        List<BiomePatch> there = workshop.getPatches(env).stream()
                .map(p -> new BiomePatch(p.x() - centre[0], p.z() - centre[1], p.radius(), p.biome())).toList();
        Plan plan = BiomePlan.plan(biomes, sites, zones, there, box(), radius);
        List<BiomePatch> added = plan.patches().stream()
                .map(p -> new BiomePatch(p.x() + centre[0], p.z() + centre[1], p.radius(), p.biome())).toList();
        if (added.isEmpty()) {
            result.complete(new Outcome(plan.radius(), added, plan.left(), 0));
            return;
        }
        manager.addPatches(env, added, progress).whenComplete((blocks, error) -> {
            if (error != null) {
                result.completeExceptionally(error);
            } else {
                result.complete(new Outcome(plan.radius(), added, plan.left(), blocks));
            }
        });
    }

    /**
     * Looks at the land of a dimension: the biome, the height and whether there is water at
     * places a step apart across the box.
     */
    private CompletableFuture<List<Site>> look(Environment env, World world) {
        int[] centre = manager.get().orElseThrow().getCentre(env);
        int box = box();
        List<CompletableFuture<Site>> all = new ArrayList<>();
        for (int dx = -box + STEP / 2; dx < box; dx += STEP) {
            for (int dz = -box + STEP / 2; dz < box; dz += STEP) {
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
                    } else {
                        future.complete(all.stream().map(CompletableFuture::join).toList());
                    }
                }));
        return future;
    }

    private static Site site(World world, int x, int z, int dx, int dz) {
        if (world.getEnvironment() == Environment.NETHER) {
            // The Nether has a roof, so its height says nothing
            return new Site(dx, 64, dz, world.getBiome(x, 64, z).getKey().getKey(), false);
        }
        int y = world.getHighestBlockYAt(x, z, HeightMap.MOTION_BLOCKING_NO_LEAVES);
        return new Site(dx, y, dz, world.getBiome(x, y, z).getKey().getKey(),
                world.getBlockAt(x, y, z).getType() == Material.WATER);
    }

    private int box() {
        return addon.getChunkGenerator(Environment.NORMAL).getSize() * 16;
    }
}
