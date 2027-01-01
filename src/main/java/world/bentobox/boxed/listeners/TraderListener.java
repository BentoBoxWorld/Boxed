package world.bentobox.boxed.listeners;

import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

import world.bentobox.bentobox.api.localization.TextVariables;
import world.bentobox.bentobox.api.user.User;
import world.bentobox.bentobox.database.objects.Island;
import world.bentobox.bentobox.managers.RanksManager;
import world.bentobox.boxed.Boxed;

/**
 * Lets a player use a land deed bought from the trader: used in their box, it makes the
 * box larger by one.
 *
 * @author tastybento
 */
public class TraderListener implements Listener {

    private static final String PREFIX = "boxed.trader.";
    private final Boxed addon;

    /**
     * @param addon Boxed
     */
    public TraderListener(Boxed addon) {
        this.addon = addon;
    }

    /**
     * @param e a player using what they hold
     */
    @EventHandler(priority = EventPriority.NORMAL)
    public void onUse(PlayerInteractEvent e) {
        if ((e.getAction() != Action.RIGHT_CLICK_AIR && e.getAction() != Action.RIGHT_CLICK_BLOCK)
                || e.getHand() != EquipmentSlot.HAND || !addon.getTraders().isDeed(e.getItem())) {
            return;
        }
        e.setCancelled(true);
        Player player = e.getPlayer();
        User user = User.getInstance(player);
        Location where = player.getLocation();
        Island island = where != null && addon.inWorld(player.getWorld()) ? addon.getIslands().getIslandAt(where)
                .filter(i -> i.getRank(player.getUniqueId()) >= RanksManager.MEMBER_RANK).orElse(null) : null;
        if (island == null) {
            user.sendMessage(PREFIX + "deed-away");
        } else if (addon.getAdvManager().addDeed(player, island)) {
            ItemStack deed = e.getItem();
            deed.setAmount(deed.getAmount() - 1);
            user.sendMessage(PREFIX + "deed-used", TextVariables.NUMBER, String.valueOf(island.getProtectionRange()));
            player.playSound(where, Sound.ENTITY_PLAYER_LEVELUP, 1F, 1F);
        } else {
            user.sendMessage(PREFIX + "deed-full");
        }
    }
}
