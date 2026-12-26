package world.bentobox.boxed.advancements;

import java.io.IOException;
import java.io.File;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.stream.Collectors;

import org.bukkit.Bukkit;
import org.bukkit.Keyed;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Tag;
import org.bukkit.advancement.Advancement;
import org.bukkit.advancement.AdvancementProgress;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.damage.DamageType;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.world.LootGenerateEvent;
import org.eclipse.jdt.annotation.Nullable;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonSyntaxException;

import io.papermc.paper.event.server.ServerResourcesReloadedEvent;
import net.kyori.adventure.key.Key;
import world.bentobox.boxed.Boxed;

/**
 * Gives the server the advancements that come with Boxed, so that no data pack has to be
 * installed. They are kept in memory only: they are registered when Boxed starts and again
 * whenever the server's data is reloaded, and nothing is written to the world.
 * <p>
 * The files are in the jar under {@value AdvancementFiles#FOLDER}, in a folder for each
 * namespace. A file of the same path in Boxed's own folder takes the place of the one in
 * the jar, and other files there are added. An advancement that the server already has,
 * from a data pack for instance, is left alone.
 *
 * @author tastybento
 */
public class BuiltInAdvancements implements Listener {

    private static final String TAGS = "tags/";
    private static final String CRITERION = "boxed";
    private static final String PARENT = "parent";
    private static final String STRUCTURES = "structures";
    private static final String NAMESPACE = "bentobox";
    /**
     * Advancements that the game cannot give without a data pack, because they depend on the
     * kind of damage taken. Boxed gives them.
     */
    private static final NamespacedKey DRIPSTONE = new NamespacedKey(NAMESPACE, "caving/dripstone");
    private static final NamespacedKey IN_GRAVEL = new NamespacedKey(NAMESPACE, "caving/in_gravel");
    /**
     * Opening a chest in a bastion. The server cannot check which loot a chest holds for an
     * advancement that did not come from a data pack, so Boxed gives this one too.
     */
    private static final NamespacedKey LOOT_BASTION = new NamespacedKey(NAMESPACE, "nether_structures/loot_bastion");
    private static final String BASTION_LOOT = "chests/bastion_";

    private final Boxed addon;
    /**
     * The criteria of Boxed's advancements that ask for the player to be in a structure, by
     * the structure's name
     */
    private final Map<String, List<StructureCriterion>> structureCriteria = new HashMap<>();

    /**
     * A criterion that asks for the player to be in a structure.
     * @param advancement the advancement
     * @param criterion name of the criterion
     */
    record StructureCriterion(NamespacedKey advancement, String criterion) {
    }

    /**
     * @param addon Boxed
     */
    public BuiltInAdvancements(Boxed addon) {
        this.addon = addon;
    }

    /**
     * Lists the advancements that come with Boxed, with any the admin has added.
     * @param addon Boxed
     * @return each advancement's id, and true if it is the first of its tab
     */
    public static Map<String, Boolean> list(Boxed addon) {
        Map<String, Boolean> ids = new HashMap<>();
        try {
            AdvancementFiles.read(addon.getFile(), addon.getDataFolder()).forEach((path, text) -> {
                String[] parts = path.substring(0, path.length() - ".json".length()).split("/", 2);
                if (!path.startsWith(TAGS) && parts.length == 2) {
                    // The first of a tab is the one that follows on from nothing
                    ids.put(parts[0] + ":" + parts[1], !text.contains("\"parent\""));
                }
            });
            // The ones the admin has taken out are not there to be earned. The first of a tab
            // stays, as it does when they are registered.
            removed(addon).forEach(id -> ids.remove(id, Boolean.FALSE));
        } catch (IOException | RuntimeException e) {
            addon.logWarning("Could not read the advancements that come with Boxed: " + e.getMessage());
        }
        return ids;
    }

    /**
     * Registers every advancement the server does not have yet.
     * @return how many were registered
     */
    public int register() {
        Map<String, String> files;
        try {
            files = AdvancementFiles.read(addon.getFile(), addon.getDataFolder());
        } catch (IOException e) {
            addon.logError("Could not read the advancements that come with Boxed: " + e.getMessage());
            return 0;
        }
        AdvancementTags tags = new AdvancementTags(BuiltInAdvancements::gameTag, addon::logWarning);
        Map<NamespacedKey, String> found = new HashMap<>();
        files.forEach((path, text) -> {
            String[] parts = path.substring(0, path.length() - ".json".length()).split("/", 2);
            if (path.startsWith(TAGS) && parts[1].contains("/")) {
                String[] tag = parts[1].split("/", 2);
                tags.add(tag[0], tag[1], text);
            } else if (parts.length == 2) {
                NamespacedKey key = NamespacedKey.fromString(parts[0] + ":" + parts[1]);
                if (key == null) {
                    addon.logWarning("Advancement file " + path + " has a name the game cannot use");
                } else {
                    found.put(key, text);
                }
            }
        });
        Map<NamespacedKey, String> kept = remove(found, removed(addon), addon::logWarning);
        structureCriteria.clear();
        structureCriteria.putAll(findStructureCriteria(kept));
        return register(prepare(kept, tags, addon::logWarning));
    }

    /**
     * Finds the criteria that ask for the player to be in a structure. The game cannot tell
     * that a player is in a structure that was placed in a box, so Boxed grants these.
     * @param advancements the text of each advancement
     * @return the criteria, by the name of the structure without its namespace
     */
    static Map<String, List<StructureCriterion>> findStructureCriteria(Map<NamespacedKey, String> advancements) {
        Map<String, List<StructureCriterion>> found = new HashMap<>();
        advancements.forEach((key, text) -> {
            if (!text.contains(STRUCTURES)) {
                return;
            }
            try {
                JsonObject criteria = JsonParser.parseString(text).getAsJsonObject().getAsJsonObject("criteria");
                criteria.asMap().forEach((name, criterion) -> structuresIn(criterion).forEach(id -> found
                        .computeIfAbsent(id, k -> new ArrayList<>()).add(new StructureCriterion(key, name))));
            } catch (JsonSyntaxException | IllegalStateException | ClassCastException | NullPointerException _) {
                // Reported when the advancement is made ready
            }
        });
        return found;
    }

    private static Set<String> structuresIn(JsonElement element) {
        Set<String> ids = new HashSet<>();
        if (element.isJsonArray()) {
            element.getAsJsonArray().forEach(e -> ids.addAll(structuresIn(e)));
        } else if (element.isJsonObject()) {
            element.getAsJsonObject().asMap().forEach((key, value) -> {
                if (key.equals(STRUCTURES)) {
                    (value.isJsonArray() ? value.getAsJsonArray().asList() : List.of(value)).stream()
                            .filter(JsonElement::isJsonPrimitive)
                            .forEach(v -> ids.add(v.getAsString().replaceFirst("^minecraft:", "")));
                } else {
                    ids.addAll(structuresIn(value));
                }
            });
        }
        return ids;
    }

    /**
     * Grants the criteria of Boxed's advancements that ask for the player to be in a structure.
     * @param player the player, who is in a structure that was placed in their box
     * @param structure the name advancements use for the structure, for example village_plains
     */
    public void awardStructure(Player player, String structure) {
        for (StructureCriterion c : structureCriteria.getOrDefault(structure, List.of())) {
            Advancement advancement = Bukkit.getAdvancement(c.advancement());
            if (advancement != null) {
                AdvancementProgress progress = player.getAdvancementProgress(advancement);
                if (!progress.isDone()) {
                    progress.awardCriteria(c.criterion());
                }
            }
        }
    }

    /**
     * Reads the advancements that the admin does not want, from the removed list in
     * advancements.yml.
     * @param addon Boxed
     * @return their ids
     */
    public static Set<String> removed(Boxed addon) {
        List<String> list = YamlConfiguration.loadConfiguration(new File(addon.getDataFolder(), "advancements.yml"))
                .getStringList("removed");
        Set<String> ids = new HashSet<>();
        // An id without a namespace is one of the game's, as elsewhere in the file
        list.forEach(id -> ids.add(id.contains(":") ? id : "minecraft:" + id));
        return ids;
    }

    /**
     * Takes out the advancements that are not wanted. One that followed on from an
     * advancement that has gone follows on from the one before it instead, so a tab does not
     * break apart. The first advancement of a tab can only be taken out with everything else
     * in the tab, which removes the tab, because everything in the tab hangs from it.
     * @param found the text of each advancement
     * @param removed ids of the advancements to take out
     * @param warn told about any that cannot be taken out
     * @return the advancements that are left
     */
    static Map<NamespacedKey, String> remove(Map<NamespacedKey, String> found, Set<String> removed,
            Consumer<String> warn) {
        if (removed.isEmpty()) {
            return found;
        }
        Map<String, String> parents = new HashMap<>();
        Set<String> gone = new HashSet<>();
        found.forEach((key, text) -> {
            String parent = parentOf(text);
            if (parent != null) {
                parents.put(key.toString(), parent);
            }
            if (removed.contains(key.toString())) {
                gone.add(key.toString());
            }
        });
        keepFirstOfTabs(found.keySet(), parents, gone, warn);
        Map<NamespacedKey, String> kept = new HashMap<>();
        found.forEach((key, text) -> {
            if (!gone.contains(key.toString())) {
                String parent = parents.get(key.toString());
                String ancestor = parent;
                while (ancestor != null && gone.contains(ancestor)) {
                    ancestor = parents.get(ancestor);
                }
                kept.put(key, parent == null || parent.equals(ancestor) ? text : withParent(text, ancestor));
            }
        });
        return kept;
    }

    /**
     * The first advancement of a tab stays if anything in the tab does.
     */
    private static void keepFirstOfTabs(Set<NamespacedKey> all, Map<String, String> parents, Set<String> gone,
            Consumer<String> warn) {
        for (NamespacedKey key : all) {
            String id = key.toString();
            String top = id;
            while (parents.containsKey(top)) {
                top = parents.get(top);
            }
            if (!gone.contains(id) && !top.equals(id) && gone.remove(top)) {
                warn.accept("Advancement " + top + " is the first of its tab and cannot be removed while " + id
                        + " is still in the tab");
            }
        }
    }

    private static String parentOf(String json) {
        try {
            JsonElement parent = JsonParser.parseString(json).getAsJsonObject().get(PARENT);
            return parent == null ? null : parent.getAsString();
        } catch (JsonSyntaxException | IllegalStateException _) {
            // Reported when the advancement is made ready
            return null;
        }
    }

    private static String withParent(String json, String parent) {
        JsonObject object = JsonParser.parseString(json).getAsJsonObject();
        object.addProperty(PARENT, parent);
        return object.toString();
    }

    /**
     * Makes the advancements ready for the server: lists are written out in full, and they
     * are put in order, so that each comes after the one it follows on from.
     * @param found the text of each advancement
     * @param tags Boxed's lists
     * @param warn told about any that cannot be read
     * @return the advancements, parents first
     */
    static Map<NamespacedKey, String> prepare(Map<NamespacedKey, String> found, AdvancementTags tags,
            Consumer<String> warn) {
        Map<NamespacedKey, String> ready = new HashMap<>();
        Map<NamespacedKey, NamespacedKey> parents = new HashMap<>();
        found.forEach((key, text) -> {
            try {
                String json = tags.apply(text);
                JsonElement parent = JsonParser.parseString(json).getAsJsonObject().get(PARENT);
                ready.put(key, json);
                if (parent != null) {
                    parents.put(key, NamespacedKey.fromString(parent.getAsString()));
                }
            } catch (JsonSyntaxException | IllegalStateException e) {
                warn.accept("Advancement " + key + " cannot be read: " + e.getMessage());
            }
        });
        Map<NamespacedKey, String> ordered = new LinkedHashMap<>();
        ready.keySet().stream()
                .sorted(Comparator.<NamespacedKey>comparingInt(k -> depth(k, parents)).thenComparing(NamespacedKey::toString))
                .forEach(k -> ordered.put(k, ready.get(k)));
        return ordered;
    }

    private static int depth(NamespacedKey key, Map<NamespacedKey, NamespacedKey> parents) {
        int depth = 0;
        NamespacedKey at = parents.get(key);
        // The limit is for advancements that name each other as parents
        while (at != null && depth < 100) {
            depth++;
            at = parents.get(at);
        }
        return depth;
    }

    private int register(Map<NamespacedKey, String> ordered) {
        Map<Key, String> wanted = new LinkedHashMap<>();
        ordered.forEach((key, json) -> {
            if (Bukkit.getAdvancement(key) == null) {
                wanted.put(key, json);
            }
        });
        if (wanted.isEmpty()) {
            return 0;
        }
        try {
            // false: they are not written into the world as a data pack
            return Bukkit.getUnsafe().loadAdvancements(wanted, false).size();
        } catch (RuntimeException e) {
            addon.logWarning("Some of Boxed's advancements could not be registered together (" + e.getMessage()
                    + "). Trying them one at a time.");
        }
        // One that is wrong must not stop the rest
        List<String> failed = new ArrayList<>();
        int count = 0;
        for (Map.Entry<Key, String> en : wanted.entrySet()) {
            try {
                count += Bukkit.getUnsafe().loadAdvancements(Map.of(en.getKey(), en.getValue()), false).size();
            } catch (RuntimeException _) {
                failed.add(en.getKey().asString());
            }
        }
        if (!failed.isEmpty()) {
            addon.logError("These advancements could not be registered: " + String.join(", ", failed));
        }
        return count;
    }

    /**
     * Looks up one of the game's tags.
     * @param kind item, block or entity_type
     * @param id the tag's id, for example minecraft:raiders
     * @return the ids in the tag, or null if there is no such tag
     */
    @Nullable
    private static Set<String> gameTag(String kind, String id) {
        NamespacedKey key = NamespacedKey.fromString(id);
        if (key == null) {
            return null;
        }
        Tag<? extends Keyed> tag = switch (kind) {
        case "item" -> Bukkit.getTag(Tag.REGISTRY_ITEMS, key, Material.class);
        case "block" -> Bukkit.getTag(Tag.REGISTRY_BLOCKS, key, Material.class);
        case "entity_type" -> Bukkit.getTag(Tag.REGISTRY_ENTITY_TYPES, key, EntityType.class);
        default -> null;
        };
        return tag == null ? null
                : tag.getValues().stream().map(v -> v.getKey().toString()).sorted().collect(Collectors.toCollection(java.util.LinkedHashSet::new));
    }

    /**
     * A reload of the server's data throws away everything that did not come from a data pack.
     */
    @EventHandler
    public void onReload(ServerResourcesReloadedEvent e) {
        int count = register();
        if (count > 0) {
            addon.log("The server's data was reloaded. Registered " + count + " advancements again.");
        }
    }

    /**
     * Gives the advancements that depend on the kind of damage taken: being hurt by a
     * stalagmite, and being smothered in gravel.
     */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent e) {
        if (!(e.getEntity() instanceof Player player) || !addon.inWorld(player.getWorld())) {
            return;
        }
        DamageType type = e.getDamageSource().getDamageType();
        if (type == DamageType.STALAGMITE) {
            award(player, DRIPSTONE);
        } else if (type == DamageType.IN_WALL && player.getEyeLocation().getBlock().getType() == Material.GRAVEL) {
            award(player, IN_GRAVEL);
        }
    }

    /**
     * Gives the advancement for opening a bastion's chest for the first time.
     */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onLoot(LootGenerateEvent e) {
        if (e.getEntity() instanceof Player player && addon.inWorld(player.getWorld())
                && e.getLootTable().getKey().getKey().startsWith(BASTION_LOOT)) {
            award(player, LOOT_BASTION);
        }
    }

    private static void award(Player player, NamespacedKey key) {
        Advancement advancement = Bukkit.getAdvancement(key);
        if (advancement != null) {
            AdvancementProgress progress = player.getAdvancementProgress(advancement);
            if (!progress.isDone()) {
                progress.awardCriteria(CRITERION);
            }
        }
    }
}
