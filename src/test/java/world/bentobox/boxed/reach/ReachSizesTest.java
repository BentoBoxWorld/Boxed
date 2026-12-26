package world.bentobox.boxed.reach;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import world.bentobox.boxed.reach.LandSurvey.Kind;

/**
 * Tests working out the box size at which each advancement comes within reach.
 */
class ReachSizesTest {

    private static final String YAML = """
            nether-advancement: minecraft:story/enter_the_nether
            sets:
              wood:
                - block:*_log
              iron:
                - block:iron_ore*3
            advancements:
              story/mine_stone:
                - set:wood
                - block:stone
              story/smelt_iron:
                - after:story/mine_stone
                - set:iron
              story/enter_the_nether:
                - block:lava
              nether/find_fortress:
                - nether-block:nether_bricks
              adventure/kill_a_mob:
                - size:16
              husbandry/cake:
                - block:chest || set:wood
                - entity:cow
              end/elytra:
                - never:there is no End
              story/a:
                - after:story/b
              story/b:
                - after:story/a
            """;

    private final List<String> errors = new ArrayList<>();
    private Requirements requirements;
    private LandSurvey survey;

    @BeforeEach
    void setUp() throws InvalidConfigurationException {
        YamlConfiguration config = new YamlConfiguration();
        config.loadFromString(YAML);
        requirements = new Requirements(config, errors::add);
        survey = new LandSurvey(100);
        survey.add(Kind.BLOCK, "oak_log", 2, 1);
        survey.add(Kind.BLOCK, "stone", 1, 5);
        survey.add(Kind.BLOCK, "iron_ore", 4, 2);
        survey.add(Kind.BLOCK, "iron_ore", 9, 1);
        survey.add(Kind.BLOCK, "lava", 30, 1);
        survey.add(Kind.NETHER_BLOCK, "nether_bricks", 5, 1);
        survey.add(Kind.ENTITY, "cow", 12, 1);
    }

    @Test
    void testASetCanBeOneOfSeveralWays() {
        assertTrue(errors.isEmpty(), errors.toString());
        // No chest in the land, but there is wood, and the cow is further out
        assertEquals(12, new ReachSizes(survey, requirements).sizeOf("minecraft:husbandry/cake"));
    }

    @Test
    void testSizeIsTheFurthestNeed() {
        ReachSizes sizes = new ReachSizes(survey, requirements);
        assertEquals(2, sizes.sizeOf("minecraft:story/mine_stone"));
        // The third iron ore is at size 9
        assertEquals(9, sizes.sizeOf("minecraft:story/smelt_iron"));
        assertEquals(16, sizes.sizeOf("minecraft:adventure/kill_a_mob"));
        assertEquals(30, sizes.sizeOf("minecraft:story/enter_the_nether"));
    }

    @Test
    void testTheNetherWaitsForTheWayIn() {
        // The fortress is 5 from the middle of the Nether, but the lava for a portal is 30 out
        assertEquals(30, new ReachSizes(survey, requirements).sizeOf("minecraft:nether/find_fortress"));
    }

    @Test
    void testWhatCanNeverBeEarned() {
        ReachSizes sizes = new ReachSizes(survey, requirements);
        assertEquals(ReachSizes.NEVER, sizes.sizeOf("minecraft:end/elytra"));
        assertEquals(ReachSizes.NEVER, sizes.sizeOf("minecraft:story/unknown"));
        // Two that each need the other
        assertEquals(ReachSizes.NEVER, sizes.sizeOf("minecraft:story/a"));
    }

    @Test
    void testCurveAndDryPoints() {
        Map<String, Integer> scores = new LinkedHashMap<>();
        scores.put("minecraft:story/mine_stone", 1);
        scores.put("minecraft:story/smelt_iron", 1);
        scores.put("minecraft:adventure/kill_a_mob", 1);
        scores.put("minecraft:story/enter_the_nether", 1);
        scores.put("minecraft:nether/find_fortress", 2);
        scores.put("minecraft:end/elytra", 5);
        scores.put("minecraft:husbandry/cake", 0);
        List<ReachSizes.Step> curve = new ReachSizes(survey, requirements).curve(scores);
        assertEquals(List.of(new ReachSizes.Step(2, 1, 1), new ReachSizes.Step(9, 2, 2),
                new ReachSizes.Step(16, 3, 3), new ReachSizes.Step(30, 5, 6)), curve);
        assertEquals(List.of("box size,advancements within reach,points within reach", "2,1,1", "9,2,2", "16,3,3",
                "30,5,6"), ReachReport.curveLines(curve));
        // A box that starts at 1 has 2 after the first, and the next is at 9
        List<String> dry = ReachReport.dryPoints(curve, 1);
        assertEquals(3, dry.size());
        assertTrue(dry.get(0).startsWith("At box size 2, after 1 advancements, the next is at size 9: 7 blocks"),
                dry.get(0));
        // A box that starts big enough never runs dry
        assertTrue(ReachReport.dryPoints(curve, 40).isEmpty());
    }
}
