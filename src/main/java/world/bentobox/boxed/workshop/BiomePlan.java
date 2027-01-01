package world.bentobox.boxed.workshop;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

import world.bentobox.boxed.generators.biomes.BiomePatch;
import world.bentobox.boxed.generators.biomes.BiomePatches;
import world.bentobox.boxed.reach.BiomeReport.Want;

/**
 * The rules for adding biomes automatically: which biomes to add for what the box lacks,
 * and where each patch goes. Nothing here touches a world.
 *
 * @author tastybento
 */
public final class BiomePlan {

    /**
     * How far from the middle of the box the nearest patch on the surface may reach. The
     * place a box starts was picked for what it has, so it is left as it is.
     */
    static final int CLEAR = 40;
    /**
     * A biome the land already has is left on at least this many of the places looked at
     */
    static final int KEEP = 2;
    /**
     * The smallest patch that is made when the land is crowded
     */
    public static final int SMALLEST = 24;
    /**
     * The size of a patch when nothing else is asked for
     */
    public static final int USUAL = 48;
    private static final int SHRINK = 4;
    private static final int SEA = 62;
    private static final int WRONG_GROUND = 1000;
    private static final int PER_BLOCK_OF_HEIGHT = 4;
    private static final Set<String> LOW = Set.of("beach", "snowy_beach", "stony_shore", "swamp", "mangrove_swamp",
            "mushroom_fields");
    private static final Set<String> HIGH = Set.of("grove", "meadow", "cherry_grove");

    /**
     * A biome to add.
     * @param biome its name
     * @param reasons the mobs it brings or the advancements that ask for it
     */
    public record Pick(String biome, List<String> reasons) {
    }

    /**
     * A place a patch could go.
     * @param x block x, measured from the middle of the box
     * @param y height of the ground or the water
     * @param z block z, measured from the middle of the box
     * @param biome the biome on top now
     * @param water true if there is water on top
     */
    public record Site(int x, int y, int z, String biome, boolean water) {
    }

    /**
     * Land that a structure has taken.
     * @param x block x of its middle, measured from the middle of the box
     * @param z block z of its middle
     * @param reach how far it spreads
     */
    public record Zone(int x, int z, int reach) {
    }

    /**
     * What to do.
     * @param radius the size of every patch
     * @param patches the patches, measured from the middle of the box, in the order asked
     * @param left the biomes there was no room for
     */
    public record Plan(int radius, List<BiomePatch> patches, List<String> left) {
    }

    private BiomePlan() {
    }

    /**
     * Chooses the biomes to add: as few as will give the box everything it is short of. What
     * is wanted on its own account comes first, and biomes that only count as part of a long
     * list (every biome there is, for one advancement) come last, so that if the land runs
     * out of room it is those that are left out.
     * @param wants what is wanted and not in the box
     * @param available the biomes that can be put in the dimension
     * @return the biomes, the ones that matter most first
     */
    public static List<Pick> pick(List<Want> wants, Collection<String> available) {
        // How many biomes each reason is waiting for. An advancement that needs forty is a long way off.
        Map<String, Integer> waiting = new HashMap<>();
        wants.forEach(w -> w.reasons().forEach(r -> waiting.merge(r, 1, Integer::sum)));
        List<Want> order = new ArrayList<>(wants);
        order.sort(Comparator.<Want>comparingInt(w -> w.reasons().stream().mapToInt(waiting::get).min().orElse(0))
                .thenComparing(w -> -w.reasons().size()));
        List<String> names = available.stream().sorted().toList();
        List<String> chosen = new ArrayList<>();
        for (Want want : order) {
            List<String> candidates = matching(want.names(), names);
            if (candidates.isEmpty() || candidates.stream().anyMatch(chosen::contains)) {
                continue;
            }
            // The one that settles the most at once. The first named wins a tie.
            String best = candidates.get(0);
            long most = -1;
            for (String candidate : candidates) {
                long settles = order.stream().filter(w -> matches(w.names(), candidate)).count();
                if (settles > most) {
                    most = settles;
                    best = candidate;
                }
            }
            chosen.add(best);
        }
        List<Pick> picks = new ArrayList<>();
        for (String biome : chosen) {
            Set<String> reasons = new LinkedHashSet<>();
            order.stream().filter(w -> matches(w.names(), biome)).forEach(w -> reasons.addAll(w.reasons()));
            picks.add(new Pick(biome, List.copyOf(reasons)));
        }
        return picks;
    }

    /**
     * @return the biomes a list of names stands for, in the order the list has them
     */
    private static List<String> matching(String names, List<String> available) {
        List<String> list = new ArrayList<>();
        for (String name : names.split("\\|")) {
            Pattern pattern = pattern(name);
            available.stream().filter(b -> pattern.matcher(b).matches() && !list.contains(b)).forEach(list::add);
        }
        return list;
    }

    private static boolean matches(String names, String biome) {
        for (String name : names.split("\\|")) {
            if (pattern(name).matcher(biome).matches()) {
                return true;
            }
        }
        return false;
    }

    private static Pattern pattern(String name) {
        return Pattern.compile(Pattern.quote(name.strip()).replace("*", "\\E.*\\Q"));
    }

    /**
     * Finds a place for a patch of each biome. Patches are all one size: the size asked for
     * if everything fits at that size, and otherwise the largest at which the most fits.
     * @param biomes the biomes, the ones that matter most first
     * @param sites the places there are
     * @param structures land that structures have, which a patch would wipe
     * @param patches the patches already there, measured from the middle of the box
     * @param box how far the box reaches from its middle
     * @param radius the largest size a patch may be
     * @return what to do
     */
    public static Plan plan(List<String> biomes, List<Site> sites, List<Zone> structures, List<BiomePatch> patches,
            int box, int radius) {
        int size = Math.clamp(radius, BiomePatch.MIN_RADIUS, BiomePatch.MAX_RADIUS);
        Plan best = layout(biomes, sites, structures, patches, box, size);
        while (!best.left().isEmpty() && size - SHRINK >= SMALLEST) {
            size -= SHRINK;
            Plan smaller = layout(biomes, sites, structures, patches, box, size);
            if (smaller.patches().size() > best.patches().size()) {
                best = smaller;
            }
        }
        return best;
    }

    /**
     * Places patches of one size, each as near the middle as the land allows.
     */
    static Plan layout(List<String> biomes, List<Site> sites, List<Zone> structures, List<BiomePatch> patches, int box,
            int radius) {
        List<BiomePatch> taken = new ArrayList<>(patches);
        List<BiomePatch> added = new ArrayList<>();
        List<String> left = new ArrayList<>();
        // How much of each biome the land has, counted in places
        Map<String, Integer> had = new HashMap<>();
        sites.forEach(s -> had.merge(s.biome(), 1, Integer::sum));
        Map<String, Integer> has = new HashMap<>(had);
        Set<Site> covered = new java.util.HashSet<>();
        for (String biome : biomes) {
            boolean cave = BiomePatches.isCave(biome);
            Site best = null;
            int bestScore = Integer.MAX_VALUE;
            for (Site site : sites) {
                int score = (int) Math.hypot(site.x(), site.z()) + penalty(biome, site);
                if (score < bestScore && hasRoom(site, cave, radius, box, structures, taken)
                        && (cave || spares(site, radius, sites, covered, had, has))) {
                    best = site;
                    bestScore = score;
                }
            }
            if (best == null) {
                left.add(biome);
                continue;
            }
            BiomePatch patch = new BiomePatch(best.x(), best.z(), radius, biome);
            taken.add(patch);
            added.add(patch);
            if (!cave) {
                for (Site s : under(best, radius, sites, covered)) {
                    covered.add(s);
                    has.merge(s.biome(), -1, Integer::sum);
                }
            }
        }
        return new Plan(radius, added, left);
    }

    private static boolean hasRoom(Site site, boolean cave, int radius, int box, List<Zone> structures,
            List<BiomePatch> taken) {
        if (Math.max(Math.abs(site.x()), Math.abs(site.z())) + radius > box
                || (!cave && Math.hypot(site.x(), site.z()) - radius < CLEAR)) {
            return false;
        }
        // Making the land again takes away a structure that stands on it, whatever the height
        for (Zone zone : structures) {
            if (Math.max(Math.abs(site.x() - zone.x()), Math.abs(site.z() - zone.z())) < zone.reach() + radius) {
                return false;
            }
        }
        // A patch under the ground can lie under one on top
        return taken.stream().filter(p -> BiomePatches.isCave(p.biome()) == cave)
                .noneMatch(p -> Math.hypot((double) site.x() - p.x(), (double) site.z() - p.z()) < radius + p.radius());
    }

    /**
     * @return true if a patch here leaves enough of every biome it covers
     */
    private static boolean spares(Site site, int radius, List<Site> sites, Set<Site> covered,
            Map<String, Integer> had, Map<String, Integer> has) {
        Map<String, Integer> lost = new HashMap<>();
        under(site, radius, sites, covered).forEach(s -> lost.merge(s.biome(), 1, Integer::sum));
        return lost.entrySet().stream().allMatch(
                e -> has.get(e.getKey()) - e.getValue() >= Math.min(KEEP, had.get(e.getKey())));
    }

    /**
     * @return the places a patch would cover that no other patch of this plan has
     */
    private static List<Site> under(Site site, int radius, List<Site> sites, Set<Site> covered) {
        return sites.stream().filter(s -> !covered.contains(s)
                && Math.hypot((double) s.x() - site.x(), (double) s.z() - site.z()) <= radius).toList();
    }

    /**
     * How badly a place suits a biome: water biomes belong on water, shores and swamps on
     * low ground and mountain biomes on high ground. Lower is better, and it is weighed
     * against the distance from the middle.
     */
    static int penalty(String biome, Site site) {
        if (BiomePatches.isCave(biome)) {
            return 0;
        }
        boolean wet = biome.contains("ocean") || biome.contains("river");
        if (wet != site.water()) {
            return WRONG_GROUND;
        }
        if (LOW.contains(biome)) {
            return Math.max(0, site.y() - SEA) * PER_BLOCK_OF_HEIGHT;
        }
        if (HIGH.contains(biome) || biome.contains("peaks") || biome.contains("slopes") || biome.contains("windswept")
                || biome.contains("plateau")) {
            return -Math.max(0, site.y() - SEA) * PER_BLOCK_OF_HEIGHT;
        }
        return 0;
    }
}
