package world.bentobox.boxed.areas;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;

import org.bukkit.World.Environment;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import world.bentobox.boxed.generators.template.RawBiomes;
import world.bentobox.boxed.generators.template.TemplateFile;
import world.bentobox.boxed.generators.template.TemplatePack;

/**
 * Tests adding areas from packs.
 */
class AreaPacksTest {

    private static final String SETTINGS = """
            seed: 42
            centre: 16,32
            structures: structures-hills.yml
            patches:
            - 16,80,32,meadow
            """;

    @TempDir
    Path dir;
    private File data;
    private final List<String> log = new ArrayList<>();
    private final List<String> errors = new ArrayList<>();

    @BeforeEach
    void setUp() throws IOException {
        data = dir.resolve("data").toFile();
        Files.createDirectories(data.toPath());
        Files.writeString(new File(data, "areas.yml").toPath(), "areas:\n  default:\n    biomes: biomes.yml\n");
    }

    private byte[] land() throws IOException {
        File file = dir.resolve("made/normal.bxt").toFile();
        TemplateFile.Writer writer = new TemplateFile.Writer(file, 1, 42L);
        writer.put(0, 0, new byte[0], new RawBiomes(0, List.of("minecraft:plains"), new byte[16]));
        writer.close();
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        TemplatePack.pack(file, bytes, p -> { });
        return bytes.toByteArray();
    }

    private Map<String, byte[]> pack() throws IOException {
        Map<String, byte[]> files = new LinkedHashMap<>();
        files.put(AreaPacks.SETTINGS, SETTINGS.getBytes(StandardCharsets.UTF_8));
        files.put("files/structures-hills.yml", "from the pack".getBytes(StandardCharsets.UTF_8));
        files.put("files/blueprints/hills.json", "{}".getBytes(StandardCharsets.UTF_8));
        files.put(AreaPacks.landPath(Environment.NORMAL), land());
        return files;
    }

    private void toImport(String id, Map<String, byte[]> files) throws IOException {
        for (Map.Entry<String, byte[]> file : files.entrySet()) {
            Path to = data.toPath().resolve(AreaPacks.IMPORT).resolve(id).resolve(file.getKey());
            Files.createDirectories(to.getParent());
            Files.write(to, file.getValue());
        }
    }

    private File jar(String id, Map<String, byte[]> files) throws IOException {
        File jar = dir.resolve("Boxed.jar").toFile();
        try (OutputStream out = Files.newOutputStream(jar.toPath()); JarOutputStream zip = new JarOutputStream(out)) {
            zip.putNextEntry(new JarEntry("areas/README.md"));
            zip.closeEntry();
            for (Map.Entry<String, byte[]> file : files.entrySet()) {
                zip.putNextEntry(new JarEntry("areas/" + id + "/" + file.getKey()));
                zip.write(file.getValue());
                zip.closeEntry();
            }
        }
        return jar;
    }

    private List<String> install(File jar) {
        return AreaPacks.install(jar, data, log::add, errors::add);
    }

    private YamlConfiguration areas() {
        return YamlConfiguration.loadConfiguration(new File(data, "areas.yml"));
    }

    private File template(String id) {
        return new File(data, "areas/" + id + "/normal.bxt");
    }

    @Test
    void testAPackInTheImportFolderIsAdded() throws IOException {
        toImport("hills", pack());
        assertEquals(List.of("hills"), install(null));
        assertTrue(errors.isEmpty(), errors.toString());
        assertEquals(1, log.size());

        YamlConfiguration areas = areas();
        assertEquals(42, areas.getLong("areas.hills.seed"));
        assertEquals("16,32", areas.getString("areas.hills.centre"));
        assertEquals(List.of("16,80,32,meadow"), areas.getStringList("areas.hills.patches"));
        assertTrue(areas.contains("areas.default"));
        // The land is there to be played, and marked as not made here
        try (TemplateFile land = new TemplateFile(template("hills"))) {
            assertEquals(42L, land.getSeed());
        }
        assertTrue(AreaPacks.markerFile(data, "hills").exists());
        assertEquals("from the pack", Files.readString(new File(data, "structures-hills.yml").toPath()));
        assertTrue(new File(data, "blueprints/hills.json").exists());
    }

    @Test
    void testAnAreaTheServerHasIsLeftAlone() throws IOException {
        Files.writeString(new File(data, "areas.yml").toPath(), "areas:\n  hills:\n    seed: 7\n");
        Files.writeString(new File(data, "structures-hills.yml").toPath(), "mine");
        toImport("hills", pack());
        assertTrue(install(null).isEmpty());
        assertEquals(7, areas().getLong("areas.hills.seed"));
        assertFalse(template("hills").exists());
        assertEquals("mine", Files.readString(new File(data, "structures-hills.yml").toPath()));
    }

    @Test
    void testFilesTheAdminHasAreKept() throws IOException {
        Files.writeString(new File(data, "structures-hills.yml").toPath(), "mine");
        toImport("hills", pack());
        assertEquals(List.of("hills"), install(null));
        assertEquals("mine", Files.readString(new File(data, "structures-hills.yml").toPath()));
    }

    @Test
    void testAPackInTheJarIsOnlyOfferedOnce() throws IOException {
        File jar = jar("hills", pack());
        assertEquals(List.of("hills"), install(jar));
        assertTrue(template("hills").exists());
        // The admin takes the area out again
        Files.writeString(new File(data, "areas.yml").toPath(), "areas:\n  default:\n    biomes: biomes.yml\n");
        assertTrue(install(jar).isEmpty());
        assertFalse(areas().contains("areas.hills"));
        assertTrue(errors.isEmpty(), errors.toString());
    }

    @Test
    void testAPackWithDamagedLandIsNotAddedAndIsTriedAgain() throws IOException {
        Map<String, byte[]> files = pack();
        byte[] good = files.get(AreaPacks.landPath(Environment.NORMAL));
        files.put(AreaPacks.landPath(Environment.NORMAL), new byte[] { 1, 2, 3, 4, 5 });
        assertTrue(install(jar("hills", files)).isEmpty());
        assertEquals(1, errors.size());
        assertFalse(areas().contains("areas.hills"));
        assertFalse(template("hills").exists());
        // A jar that is right is used at the next start
        files.put(AreaPacks.landPath(Environment.NORMAL), good);
        assertEquals(List.of("hills"), install(jar("hills", files)));
    }

    @Test
    void testAPackCannotWriteOutsideTheDataFolder() throws IOException {
        Map<String, byte[]> files = pack();
        files.put("files/../../escaped.txt", new byte[] { 1 });
        assertEquals(List.of("hills"), install(jar("hills", files)));
        assertFalse(dir.resolve("escaped.txt").toFile().exists());
    }

    @Test
    void testBadNamesAndFoldersWithoutSettingsAreIgnored() throws IOException {
        Map<String, byte[]> files = pack();
        toImport("Not A Name!", files);
        files.remove(AreaPacks.SETTINGS);
        toImport("empty", files);
        assertTrue(install(null).isEmpty());
        assertTrue(errors.isEmpty(), errors.toString());
    }

    @Test
    void testLostLandIsUnpackedAgain() throws IOException {
        File jar = jar("hills", pack());
        install(jar);
        Files.delete(template("hills").toPath());
        assertTrue(AreaPacks.restore(jar, data, "hills", Environment.NORMAL));
        assertTrue(template("hills").exists());
        // The pack has no Nether
        assertFalse(AreaPacks.restore(jar, data, "hills", Environment.NETHER));
    }

    @Test
    void testLandMadeHereIsNotUnpacked() throws IOException {
        File jar = jar("hills", pack());
        // The server has its own area of that name, with nothing from a pack
        assertFalse(AreaPacks.restore(jar, data, "hills", Environment.NORMAL));
        assertFalse(template("hills").exists());
    }
}
