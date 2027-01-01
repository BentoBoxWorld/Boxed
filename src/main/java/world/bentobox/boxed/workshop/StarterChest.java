package world.bentobox.boxed.workshop;

import java.util.HashMap;
import java.util.Map;

import org.bukkit.Bukkit;
import org.bukkit.World.Environment;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

import net.kyori.adventure.text.Component;

/**
 * The chest of a starter made on the spot, open in front of an admin. The chest is not in
 * the workshop world, where it would be copied into the land: it is a window with the
 * things the starter has, and what is in it when it is closed is what a new box is given.
 *
 * @author tastybento
 */
public final class StarterChest implements InventoryHolder {

    private final Environment env;
    private final Workshop.Starter starter;
    private final Inventory inventory;

    /**
     * @param env the dimension the starter is in
     * @param starter a starter with a chest
     * @param title what the window is called
     */
    public StarterChest(Environment env, Workshop.Starter starter, Component title) {
        this.env = env;
        this.starter = starter;
        this.inventory = Bukkit.createInventory(this, StarterMaker.CHEST_SLOTS, title);
        starter.items().forEach((slot, item) -> {
            if (slot >= 0 && slot < StarterMaker.CHEST_SLOTS) {
                inventory.setItem(slot, item.clone());
            }
        });
    }

    /**
     * @return the dimension the starter is in
     */
    public Environment getEnv() {
        return env;
    }

    /**
     * @return the starter as it was when the chest was opened
     */
    public Workshop.Starter getStarter() {
        return starter;
    }

    @Override
    public Inventory getInventory() {
        return inventory;
    }

    /**
     * @return what is in the chest now, by its place
     */
    public Map<Integer, ItemStack> contents() {
        Map<Integer, ItemStack> items = new HashMap<>();
        for (int slot = 0; slot < inventory.getSize(); slot++) {
            ItemStack item = inventory.getItem(slot);
            if (item != null && !item.getType().isAir()) {
                items.put(slot, item.clone());
            }
        }
        return items;
    }
}
