package world.bentobox.boxed.workshop;

import java.io.BufferedOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Comparator;
import java.util.List;
import java.util.function.IntConsumer;
import java.util.stream.Stream;

import org.bukkit.World.Environment;
import org.bukkit.configuration.file.YamlConfiguration;

import world.bentobox.bentobox.blueprints.dataobjects.BlueprintBundle;
import world.bentobox.bentobox.managers.BlueprintsManager;
import world.bentobox.boxed.Boxed;
import world.bentobox.boxed.areas.Area;
import world.bentobox.boxed.areas.AreaManager;
import world.bentobox.boxed.areas.AreaPacks;
import world.bentobox.boxed.areas.BoxStart;
import world.bentobox.boxed.generators.biomes.BiomePatch;
import world.bentobox.boxed.generators.template.TemplatePack;

/**
 * Writes an area out as a pack: a folder another server can add the same area from, with
 * its land exactly as it is here. See {@link AreaPacks}.
 *
 * @author tastybento
 */
public class AreaExporter {

    /**
     * The folder in the data folder that packs are written to
     */
    public static final String FOLDER = "export";
    private static final List<Environment> DIMENSIONS = List.of(Environment.NORMAL, Environment.NETHER,
            Environment.THE_END);

    private final Boxed addon;

    /**
     * @param addon Boxed
     */
    public AreaExporter(Boxed addon) {
        this.addon = addon;
    }

    /**
     * @param area an area
     * @return the folder its pack is written to
     */
    public File packFolder(Area area) {
        return new File(addon.getDataFolder(), FOLDER + File.separator + area.id());
    }

    /**
     * Starts a pack with everything but the land: the area's settings and the files they
     * name. A pack that was there is replaced. Call on the main thread.
     * @param area the area
     * @param blueprints true to put the area's blueprint bundle and its blueprints in the pack
     * @throws IOException if the pack cannot be written
     */
    public void writeSettings(Area area, boolean blueprints) throws IOException {
        File folder = packFolder(area);
        clear(folder);
        Files.createDirectories(folder.toPath());
        AreaManager areas = addon.getAreas();
        YamlConfiguration config = new YamlConfiguration();
        config.set("seed", area.seed());
        config.set("centre", area.centreX() + "," + area.centreZ());
        config.set("nether-centre", area.netherCentreX() + "," + area.netherCentreZ());
        config.set("end-centre", area.endCentreX() + "," + area.endCentreZ());
        config.set("biomes", area.biomes());
        config.set("structures", area.structures());
        BoxStart start = areas.getStart(area.id());
        config.set(AreaManager.START, start == null ? null : start.text());
        config.set(AreaManager.PATCHES, texts(areas.getPatches(area.id(), Environment.NORMAL)));
        config.set(AreaManager.NETHER_PATCHES, texts(areas.getPatches(area.id(), Environment.NETHER)));
        config.set("requires", area.requires());
        config.set("unlocks-next-at", area.unlockSize() > 0 ? area.unlockSize() : null);
        config.save(new File(folder, AreaPacks.SETTINGS));
        copyFiles(area, new File(folder, AreaPacks.FILES), blueprints);
    }

    /**
     * Packs the land of every dimension the area has. This takes a few minutes and can be
     * done off the main thread.
     * @param area the area
     * @param progress told the percentage done as it goes up
     * @return the size of the whole pack in bytes
     * @throws IOException if the land cannot be read or the pack cannot be written
     */
    public long packLand(Area area, IntConsumer progress) throws IOException {
        File folder = packFolder(area);
        List<Environment> dimensions = DIMENSIONS.stream().filter(env -> addon.getTemplateFile(area, env).exists())
                .toList();
        for (int i = 0; i < dimensions.size(); i++) {
            Environment env = dimensions.get(i);
            File to = new File(folder, AreaPacks.landPath(env));
            Files.createDirectories(to.getParentFile().toPath());
            int done = i;
            try (OutputStream out = new BufferedOutputStream(Files.newOutputStream(to.toPath()))) {
                TemplatePack.pack(addon.getTemplateFile(area, env), out,
                        p -> progress.accept((done * 100 + p) / dimensions.size()));
            }
        }
        try (Stream<Path> files = Files.walk(folder.toPath())) {
            return files.filter(Files::isRegularFile).mapToLong(p -> p.toFile().length()).sum();
        }
    }

    private static void clear(File folder) throws IOException {
        if (!folder.exists()) {
            return;
        }
        try (Stream<Path> files = Files.walk(folder.toPath())) {
            for (Path path : files.sorted(Comparator.reverseOrder()).toList()) {
                Files.delete(path);
            }
        }
    }

    private static List<String> texts(List<BiomePatch> patches) {
        return patches.isEmpty() ? null : patches.stream().map(BiomePatch::text).toList();
    }

    /**
     * Copies the files the settings name: the structures, a biomes file that did not come
     * with Boxed and, if wanted, the blueprint bundle with its blueprints.
     */
    private void copyFiles(Area area, File files, boolean blueprints) throws IOException {
        copy(area.structures(), files);
        if (addon.getResource(area.biomes()) == null) {
            copy(area.biomes(), files);
        }
        BlueprintBundle bundle = addon.getPlugin().getBlueprintsManager().getBlueprintBundles(addon).get(area.id());
        if (!blueprints || bundle == null) {
            return;
        }
        String blueprintFolder = BlueprintsManager.FOLDER_NAME + "/";
        copy(blueprintFolder + area.id() + ".json", files);
        for (String name : bundle.getBlueprints().values()) {
            copy(blueprintFolder + name + BlueprintsManager.BLUEPRINT_SUFFIX, files);
            copy(blueprintFolder + name + BlueprintsManager.LEGACY_BLUEPRINT_SUFFIX, files);
        }
    }

    private void copy(String path, File files) throws IOException {
        File from = new File(addon.getDataFolder(), path);
        if (from.isFile()) {
            File to = new File(files, path);
            Files.createDirectories(to.getParentFile().toPath());
            Files.copy(from.toPath(), to.toPath(), StandardCopyOption.REPLACE_EXISTING);
        }
    }
}
