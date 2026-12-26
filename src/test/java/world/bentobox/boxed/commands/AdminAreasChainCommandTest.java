package world.bentobox.boxed.commands;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import world.bentobox.bentobox.api.commands.CompositeCommand;
import world.bentobox.bentobox.api.user.User;
import world.bentobox.boxed.Boxed;
import world.bentobox.boxed.CommonTestSetup;
import world.bentobox.boxed.areas.AreaManager;

/**
 * Tests putting areas in a chain.
 */
class AdminAreasChainCommandTest extends CommonTestSetup {

    private static final String PREFIX = "boxed.commands.boxadmin.areas.chain.";
    private static final String YAML = """
            areas:
              default:
                biomes: biomes.yml
              hills:
                seed: 5
              ice:
                seed: 6
            """;

    @TempDir
    Path dir;
    private AdminAreasChainCommand cmd;
    private AreaManager areas;
    private User user;
    private File file;

    @BeforeEach
    void setUpCommand() throws Exception {
        file = dir.resolve("areas.yml").toFile();
        Files.writeString(file.toPath(), YAML);
        YamlConfiguration config = YamlConfiguration.loadConfiguration(file);
        areas = new AreaManager(config, dir.resolve("areas/grid.yml").toFile(), 1L, new ArrayList<String>()::add);
        Boxed addon = mock(Boxed.class);
        when(addon.getAreas()).thenReturn(areas);
        when(addon.getDataFolder()).thenReturn(dir.toFile());

        CompositeCommand top = mock(CompositeCommand.class);
        CompositeCommand parent = mock(CompositeCommand.class);
        when(parent.getParent()).thenReturn(top);
        when(parent.getAddon()).thenReturn(addon);
        when(parent.getTopLabel()).thenReturn("boxadmin");
        when(parent.getPermissionPrefix()).thenReturn("");
        when(parent.getWorld()).thenReturn(world);
        when(parent.getSubCommands()).thenReturn(new HashMap<>());
        cmd = new AdminAreasChainCommand(parent);
        user = mock(User.class);
    }

    private YamlConfiguration written() {
        return YamlConfiguration.loadConfiguration(file);
    }

    @Test
    void testSetup() {
        assertEquals("chain", cmd.getLabel());
        assertEquals("admin.areas.chain", cmd.getPermission());
        assertFalse(cmd.isOnlyPlayer());
    }

    @Test
    void testChainingTakesEffectAndIsWritten() {
        assertTrue(cmd.execute(user, "chain", List.of("hills", "default", "60")));
        assertEquals("default", areas.getArea("hills").requires());
        assertEquals(60, areas.getArea("default").unlockSize());
        assertEquals(60, areas.getDefaultArea().unlockSize());
        assertEquals(List.of(areas.getArea("hills")), areas.getUnlockedBy(areas.getArea("default")));
        assertEquals("default", written().getString("areas.hills.requires"));
        assertEquals(60, written().getInt("areas.default.unlocks-next-at"));
        // What was there is kept
        assertEquals(5, written().getInt("areas.hills.seed"));
        verify(user).sendMessage(org.mockito.ArgumentMatchers.eq(PREFIX + "set"), any(String[].class));
    }

    @Test
    void testFreeingAnArea() {
        cmd.execute(user, "chain", List.of("hills", "default", "60"));
        assertTrue(cmd.execute(user, "chain", List.of("hills", "none")));
        assertNull(areas.getArea("hills").requires());
        assertNull(written().getString("areas.hills.requires"));
        assertTrue(areas.getUnlockedBy(areas.getArea("default")).isEmpty());
    }

    @Test
    void testLoopsAreRefused() {
        cmd.execute(user, "chain", List.of("hills", "default", "60"));
        cmd.execute(user, "chain", List.of("ice", "hills", "80"));
        assertFalse(cmd.execute(user, "chain", List.of("default", "ice", "10")));
        assertFalse(cmd.execute(user, "chain", List.of("hills", "hills", "10")));
        assertNull(areas.getArea("default").requires());
        verify(user, times(2)).sendMessage(org.mockito.ArgumentMatchers.eq(PREFIX + "loop"),
                any(String[].class));
    }

    @Test
    void testUnknownAreasAndBadSizes() {
        assertFalse(cmd.execute(user, "chain", List.of("nowhere", "default", "60")));
        assertFalse(cmd.execute(user, "chain", List.of("hills", "nowhere", "60")));
        verify(user, times(2)).sendMessage("boxed.commands.boxadmin.areas.unknown-area");
        assertNull(areas.getArea("hills").requires());
    }

    @Test
    void testNoArgumentsListsTheChain() {
        cmd.execute(user, "chain", List.of("hills", "default", "60"));
        assertTrue(cmd.execute(user, "chain", List.of()));
        verify(user).sendMessage(PREFIX + "header");
        verify(user).sendMessage(org.mockito.ArgumentMatchers.eq(PREFIX + "entry"), any(String[].class));
    }
}
