package world.bentobox.boxed.workshop;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

import world.bentobox.boxed.reach.LandSurvey;
import world.bentobox.boxed.workshop.Workshop.Starter;

/**
 * Tests that the smallest box holds both the player and the chest of a starter.
 */
class BoxStartPlaceTest {

    private static Starter facing(String facing, int chestX, int chestZ, boolean simple, boolean chest) {
        return new Starter(10, 70, -4, facing, simple, chest, chestX, 70, chestZ, java.util.Map.of());
    }

    private static void assertBothInTheSmallestBox(Starter starter) {
        int[] start = WorkshopManager.startOf(starter);
        assertTrue(LandSurvey.sizeFor(starter.x() - start[0], starter.z() - start[1]) <= 1, "player");
        assertTrue(LandSurvey.sizeFor(starter.chestX() - start[0], starter.chestZ() - start[1]) <= 1, "chest");
    }

    @Test
    void testAChestToTheNorthOrWestIsInTheBoxAlready() {
        assertArrayEquals(new int[] { 10, -4 }, WorkshopManager.startOf(facing("NORTH", 10, -5, true, true)));
        assertArrayEquals(new int[] { 10, -4 }, WorkshopManager.startOf(facing("WEST", 9, -4, true, true)));
    }

    @Test
    void testAChestToTheSouthOrEastMovesTheStartToIt() {
        assertArrayEquals(new int[] { 10, -3 }, WorkshopManager.startOf(facing("SOUTH", 10, -3, true, true)));
        assertArrayEquals(new int[] { 11, -4 }, WorkshopManager.startOf(facing("EAST", 11, -4, true, true)));
    }

    @Test
    void testEveryWayRoundHoldsPlayerAndChest() {
        assertBothInTheSmallestBox(facing("NORTH", 10, -5, true, true));
        assertBothInTheSmallestBox(facing("SOUTH", 10, -3, true, true));
        assertBothInTheSmallestBox(facing("EAST", 11, -4, true, true));
        assertBothInTheSmallestBox(facing("WEST", 9, -4, true, true));
    }

    @Test
    void testWithNoChestOrABuiltBlueprintTheStartIsThePlayer() {
        assertArrayEquals(new int[] { 10, -4 }, WorkshopManager.startOf(facing("SOUTH", 10, -3, true, false)));
        assertArrayEquals(new int[] { 10, -4 }, WorkshopManager.startOf(facing("SOUTH", 10, -3, false, false)));
    }
}
