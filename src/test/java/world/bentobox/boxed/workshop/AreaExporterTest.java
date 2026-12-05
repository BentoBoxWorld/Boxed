package world.bentobox.boxed.workshop;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.bukkit.World.Environment;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import world.bentobox.bentobox.blueprints.dataobjects.BlueprintBundle;
import world.bentobox.boxed.Boxed;
import world.bentobox.boxed.CommonTestSetup;
import world.bentobox.boxed.areas.Area;
import world.bentobox.boxed.areas.AreaManager;
import world.bentobox.boxed.areas.AreaPacks;
import world.bentobox.boxed.generators.template.RawBiomes;
import world.bentobox.boxed.generators.template.TemplateFile;

/**
 * Tests writing an area out as a pack, and that another server gets the same area from it.
 */
class AreaExporterTest extends CommonTestSetup {

    private static final String YAML = """
            areas:
              default:
                biomes: biomes.yml
              hills:
                seed: 5
                centre: 160,-320
                nether-centre: 16,48
                biomes: biomes/none.yml
                structures: structures-hills.yml
                start: 3,70,-4
                patches:
                - 16,80,32,meadow
                requires: default
                unlocks-next-at: 40
            """;

    @TempDir
    Path dir;
    private File data;
    private Boxed addon;
    private Area hills;
    private AreaExporter exporter;

    @BeforeEach
    void setUpExporter() throws Exception {
        data = dir.resolve("data").toFile();
        Files.createDirectories(data.toPath().resolve("blueprints"));
        Files.writeString(new File(data, "areas.yml").toPath(), YAML);
        Files.writeString(new File(data, "structures-hills.yml").toPath(), "structures");
        Files.writeString(new File(data, "blueprints/hills.json").toPath(), "{}");
        Files.writeString(new File(data, "blueprints/hills_start.blueprint").toPath(), "blueprint");
        AreaManager areas = new AreaManager(YamlConfiguration.loadConfiguration(new File(data, "areas.yml")),
                new File(data, "areas/grid.yml"), 1L, new ArrayList<String>()::add);
        hills = areas.getArea("hills");
        addon = mock(Boxed.class);
        when(addon.getAreas()).thenReturn(areas);
        when(addon.getDataFolder()).thenReturn(data);
        when(addon.getPlugin()).thenReturn(plugin);
        when(addon.getTemplateFile(any(), any())).thenAnswer(call -> new File(data, "areas/"
                + call.getArgument(0, Area.class).id() + "/"
                + call.getArgument(1, Environment.class).name().toLowerCase(Locale.ENGLISH) + ".bxt"));
        BlueprintBundle bundle = new BlueprintBundle();
        bundle.setUniqueId("hills");
        bundle.setBlueprints(new java.util.EnumMap<>(Map.of(Environment.NORMAL, "hills_start")));
        when(bm.getBlueprintBundles(addon)).thenReturn(Map.of("hills", bundle));
        land(Environment.NORMAL, "minecraft:plains");
        land(Environment.NETHER, "minecraft:nether_wastes");
        exporter = new AreaExporter(addon);
    }

    private void land(Environment env, String biome) throws IOException {
        TemplateFile.Writer writer = new TemplateFile.Writer(addon.getTemplateFile(hills, env), 1, 5L);
        writer.put(0, -1, new byte[0], new RawBiomes(0, List.of(biome), new byte[16]));
        writer.close();
    }

    @Test
    void testThePackHasEverythingTheAreaNeeds() throws IOException {
        exporter.writeSettings(hills, true);
        List<Integer> progress = new ArrayList<>();
        long bytes = exporter.packLand(hills, progress::add);
        File pack = exporter.packFolder(hills);
        assertEquals(new File(data, "export/hills"), pack);
        assertTrue(bytes > 0);
        assertEquals(100, progress.get(progress.size() - 1));
        assertTrue(new File(pack, "area.yml").exists());
        assertTrue(new File(pack, "files/structures-hills.yml").exists());
        assertTrue(new File(pack, "files/blueprints/hills.json").exists());
        assertTrue(new File(pack, "files/blueprints/hills_start.blueprint").exists());
        assertTrue(new File(pack, "land/normal.bxp").exists());
        assertTrue(new File(pack, "land/nether.bxp").exists());
        // The area has no End, and its biomes file comes with Boxed
        assertFalse(new File(pack, "land/the_end.bxp").exists());
    }

    @Test
    void testBlueprintsCanBeLeftOutAndAnOldPackIsReplaced() throws IOException {
        exporter.writeSettings(hills, true);
        exporter.writeSettings(hills, false);
        File pack = exporter.packFolder(hills);
        assertTrue(new File(pack, "files/structures-hills.yml").exists());
        assertFalse(new File(pack, "files/blueprints").exists());
    }

    @Test
    void testAnotherServerGetsTheSameArea() throws IOException {
        exporter.writeSettings(hills, true);
        exporter.packLand(hills, p -> { });
        // Another server, with the pack in its import folder
        File other = dir.resolve("other").toFile();
        Path to = other.toPath().resolve(AreaPacks.IMPORT).resolve("hills");
        Path from = exporter.packFolder(hills).toPath();
        try (var files = Files.walk(from)) {
            for (Path path : files.toList()) {
                Path target = to.resolve(from.relativize(path).toString());
                if (Files.isDirectory(path)) {
                    Files.createDirectories(target);
                } else {
                    Files.copy(path, target);
                }
            }
        }
        List<String> errors = new ArrayList<>();
        assertEquals(List.of("hills"), AreaPacks.install(null, other, s -> { }, errors::add));
        assertTrue(errors.isEmpty(), errors.toString());

        AreaManager theirs = new AreaManager(YamlConfiguration.loadConfiguration(new File(other, "areas.yml")),
                new File(other, "areas/grid.yml"), 1L, errors::add);
        Area copy = theirs.getArea("hills");
        assertEquals(hills, copy);
        assertEquals(addon.getAreas().getStart("hills"), theirs.getStart("hills"));
        assertEquals(addon.getAreas().getPatches("hills", Environment.NORMAL),
                theirs.getPatches("hills", Environment.NORMAL));
        assertEquals("structures", Files.readString(new File(other, "structures-hills.yml").toPath()));
        for (String land : List.of("normal.bxt", "nether.bxt")) {
            try (TemplateFile a = new TemplateFile(new File(data, "areas/hills/" + land));
                    TemplateFile b = new TemplateFile(new File(other, "areas/hills/" + land))) {
                assertEquals(a.getSeed(), b.getSeed());
                assertArrayEquals(a.readBiomes(), b.readBiomes());
            }
        }
    }
}
