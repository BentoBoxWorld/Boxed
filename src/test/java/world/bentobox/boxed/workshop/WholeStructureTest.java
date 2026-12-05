package world.bentobox.boxed.workshop;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.bukkit.ChunkSnapshot;
import org.bukkit.Material;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import world.bentobox.boxed.reach.LandSurvey;
import world.bentobox.boxed.reach.LandSurvey.Kind;

/**
 * Tests the record of a whole structure the game built in the workshop, and finding where
 * it was built.
 */
class WholeStructureTest {

    private static final WholeStructure MANSION = new WholeStructure("minecraft:Mansion", 100, 60, -40, 178, 92, 20,
            List.of(new WholeStructure.Mob("evoker", 120, 70, -10), new WholeStructure.Mob("vindicator", 130, 64, 5)));

    @Test
    void testNameAndMeasurements() {
        assertEquals("mansion", MANSION.id());
        assertEquals(139, MANSION.centreX());
        assertEquals(-10, MANSION.centreZ());
        assertEquals(40, MANSION.reach());
        assertTrue(MANSION.contains(100, 20));
        assertFalse(MANSION.contains(99, 0));
    }

    @Test
    void testStructuresFileEntriesAreMeasuredFromTheMiddle() {
        assertEquals("mansion,20,60,-56,98,92,4", MANSION.zone(80, 16));
        assertEquals(List.of("evoker,40,70,-26", "vindicator,50,64,-11"), MANSION.mobLines(80, 16));
        WholeStructure back = WholeStructure.ofZone("mansion,20,60,-56,98,92,4", 80, 16, MANSION.mobs());
        assertEquals(MANSION, back);
    }

    @Test
    void testTextRoundTrip() {
        assertEquals("mansion,100,60,-40,178,92,20;evoker@120,70,-10;vindicator@130,64,5", MANSION.text());
        assertEquals(MANSION, WholeStructure.parse(MANSION.text()));
        WholeStructure igloo = new WholeStructure("igloo", 1, 2, 3, 4, 5, 6, List.of());
        assertEquals(igloo, WholeStructure.parse(igloo.text()));
    }

    @Test
    void testBadLines() {
        assertNull(WholeStructure.parse("mansion,1,2,3"));
        assertNull(WholeStructure.parse("mansion,a,2,3,4,5,6"));
        assertNull(WholeStructure.ofZone(",1,2,3,4,5,6", 0, 0, List.of()));
        // A monster that cannot be read is left out
        assertTrue(WholeStructure.parse("igloo,1,2,3,4,5,6;zombie@x;creeper").mobs().isEmpty());
    }

    @Test
    void testAWholeStructureCountsAsItsPieces() {
        LandSurvey survey = new LandSurvey(320);
        // A village that starts 40 blocks east, and a mansion the middle is inside
        survey.addWholeStructures(List.of("village_plains,40,60,-20,120,90,30", "mansion,-10,60,-10,60,90,60",
                "not a structure"), false);
        survey.addWholeStructures(List.of("bastion_remnant,0,30,100,50,80,160"), true);
        int village = LandSurvey.sizeFor(40, 0);
        assertEquals(village, survey.sizeNeeded(Kind.STRUCTURE, "village/plains/*", 1));
        // The rules that turn a village into villagers and a golem see it too
        assertEquals(village, survey.sizeNeeded(Kind.STRUCTURE, "village/*/villagers/*", 1));
        assertEquals(village, survey.sizeNeeded(Kind.STRUCTURE, "village/common/iron_golem", 1));
        assertEquals(1, survey.sizeNeeded(Kind.STRUCTURE, "woodland_mansion/*", 1));
        assertEquals(LandSurvey.sizeFor(0, 100), survey.sizeNeeded(Kind.NETHER_STRUCTURE, "bastion/*", 1));
        assertEquals(-1, survey.sizeNeeded(Kind.STRUCTURE, "igloo/*", 1));
    }

    @Test
    void testTheStructuresFileIsReplaced() {
        YamlConfiguration file = new YamlConfiguration();
        file.set("normal.1,2,3", "igloo/top,NONE,NONE");
        file.set("whole.normal", List.of("igloo,1,2,3,4,5,6"));
        file.set("mobs.nether", List.of("piglin,1,2,3"));
        file.set("other", "kept");
        YamlConfiguration listed = new YamlConfiguration();
        listed.set("nether.4,5,6", "bastion/x,NONE,NONE");
        listed.set("whole.normal", List.of("mansion,20,60,-56,98,92,4"));
        listed.set("mobs.normal", List.of("evoker,40,70,-26"));
        AreaMaker.replaceStructures(file, listed);
        assertFalse(file.contains("normal"));
        assertEquals("bastion/x,NONE,NONE", file.getString("nether.4,5,6"));
        assertEquals(List.of("mansion,20,60,-56,98,92,4"), file.getStringList("whole.normal"));
        assertEquals(List.of("evoker,40,70,-26"), file.getStringList("mobs.normal"));
        assertFalse(file.contains("mobs.nether"));
        assertEquals("kept", file.getString("other"));
    }

    private static ChunkSnapshot chunk(int cx, int cz, Map<String, Material> blocks) {
        ChunkSnapshot s = Mockito.mock(ChunkSnapshot.class);
        Mockito.when(s.getX()).thenReturn(cx);
        Mockito.when(s.getZ()).thenReturn(cz);
        Mockito.when(s.getBlockType(Mockito.anyInt(), Mockito.anyInt(), Mockito.anyInt())).thenAnswer(i -> blocks
                .getOrDefault(i.getArgument(0) + "," + i.getArgument(1) + "," + i.getArgument(2), Material.AIR));
        return s;
    }

    @Test
    void testWhereTheLandChanged() {
        Map<Long, ChunkSnapshot> before = new HashMap<>();
        Map<Long, ChunkSnapshot> after = new HashMap<>();
        before.put(LandDiff.key(0, 0), chunk(0, 0, Map.of("1,64,1", Material.STONE)));
        after.put(LandDiff.key(0, 0), chunk(0, 0, Map.of("1,64,1", Material.STONE, "3,65,4", Material.OAK_PLANKS)));
        before.put(LandDiff.key(-1, 2), chunk(-1, 2, Map.of("15,70,0", Material.DIRT)));
        after.put(LandDiff.key(-1, 2), chunk(-1, 2, Map.of()));
        // A chunk that was not looked at before is not compared
        after.put(LandDiff.key(5, 5), chunk(5, 5, Map.of("0,64,0", Material.STONE)));
        int[] box = LandDiff.changed(before, after, 60, 76);
        assertEquals(List.of(-1, 65, 4, 3, 70, 32), List.of(box[0], box[1], box[2], box[3], box[4], box[5]));
        assertNull(LandDiff.changed(before, before, 60, 76));
    }

    @Test
    void testWholeStructuresAreReadBackWithTheirMonsters() {
        YamlConfiguration file = new YamlConfiguration();
        file.set("whole.normal", List.of(MANSION.zone(80, 16), "igloo,200,60,200,207,66,207", "broken"));
        List<String> mobs = new java.util.ArrayList<>(MANSION.mobLines(80, 16));
        mobs.add("zombie,500,64,500");
        mobs.add("broken");
        file.set("mobs.normal", mobs);
        // The middle is not on the corner of a chunk, but everything is measured from one
        List<WholeStructure> read = WorkshopManager.readWholeStructures(file, org.bukkit.World.Environment.NORMAL,
                new int[] { 85, 30 });
        assertEquals(2, read.size());
        assertEquals(MANSION, read.get(0));
        // The zombie is in neither, so it belongs to neither
        assertTrue(read.get(1).mobs().isEmpty());
        assertTrue(WorkshopManager.readWholeStructures(file, org.bukkit.World.Environment.NETHER, new int[] { 0, 0 })
                .isEmpty());
    }

    @Test
    void testContains() {
        WholeStructure s = new WholeStructure("igloo", 10, 60, -20, 16, 70, -12, java.util.List.of());
        org.junit.jupiter.api.Assertions.assertTrue(s.contains(10, 60, -20, 0));
        org.junit.jupiter.api.Assertions.assertTrue(s.contains(16, 70, -12, 0));
        org.junit.jupiter.api.Assertions.assertFalse(s.contains(17, 65, -15, 0));
        org.junit.jupiter.api.Assertions.assertTrue(s.contains(17, 65, -15, 1));
        org.junit.jupiter.api.Assertions.assertFalse(s.contains(12, 59, -15, 0));
    }
}
