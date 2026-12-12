package world.bentobox.boxed.advancements;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;

/**
 * Tests which advancements are found to be for walking into a biome.
 */
class StartBiomeTest {

    private static final String ONE = """
            {"criteria": {"a": {"trigger": "minecraft:location", "conditions": {"player": {
              "type": "minecraft:entity_properties", "entity": "this",
              "predicate": {"minecraft:location": {"biomes": %s}}}}}}%s}
            """;

    private static Map<String, String> shipped() throws IOException {
        Map<String, String> files = new HashMap<>();
        Path root = new File("src/main/resources/advancements").toPath();
        try (Stream<Path> paths = Files.walk(root)) {
            for (Path p : paths.filter(f -> f.toString().endsWith(".json")).toList()) {
                files.put(root.relativize(p).toString().replace(File.separatorChar, '/'), Files.readString(p));
            }
        }
        return files;
    }

    @Test
    void testOneBiome() {
        Map<String, Set<String>> found = StartBiome
                .entries(Map.of("bentobox/exploration/desert.json", ONE.formatted("\"minecraft:desert\"", "")));
        assertEquals(Map.of("bentobox:exploration/desert", Set.of("desert")), found);
    }

    @Test
    void testAListOfBiomes() {
        Map<String, Set<String>> found = StartBiome.entries(
                Map.of("x/y.json", ONE.formatted("[\"minecraft:swamp\", \"minecraft:mangrove_swamp\"]", "")));
        assertEquals(Set.of("swamp", "mangrove_swamp"), found.get("x:y"));
    }

    @Test
    void testATagIsNotRead() {
        assertTrue(StartBiome.entries(Map.of("x/y.json", ONE.formatted("\"#minecraft:is_ocean\"", ""))).isEmpty());
    }

    @Test
    void testSomethingElseAskedForIsNotABiomeAdvancement() {
        String text = ONE.replace("{\"biomes\": %s}", "{\"biomes\": %s, \"structures\": \"minecraft:mansion\"}");
        assertTrue(StartBiome.entries(Map.of("x/y.json", text.formatted("\"minecraft:dark_forest\"", ""))).isEmpty());
        assertTrue(StartBiome.entries(Map.of("x/y.json", "{\"criteria\": {\"a\": {\"trigger\": \"minecraft:tick\"}}}"))
                .isEmpty());
        assertTrue(StartBiome.entries(Map.of("x/y.json", "not json", "tags/item/x.json", "{}")).isEmpty());
    }

    @Test
    void testShippedAdvancements() throws IOException {
        Map<String, Set<String>> found = StartBiome.entries(shipped());
        assertEquals(Set.of("desert"), found.get("bentobox:exploration/desert"));
        // Any one of several biomes earns these
        assertTrue(found.get("bentobox:exploration/mountain").contains("meadow"));
        assertTrue(found.get("bentobox:exploration/jungle_in").contains("bamboo_jungle"));
        assertEquals(Set.of("crimson_forest"), found.get("minecraft:nether/crimson_forest"));
        // Every biome is needed for these, so starting in one of them earns nothing
        assertFalse(found.containsKey("bentobox:exploration/biomes_explore_all"));
        assertFalse(found.containsKey("bentobox:ocean/all_oceans"));
        assertFalse(found.containsKey("minecraft:adventure/adventuring_time"));
        assertEquals(14, found.size());
    }
}
