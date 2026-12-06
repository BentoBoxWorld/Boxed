package world.bentobox.boxed.commands;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.bukkit.World;
import org.bukkit.World.Environment;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import world.bentobox.bentobox.api.commands.CompositeCommand;
import world.bentobox.bentobox.api.user.User;
import world.bentobox.boxed.Boxed;
import world.bentobox.boxed.CommonTestSetup;
import world.bentobox.boxed.workshop.Workshop;
import world.bentobox.boxed.workshop.WorkshopManager;

/**
 * Tests setting where new boxes of the area being worked on start.
 */
class AdminAreasStartCommandTest extends CommonTestSetup {

    private static final String PREFIX = "boxed.commands.boxadmin.areas.start.";
    private static final Workshop.Starter CHEST = new Workshop.Starter(10, 70, -4, "WEST", true, true, 9, 70, -4,
            Map.of());

    private AdminAreasStartCommand cmd;
    private WorkshopManager manager;
    private Workshop workshop;
    private User user;
    private World workshopWorld;

    @BeforeEach
    void setUpCommand() {
        Boxed addon = mock(Boxed.class);
        manager = mock(WorkshopManager.class);
        when(addon.getWorkshop()).thenReturn(manager);
        workshop = new Workshop(5L, "biomes/none.yml", null);
        when(manager.get()).thenReturn(Optional.of(workshop));
        workshopWorld = mock(World.class);
        when(workshopWorld.getEnvironment()).thenReturn(Environment.NORMAL);
        when(manager.isWorkshopWorld(workshopWorld)).thenReturn(true);

        CompositeCommand top = mock(CompositeCommand.class);
        CompositeCommand parent = mock(CompositeCommand.class);
        when(parent.getParent()).thenReturn(top);
        when(parent.getAddon()).thenReturn(addon);
        when(parent.getTopLabel()).thenReturn("boxadmin");
        when(parent.getPermissionPrefix()).thenReturn("");
        when(parent.getWorld()).thenReturn(world);
        when(parent.getSubCommands()).thenReturn(new HashMap<>());
        cmd = new AdminAreasStartCommand(parent);

        user = mock(User.class);
        when(user.isPlayer()).thenReturn(true);
        when(user.getPlayer()).thenReturn(mockPlayer);
        when(user.getWorld()).thenReturn(workshopWorld);
        when(user.getTranslation(anyString())).thenAnswer(i -> i.getArgument(0));
        when(user.getTranslation(anyString(), any(String[].class))).thenAnswer(i -> i.getArgument(0));
    }

    @Test
    void testSetup() {
        assertEquals("start", cmd.getLabel());
        assertEquals("admin.areas.start", cmd.getPermission());
        assertFalse(cmd.isOnlyPlayer());
    }

    @Test
    void testNoWorkshop() {
        when(manager.get()).thenReturn(Optional.empty());
        assertFalse(cmd.execute(user, "start", List.of("here")));
        verify(user).sendMessage("boxed.commands.boxadmin.areas.edit.none", "[label]", "boxadmin");
    }

    @Test
    void testStartHereWithAChest() {
        when(manager.makeStart(mockPlayer, true, true, true)).thenReturn(CHEST.withItems(
                Map.of(13, new org.bukkit.inventory.ItemStack(org.bukkit.Material.BREAD, 3))));
        when(manager.showBlueprint(mockPlayer)).thenReturn(2);
        assertTrue(cmd.execute(user, "start", List.of("HERE")));
        verify(user).sendMessage(PREFIX + "made-chest", "[xyz]", "10,70,-4", "[description]", "bread x3", "[label]",
                "boxadmin");
        verify(user).sendMessage(PREFIX + "shown");
    }

    @Test
    void testStartHereWithNothing() {
        when(manager.makeStart(mockPlayer, true, false, true))
                .thenReturn(new Workshop.Starter(10, 70, -4, "WEST", true, false, 9, 70, -4, Map.of()));
        assertTrue(cmd.execute(user, "start", List.of("here", "nochest")));
        verify(user).sendMessage(PREFIX + "made", "[xyz]", "10,70,-4", "[description]", PREFIX + "empty", "[label]",
                "boxadmin");
        when(manager.makeStart(mockPlayer, true, true, false)).thenReturn(null);
        assertFalse(cmd.execute(user, "start", List.of("here", "nofill")));
        verify(user).sendMessage(PREFIX + "outside");
    }

    @Test
    void testStartHereWithTheAreasBlueprint() {
        when(manager.makeStart(mockPlayer, false, false, false)).thenReturn(CHEST.withBlueprint());
        assertTrue(cmd.execute(user, "start", List.of("only")));
        verify(user).sendMessage(PREFIX + "made-only", "[xyz]", "10,70,-4", "[description]", PREFIX + "empty",
                "[label]", "boxadmin");
    }

    @Test
    void testClearAndStatusFromTheConsole() {
        when(user.isPlayer()).thenReturn(false);
        workshop.setStarter(Environment.NORMAL, CHEST);
        assertTrue(cmd.execute(user, "start", List.of()));
        verify(user).sendMessage(PREFIX + "status", "[description]", PREFIX + "at-simple");
        assertTrue(cmd.execute(user, "start", List.of("clear")));
        verify(manager).clearStart(Environment.NORMAL);
        verify(user).sendMessage(PREFIX + "cleared");
        // The console stands nowhere
        assertFalse(cmd.execute(user, "start", List.of("here")));
        verify(user).sendMessage(PREFIX + "not-here");
        verify(manager, never()).makeStart(any(), anyBoolean(), anyBoolean(), anyBoolean());
    }

    @Test
    void testBadParameters() {
        assertFalse(cmd.execute(user, "start", List.of("there")));
        assertFalse(cmd.execute(user, "start", List.of("here", "gold")));
        verify(manager, never()).makeStart(any(), anyBoolean(), anyBoolean(), anyBoolean());
    }

    @Test
    void testTabComplete() {
        assertEquals(List.of("here", "chest", "only", "show", "clear"),
                cmd.tabComplete(user, "start", List.of("areas", "start", "")).orElseThrow());
        assertEquals(List.of("nochest", "nofill"),
                cmd.tabComplete(user, "start", List.of("areas", "start", "here", "")).orElseThrow());
    }

    @Test
    void testChestOpensTheStartersChest() {
        when(manager.openChest(eq(mockPlayer), any())).thenReturn(true);
        assertTrue(cmd.execute(user, "start", List.of("chest")));
        verify(user, never()).sendMessage(PREFIX + "no-chest", "[label]", "boxadmin");
    }

    @Test
    void testChestNeedsAStarterChest() {
        when(manager.openChest(eq(mockPlayer), any())).thenReturn(false);
        assertFalse(cmd.execute(user, "start", List.of("chest")));
        verify(user).sendMessage(PREFIX + "no-chest", "[label]", "boxadmin");
        // The console cannot open a chest
        when(user.isPlayer()).thenReturn(false);
        assertFalse(cmd.execute(user, "start", List.of("chest")));
        verify(user).sendMessage(PREFIX + "not-here");
    }
}
