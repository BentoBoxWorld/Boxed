package world.bentobox.boxed.workshop;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import world.bentobox.boxed.generators.biomes.BiomePatch;
import world.bentobox.boxed.reach.BiomeReport.Want;
import world.bentobox.boxed.workshop.BiomePlan.Pick;
import world.bentobox.boxed.workshop.BiomePlan.Plan;
import world.bentobox.boxed.workshop.BiomePlan.Site;
import world.bentobox.boxed.workshop.BiomePlan.Zone;

/**
 * Tests the rules for adding biomes automatically.
 */
class BiomePlanTest {

    private static final List<String> BIOMES = List.of("badlands", "bamboo_jungle", "deep_ocean", "desert", "forest",
            "jungle", "lush_caves", "mangrove_swamp", "meadow", "ocean", "plains", "river", "sparse_jungle", "swamp");
    private static final String EVERYWHERE = "adventure/adventuring_time";

    /**
     * Sites every 32 blocks across a box of 320, all of one biome at one height.
     */
    private static List<Site> land(String biome) {
        List<Site> sites = new ArrayList<>();
        for (int x = -304; x < 320; x += 32) {
            for (int z = -304; z < 320; z += 32) {
                sites.add(new Site(x, 70, z, biome, false));
            }
        }
        return sites;
    }

    private static double fromMiddle(BiomePatch patch) {
        return Math.hypot(patch.x(), patch.z());
    }

    @Test
    void testOneBiomeIsPickedForSeveralWants() {
        List<Pick> picks = BiomePlan.pick(List.of(new Want("jungle|sparse_jungle|bamboo_jungle", List.of("parrot")),
                new Want("jungle|bamboo_jungle", List.of("ocelot")), new Want("swamp|mangrove_swamp", List.of("frog"))),
                BIOMES);
        assertEquals(List.of(new Pick("jungle", List.of("parrot", "ocelot")), new Pick("swamp", List.of("frog"))),
                picks);
    }

    @Test
    void testWildcardsAndUnknownBiomes() {
        List<Pick> picks = BiomePlan.pick(List.of(new Want("*ocean|river", List.of("cod")),
                new Want("cherry_grove", List.of("x")), new Want("river", List.of(EVERYWHERE))), BIOMES);
        // River settles both, and a biome the dimension does not have is left out
        assertEquals(List.of("river"), picks.stream().map(Pick::biome).toList());
        assertEquals(List.of("cod", EVERYWHERE), picks.get(0).reasons());
    }

    @Test
    void testBiomesThatOnlyCountAsPartOfALongListComeLast() {
        List<Pick> picks = BiomePlan.pick(List.of(new Want("badlands", List.of(EVERYWHERE)),
                new Want("desert", List.of(EVERYWHERE)), new Want("meadow", List.of(EVERYWHERE, "adventure/jukebox")),
                new Want("swamp|mangrove_swamp", List.of("frog"))), BIOMES);
        assertEquals(List.of("meadow", "swamp", "badlands", "desert"), picks.stream().map(Pick::biome).toList());
    }

    @Test
    void testPatchesAreNearTheMiddleButNotOnItAndDoNotOverlap() {
        Plan plan = BiomePlan.plan(List.of("swamp", "desert", "jungle"), land("forest"), List.of(), List.of(), 320, 48);
        assertEquals(48, plan.radius());
        assertEquals(3, plan.patches().size());
        assertTrue(plan.left().isEmpty());
        for (BiomePatch patch : plan.patches()) {
            assertTrue(fromMiddle(patch) - 48 >= BiomePlan.CLEAR, patch.toString());
            assertTrue(fromMiddle(patch) < 150, patch.toString());
            for (BiomePatch other : plan.patches()) {
                assertTrue(patch == other || Math.hypot((double) patch.x() - other.x(), (double) patch.z() - other.z()) >= 96);
            }
        }
        // The first asked for is the nearest
        assertTrue(fromMiddle(plan.patches().get(0)) <= fromMiddle(plan.patches().get(2)));
    }

    @Test
    void testCaveBiomesGoUnderTheMiddleAndUnderOtherPatches() {
        Plan plan = BiomePlan.plan(List.of("lush_caves", "swamp"), land("forest"), List.of(),
                List.of(new BiomePatch(16, 16, 48, "desert")), 320, 48);
        BiomePatch cave = plan.patches().get(0);
        assertTrue(fromMiddle(cave) < 48, cave.toString());
        // The swamp keeps clear of the desert that is already there
        BiomePatch swamp = plan.patches().get(1);
        assertTrue(Math.hypot(swamp.x() - 16D, swamp.z() - 16D) >= 96, swamp.toString());
    }

    @Test
    void testStructuresAreLeftAlone() {
        Plan plan = BiomePlan.plan(List.of("lush_caves", "swamp"), land("forest"), List.of(new Zone(0, 0, 100)),
                List.of(), 320, 48);
        for (BiomePatch patch : plan.patches()) {
            assertTrue(Math.max(Math.abs(patch.x()), Math.abs(patch.z())) >= 148, patch.toString());
        }
    }

    @Test
    void testWaterBiomesGoOnWaterAndMountainBiomesOnHighGround() {
        List<Site> sites = new ArrayList<>(land("forest"));
        sites.replaceAll(s -> {
            if (s.x() > 200 && s.z() > 200) {
                return new Site(s.x(), 62, s.z(), "forest", true);
            }
            return s.x() < -200 ? new Site(s.x(), 140, s.z(), "forest", false) : s;
        });
        Plan plan = BiomePlan.plan(List.of("deep_ocean", "jagged_peaks", "plains"), sites, List.of(), List.of(), 320, 48);
        assertTrue(plan.patches().get(0).x() > 200 && plan.patches().get(0).z() > 200);
        assertTrue(plan.patches().get(1).x() < -200);
        assertTrue(fromMiddle(plan.patches().get(2)) < 150);
        // With no water anywhere, the ocean still goes somewhere
        assertTrue(BiomePlan.plan(List.of("ocean"), land("forest"), List.of(), List.of(), 320, 48).left().isEmpty());
    }

    @Test
    void testABiomeTheLandHasIsNotWipedOut() {
        List<Site> sites = new ArrayList<>(land("forest"));
        // A little river next to the middle
        sites.replaceAll(s -> s.x() == 80 && Math.abs(s.z()) < 100 ? new Site(80, 62, s.z(), "river", true) : s);
        long rivers = sites.stream().filter(s -> s.biome().equals("river")).count();
        List<String> many = new ArrayList<>();
        for (int i = 0; i < 30; i++) {
            many.add("desert");
        }
        Plan plan = BiomePlan.plan(many, sites, List.of(), List.of(), 320, 48);
        long covered = sites.stream().filter(s -> s.biome().equals("river")).filter(s -> plan.patches().stream()
                .anyMatch(p -> Math.hypot((double) p.x() - s.x(), (double) p.z() - s.z()) <= p.radius())).count();
        assertTrue(rivers - covered >= BiomePlan.KEEP, rivers + " " + covered);
    }

    @Test
    void testPatchesShrinkToFitAndTheLastAreLeftOutWhenTheyCannot() {
        List<String> many = new ArrayList<>();
        for (int i = 0; i < 40; i++) {
            many.add("biome" + i);
        }
        Plan plan = BiomePlan.plan(many, land("forest"), List.of(), List.of(), 320, 80);
        assertTrue(plan.left().isEmpty(), plan.left().toString());
        assertTrue(plan.radius() < 80 && plan.radius() >= BiomePlan.SMALLEST);
        // Far too many for any size
        for (int i = 40; i < 400; i++) {
            many.add("biome" + i);
        }
        plan = BiomePlan.plan(many, land("forest"), List.of(), List.of(), 320, 48);
        assertFalse(plan.left().isEmpty());
        assertEquals("biome399", plan.left().get(plan.left().size() - 1));
        assertEquals("biome0", plan.patches().get(0).biome());
        assertEquals(400, plan.patches().size() + plan.left().size());
    }
}
