package world.bentobox.boxed.reach;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;

import org.junit.jupiter.api.Test;

import world.bentobox.boxed.reach.CheckDigest.Lack;
import world.bentobox.boxed.reach.GrowthSimulator.Blocked;
import world.bentobox.boxed.reach.GrowthSimulator.Earned;
import world.bentobox.boxed.reach.GrowthSimulator.Result;

/**
 * Tests the short form of a check that admins are shown.
 */
class CheckDigestTest {

    @Test
    void testCountsPointsAndWhatIsShort() {
        Result result = new Result(
                List.of(new Earned("minecraft:story/mine_stone", 1, 1, 1), new Earned("minecraft:story/smelt_iron", 2, 1, 2)),
                List.of(new Blocked("minecraft:adventure/trade", 3, List.of("structure village/* (not in the land)"), true),
                        new Blocked("minecraft:husbandry/axolotl", 2,
                                List.of("biome lush_caves (not in the land)", "nether-block soul_sand (not in the land)"), true),
                        new Blocked("minecraft:adventure/kill_all", 5,
                                List.of("entity witch (not in the land) or structure swamp_hut/* (not in the land)"), true),
                        new Blocked("minecraft:end/kill_dragon", 5, List.of("the End is not open"), true),
                        new Blocked("minecraft:story/later", 1, List.of("needs a box of size 400"), false)),
                List.of(), 120, 320, List.of(60, 120));
        CheckDigest digest = CheckDigest.of(result);
        assertEquals(120, digest.finalSize());
        assertEquals(320, digest.maxSize());
        assertEquals(3, digest.earnedPoints());
        assertEquals(19, digest.totalPoints());
        assertEquals(16, digest.percent());
        assertEquals(2, digest.earned());
        assertEquals(7, digest.total());
        // One that is short of two kinds of thing is counted under each
        assertEquals(1, digest.count(Lack.BIOME));
        assertEquals(2, digest.count(Lack.STRUCTURE));
        assertEquals(1, digest.count(Lack.MOB));
        assertEquals(1, digest.count(Lack.BLOCK));
        assertEquals(2, digest.count(Lack.OTHER));
    }

    @Test
    void testNothingScored() {
        CheckDigest digest = CheckDigest.of(new Result(List.of(), List.of(), List.of(), 1, 320, List.of()));
        assertEquals(0, digest.percent());
        assertEquals(0, digest.count(Lack.BIOME));
    }
}
