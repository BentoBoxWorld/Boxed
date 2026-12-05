package world.bentobox.boxed.advancements;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.bukkit.NamespacedKey;
import org.junit.jupiter.api.Test;

import world.bentobox.boxed.advancements.BuiltInAdvancements.StructureCriterion;

/**
 * Tests turning the name of a placed structure piece into the names advancements use.
 */
class StructureIdsTest {

    @Test
    void testVillagesAreNamedByTheirKind() {
        assertEquals(Set.of("village_plains"), StructureIds.of("village/plains/houses/plains_small_house_1", false));
        assertEquals(Set.of("village_snowy"), StructureIds.of("minecraft:village/snowy/town_centers/snowy_meeting_point_1", false));
        // Paths and lamp posts belong to no one kind
        assertTrue(StructureIds.of("village/common/iron_golem", false).isEmpty());
    }

    @Test
    void testNamesThatDifferFromTheFolder() {
        assertEquals(Set.of("ocean_ruin_cold"), StructureIds.of("underwater_ruin/big_brick_1", false));
        assertEquals(Set.of("ocean_ruin_warm"), StructureIds.of("underwater_ruin/big_warm_4", false));
        assertEquals(Set.of("mansion"), StructureIds.of("woodland_mansion/entrance", false));
        assertEquals(Set.of("nether_fossil"), StructureIds.of("nether_fossils/fossil_1", true));
        assertEquals(Set.of("bastion_remnant", "bastion"), StructureIds.of("bastion/units/center_pieces/center_0", true));
        assertEquals(Set.of("shipwreck", "shipwreck_beached"), StructureIds.of("shipwreck/with_mast", false));
    }

    @Test
    void testRuinedPortals() {
        assertEquals(Set.of("ruined_portal"), StructureIds.of("ruined_portal/portal_1", false));
        assertEquals(Set.of("ruined_portal", "ruined_portal_nether"), StructureIds.of("ruined_portal/portal_1", true));
    }

    @Test
    void testOthersKeepTheNameOfTheirFolder() {
        assertEquals(Set.of("igloo"), StructureIds.of("igloo/top", false));
        assertEquals(Set.of("ancient_city"), StructureIds.of("ancient_city/city_center/city_center_1", false));
        assertEquals(Set.of("trial_chambers"), StructureIds.of("trial_chambers/corridor/end_1", false));
        assertEquals(Set.of("boxed"), StructureIds.of("boxed/bee", false));
    }

    @Test
    void testCriteriaThatAskForAStructureAreFound() {
        Map<NamespacedKey, String> advancements = new HashMap<>();
        advancements.put(NamespacedKey.fromString("bentobox:village/root"), """
                {"criteria":{"plains":{"trigger":"minecraft:location","conditions":{"player":{
                 "type":"minecraft:entity_properties","predicate":{"minecraft:location":{
                 "structures":"minecraft:village_plains"}}}}},
                 "any":{"trigger":"minecraft:location","conditions":{"player":{"predicate":{
                 "minecraft:location":{"structures":["minecraft:village_desert","village_plains"]}}}}},
                 "other":{"trigger":"minecraft:tick"}}}""");
        advancements.put(NamespacedKey.fromString("bentobox:ocean/swim"), "{\"criteria\":{\"a\":{}}}");
        advancements.put(NamespacedKey.fromString("bentobox:broken/one"), "structures but not json");
        Map<String, List<StructureCriterion>> found = BuiltInAdvancements.findStructureCriteria(advancements);
        assertEquals(Set.of("village_plains", "village_desert"), found.keySet());
        assertEquals(2, found.get("village_plains").size());
        assertEquals(List.of(new StructureCriterion(NamespacedKey.fromString("bentobox:village/root"), "any")),
                found.get("village_desert"));
    }
}
