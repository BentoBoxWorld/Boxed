package world.bentobox.boxed.workshop;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;

import world.bentobox.boxed.reach.LandSurvey;
import world.bentobox.boxed.reach.StartOre;

/**
 * Puts ore under the place a box starts when the land has too little there. A box is a few
 * blocks wide at first, and with no iron under it its player cannot make the tools, bucket
 * and shears that the first advancements take. The ore goes into the workshop world, so it
 * is part of the land every box of the area is copied from.
 *
 * @author tastybento
 */
public final class StartVein {

    /**
     * The box size the ore is put in: a box 4 blocks across
     */
    static final int COLUMN = 2;
    /**
     * The box size the ore is counted in
     */
    static final int WIDE = 4;
    /**
     * How far below the start the highest ore can be, so that it is not seen from above
     */
    static final int DEPTH = 4;
    /**
     * How far below the start the lowest ore can be
     */
    static final int DEEPEST = 40;
    /**
     * Coal ore a box of size 4 should have. An estimate.
     */
    static final int ENOUGH_COAL = 6;

    private static final Set<Material> IRON = Set.of(Material.IRON_ORE, Material.DEEPSLATE_IRON_ORE,
            Material.RAW_IRON_BLOCK);
    private static final Set<Material> COAL = Set.of(Material.COAL_ORE, Material.DEEPSLATE_COAL_ORE);
    private static final List<BlockFace> SIDES = List.of(BlockFace.UP, BlockFace.DOWN, BlockFace.NORTH,
            BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST);

    /**
     * What was put in the land.
     * @param iron blocks of iron ore
     * @param coal blocks of coal ore
     */
    public record Added(int iron, int coal) {
        /**
         * Nothing was needed, or nothing could be done
         */
        public static final Added NONE = new Added(0, 0);

        /**
         * @return true if any ore was put in the land
         */
        public boolean any() {
            return iron > 0 || coal > 0;
        }
    }

    private StartVein() {
        // Only static methods
    }

    /**
     * Counts the ore under a small box and adds what is missing, in stone that nothing
     * touches but more stone.
     * @param world the workshop overworld
     * @param x block x where a box starts
     * @param y the height of the ground there
     * @param z block z
     * @return what was added
     */
    public static Added add(World world, int x, int y, int z) {
        long[] found = count(world, x, z);
        int iron = ironNeeded(found[0], found[1]);
        int coal = (int) Math.max(0, ENOUGH_COAL - found[2]);
        if (iron + coal == 0) {
            return Added.NONE;
        }
        List<int[]> free = candidates(world, x, y, z);
        List<int[]> forIron = pick(free, iron);
        free.removeAll(forIron);
        List<int[]> forCoal = pick(free, coal);
        forIron.forEach(at -> set(world, at, Material.IRON_ORE, Material.DEEPSLATE_IRON_ORE));
        forCoal.forEach(at -> set(world, at, Material.COAL_ORE, Material.DEEPSLATE_COAL_ORE));
        return new Added(forIron.size(), forCoal.size());
    }

    /**
     * @return the iron ore in a box of size 2, the iron ore in a box of size 4 and the coal
     *         ore in a box of size 4
     */
    private static long[] count(World world, int x, int z) {
        long[] found = new long[3];
        for (int dx = -WIDE; dx < WIDE; dx++) {
            for (int dz = -WIDE; dz < WIDE; dz++) {
                countColumn(world, x + dx, z + dz, LandSurvey.sizeFor(dx, dz) <= COLUMN, found);
            }
        }
        return found;
    }

    /**
     * Adds the ore in one column of blocks to the count.
     * @param inner true if the column is in the box of size 2
     */
    private static void countColumn(World world, int x, int z, boolean inner, long[] found) {
        for (int y = world.getMinHeight(); y < world.getMaxHeight(); y++) {
            Material type = world.getBlockAt(x, y, z).getType();
            if (IRON.contains(type)) {
                found[0] += inner ? 1 : 0;
                found[1]++;
            } else if (COAL.contains(type)) {
                found[2]++;
            }
        }
    }

    /**
     * @param iron2 iron ore in a box of size 2
     * @param iron4 iron ore in a box of size 4
     * @return how much iron ore to add to the box of size 2 so that neither is short
     */
    static int ironNeeded(long iron2, long iron4) {
        return (int) Math.max(0, Math.max(StartOre.FIRST_IRON - iron2, StartOre.ENOUGH_IRON - iron4));
    }

    /**
     * Picks blocks that lie together, as a vein does: the highest one nearest the start,
     * then those nearest to it.
     * @param candidates blocks that can be turned to ore, as x, y and z, with the first the
     *                   best place to begin
     * @param count how many to pick
     * @return the blocks, fewer if there are not enough
     */
    static List<int[]> pick(List<int[]> candidates, int count) {
        if (count <= 0 || candidates.isEmpty()) {
            return new ArrayList<>();
        }
        int[] seed = candidates.get(0);
        return new ArrayList<>(candidates.stream()
                .sorted(Comparator.comparingInt((int[] at) -> distance(at, seed))).limit(count).toList());
    }

    private static int distance(int[] a, int[] b) {
        int dx = a[0] - b[0];
        int dy = a[1] - b[1];
        int dz = a[2] - b[2];
        return dx * dx + dy * dy + dz * dz;
    }

    /**
     * Finds the stone under the start that ore can replace without being seen: every side
     * of it is a solid block. Highest first, then nearest the start.
     */
    private static List<int[]> candidates(World world, int x, int y, int z) {
        List<int[]> result = new ArrayList<>();
        int lowest = Math.max(world.getMinHeight() + 1, y - DEEPEST);
        for (int by = y - DEPTH; by >= lowest; by--) {
            List<int[]> layer = new ArrayList<>();
            for (int dx = -COLUMN; dx < COLUMN; dx++) {
                for (int dz = -COLUMN; dz < COLUMN; dz++) {
                    Block block = world.getBlockAt(x + dx, by, z + dz);
                    if (isStone(block.getType()) && isBuried(block)) {
                        layer.add(new int[] { x + dx, by, z + dz });
                    }
                }
            }
            int[] start = { x, by, z };
            layer.sort(Comparator.comparingInt(at -> distance(at, start)));
            result.addAll(layer);
        }
        return result;
    }

    private static boolean isStone(Material type) {
        return Tag.STONE_ORE_REPLACEABLES.isTagged(type) || Tag.DEEPSLATE_ORE_REPLACEABLES.isTagged(type);
    }

    private static boolean isBuried(Block block) {
        return SIDES.stream().allMatch(side -> block.getRelative(side).getType().isSolid());
    }

    private static void set(World world, int[] at, Material inStone, Material inDeepslate) {
        Block block = world.getBlockAt(at[0], at[1], at[2]);
        block.setType(Tag.DEEPSLATE_ORE_REPLACEABLES.isTagged(block.getType()) ? inDeepslate : inStone, false);
    }
}
