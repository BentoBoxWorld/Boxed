package world.bentobox.boxed.workshop;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

import world.bentobox.boxed.workshop.StructureCatalogue.Entry;
import world.bentobox.boxed.workshop.StructureCatalogue.Importance;

/**
 * The rules for placing structures automatically: what order to take them in and where each
 * one goes. Nothing here touches a world.
 *
 * @author tastybento
 */
public final class AutoPlan {

    /**
     * Room left between two structures, in blocks
     */
    static final int GAP = 8;
    /**
     * How far from the middle of the box the nearest structure may start. A new box needs
     * its starting place to itself.
     */
    static final int CLEAR = 24;

    /**
     * A place a structure could go.
     * @param x block x
     * @param y height of the ground
     * @param z block z
     * @param surface the biome on top
     * @param deep the biome far under the ground
     */
    public record Site(int x, int y, int z, String surface, String deep) {
    }

    /**
     * Land that a structure has taken.
     * @param x block x of its middle
     * @param z block z of its middle
     * @param reach how far it spreads
     * @param underground true if it is under the ground
     */
    public record Zone(int x, int z, int reach, boolean underground) {

        boolean clashes(int px, int pz, int preach, boolean pUnderground) {
            // Something under the ground can share a place with something on top
            return underground == pUnderground && Math.max(Math.abs(px - x), Math.abs(pz - z)) < reach + preach + GAP;
        }
    }

    /**
     * Where a structure is to go.
     * @param entry the structure
     * @param site the place
     */
    public record Choice(Entry entry, Site site) {
    }

    /**
     * Why nothing could be placed
     */
    public enum Failure {
        /** The land has none of the biomes it belongs in */
        NO_BIOME,
        /** Every place that has the biome is taken or too near the edge */
        NO_ROOM
    }

    private AutoPlan() {
    }

    /**
     * Puts what was asked for in order: one of everything an advancement cannot do without,
     * then one of everything that helps, then one of the rest, and only then the repeats, a
     * round at a time so that asking for a great many of one thing does not crowd out the rest.
     * @param wanted how many of each group, in the order asked
     * @param importance what each group does for the growth of a box
     * @return group names, one for each placement to try
     */
    public static List<String> order(Map<String, Integer> wanted, Map<String, Importance> importance) {
        List<String> groups = wanted.entrySet().stream().filter(e -> e.getValue() > 0).map(Map.Entry::getKey)
                .sorted(Comparator.comparing(g -> importance.getOrDefault(g, Importance.NONE))).toList();
        Map<String, Integer> left = new LinkedHashMap<>();
        groups.forEach(g -> left.put(g, wanted.get(g)));
        List<String> order = new ArrayList<>();
        while (!left.isEmpty()) {
            for (String g : groups) {
                Integer n = left.get(g);
                if (n != null) {
                    order.add(g);
                    if (n == 1) {
                        left.remove(g);
                    } else {
                        left.put(g, n - 1);
                    }
                }
            }
        }
        return order;
    }

    /**
     * Finds a place for one structure of a group.
     * @param entries the structures of the group
     * @param sites the places there are, with x and z measured from the middle of the box
     * @param taken land that other structures have
     * @param placed names of the structures already placed, so that kinds not yet there go first
     * @param radius how far the box reaches from its middle
     * @param near true to take the nearest place to the middle, false for any
     * @param random used to choose when any place will do
     * @return the choice, or null if there is nowhere
     */
    public static Choice choose(List<Entry> entries, List<Site> sites, List<Zone> taken, Set<String> placed,
            int radius, boolean near, Random random) {
        // Kinds that are not on the land yet are tried first, so that a second village is of another kind
        List<Entry> order = new ArrayList<>(entries);
        java.util.Collections.shuffle(order, random);
        order.sort(Comparator.comparing(e -> placed.contains(e.id())));
        for (Entry entry : order) {
            List<Site> free = sites.stream().filter(s -> entry.fits(s.surface(), s.deep()))
                    .filter(s -> hasRoom(entry, s, taken, radius)).toList();
            if (!free.isEmpty()) {
                Site site = near ? free.stream().min(Comparator.comparingInt(s -> Math.max(Math.abs(s.x()), Math.abs(s.z()))))
                        .orElseThrow() : free.get(random.nextInt(free.size()));
                return new Choice(entry, site);
            }
        }
        return null;
    }

    /**
     * @return why {@link #choose} found nowhere
     */
    public static Failure why(List<Entry> entries, List<Site> sites) {
        return entries.stream().anyMatch(e -> sites.stream().anyMatch(s -> e.fits(s.surface(), s.deep())))
                ? Failure.NO_ROOM
                : Failure.NO_BIOME;
    }

    private static boolean hasRoom(Entry entry, Site s, List<Zone> taken, int radius) {
        int far = Math.max(Math.abs(s.x()), Math.abs(s.z()));
        // Inside the box, and not on top of where a new box starts
        if (far + entry.reach() > radius || (!entry.underground() && far - entry.reach() < CLEAR)) {
            return false;
        }
        return taken.stream().noneMatch(z -> z.clashes(s.x(), s.z(), entry.reach(), entry.underground()));
    }
}
