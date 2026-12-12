package world.bentobox.boxed.workshop;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.bukkit.ChunkSnapshot;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;

/**
 * Takes what grows on the land off it and puts it back: grass, flowers, snow and trees.
 * <p>
 * When the game makes a world it builds a village before anything grows, so its paths
 * follow the bare ground. In the workshop the land is finished, and the game takes a tuft
 * of grass or the top of a tree for the ground, which leaves paths a block up, or on top of
 * a tree. So what grows is taken off before the game builds, and put back afterwards
 * wherever it did not build. A tree comes back if its trunk still has ground to stand on,
 * and leaves come back if they still have a trunk to hang from, so a tree that the game
 * built through goes, as it would have if the village had been there first.
 *
 * @author tastybento
 */
final class SurfacePlants {

    /**
     * What part something plays in what grows
     */
    enum Kind {
        /** Grows on the ground and needs the ground under it */
        GROUND,
        /** Holds a tree up */
        TRUNK,
        /** Hangs from a tree */
        LEAF
    }

    /**
     * Something that was growing on the land.
     * @param x block x
     * @param y block y
     * @param z block z
     * @param data what it was
     * @param below what it stood on
     * @param kind the part it plays
     */
    record Plant(int x, int y, int z, BlockData data, Material below, Kind kind) {
    }

    /**
     * A plant is two blocks tall at most
     */
    private static final int PLANT_HEIGHT = 2;
    /**
     * How far from a trunk leaves can hang, as the game has it
     */
    private static final int LEAF_REACH = 7;
    private static final int[][] SIDES = { { 1, 0, 0 }, { -1, 0, 0 }, { 0, 1, 0 }, { 0, -1, 0 }, { 0, 0, 1 },
            { 0, 0, -1 } };
    private static final Set<Material> TRUNKS = Set.of(Material.MUSHROOM_STEM, Material.MANGROVE_ROOTS);
    private static final Set<Material> HANGING = Set.of(Material.VINE, Material.COCOA, Material.BROWN_MUSHROOM_BLOCK,
            Material.RED_MUSHROOM_BLOCK, Material.MOSS_CARPET, Material.PALE_MOSS_CARPET, Material.PALE_HANGING_MOSS);

    private SurfacePlants() {
    }

    /**
     * @param m a kind of block
     * @return true if it is something growing or lying on the ground that the game would
     *         build straight through when it makes a world: grass, flowers, snow and the like
     */
    static boolean isPlant(Material m) {
        if (m.isAir() || m.isSolid() || m == Material.WATER || m == Material.LAVA || m == Material.BUBBLE_COLUMN) {
            return false;
        }
        // Things that break at a touch, which leaves out signs, rails and the like
        return m == Material.SNOW || m.getHardness() == 0F;
    }

    /**
     * @param m a kind of block
     * @return the part it plays in what grows, or null if it is not something that grows
     */
    static Kind kindOf(Material m) {
        if (Tag.LOGS.isTagged(m) || TRUNKS.contains(m)) {
            return Kind.TRUNK;
        }
        if (Tag.LEAVES.isTagged(m) || HANGING.contains(m)) {
            return Kind.LEAF;
        }
        return isPlant(m) ? Kind.GROUND : null;
    }

    /**
     * Finds what grows on top of the land. Can run on any thread.
     * @param chunks the land, as snapshots that include the height of each column
     * @param minY lowest block y of the world
     * @param maxY one more than the highest block y of the world
     * @return what grows, the lower one first where one stands on another
     */
    static List<Plant> find(Collection<ChunkSnapshot> chunks, int minY, int maxY) {
        List<Plant> plants = new ArrayList<>();
        for (ChunkSnapshot chunk : chunks) {
            for (int x = 0; x < 16; x++) {
                for (int z = 0; z < 16; z++) {
                    findInColumn(chunk, x, z, new int[] { minY, maxY }, plants);
                }
            }
        }
        return plants;
    }

    private static void findInColumn(ChunkSnapshot chunk, int x, int z, int[] heights, List<Plant> plants) {
        int minY = heights[0];
        // The height a snapshot gives is that of the highest block that stops movement, which
        // plants do not, so they are above it
        int y = Math.min(heights[1] - 1, chunk.getHighestBlockYAt(x, z) + PLANT_HEIGHT + 1);
        List<Plant> column = new ArrayList<>();
        // Down through the air under a tree as well, to the grass that grows in its shade
        while (y > minY) {
            Material m = chunk.getBlockType(x, y, z);
            Kind kind = kindOf(m);
            if (kind == null && !m.isAir()) {
                break;
            }
            if (kind != null) {
                column.add(new Plant((chunk.getX() << 4) + x, y, (chunk.getZ() << 4) + z, chunk.getBlockData(x, y, z),
                        chunk.getBlockType(x, y - 1, z), kind));
            }
            y--;
        }
        for (int i = column.size() - 1; i >= 0; i--) {
            plants.add(column.get(i));
        }
    }

    /**
     * Takes what grows off the land. Call on the main thread with the land loaded.
     * @param world the world
     * @param plants what grows
     */
    static void clear(World world, List<Plant> plants) {
        // From the top down, so that nothing is left standing on air for a moment
        for (int i = plants.size() - 1; i >= 0; i--) {
            Plant p = plants.get(i);
            world.getBlockAt(p.x(), p.y(), p.z()).setType(Material.AIR, false);
        }
    }

    /**
     * Puts back what there is still room for. A trunk goes back if the ground it stood on
     * is still there, and the rest of the tree with it; leaves go back if a trunk they can
     * hang from went back; and what grew on the ground goes back if the ground is still
     * there. Call on the main thread with the land loaded.
     * @param world the world
     * @param plants what was taken off, the lower one first where one stands on another
     * @return how many were put back
     */
    static int restore(World world, List<Plant> plants) {
        Map<Long, Plant> trunks = new HashMap<>();
        Map<Long, Plant> leaves = new HashMap<>();
        for (Plant p : plants) {
            if (p.kind() == Kind.TRUNK) {
                trunks.put(key(p.x(), p.y(), p.z()), p);
            } else if (p.kind() == Kind.LEAF) {
                leaves.put(key(p.x(), p.y(), p.z()), p);
            }
        }
        Set<Long> back = restoreTrunks(world, trunks);
        int wood = back.size();
        // Leaves at the edge may hang from a tree that was never taken off
        for (Plant leaf : leaves.values()) {
            standingWoodBeside(world, leaf, back);
        }
        int restored = wood + restoreLeaves(world, leaves, back);
        for (Plant p : plants) {
            if (p.kind() == Kind.GROUND && hasGround(world, p) && put(world, p)) {
                restored++;
            }
        }
        return restored;
    }

    /**
     * Puts back the trunks that still have ground under them, and the rest of each tree's
     * wood, which may branch.
     * @return where wood was put back
     */
    private static Set<Long> restoreTrunks(World world, Map<Long, Plant> trunks) {
        Set<Long> back = new HashSet<>();
        Deque<Plant> queue = new ArrayDeque<>();
        for (Plant p : trunks.values()) {
            // The foot of a tree stands on something that does not grow
            if (kindOf(p.below()) == null && !p.below().isAir() && hasGround(world, p) && put(world, p)) {
                back.add(key(p.x(), p.y(), p.z()));
                queue.add(p);
            }
        }
        while (!queue.isEmpty()) {
            Plant from = queue.poll();
            for (long k : around(from)) {
                Plant next = trunks.get(k);
                if (next != null && !back.contains(k) && put(world, next)) {
                    back.add(k);
                    queue.add(next);
                }
            }
        }
        return back;
    }

    /**
     * @return the places next to a block, corners included
     */
    private static List<Long> around(Plant p) {
        List<Long> keys = new ArrayList<>();
        for (int dx = -1; dx <= 1; dx++) {
            for (int dy = -1; dy <= 1; dy++) {
                for (int dz = -1; dz <= 1; dz++) {
                    keys.add(key(p.x() + dx, p.y() + dy, p.z() + dz));
                }
            }
        }
        return keys;
    }

    /**
     * Puts back the leaves that can still hang from wood that was put back.
     * @return how many were put back
     */
    private static int restoreLeaves(World world, Map<Long, Plant> leaves, Set<Long> wood) {
        Set<Long> looked = new HashSet<>();
        Deque<long[]> queue = new ArrayDeque<>();
        wood.forEach(k -> queue.add(new long[] { k, 0 }));
        int restored = 0;
        while (!queue.isEmpty()) {
            long[] from = queue.poll();
            if (from[1] < LEAF_REACH) {
                for (int[] side : SIDES) {
                    long k = key(x(from[0]) + side[0], y(from[0]) + side[1], z(from[0]) + side[2]);
                    Plant leaf = leaves.get(k);
                    // Each leaf is tried once, from the wood nearest to it
                    if (leaf != null && looked.add(k) && put(world, leaf)) {
                        restored++;
                        queue.add(new long[] { k, from[1] + 1 });
                    }
                }
            }
        }
        return restored;
    }

    /**
     * Notes any wood that is standing next to where a leaf was, so that the leaf can hang
     * from it. Wood that was taken off and not put back is not standing.
     */
    private static void standingWoodBeside(World world, Plant leaf, Set<Long> wood) {
        for (int[] side : SIDES) {
            int x = leaf.x() + side[0];
            int y = leaf.y() + side[1];
            int z = leaf.z() + side[2];
            if (!wood.contains(key(x, y, z)) && kindOf(world.getBlockAt(x, y, z).getType()) == Kind.TRUNK) {
                wood.add(key(x, y, z));
            }
        }
    }

    private static boolean hasGround(World world, Plant p) {
        return world.getBlockAt(p.x(), p.y() - 1, p.z()).getType() == p.below();
    }

    /**
     * @return true if there was room and the plant was put back
     */
    private static boolean put(World world, Plant p) {
        Block block = world.getBlockAt(p.x(), p.y(), p.z());
        if (!block.getType().isAir()) {
            return false;
        }
        block.setBlockData(p.data(), false);
        return true;
    }

    // A block's place as one number: 26 bits each for x and z, 12 for y
    static long key(int x, int y, int z) {
        return ((long) (x & 0x3FFFFFF) << 38) | ((long) (z & 0x3FFFFFF) << 12) | (y & 0xFFF);
    }

    private static int x(long key) {
        return (int) (key >> 38);
    }

    private static int y(long key) {
        return (int) (key << 52 >> 52);
    }

    private static int z(long key) {
        return (int) (key << 26 >> 38);
    }
}
