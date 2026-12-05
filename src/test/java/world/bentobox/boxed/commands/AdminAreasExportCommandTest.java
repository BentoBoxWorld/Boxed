package world.bentobox.boxed.commands;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.File;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Optional;
import java.util.function.IntConsumer;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;

import world.bentobox.bentobox.api.commands.CompositeCommand;
import world.bentobox.bentobox.api.user.User;
import world.bentobox.boxed.Boxed;
import world.bentobox.boxed.CommonTestSetup;
import world.bentobox.boxed.areas.Area;
import world.bentobox.boxed.areas.AreaManager;
import world.bentobox.boxed.workshop.AreaExporter;

/**
 * Tests the command that writes an area out as a pack.
 */
class AdminAreasExportCommandTest extends CommonTestSetup {

    private static final String PREFIX = "boxed.commands.boxadmin.areas.export.";

    @TempDir
    Path dir;
    private AdminAreasExportCommand cmd;
    private AreaExporter exporter;
    private Area hills;
    private User user;

    @BeforeEach
    void setUpCommand() throws Exception {
        YamlConfiguration config = new YamlConfiguration();
        config.set("areas.default.biomes", "biomes.yml");
        config.set("areas.hills.seed", 5);
        AreaManager areas = new AreaManager(config, dir.resolve("areas/grid.yml").toFile(), 1L,
                new ArrayList<String>()::add);
        hills = areas.getArea("hills");
        Boxed addon = mock(Boxed.class);
        when(addon.getAreas()).thenReturn(areas);
        when(addon.getPlugin()).thenReturn(plugin);

        CompositeCommand top = mock(CompositeCommand.class);
        CompositeCommand parent = mock(CompositeCommand.class);
        when(parent.getParent()).thenReturn(top);
        when(parent.getAddon()).thenReturn(addon);
        when(parent.getTopLabel()).thenReturn("boxadmin");
        when(parent.getPermissionPrefix()).thenReturn("");
        when(parent.getWorld()).thenReturn(world);
        when(parent.getSubCommands()).thenReturn(new HashMap<>());
        cmd = new AdminAreasExportCommand(parent);
        exporter = mock(AreaExporter.class);
        when(exporter.folder(hills)).thenReturn(new File("export/hills"));
        cmd.setExporter(exporter);
        user = mock(User.class);
    }

    /**
     * Runs what was handed to the scheduler: the packing, then what it sends back.
     */
    private void runTasks() {
        ArgumentCaptor<Runnable> packing = ArgumentCaptor.forClass(Runnable.class);
        verify(sch).runTaskAsynchronously(any(), packing.capture());
        packing.getValue().run();
        ArgumentCaptor<Runnable> back = ArgumentCaptor.forClass(Runnable.class);
        verify(sch, org.mockito.Mockito.atLeastOnce()).runTask(any(), back.capture());
        back.getAllValues().forEach(Runnable::run);
    }

    @Test
    void testSetup() {
        assertEquals("export", cmd.getLabel());
        assertEquals("admin.areas.export", cmd.getPermission());
        assertFalse(cmd.isOnlyPlayer());
    }

    @Test
    void testAnUnknownAreaIsRefused() throws IOException {
        assertFalse(cmd.execute(user, "export", List.of("nowhere")));
        verify(user).sendMessage("boxed.commands.boxadmin.areas.unknown-area");
        verify(exporter, never()).writeSettings(any(), anyBoolean());
    }

    @Test
    void testWrongArgumentsShowHelp() throws IOException {
        assertFalse(cmd.execute(user, "export", List.of()));
        assertFalse(cmd.execute(user, "export", List.of("hills", "everything")));
        verify(exporter, never()).writeSettings(any(), anyBoolean());
    }

    @Test
    void testAnAreaIsPackedAndTheAdminIsToldWhere() throws IOException {
        when(exporter.packLand(eq(hills), any())).thenAnswer(call -> {
            IntConsumer progress = call.getArgument(1);
            progress.accept(50);
            progress.accept(50);
            return 5L * 1024 * 1024;
        });
        when(user.isPlayer()).thenReturn(true);
        when(user.isOnline()).thenReturn(true);
        when(user.getPlayer()).thenReturn(mockPlayer);

        assertTrue(cmd.execute(user, "export", List.of("HILLS")));
        verify(exporter).writeSettings(hills, true);
        verify(user).sendMessage(eq(PREFIX + "started"), any(String[].class));
        // Nothing else can be packed until this is done
        assertFalse(cmd.execute(user, "export", List.of("hills")));
        verify(user).sendMessage(PREFIX + "busy");

        runTasks();
        // The same percentage is only shown once
        verify(mockPlayer, times(1)).sendActionBar((net.kyori.adventure.text.Component) any());
        verify(user).sendMessage(PREFIX + "done", "[name]", "hills", "[file]", "export/hills", "[size]", "5.0");
        verify(user).sendMessage(PREFIX + "how");
    }

    @Test
    void testBlueprintsCanBeLeftOut() throws IOException {
        assertTrue(cmd.execute(user, "export", List.of("hills", "noblueprints")));
        verify(exporter).writeSettings(hills, false);
    }

    @Test
    void testAFailureIsReportedAndAnotherCanBeStarted() throws IOException {
        when(exporter.packLand(eq(hills), any())).thenThrow(new IOException("disk full"));
        assertTrue(cmd.execute(user, "export", List.of("hills")));
        runTasks();
        verify(user).sendMessage(PREFIX + "failed");
        doThrow(new IOException("no folder")).when(exporter).writeSettings(any(), anyBoolean());
        assertFalse(cmd.execute(user, "export", List.of("hills")));
        verify(user, times(2)).sendMessage(PREFIX + "failed");
        verify(user, never()).sendMessage(PREFIX + "busy");
    }

    @Test
    void testTabComplete() {
        assertEquals(Optional.of(List.of("hills")), cmd.tabComplete(user, "export", List.of("areas", "export", "h")));
        assertEquals(Optional.of(List.of("noblueprints")),
                cmd.tabComplete(user, "export", List.of("areas", "export", "hills", "")));
    }
}
