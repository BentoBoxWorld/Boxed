package world.bentobox.boxed.reach;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import world.bentobox.boxed.reach.LandSurvey.Kind;

/**
 * Tests the count of ore under a small box.
 */
class StartOreTest {

    @Test
    void testOnlyOreInASmallBoxCounts() {
        LandSurvey survey = new LandSurvey(64);
        survey.add(Kind.BLOCK, "iron_ore", 2, 3);
        survey.add(Kind.BLOCK, "deepslate_iron_ore", StartOre.SIZE, 4);
        survey.add(Kind.BLOCK, "iron_ore", StartOre.SIZE + 1, 500);
        survey.add(Kind.BLOCK, "coal_ore", 5, 6);
        survey.add(Kind.BLOCK, "stone", 1, 900);
        StartOre ore = StartOre.of(survey);
        assertEquals(0, ore.iron1());
        assertEquals(3, ore.iron2());
        assertEquals(3, ore.iron4());
        assertEquals(7, ore.iron8());
        assertEquals(6, ore.coal());
        // Enough for a pickaxe, but not for much else until the box is far bigger
        assertTrue(ore.isShort());
    }

    @Test
    void testEnoughIron() {
        LandSurvey survey = new LandSurvey(64);
        survey.add(Kind.BLOCK, "iron_ore", 2, StartOre.FIRST_IRON);
        survey.add(Kind.BLOCK, "iron_ore", 4, StartOre.ENOUGH_IRON);
        assertFalse(StartOre.of(survey).isShort());
    }

    @Test
    void testNoIronForAPickaxeUnderTheFirstFewBlocks() {
        LandSurvey survey = new LandSurvey(64);
        survey.add(Kind.BLOCK, "iron_ore", 2, 1);
        survey.add(Kind.BLOCK, "iron_ore", 4, 50);
        assertTrue(StartOre.of(survey).isShort());
    }

    @Test
    void testIronInTheStarterChestCounts() {
        LandSurvey survey = new LandSurvey(64);
        survey.add(Kind.BLOCK, "iron_ingot", 1, StartOre.ENOUGH_IRON);
        assertFalse(StartOre.of(survey).isShort());
    }
}
