package world.bentobox.boxed.advancements;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

import org.bukkit.Material;
import org.bukkit.entity.Entity;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import world.bentobox.boxed.Boxed;
import world.bentobox.boxed.CommonTestSetup;
import world.bentobox.boxed.Settings;
import world.bentobox.boxed.advancements.TraderManager.Visit;
import world.bentobox.boxed.reach.Hints;
import world.bentobox.boxed.reach.LandSurvey.Kind;
import world.bentobox.boxed.reach.Requirements.Alternative;
import world.bentobox.boxed.reach.Requirements.Type;
import world.bentobox.boxed.reach.TraderOffer.Good;

/**
 * Tests when a trader comes to a box that is stuck and what it brings.
 */
class TraderManagerTest extends CommonTestSetup {

    private record Call(Material payment, List<Good> goods, int deeds) {
    }

    private Boxed addon;
    private Settings settings;
    private TraderManager manager;
    private final AtomicLong now = new AtomicLong(1_000_000L);
    private final List<Call> calls = new ArrayList<>();
    private final UUID trader = UUID.randomUUID();
    private Hints.Stuck stuck;

    @Override
    @BeforeEach
    public void setUp() {
        super.setUp();
        addon = mock(Boxed.class);
        settings = new Settings();
        when(addon.getSettings()).thenReturn(settings);
        when(addon.getPlugin()).thenReturn(plugin);
        HintManager hints = mock(HintManager.class);
        when(addon.getHints()).thenReturn(hints);
        when(island.getUniqueId()).thenReturn("box");
        when(island.getProtectionRange()).thenReturn(4);
        when(island.onIsland(any())).thenReturn(true);
        when(mockPlayer.getLocation()).thenReturn(location);
        mockedBukkit.when(() -> org.bukkit.Bukkit.getEntity(any())).thenReturn(null);
        stuck = new Hints.Stuck("minecraft:story/smelt_iron", List.of("block iron_ore (first at size 6)"),
                List.of(new Alternative(Type.RESOURCE, Kind.BLOCK, "iron_ore", 3)), 6);
        manager = new TraderManager(addon, now::get, (player, payment, goods, deeds) -> {
            calls.add(new Call(payment, goods, deeds));
            return trader;
        });
    }

    @Override
    @AfterEach
    public void tearDown() throws Exception {
        super.tearDown();
    }

    @Test
    void testTheTraderBringsWhatTheBoxLacksAndTheDeedsToReachIt() {
        assertEquals(Visit.CAME, manager.visit(mockPlayer, island, stuck));
        // Size 4 to size 6 is two deeds. Nothing is known of the land, so it is paid in dirt.
        assertEquals(List.of(new Call(Material.DIRT, List.of(new Good(Material.IRON_ORE, 3)), 2)), calls);
    }

    @Test
    void testNoMoreDeedsThanTheSettingAndAtLeastOne() {
        settings.setTraderDeeds(3);
        assertEquals(Visit.CAME, manager.visit(mockPlayer, island,
                new Hints.Stuck("a", List.of(), List.of(), 90)));
        assertEquals(3, calls.get(0).deeds());
        now.addAndGet(2_000_000L);
        // What the box waits for is not a matter of size
        assertEquals(Visit.CAME, manager.visit(mockPlayer, island, new Hints.Stuck("a", List.of(), List.of(), 2)));
        assertEquals(1, calls.get(1).deeds());
    }

    @Test
    void testTheTraderDoesNotComeAgainForAWhile() {
        assertEquals(Visit.CAME, manager.visit(mockPlayer, island, stuck));
        now.addAndGet(1_199_000L);
        assertEquals(Visit.WAIT, manager.visit(mockPlayer, island, stuck));
        now.addAndGet(1_000L);
        assertEquals(Visit.CAME, manager.visit(mockPlayer, island, stuck));
        assertEquals(2, calls.size());
    }

    @Test
    void testATraderThatIsStillThereIsNotJoinedByAnother() {
        assertEquals(Visit.CAME, manager.visit(mockPlayer, island, stuck));
        Entity there = mock(Entity.class);
        when(there.isValid()).thenReturn(true);
        mockedBukkit.when(() -> org.bukkit.Bukkit.getEntity(trader)).thenReturn(there);
        now.addAndGet(5_000_000L);
        assertEquals(Visit.HERE, manager.visit(mockPlayer, island, stuck));
        when(there.isValid()).thenReturn(false);
        assertEquals(Visit.CAME, manager.visit(mockPlayer, island, stuck));
    }

    @Test
    void testThePlayerHasToBeInTheBox() {
        when(island.onIsland(any())).thenReturn(false);
        assertEquals(Visit.AWAY, manager.visit(mockPlayer, island, stuck));
        assertEquals(0, calls.size());
    }

    @Test
    void testTheTraderCanBeTurnedOff() {
        settings.setTraderEnabled(false);
        assertEquals(Visit.OFF, manager.visit(mockPlayer, island, stuck));
        assertEquals(0, calls.size());
    }

    @Test
    void testATraderThatCouldNotBeMadeDoesNotStartTheWait() {
        TraderManager none = new TraderManager(addon, now::get, (player, payment, goods, deeds) -> null);
        assertEquals(Visit.AWAY, none.visit(mockPlayer, island, stuck));
        assertEquals(Visit.AWAY, none.visit(mockPlayer, island, stuck));
    }
}
