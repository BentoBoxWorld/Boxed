package world.bentobox.boxed.reach;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import world.bentobox.boxed.reach.GrowthSimulator.Blocked;

/**
 * Answers what a box could do next. It knows the land of an area, what each advancement
 * needs and what it scores, so for a box of any size with any advancements it can name the
 * easiest one that is within reach, or say what stands in the way when none is.
 * <p>
 * Nothing here knows how hard an advancement is, only whether the box has what it takes.
 * Easiest is therefore taken from what the admin and the game say: the advancement that
 * grows the box least (the score is the admin's measure of how much it is worth), and of
 * those the one nearest the start of its tab on the advancements screen, where each step
 * leads to the next. The game's own story comes first among equals, then whatever the land
 * offers earliest.
 *
 * @author tastybento
 */
public final class Hints {

    /**
     * One hint on the way a box is led.
     * @param advancement the advancement the box is told to try
     * @param size the size of the box when it is told
     * @param score how much the advancement grows the box
     */
    public record Step(String advancement, int size, int score) {
    }

    /**
     * A box that can do nothing as it is.
     * @param advancement the advancement it is nearest to
     * @param missing what that one lacks, in words
     * @param lacks the things that are not in the box, any of which would help
     * @param size the size at which the box has everything for the advancement
     */
    public record Stuck(String advancement, List<String> missing, List<Requirements.Alternative> lacks, int size) {
    }

    private static final String STORY = "minecraft:story/";
    private final LandSurvey survey;
    private final Map<String, Integer> scores;
    private final Map<String, Integer> depths;
    private final GrowthSimulator simulator;
    private final ReachSizes sizes;

    /**
     * @param survey the land, with the requirements' rules already applied to it
     * @param requirements what each advancement needs
     * @param scores how much each advancement grows a box. Ones that score nothing are never named.
     * @param depths how many steps each advancement is from the start of its tab. One that
     *               is not listed counts as the start.
     */
    public Hints(LandSurvey survey, Requirements requirements, Map<String, Integer> scores,
            Map<String, Integer> depths) {
        this.survey = survey;
        this.scores = Map.copyOf(scores);
        this.depths = Map.copyOf(depths);
        this.simulator = new GrowthSimulator(survey, requirements, scores, 1);
        this.sizes = new ReachSizes(survey, requirements);
    }

    private Comparator<String> easiestFirst() {
        return Comparator.<String>comparingInt(a -> scores.getOrDefault(a, 0))
                .thenComparingInt(a -> depths.getOrDefault(a, 0))
                .thenComparing(a -> !a.startsWith(STORY))
                .thenComparingInt(sizes::sizeOf).thenComparing(Comparator.naturalOrder());
    }

    /**
     * @param size the size of a box
     * @param earned the advancements the box has
     * @return the easiest advancement the box has everything for, if there is one
     */
    public Optional<String> easiest(int size, Set<String> earned) {
        return simulator.possible(size, earned).stream().min(easiestFirst());
    }

    /**
     * Says what a box that can do nothing is nearest to.
     * @param size the size of a box
     * @param earned the advancements the box has
     * @return the advancement that lacks something but could be earned in this land, taking
     *         the one that comes within reach at the smallest box size, with what it lacks. Empty if the land has
     *         nothing more to give.
     */
    public Optional<Blocked> nearest(int size, Set<String> earned) {
        List<Blocked> blocked = simulator.blocked(size, earned);
        // What the land offers soonest, and of those the easiest
        Comparator<String> order = Comparator.<String>comparingInt(sizes::sizeOf).thenComparing(easiestFirst());
        return blocked.stream().filter(b -> !b.impossible())
                .min((a, b) -> order.compare(a.advancement(), b.advancement()));
    }

    /**
     * Says what would get a box that can do nothing going again.
     * @param size the size of a box
     * @param earned the advancements the box has
     * @return what the box is nearest to, or empty if the box is not stuck: it can do
     *         something, or the land has nothing more to give
     */
    public Optional<Stuck> stuck(int size, Set<String> earned) {
        if (easiest(size, earned).isPresent()) {
            return Optional.empty();
        }
        return nearest(size, earned).map(b -> new Stuck(b.advancement(), b.missing(),
                simulator.lacking(b.advancement(), size, earned), sizes.sizeOf(b.advancement())));
    }

    /**
     * @param kind kind of thing
     * @param names names separated by |, each of which may use * as a wildcard
     * @param size the size of a box
     * @return how many there are in a box of that size
     */
    public long count(LandSurvey.Kind kind, String names, int size) {
        return survey.count(kind, names, size);
    }

    /**
     * Plays out a box that does what it is told: it is given the easiest advancement, earns
     * it, grows, and asks again.
     * @param startSize the size of a new box
     * @param earned the advancements the box has at the end. Start with an empty set for a new box.
     * @return the hints in the order they are given, which ends when nothing is within reach
     */
    public List<Step> path(int startSize, Set<String> earned) {
        List<Step> steps = new ArrayList<>();
        int size = Math.min(startSize, survey.getRadius());
        Optional<String> next = easiest(size, earned);
        while (next.isPresent()) {
            int score = scores.getOrDefault(next.get(), 0);
            steps.add(new Step(next.get(), size, score));
            earned.add(next.get());
            size = Math.min(survey.getRadius(), size + score);
            next = easiest(size, earned);
        }
        return steps;
    }
}
