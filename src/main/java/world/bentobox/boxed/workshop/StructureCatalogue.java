package world.bentobox.boxed.workshop;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import org.bukkit.World.Environment;
import org.bukkit.configuration.ConfigurationSection;

import world.bentobox.boxed.reach.LandSurvey;
import world.bentobox.boxed.reach.LandSurvey.Kind;
import world.bentobox.boxed.reach.Requirements;

/**
 * What can be placed automatically and where each thing belongs, from structure-places.yml.
 *
 * @author tastybento
 */
public class StructureCatalogue {

    /**
     * What a structure does for the growth of a box
     */
    public enum Importance {
        /** Some advancement cannot be earned without it */
        ESSENTIAL,
        /** It is one way to earn some advancement, or brings a mob that one needs */
        OPTIONAL,
        /** No advancement asks for it */
        NONE
    }

    /**
     * One structure.
     * @param id the game's name for it, or boxed/name for one of Boxed's own
     * @param group the name it is offered under
     * @param env the dimension it belongs in
     * @param biomes the biomes it can stand in. Empty means anywhere.
     * @param reach about how far it spreads from its middle
     * @param underground true if it is built under the ground
     * @param depth height its biome is looked for at, if it is underground
     * @param piece true if it is one of Boxed's own single pieces
     */
    public record Entry(String id, String group, Environment env, Set<String> biomes, int reach,
            boolean underground, int depth, boolean piece) {

        /**
         * @param surface the biome on top of the land at a place
         * @param deep the biome under the ground there
         * @return true if the structure belongs there
         */
        public boolean fits(String surface, String deep) {
            return biomes.isEmpty() || biomes.contains(underground ? deep : surface);
        }

        /**
         * @return true if the structure is only built in water: it is on top of the land
         *         and every biome it belongs in is sea or river
         */
        public boolean inWater() {
            return !underground && !biomes.isEmpty()
                    && biomes.stream().allMatch(b -> b.contains("ocean") || b.contains("river"));
        }
    }

    private final Map<String, List<Entry>> groups = new LinkedHashMap<>();
    /**
     * Land with a structure that no rule names, to tell a rule that takes any structure
     */
    private static final LandSurvey ANY_OTHER = new LandSurvey(1);
    static {
        ANY_OTHER.add(Kind.STRUCTURE, "no_such/structure", 1, 1);
        ANY_OTHER.add(Kind.NETHER_STRUCTURE, "no_such/structure", 1, 1);
    }

    /**
     * @param config the structures section of structure-places.yml
     */
    public StructureCatalogue(ConfigurationSection config) {
        ConfigurationSection s = config.getConfigurationSection("structures");
        if (s == null) {
            return;
        }
        for (String id : s.getKeys(false)) {
            ConfigurationSection e = s.getConfigurationSection(id);
            if (e == null) {
                continue;
            }
            Environment env = switch (e.getString("world", "overworld").toLowerCase(Locale.ENGLISH)) {
            case "nether" -> Environment.NETHER;
            case "end" -> Environment.THE_END;
            default -> Environment.NORMAL;
            };
            Entry entry = new Entry(id, e.getString("group", id), env, Set.copyOf(e.getStringList("biomes")),
                    Math.max(1, e.getInt("reach", 16)), e.contains("depth"), e.getInt("depth", 0),
                    e.getBoolean("piece", false));
            groups.computeIfAbsent(entry.group(), k -> new ArrayList<>()).add(entry);
        }
    }

    /**
     * @return the names things are offered under, in the order of the file
     */
    public List<String> getGroups() {
        return List.copyOf(groups.keySet());
    }

    /**
     * @param group a name from {@link #getGroups()}
     * @return the structures of that group, or an empty list
     */
    public List<Entry> getEntries(String group) {
        return groups.getOrDefault(group.toLowerCase(Locale.ENGLISH), List.of());
    }

    /**
     * @param id a structure's own name
     * @return the group it is offered under, or null if it is not in the catalogue
     */
    public String groupOf(String id) {
        return groups.entrySet().stream().filter(g -> g.getValue().stream().anyMatch(e -> e.id().equals(id)))
                .map(Map.Entry::getKey).findFirst().orElse(null);
    }

    /**
     * Works out what a group does for the growth of a box, from the rules about what each
     * advancement needs.
     * @param group a name from {@link #getGroups()}
     * @param requirements the rules
     * @return how much it matters, and how many advancements it helps with
     */
    public Rating rate(String group, Requirements requirements) {
        LandSurvey land = landWithOnly(group);
        requirements.applyTo(land);
        int essential = 0;
        int optional = 0;
        for (String advancement : requirements.getAdvancements()) {
            Importance best = rate(requirements.getNeeds(advancement), land);
            if (best == Importance.ESSENTIAL) {
                essential++;
            } else if (best == Importance.OPTIONAL) {
                optional++;
            }
        }
        Importance importance = Importance.NONE;
        if (essential > 0) {
            importance = Importance.ESSENTIAL;
        } else if (optional > 0) {
            importance = Importance.OPTIONAL;
        }
        return new Rating(importance, essential, optional);
    }

    /**
     * @return land that has nothing but a group's structures
     */
    private LandSurvey landWithOnly(String group) {
        LandSurvey land = new LandSurvey(1);
        for (Entry e : getEntries(group)) {
            Kind kind = e.env() == Environment.NETHER ? Kind.NETHER_STRUCTURE : Kind.STRUCTURE;
            for (String name : e.piece() ? List.of(e.id()) : LandSurvey.piecesOf(e.id())) {
                land.add(kind, name, 1, 1);
            }
        }
        return land;
    }

    /**
     * @return what land that has only the structures does for an advancement. Nothing, if
     *         the advancement can never be earned.
     */
    private static Importance rate(List<Requirements.Need> needs, LandSurvey land) {
        if (needs.stream().flatMap(n -> n.alternatives().stream()).anyMatch(a -> a.type() == Requirements.Type.NEVER)) {
            return Importance.NONE;
        }
        Importance best = Importance.NONE;
        for (Requirements.Need need : needs) {
            best = stronger(best, rate(need, land));
        }
        return best;
    }

    private static Importance stronger(Importance a, Importance b) {
        return a.ordinal() <= b.ordinal() ? a : b;
    }

    /**
     * @return what land that has only the structures does for one need
     */
    private static Importance rate(Requirements.Need need, LandSurvey land) {
        int met = 0;
        boolean onlyThese = false;
        for (Requirements.Alternative a : need.alternatives()) {
            if (a.type() == Requirements.Type.RESOURCE && land.count(a.kind(), a.names(), 1) > 0) {
                met++;
                // Asking for any structure at all is not asking for this one
                onlyThese |= (a.kind() == Kind.STRUCTURE || a.kind() == Kind.NETHER_STRUCTURE)
                        && ANY_OTHER.count(a.kind(), a.names(), 1) == 0;
            }
        }
        if (met == 0) {
            return Importance.NONE;
        }
        // Every way of meeting the need is one of these structures, so there is no other way
        return onlyThese && met == need.alternatives().size() ? Importance.ESSENTIAL : Importance.OPTIONAL;
    }

    /**
     * What a group does for the growth of a box.
     * @param importance how much it matters
     * @param essential how many advancements cannot be earned without it
     * @param optional how many more it is one way to earn
     */
    public record Rating(Importance importance, int essential, int optional) {
    }
}
