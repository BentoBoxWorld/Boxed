package world.bentobox.boxed.advancements;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.LongSupplier;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.WanderingTrader;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.MerchantRecipe;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import world.bentobox.bentobox.api.localization.TextVariables;
import world.bentobox.bentobox.api.user.User;
import world.bentobox.bentobox.database.objects.Island;
import world.bentobox.boxed.Boxed;
import world.bentobox.boxed.reach.Hints;
import world.bentobox.boxed.reach.TraderOffer;
import world.bentobox.boxed.reach.TraderOffer.Good;

/**
 * Sends a wandering trader to a box that is stuck: one that has nothing within reach but
 * whose land has more. The trader sells what the box lacks, as far as that can be carried,
 * and land deeds that each make the box larger by one, for a common block the box has
 * plenty of. It comes to a player who is in the box, and not again for a while.
 *
 * @author tastybento
 */
public class TraderManager {

    /**
     * What came of asking for the trader
     */
    public enum Visit {
        /** The trader has come */
        CAME,
        /** The trader of the last visit is still there */
        HERE,
        /** The trader was there a short while ago */
        WAIT,
        /** The player is not in the box */
        AWAY,
        /** There is no trader on this server */
        OFF
    }

    /**
     * Makes the trader. Apart from the manager so that the rest can be tested without a world.
     */
    @FunctionalInterface
    interface Caller {
        /**
         * @param player the player the trader comes to
         * @param payment what the trader takes
         * @param goods what it sells
         * @param deeds how many land deeds it sells
         * @return the trader
         */
        UUID call(Player player, Material payment, List<Good> goods, int deeds);
    }

    private static final String PREFIX = "boxed.trader.";
    private static final String[] NO_VARIABLES = {};
    /**
     * Ticks the trader stays: five minutes
     */
    private static final int STAY = 6000;
    private static final int PRICE_OF_GOODS = 16;
    private static final int PRICE_OF_A_DEED = 32;

    private final Boxed addon;
    private final LongSupplier clock;
    private final Caller caller;
    private final Map<String, Long> came = new HashMap<>();
    private final Map<String, UUID> traders = new HashMap<>();

    /**
     * @param addon Boxed
     */
    public TraderManager(Boxed addon) {
        this.addon = addon;
        this.clock = System::currentTimeMillis;
        this.caller = this::spawn;
    }

    /**
     * @param addon Boxed
     * @param clock the time in milliseconds
     * @param caller what makes the trader
     */
    TraderManager(Boxed addon, LongSupplier clock, Caller caller) {
        this.addon = addon;
        this.clock = clock;
        this.caller = caller;
    }

    private NamespacedKey deedKey() {
        return new NamespacedKey(addon.getPlugin(), "land_deed");
    }

    /**
     * Sends the trader to a player if the box they play in is stuck, and tells them. Says
     * nothing if it does not come. For when a box may just have become stuck.
     * @param player a player
     */
    public void check(Player player) {
        Island island = addon.getAdvManager().getBox(player);
        Optional<Hints.Stuck> stuck = island == null ? Optional.empty() : addon.getHints().stuck(island);
        if (stuck.isPresent() && visit(player, island, stuck.get()) == Visit.CAME) {
            User.getInstance(player).sendMessage(PREFIX + "came");
        }
    }

    /**
     * Sends the trader to a player of a box that is stuck, and tells them what came of it.
     * For when a player has asked.
     * @param player a player
     * @param island their box
     * @param stuck what the box lacks
     */
    public void ask(Player player, Island island, Hints.Stuck stuck) {
        User user = User.getInstance(player);
        switch (visit(player, island, stuck)) {
        case CAME -> user.sendMessage(PREFIX + "came");
        case HERE -> user.sendMessage(PREFIX + "here");
        case WAIT -> user.sendMessage(PREFIX + "wait", TextVariables.NUMBER, time(waitFor(island)));
        case AWAY -> user.sendMessage(PREFIX + "away");
        default -> {
            // No trader on this server
        }
        }
    }

    /**
     * Sends the trader to a player of a box that is stuck.
     * @param player a player
     * @param island their box
     * @param stuck what the box lacks
     * @return what came of it
     */
    public Visit visit(Player player, Island island, Hints.Stuck stuck) {
        if (!addon.getSettings().isTraderEnabled()) {
            return Visit.OFF;
        }
        Location where = player.getLocation();
        if (where == null || !island.onIsland(where)) {
            return Visit.AWAY;
        }
        String id = island.getUniqueId();
        UUID last = traders.get(id);
        Entity there = last == null ? null : Bukkit.getEntity(last);
        if (there != null && there.isValid()) {
            return Visit.HERE;
        }
        if (waitFor(island) > 0) {
            return Visit.WAIT;
        }
        int size = island.getProtectionRange();
        // As many deeds as take the box to what it lacks, within what one visit sells
        int deeds = Math.clamp((long) stuck.size() - size, 1, Math.max(1, addon.getSettings().getTraderDeeds()));
        UUID trader = caller.call(player, TraderOffer.payment(addon.getHints().landOf(island), size),
                TraderOffer.goods(stuck.lacks()), deeds);
        if (trader == null) {
            return Visit.AWAY;
        }
        traders.put(id, trader);
        came.put(id, clock.getAsLong());
        return Visit.CAME;
    }

    /**
     * @return seconds until the trader comes to the box again
     */
    private long waitFor(Island island) {
        Long last = came.get(island.getUniqueId());
        long wait = last == null ? 0 : last + addon.getSettings().getTraderCooldown() * 1000L - clock.getAsLong();
        return wait <= 0 ? 0 : (wait + 999) / 1000;
    }

    private static String time(long seconds) {
        return seconds / 60 + ":" + String.format("%02d", seconds % 60);
    }

    private UUID spawn(Player player, Material payment, List<Good> goods, int deeds) {
        List<MerchantRecipe> trades = new ArrayList<>();
        for (Good good : goods) {
            trades.add(trade(new ItemStack(good.item(), good.amount()), 1, payment, PRICE_OF_GOODS));
        }
        trades.add(trade(deed(User.getInstance(player)), deeds, payment, PRICE_OF_A_DEED));
        Location where = player.getLocation();
        if (where == null) {
            return null;
        }
        WanderingTrader trader = player.getWorld().spawn(where, WanderingTrader.class, t -> {
            t.setRecipes(trades);
            t.setDespawnDelay(STAY);
        });
        return trader.isValid() ? trader.getUniqueId() : null;
    }

    private static MerchantRecipe trade(ItemStack result, int uses, Material payment, int price) {
        MerchantRecipe trade = new MerchantRecipe(result, uses);
        trade.addIngredient(new ItemStack(payment, price));
        trade.setExperienceReward(false);
        return trade;
    }

    /**
     * @param user who it is named for, in their language
     * @return a land deed
     */
    public ItemStack deed(User user) {
        ItemStack deed = new ItemStack(Material.PAPER);
        ItemMeta meta = deed.getItemMeta();
        meta.displayName(user.getTranslationAsComponent(PREFIX + "deed-name", NO_VARIABLES));
        meta.lore(List.of(user.getTranslationAsComponent(PREFIX + "deed-lore", NO_VARIABLES)));
        meta.setEnchantmentGlintOverride(true);
        meta.getPersistentDataContainer().set(deedKey(), PersistentDataType.BYTE, (byte) 1);
        deed.setItemMeta(meta);
        return deed;
    }

    /**
     * @param item an item, or null
     * @return true if it is a land deed
     */
    public boolean isDeed(ItemStack item) {
        return item != null && item.getType() == Material.PAPER && item.hasItemMeta()
                && item.getItemMeta().getPersistentDataContainer().has(deedKey(), PersistentDataType.BYTE);
    }
}
