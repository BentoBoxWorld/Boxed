package world.bentobox.boxed.workshop;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.block.BlockFace;
import org.bukkit.block.sign.Side;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.BookMeta;
import org.bukkit.util.Vector;

import world.bentobox.bentobox.api.localization.TextVariables;
import world.bentobox.bentobox.blueprints.Blueprint;
import world.bentobox.bentobox.blueprints.dataobjects.BlueprintBlock;
import world.bentobox.boxed.workshop.Workshop.Starter;

/**
 * Makes the simple starter of a box: a spawn sign where the player is to stand and, if
 * wanted, a chest in front of them. It is a blueprint like any other, so the game mode
 * pastes it and fills in the book, but nobody has to build, copy and save it.
 *
 * @author tastybento
 */
public final class StarterMaker {

    /**
     * What stands for the welcome book in a kit
     */
    public static final String BOOK = "book";
    /**
     * The tag on the book's first page that the locale file's text is found by
     */
    private static final String WELCOME = "[welcome]";
    private static final int ROTATIONS = 16;
    private static final int MIDDLE_SLOT = 13;

    private StarterMaker() {
    }

    /**
     * @param hasWood true if there is wood within reach of a new box
     * @return what goes in the chest of a simple starter: the welcome book, and the means
     *         to grow a tree if the land has none nearby, because nothing can be done without wood
     */
    public static List<String> kit(boolean hasWood) {
        return hasWood ? List.of(BOOK) : List.of(BOOK, "oak_sapling:2", "bone_meal:4");
    }

    /**
     * Makes the blueprint.
     * @param name name for the blueprint
     * @param starter where the player stands and what they are given, in workshop world blocks
     * @param originX block x in the workshop world of the place the blueprint is pasted at
     * @param originY height it is pasted at
     * @param originZ block z
     * @return the blueprint. It has no bedrock, so it is pasted with its origin at the middle
     *         of the box's protected space.
     */
    public static Blueprint build(String name, Starter starter, int originX, int originY, int originZ) {
        Blueprint bp = new Blueprint();
        bp.setName(name);
        bp.setDisplayName(name);
        Vector sign = new Vector(starter.x() - originX, starter.y() - originY, starter.z() - originZ);
        BlueprintBlock signBlock = new BlueprintBlock(
                "minecraft:oak_sign[rotation=" + rotation(starter.facing()) + ",waterlogged=false]");
        signBlock.setSignLines(Side.FRONT, List.of(TextVariables.SPAWN_HERE, "", "", ""));
        Map<Vector, BlueprintBlock> attached = new HashMap<>();
        attached.put(sign, signBlock);
        bp.setAttached(attached);
        Map<Vector, BlueprintBlock> blocks = new HashMap<>();
        if (starter.chest()) {
            // The chest opens towards the player
            BlueprintBlock chest = new BlueprintBlock("minecraft:chest[facing="
                    + face(starter.facing()).getOppositeFace().name().toLowerCase(Locale.ENGLISH)
                    + ",type=single,waterlogged=false]");
            chest.setInventory(inventory(starter.kit()));
            blocks.put(new Vector(starter.chestX() - originX, starter.chestY() - originY, starter.chestZ() - originZ),
                    chest);
        }
        bp.setBlocks(blocks);
        bp.setEntities(new HashMap<>());
        bp.setxSize(1);
        bp.setySize(1);
        bp.setzSize(1);
        return bp;
    }

    /**
     * @param facing NORTH, EAST, SOUTH or WEST
     * @return the block face, north if the name is not one of those
     */
    public static BlockFace face(String facing) {
        return switch (facing.toUpperCase(Locale.ENGLISH)) {
        case "EAST" -> BlockFace.EAST;
        case "SOUTH" -> BlockFace.SOUTH;
        case "WEST" -> BlockFace.WEST;
        default -> BlockFace.NORTH;
        };
    }

    /**
     * A player spawns facing the way the sign's back faces, so the sign faces the other way.
     */
    private static int rotation(String facing) {
        // A sign's rotation 0 faces south and goes round clockwise in sixteenths
        int looking = switch (face(facing)) {
        case EAST -> 12;
        case SOUTH -> 0;
        case WEST -> 4;
        default -> 8;
        };
        return (looking + ROTATIONS / 2) % ROTATIONS;
    }

    /**
     * @param yaw the way a player is looking
     * @return NORTH, EAST, SOUTH or WEST, whichever is nearest
     */
    public static String facing(float yaw) {
        int quarter = Math.floorMod(Math.round(yaw / 90F), 4);
        return List.of("SOUTH", "WEST", "NORTH", "EAST").get(quarter);
    }

    private static Map<Integer, ItemStack> inventory(List<String> kit) {
        // The book goes in the middle and the rest either side of it
        List<Integer> slots = new ArrayList<>(List.of(MIDDLE_SLOT, 12, 14, 11, 15, 10, 16));
        Map<Integer, ItemStack> inventory = new HashMap<>();
        for (String entry : kit) {
            ItemStack item = item(entry);
            if (item != null && !slots.isEmpty()) {
                inventory.put(slots.remove(0), item);
            }
        }
        return inventory;
    }

    private static ItemStack item(String entry) {
        if (BOOK.equals(entry)) {
            ItemStack book = new ItemStack(Material.WRITTEN_BOOK);
            if (book.getItemMeta() instanceof BookMeta meta) {
                meta.setTitle("Boxed");
                meta.setAuthor("Boxed");
                meta.setPages(WELCOME);
                book.setItemMeta(meta);
            }
            return book;
        }
        String[] parts = entry.split(":");
        Material material = Registry.MATERIAL.get(NamespacedKey.minecraft(parts[0].strip().toLowerCase(Locale.ENGLISH)));
        if (material == null) {
            return null;
        }
        int amount = 1;
        try {
            amount = parts.length > 1 ? Integer.parseInt(parts[1].trim()) : 1;
        } catch (NumberFormatException _) {
            // One, then
        }
        return new ItemStack(material, Math.max(1, amount));
    }
}
