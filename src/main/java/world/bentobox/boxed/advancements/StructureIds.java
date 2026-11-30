package world.bentobox.boxed.advancements;

import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

/**
 * Works out which of the game's structures a placed structure piece belongs to.
 * <p>
 * Structures are placed in a box piece by piece, from the game's structure files, such as
 * {@code village/plains/houses/plains_small_house_1}. Advancements ask for a structure by
 * another name, such as {@code village_plains}. The game cannot tell that a player is in a
 * placed piece, so Boxed grants those advancements itself, and needs to turn one name into
 * the other.
 *
 * @author tastybento
 */
public final class StructureIds {

    private static final String RUINED_PORTAL = "ruined_portal";
    private static final String BASTION = "bastion";
    private static final String BASTION_REMNANT = "bastion_remnant";

    private StructureIds() {
    }

    /**
     * @param piece name of a structure piece, without a namespace
     * @param nether true if the piece is in the Nether
     * @return the names advancements use for the structure it belongs to. Empty if it is
     *         not part of a structure, such as the paths and lamp posts all villages share.
     */
    public static Set<String> of(String piece, boolean nether) {
        String name = piece.toLowerCase(Locale.ENGLISH).replaceFirst("^minecraft:", "");
        String[] parts = name.split("/");
        Set<String> ids = new LinkedHashSet<>();
        if (parts.length == 1) {
            // A whole structure that the game built: it has the name advancements use already
            ids.add(name);
            if (name.equals(BASTION_REMNANT)) {
                ids.add(BASTION);
            }
            return ids;
        }
        switch (parts[0]) {
        // village/common is shared by every kind of village, and belongs to none
        case "village" -> villageKind(parts).ifPresent(kind -> ids.add("village_" + kind));
        case "underwater_ruin" -> ids.add(name.contains("warm") ? "ocean_ruin_warm" : "ocean_ruin_cold");
        case "woodland_mansion" -> ids.add("mansion");
        case BASTION -> {
            ids.add(BASTION_REMNANT);
            ids.add(BASTION);
        }
        case "shipwreck" -> {
            ids.add("shipwreck");
            // The game has a second name for a wreck that is on land. One placed in a box may be either.
            ids.add("shipwreck_beached");
        }
        case RUINED_PORTAL -> {
            ids.add(RUINED_PORTAL);
            if (nether) {
                ids.add("ruined_portal_nether");
            }
        }
        case "nether_fossils" -> ids.add("nether_fossil");
        default -> ids.add(parts[0]);
        }
        return ids;
    }

    private static Optional<String> villageKind(String[] parts) {
        return parts.length > 1 && !parts[1].equals("common") ? Optional.of(parts[1]) : Optional.empty();
    }
}
