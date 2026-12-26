package world.bentobox.boxed.listeners;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.CreatureSpawnEvent.SpawnReason;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.block.Action;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.event.world.EntitiesLoadEvent;
import org.bukkit.inventory.EquipmentSlot;

import world.bentobox.bentobox.api.commands.CompositeCommand;
import world.bentobox.bentobox.api.localization.TextVariables;
import world.bentobox.bentobox.api.user.User;
import world.bentobox.boxed.Boxed;
import world.bentobox.boxed.commands.AdminAreasStartCommand;
import world.bentobox.boxed.workshop.StarterChest;
import world.bentobox.boxed.workshop.Workshop;
import world.bentobox.boxed.workshop.WorkshopManager;

/**
 * The rules for players in the workshop worlds. Everyone who comes in is put in creative
 * mode and gets their old game mode back when they leave. Anyone who dies there comes back
 * where they died. Players who were in a workshop that was removed while they were away
 * are sent to their box when they return.
 *
 * @author tastybento
 */
public class WorkshopListener implements Listener {

    /**
     * How long after a player joins the marker is sent, in ticks
     */
    private static final long MARKER_DELAY = 40L;

    /**
     * The ways the game makes monsters by itself. Monsters that come with the land or with a
     * structure, or that an admin makes, are not on this list.
     */
    private static final Set<SpawnReason> BY_ITSELF = EnumSet.of(SpawnReason.NATURAL, SpawnReason.SPAWNER,
            SpawnReason.TRIAL_SPAWNER, SpawnReason.REINFORCEMENTS, SpawnReason.PATROL, SpawnReason.RAID,
            SpawnReason.VILLAGE_INVASION, SpawnReason.NETHER_PORTAL, SpawnReason.SILVERFISH_BLOCK,
            SpawnReason.LIGHTNING, SpawnReason.TRAP);

    private final Boxed addon;
    private final WorkshopManager manager;
    private final Map<UUID, Location> deaths = new HashMap<>();

    /**
     * @param addon Boxed
     * @param manager the workshop
     */
    public WorkshopListener(Boxed addon, WorkshopManager manager) {
        this.addon = addon;
        this.manager = manager;
    }

    // Other plugins may set the game mode when a player changes world, so this goes last
    @EventHandler(priority = EventPriority.MONITOR)
    public void onChangedWorld(PlayerChangedWorldEvent e) {
        Player player = e.getPlayer();
        boolean was = manager.isWorkshopWorld(e.getFrom());
        boolean is = manager.isWorkshopWorld(player.getWorld());
        if (is && !was) {
            manager.playerEntered(player, player.getGameMode());
            player.setGameMode(GameMode.CREATIVE);
        } else if (was && !is) {
            // The border that shows the limit of the box does not belong anywhere else
            player.setWorldBorder(null);
            GameMode mode = manager.playerLeft(player);
            player.setGameMode(mode == null ? Bukkit.getDefaultGameMode() : mode);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent e) {
        Player player = e.getPlayer();
        if (manager.isWorkshopWorld(player.getWorld())) {
            // They were here when they left, or the server was stopped
            manager.playerEntered(player, Bukkit.getDefaultGameMode());
            player.setGameMode(GameMode.CREATIVE);
            // The block that marks the middle is only shown to the player, so it has gone. It
            // is sent again once they have the land, or the land would overwrite it.
            Bukkit.getScheduler().runTaskLater(addon.getPlugin(), () -> {
                if (player.isOnline()) {
                    manager.showCentre(player, false);
                    manager.showStarter(player);
                }
            }, MARKER_DELAY);
            return;
        }
        GameMode mode = manager.takeDisplaced(player.getUniqueId());
        if (mode != null) {
            // The workshop they were in has gone
            player.setGameMode(mode);
            Bukkit.getScheduler().runTask(addon.getPlugin(), () -> manager.sendOut(player));
        }
    }

    /**
     * The swap hands key (F by default) opens the workshop menu, so admins do not have to
     * remember or type the commands.
     */
    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    public void onSwapHands(PlayerSwapHandItemsEvent e) {
        if (manager.isWorkshopWorld(e.getPlayer().getWorld())) {
            e.setCancelled(true);
            String label = addon.getAdminCommand().map(CompositeCommand::getTopLabel).orElse("boxadmin");
            Bukkit.dispatchCommand(e.getPlayer(), label + " areas edit");
        }
    }

    /**
     * The chest of a starter made on the spot is only shown to players, so the game knows
     * nothing of it. A right click on it opens it all the same, to be filled by hand. Any
     * click makes the game tell the player what is really there, so the chest is shown again.
     */
    @EventHandler(priority = EventPriority.LOW)
    public void onChestClick(PlayerInteractEvent e) {
        Block block = e.getClickedBlock();
        if (block == null || !manager.isStarterChest(block)) {
            return;
        }
        e.setCancelled(true);
        Player player = e.getPlayer();
        if (e.getAction() == Action.RIGHT_CLICK_BLOCK && e.getHand() == EquipmentSlot.HAND) {
            manager.openChest(player, AdminAreasStartCommand.chestTitle(User.getInstance(player)));
        }
        Bukkit.getScheduler().runTask(addon.getPlugin(), () -> {
            if (player.isOnline() && manager.isWorkshopWorld(player.getWorld())) {
                manager.showStarter(player);
            }
        });
    }

    /**
     * What is in the starter's chest when an admin closes it is what a new box is given.
     */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onChestClose(InventoryCloseEvent e) {
        if (e.getInventory().getHolder(false) instanceof StarterChest chest && e.getPlayer() instanceof Player player) {
            Workshop.Starter starter = manager.setChest(chest);
            if (starter != null) {
                User user = User.getInstance(player);
                user.sendMessage(AdminAreasStartCommand.CHEST_SAVED, TextVariables.DESCRIPTION,
                        AdminAreasStartCommand.kitText(user, starter));
            }
        }
    }

    /**
     * The game starts a dragon fight in any End world a player is in. The workshop's End is
     * only land to be copied, so the dragon is kept out of it.
     */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onDragon(CreatureSpawnEvent e) {
        if (e.getEntityType() == EntityType.ENDER_DRAGON && manager.isWorkshopWorld(e.getLocation().getWorld())) {
            e.setCancelled(true);
        }
    }

    /**
     * The workshop is not peaceful, so that the monsters structures are made with are kept,
     * but nothing else may turn up: spawners, patrols and the like are stopped.
     */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onMonsterSpawn(CreatureSpawnEvent e) {
        if (e.getEntity() instanceof Enemy && BY_ITSELF.contains(e.getSpawnReason())
                && manager.isWorkshopWorld(e.getLocation().getWorld())) {
            e.setCancelled(true);
        }
    }

    /**
     * Monsters that came with the land stay exactly where the game put them, so that they are
     * copied into every box from there. They cannot move, be hurt, burn or wander off. A box
     * gets an ordinary monster: none of this is copied.
     */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onEntitiesLoad(EntitiesLoadEvent e) {
        if (!manager.isWorkshopWorld(e.getWorld())) {
            return;
        }
        for (Entity entity : e.getEntities()) {
            if (entity instanceof Mob mob && mob instanceof Enemy) {
                mob.setAI(false);
                mob.setInvulnerable(true);
                mob.setSilent(true);
                mob.setRemoveWhenFarAway(false);
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onDeath(PlayerDeathEvent e) {
        Player player = e.getEntity();
        if (manager.isWorkshopWorld(player.getWorld())) {
            deaths.put(player.getUniqueId(), player.getLocation());
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onRespawn(PlayerRespawnEvent e) {
        Location death = deaths.remove(e.getPlayer().getUniqueId());
        if (death != null && manager.isWorkshopWorld(death.getWorld())) {
            e.setRespawnLocation(death);
            // The game mode cannot be changed until the player is back in the world
            Bukkit.getScheduler().runTask(addon.getPlugin(), () -> e.getPlayer().setGameMode(GameMode.CREATIVE));
        }
    }
}
