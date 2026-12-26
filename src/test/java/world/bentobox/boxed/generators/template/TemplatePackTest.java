package world.bentobox.boxed.generators.template;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Tests packing a template and unpacking it again.
 */
class TemplatePackTest {

    @TempDir
    Path dir;

    private static RawChunk chunk(int stoneAt) {
        short[][] sections = new short[2][];
        sections[0] = new short[RawChunk.SECTION_BLOCKS];
        sections[0][stoneAt] = 1;
        return new RawChunk(0, List.of("minecraft:air", "minecraft:stone"), sections, new int[] { 0, 0 },
                List.of(), List.of());
    }

    private static RawBiomes biomes(String name) {
        return new RawBiomes(0, List.of(name), new byte[8 * 16]);
    }

    private File template() throws IOException {
        File file = dir.resolve("made/normal.bxt").toFile();
        TemplateFile.Writer writer = new TemplateFile.Writer(file, 2, 99L);
        writer.put(-2, -2, chunk(5).encode(), biomes("minecraft:plains"));
        writer.put(1, 0, chunk(77).encode(), biomes("minecraft:desert"));
        writer.close();
        return file;
    }

    private byte[] pack(File file, List<Integer> progress) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        TemplatePack.pack(file, bytes, progress::add);
        return bytes.toByteArray();
    }

    @Test
    void testAPackedTemplateComesBackTheSame() throws IOException {
        File made = template();
        List<Integer> progress = new ArrayList<>();
        byte[] pack = pack(made, progress);
        assertEquals(List.of(25, 50, 75, 100), progress);

        File copy = dir.resolve("copy/normal.bxt").toFile();
        TemplatePack.unpack(new ByteArrayInputStream(pack), copy);
        try (TemplateFile a = new TemplateFile(made); TemplateFile b = new TemplateFile(copy)) {
            assertEquals(2, b.getSize());
            assertEquals(99L, b.getSeed());
            for (int x = -2; x < 2; x++) {
                for (int z = -2; z < 2; z++) {
                    assertArrayEquals(a.read(x, z), b.read(x, z), x + "," + z);
                }
            }
            assertEquals(chunk(77), RawChunk.decode(b.read(1, 0)));
            assertArrayEquals(a.readBiomes(), b.readBiomes());
            assertNull(b.readBiomes()[b.slot(0, 0)]);
        }
    }

    @Test
    void testSomethingElseIsRefused() {
        File copy = dir.resolve("copy/normal.bxt").toFile();
        ByteArrayInputStream notAPack = new ByteArrayInputStream(new byte[] { 1, 2, 3, 4, 5, 6 });
        assertThrows(IOException.class, () -> TemplatePack.unpack(notAPack, copy));
        assertFalse(copy.exists());
    }

    @Test
    void testAPackThatIsCutShortLeavesNothingBehind() throws IOException {
        byte[] pack = pack(template(), new ArrayList<>());
        File copy = dir.resolve("copy/normal.bxt").toFile();
        ByteArrayInputStream half = new ByteArrayInputStream(Arrays.copyOf(pack, pack.length / 2));
        assertThrows(IOException.class, () -> TemplatePack.unpack(half, copy));
        assertFalse(copy.exists());
        File[] left = copy.getParentFile().listFiles();
        assertTrue(left == null || left.length == 0);
    }
}
