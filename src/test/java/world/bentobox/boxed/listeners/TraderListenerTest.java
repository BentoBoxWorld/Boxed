package world.bentobox.boxed.listeners;

import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.UUID;

import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import world.bentobox.bentobox.api.user.User;
import world.bentobox.bentobox.managers.RanksManager;
import world.bentobox.boxed.AdvancementsManager;
import world.bentobox.boxed.Boxed;
import world.bentobox.boxed.CommonTestSetup;
import world.bentobox.boxed.advancements.TraderManager;

/**
 * Tests using a land deed.
 */
class TraderListenerTest extends CommonTestSetup {

    private static final String PREFIX = "boxed.trader.";
    private Boxed addon;
    private AdvancementsManager advancements;
    private TraderManager traders;
    private ItemStack deed;
    private User user;
    private MockedStatic<User> mockedUser;
    private TraderListener listener;

    @Override
    @BeforeEach
    public void setUp() {
        super.setUp();
        addon = mock(Boxed.class);
        advancements = mock(AdvancementsManager.class);
        traders = mock(TraderManager.class);
        when(addon.getAdvManager()).thenReturn(advancements);
        when(addon.getTraders()).thenReturn(traders);
        when(addon.getIslands()).thenReturn(im);
        when(addon.inWorld(world)).thenReturn(true);
        deed = mock(ItemStack.class);
        when(deed.getAmount()).thenReturn(3);
        when(traders.isDeed(deed)).thenReturn(true);
        UUID uuid = UUID.randomUUID();
        when(mockPlayer.getUniqueId()).thenReturn(uuid);
        when(mockPlayer.getWorld()).thenReturn(world);
        when(mockPlayer.getLocation()).thenReturn(location);
        when(im.getIslandAt(location)).thenReturn(Optional.of(island));
        when(island.getRank(uuid)).thenReturn(RanksManager.MEMBER_RANK);
        when(island.getProtectionRange()).thenReturn(8);
        when(advancements.addDeed(mockPlayer, island)).thenReturn(true);
        user = mock(User.class);
        mockedUser = Mockito.mockStatic(User.class);
        mockedUser.when(() -> User.getInstance(mockPlayer)).thenReturn(user);
        listener = new TraderListener(addon);
    }

    @Override
    @AfterEach
    public void tearDown() throws Exception {
        mockedUser.closeOnDemand();
        super.tearDown();
    }

    private PlayerInteractEvent use(Action action, ItemStack item, EquipmentSlot hand) {
        return new PlayerInteractEvent(mockPlayer, action, item, null, org.bukkit.block.BlockFace.UP, hand);
    }

    @Test
    void testADeedUsedInTheBoxMakesItLargerAndIsUsedUp() {
        PlayerInteractEvent e = use(Action.RIGHT_CLICK_AIR, deed, EquipmentSlot.HAND);
        listener.onUse(e);
        verify(advancements).addDeed(mockPlayer, island);
        verify(deed).setAmount(2);
        verify(user).sendMessage(PREFIX + "deed-used", "[number]", "8");
        assertSame(org.bukkit.event.Event.Result.DENY, e.useItemInHand());
    }

    @Test
    void testADeedIsKeptWhenThePlayerIsNotInTheirBox() {
        when(island.getRank(any(UUID.class))).thenReturn(RanksManager.VISITOR_RANK);
        listener.onUse(use(Action.RIGHT_CLICK_BLOCK, deed, EquipmentSlot.HAND));
        verify(advancements, never()).addDeed(any(), any());
        verify(deed, never()).setAmount(org.mockito.ArgumentMatchers.anyInt());
        verify(user).sendMessage(PREFIX + "deed-away");
    }

    @Test
    void testADeedIsKeptWhenTheBoxHasAllItsLand() {
        when(advancements.addDeed(mockPlayer, island)).thenReturn(false);
        listener.onUse(use(Action.RIGHT_CLICK_AIR, deed, EquipmentSlot.HAND));
        verify(deed, never()).setAmount(org.mockito.ArgumentMatchers.anyInt());
        verify(user).sendMessage(PREFIX + "deed-full");
    }

    @Test
    void testOtherThingsAndOtherClicksAreLeftAlone() {
        ItemStack paper = mock(ItemStack.class);
        PlayerInteractEvent other = use(Action.RIGHT_CLICK_AIR, paper, EquipmentSlot.HAND);
        listener.onUse(other);
        listener.onUse(use(Action.LEFT_CLICK_AIR, deed, EquipmentSlot.HAND));
        listener.onUse(use(Action.RIGHT_CLICK_AIR, deed, EquipmentSlot.OFF_HAND));
        verify(advancements, never()).addDeed(any(), any());
        assertNotSame(org.bukkit.event.Event.Result.DENY, other.useItemInHand());
    }
}
