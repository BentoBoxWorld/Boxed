package world.bentobox.boxed.workshop;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

import org.bukkit.World.Environment;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import world.bentobox.boxed.reach.Requirements;
import world.bentobox.boxed.workshop.AutoPlan.Choice;
import world.bentobox.boxed.workshop.AutoPlan.Site;
import world.bentobox.boxed.workshop.AutoPlan.Zone;
import world.bentobox.boxed.workshop.StructureCatalogue.Entry;
import world.bentobox.boxed.workshop.StructureCatalogue.Importance;

/**
 * Tests the rules for placing structures automatically.
 */
class AutoPlanTest {

    private static final StructureCatalogue SHIPPED = new StructureCatalogue(
            YamlConfiguration.loadConfiguration(new File("src/main/resources/structure-places.yml")));

    private static Entry entry(String id, int reach, boolean underground, String... biomes) {
        return new Entry(id, id, Environment.NORMAL, Set.of(biomes), reach, underground, 0, false);
    }

    /**
     * Sites every 32 blocks across a box of 320, all of one biome.
     */
    private static List<Site> land(String biome) {
        List<Site> sites = new ArrayList<>();
        for (int x = -304; x < 320; x += 32) {
            for (int z = -304; z < 320; z += 32) {
                sites.add(new Site(x, 64, z, biome, "deep_dark", false));
            }
        }
        return sites;
    }

    @Test
    void testNeededOnesGoFirstAndRepeatsLast() {
        Map<String, Integer> wanted = new LinkedHashMap<>();
        wanted.put("igloo", 1);
        wanted.put("village", 200);
        wanted.put("mansion", 2);
        List<String> order = AutoPlan.order(wanted, Map.of("village", Importance.OPTIONAL, "mansion",
                Importance.ESSENTIAL, "igloo", Importance.NONE));
        assertEquals(203, order.size());
        // One of each, the needed one first, before any second one
        assertEquals(List.of("mansion", "village", "igloo", "mansion", "village", "village"), order.subList(0, 6));
    }

    @Test
    void testNothingAskedForIsNothingToDo() {
        assertTrue(AutoPlan.order(Map.of("village", 0), Map.of()).isEmpty());
    }

    @Test
    void testAStructureGoesInItsBiomeNearTheMiddleButNotOnIt() {
        List<Site> sites = new ArrayList<>(land("plains"));
        sites.add(new Site(176, 70, 176, "jungle", "deep_dark", false));
        Choice choice = AutoPlan.choose(List.of(entry("jungle_pyramid", 10, false, "jungle")), sites, List.of(),
                Set.of(), 320, true, new Random(1));
        assertNotNull(choice);
        assertEquals(176, choice.site().x());
        // Anywhere in the plains: the nearest that leaves the starting place alone
        choice = AutoPlan.choose(List.of(entry("village_plains", 72, false, "plains")), sites, List.of(), Set.of(), 320,
                true, new Random(1));
        assertNotNull(choice);
        assertEquals(112, Math.max(Math.abs(choice.site().x()), Math.abs(choice.site().z())));
    }

    @Test
    void testStructuresKeepApartAndRunOutOfRoom() {
        List<Site> sites = land("plains");
        Entry village = entry("village_plains", 72, false, "plains");
        List<Zone> taken = new ArrayList<>();
        int placed = 0;
        Choice choice;
        while ((choice = AutoPlan.choose(List.of(village), sites, taken, Set.of(), 320, false, new Random(placed))) != null) {
            Site s = choice.site();
            assertTrue(taken.stream().noneMatch(z -> z.clashes(s.x(), s.z(), 72, false)));
            assertTrue(Math.max(Math.abs(s.x()), Math.abs(s.z())) + 72 <= 320);
            taken.add(new Zone(s.x(), s.z(), 72, false));
            placed++;
        }
        // A box 640 across holds a handful of villages, not 200
        assertTrue(placed >= 4 && placed <= 16, "placed " + placed);
        assertEquals(AutoPlan.Failure.NO_ROOM, AutoPlan.why(List.of(village), sites));
        // An ancient city still fits, because it is under them
        assertNotNull(AutoPlan.choose(List.of(entry("ancient_city", 115, true, "deep_dark")), sites, taken, Set.of(), 320,
                true, new Random(1)));
    }

    @Test
    void testNoBiomeIsReported() {
        List<Entry> igloo = List.of(entry("igloo", 8, false, "snowy_plains"));
        assertNull(AutoPlan.choose(igloo, land("desert"), List.of(), Set.of(), 320, true, new Random(1)));
        assertEquals(AutoPlan.Failure.NO_BIOME, AutoPlan.why(igloo, land("desert")));
    }

    @Test
    void testAKindNotYetPlacedGoesFirst() {
        List<Site> sites = new ArrayList<>(land("plains"));
        sites.add(new Site(-240, 64, 240, "desert", "deep_dark", false));
        List<Entry> villages = List.of(entry("village_plains", 72, false, "plains"),
                entry("village_desert", 72, false, "desert"));
        for (int seed = 0; seed < 10; seed++) {
            Choice choice = AutoPlan.choose(villages, sites, List.of(), Set.of("village_plains"), 320, false,
                    new Random(seed));
            assertEquals("village_desert", choice.entry().id());
        }
    }

    @Test
    void testShippedCatalogue() {
        assertTrue(SHIPPED.getGroups().containsAll(List.of("village", "mansion", "igloo", "ancient_city",
                "trial_chambers", "trail_ruins", "desert_pyramid", "jungle_pyramid", "pillager_outpost", "swamp_hut",
                "bee", "bastion_remnant")));
        assertEquals(5, SHIPPED.getEntries("village").size());
        assertEquals("village", SHIPPED.groupOf("village_taiga"));
        assertEquals("bee", SHIPPED.groupOf("boxed/bee"));
        assertEquals(Environment.NETHER, SHIPPED.getEntries("bastion_remnant").get(0).env());
        assertTrue(SHIPPED.getEntries("ancient_city").get(0).underground());
        assertTrue(SHIPPED.getEntries("jungle_pyramid").get(0).fits("jungle", "x"));
        // Every whole structure is one the scoring rules can count
        Entry city = SHIPPED.getEntries("ancient_city").get(0);
        assertTrue(city.fits("plains", "deep_dark") && !city.fits("deep_dark", "plains"));
    }

    @Test
    void testImportanceComesFromWhatAdvancementsNeed() {
        Requirements rules = new Requirements(
                YamlConfiguration.loadConfiguration(new File("src/main/resources/requirements.yml")), s -> {});
        assertEquals(Importance.ESSENTIAL, SHIPPED.rate("mansion", rules).importance());
        assertEquals(Importance.ESSENTIAL, SHIPPED.rate("jungle_pyramid", rules).importance());
        assertEquals(Importance.ESSENTIAL, SHIPPED.rate("village", rules).importance());
        // A bee brings a mob that also comes from the land
        assertEquals(Importance.OPTIONAL, SHIPPED.rate("frog", rules).importance());
        Map<String, Importance> all = new LinkedHashMap<>();
        SHIPPED.getGroups().forEach(g -> all.put(g, SHIPPED.rate(g, rules).importance()));
        System.out.println("RATINGS " + all);
    }

    /**
     * Land that is plains in the west and desert in the east.
     */
    private static List<Site> twoBiomes() {
        List<Site> sites = new ArrayList<>();
        for (int x = -304; x < 320; x += 32) {
            for (int z = -304; z < 320; z += 32) {
                sites.add(new Site(x, 64, z, x < 0 ? "plains" : "desert", "deep_dark", false));
            }
        }
        return sites;
    }

    @Test
    void testBiomesWithNothingOnThemAreBare() {
        List<Site> sites = twoBiomes();
        assertEquals(Set.of("plains", "desert"), Set.copyOf(AutoPlan.bare(sites, List.of())));
        // A structure counts for the biome its middle is in; one under the ground does not count
        List<Zone> taken = List.of(new Zone(-100, 40, 30, false), new Zone(100, 40, 60, true));
        assertEquals(List.of("desert"), AutoPlan.bare(sites, taken));
        // One that reaches the edge of a biome counts for the biome next to it as well
        assertEquals(List.of(), AutoPlan.bare(sites, List.of(new Zone(-30, 40, 30, false))));
    }

    @Test
    void testBareBiomeGetsSomethingSmallThatBelongsThere() {
        List<Entry> entries = List.of(entry("village_desert", 72, false, "desert"), entry("camp_desert", 12, false,
                "desert"), entry("camp_plains", 12, false, "plains"), entry("cage", 6, false),
                entry("mineshaft", 12, true));
        Choice choice = AutoPlan.fill("desert", entries, twoBiomes(), List.of(), Map.of(), 320, new Random(1));
        assertNotNull(choice);
        assertEquals("camp_desert", choice.entry().id());
        assertEquals("desert", choice.site().surface());
    }

    @Test
    void testAnywhereStructuresFillLandButNotWater() {
        List<Entry> entries = List.of(entry("cage", 6, false));
        assertEquals("cage", AutoPlan.fill("plains", entries, twoBiomes(), List.of(), Map.of(), 320, new Random(1))
                .entry().id());
        assertNull(AutoPlan.fill("cold_ocean", entries, land("cold_ocean"), List.of(), Map.of(), 320, new Random(1)));
        assertNull(AutoPlan.fill("river", entries, land("river"), List.of(), Map.of(), 320, new Random(1)));
    }

    @Test
    void testTheKindTheLandHasFewestOfIsUsed() {
        List<Entry> entries = List.of(entry("camp", 12, false, "plains"), entry("portal", 10, false, "plains"));
        for (int seed = 0; seed < 10; seed++) {
            assertEquals("portal", AutoPlan.fill("plains", entries, twoBiomes(), List.of(), Map.of("camp", 2), 320,
                    new Random(seed)).entry().id());
        }
    }

    @Test
    void testNothingBuriedOrBigFillsABiome() {
        List<Entry> entries = List.of(entry("buried_treasure", 4, false, "plains"), entry("mansion", 45, false,
                "plains"));
        assertNull(AutoPlan.fill("plains", entries, twoBiomes(), List.of(), Map.of(), 320, new Random(1)));
    }

    @Test
    void testShippedCatalogueFillsCommonBiomes() {
        List<Entry> entries = SHIPPED.getGroups().stream().flatMap(g -> SHIPPED.getEntries(g).stream())
                .filter(e -> e.env() == Environment.NORMAL).toList();
        for (String biome : List.of("plains", "desert", "forest", "taiga", "swamp", "jungle", "savanna", "badlands",
                "snowy_plains", "ocean", "beach", "meadow", "mushroom_fields")) {
            // The sea is under water
            List<Site> sites = land(biome).stream()
                    .map(s -> new Site(s.x(), s.y(), s.z(), s.surface(), s.deep(), biome.equals("ocean"))).toList();
            assertNotNull(AutoPlan.fill(biome, entries, sites, List.of(), Map.of(), 320, new Random(1)), biome);
        }
    }

    @Test
    void testStructuresOfTheSeaOnlyGoWhereThereIsWater() {
        Entry wreck = entry("shipwreck", 14, false, "ocean", "deep_ocean");
        Entry beached = entry("shipwreck_beached", 14, false, "beach");
        Entry city = new Entry("city", "city", Environment.NORMAL, Set.of("ocean"), 14, true, 0, false);
        assertTrue(wreck.inWater());
        // A beach is land, and what is under the ground is not in the water
        org.junit.jupiter.api.Assertions.assertFalse(beached.inWater());
        org.junit.jupiter.api.Assertions.assertFalse(city.inWater());
        org.junit.jupiter.api.Assertions.assertFalse(entry("hut", 8, false).inWater());

        // An ocean biome that was put over dry land: no wreck
        List<Site> sites = land("ocean");
        assertNull(AutoPlan.choose(List.of(wreck), sites, new ArrayList<>(), Set.of(), 320, true, new Random(1)));
        assertNull(AutoPlan.fill("ocean", List.of(wreck), sites, new ArrayList<>(), Map.of(), 320, new Random(1)));
        assertEquals(AutoPlan.Failure.NO_BIOME, AutoPlan.why(List.of(wreck), sites));
        // One place of it is under water, and that is where the wreck goes
        sites.add(new Site(200, 62, -200, "ocean", "deep_dark", true));
        assertEquals(200, AutoPlan.choose(List.of(wreck), sites, new ArrayList<>(), Set.of(), 320, true, new Random(1))
                .site().x());
        assertEquals(200, AutoPlan.fill("ocean", List.of(wreck), sites, new ArrayList<>(), Map.of(), 320, new Random(1))
                .site().x());
        // Anything else is as before
        assertEquals("shipwreck_beached", AutoPlan.choose(List.of(beached), land("beach"), new ArrayList<>(), Set.of(),
                320, true, new Random(1)).entry().id());
    }

    @Test
    void testTheStructuresOfTheSeaThatComeWithBoxed() {
        for (String id : List.of("shipwreck", "monument", "ocean_ruin_cold", "ocean_ruin_warm", "ruined_portal_ocean")) {
            assertTrue(SHIPPED.getEntries(SHIPPED.groupOf(id)).stream().filter(e -> e.id().equals(id))
                    .allMatch(Entry::inWater), id);
        }
        assertTrue(SHIPPED.getEntries("shipwreck").stream().filter(e -> e.id().equals("shipwreck_beached"))
                .noneMatch(Entry::inWater));
    }
}
