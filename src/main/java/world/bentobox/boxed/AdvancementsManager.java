package world.bentobox.boxed;

import java.io.File;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.advancement.Advancement;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.eclipse.jdt.annotation.NonNull;
import org.eclipse.jdt.annotation.Nullable;

import world.bentobox.bentobox.api.events.island.IslandEvent;
import world.bentobox.bentobox.database.Database;
import world.bentobox.bentobox.database.objects.Island;
import world.bentobox.bentobox.managers.RanksManager;
import world.bentobox.boxed.advancements.StartBiome;
import world.bentobox.boxed.areas.UnlockNotice;
import world.bentobox.boxed.objects.IslandAdvancements;

/**
 * Manages Island advancements
 * @author tastybento
 *
 */
public class AdvancementsManager {

    private final Boxed addon;
    // Database handler for level data
    private final Database<IslandAdvancements> handler;
    // A cache of island levels.
    private final Map<String, IslandAdvancements> cache = new HashMap<>();
    private final YamlConfiguration advConfig;
    private int unknownAdvChange;
    private int unknownRecipeChange;
    private final StartBiome startBiome;

    /**
     * @param addon addon
     */
    public AdvancementsManager(Boxed addon) {
        this.addon = addon;
        this.startBiome = new StartBiome(addon);
        // Get the BentoBox database
        // Set up the database handler to store and retrieve data
        // Note that these are saved by the BentoBox database
        handler = new Database<>(addon, IslandAdvancements.class);
        // Advancement score sheet
        addon.saveResource("advancements.yml", false);
        advConfig = new YamlConfiguration();
        File advFile = new File(addon.getDataFolder(), "advancements.yml");
        if (!advFile.exists()) {
            addon.logError("advancements.yml cannot be found!");
        } else {
            try {
                advConfig.load(advFile);
                unknownAdvChange = advConfig.getInt("settings.unknown-advancement-increase", 0);
                unknownRecipeChange = advConfig.getInt("settings.unknown-recipe-increase", 0);
            } catch (IOException | InvalidConfigurationException e) {
                addon.logError("advancements.yml cannot be found! " + e.getLocalizedMessage());
            }
        }
    }

    /**
     * Get advancements for the island, loading from database if required
     * @param island - island
     * @return the island's advancement list object
     */
    @NonNull
    public IslandAdvancements getIsland(Island island) {
        return cache.computeIfAbsent(island.getUniqueId(), this::getFromDb);

    }

    @NonNull
    private IslandAdvancements getFromDb(String k) {
        if (!handler.objectExists(k)) {
            return new IslandAdvancements(k);
        }
        @Nullable
        IslandAdvancements ia = handler.loadObject(k);
        return ia == null ? new IslandAdvancements(k) : ia;
    }

    /**
     * Save the island
     * @param island - island
     * @return CompletableFuture true if saved successfully
     */
    protected CompletableFuture<Boolean> saveIsland(Island island) {
        return cache.containsKey(island.getUniqueId()) ? handler.saveObjectAsync(cache.get(island.getUniqueId())): CompletableFuture.completedFuture(true);
    }

    /**
     * Save all values in the cache
     */
    protected void save() {
        cache.values().forEach(handler::saveObjectAsync);
    }

    /**
     * Remove island from cache
     * @param island - island
     */
    protected void removeFromCache(Island island) {
        cache.remove(island.getUniqueId());
    }

    /**
     * Add advancement to island
     * @param island - island
     * @param advancement - advancement string
     * @return true if added, false if already added
     */
    public boolean addAdvancement(Island island, String advancement) {
        if (hasAdvancement(island, advancement)) {
            return false;
        }
        getIsland(island).getAdvancements().add(advancement);
        this.saveIsland(island);
        return true;
    }

    /**
     * Remove advancement from island
     * @param island - island
     * @param advancement - advancement string
     */
    public void removeAdvancement(Island island, String advancement) {
        getIsland(island).getAdvancements().remove(advancement);
        this.saveIsland(island);
    }

    /**
     * Check if island has advancement
     * @param island - island
     * @param advancement - advancement
     * @return true if island has advancement, false if not
     */
    public boolean hasAdvancement(Island island, String advancement) {
        return getIsland(island).getAdvancements().contains(advancement);
    }

    /**
     * Check and correct the island's protection size based on accumulated advancements
     * @param island - island to check
     * @return value of island size change. Negative values means the island range shrank.
     */
    public int checkIslandSize(Island island) {
        // Island is always a minimum of 1 for free.
        int shouldSize = getIsland(island).getAdvancements().stream().mapToInt(key -> getScore(island, key)).sum() + 1
                + getIsland(island).getDeeds();
        if (shouldSize < 1) {
            // Boxes can never be less than 1 in protection size
            return 0;
        }
        int diff = shouldSize - island.getProtectionRange();
        if (diff != 0) {
            this.setProtectionSize(island, shouldSize, null);
        }
        return diff;
    }

    /**
     * Add advancement to island and adjusts the island's protection size accordingly
     * @param p - player who just advanced
     * @param advancement - advancement
     * @return score for advancement. 0 if the advancement was not added.
     */
    public int addAdvancement(Player p, Advancement advancement) {
        if (!addon.inWorld(p.getWorld())) {
            // Wrong world
            return 0;
        }
        int score = getScore(advancement);
        if (score == 0) {
            return 0;
        }
        // Get the box this counts towards
        Island island = getBox(p);
        if (island != null
                && island.getRank(p.getUniqueId()) >= RanksManager.MEMBER_RANK // Only island members expand island
                && addAdvancement(island, advancement.getKey().toString())) {
            if (isStartBiome(island, advancement.getKey().toString())) {
                // The box has it, so that the team does, but it came with the box
                return 0;
            }
            int oldSize = island.getProtectionRange();
            int newSize = Math.max(1, oldSize + score);
            setProtectionSize(island, newSize, p.getUniqueId());
            return score;
        }
        return 0;

    }

    /**
     * Makes a box larger by one for a land deed, and remembers it so that the size stands
     * when it is worked out again from the advancements.
     * @param p the player who used the deed
     * @param island the box
     * @return false if the box has all its land and cannot grow
     */
    public boolean addDeed(Player p, Island island) {
        if (island.getProtectionRange() >= island.getRange()) {
            return false;
        }
        IslandAdvancements record = getIsland(island);
        record.setDeeds(record.getDeeds() + 1);
        saveIsland(island);
        setProtectionSize(island, island.getProtectionRange() + 1, p.getUniqueId());
        return true;
    }

    /**
     * Gets the box that a player's advancements count towards. A player can have a box in
     * more than one area, so this is the box they are in, if they are a member of it. If they
     * are somewhere else, it is their main box.
     * @param p player
     * @return the box, or null if the player has none
     */
    @Nullable
    public Island getBox(Player p) {
        Location loc = p.getLocation();
        Island here = loc == null ? null
                : addon.getIslands().getIslandAt(loc)
                        .filter(i -> i.getRank(p.getUniqueId()) >= RanksManager.MEMBER_RANK).orElse(null);
        return here != null ? here : addon.getIslands().getIsland(addon.getOverWorld(), p.getUniqueId());
    }

    /**
     * Sets the island protection size and fires an event for it
     * @param island - island
     * @param newSize - new size of protected area
     * @param uuid - UUID of player making the change. null if the change is system-driven.
     */
    private void setProtectionSize(@NonNull Island island, int newSize, @Nullable UUID uuid) {
        int oldSize = island.getProtectionRange();
        island.setProtectionRange(newSize);
        // Reaching the size that unlocks the next area is worth telling the team about
        new UnlockNotice(addon).sizeChanged(island, oldSize, newSize);
        // Call Protection Range Change event. Does not support canceling.
        IslandEvent.builder()
        .island(island)
        .location(island.getCenter())
        .reason(IslandEvent.Reason.RANGE_CHANGE)
        .involvedPlayer(uuid)
        .admin(true)
        .protectionRange(newSize, island.getProtectionRange())
        .build();

    }

    /**
     * @return what knows which biome advancements a box starts with
     */
    public StartBiome getStartBiome() {
        return startBiome;
    }

    /**
     * @param island a box
     * @param key the whole id of an advancement
     * @return true if the advancement is for walking into the biome this box starts in, which
     *         every player has at once and so does not make the box grow
     */
    public boolean isStartBiome(Island island, String key) {
        return !advConfig.getBoolean(StartBiome.SETTING, false) && island.getCenter() != null
                && startBiome.isFree(addon.getAreaAt(island.getCenter().getBlockZ() >> 4), key);
    }

    /**
     * Get what an advancement does for the size of a box
     * @param island the box
     * @param key advancement namespace key
     * @return score, which is 0 if the key is unknown or it is for the biome the box starts in
     */
    public int getScore(Island island, String key) {
        int score = getScore(key);
        return score != 0 && isStartBiome(island, key) ? 0 : score;
    }

    /**
     * Get the score for this advancement namespace key
     * @param key advancement namespace key
     * @return score or 0 if this key is unknown.
     */
    public int getScore(String key) {
        Advancement a = Bukkit.getAdvancement(NamespacedKey.fromString(key));
        return a == null ? 0 : getScore(a);
    }

    /**
     * Get the score for this advancement
     * @param a - advancement
     * @return score of advancement, or 0 if it cannot be worked out
     */
    public int getScore(Advancement a) {
        String adv = "advancements." + a.getKey().getKey();
        // Unknowns
        if (adv.endsWith("/root")) {
            return advConfig.getInt("settings.default-root-increase");
        }
        if (adv.contains("recipes")) {
            return this.unknownRecipeChange;
        }
        if (advConfig.getBoolean("settings.automatic-scoring")) {
            if (!a.getKey().getKey().contains("recipes") && a.getDisplay() != null) {
                // Paper 1.21.11 removed getX()/getY() from AdvancementDisplay, so we can no
                // longer compute the distance-based score. Fall back to the hard-coded value
                // from advancements.yml when present, otherwise the unknown default.
                if (advConfig.contains(adv)) {
                    return advConfig.getInt(adv, this.unknownAdvChange);
                }
                return this.unknownAdvChange;
            } else {
                return 0;
            }
        } else {
            if (advConfig.contains(adv)) {
                return advConfig.getInt(adv, this.unknownAdvChange);
            }

            return this.unknownAdvChange;
        }
    }

}
