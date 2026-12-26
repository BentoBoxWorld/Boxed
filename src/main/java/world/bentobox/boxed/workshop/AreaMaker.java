package world.bentobox.boxed.workshop;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.function.IntConsumer;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.World.Environment;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.eclipse.jdt.annotation.Nullable;

import world.bentobox.bentobox.managers.BlueprintsManager;
import world.bentobox.bentobox.blueprints.dataobjects.BlueprintBundle;
import world.bentobox.boxed.areas.BoxHeight;
import world.bentobox.bentobox.blueprints.Blueprint;
import world.bentobox.boxed.areas.BoxStart;
import world.bentobox.boxed.Boxed;
import world.bentobox.boxed.areas.Area;
import world.bentobox.boxed.areas.AreaManager;
import world.bentobox.boxed.areas.AreaPacks;
import world.bentobox.boxed.commands.AdminAreasCommand;
import world.bentobox.boxed.generators.biomes.BiomePatch;
import world.bentobox.boxed.generators.template.Template;
import world.bentobox.boxed.generators.template.TemplateBuilder;
import world.bentobox.boxed.reach.AreaCheck;
import world.bentobox.boxed.reach.CheckDigest;

/**
 * Turns the workshop into an area that players can use straight away. It is done in two
 * parts so that the admin can see what they are about to make: {@link #prepare} copies the
 * land and works out how far a box can grow in it, and {@link #finish} makes the area.
 *
 * @author tastybento
 */
public class AreaMaker {

    /**
     * Why an area cannot be made
     */
    public enum Problem {
        NO_WORKSHOP, BUSY, NO_CENTRE, INVALID_NAME, HAS_BOXES
    }

    /**
     * Land that has been copied and checked and is ready to become an area.
     * @param name name of the area
     * @param files the template file of each dimension
     * @param summary how far a box can grow in the land, in a sentence
     * @param workshop the workshop the land was copied from
     * @param centre block x and z of the middle of the overworld land
     * @param netherCentre block x and z of the middle of the Nether land
     * @param endCentre block x and z of the middle of the End land
     * @param digest the result of the check in numbers, or null if the land could not be checked
     */
    public record Prepared(String name, Map<Environment, File> files, String summary, Workshop workshop,
            Centre centre, Centre netherCentre, Centre endCentre, @Nullable CheckDigest digest) {

        /**
         * Land with the End in the middle of its world and no numbers.
         * @param name name of the area
         * @param files the template file of each dimension
         * @param summary how far a box can grow in the land, in a sentence
         * @param workshop the workshop the land was copied from
         * @param centre block x and z of the middle of the overworld land
         * @param netherCentre block x and z of the middle of the Nether land
         */
        public Prepared(String name, Map<Environment, File> files, String summary, Workshop workshop, Centre centre,
                Centre netherCentre) {
            this(name, files, summary, workshop, centre, netherCentre, new Centre(0, 0), null);
        }
    }

    /**
     * What a check of the workshop's land found.
     * @param outcome the check
     * @param report the file the full report was written to, or null if it could not be written
     */
    public record Checked(AreaCheck.Outcome outcome, @Nullable File report) {
    }

    /**
     * The middle of the land in one dimension.
     * @param x block x
     * @param z block z
     */
    public record Centre(int x, int z) {
        static Centre of(int[] xz) {
            return new Centre(xz[0], xz[1]);
        }

        int[] xz() {
            return new int[] { x, z };
        }
    }

    private static final String STAGING = "workshop-build";
    private static final String CHECKING = "workshop-check";
    private static final Map<Environment, String> STARTER_NAMES = Map.of(Environment.NORMAL, "_start",
            Environment.NETHER, "_start_nether", Environment.THE_END, "_start_the_end");
    private static final String AREAS = "areas.";
    private static final String AREAS_FOLDER = "areas";
    /**
     * How many box positions each side of the middle of a row are put right when an area's
     * land is replaced
     */
    private static final int CLEAN_COLUMNS = 8;

    private final Boxed addon;
    private final WorkshopManager manager;

    /**
     * @param addon Boxed
     * @param manager the workshop
     */
    public AreaMaker(Boxed addon, WorkshopManager manager) {
        this.addon = addon;
        this.manager = manager;
    }

    /**
     * Checks whether the workshop can be made into an area with a name.
     * @param name name for the area
     * @return what is in the way, or null if nothing is
     */
    @Nullable
    public Problem problem(String name) {
        Workshop workshop = manager.get().orElse(null);
        if (workshop == null) {
            return Problem.NO_WORKSHOP;
        }
        if (manager.isBusy()) {
            return Problem.BUSY;
        }
        if (!workshop.hasCentre(Environment.NORMAL)) {
            return Problem.NO_CENTRE;
        }
        if (!AreaManager.isValidName(name)) {
            return Problem.INVALID_NAME;
        }
        Area existing = addon.getAreas().getArea(name);
        // The land of an area can only be replaced while nobody has a box in it
        return existing != null && countBoxes(existing) > 0 ? Problem.HAS_BOXES : null;
    }

    /**
     * @param area area
     * @return how many boxes players have in the area
     */
    public long countBoxes(Area area) {
        World overWorld = addon.getOverWorld();
        return overWorld == null ? 0
                : addon.getIslands().getIslands(overWorld).stream().filter(i -> i.getOwner() != null)
                        .filter(i -> addon.getAreaAt(i.getCenter().getBlockZ() >> 4).equals(area)).count();
    }

    /**
     * Copies the land of the workshop and works out how far a box can grow in it. This takes
     * a while, but the server keeps running. Nothing is changed that players can see.
     * @param name name for the area. Check it with {@link #problem(String)} first.
     * @param progress told the percentage done as it goes up
     * @return the land, ready to become an area
     */
    public CompletableFuture<Prepared> prepare(String name, IntConsumer progress) {
        Workshop workshop = manager.get().orElseThrow();
        manager.setBusy(true);
        File staging = new File(addon.getDataFolder(), AREAS_FOLDER + File.separator + STAGING);
        Map<Environment, File> files = new EnumMap<>(Environment.class);
        CompletableFuture<Prepared> result = buildAll(workshop, staging, files, progress)
                .thenCompose(v -> check(name, files)).thenApply(outcome -> new Prepared(name, files,
                        outcome == null ? "?" : outcome.summary(), workshop,
                        Centre.of(workshop.getCentre(Environment.NORMAL)),
                        Centre.of(workshop.getCentre(Environment.NETHER)),
                        Centre.of(workshop.getCentre(Environment.THE_END)),
                        outcome == null ? null : CheckDigest.of(outcome.result())));
        // Whatever happens, the workshop can be used again afterwards
        return result.whenComplete((p, error) -> manager.setBusy(false));
    }

    /**
     * Copies the land of the workshop as it stands and works out how far a box can grow in
     * it, without making anything. The full report is written to a file. The area being
     * worked on needs no name for this.
     * @param progress told the percentage copied as it goes up
     * @return what the check found
     */
    public CompletableFuture<Checked> checkHere(IntConsumer progress) {
        Workshop workshop = manager.get().orElseThrow();
        manager.setBusy(true);
        File staging = new File(addon.getDataFolder(), AREAS_FOLDER + File.separator + CHECKING);
        Map<Environment, File> files = new EnumMap<>(Environment.class);
        // The End has nothing that is scored, so it is not copied for a check
        String source = workshop.getArea() == null ? "" : workshop.getArea();
        CompletableFuture<Checked> result = buildAll(workshop, staging, files, progress, Environment.THE_END)
                .thenCompose(v -> check(source, files)).thenApply(outcome -> {
                    if (outcome == null) {
                        throw new IllegalStateException("The land could not be checked");
                    }
                    File report = AdminAreasCommand.writeReport(addon, staging, "the area being worked on", outcome);
                    files.values().forEach(f -> {
                        try {
                            Files.deleteIfExists(f.toPath());
                        } catch (IOException e) {
                            addon.logWarning("Could not delete " + f + ": " + e.getMessage());
                        }
                    });
                    return new Checked(outcome, report);
                });
        return result.whenComplete((p, error) -> manager.setBusy(false));
    }

    /**
     * Copies every dimension the workshop can have, one after the other.
     */
    private CompletableFuture<Void> buildAll(Workshop workshop, File staging, Map<Environment, File> files,
            IntConsumer progress, Environment... skip) {
        List<Environment> dimensions = List.of(Environment.NORMAL, Environment.NETHER, Environment.THE_END).stream()
                .filter(manager::hasDimension).filter(env -> !List.of(skip).contains(env)).toList();
        CompletableFuture<Void> chain = CompletableFuture.completedFuture(null);
        for (int i = 0; i < dimensions.size(); i++) {
            Environment env = dimensions.get(i);
            int done = i;
            chain = chain.thenCompose(v -> build(workshop, env, staging, files,
                    p -> progress.accept((done * 100 + p) / dimensions.size())));
        }
        return chain;
    }

    private CompletableFuture<Void> build(Workshop workshop, Environment env, File staging,
            Map<Environment, File> files, IntConsumer progress) {
        World world = manager.getWorld(env);
        if (world == null) {
            return CompletableFuture.failedFuture(new IOException("There is no " + env + " world to copy"));
        }
        File file = new File(staging, env.name().toLowerCase(Locale.ENGLISH) + ".bxt");
        files.put(env, file);
        int[] centre = workshop.getCentre(env);
        try {
            Files.createDirectories(staging.toPath());
        } catch (IOException e) {
            return CompletableFuture.failedFuture(e);
        }
        return new TemplateBuilder(world, centre[0] >> 4, centre[1] >> 4,
                addon.getChunkGenerator(Environment.NORMAL).getSize(), addon.templateGson(), addon::log)
                        .buildAsync(file, workshop.getSeed(), addon.getPlugin(), progress);
    }

    /**
     * Gives the area's bundle the blueprints that were chosen in the workshop, so that new
     * boxes get them and the height of a box follows the new spawn sign.
     */
    private void useBlueprints(String name, Workshop workshop, Map<Environment, Blueprint> starters) {
        BlueprintsManager blueprints = addon.getPlugin().getBlueprintsManager();
        BlueprintBundle bundle = blueprints.getBlueprintBundles(addon).get(name);
        if (bundle == null) {
            return;
        }
        boolean changed = !starters.isEmpty();
        // Starters made on the spot are saved as blueprints of the area's own
        starters.forEach((env, bp) -> {
            blueprints.addBlueprint(addon, bp);
            blueprints.saveBlueprint(addon, bp);
            bundle.setBlueprint(env, bp);
        });
        for (Environment env : List.of(Environment.NORMAL, Environment.NETHER)) {
            String chosen = workshop.getBlueprint(env);
            if (!starters.containsKey(env) && chosen != null && blueprints.getBlueprints(addon).containsKey(chosen)
                    && !chosen.equals(bundle.getBlueprint(env))) {
                bundle.setBlueprint(env, blueprints.getBlueprints(addon).get(chosen));
                changed = true;
            }
        }
        if (changed) {
            blueprints.saveBlueprintBundle(addon, bundle);
        }
    }

    /**
     * Works out how far a box can grow in the copied land. Completes on the main thread,
     * with null if the check failed.
     */
    private CompletableFuture<AreaCheck.Outcome> check(String name, Map<Environment, File> files) {
        CompletableFuture<AreaCheck.Outcome> result = new CompletableFuture<>();
        Template normal;
        Template nether;
        AreaCheck check;
        try {
            normal = addon.readTemplate(files.get(Environment.NORMAL));
            nether = files.containsKey(Environment.NETHER) ? addon.readTemplate(files.get(Environment.NETHER)) : null;
            Area existing = addon.getAreas().getArea(name);
            // The structures are the ones placed in the workshop. A new area starts with the
            // default area's blueprint, and one that is being replaced keeps its own.
            // A blueprint chosen in the workshop comes before both.
            // So does a starter made on the spot.
            Workshop w = manager.get().orElse(null);
            boolean choice = w != null && (w.getBlueprint(Environment.NORMAL) != null
                    || (w.getStarter(Environment.NORMAL) != null && w.getStarter(Environment.NORMAL).simple()));
            Area kept = existing == null ? addon.getAreas().getDefaultArea() : existing;
            check = new AreaCheck(addon, normal, nether, manager.getStructuresConfig(),
                    choice ? manager.getBlueprint(Environment.NORMAL, name) : new BoxHeight(addon).getBlueprint(kept));
            BoxStart start = manager.getBoxStart();
            if (start != null) {
                check.setStart(start.dx(), start.dz());
            }
        } catch (IOException e) {
            return CompletableFuture.failedFuture(e);
        }
        Bukkit.getScheduler().runTaskAsynchronously(addon.getPlugin(), () -> {
            AreaCheck.Outcome outcome;
            try {
                outcome = check.run();
            } catch (RuntimeException e) {
                outcome = null;
                addon.logError("Could not check the land: " + e);
            }
            close(normal);
            close(nether);
            AreaCheck.Outcome found = outcome;
            Bukkit.getScheduler().runTask(addon.getPlugin(), () -> result.complete(found));
        });
        return result;
    }

    private void close(@Nullable Template template) {
        if (template != null) {
            try {
                template.close();
            } catch (IOException e) {
                addon.logError("Could not close a template: " + e.getMessage());
            }
        }
    }

    /**
     * Makes the area from land that has been prepared. Players can pick it as soon as this
     * returns. The workshop stays open; its worlds become the area's seed worlds when it closes.
     * @param prepared the land
     * @return the area
     * @throws IOException if the area could not be made. Nothing players can see has changed.
     */
    public Area finish(Prepared prepared) throws IOException {
        if (manager.get().orElse(null) != prepared.workshop() || manager.isBusy()) {
            throw new IOException("The workshop has changed since the land was copied");
        }
        Workshop workshop = prepared.workshop();
        String name = prepared.name();
        Area old = addon.getAreas().getArea(name);
        if (old != null && countBoxes(old) > 0) {
            throw new IOException("Area " + name + " has boxes in it");
        }
        int[] centre = prepared.centre().xz();
        int[] netherCentre = prepared.netherCentre().xz();
        int[] endCentre = prepared.endCentre().xz();
        if (!prepared.centre().equals(Centre.of(workshop.getCentre(Environment.NORMAL)))
                || !prepared.netherCentre().equals(Centre.of(workshop.getCentre(Environment.NETHER)))) {
            throw new IOException("The middle of the box has moved since the land was copied");
        }
        File folder = addon.getDataFolder();
        String structures = old == null ? "structures-" + name + ".yml" : old.structures();
        writeStructures(new File(folder, structures));
        // The settings are written first, so that a restart finds the land that matches them
        File areasFile = new File(folder, "areas.yml");
        YamlConfiguration config = YamlConfiguration.loadConfiguration(areasFile);
        config.set(AREAS + name + ".seed", workshop.getSeed());
        config.set(AREAS + name + ".centre", centre[0] + "," + centre[1]);
        config.set(AREAS + name + ".nether-centre", netherCentre[0] + "," + netherCentre[1]);
        config.set(AREAS + name + ".end-centre", endCentre[0] + "," + endCentre[1]);
        config.set(AREAS + name + ".biomes", workshop.getBiomes());
        config.set(AREAS + name + ".structures", structures);
        // Worked out before anything changes, because it depends on the blueprint the area has now
        BoxStart start = manager.getBoxStart();
        Map<Environment, Blueprint> starters = new EnumMap<>(Environment.class);
        for (Environment env : List.of(Environment.NORMAL, Environment.NETHER, Environment.THE_END)) {
            Workshop.Starter starter = workshop.getStarter(env);
            if (starter != null && starter.simple()) {
                starters.put(env, manager.getBlueprint(env, name + STARTER_NAMES.get(env)));
            }
        }
        config.set(AREAS + name + "." + AreaManager.START, start == null ? null : start.text());
        List<BiomePatch> patches = workshop.getPatches(Environment.NORMAL);
        List<BiomePatch> netherPatches = workshop.getPatches(Environment.NETHER);
        config.set(AREAS + name + "." + AreaManager.PATCHES, texts(patches));
        config.set(AREAS + name + "." + AreaManager.NETHER_PATCHES, texts(netherPatches));
        config.save(areasFile);

        if (old != null) {
            addon.clearLand(old);
        }
        Area area = addon.getAreas().put(name, workshop.getSeed(), workshop.getBiomes(), structures, centre,
                netherCentre, endCentre);
        addon.getAreas().setStart(name, start);
        addon.getAreas().setPatches(name, Environment.NORMAL, patches);
        addon.getAreas().setPatches(name, Environment.NETHER, netherPatches);
        Files.createDirectories(addon.getAreaFolder(area).toPath());
        for (Map.Entry<Environment, File> en : prepared.files().entrySet()) {
            File file = addon.getTemplateFile(area, en.getKey());
            Files.move(en.getValue().toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING);
            addon.setLand(area, en.getKey(), file);
        }
        // The land is made here now, whatever pack it first came from
        Files.deleteIfExists(AreaPacks.markerFile(folder, name).toPath());
        // The folder the land was copied into is empty now
        Files.deleteIfExists(new File(folder, AREAS_FOLDER + File.separator + STAGING).toPath());
        addon.registerSeedGenerators(area);
        AdminAreasCommand.createBundle(addon, name);
        useBlueprints(name, workshop, starters);
        if (old != null) {
            restoreRow(area);
        }
        manager.made(area);
        return area;
    }

    /**
     * Writes the structures placed in the workshop to the area's structures file. They take
     * the place of any that were listed before, which stood on the land as it was.
     */
    private void writeStructures(File file) throws IOException {
        YamlConfiguration config = file.exists() ? YamlConfiguration.loadConfiguration(file) : new YamlConfiguration();
        config.options().setHeader(List.of("This file is written by the /boxadmin place command"));
        replaceStructures(config, manager.getStructuresConfig());
        config.save(file);
    }

    /**
     * Puts the workshop's structures into a structures file in place of the ones it had:
     * the single ones of each dimension, the whole ones and their monsters.
     * @param config the structures file
     * @param listed the workshop's structures
     */
    static void replaceStructures(YamlConfiguration config, YamlConfiguration listed) {
        for (String key : List.of("normal", "nether", WorkshopManager.WHOLE, WorkshopManager.MOBS)) {
            config.set(key, null);
        }
        listed.getValues(true).forEach((path, value) -> {
            if (!(value instanceof ConfigurationSection)) {
                config.set(path, value);
            }
        });
    }

    /**
     * @return patches as they are written in areas.yml, or null to leave the setting out
     */
    @Nullable
    private static List<String> texts(List<BiomePatch> patches) {
        return patches.isEmpty() ? null : patches.stream().map(BiomePatch::text).toList();
    }

    /**
     * Land of the old kind that has already been generated in the game world is put right.
     * Nobody has a box in the area, so this is only where admins have been and around spawn.
     */
    private void restoreRow(Area area) {
        World overWorld = addon.getOverWorld();
        if (overWorld == null || addon.getBoxCleaner() == null) {
            return;
        }
        int pitch = addon.getChunkGenerator(Environment.NORMAL).getSize() * 2 * 16;
        for (int column = -CLEAN_COLUMNS; column <= CLEAN_COLUMNS; column++) {
            addon.getBoxCleaner().clean(new Location(overWorld, (double) column * pitch, 0, (double) area.row() * pitch));
        }
    }
}
