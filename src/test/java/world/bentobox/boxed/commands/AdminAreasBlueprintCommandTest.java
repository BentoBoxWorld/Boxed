package world.bentobox.boxed.commands;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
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
import world.bentobox.bentobox.blueprints.Blueprint;
import world.bentobox.bentobox.managers.BlueprintsManager;
import world.bentobox.boxed.Boxed;
import world.bentobox.boxed.CommonTestSetup;
import world.bentobox.boxed.workshop.Workshop;
import world.bentobox.boxed.workshop.WorkshopManager;

/**
 * Tests choosing the blueprint that new boxes of the area being worked on are given.
 */
class AdminAreasBlueprintCommandTest extends CommonTestSetup {

    private static final String PREFIX = "boxed.commands.boxadmin.areas.blueprint.";

    private AdminAreasBlueprintCommand cmd;
    private WorkshopManager manager;
    private User user;
    private World workshopWorld;

    @BeforeEach
    void setUpCommand() {
        Boxed addon = mock(Boxed.class);
        manager = mock(WorkshopManager.class);
        when(addon.getWorkshop()).thenReturn(manager);
        when(addon.getPlugin()).thenReturn(plugin);
        BlueprintsManager blueprints = mock(BlueprintsManager.class);
        when(plugin.getBlueprintsManager()).thenReturn(blueprints);
        Blueprint plain = mock(Blueprint.class);
        when(blueprints.getBlueprints(addon)).thenReturn(Map.of("island", plain, "hut", plain));
        when(manager.get()).thenReturn(Optional.of(new Workshop(5L, "biomes/none.yml", null)));
        when(manager.getBlueprintName(any())).thenReturn("island");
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
        cmd = new AdminAreasBlueprintCommand(parent);

        user = mock(User.class);
        when(user.isPlayer()).thenReturn(false);
        when(user.getPlayer()).thenReturn(mockPlayer);
        when(user.getWorld()).thenReturn(workshopWorld);
    }

    @Test
    void testSetup() {
        assertEquals("blueprint", cmd.getLabel());
        assertEquals("admin.areas.blueprint", cmd.getPermission());
        assertFalse(cmd.isOnlyPlayer());
    }

    @Test
    void testNoWorkshop() {
        when(manager.get()).thenReturn(Optional.empty());
        assertFalse(cmd.execute(user, "blueprint", List.of()));
        verify(user).sendMessage("boxed.commands.boxadmin.areas.edit.none", "[label]", "boxadmin");
    }

    @Test
    void testConsoleGetsTheList() {
        assertTrue(cmd.execute(user, "blueprint", List.of()));
        verify(user).sendMessage(PREFIX + "current", "[name]", "island");
        verify(user).sendMessage(PREFIX + "list", "[description]", "hut, island");
    }

    @Test
    void testChoose() {
        assertTrue(cmd.execute(user, "blueprint", List.of("HUT")));
        verify(manager).setBlueprint(Environment.NORMAL, "hut");
        verify(user).sendMessage(PREFIX + "chosen", "[name]", "hut", "[label]", "boxadmin");
        // A mocked blueprint has no blocks, so no sign
        verify(user).sendMessage(PREFIX + "no-sign");
        // The console is shown nothing
        verify(manager, never()).showBlueprint(any());
    }

    @Test
    void testChooseInTheNetherAndSeeIt() {
        when(user.isPlayer()).thenReturn(true);
        when(workshopWorld.getEnvironment()).thenReturn(Environment.NETHER);
        when(manager.showBlueprint(mockPlayer)).thenReturn(42);
        assertTrue(cmd.execute(user, "blueprint", List.of("hut")));
        verify(manager).setBlueprint(Environment.NETHER, "hut");
        verify(user).sendMessage(PREFIX + "chosen-nether", "[name]", "hut", "[label]", "boxadmin");
        verify(user, never()).sendMessage(PREFIX + "no-sign");
        verify(user).sendMessage(PREFIX + "shown", "[number]", "42", "[label]", "boxadmin");
    }

    @Test
    void testShowWithNoPlacePicked() {
        when(user.isPlayer()).thenReturn(true);
        when(manager.showBlueprint(mockPlayer)).thenReturn(-1);
        assertFalse(cmd.execute(user, "blueprint", List.of("show")));
        verify(user).sendMessage(PREFIX + "nothing-to-show", "[number]", "-1", "[label]", "boxadmin");
    }

    @Test
    void testBackToTheUsualOne() {
        assertTrue(cmd.execute(user, "blueprint", List.of("default")));
        verify(manager).setBlueprint(Environment.NORMAL, null);
        verify(user).sendMessage(PREFIX + "usual", "[name]", "island");
    }

    @Test
    void testRefusals() {
        assertFalse(cmd.execute(user, "blueprint", List.of("castle")));
        verify(user).sendMessage(PREFIX + "unknown", "[name]", "castle", "[description]", "hut, island");
        assertFalse(cmd.execute(user, "blueprint", List.of("hut", "more")));
        when(user.isPlayer()).thenReturn(true);
        when(workshopWorld.getEnvironment()).thenReturn(Environment.THE_END);
        assertFalse(cmd.execute(user, "blueprint", List.of("hut")));
        verify(user).sendMessage(PREFIX + "end");
        verify(manager, never()).setBlueprint(any(), any());
    }

    @Test
    void testTabComplete() {
        assertEquals(List.of("hut", "island", "show", "default"),
                cmd.tabComplete(user, "blueprint", List.of("areas", "blueprint", "")).orElseThrow());
        assertTrue(cmd.tabComplete(user, "blueprint", List.of("areas", "blueprint", "hut", "")).isEmpty());
    }
}
