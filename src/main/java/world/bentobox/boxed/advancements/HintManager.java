package world.bentobox.boxed.advancements;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BiFunction;
import java.util.function.LongSupplier;

import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.advancement.Advancement;
import org.bukkit.World.Environment;

import world.bentobox.bentobox.database.objects.Island;
import world.bentobox.boxed.Boxed;
import world.bentobox.boxed.areas.Area;
import world.bentobox.boxed.generators.template.Template;
import world.bentobox.boxed.reach.AreaCheck;
import world.bentobox.boxed.reach.Hints;

/**
 * Tells the players of a box what to do next: the easiest advancement their box has
 * everything for. The land of an area is looked at once, the first time someone in it asks,
 * off the main thread. A box is told the same thing until it has done it, and is then given
 * something new only once the cooldown is over, so that asking is no way to play.
 *
 * @author tastybento
 */
public class HintManager {

    /**
     * What an answer says
     */
    public enum Kind {
        /** Something the box can do now */
        HINT,
        /** The box was given a hint a short while ago and has done it */
        WAIT,
        /** Nothing is within reach of the box, but the land has more */
        STUCK,
        /** The land has nothing more to give */
        DONE,
        /** The land could not be looked at */
        UNKNOWN
    }

    /**
     * What a box is told.
     * @param kind what it says
     * @param advancement the advancement to try, or the nearest one that is out of reach
     * @param missing what that one lacks, for a box that is stuck
     * @param seconds how long until the next hint, for a box that must wait
     */
    public record Answer(Kind kind, String advancement, List<String> missing, long seconds) {
    }

    private record Given(String advancement, long time) {
    }

    /**
     * No tab is deeper than this. Guards against a tab that leads back to itself.
     */
    private static final int DEEPEST = 64;

    private final Boxed addon;
    private final LongSupplier clock;
    private final BiFunction<Area, Template, CompletableFuture<Hints>> looker;
    private final Map<String, CompletableFuture<Hints>> lands = new HashMap<>();
    private final Map<String, Given> given = new HashMap<>();
    private final Map<String, AtomicInteger> looked = new HashMap<>();

    /**
     * @param addon Boxed
     */
    public HintManager(Boxed addon) {
        this(addon, System::currentTimeMillis);
    }

    /**
     * @param addon Boxed
     * @param clock the time in milliseconds
     */
    HintManager(Boxed addon, LongSupplier clock) {
        this.addon = addon;
        this.clock = clock;
        this.looker = this::look;
    }

    /**
     * @param addon Boxed
     * @param clock the time in milliseconds
     * @param looker what looks at the land of an area
     */
    HintManager(Boxed addon, LongSupplier clock, BiFunction<Area, Template, CompletableFuture<Hints>> looker) {
        this.addon = addon;
        this.clock = clock;
        this.looker = looker;
    }

    /**
     * Forgets what is known of the land, because it has changed.
     */
    public void clear() {
        lands.clear();
        looked.clear();
    }

    /**
     * @param island a box
     * @return how much of the land of the box has been looked at, as a percentage
     */
    public int getProgress(Island island) {
        if (isReady(island)) {
            return 100;
        }
        Area area = areaOf(island);
        AtomicInteger percent = area == null ? null : looked.get(area.id());
        return percent == null ? 0 : percent.get();
    }

    /**
     * @param island a box
     * @return true if the land of the box has been looked at, so an answer comes at once
     */
    public boolean isReady(Island island) {
        Area area = areaOf(island);
        return area != null && lands.containsKey(area.id()) && lands.get(area.id()).isDone();
    }

    private Area areaOf(Island island) {
        return addon.getAreaAt(island.getCenter().getBlockZ() >> 4);
    }

    /**
     * Looks at the land of an area, if that has not been done. Call on the main thread.
     * @param area an area
     * @return what knows the next thing a box of the area can do, or null if the area has no land
     */
    public CompletableFuture<Hints> of(Area area) {
        Template normal = addon.getAreas().getTemplate(area, Environment.NORMAL);
        return normal == null ? null : lands.computeIfAbsent(area.id(), id -> looker.apply(area, normal));
    }

    /**
     * Works out what a box is told. Call on the main thread.
     * @param island a box
     * @return the answer, completed on the main thread
     */
    public CompletableFuture<Answer> ask(Island island) {
        Area area = areaOf(island);
        CompletableFuture<Hints> land = area == null ? null : of(area);
        if (land == null) {
            return CompletableFuture.completedFuture(new Answer(Kind.UNKNOWN, "", List.of(), 0));
        }
        CompletableFuture<Answer> result = new CompletableFuture<>();
        land.whenComplete((hints, error) -> Bukkit.getScheduler().runTask(addon.getPlugin(), () -> {
            if (error != null) {
                addon.logError("Could not look at the land of area " + area.id() + " for a hint: " + error);
                lands.remove(area.id());
                result.complete(new Answer(Kind.UNKNOWN, "", List.of(), 0));
            } else {
                result.complete(answer(hints, island));
            }
        }));
        return result;
    }

    private CompletableFuture<Hints> look(Area area, Template normal) {
        // Everything is read on the main thread. Only the survey of the land runs off it.
        AreaCheck check = new AreaCheck(addon, normal, addon.getAreas().getTemplate(area, Environment.NETHER),
                area.structures(), area);
        Map<String, Integer> depths = new HashMap<>();
        check.scored().forEach(id -> depths.put(id, depth(id)));
        AtomicInteger percent = new AtomicInteger();
        looked.put(area.id(), percent);
        CompletableFuture<Hints> future = new CompletableFuture<>();
        Bukkit.getScheduler().runTaskAsynchronously(addon.getPlugin(), () -> {
            try {
                future.complete(check.hints(depths, percent::set));
            } catch (RuntimeException e) {
                future.completeExceptionally(e);
            }
        });
        return future;
    }

    /**
     * @param id an advancement
     * @return how many steps it is from the start of its tab on the advancements screen
     */
    static int depth(String id) {
        NamespacedKey key = NamespacedKey.fromString(id);
        Advancement advancement = key == null ? null : Bukkit.getAdvancement(key);
        int depth = 0;
        while (advancement != null && advancement.getParent() != null && depth < DEEPEST) {
            advancement = advancement.getParent();
            depth++;
        }
        return depth;
    }

    private Answer answer(Hints hints, Island island) {
        Set<String> earned = Set.copyOf(addon.getAdvManager().getIsland(island).getAdvancements());
        int size = island.getProtectionRange();
        Optional<String> easiest = hints.easiest(size, earned);
        if (easiest.isEmpty()) {
            return hints.nearest(size, earned)
                    .map(b -> new Answer(Kind.STUCK, b.advancement(), b.missing(), 0))
                    .orElseGet(() -> new Answer(Kind.DONE, "", List.of(), 0));
        }
        Given last = given.get(island.getUniqueId());
        long now = clock.getAsLong();
        long wait = last == null ? 0 : last.time() + addon.getSettings().getHintCooldown() * 1000L - now;
        // The hint a box was given stands until it is done. A new one has to be waited for.
        if (last != null && wait > 0 && !last.advancement().equals(easiest.get())) {
            return new Answer(Kind.WAIT, "", List.of(), (wait + 999) / 1000);
        }
        if (last == null || !last.advancement().equals(easiest.get())) {
            given.put(island.getUniqueId(), new Given(easiest.get(), now));
        }
        return new Answer(Kind.HINT, easiest.get(), List.of(), 0);
    }
}
