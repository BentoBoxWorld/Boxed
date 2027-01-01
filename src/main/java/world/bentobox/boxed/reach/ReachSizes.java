package world.bentobox.boxed.reach;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import world.bentobox.boxed.reach.Requirements.Alternative;
import world.bentobox.boxed.reach.Requirements.Need;

/**
 * Works out the box size at which each advancement comes within reach: the smallest box
 * that holds everything it needs. This says where the advancements are in the land, not
 * how a box grows, so it is the same whatever the advancements score. Set beside the size
 * a box has reached, it shows where players have plenty to do and where they run dry.
 *
 * @author tastybento
 */
public final class ReachSizes {

    /**
     * The size given to an advancement that can never be earned in the land
     */
    public static final int NEVER = Integer.MAX_VALUE;

    /**
     * One step of the curve.
     * @param size a box size
     * @param within how many advancements are within reach of a box of that size
     * @param points what those advancements score together
     */
    public record Step(int size, int within, int points) {
    }

    private final LandSurvey survey;
    private final Requirements requirements;
    private final Map<String, Integer> sizes = new HashMap<>();

    /**
     * @param survey the land, with the requirements' rules already applied to it
     * @param requirements what each advancement needs
     */
    public ReachSizes(LandSurvey survey, Requirements requirements) {
        this.survey = survey;
        this.requirements = requirements;
    }

    /**
     * @param advancement an advancement
     * @return the smallest box size that holds everything it needs, or {@link #NEVER}
     */
    public int sizeOf(String advancement) {
        return sizeOf(advancement, new HashSet<>());
    }

    private int sizeOf(String advancement, Set<String> trail) {
        Integer known = sizes.get(advancement);
        if (known != null) {
            return known;
        }
        List<Need> needs = requirements.getNeeds(advancement);
        if (needs == null || !trail.add(advancement)) {
            // Nothing is known about it, or it needs itself by way of another
            return NEVER;
        }
        int size = 1;
        for (Need need : needs) {
            int best = NEVER;
            for (Alternative a : need.alternatives()) {
                best = Math.min(best, sizeOf(a, trail));
            }
            size = Math.max(size, best);
        }
        trail.remove(advancement);
        sizes.put(advancement, size);
        return size;
    }

    private int sizeOf(Alternative a, Set<String> trail) {
        switch (a.type()) {
        case AFTER:
            return sizeOf(a.names(), trail);
        case SIZE:
            return a.amount();
        case NEVER:
            return NEVER;
        default:
            int size = survey.sizeNeeded(a.kind(), a.names(), a.amount());
            if (size < 0) {
                return NEVER;
            }
            // The Nether only counts once it has been reached
            return a.kind().isNether() ? Math.max(size, sizeOf(requirements.getNetherAdvancement(), trail)) : size;
        }
    }

    /**
     * Makes the curve of how much comes within reach as a box grows.
     * @param scores what each advancement scores. Ones that score nothing are left out.
     * @return a step for each box size at which something comes within reach, smallest first
     */
    public List<Step> curve(Map<String, Integer> scores) {
        Map<Integer, int[]> bySize = new TreeMap<>();
        scores.forEach((advancement, score) -> {
            int size = score > 0 ? sizeOf(advancement) : NEVER;
            if (size != NEVER) {
                int[] totals = bySize.computeIfAbsent(size, k -> new int[2]);
                totals[0]++;
                totals[1] += score;
            }
        });
        List<Step> steps = new ArrayList<>();
        int within = 0;
        int points = 0;
        for (Map.Entry<Integer, int[]> en : bySize.entrySet()) {
            within += en.getValue()[0];
            points += en.getValue()[1];
            steps.add(new Step(en.getKey(), within, points));
        }
        return steps;
    }
}
