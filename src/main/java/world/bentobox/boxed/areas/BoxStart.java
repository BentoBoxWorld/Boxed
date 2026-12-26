package world.bentobox.boxed.areas;

import org.eclipse.jdt.annotation.Nullable;

/**
 * Where a new box of an area starts, measured from the middle of its land. A box does not
 * have to start in the middle: its protected space is centred here and grows from here, and
 * the starter blueprint is pasted here. The land a box can ever have is still centred on
 * the middle, so a box that starts off to one side reaches that side's edge first and goes
 * on growing on the others.
 *
 * @param dx blocks east of the middle
 * @param y height the starter blueprint is pasted at
 * @param dz blocks south of the middle
 * @author tastybento
 */
public record BoxStart(int dx, int y, int dz) {

    /**
     * @return true if the start is not in the middle
     */
    public boolean isOffset() {
        return dx != 0 || dz != 0;
    }

    /**
     * @return how far the start is from the middle, the way box sizes are measured
     */
    public int offset() {
        return Math.max(Math.abs(dx), Math.abs(dz));
    }

    /**
     * @return the start as it is written in a file: dx,y,dz
     */
    public String text() {
        return dx + "," + y + "," + dz;
    }

    /**
     * @param text a start as written by {@link #text()}
     * @return the start, or null if the text is not one
     */
    @Nullable
    public static BoxStart parse(@Nullable String text) {
        String[] parts = text == null ? new String[0] : text.split(",");
        if (parts.length != 3) {
            return null;
        }
        try {
            return new BoxStart(Integer.parseInt(parts[0].trim()), Integer.parseInt(parts[1].trim()),
                    Integer.parseInt(parts[2].trim()));
        } catch (NumberFormatException _) {
            return null;
        }
    }
}
