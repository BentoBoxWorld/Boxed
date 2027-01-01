package world.bentobox.boxed.reach;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.IOException;

import org.junit.jupiter.api.Test;

import world.bentobox.boxed.reach.LandSurvey.Kind;

/**
 * Tests that a survey of the land can be kept and read again.
 */
class LandSurveyKeptTest {

    @Test
    void testASurveyIsTheSameWhenItIsReadAgain() throws IOException {
        LandSurvey survey = new LandSurvey(330);
        survey.setStart(10, -4);
        survey.add(Kind.BLOCK, "stone", 1, 50_000);
        survey.add(Kind.BLOCK, "stone", 330, 7);
        survey.add(Kind.BLOCK, "iron_ore", 6, 2);
        survey.add(Kind.NETHER_ENTITY, "blaze", 120, 1);
        survey.add(Kind.BIOME, "plains", 3, 12);

        LandSurvey read = LandSurvey.fromBytes(survey.toBytes());

        assertEquals(330, read.getRadius());
        assertEquals(50_000, read.count(Kind.BLOCK, "stone", 329));
        assertEquals(50_007, read.count(Kind.BLOCK, "stone", 330));
        assertEquals(0, read.count(Kind.BLOCK, "iron_ore", 5));
        assertEquals(2, read.count(Kind.BLOCK, "iron_ore", 6));
        assertEquals(120, read.sizeNeeded(Kind.NETHER_ENTITY, "blaze", 1));
        assertEquals(3, read.sizeNeeded(Kind.BIOME, "plains", 1));
        assertEquals(-1, read.sizeNeeded(Kind.ENTITY, "cow", 1));
        // It can be added to, as a new one can
        read.add(Kind.ENTITY, "cow", 20, 1);
        assertEquals(20, read.sizeNeeded(Kind.ENTITY, "cow", 1));
    }

    @Test
    void testWhatIsNotASurveyIsRefused() {
        assertThrows(IOException.class, () -> LandSurvey.fromBytes(new byte[] { 1, 2, 3 }));
        byte[] cut = new LandSurvey(10).toBytes();
        assertThrows(IOException.class, () -> LandSurvey.fromBytes(java.util.Arrays.copyOf(cut, cut.length / 2)));
    }
}
