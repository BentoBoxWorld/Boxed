package world.bentobox.boxed.workshop;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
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
     * The furthest a structure may spread and still be a small one, which is what a biome
     * with nothing in it is given
     */
    static final int SMALL = 16;
    /**
     * Small structures that cannot be seen, so they do nothing for land that looks bare
     */
    private static final Set<String> HIDDEN = Set.of("buried_treasure");
    /**
     * How far past its edge a structure still counts for a biome, in blocks
     */
    static final int NEARLY = 24;

    /**
     * A place a structure could go.
     * @param x block x
     * @param y height of the ground
     * @param z block z
     * @param surface the biome on top
     * @param deep the biome far under the ground
     * @param water true if the ground there is under water
     */
    public record Site(int x, int y, int z, String surface, String deep, boolean water) {

        /**
         * @param entry a structure
         * @return true if the structure belongs here: the biome is one of its own, and a
         *         structure of the sea or the rivers has water to be in. A biome can be
         *         put over dry land, and a coast has land in its ocean biome.
         */
        boolean suits(Entry entry) {
            return entry.fits(surface, deep) && (water || !entry.inWater());
        }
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
            List<Site> free = sites.stream().filter(s -> s.suits(entry))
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
     * Lists the biomes on top of the land that have no structure on top of them. A structure
     * counts for the biome its middle is in and for every biome it reaches, or nearly: the
     * game does not build exactly where it is asked, so anything nearer than the places are
     * apart counts too.
     * @param sites the places there are
     * @param taken land that structures have
     * @return the biomes, the ones with most land first
     */
    public static List<String> bare(List<Site> sites, List<Zone> taken) {
        Set<String> have = new HashSet<>();
        for (Zone zone : taken) {
            if (!zone.underground()) {
                sites.stream().min(Comparator.comparingInt(s -> far(s, zone))).ifPresent(s -> have.add(s.surface()));
                sites.stream().filter(s -> far(s, zone) <= zone.reach() + NEARLY).forEach(s -> have.add(s.surface()));
            }
        }
        Map<String, Integer> land = new LinkedHashMap<>();
        sites.forEach(s -> land.merge(s.surface(), 1, Integer::sum));
        return land.entrySet().stream().filter(e -> !have.contains(e.getKey()))
                .sorted(Map.Entry.<String, Integer>comparingByValue().reversed()).map(Map.Entry::getKey).toList();
    }

    private static int far(Site s, Zone zone) {
        return Math.max(Math.abs(s.x() - zone.x()), Math.abs(s.z() - zone.z()));
    }

    /**
     * Finds a small structure for a biome that has none, and a place in that biome for it.
     * Structures that belong in the biome are tried before ones that can go anywhere, and of
     * those the kind the land has fewest of, so that the biomes do not all get the same thing.
     * Structures that can go anywhere are not put in water biomes, where they would float.
     * @param biome the biome on top of the land
     * @param entries everything that can be placed in this dimension
     * @param sites the places there are, with x and z measured from the middle of the box
     * @param taken land that other structures have
     * @param counts how many of each group the land has
     * @param radius how far the box reaches from its middle
     * @param random used to choose between equals
     * @return the choice, or null if nothing small fits there
     */
    public static Choice fill(String biome, List<Entry> entries, List<Site> sites, List<Zone> taken,
            Map<String, Integer> counts, int radius, Random random) {
        boolean water = biome.contains("ocean") || biome.contains("river");
        List<Entry> order = new ArrayList<>(entries.stream()
                .filter(e -> !e.underground() && e.reach() <= SMALL && !HIDDEN.contains(e.group()))
                .filter(e -> e.biomes().contains(biome) || (e.biomes().isEmpty() && !water)).toList());
        java.util.Collections.shuffle(order, random);
        order.sort(Comparator.<Entry, Boolean>comparing(e -> e.biomes().isEmpty())
                .thenComparing(e -> counts.getOrDefault(e.group(), 0)));
        for (Entry entry : order) {
            List<Site> free = sites.stream().filter(s -> s.surface().equals(biome) && s.suits(entry))
                    .filter(s -> hasRoom(entry, s, taken, radius)).toList();
            if (!free.isEmpty()) {
                return new Choice(entry, free.get(random.nextInt(free.size())));
            }
        }
        return null;
    }

    /**
     * @return why {@link #choose} found nowhere
     */
    public static Failure why(List<Entry> entries, List<Site> sites) {
        return entries.stream().anyMatch(e -> sites.stream().anyMatch(s -> s.suits(e)))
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
