package world.bentobox.boxed.workshop;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

import org.bukkit.ChunkSnapshot;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;

/**
 * Takes the plants off the top of the land and puts them back.
 * <p>
 * When the game makes a world it builds a village before any grass or flowers grow, so its
 * paths follow the bare ground. In the workshop the land is finished, and the game takes a
 * tuft of grass for the top of the ground, which leaves paths a block up wherever there was
 * one. So the plants are taken off before the game builds, and put back afterwards wherever
 * it did not build.
 *
 * @author tastybento
 */
final class SurfacePlants {

    /**
     * A plant that was on the land.
     * @param x block x
     * @param y block y
     * @param z block z
     * @param data what it was
     * @param below what it stood on
     */
    record Plant(int x, int y, int z, BlockData data, Material below) {
    }

    private static final int PLANT_HEIGHT = 2;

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
     * Finds the plants on top of the land. Can run on any thread.
     * @param chunks the land, as snapshots that include the height of each column
     * @param minY lowest block y of the world
     * @param maxY one more than the highest block y of the world
     * @return the plants, the lower one first where one stands on another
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
        int maxY = heights[1];
        // The height a snapshot gives is that of the highest block that stops movement, which
        // plants do not, so they are above it. A plant is two blocks tall at most.
        int y = Math.min(maxY - 1, chunk.getHighestBlockYAt(x, z) + PLANT_HEIGHT + 1);
        while (y > minY && chunk.getBlockType(x, y, z).isAir()) {
            y--;
        }
        int top = y;
        while (y > minY && isPlant(chunk.getBlockType(x, y, z))) {
            y--;
        }
        for (int i = y + 1; i <= top; i++) {
            plants.add(new Plant((chunk.getX() << 4) + x, i, (chunk.getZ() << 4) + z, chunk.getBlockData(x, i, z),
                    chunk.getBlockType(x, i - 1, z)));
        }
    }

    /**
     * Takes plants off the land. Call on the main thread with the land loaded.
     * @param world the world
     * @param plants the plants
     */
    static void clear(World world, List<Plant> plants) {
        // From the top down, so that nothing is left standing on air for a moment
        for (int i = plants.size() - 1; i >= 0; i--) {
            Plant p = plants.get(i);
            world.getBlockAt(p.x(), p.y(), p.z()).setType(Material.AIR, false);
        }
    }

    /**
     * Puts plants back where there is still room for them and what they stood on is still
     * there. Call on the main thread with the land loaded.
     * @param world the world
     * @param plants the plants, the lower one first where one stands on another
     * @return how many were put back
     */
    static int restore(World world, List<Plant> plants) {
        int restored = 0;
        for (Plant p : plants) {
            Block block = world.getBlockAt(p.x(), p.y(), p.z());
            if (block.getType().isAir() && world.getBlockAt(p.x(), p.y() - 1, p.z()).getType() == p.below()) {
                block.setBlockData(p.data(), false);
                restored++;
            }
        }
        return restored;
    }
}
