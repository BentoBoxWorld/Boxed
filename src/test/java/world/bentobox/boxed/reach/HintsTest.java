package world.bentobox.boxed.reach;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import world.bentobox.boxed.reach.GrowthSimulator.Blocked;
import world.bentobox.boxed.reach.LandSurvey.Kind;

/**
 * Tests what a box is told to do next.
 */
class HintsTest {

    private static final String YAML = """
            advancements:
              story/mine_stone:
                - block:*_log
                - block:stone
              story/get_log:
                - block:*_log
              story/smelt_iron:
                - after:story/mine_stone
                - block:iron_ore
              husbandry/plant_seed:
                - block:short_grass
              story/mine_diamond:
                - block:diamond_ore
              end/kill_dragon:
                - never:there is no End
              adventure/free:
                - block:stone
            """;

    private Hints hints;
    private LandSurvey survey;
    private Requirements requirements;
    private final Map<String, Integer> scores = new HashMap<>();
    private final Map<String, Integer> depths = new HashMap<>();

    @BeforeEach
    void setUp() throws Exception {
        YamlConfiguration config = new YamlConfiguration();
        config.loadFromString(YAML);
        requirements = new Requirements(config, new ArrayList<String>()::add);
        survey = new LandSurvey(100);
        survey.add(Kind.BLOCK, "oak_log", 1, 4);
        survey.add(Kind.BLOCK, "stone", 1, 50);
        survey.add(Kind.BLOCK, "short_grass", 3, 9);
        survey.add(Kind.BLOCK, "iron_ore", 6, 2);
        requirements.applyTo(survey);
        for (String name : requirements.getAdvancements()) {
            scores.put(name, 1);
        }
        // What scores nothing is never named
        scores.put("minecraft:adventure/free", 0);
        depths.put("minecraft:story/mine_stone", 1);
        depths.put("minecraft:story/smelt_iron", 2);
        depths.put("minecraft:husbandry/plant_seed", 1);
        hints = new Hints(survey, requirements, scores, depths);
    }

    private static final String LOG = "minecraft:story/get_log";
    private static final String STONE = "minecraft:story/mine_stone";
    private static final String IRON = "minecraft:story/smelt_iron";
    private static final String SEED = "minecraft:husbandry/plant_seed";

    @Test
    void testTheEasiestScoresLeastAndIsNearestTheStartOfItsTab() {
        // All three are within reach and score the same. The log is at the start of its tab,
        // and of the two a step in, the stone is part of the story.
        assertEquals(LOG, hints.easiest(3, Set.of()).orElseThrow());
        assertEquals(STONE, hints.easiest(3, Set.of(LOG)).orElseThrow());
        assertEquals(SEED, hints.easiest(3, Set.of(LOG, STONE)).orElseThrow());
        // What grows the box more is harder, however near the start it is
        scores.put(LOG, 3);
        hints = new Hints(survey, requirements, scores, depths);
        assertEquals(STONE, hints.easiest(3, Set.of()).orElseThrow());
        assertEquals(LOG, hints.easiest(3, Set.of(SEED, STONE)).orElseThrow());
    }

    @Test
    void testTheStoryComesFirstAmongEquals() {
        depths.put(SEED, 0);
        hints = new Hints(survey, requirements, scores, depths);
        assertEquals(LOG, hints.easiest(3, Set.of()).orElseThrow());
        assertEquals(SEED, hints.easiest(3, Set.of(LOG)).orElseThrow());
    }

    @Test
    void testWhatIsDoneOrOutOfReachIsNotNamed() {
        Set<String> first = Set.of(LOG, STONE);
        // Grass is at size 3 and iron at size 6
        assertTrue(hints.easiest(2, first).isEmpty());
        assertEquals(SEED, hints.easiest(3, first).orElseThrow());
        assertEquals(SEED, hints.easiest(500, first).orElseThrow());
        // Iron is in the box, but it needs stone to have been mined first
        assertEquals(LOG, hints.easiest(6, Set.of(SEED)).orElseThrow());
        assertEquals(IRON, hints.easiest(6, Set.of(LOG, STONE, SEED)).orElseThrow());
    }

    @Test
    void testAStuckBoxIsToldWhatComesWithinReachSoonest() {
        Blocked nearest = hints.nearest(2, Set.of(LOG, STONE)).orElseThrow();
        // Grass comes before iron, and the diamonds and the dragon never do
        assertEquals(SEED, nearest.advancement());
        assertEquals(1, nearest.missing().size());
        assertTrue(nearest.missing().get(0).contains("short_grass"), nearest.missing().get(0));
        assertTrue(nearest.missing().get(0).contains("size 3"), nearest.missing().get(0));
    }

    @Test
    void testALandWithNothingMoreHasNothingNearest() {
        Set<String> all = Set.of(LOG, STONE, SEED, IRON);
        assertTrue(hints.easiest(100, all).isEmpty());
        assertTrue(hints.nearest(100, all).isEmpty());
    }

    @Test
    void testTheWayABoxIsLed() {
        Set<String> earned = new java.util.HashSet<>();
        List<Hints.Step> steps = hints.path(1, earned);
        // The log and the stone at size 1 and 2, then the grass at 3. The iron is at 6 and the box is 4.
        assertEquals(List.of(new Hints.Step(LOG, 1, 1), new Hints.Step(STONE, 2, 1), new Hints.Step(SEED, 3, 1)),
                steps);
        assertEquals(Set.of(LOG, STONE, SEED), earned);
        assertEquals(IRON, hints.nearest(4, earned).orElseThrow().advancement());
    }

    @Test
    void testABoxThatCanDoSomethingIsNotStuck() {
        assertTrue(hints.stuck(1, Set.of()).isEmpty());
    }

    @Test
    void testAStuckBoxIsToldWhatItLacksAsThings() {
        // Everything at size 2 is done. Grass comes at 3 and iron ore at 6.
        Hints.Stuck stuck = hints.stuck(2, Set.of(LOG, STONE)).orElseThrow();
        assertEquals(SEED, stuck.advancement());
        assertEquals(3, stuck.size());
        assertEquals(List.of("short_grass"), stuck.lacks().stream().map(Requirements.Alternative::names).toList());
        assertEquals(50, hints.count(Kind.BLOCK, "stone|cobblestone", 2));
    }

    @Test
    void testWhatWaitsForAnotherLacksWhatThatOneLacks() {
        // With no wood, iron waits for stone, which waits for a log
        LandSurvey bare = new LandSurvey(100);
        bare.add(Kind.BLOCK, "stone", 1, 50);
        bare.add(Kind.BLOCK, "iron_ore", 1, 2);
        bare.add(Kind.BLOCK, "oak_log", 40, 2);
        Map<String, Integer> two = Map.of(IRON, 1, STONE, 0, LOG, 0);
        Hints.Stuck stuck = new Hints(bare, requirements, two, depths).stuck(5, Set.of()).orElseThrow();
        assertEquals(IRON, stuck.advancement());
        assertEquals(40, stuck.size());
        assertEquals(List.of("*_log"), stuck.lacks().stream().map(Requirements.Alternative::names).toList());
    }

    @Test
    void testABoxWithNothingLeftIsNotStuck() {
        assertTrue(hints.stuck(100, Set.of(LOG, STONE, IRON, SEED)).isEmpty());
    }
}
