package world.bentobox.boxed.workshop;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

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
    /**
     * How many places a chest has
     */
    public static final int CHEST_SLOTS = 27;
    private static final String SUFFIX = ".blueprint";
    private static final String BEDROCK = "bedrock";

    private StarterMaker() {
    }

    /**
     * @param hasWood true if there is wood within reach of a new box
     * @return what goes in the chest of a simple starter until the admin fills it, by its
     *         place in the chest: the welcome book, and the means to grow a tree if the
     *         land has none nearby, because nothing can be done without wood
     */
    public static Map<Integer, ItemStack> kit(boolean hasWood) {
        return inventory(hasWood ? List.of(BOOK) : List.of(BOOK, "oak_sapling:2", "bone_meal:4"));
    }

    /**
     * @param items what is in a chest
     * @return the things in it by name, in the order of their places, like
     *         "written_book, oak_sapling x2". Empty if the chest is.
     */
    public static String describe(Map<Integer, ItemStack> items) {
        return items.entrySet().stream().sorted(Map.Entry.comparingByKey()).map(Map.Entry::getValue)
                .map(item -> item.getType().getKey().getKey() + (item.getAmount() > 1 ? " x" + item.getAmount() : ""))
                .collect(Collectors.joining(", "));
    }

    /**
     * Makes the blueprint.
     * @param name name for the blueprint
     * @param starter where the player stands and what they are given, in workshop world blocks
     * @param originX block x in the workshop world of the place the blueprint is pasted at
     * @param originY height it is pasted at
     * @param originZ block z
     * @return the blueprint. It has no bedrock block, only the place one would be: its
     *         origin, which is pasted at the middle of the box's protected space. BentoBox
     *         puts a real bedrock block into a blueprint that does not name the place.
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
            chest.setInventory(copy(starter.items()));
            blocks.put(new Vector(starter.chestX() - originX, starter.chestY() - originY, starter.chestZ() - originZ),
                    chest);
        }
        bp.setBlocks(blocks);
        bp.setEntities(new HashMap<>());
        bp.setxSize(1);
        bp.setySize(1);
        bp.setzSize(1);
        bp.setBedrock(new Vector(0, 0, 0));
        return bp;
    }

    /**
     * Starters saved before they named the place of their bedrock are given it, so that
     * BentoBox does not add a bedrock block to them when it loads them. Call before the
     * blueprints are loaded.
     * @param blueprints the game mode's blueprints folder
     * @param errorLog told what went wrong
     * @return the names of the files that were changed
     */
    public static List<String> repair(File blueprints, Consumer<String> errorLog) {
        List<String> changed = new ArrayList<>();
        File[] files = blueprints.listFiles((dir, name) -> name.endsWith(SUFFIX));
        if (files == null) {
            return changed;
        }
        for (File file : files) {
            try {
                JsonElement json = JsonParser.parseString(Files.readString(file.toPath()));
                if (isOldStarter(json)) {
                    JsonArray origin = new JsonArray();
                    origin.add(0.0);
                    origin.add(0.0);
                    origin.add(0.0);
                    json.getAsJsonObject().add(BEDROCK, origin);
                    Files.writeString(file.toPath(), json.toString());
                    changed.add(file.getName());
                }
            } catch (IOException | RuntimeException e) {
                errorLog.accept("Could not check the blueprint " + file.getName() + ": " + e.getMessage());
            }
        }
        return changed;
    }

    /**
     * Only this class makes blueprints that are one block in size and have no bedrock.
     */
    private static boolean isOldStarter(JsonElement json) {
        if (!json.isJsonObject() || json.getAsJsonObject().has(BEDROCK)) {
            return false;
        }
        JsonObject bp = json.getAsJsonObject();
        return Stream.of("xSize", "ySize", "zSize")
                .allMatch(size -> bp.has(size) && bp.get(size).isJsonPrimitive() && bp.get(size).getAsInt() == 1);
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

    private static Map<Integer, ItemStack> copy(Map<Integer, ItemStack> items) {
        Map<Integer, ItemStack> copy = new HashMap<>();
        items.forEach((slot, item) -> {
            if (slot >= 0 && slot < CHEST_SLOTS) {
                copy.put(slot, item.clone());
            }
        });
        return copy;
    }

    /**
     * @param kit "book", or item names with or without a number, like oak_sapling:2
     * @return the things, each in a place in the chest
     */
    static Map<Integer, ItemStack> inventory(List<String> kit) {
        // The book goes in the middle and the rest either side of it
        List<Integer> slots = new ArrayList<>(List.of(MIDDLE_SLOT, 12, 14, 11, 15, 10, 16));
        for (int slot = 0; slot < CHEST_SLOTS; slot++) {
            if (!slots.contains(slot)) {
                slots.add(slot);
            }
        }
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
        if (material == null || !material.isItem() || material.isAir()) {
            return null;
        }
        int amount = 1;
        try {
            amount = parts.length > 1 ? Integer.parseInt(parts[1].trim()) : 1;
        } catch (NumberFormatException _) {
            // One, then
        }
        return new ItemStack(material, Math.clamp(amount, 1, material.getMaxStackSize()));
    }
}
