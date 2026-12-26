package world.bentobox.boxed.advancements;

import java.io.File;
import java.io.IOException;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BiFunction;
import java.util.function.LongSupplier;

import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.advancement.Advancement;
import org.bukkit.World.Environment;

import world.bentobox.bentobox.database.Database;
import world.bentobox.bentobox.database.objects.Island;
import world.bentobox.boxed.Boxed;
import world.bentobox.boxed.areas.Area;
import world.bentobox.boxed.areas.BoxStart;
import world.bentobox.boxed.generators.template.Template;
import world.bentobox.boxed.reach.AreaCheck;
import world.bentobox.boxed.objects.LandRecord;
import world.bentobox.boxed.reach.Hints;
import world.bentobox.boxed.reach.LandSurvey;

/**
 * Tells the players of a box what to do next: the easiest advancement their box has
 * everything for. The land of an area is looked at once, when a box is made in it or
 * someone in it asks, off the main thread, and what was found is kept in the database for
 * as long as the land stays the same. A box is told the same thing until it has done it, and is then given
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
    private static final byte[] NOTHING = new byte[0];

    private final Boxed addon;
    private final LongSupplier clock;
    private final BiFunction<Area, Template, CompletableFuture<Hints>> looker;
    private final Map<String, CompletableFuture<Hints>> lands = new HashMap<>();
    private final Map<String, Given> given = new HashMap<>();
    private final Map<String, AtomicInteger> looked = new HashMap<>();
    private final ExecutorService worker = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "Boxed land survey");
        thread.setDaemon(true);
        thread.setPriority(Thread.MIN_PRIORITY);
        return thread;
    });
    private Database<LandRecord> store;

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

    /**
     * Has the land of a box looked at, if that has not been done, so that the answer is
     * there when a player asks. Call on the main thread.
     * @param island a box
     */
    public void prepare(Island island) {
        Area area = areaOf(island);
        if (area != null) {
            of(area);
        }
    }

    /**
     * Stops looking at land. Call when the addon is disabled.
     */
    public void shutdown() {
        worker.shutdownNow();
    }

    private CompletableFuture<Hints> look(Area area, Template normal) {
        // Everything is read on the main thread. Only the survey of the land runs off it.
        boolean hasNether = addon.getAreas().getTemplate(area, Environment.NETHER) != null;
        AreaCheck check = new AreaCheck(addon, normal, addon.getAreas().getTemplate(area, Environment.NETHER),
                area.structures(), area);
        Map<String, Integer> depths = new HashMap<>();
        check.scored().forEach(id -> depths.put(id, depth(id)));
        AtomicInteger percent = new AtomicInteger();
        looked.put(area.id(), percent);
        File normalFile = addon.getTemplateFile(area, Environment.NORMAL);
        File netherFile = hasNether ? addon.getTemplateFile(area, Environment.NETHER) : null;
        BoxStart start = addon.getAreas().getStart(area.id());
        String stamp = stamp(normalFile) + ";" + (netherFile == null ? "" : stamp(netherFile)) + ";"
                + normal.getSize() + ";" + (start == null ? "" : start.dx() + "," + start.dz());
        byte[] kept = kept(area.id(), stamp);
        CompletableFuture<Hints> future = new CompletableFuture<>();
        // One area at a time, on a thread that gives way to everything else
        worker.execute(() -> {
            try {
                LandSurvey land = unpack(kept);
                if (land == null) {
                    land = survey(check, normalFile, netherFile, percent);
                    byte[] packed = land.toBytes();
                    Bukkit.getScheduler().runTask(addon.getPlugin(), () -> keep(area.id(), stamp, packed));
                }
                future.complete(check.hints(depths, land));
            } catch (IOException | RuntimeException e) {
                future.completeExceptionally(e);
            }
        });
        return future;
    }

    /**
     * The land is the same for as long as its files are.
     */
    private static String stamp(File file) {
        return file.length() + "@" + file.lastModified();
    }

    /**
     * Reads the land through files of its own. The game's own would lose the chunks it
     * keeps ready for making boxes.
     */
    private LandSurvey survey(AreaCheck check, File normalFile, File netherFile, AtomicInteger percent)
            throws IOException {
        try (Template normal = addon.readTemplate(normalFile);
                Template nether = netherFile == null ? null : addon.readTemplate(netherFile)) {
            return check.survey(normal, nether, percent::set);
        }
    }

    private static LandSurvey unpack(byte[] kept) {
        try {
            return kept.length == 0 ? null : LandSurvey.fromBytes(kept);
        } catch (IOException _) {
            // It is looked at again
            return null;
        }
    }

    private Database<LandRecord> store() {
        if (store == null) {
            store = new Database<>(addon, LandRecord.class);
        }
        return store;
    }

    /**
     * @return the land of an area as it was kept, or nothing if it was not or is another land now
     */
    private byte[] kept(String id, String stamp) {
        try {
            LandRecord rec = store().objectExists(id) ? store().loadObject(id) : null;
            return rec == null || !stamp.equals(rec.getStamp()) ? NOTHING : Base64.getDecoder().decode(rec.getLand());
        } catch (RuntimeException e) {
            addon.logWarning("Could not read what was kept of the land of area " + id + ": " + e);
            return NOTHING;
        }
    }

    private void keep(String id, String stamp, byte[] packed) {
        LandRecord rec = new LandRecord(id);
        rec.setStamp(stamp);
        rec.setLand(Base64.getEncoder().encodeToString(packed));
        store().saveObjectAsync(rec);
        addon.log("Looked at the land of area " + id + " for hints (" + (packed.length + 1023) / 1024 + " KB kept).");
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

    /**
     * Says whether a box can do nothing as it is. Asks nothing of the land that is not
     * known already, and gives no hint. Call on the main thread.
     * @param island a box
     * @return what the box is nearest to, or empty if it is not stuck or its land has not been looked at
     */
    public Optional<Hints.Stuck> stuck(Island island) {
        if (!isReady(island)) {
            return Optional.empty();
        }
        Hints hints = lands.get(areaOf(island).id()).getNow(null);
        return hints == null ? Optional.empty()
                : hints.stuck(island.getProtectionRange(),
                        Set.copyOf(addon.getAdvManager().getIsland(island).getAdvancements()));
    }

    /**
     * @param island a box whose land has been looked at
     * @return what knows the land of the box, or null if it has not been looked at
     */
    public Hints landOf(Island island) {
        return isReady(island) ? lands.get(areaOf(island).id()).getNow(null) : null;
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
