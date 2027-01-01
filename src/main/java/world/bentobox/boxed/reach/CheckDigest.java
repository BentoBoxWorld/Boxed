package world.bentobox.boxed.reach;

import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;

import world.bentobox.boxed.reach.GrowthSimulator.Blocked;
import world.bentobox.boxed.reach.GrowthSimulator.Earned;
import world.bentobox.boxed.reach.GrowthSimulator.Result;

/**
 * The result of a check in a few numbers: how far the box grows, how many of the points
 * can be earned, and what kind of thing holds the rest back. It is what an admin is shown;
 * the full report goes in a file.
 *
 * @param finalSize the size the box reaches
 * @param maxSize the largest size the land allows
 * @param earnedPoints points that can be earned
 * @param totalPoints points of every scored advancement
 * @param earned advancements that can be earned
 * @param total scored advancements
 * @param heldBack advancements that cannot be earned, by what they are short of. One that
 *                 is short of several things is counted under each.
 * @author tastybento
 */
public record CheckDigest(int finalSize, int maxSize, int earnedPoints, int totalPoints, int earned, int total,
        Map<Lack, Integer> heldBack) {

    /**
     * What an advancement that cannot be earned is short of
     */
    public enum Lack {
        /**
         * A biome that the land does not have
         */
        BIOME,
        /**
         * A structure that has not been placed
         */
        STRUCTURE,
        /**
         * A mob that nothing in the land brings
         */
        MOB,
        /**
         * A block that the land does not have
         */
        BLOCK,
        /**
         * Something else: another advancement, more room, or something a box can never have
         */
        OTHER
    }

    /**
     * @param result how the growth went
     * @return the digest of it
     */
    public static CheckDigest of(Result result) {
        int earnedPoints = result.earned().stream().mapToInt(Earned::score).sum();
        int blockedPoints = result.blocked().stream().mapToInt(Blocked::score).sum();
        Map<Lack, Integer> heldBack = new EnumMap<>(Lack.class);
        for (Blocked blocked : result.blocked()) {
            boolean counted = false;
            for (Lack lack : Lack.values()) {
                if (lack != Lack.OTHER && blocked.missing().stream().anyMatch(line -> mentions(line, lack))) {
                    heldBack.merge(lack, 1, Integer::sum);
                    counted = true;
                }
            }
            if (!counted) {
                heldBack.merge(Lack.OTHER, 1, Integer::sum);
            }
        }
        return new CheckDigest(result.finalSize(), result.maxSize(), earnedPoints, earnedPoints + blockedPoints,
                result.earned().size(), result.earned().size() + result.blocked().size(), heldBack);
    }

    /**
     * The reasons are written by {@link GrowthSimulator}: the kind of thing, then its names.
     */
    private static boolean mentions(String line, Lack lack) {
        String word = switch (lack) {
        case BIOME -> "biome ";
        case STRUCTURE -> "structure ";
        case MOB -> "entity ";
        default -> "block ";
        };
        String text = line.toLowerCase(Locale.ENGLISH);
        // "nether-block x" counts as well as "block x"
        return text.startsWith(word) || text.contains(" " + word) || text.contains("-" + word);
    }

    /**
     * @return the points that can be earned as a percentage of all of them
     */
    public int percent() {
        return totalPoints == 0 ? 0 : Math.round(earnedPoints * 100F / totalPoints);
    }

    /**
     * @param lack what is short
     * @return how many advancements are short of it
     */
    public int count(Lack lack) {
        return heldBack.getOrDefault(lack, 0);
    }
}
