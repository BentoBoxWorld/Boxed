package world.bentobox.boxed.workshop;

import java.util.Map;

import org.bukkit.ChunkSnapshot;
import org.bukkit.Material;
import org.eclipse.jdt.annotation.Nullable;

/**
 * Finds where land changed between two copies of the same chunks. The game does not say
 * where it put a whole structure, so the workshop compares the land from before with the
 * land after to find it.
 *
 * @author tastybento
 */
final class LandDiff {

    private LandDiff() {
    }

    /**
     * @param chunkX chunk x
     * @param chunkZ chunk z
     * @return a number that names the chunk
     */
    static long key(int chunkX, int chunkZ) {
        return ((long) chunkX << 32) | (chunkZ & 0xFFFFFFFFL);
    }

    /**
     * Finds the smallest box that holds every block that changed. A plant or part of a tree
     * that has gone does not count: those are taken off the land before the game builds, and
     * not all of them go back. Can run on any thread.
     * @param before the chunks as they were, by {@link #key(int, int)}
     * @param after the same chunks as they are now
     * @param minY lowest block y of the world
     * @param maxY one more than the highest block y of the world
     * @return lowest x, y and z then highest x, y and z of the blocks that changed, or null
     *         if nothing did
     */
    @Nullable
    static int[] changed(Map<Long, ChunkSnapshot> before, Map<Long, ChunkSnapshot> after, int minY, int maxY) {
        int[] box = null;
        for (Map.Entry<Long, ChunkSnapshot> en : after.entrySet()) {
            ChunkSnapshot was = before.get(en.getKey());
            if (was != null) {
                box = changed(was, en.getValue(), minY, maxY, box);
            }
        }
        return box;
    }

    private static int[] changed(ChunkSnapshot was, ChunkSnapshot now, int minY, int maxY, @Nullable int[] found) {
        int[] box = found;
        for (int section = 0; section < (maxY - minY) >> 4; section++) {
            if (was.isSectionEmpty(section) && now.isSectionEmpty(section)) {
                continue;
            }
            int bottom = minY + (section << 4);
            for (int y = bottom; y < bottom + 16; y++) {
                box = changedLayer(was, now, y, box);
            }
        }
        return box;
    }

    private static int[] changedLayer(ChunkSnapshot was, ChunkSnapshot now, int y, @Nullable int[] found) {
        int[] box = found;
        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                Material before = was.getBlockType(x, y, z);
                Material after = now.getBlockType(x, y, z);
                // Something that grew there and has gone is not something that was built
                if (before != after && !(after.isAir() && SurfacePlants.kindOf(before) != null)) {
                    box = grow(box, (now.getX() << 4) + x, y, (now.getZ() << 4) + z);
                }
            }
        }
        return box;
    }

    private static int[] grow(@Nullable int[] box, int x, int y, int z) {
        if (box == null) {
            return new int[] { x, y, z, x, y, z };
        }
        box[0] = Math.min(box[0], x);
        box[1] = Math.min(box[1], y);
        box[2] = Math.min(box[2], z);
        box[3] = Math.max(box[3], x);
        box[4] = Math.max(box[4], y);
        box[5] = Math.max(box[5], z);
        return box;
    }
}
