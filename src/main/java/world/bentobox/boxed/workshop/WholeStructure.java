package world.bentobox.boxed.workshop;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import org.eclipse.jdt.annotation.Nullable;

/**
 * A whole structure, such as a village or a woodland mansion, that the game built on the
 * land of the workshop. Its blocks are part of the land, so every box has them. What is
 * kept here is where it is, so that players can be told they are in it, and the monsters
 * that live in it, which the workshop is too peaceful to keep.
 * @param id the game's name for the structure without a namespace, for example village_plains
 * @param minX lowest block x in the workshop world
 * @param minY lowest block y
 * @param minZ lowest block z in the workshop world
 * @param maxX highest block x
 * @param maxY highest block y
 * @param maxZ highest block z
 * @param mobs the monsters that came with it
 *
 * @author tastybento
 */
public record WholeStructure(String id, int minX, int minY, int minZ, int maxX, int maxY, int maxZ, List<Mob> mobs) {

    /**
     * @param x block x
     * @param y block y
     * @param z block z
     * @param margin how far outside the box still counts
     * @return true if the block is in the structure's box
     */
    public boolean contains(int x, int y, int z, int margin) {
        return x >= minX - margin && x <= maxX + margin && y >= minY - margin && y <= maxY + margin
                && z >= minZ - margin && z <= maxZ + margin;
    }

    /**
     * A monster that lives in a structure.
     * @param type kind of mob, for example evoker
     * @param x block x in the workshop world
     * @param y block y
     * @param z block z in the workshop world
     */
    public record Mob(String type, int x, int y, int z) {
    }

    /**
     * Makes sure the name is lower case and has no namespace, and the mobs cannot be changed
     */
    public WholeStructure {
        id = id.toLowerCase(Locale.ENGLISH).replace("minecraft:", "").strip();
        mobs = List.copyOf(mobs);
    }

    /**
     * @return block x of the middle
     */
    public int centreX() {
        return (minX + maxX) / 2;
    }

    /**
     * @return block z of the middle
     */
    public int centreZ() {
        return (minZ + maxZ) / 2;
    }

    /**
     * @return how far the structure reaches from its middle, in blocks
     */
    public int reach() {
        return Math.max(maxX - minX, maxZ - minZ) / 2 + 1;
    }

    /**
     * @param centreX block x of the middle of the land
     * @param centreZ block z of the middle of the land
     * @return where the structure is as a structures file has it: its name, then its corners
     *         with x and z from the middle of the box
     */
    public String zone(int centreX, int centreZ) {
        return id + "," + (minX - centreX) + "," + minY + "," + (minZ - centreZ) + "," + (maxX - centreX) + "," + maxY
                + "," + (maxZ - centreZ);
    }

    /**
     * @param centreX block x of the middle of the land
     * @param centreZ block z of the middle of the land
     * @return the monsters as a structures file has them: kind, then x, y and z with x and z
     *         from the middle of the box
     */
    public List<String> mobLines(int centreX, int centreZ) {
        return mobs.stream().map(m -> m.type() + "," + (m.x() - centreX) + "," + m.y() + "," + (m.z() - centreZ))
                .toList();
    }

    /**
     * @return the structure in one line, for saving
     */
    public String text() {
        StringBuilder text = new StringBuilder(zone(0, 0));
        mobs.forEach(m -> text.append(';').append(m.type()).append('@').append(m.x()).append(',').append(m.y())
                .append(',').append(m.z()));
        return text.toString();
    }

    /**
     * Reads a structure from a line made by {@link #text()}.
     * @param text the line
     * @return the structure, or null if the line is not one
     */
    @Nullable
    public static WholeStructure parse(String text) {
        String[] parts = text.split(";");
        WholeStructure whole = ofZone(parts[0], 0, 0, List.of());
        if (whole == null) {
            return null;
        }
        List<Mob> mobs = new ArrayList<>();
        for (int i = 1; i < parts.length; i++) {
            String[] mob = parts[i].split("@");
            String[] xyz = mob.length == 2 ? mob[1].split(",") : new String[0];
            try {
                mobs.add(new Mob(mob[0].strip(), Integer.parseInt(xyz[0].strip()), Integer.parseInt(xyz[1].strip()),
                        Integer.parseInt(xyz[2].strip())));
            } catch (NumberFormatException | ArrayIndexOutOfBoundsException _) {
                // Not a monster
            }
        }
        return new WholeStructure(whole.id(), whole.minX(), whole.minY(), whole.minZ(), whole.maxX(), whole.maxY(),
                whole.maxZ(), mobs);
    }

    /**
     * Reads a structure from a line of a structures file.
     * @param zone its name, then its corners with x and z from the middle of the box
     * @param centreX block x of the middle of the land
     * @param centreZ block z of the middle of the land
     * @param mobs the monsters that live in it, in the same world's coordinates
     * @return the structure, or null if the line is not one
     */
    @Nullable
    public static WholeStructure ofZone(String zone, int centreX, int centreZ, List<Mob> mobs) {
        String[] p = zone.split(",");
        if (p.length != 7 || p[0].isBlank()) {
            return null;
        }
        try {
            return new WholeStructure(p[0], Integer.parseInt(p[1].strip()) + centreX, Integer.parseInt(p[2].strip()),
                    Integer.parseInt(p[3].strip()) + centreZ, Integer.parseInt(p[4].strip()) + centreX,
                    Integer.parseInt(p[5].strip()), Integer.parseInt(p[6].strip()) + centreZ, mobs);
        } catch (NumberFormatException _) {
            return null;
        }
    }

    /**
     * @param x block x
     * @param z block z
     * @return true if the place is inside the structure, whatever its height
     */
    public boolean contains(int x, int z) {
        return x >= minX && x <= maxX && z >= minZ && z <= maxZ;
    }
}
