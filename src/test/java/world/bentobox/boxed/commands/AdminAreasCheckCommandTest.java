package world.bentobox.boxed.commands;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.File;
import java.util.HashMap;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

import org.bukkit.World.Environment;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import world.bentobox.bentobox.api.commands.CompositeCommand;
import world.bentobox.bentobox.api.user.User;
import world.bentobox.boxed.Boxed;
import world.bentobox.boxed.CommonTestSetup;
import world.bentobox.boxed.areas.Area;
import world.bentobox.boxed.areas.AreaManager;
import world.bentobox.boxed.reach.AreaCheck;
import world.bentobox.boxed.reach.GrowthSimulator.Blocked;
import world.bentobox.boxed.reach.GrowthSimulator.Earned;
import world.bentobox.boxed.reach.GrowthSimulator.Result;
import world.bentobox.boxed.workshop.AreaMaker;
import world.bentobox.boxed.workshop.Workshop;
import world.bentobox.boxed.workshop.WorkshopManager;

/**
 * Tests checking the area being worked on, which needs no name.
 */
class AdminAreasCheckCommandTest extends CommonTestSetup {

    private static final String PREFIX = "boxed.commands.boxadmin.areas.";

    private AdminAreasCommand.Check cmd;
    private AreaMaker maker;
    private AreaManager areas;
    private WorkshopManager manager;
    private Workshop workshop;
    private User user;

    @BeforeEach
    void setUpCommand() {
        Boxed addon = mock(Boxed.class);
        manager = mock(WorkshopManager.class);
        areas = mock(AreaManager.class);
        maker = mock(AreaMaker.class);
        workshop = new Workshop(5L, "biomes.yml", null);
        workshop.setCentre(Environment.NORMAL, 160, -320);
        when(addon.getWorkshop()).thenReturn(manager);
        when(addon.getAreas()).thenReturn(areas);
        when(manager.get()).thenReturn(Optional.of(workshop));
        Area meadow = mock(Area.class);
        when(meadow.id()).thenReturn("meadow");
        when(areas.getAreas()).thenReturn(List.of(meadow));

        CompositeCommand top = mock(CompositeCommand.class);
        CompositeCommand parent = mock(CompositeCommand.class);
        when(parent.getParent()).thenReturn(top);
        when(parent.getAddon()).thenReturn(addon);
        when(parent.getTopLabel()).thenReturn("boxadmin");
        when(parent.getPermissionPrefix()).thenReturn("");
        when(parent.getWorld()).thenReturn(world);
        when(parent.getSubCommands()).thenReturn(new HashMap<>());
        cmd = new AdminAreasCommand.Check(parent);
        cmd.setMaker(maker);

        // The console
        user = mock(User.class);
        when(user.isPlayer()).thenReturn(false);
    }

    @Test
    void testNoNameChecksTheWorkshop() {
        Result result = new Result(List.of(new Earned("minecraft:story/mine_stone", 1, 1, 1)),
                List.of(new Blocked("minecraft:adventure/trade", 3, List.of("structure village/* (not in the land)"), true)),
                List.of(), 100, 320, List.of(100));
        AreaCheck.Outcome outcome = new AreaCheck.Outcome(null, result, "summary", null, List.of(), List.of());
        when(maker.checkHere(any()))
                .thenReturn(CompletableFuture.completedFuture(new AreaMaker.Checked(outcome, new File("report.txt"))));
        assertTrue(cmd.execute(user, "check", List.of()));
        verify(user).sendMessage(PREFIX + "check.started-here");
        verify(user).sendMessage(PREFIX + "check.points", "[earned]", "1", "[total]", "4", "[number]", "25");
        verify(user).sendMessage(PREFIX + "check.stops", "[size]", "100", "[max]", "320");
        verify(user).sendMessage(PREFIX + "check.lack.structure", "[number]", "1", "[label]", "boxadmin");
        verify(user).sendMessage(PREFIX + "check.report", "[file]", "report.txt");
        verify(user).sendMessage(PREFIX + "check.next", "[label]", "boxadmin");
    }

    @Test
    void testNoNameNeedsAWorkshopAndAPlace() {
        workshop = new Workshop(5L, "biomes.yml", null);
        when(manager.get()).thenReturn(Optional.of(workshop));
        assertFalse(cmd.execute(user, "check", List.of()));
        verify(user).sendMessage(PREFIX + "make.no-centre", "[label]", "boxadmin");
        when(manager.get()).thenReturn(Optional.empty());
        assertFalse(cmd.execute(user, "check", List.of()));
        verify(user).sendMessage(PREFIX + "check.no-workshop", "[label]", "boxadmin");
        verify(maker, never()).checkHere(any());
    }

    @Test
    void testBusyWorkshopIsNotChecked() {
        when(manager.isBusy()).thenReturn(true);
        assertFalse(cmd.execute(user, "check", List.of()));
        verify(user).sendMessage(PREFIX + "make.busy");
    }

    @Test
    void testUnknownAreaSaysWhatThereIs() {
        assertFalse(cmd.execute(user, "check", List.of("2")));
        verify(user).sendMessage(PREFIX + "check.unknown-area", "[label]", "boxadmin", "[areas]", "meadow");
    }
}
