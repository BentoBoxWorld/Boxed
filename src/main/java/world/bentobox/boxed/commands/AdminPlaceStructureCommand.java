package world.bentobox.boxed.commands;

import org.bukkit.World;
import org.bukkit.Tag;
import org.bukkit.HeightMap;
import java.util.regex.Pattern;
import java.util.regex.Matcher;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Stack;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World.Environment;
import org.eclipse.jdt.annotation.Nullable;
import world.bentobox.boxed.workshop.PlacedStructure;
import world.bentobox.boxed.workshop.WorkshopManager;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.structure.Mirror;
import org.bukkit.block.structure.StructureRotation;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.structure.Structure;
import org.bukkit.util.BlockTransformer;
import org.bukkit.util.Vector;

import com.google.common.base.Enums;

import world.bentobox.bentobox.api.commands.CompositeCommand;
import world.bentobox.bentobox.api.localization.TextVariables;
import world.bentobox.bentobox.api.user.User;
import world.bentobox.bentobox.util.Util;
import world.bentobox.boxed.Boxed;
import world.bentobox.boxed.listeners.NewAreaListener;
import world.bentobox.boxed.objects.ToBePlacedStructures.StructureRecord;

/**
 * Enables admins to place templates in a Box and have them recorded for future boxes.
 * @author tastybento
 *
 */
public class AdminPlaceStructureCommand extends CompositeCommand {

    private static final String STRUCTURES = "boxed.commands.boxadmin.areas.structures.";
    private static final Pattern GROUND_LEVEL = Pattern.compile("(ground|surface)([+-]\\d+)?",
            Pattern.CASE_INSENSITIVE);


    /**
     * Integrity determines how damaged the building should look by randomly skipping blocks to place.
     * This value can range from 0 to 1. With 0 removing all blocks and 1 spawning the structure in pristine condition.
     */
    private static final float INTEGRITY = 1;

    /**
     * The palette index of the structure to use, starting at 0, or -1 to pick a random palette.
     */
    private static final int PALETTE = -1;

    private StructureRotation sr = StructureRotation.NONE;
    private Mirror mirror = Mirror.NONE;
    private boolean noMobs;

    private final Stack<StructureRecord> placedStructures = new Stack<>();

    public AdminPlaceStructureCommand(CompositeCommand parent) {
        super(parent, "place");
    }

    @Override
    public void setup() {
        this.setPermission("admin.place");
        this.setOnlyPlayer(false);
        this.setParametersHelp("boxed.commands.boxadmin.place.parameters");
        this.setDescription("boxed.commands.boxadmin.place.description");


    }

    @Override
    public boolean canExecute(User user, String label, List<String> args) {
        if (args.size() == 1 && args.get(0).equalsIgnoreCase("undo")) {
            return true; // Allow "undo" command without additional checks
        }

        // Initialize
        sr = StructureRotation.NONE;
        mirror = Mirror.NONE;
        noMobs = false;

        // Check world
        if (!((Boxed) getAddon()).inWorld(getWorld())) {
            user.sendMessage("boxed.commands.boxadmin.place.wrong-world");
            return false;
        }

        /*
         * Acceptable syntax with number of args:
         *   1. place <structure>
         *   4. place <structure> ~ ~ ~
         *   5. place <structure> ~ ~ ~ ROTATION
         *   6. place <structure> ~ ~ ~ ROTATION MIRROR
         *   7. place <structure> ~ ~ ~ ROTATION MIRROR NO_MOBS
         */
        if (args.isEmpty() || args.size() == 2 || args.size() == 3 || args.size() > 7) {
            this.showHelp(this, user);
            return false;
        }

        // First arg must always be the structure name
        List<String> options = Bukkit.getStructureManager().getStructures().keySet().stream().map(NamespacedKey::getKey).toList();
        if (isWhole(args.get(0))) {
            return canPlaceWhole(user, args);
        }
        if (!options.contains(args.get(0).toLowerCase(Locale.ENGLISH))) {
            user.sendMessage("boxed.commands.boxadmin.place.unknown-structure");
            return false;
        }

        // If that is all we have, we're done
        return args.size() == 1 || canPlaceAt(user, args);
    }

    /**
     * Checks what comes after the name of a single structure: where it goes, then how it is
     * turned and mirrored, then whether its mobs are left out.
     */
    private boolean canPlaceAt(User user, List<String> args) {
        // Next come the coordinates - there must be at least 3 of them
        if (!isCoordinate(args.get(1)) || !(isCoordinate(args.get(2)) || isGroundLevel(args.get(2)))
                || !isCoordinate(args.get(3))) {
            user.sendMessage("boxed.commands.boxadmin.place.use-integers");
            return false;
        }
        if (args.size() >= 5 && !parseRotation(user, args.get(4))) {
            return false;
        }
        if (args.size() >= 6 && !parseMirror(user, args.get(5))) {
            return false;
        }
        return args.size() < 7 || parseNoMobs(user, args.get(6));
    }

    /**
     * @param arg command argument
     * @return true if the argument is a relative marker (~) or an integer
     */
    private static boolean isCoordinate(String arg) {
        return arg.equals("~") || Util.isInteger(arg, true);
    }

    /**
     * @param arg command argument
     * @return true if the argument asks for the height to be worked out from the land:
     *         "ground" or "surface", optionally followed by an offset such as -1 or +3
     */
    static boolean isGroundLevel(String arg) {
        return GROUND_LEVEL.matcher(arg).matches();
    }

    /**
     * Works out the height for a structure that should sit on the land.
     * <ul>
     * <li>ground - on the highest solid block, ignoring water, leaves and tree trunks. This is
     * the sea bed when the spot is under water.</li>
     * <li>surface - on the highest block of any kind, so on top of the water at sea.</li>
     * </ul>
     * An offset can follow, so ground-1 sinks the structure one block into the ground.
     * @param world world
     * @param x block x
     * @param z block z
     * @param arg the height argument, see {@link #isGroundLevel(String)}
     * @return the y to place the structure at
     */
    static int groundLevel(World world, int x, int z, String arg) {
        Matcher m = GROUND_LEVEL.matcher(arg);
        if (!m.matches()) {
            throw new IllegalArgumentException(arg);
        }
        int offset = m.group(2) == null ? 0 : Integer.parseInt(m.group(2));
        if (m.group(1).equalsIgnoreCase("surface")) {
            return world.getHighestBlockYAt(x, z, HeightMap.MOTION_BLOCKING) + 1 + offset;
        }
        int y = world.getHighestBlockYAt(x, z, HeightMap.OCEAN_FLOOR);
        // Go down through trees to the soil they grow in
        while (y > world.getMinHeight() && isTree(world.getBlockAt(x, y, z).getType())) {
            y--;
        }
        return y + 1 + offset;
    }

    private static boolean isTree(Material type) {
        return Tag.LEAVES.isTagged(type) || Tag.LOGS.isTagged(type);
    }

    /**
     * Parses the rotation argument into {@link #sr}
     * @param user user to inform if the rotation is unknown
     * @param arg rotation argument
     * @return true if the rotation is valid
     */
    private boolean parseRotation(User user, String arg) {
        sr = Enums.getIfPresent(StructureRotation.class, arg.toUpperCase(Locale.ENGLISH)).orNull();
        if (sr == null) {
            user.sendMessage("boxed.commands.boxadmin.place.unknown-rotation");
            Arrays.stream(StructureRotation.values()).map(StructureRotation::name).forEach(user::sendRawMessage);
            return false;
        }
        return true;
    }

    /**
     * Parses the mirror argument into {@link #mirror}
     * @param user user to inform if the mirror is unknown
     * @param arg mirror argument
     * @return true if the mirror is valid
     */
    private boolean parseMirror(User user, String arg) {
        mirror = Enums.getIfPresent(Mirror.class, arg.toUpperCase(Locale.ENGLISH)).orNull();
        if (mirror == null) {
            user.sendMessage("boxed.commands.boxadmin.place.unknown-mirror");
            Arrays.stream(Mirror.values()).map(Mirror::name).forEach(user::sendRawMessage);
            return false;
        }
        return true;
    }

    /**
     * Parses the NO_MOBS argument into {@link #noMobs}
     * @param user user to inform if the argument is unknown
     * @param arg argument
     * @return true if the argument is valid
     */
    private boolean parseNoMobs(User user, String arg) {
        if (arg.toUpperCase(Locale.ENGLISH).equals("NO_MOBS")) {
            noMobs = true;
            return true;
        }
        user.sendMessage("boxed.commands.boxadmin.place.unknown", TextVariables.LABEL, arg.toUpperCase(Locale.ENGLISH));
        return false;
    }

    @Override
    public boolean execute(User user, String label, List<String> args) {
        WorkshopManager workshop = this.<Boxed>getAddon().getWorkshop();
        if (workshop != null && user.isPlayer() && workshop.isWorkshopWorld(user.getWorld())) {
            return executeInWorkshop(user, workshop, user.getWorld(), args);
        }
        if (!user.isPlayer()) {
            return executeFromConsole(user, workshop, args);
        }
        if (!isUndo(args) && isWhole(args.get(0))) {
            // The game fits a whole structure to real land, which a box is only a copy of
            user.sendMessage("boxed.commands.boxadmin.place.whole-workshop-only", TextVariables.LABEL, getTopLabel());
            return false;
        }
        if (isUndo(args)) {
            return undoLastPlacement(user);
        }

        NamespacedKey tag = NamespacedKey.fromString(args.get(0).toLowerCase(Locale.ENGLISH));
        Structure s = Bukkit.getStructureManager().loadStructure(tag);
        Location spot = target(user.getLocation(), args);
        Map<Vector, BlockData> removedBlocks = new HashMap<>();
        BlockTransformer store = (region, xx, yy, zz, current, state) -> {
            // Store the state
            removedBlocks.put(new Vector(xx, yy, zz), region.getBlockData(xx, yy, zz));
            return state.getOriginal();
        };

        s.place(spot, true, sr, mirror, PALETTE, INTEGRITY, new Random(), Collections.singleton(store), // Transformer to store blocks
                Collections.emptyList() // No entity transformers
        );
        NewAreaListener
                .removeJigsaw(new StructureRecord(tag.getKey(), tag.getKey(), spot, sr, mirror, noMobs, removedBlocks));
        placedStructures.push(new StructureRecord(tag.getKey(), tag.getKey(), spot, sr, mirror, noMobs, removedBlocks)); // Track the placement

        boolean result = saveStructure(spot, tag, sr, mirror);
        if (result) {
            user.sendMessage("boxed.commands.boxadmin.place.saved");
        } else {
            user.sendMessage("boxed.commands.boxadmin.place.failed");
        }
        return result;
    }

    /**
     * The console has no place of its own, so it works on the overworld of the workshop and
     * has to say where.
     */
    private boolean executeFromConsole(User user, @Nullable WorkshopManager workshop, List<String> args) {
        World world = workshop == null ? null : workshop.getWorld(Environment.NORMAL);
        if (world == null || (args.size() < 4 && !isUndo(args)) || args.contains("~")) {
            user.sendMessage("boxed.commands.boxadmin.place.console");
            return false;
        }
        return executeInWorkshop(user, workshop, world, args);
    }

    /**
     * Works out where a structure goes.
     * @param at where the one placing it is, which is used for coordinates given as ~ or not given
     * @param args the command's arguments: the structure, then maybe x, y and z
     * @return the block the structure starts at
     */
    private static Location target(Location at, List<String> args) {
        boolean here = args.size() == 1;
        int x = here || args.get(1).equals("~") ? at.getBlockX() : Integer.parseInt(args.get(1).trim());
        int z = here || args.get(3).equals("~") ? at.getBlockZ() : Integer.parseInt(args.get(3).trim());
        int y;
        if (here || args.get(2).equals("~")) {
            y = at.getBlockY();
        } else if (isGroundLevel(args.get(2))) {
            y = groundLevel(at.getWorld(), x, z, args.get(2));
        } else {
            y = Integer.parseInt(args.get(2).trim());
        }
        return new Location(at.getWorld(), x, y, z);
    }

    private boolean undoInWorkshop(User user, WorkshopManager workshop, Environment env) {
        int count = workshop.getStructures(env).size();
        if (count == 0) {
            user.sendMessage("boxed.commands.boxadmin.place.no-undo");
            return false;
        }
        user.sendMessage(STRUCTURES + "removing", TextVariables.NUMBER, String.valueOf(count));
        workshop.removeStructure(env, count - 1).whenComplete((changed, error) -> {
            if (error != null) {
                getAddon().logError("Could not make the land again: " + error);
                user.sendMessage("boxed.commands.boxadmin.areas.edit.failed");
            } else {
                user.sendMessage(STRUCTURES + "removed");
            }
        });
        return true;
    }

    /**
     * @return true if the name is one of the game's whole structures, and not a single piece
     */
    private static boolean isWhole(String name) {
        String id = name.toLowerCase(Locale.ENGLISH).replace("minecraft:", "");
        return Bukkit.getStructureManager().getStructures().keySet().stream().map(NamespacedKey::getKey)
                .noneMatch(id::equals) && WorkshopManager.getWholeStructureIds().contains(id);
    }

    /**
     * A whole structure, such as a village, takes a name and maybe a place. The game turns
     * and fits it itself.
     */
    private boolean canPlaceWhole(User user, List<String> args) {
        if (args.size() == 4 && !(isCoordinate(args.get(1)) && isCoordinate(args.get(3)))) {
            user.sendMessage("boxed.commands.boxadmin.place.use-integers");
            return false;
        }
        if (args.size() != 1 && args.size() != 4) {
            user.sendMessage("boxed.commands.boxadmin.place.whole-no-turning");
            return false;
        }
        return true;
    }

    /**
     * Has the game build a whole structure in the workshop, by its own rules.
     */
    private boolean placeWhole(User user, WorkshopManager workshop, World world, List<String> args) {
        Location at = user.isPlayer() ? user.getLocation() : new Location(world, 0, 64, 0);
        int x = args.size() == 1 || args.get(1).equals("~") ? at.getBlockX() : Integer.parseInt(args.get(1).trim());
        int z = args.size() == 1 || args.get(3).equals("~") ? at.getBlockZ() : Integer.parseInt(args.get(3).trim());
        // The game decides the height of most structures itself
        int y = args.size() == 1 || !Util.isInteger(args.get(2).trim(), true) ? at.getBlockY()
                : Integer.parseInt(args.get(2).trim());
        String id = args.get(0).toLowerCase(Locale.ENGLISH).replace("minecraft:", "");
        user.sendMessage("boxed.commands.boxadmin.place.whole-placing", TextVariables.NAME, id);
        workshop.placeWhole(world.getEnvironment(), id, x, y, z).whenComplete((whole, error) -> {
            if (error != null) {
                getAddon().logWarning("Could not place " + id + ": " + error.getMessage());
                user.sendMessage("boxed.commands.boxadmin.place.whole-failed", TextVariables.NAME, id);
            } else {
                user.sendMessage("boxed.commands.boxadmin.place.whole-placed", TextVariables.NAME, id,
                        TextVariables.XYZ, whole.centreX() + "," + whole.centreZ(), TextVariables.NUMBER,
                        String.valueOf(whole.reach() * 2), "[mobs]", String.valueOf(whole.mobs().size()),
                        TextVariables.LABEL, getTopLabel());
            }
        });
        return true;
    }

    /**
     * In the workshop a structure is put on the land and listed with the area being worked
     * on. It goes into the area's structures file when the area is made.
     */
    private boolean executeInWorkshop(User user, WorkshopManager workshop, World world, List<String> args) {
        Environment env = world.getEnvironment();
        if (workshop.isBusy()) {
            user.sendMessage("boxed.commands.boxadmin.areas.biome.busy");
            return false;
        }
        if (!isUndo(args) && isWhole(args.get(0))) {
            return placeWhole(user, workshop, world, args);
        }
        if (isUndo(args)) {
            return undoInWorkshop(user, workshop, env);
        }
        // The console always gives every coordinate
        Location spot = target(user.isPlayer() ? user.getLocation() : new Location(world, 0, 0, 0), args);
        if (!workshop.placeStructure(env, new PlacedStructure(spot.getBlockX(), spot.getBlockY(), spot.getBlockZ(), args.get(0), sr, mirror, noMobs))) {
            user.sendMessage("boxed.commands.boxadmin.place.failed");
            return false;
        }
        user.sendMessage("boxed.commands.boxadmin.place.saved-workshop", TextVariables.LABEL, getTopLabel());
        return true;
    }

    private static boolean isUndo(List<String> args) {
        return args.size() == 1 && args.get(0).equalsIgnoreCase("undo");
    }

    private boolean saveStructure(Location spot, NamespacedKey tag, StructureRotation sr2, Mirror mirror2) {
        // Positions are saved relative to the middle of the box position, which exists even
        // if nobody has a box there yet
        return Optional.of(((Boxed) getAddon()).getBoxCentre(spot)).map(i -> {
            int xx = spot.getBlockX() - i.getBlockX();
            int zz = spot.getBlockZ() - i.getBlockZ();
            File structures = ((Boxed) getAddon()).getStructuresFile(spot);
            YamlConfiguration config = new YamlConfiguration();
            try {
                // An area may not have a structures file yet
                if (structures.exists()) {
                    config.load(structures);
                }
                StringBuilder v = new StringBuilder();
                v.append(tag.getKey()).append(",").append(sr2.name()).append(",").append(mirror2.name());
                if (noMobs) {
                    v.append(",NO_MOBS");
                }
                config.set(spot.getWorld().getEnvironment().name().toLowerCase(Locale.ENGLISH) + "." + xx + "," + spot.getBlockY() + "," + zz, v.toString());
                config.save(structures);
            } catch (IOException | InvalidConfigurationException e) {
                getAddon().logError("Could not save structure to " + structures.getName() + ": " + e.getMessage());
                return false;
            }
            return true;
        }).orElse(false);

    }

    private boolean undoLastPlacement(User user) {
        if (placedStructures.isEmpty()) {
            user.sendMessage("boxed.commands.boxadmin.place.no-undo");
            return false;
        }

        StructureRecord lastRecord = placedStructures.pop();
        NamespacedKey tag = NamespacedKey.fromString(lastRecord.name());
        Structure s = Bukkit.getStructureManager().loadStructure(tag);

        if (s == null) {
            user.sendMessage("boxed.commands.boxadmin.place.undo-failed");
            return false;
        }

        BlockTransformer erase = (region, x, y, z, current, state) -> {
            Vector v = new Vector(x, y, z);
            if (lastRecord.removedBlocks().containsKey(v)) {
                return lastRecord.removedBlocks().get(v).createBlockState();
            }
            return Material.AIR.createBlockData().createBlockState();
        };

        s.place(
                lastRecord.location(),
            false, // Don't respawn entities
                lastRecord.rot(), lastRecord.mirror(),
            PALETTE,
            1.0f, // Integrity = 1 means "place everything"
            new Random(),
            Collections.singleton(erase), // Transformer to erase blocks
            Collections.emptyList() // No entity transformers
        );
        lastRecord.removedBlocks().clear();
        removeStructure(lastRecord.location()); // Remove from config

        user.sendMessage("boxed.commands.boxadmin.place.undo-success");
        return true;
    }

    private boolean removeStructure(Location spot) {
        // Positions are saved relative to the middle of the box position, which exists even
        // if nobody has a box there yet
        return Optional.of(((Boxed) getAddon()).getBoxCentre(spot)).map(i -> {
            int xx = spot.getBlockX() - i.getBlockX();
            int zz = spot.getBlockZ() - i.getBlockZ();
            File structures = ((Boxed) getAddon()).getStructuresFile(spot);
            YamlConfiguration config = new YamlConfiguration();
            try {
                // An area may not have a structures file yet
                if (structures.exists()) {
                    config.load(structures);
                }
                String key = spot.getWorld().getEnvironment().name().toLowerCase(Locale.ENGLISH) + "." + xx + "," + spot.getBlockY() + "," + zz;
                if (config.contains(key)) {
                    config.set(key, null); // Remove the entry
                    config.save(structures);
                    return true;
                }
            } catch (IOException | InvalidConfigurationException e) {
                getAddon().logError("Could not remove structure from " + structures.getName() + ": " + e.getMessage());
            }
            return false;
        }).orElse(false);
    }

    @Override
    public Optional<List<String>> tabComplete(User user, String alias, List<String> args)
    {
        if (args.size() == 1) {
            return Optional.of(Util.tabLimit(Arrays.asList("undo"), args.get(0)));
        }
        String lastArg = !args.isEmpty() ? args.get(args.size() - 1) : "";
        if (args.size() == 2) {
            List<String> names = new ArrayList<>(WorkshopManager.getWholeStructureIds());
            Bukkit.getStructureManager().getStructures().keySet().stream().map(NamespacedKey::getKey)
                    .forEach(names::add);
            return Optional.of(Util.tabLimit(names, lastArg));
        } else if (args.size() == 3) {
            return Optional.of(List.of(String.valueOf(user.getLocation().getBlockX()), "~"));
        } else if (args.size() == 4) {
            return Optional.of(List.of(String.valueOf(user.getLocation().getBlockY()), "~", "ground", "surface"));
        } else if (args.size() == 5) {
            return Optional.of(List.of(String.valueOf(user.getLocation().getBlockZ()), "~"));
        } else if (args.size() == 6) {
            return Optional.of(Arrays.stream(StructureRotation.values()).map(StructureRotation::name).toList());
        } else if (args.size() == 7) {
            return Optional.of(Arrays.stream(Mirror.values()).map(Mirror::name).toList());
        }else if (args.size() == 8) {
            return Optional.of(List.of("NO_MOBS"));
        }
        return Optional.of(Collections.emptyList());
    }



}