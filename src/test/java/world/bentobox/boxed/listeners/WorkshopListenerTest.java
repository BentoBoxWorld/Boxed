package world.bentobox.boxed.listeners;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.UUID;

import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Cow;
import org.bukkit.entity.PiglinBrute;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.CreatureSpawnEvent.SpawnReason;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.event.world.EntitiesLoadEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;

import world.bentobox.boxed.Boxed;
import world.bentobox.boxed.CommonTestSetup;
import world.bentobox.boxed.workshop.WorkshopManager;

/**
 * Tests the rules for players in the workshop worlds.
 */
class WorkshopListenerTest extends CommonTestSetup {

    @Mock
    private Boxed addon;
    @Mock
    private WorkshopManager manager;
    @Mock
    private World workshopWorld;

    private final UUID uuid = UUID.randomUUID();
    private WorkshopListener listener;

    @Override
    @BeforeEach
    public void setUp() {
        super.setUp();
        when(addon.getPlugin()).thenReturn(plugin);
        when(addon.getAdminCommand()).thenReturn(java.util.Optional.empty());
        when(manager.isWorkshopWorld(workshopWorld)).thenReturn(true);
        when(mockPlayer.getUniqueId()).thenReturn(uuid);
        when(mockPlayer.getGameMode()).thenReturn(GameMode.SURVIVAL);
        mockedBukkit.when(Bukkit::getDefaultGameMode).thenReturn(GameMode.ADVENTURE);
        listener = new WorkshopListener(addon, manager);
    }

    @Override
    @AfterEach
    public void tearDown() throws Exception {
        super.tearDown();
    }

    private void runScheduled() {
        ArgumentCaptor<Runnable> task = ArgumentCaptor.forClass(Runnable.class);
        verify(sch).runTask(any(), task.capture());
        task.getValue().run();
    }

    @Test
    void testComingInGivesCreative() {
        when(mockPlayer.getWorld()).thenReturn(workshopWorld);
        listener.onChangedWorld(new PlayerChangedWorldEvent(mockPlayer, world));
        verify(manager).playerEntered(mockPlayer, GameMode.SURVIVAL);
        verify(mockPlayer).setGameMode(GameMode.CREATIVE);
    }

    @Test
    void testLeavingGivesTheOldGameModeBack() {
        when(mockPlayer.getWorld()).thenReturn(world);
        when(manager.playerLeft(mockPlayer)).thenReturn(GameMode.SPECTATOR);
        listener.onChangedWorld(new PlayerChangedWorldEvent(mockPlayer, workshopWorld));
        verify(mockPlayer).setGameMode(GameMode.SPECTATOR);
        // The border that marks the box is taken away
        verify(mockPlayer).setWorldBorder(null);
    }

    @Test
    void testLeavingWithNoOldGameModeGivesTheServerDefault() {
        when(mockPlayer.getWorld()).thenReturn(world);
        listener.onChangedWorld(new PlayerChangedWorldEvent(mockPlayer, workshopWorld));
        verify(mockPlayer).setGameMode(GameMode.ADVENTURE);
    }

    @Test
    void testOtherWorldChangesAreLeftAlone() {
        when(mockPlayer.getWorld()).thenReturn(world);
        listener.onChangedWorld(new PlayerChangedWorldEvent(mockPlayer, mock(World.class)));
        // Moving between the workshop's own dimensions changes nothing either
        World nether = mock(World.class);
        when(manager.isWorkshopWorld(nether)).thenReturn(true);
        when(mockPlayer.getWorld()).thenReturn(nether);
        listener.onChangedWorld(new PlayerChangedWorldEvent(mockPlayer, workshopWorld));
        verify(mockPlayer, never()).setGameMode(any());
    }

    @Test
    void testJoiningInsideGivesCreative() {
        when(mockPlayer.getWorld()).thenReturn(workshopWorld);
        listener.onJoin(new PlayerJoinEvent(mockPlayer, net.kyori.adventure.text.Component.empty()));
        verify(mockPlayer).setGameMode(GameMode.CREATIVE);
        verify(manager, never()).takeDisplaced(any());
    }

    @Test
    void testJoiningInsideShowsTheMarkerAgain() {
        when(mockPlayer.getWorld()).thenReturn(workshopWorld);
        when(mockPlayer.isOnline()).thenReturn(true);
        listener.onJoin(new PlayerJoinEvent(mockPlayer, net.kyori.adventure.text.Component.empty()));
        org.mockito.ArgumentCaptor<Runnable> later = org.mockito.ArgumentCaptor.forClass(Runnable.class);
        verify(sch).runTaskLater(any(), later.capture(), org.mockito.ArgumentMatchers.eq(40L));
        later.getValue().run();
        // The marker comes back, but not the border, which they may have hidden
        verify(manager).showCentre(mockPlayer, false);
    }

    @Test
    void testJoiningAfterTheWorkshopWentSendsThePlayerOut() {
        when(mockPlayer.getWorld()).thenReturn(world);
        when(manager.takeDisplaced(uuid)).thenReturn(GameMode.SURVIVAL);
        listener.onJoin(new PlayerJoinEvent(mockPlayer, net.kyori.adventure.text.Component.empty()));
        verify(mockPlayer).setGameMode(GameMode.SURVIVAL);
        runScheduled();
        verify(manager).sendOut(mockPlayer);
    }

    @Test
    void testJoiningNormallyDoesNothing() {
        when(mockPlayer.getWorld()).thenReturn(world);
        listener.onJoin(new PlayerJoinEvent(mockPlayer, net.kyori.adventure.text.Component.empty()));
        verify(mockPlayer, never()).setGameMode(any());
        verify(manager, never()).sendOut(any());
    }

    @Test
    void testDyingInsideComesBackWhereTheyDied() {
        when(mockPlayer.getWorld()).thenReturn(workshopWorld);
        when(mockPlayer.getLocation()).thenReturn(location);
        when(location.getWorld()).thenReturn(workshopWorld);
        PlayerDeathEvent death = mock(PlayerDeathEvent.class);
        when(death.getEntity()).thenReturn(mockPlayer);
        listener.onDeath(death);

        PlayerRespawnEvent respawn = mock(PlayerRespawnEvent.class);
        when(respawn.getPlayer()).thenReturn(mockPlayer);
        listener.onRespawn(respawn);
        verify(respawn).setRespawnLocation(location);
        runScheduled();
        verify(mockPlayer).setGameMode(GameMode.CREATIVE);
    }

    @Test
    void testSwapHandsOpensTheMenu() {
        when(mockPlayer.getWorld()).thenReturn(workshopWorld);
        PlayerSwapHandItemsEvent e = mock(PlayerSwapHandItemsEvent.class);
        when(e.getPlayer()).thenReturn(mockPlayer);
        listener.onSwapHands(e);
        verify(e).setCancelled(true);
        mockedBukkit.verify(() -> Bukkit.dispatchCommand(mockPlayer, "boxadmin areas edit"));
    }

    @Test
    void testSwapHandsElsewhereIsLeftAlone() {
        when(mockPlayer.getWorld()).thenReturn(world);
        PlayerSwapHandItemsEvent e = mock(PlayerSwapHandItemsEvent.class);
        when(e.getPlayer()).thenReturn(mockPlayer);
        listener.onSwapHands(e);
        verify(e, never()).setCancelled(true);
    }

    @Test
    void testDyingElsewhereIsLeftAlone() {
        when(mockPlayer.getWorld()).thenReturn(world);
        PlayerDeathEvent death = mock(PlayerDeathEvent.class);
        when(death.getEntity()).thenReturn(mockPlayer);
        listener.onDeath(death);
        PlayerRespawnEvent respawn = mock(PlayerRespawnEvent.class);
        when(respawn.getPlayer()).thenReturn(mockPlayer);
        listener.onRespawn(respawn);
        verify(respawn, never()).setRespawnLocation(any());
    }

    private CreatureSpawnEvent spawn(org.bukkit.entity.LivingEntity entity, World w, SpawnReason reason) {
        when(entity.getLocation()).thenReturn(new Location(w, 0, 64, 0));
        return new CreatureSpawnEvent(entity, reason);
    }

    @Test
    void testMonstersFromSpawnersAreStopped() {
        CreatureSpawnEvent e = spawn(mock(PiglinBrute.class), workshopWorld, SpawnReason.SPAWNER);
        listener.onMonsterSpawn(e);
        assertTrue(e.isCancelled());
    }

    @Test
    void testMonstersThatComeWithAStructureAreKept() {
        CreatureSpawnEvent e = spawn(mock(PiglinBrute.class), workshopWorld, SpawnReason.COMMAND);
        listener.onMonsterSpawn(e);
        assertFalse(e.isCancelled());
    }

    @Test
    void testAnimalsAndOtherWorldsAreLeftAlone() {
        CreatureSpawnEvent animal = spawn(mock(Cow.class), workshopWorld, SpawnReason.SPAWNER);
        listener.onMonsterSpawn(animal);
        assertFalse(animal.isCancelled());
        CreatureSpawnEvent elsewhere = spawn(mock(PiglinBrute.class), world, SpawnReason.SPAWNER);
        listener.onMonsterSpawn(elsewhere);
        assertFalse(elsewhere.isCancelled());
    }

    @Test
    void testMonstersOfTheLandAreKeptStill() {
        PiglinBrute brute = mock(PiglinBrute.class);
        Cow cow = mock(Cow.class);
        org.bukkit.Chunk chunk = mock(org.bukkit.Chunk.class);
        when(chunk.getWorld()).thenReturn(workshopWorld);
        listener.onEntitiesLoad(new EntitiesLoadEvent(chunk, List.of(brute, cow)));
        verify(brute).setAI(false);
        verify(brute).setInvulnerable(true);
        verify(brute).setRemoveWhenFarAway(false);
        verify(cow, never()).setAI(false);
    }

    @Test
    void testMonstersElsewhereAreNotTouched() {
        PiglinBrute brute = mock(PiglinBrute.class);
        org.bukkit.Chunk chunk = mock(org.bukkit.Chunk.class);
        when(chunk.getWorld()).thenReturn(world);
        listener.onEntitiesLoad(new EntitiesLoadEvent(chunk, List.of(brute)));
        verify(brute, never()).setAI(false);
    }

    private org.bukkit.block.Block chestBlock(boolean isChest) {
        org.bukkit.block.Block block = mock(org.bukkit.block.Block.class);
        when(manager.isStarterChest(block)).thenReturn(isChest);
        when(mockPlayer.getWorld()).thenReturn(workshopWorld);
        when(mockPlayer.isOnline()).thenReturn(true);
        return block;
    }

    private org.bukkit.event.player.PlayerInteractEvent click(org.bukkit.event.block.Action action,
            org.bukkit.block.Block block, org.bukkit.inventory.EquipmentSlot hand) {
        return new org.bukkit.event.player.PlayerInteractEvent(mockPlayer, action, null, block,
                org.bukkit.block.BlockFace.UP, hand);
    }

    @Test
    void testARightClickOnTheStartersChestOpensIt() {
        org.bukkit.block.Block block = chestBlock(true);
        org.bukkit.event.player.PlayerInteractEvent e = click(org.bukkit.event.block.Action.RIGHT_CLICK_BLOCK, block,
                org.bukkit.inventory.EquipmentSlot.HAND);
        listener.onChestClick(e);
        assertTrue(e.isCancelled());
        verify(manager).openChest(org.mockito.ArgumentMatchers.eq(mockPlayer), any());
        // The click made the game take the chest away, so it is shown again
        runScheduled();
        verify(manager).showStarter(mockPlayer);
    }

    @Test
    void testOtherClicksOnTheStartersChestOnlyShowItAgain() {
        org.bukkit.block.Block block = chestBlock(true);
        org.bukkit.event.player.PlayerInteractEvent e = click(org.bukkit.event.block.Action.LEFT_CLICK_BLOCK, block,
                org.bukkit.inventory.EquipmentSlot.HAND);
        listener.onChestClick(e);
        assertTrue(e.isCancelled());
        // The other hand clicks too, and must not open it twice
        listener.onChestClick(click(org.bukkit.event.block.Action.RIGHT_CLICK_BLOCK, block,
                org.bukkit.inventory.EquipmentSlot.OFF_HAND));
        verify(manager, never()).openChest(any(), any());
    }

    @Test
    void testClicksElsewhereAreLeftAlone() {
        org.bukkit.event.player.PlayerInteractEvent e = click(org.bukkit.event.block.Action.RIGHT_CLICK_BLOCK,
                chestBlock(false), org.bukkit.inventory.EquipmentSlot.HAND);
        listener.onChestClick(e);
        listener.onChestClick(click(org.bukkit.event.block.Action.RIGHT_CLICK_AIR, null,
                org.bukkit.inventory.EquipmentSlot.HAND));
        assertFalse(e.isCancelled());
        verify(manager, never()).openChest(any(), any());
        verify(sch, never()).runTask(any(), any(Runnable.class));
    }

    @Test
    void testClosingTheStartersChestKeepsWhatIsInIt() {
        world.bentobox.boxed.workshop.StarterChest chest = mock(world.bentobox.boxed.workshop.StarterChest.class);
        org.bukkit.inventory.Inventory inventory = mock(org.bukkit.inventory.Inventory.class);
        when(inventory.getHolder(false)).thenReturn(chest);
        org.bukkit.inventory.InventoryView view = mock(org.bukkit.inventory.InventoryView.class);
        when(view.getTopInventory()).thenReturn(inventory);
        when(view.getPlayer()).thenReturn(mockPlayer);
        when(manager.setChest(chest)).thenReturn(new world.bentobox.boxed.workshop.Workshop.Starter(10, 70, -4,
                "WEST", true, true, 9, 70, -4,
                java.util.Map.of(3, new org.bukkit.inventory.ItemStack(org.bukkit.Material.BREAD, 3))));
        listener.onChestClose(new org.bukkit.event.inventory.InventoryCloseEvent(view));
        verify(manager).setChest(chest);
        verify(mockPlayer).sendMessage(org.mockito.ArgumentMatchers.<net.kyori.adventure.text.Component>any());
    }

    @Test
    void testClosingAnyOtherChestDoesNothing() {
        org.bukkit.inventory.Inventory inventory = mock(org.bukkit.inventory.Inventory.class);
        org.bukkit.inventory.InventoryView view = mock(org.bukkit.inventory.InventoryView.class);
        when(view.getTopInventory()).thenReturn(inventory);
        when(view.getPlayer()).thenReturn(mockPlayer);
        listener.onChestClose(new org.bukkit.event.inventory.InventoryCloseEvent(view));
        verify(manager, never()).setChest(any());
    }
}
