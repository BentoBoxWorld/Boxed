package world.bentobox.boxed.generators.chunks;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.Random;

import org.bukkit.World.Environment;
import org.bukkit.generator.ChunkGenerator.ChunkData;
import org.bukkit.generator.WorldInfo;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import world.bentobox.boxed.Boxed;
import world.bentobox.boxed.Settings;
import world.bentobox.boxed.generators.template.TemplateChunk;

/**
 * Tests for {@link BoxedChunkGenerator}
 */
class BoxedChunkGeneratorTest {

    private final Boxed addon = mock(Boxed.class);
    private final WorldInfo worldInfo = mock(WorldInfo.class);
    private final ChunkData data = mock(ChunkData.class);
    private final TemplateChunk template = mock(TemplateChunk.class);
    private BoxedChunkGenerator gen;

    @BeforeEach
    void setUp() {
        when(worldInfo.getEnvironment()).thenReturn(Environment.NORMAL);
        when(addon.getTemplateChunk(Environment.NORMAL, 3, -4)).thenReturn(template);
        when(addon.getSettings()).thenReturn(new Settings());
        gen = new BoxedChunkGenerator(addon);
    }

    /**
     * From Minecraft 26.4 solid blocks placed in the noise stage turn into stone, so the
     * template must be copied in the surface stage.
     */
    @Test
    void testTemplateIsCopiedInSurfaceStage() {
        gen.generateNoise(worldInfo, new Random(), 3, -4, data);
        verifyNoInteractions(template, data);

        gen.generateSurface(worldInfo, new Random(), 3, -4, data);
        verify(template).copyTo(data);
    }

    @Test
    void testNoTemplateChunk() {
        gen.generateSurface(worldInfo, new Random(), 0, 0, data);
        verifyNoInteractions(data);
    }
}
