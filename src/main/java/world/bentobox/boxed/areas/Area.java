package world.bentobox.boxed.areas;

import org.bukkit.World.Environment;

/**
 * A kind of land that boxes can be made in. Every box in an area has the same land.
 *
 * @param id unique name of the area. It matches the unique id of a blueprint bundle.
 * @param seed world seed the land is generated from
 * @param biomes name of the file that defines the biomes around the middle of the area
 * @param structures name of the file that lists the structures placed in each new box
 * @param row row of the box grid that this area's boxes are placed in
 * @param enabled false if new boxes can no longer be made in this area. Existing boxes stay.
 * @param requires name of the area that unlocks this one, or null if anyone can start here
 * @param unlockSize the size a player's box in this area must reach to unlock the areas that
 *                   require it. Each area sets its own, so some can be harder than others.
 *                   0 means that just having a box in the area is enough.
 * @param centreX block x in the overworld seed world that the middle of every box is taken from
 * @param centreZ block z in the overworld seed world that the middle of every box is taken from
 * @param netherCentreX block x in the Nether seed world that the middle of every box is taken from
 * @param netherCentreZ block z in the Nether seed world that the middle of every box is taken from
 * @param endCentreX block x in the End seed world that the middle of every box is taken from.
 *                   0,0 is the middle of the main island, where the dragon is fought.
 * @param endCentreZ block z in the End seed world that the middle of every box is taken from
 * @author tastybento
 */
public record Area(String id, long seed, String biomes, String structures, int row, boolean enabled,
        String requires, int unlockSize, int centreX, int centreZ,
        int netherCentreX, int netherCentreZ, int endCentreX, int endCentreZ) {

    /**
     * An area whose End is the main island.
     */
    public Area(String id, long seed, String biomes, String structures, int row, boolean enabled, String requires,
            int unlockSize, int centreX, int centreZ, int netherCentreX, int netherCentreZ) {
        this(id, seed, biomes, structures, row, enabled, requires, unlockSize, centreX, centreZ, netherCentreX,
                netherCentreZ, 0, 0);
    }

    /**
     * @param area name of the area that unlocks this one, or null if anyone can start here
     * @return this area with that rule
     */
    public Area withRequires(String area) {
        return new Area(id, seed, biomes, structures, row, enabled, area, unlockSize, centreX, centreZ,
                netherCentreX, netherCentreZ, endCentreX, endCentreZ);
    }

    /**
     * @param size the size a box here must reach to unlock the areas that require this one
     * @return this area with that rule
     */
    public Area withUnlockSize(int size) {
        return new Area(id, seed, biomes, structures, row, enabled, requires, size, centreX, centreZ,
                netherCentreX, netherCentreZ, endCentreX, endCentreZ);
    }

    /**
     * Name of the area that always exists
     */
    public static final String DEFAULT = "default";

    /**
     * @return true if this is the default area
     */
    public boolean isDefault() {
        return DEFAULT.equals(id);
    }

    /**
     * @param worldName name of the game overworld
     * @param nether true for the Nether seed world
     * @return name of the seed world this area's land is generated in
     */
    public String seedWorldName(String worldName, boolean nether) {
        return seedWorldName(worldName, nether ? Environment.NETHER : Environment.NORMAL);
    }

    /**
     * @param worldName name of the game overworld
     * @param env which of the area's seed worlds
     * @return name of the seed world this area's land is generated in
     */
    public String seedWorldName(String worldName, Environment env) {
        String end = switch (env) {
        case NETHER -> "_nether";
        case THE_END -> "_the_end";
        default -> "";
        };
        return worldName + "/seed" + (isDefault() ? "" : "_" + id) + end;
    }

    /**
     * @param env environment
     * @return block x and z in that seed world that the middle of every box is taken from
     */
    public int[] centre(Environment env) {
        return switch (env) {
        case NETHER -> new int[] { netherCentreX, netherCentreZ };
        case THE_END -> new int[] { endCentreX, endCentreZ };
        default -> new int[] { centreX, centreZ };
        };
    }
}
