package world.bentobox.boxed.workshop;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import world.bentobox.boxed.CommonTestSetup;
import world.bentobox.boxed.reach.StartOre;

/**
 * Tests the ore that is put under a start that has too little.
 */
class StartVeinTest extends CommonTestSetup {

    private static final int GROUND = 64;
    private static final int BOTTOM = 0;

    /** Blocks that are not stone, by "x,y,z" */
    private final Map<String, Material> land = new HashMap<>();
    private World stone;

    @Override
    @BeforeEach
    public void setUp() {
        super.setUp();
        // Solid stone up to the ground, air above
        stone = mock(World.class);
        when(stone.getMinHeight()).thenReturn(BOTTOM);
        when(stone.getMaxHeight()).thenReturn(GROUND + 16);
        when(stone.getBlockAt(anyInt(), anyInt(), anyInt()))
                .thenAnswer(i -> block(i.getArgument(0), i.getArgument(1), i.getArgument(2)));
    }

    @Override
    @AfterEach
    public void tearDown() throws Exception {
        super.tearDown();
    }

    private Material typeAt(int x, int y, int z) {
        return land.getOrDefault(x + "," + y + "," + z, y > GROUND ? Material.AIR : Material.STONE);
    }

    private Block block(int x, int y, int z) {
        Block block = mock(Block.class);
        when(block.getType()).thenAnswer(i -> typeAt(x, y, z));
        when(block.getRelative(org.mockito.ArgumentMatchers.any(BlockFace.class))).thenAnswer(i -> {
            BlockFace face = i.getArgument(0);
            return block(x + face.getModX(), y + face.getModY(), z + face.getModZ());
        });
        doAnswer(i -> land.put(x + "," + y + "," + z, i.getArgument(0))).when(block).setType(
                org.mockito.ArgumentMatchers.any(Material.class), anyBoolean());
        return block;
    }

    private long count(Material type) {
        return land.values().stream().filter(type::equals).count();
    }

    @Test
    void testIronNeeded() {
        assertEquals(0, StartVein.ironNeeded(StartOre.FIRST_IRON, StartOre.ENOUGH_IRON));
        assertEquals(StartOre.ENOUGH_IRON, StartVein.ironNeeded(0, 0));
        // Plenty a little further out, but none for the first pickaxe
        assertEquals(StartOre.FIRST_IRON - 1, StartVein.ironNeeded(1, 14));
        // Enough for a pickaxe, but little after it
        assertEquals(StartOre.ENOUGH_IRON - 5, StartVein.ironNeeded(5, 5));
    }

    @Test
    void testPickTakesBlocksThatLieTogether() {
        List<int[]> candidates = new ArrayList<>();
        candidates.add(new int[] { 0, 60, 0 });
        candidates.add(new int[] { 9, 60, 9 });
        candidates.add(new int[] { 1, 60, 0 });
        candidates.add(new int[] { 0, 59, 0 });
        List<int[]> picked = StartVein.pick(candidates, 3);
        assertEquals(3, picked.size());
        assertTrue(picked.stream().noneMatch(at -> at[0] == 9));
        // No more than there are, and none when none are wanted
        assertEquals(4, StartVein.pick(candidates, 10).size());
        assertTrue(StartVein.pick(candidates, 0).isEmpty());
        assertTrue(StartVein.pick(List.of(), 3).isEmpty());
    }

    @Test
    void testBareStoneGetsIronAndCoal() {
        StartVein.Added added = StartVein.add(stone, 100, GROUND + 1, -40);
        assertEquals(StartOre.ENOUGH_IRON, added.iron());
        assertEquals(StartVein.ENOUGH_COAL, added.coal());
        assertTrue(added.any());
        assertEquals(StartOre.ENOUGH_IRON, count(Material.IRON_ORE));
        assertEquals(StartVein.ENOUGH_COAL, count(Material.COAL_ORE));
        // All of it is in the box of size 2 and out of sight
        land.keySet().forEach(key -> {
            String[] at = key.split(",");
            int dx = Integer.parseInt(at[0]) - 100;
            int dz = Integer.parseInt(at[2]) + 40;
            assertTrue(dx >= -StartVein.COLUMN && dx < StartVein.COLUMN, key);
            assertTrue(dz >= -StartVein.COLUMN && dz < StartVein.COLUMN, key);
            assertTrue(Integer.parseInt(at[1]) <= GROUND + 1 - StartVein.DEPTH, key);
        });
    }

    @Test
    void testASecondCallAddsNothing() {
        StartVein.add(stone, 0, GROUND + 1, 0);
        StartVein.Added again = StartVein.add(stone, 0, GROUND + 1, 0);
        assertFalse(again.any());
        assertEquals(StartOre.ENOUGH_IRON, count(Material.IRON_ORE));
    }

    @Test
    void testOreThatIsThereCounts() {
        // Deep under the middle: enough for the pickaxe, in deepslate
        for (int y = 5; y < 5 + StartOre.FIRST_IRON; y++) {
            land.put("0," + y + ",0", Material.DEEPSLATE_IRON_ORE);
        }
        for (int y = 5; y < 5 + StartVein.ENOUGH_COAL; y++) {
            land.put("3," + y + ",3", Material.COAL_ORE);
        }
        StartVein.Added added = StartVein.add(stone, 0, GROUND + 1, 0);
        assertEquals(StartOre.ENOUGH_IRON - StartOre.FIRST_IRON, added.iron());
        assertEquals(0, added.coal());
    }

    @Test
    void testOreIsNotPutWhereItShows() {
        // A cave right under the start: nothing beside it may turn to ore
        for (int y = GROUND - 12; y <= GROUND; y++) {
            for (int x = -2; x < 2; x++) {
                for (int z = -2; z < 2; z++) {
                    land.put(x + "," + y + "," + z, Material.CAVE_AIR);
                }
            }
        }
        StartVein.add(stone, 0, GROUND + 1, 0);
        land.forEach((key, type) -> {
            if (type == Material.IRON_ORE || type == Material.COAL_ORE) {
                assertTrue(Integer.parseInt(key.split(",")[1]) < GROUND - 13, key);
            }
        });
        assertEquals(StartOre.ENOUGH_IRON, count(Material.IRON_ORE));
    }

    @Test
    void testNoStoneMeansNoOre() {
        when(stone.getBlockAt(anyInt(), anyInt(), anyInt())).thenAnswer(i -> {
            Block sand = mock(Block.class);
            when(sand.getType()).thenReturn(Material.SAND);
            return sand;
        });
        assertFalse(StartVein.add(stone, 0, GROUND + 1, 0).any());
    }
}
