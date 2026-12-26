package world.bentobox.boxed.advancements;

import java.io.IOException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import org.bukkit.World.Environment;
import org.bukkit.block.Biome;
import org.eclipse.jdt.annotation.Nullable;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;

import world.bentobox.boxed.Boxed;
import world.bentobox.boxed.areas.Area;
import world.bentobox.boxed.areas.BoxStart;
import world.bentobox.boxed.generators.template.Template;
import world.bentobox.boxed.generators.template.TemplateChunk;

/**
 * Knows which advancements a new box is given for nothing: the ones for walking into a
 * biome, when it is the biome the box starts in. A player gets such an advancement the
 * moment they arrive, so it does not make the box grow.
 *
 * @author tastybento
 */
public class StartBiome {

    /**
     * The setting in advancements.yml that makes the starting biome score like any other
     */
    public static final String SETTING = "settings.score-start-biome";
    private static final String LOCATION = "minecraft:location";
    private static final String MINECRAFT = "minecraft:";

    private final Boxed addon;
    private Map<String, Set<String>> entries;
    private final Map<String, Optional<String>> biomes = new ConcurrentHashMap<>();

    /**
     * @param addon Boxed
     */
    public StartBiome(Boxed addon) {
        this.addon = addon;
    }

    /**
     * @param area the area a box is in
     * @param advancement the whole id of an advancement, for example bentobox:exploration/desert
     * @return true if a box of this area has the advancement from the start, because all it
     *         asks is to be in the biome the box starts in
     */
    public boolean isFree(Area area, String advancement) {
        if (entries == null) {
            entries = read(addon);
        }
        Set<String> wanted = entries.get(advancement);
        if (wanted == null) {
            return false;
        }
        return biomes.computeIfAbsent(area.id(), k -> startOf(area)).filter(wanted::contains).isPresent();
    }

    private Optional<String> startOf(Area area) {
        Template template = addon.getAreas().getTemplate(area, Environment.NORMAL);
        if (template == null) {
            return Optional.empty();
        }
        BoxStart start = addon.getAreas().getStart(area.id());
        return Optional.ofNullable(start == null ? of(template, 0, 0) : of(template, start.dx(), start.dz()));
    }

    /**
     * Forgets the biomes boxes start in. Call when the land of an area changes.
     */
    public void clear() {
        biomes.clear();
    }

    /**
     * @param addon Boxed
     * @return the biomes that earn each advancement that is for walking into a biome, by the
     *         advancement's whole id
     */
    public static Map<String, Set<String>> read(Boxed addon) {
        try {
            return entries(AdvancementFiles.read(addon.getFile(), addon.getDataFolder()));
        } catch (IOException | RuntimeException e) {
            addon.logWarning("Could not read which advancements are for walking into a biome: " + e.getMessage());
            return Map.of();
        }
    }

    /**
     * Reads the biome on the ground where a box starts.
     * @param template the overworld land
     * @param dx blocks east of the middle of the land that a box starts
     * @param dz blocks south of the middle
     * @return the name of the biome without its namespace, or null if it cannot be read
     */
    @Nullable
    public static String of(Template template, int dx, int dz) {
        TemplateChunk chunk = template.getChunk(dx >> 4, dz >> 4);
        Integer ground = chunk == null ? null : chunk.getGroundLevel(dx & 15, dz & 15);
        Biome biome = template.getBiome(dx >> 4, dz >> 4, dx & 15, ground == null ? 64 : ground + 1, dz & 15);
        return biome == null ? null : biome.getKey().getKey();
    }

    /**
     * Finds the advancements that are earned by being in one biome and nothing else: every
     * way of earning it is a place with only a biome named, and one of them is enough.
     * @param files advancement files by path, as {@link AdvancementFiles#read} gives them
     * @return the biomes that earn each such advancement, by the advancement's whole id
     */
    public static Map<String, Set<String>> entries(Map<String, String> files) {
        Map<String, Set<String>> result = new HashMap<>();
        files.forEach((path, text) -> {
            String[] parts = path.substring(0, Math.max(0, path.length() - ".json".length())).split("/", 2);
            if (parts.length != 2 || path.startsWith("tags/")) {
                return;
            }
            try {
                Set<String> biomes = biomesOf(JsonParser.parseString(text).getAsJsonObject());
                if (!biomes.isEmpty()) {
                    result.put(parts[0] + ":" + parts[1], biomes);
                }
            } catch (JsonParseException | IllegalStateException | ClassCastException _) {
                // Not an advancement this can read, so not one of these
            }
        });
        return result;
    }

    private static Set<String> biomesOf(JsonObject advancement) {
        JsonObject criteria = advancement.getAsJsonObject("criteria");
        if (criteria == null || criteria.isEmpty() || !anyOneIsEnough(advancement, criteria.size())) {
            return Set.of();
        }
        Set<String> biomes = new HashSet<>();
        for (String name : criteria.keySet()) {
            JsonElement named = biome(criteria.getAsJsonObject(name));
            if (named == null || !addNames(named, biomes)) {
                return Set.of();
            }
        }
        return biomes;
    }

    /**
     * @return true if there is one way to earn the advancement, or any one of the ways listed
     *         is enough
     */
    private static boolean anyOneIsEnough(JsonObject advancement, int ways) {
        if (ways == 1) {
            return true;
        }
        JsonArray requirements = advancement.getAsJsonArray("requirements");
        return requirements != null && requirements.size() == 1 && requirements.get(0).getAsJsonArray().size() == ways;
    }

    /**
     * Adds the biomes named, without their namespace.
     * @return false if one of them is a tag, which cannot be read here
     */
    private static boolean addNames(JsonElement named, Set<String> biomes) {
        for (JsonElement b : named.isJsonArray() ? named.getAsJsonArray() : wrap(named)) {
            String id = b.getAsString();
            if (id.startsWith("#")) {
                return false;
            }
            biomes.add(id.startsWith(MINECRAFT) ? id.substring(MINECRAFT.length()) : id);
        }
        return true;
    }

    private static JsonArray wrap(JsonElement e) {
        JsonArray array = new JsonArray();
        array.add(e);
        return array;
    }

    /**
     * @return the biomes a criterion names, if it asks for nothing but being in them
     */
    @Nullable
    private static JsonElement biome(JsonObject criterion) {
        if (!criterion.has("trigger") || !LOCATION.equals(criterion.get("trigger").getAsString())) {
            return null;
        }
        JsonObject conditions = criterion.getAsJsonObject("conditions");
        JsonElement player = conditions == null || conditions.size() != 1 ? null : conditions.get("player");
        if (player == null || !player.isJsonObject()) {
            return null;
        }
        JsonObject predicate = player.getAsJsonObject().getAsJsonObject("predicate");
        JsonElement place = predicate == null || predicate.size() != 1 ? null : predicate.get(LOCATION);
        if (place == null || !place.isJsonObject() || place.getAsJsonObject().size() != 1) {
            return null;
        }
        return place.getAsJsonObject().get("biomes");
    }
}
