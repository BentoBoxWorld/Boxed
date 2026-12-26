package world.bentobox.boxed.workshop;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.bukkit.ChunkSnapshot;
import org.bukkit.Material;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import world.bentobox.boxed.CommonTestSetup;

/**
 * Tests taking what grows off the land and putting it back.
 */
class SurfacePlantsTest extends CommonTestSetup {

    @Override
    @BeforeEach
    public void setUp() {
        super.setUp();
    }

    @Override
    @AfterEach
    public void tearDown() throws Exception {
        super.tearDown();
    }

    private static ChunkSnapshot chunk(int cx, int cz, Map<String, Material> blocks) {
        ChunkSnapshot s = Mockito.mock(ChunkSnapshot.class);
        Mockito.when(s.getX()).thenReturn(cx);
        Mockito.when(s.getZ()).thenReturn(cz);
        Mockito.when(s.getBlockType(Mockito.anyInt(), Mockito.anyInt(), Mockito.anyInt())).thenAnswer(i -> blocks
                .getOrDefault(i.getArgument(0) + "," + i.getArgument(1) + "," + i.getArgument(2), Material.AIR));
        return s;
    }

    @Test
    void testWhatCountsAsAPlant() {
        assertTrue(SurfacePlants.isPlant(Material.SHORT_GRASS));
        assertTrue(SurfacePlants.isPlant(Material.TALL_GRASS));
        assertTrue(SurfacePlants.isPlant(Material.DANDELION));
        assertTrue(SurfacePlants.isPlant(Material.SNOW));
        assertFalse(SurfacePlants.isPlant(Material.GRASS_BLOCK));
        assertFalse(SurfacePlants.isPlant(Material.OAK_LEAVES));
        assertFalse(SurfacePlants.isPlant(Material.WATER));
        assertFalse(SurfacePlants.isPlant(Material.AIR));
        // Something an admin put there is left alone
        assertFalse(SurfacePlants.isPlant(Material.OAK_SIGN));
    }

    @Test
    void testPlantsOnTopOfTheLandAreFound() {
        // Grass with a tall flower on it at 3,4; bare ground at 0,0; a tree at 5,5
        Map<String, Material> blocks = new HashMap<>();
        blocks.put("3,64,4", Material.GRASS_BLOCK);
        blocks.put("3,65,4", Material.ROSE_BUSH);
        blocks.put("3,66,4", Material.ROSE_BUSH);
        blocks.put("0,64,0", Material.GRASS_BLOCK);
        blocks.put("5,64,5", Material.GRASS_BLOCK);
        blocks.put("5,65,5", Material.OAK_LOG);
        blocks.put("5,66,5", Material.SHORT_GRASS);
        ChunkSnapshot chunk = chunk(2, -1, blocks);
        // The height is of the highest block that stops movement: the ground, or the log
        Mockito.when(chunk.getHighestBlockYAt(Mockito.anyInt(), Mockito.anyInt())).thenReturn(63);
        Mockito.when(chunk.getHighestBlockYAt(3, 4)).thenReturn(64);
        Mockito.when(chunk.getHighestBlockYAt(0, 0)).thenReturn(64);
        Mockito.when(chunk.getHighestBlockYAt(5, 5)).thenReturn(65);
        org.bukkit.block.data.BlockData data = Mockito.mock(org.bukkit.block.data.BlockData.class);
        Mockito.when(chunk.getBlockData(Mockito.anyInt(), Mockito.anyInt(), Mockito.anyInt())).thenReturn(data);
        List<SurfacePlants.Plant> plants = SurfacePlants.find(List.of(chunk), 60, 320);
        // The two halves of the rose bush, lower first, then the log and the grass that grows on it
        assertEquals(4, plants.size());
        assertEquals(List.of(35, 65, -12), List.of(plants.get(0).x(), plants.get(0).y(), plants.get(0).z()));
        assertEquals(Material.GRASS_BLOCK, plants.get(0).below());
        assertEquals(SurfacePlants.Kind.GROUND, plants.get(0).kind());
        assertEquals(66, plants.get(1).y());
        assertEquals(Material.ROSE_BUSH, plants.get(1).below());
        assertEquals(SurfacePlants.Kind.TRUNK, plants.get(2).kind());
        assertEquals(Material.OAK_LOG, plants.get(3).below());
    }

    /**
     * A world that remembers what is put in it.
     */
    private static org.bukkit.World fakeWorld(Map<String, Material> blocks) {
        org.bukkit.World w = Mockito.mock(org.bukkit.World.class);
        Mockito.when(w.getBlockAt(Mockito.anyInt(), Mockito.anyInt(), Mockito.anyInt())).thenAnswer(i -> {
            String at = i.getArgument(0) + "," + i.getArgument(1) + "," + i.getArgument(2);
            org.bukkit.block.Block b = Mockito.mock(org.bukkit.block.Block.class);
            Mockito.when(b.getType()).thenAnswer(x -> blocks.getOrDefault(at, Material.AIR));
            Mockito.doAnswer(x -> blocks.put(at, x.getArgument(0))).when(b).setType(Mockito.any(Material.class),
                    Mockito.anyBoolean());
            Mockito.doAnswer(x -> blocks.put(at, ((org.bukkit.block.data.BlockData) x.getArgument(0)).getMaterial()))
                    .when(b).setBlockData(Mockito.any(), Mockito.anyBoolean());
            return b;
        });
        return w;
    }

    private static SurfacePlants.Plant plant(int x, int y, int z, Material type, Material below) {
        org.bukkit.block.data.BlockData data = Mockito.mock(org.bukkit.block.data.BlockData.class);
        Mockito.when(data.getMaterial()).thenReturn(type);
        return new SurfacePlants.Plant(x, y, z, data, below, SurfacePlants.kindOf(type));
    }

    @Test
    void testATreeComesBackOnlyIfItsTrunkStillHasGround() {
        Map<String, Material> blocks = new HashMap<>();
        // Two trees on grass, ten blocks apart, each a trunk of two with a branch and leaves, and a flower by each
        List<SurfacePlants.Plant> plants = new java.util.ArrayList<>();
        for (int x : new int[] { 0, 10 }) {
            blocks.put(x + ",64,0", Material.GRASS_BLOCK);
            blocks.put((x + 1) + ",64,0", Material.GRASS_BLOCK);
            plants.add(plant(x, 65, 0, Material.OAK_LOG, Material.GRASS_BLOCK));
            plants.add(plant(x, 66, 0, Material.OAK_LOG, Material.OAK_LOG));
            // A branch that hangs over nothing
            plants.add(plant(x + 1, 67, 1, Material.OAK_LOG, Material.AIR));
            plants.add(plant(x, 67, 0, Material.OAK_LEAVES, Material.OAK_LOG));
            plants.add(plant(x, 68, 0, Material.OAK_LEAVES, Material.OAK_LEAVES));
            plants.add(plant(x + 1, 65, 0, Material.DANDELION, Material.GRASS_BLOCK));
        }
        org.bukkit.World w = fakeWorld(blocks);
        // The game lays a path where the second tree stood and where its flower grew
        blocks.put("10,64,0", Material.DIRT_PATH);
        blocks.put("11,64,0", Material.DIRT_PATH);
        assertEquals(6, SurfacePlants.restore(w, plants));
        // The first tree is whole again, branch and all
        assertEquals(Material.OAK_LOG, blocks.get("0,65,0"));
        assertEquals(Material.OAK_LOG, blocks.get("1,67,1"));
        assertEquals(Material.OAK_LEAVES, blocks.get("0,68,0"));
        assertEquals(Material.DANDELION, blocks.get("1,65,0"));
        // Nothing of the second is left hanging in the air
        assertFalse(blocks.containsKey("10,65,0"));
        assertFalse(blocks.containsKey("11,67,1"));
        assertFalse(blocks.containsKey("10,68,0"));
        assertFalse(blocks.containsKey("11,65,0"));
    }

    @Test
    void testNothingIsPutWhereSomethingWasBuilt() {
        Map<String, Material> blocks = new HashMap<>();
        blocks.put("0,64,0", Material.GRASS_BLOCK);
        org.bukkit.World w = fakeWorld(blocks);
        List<SurfacePlants.Plant> plants = List.of(plant(0, 65, 0, Material.OAK_LOG, Material.GRASS_BLOCK),
                plant(0, 66, 0, Material.OAK_LEAVES, Material.OAK_LOG));
        // A wall went up where the leaves were
        blocks.put("0,66,0", Material.COBBLESTONE);
        assertEquals(1, SurfacePlants.restore(w, plants));
        assertEquals(Material.COBBLESTONE, blocks.get("0,66,0"));
        SurfacePlants.clear(w, plants);
        assertEquals(Material.AIR, blocks.get("0,65,0"));
    }

    @Test
    void testWhatPartEachThingPlays() {
        assertEquals(SurfacePlants.Kind.TRUNK, SurfacePlants.kindOf(Material.BIRCH_LOG));
        assertEquals(SurfacePlants.Kind.TRUNK, SurfacePlants.kindOf(Material.MUSHROOM_STEM));
        assertEquals(SurfacePlants.Kind.LEAF, SurfacePlants.kindOf(Material.JUNGLE_LEAVES));
        assertEquals(SurfacePlants.Kind.LEAF, SurfacePlants.kindOf(Material.VINE));
        assertEquals(SurfacePlants.Kind.GROUND, SurfacePlants.kindOf(Material.SHORT_GRASS));
        assertNull(SurfacePlants.kindOf(Material.GRASS_BLOCK));
        assertNull(SurfacePlants.kindOf(Material.OAK_PLANKS));
        assertNull(SurfacePlants.kindOf(Material.BEE_NEST));
    }
}
