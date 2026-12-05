package world.bentobox.boxed.workshop;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.bukkit.block.BlockFace;
import org.bukkit.block.sign.Side;
import org.bukkit.util.Vector;
import org.junit.jupiter.api.Test;

import world.bentobox.bentobox.blueprints.Blueprint;
import world.bentobox.bentobox.blueprints.dataobjects.BlueprintBlock;
import world.bentobox.boxed.CommonTestSetup;
import world.bentobox.boxed.areas.BoxHeight;
import world.bentobox.boxed.workshop.Workshop.Starter;

/**
 * Tests the starter that is made on the spot.
 */
class StarterMakerTest extends CommonTestSetup {

    @Test
    void testFacingIsTheNearestCompassPoint() {
        assertEquals("SOUTH", StarterMaker.facing(0F));
        assertEquals("WEST", StarterMaker.facing(92F));
        assertEquals("NORTH", StarterMaker.facing(-179F));
        assertEquals("EAST", StarterMaker.facing(-88F));
        assertEquals("SOUTH", StarterMaker.facing(350F));
        assertEquals(BlockFace.NORTH, StarterMaker.face("nonsense"));
    }

    @Test
    void testKit() {
        assertEquals(List.of("book"), StarterMaker.kit(true));
        assertTrue(StarterMaker.kit(false).contains("oak_sapling:2"));
    }

    @Test
    void testTheSignIsWhereThePlayerStoodMeasuredFromTheOrigin() {
        Starter starter = new Starter(110, 70, -45, "EAST", true, false, 111, 70, -45, List.of());
        Blueprint bp = StarterMaker.build("meadow_start", starter, 100, 68, -40);
        assertEquals("meadow_start", bp.getName());
        assertNull(bp.getBedrock());
        assertEquals(new Vector(10, 2, -5), BoxHeight.getSpawnSign(bp));
        // No chest was asked for
        assertTrue(bp.getBlocks().isEmpty());
        // The player looks east, so the sign faces west
        BlueprintBlock sign = bp.getAttached().get(new Vector(10, 2, -5));
        assertTrue(sign.getBlockData().contains("rotation=4"), sign.getBlockData());
        assertEquals("[spawn_here]", sign.getSignLines(Side.FRONT).get(0));
    }

    @Test
    void testTheChestIsInFrontAndOpensTowardsThePlayer() {
        Starter starter = new Starter(0, 64, 0, "NORTH", true, true, 0, 65, -1, List.of());
        Blueprint bp = StarterMaker.build("x", starter, 0, 64, 0);
        BlueprintBlock chest = bp.getBlocks().get(new Vector(0, 1, -1));
        assertTrue(chest.getBlockData().contains("facing=south"), chest.getBlockData());
    }
}
