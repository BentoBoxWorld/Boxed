package world.bentobox.boxed.reach;

import world.bentobox.boxed.reach.LandSurvey.Kind;

/**
 * How much ore a new box has under it while it is still small. A box that fills its land
 * in the end can still leave its player stuck at the start: tools, a bucket and shears all
 * take iron, and under a box a few blocks wide there may be none.
 * @param iron1 iron ore blocks in a box of size 1
 * @param iron2 in a box of size 2
 * @param iron4 in a box of size 4
 * @param iron8 in a box of size 8
 * @param coal coal ore blocks in a box of size 8
 *
 * @author tastybento
 */
public record StartOre(long iron1, long iron2, long iron4, long iron8, long coal) {

    /**
     * The largest box size the ore is counted in: a box 16 blocks across
     */
    public static final int SIZE = 8;
    /**
     * Iron ore a box of size 2 should have: a pickaxe. An estimate.
     */
    public static final int FIRST_IRON = 3;
    /**
     * Iron ore a box of size 4 should have: a pickaxe, a bucket, shears and a little over.
     * An estimate.
     */
    public static final int ENOUGH_IRON = 10;

    private static final String IRON_NAMES = "iron_ore|deepslate_iron_ore|raw_iron_block|iron_ingot|raw_iron";
    private static final String COAL_NAMES = "coal_ore|deepslate_coal_ore|coal|charcoal";

    /**
     * @param survey what the land holds at each box size, with the starter blueprint
     * @return the ore near the start
     */
    public static StartOre of(LandSurvey survey) {
        return new StartOre(survey.count(Kind.BLOCK, IRON_NAMES, 1), survey.count(Kind.BLOCK, IRON_NAMES, 2),
                survey.count(Kind.BLOCK, IRON_NAMES, 4), survey.count(Kind.BLOCK, IRON_NAMES, SIZE),
                survey.count(Kind.BLOCK, COAL_NAMES, SIZE));
    }

    /**
     * @return true if a player is likely to be stuck for iron while the box is small
     */
    public boolean isShort() {
        return iron2 < FIRST_IRON || iron4 < ENOUGH_IRON;
    }
}
