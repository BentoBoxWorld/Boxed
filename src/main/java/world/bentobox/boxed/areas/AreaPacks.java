package world.bentobox.boxed.areas;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Consumer;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.stream.Stream;

import org.bukkit.World.Environment;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;

import world.bentobox.boxed.generators.template.TemplatePack;

/**
 * Areas that are passed on as packs. A pack is a folder with everything a server needs to
 * have an area exactly as it was made: the area's settings (seed, where a box starts,
 * biome patches), the files those name (structures, blueprints) and its land, packed
 * tightly. Packs come in the Boxed jar ({@code areas/<name>/}) or are put in the
 * {@code import} folder of Boxed's data folder. One that names an area the server does not
 * have is added before the areas are loaded, so it can be played at once: nothing is
 * generated.
 *
 * @author tastybento
 */
public final class AreaPacks {

    /**
     * The folder in the jar that holds the packs that come with Boxed, and the folder in
     * the data folder that holds the areas
     */
    public static final String AREAS = "areas";
    /**
     * The folder in the data folder that packs can be put in
     */
    public static final String IMPORT = "import";
    /**
     * The file in a pack that holds what areas.yml says about the area
     */
    public static final String SETTINGS = "area.yml";
    /**
     * The folder in a pack whose files go into the data folder as they are, unless they are there
     */
    public static final String FILES = "files";
    /**
     * The folder in a pack that holds its land
     */
    public static final String LAND = "land";
    /**
     * The file in an area's folder that says its land came from a pack, so it cannot be
     * made again from a seed world
     */
    public static final String MARKER = "from-pack";
    private static final String OFFERED = "offered";
    private static final List<Environment> DIMENSIONS = List.of(Environment.NORMAL, Environment.NETHER,
            Environment.THE_END);

    /**
     * One pack, wherever it is kept.
     */
    interface Pack {
        /**
         * @return the paths of its files, with / between folders
         */
        List<String> paths();

        /**
         * @param path one of the paths
         * @return the file
         * @throws IOException if it cannot be read
         */
        InputStream open(String path) throws IOException;
    }

    private AreaPacks() {
        // Only static methods
    }

    /**
     * @param env dimension
     * @return the path in a pack of the land of that dimension
     */
    public static String landPath(Environment env) {
        return LAND + "/" + env.name().toLowerCase(Locale.ENGLISH) + ".bxp";
    }

    private static File template(File dataFolder, String id, Environment env) {
        return new File(dataFolder, AREAS + File.separator + id + File.separator
                + env.name().toLowerCase(Locale.ENGLISH) + ".bxt");
    }

    /**
     * @param dataFolder Boxed's data folder
     * @param id area name
     * @return the file that is there when the area's land came from a pack
     */
    public static File markerFile(File dataFolder, String id) {
        return new File(dataFolder, AREAS + File.separator + id + File.separator + MARKER);
    }

    /**
     * Adds the areas of every pack that the server does not have yet.
     * @param jar the Boxed jar, or null if there is none
     * @param dataFolder Boxed's data folder, with areas.yml in it
     * @param log told what was added
     * @param errorLog told what went wrong
     * @return the names of the areas that were added
     */
    public static List<String> install(File jar, File dataFolder, Consumer<String> log, Consumer<String> errorLog) {
        List<String> added = new ArrayList<>();
        File areasFile = new File(dataFolder, "areas.yml");
        File offeredFile = new File(dataFolder, AREAS + File.separator + "shipped.yml");
        YamlConfiguration areas = YamlConfiguration.loadConfiguration(areasFile);
        YamlConfiguration offered = YamlConfiguration.loadConfiguration(offeredFile);
        List<String> seen = new ArrayList<>(offered.getStringList(OFFERED));
        try (JarFile file = open(jar)) {
            // A pack that comes with Boxed is only offered once, so an admin can remove the area
            for (Map.Entry<String, Pack> pack : inJar(file).entrySet()) {
                // One that could not be used is tried again at the next start
                if (!seen.contains(pack.getKey())
                        && add(pack.getKey(), pack.getValue(), areas, dataFolder, added, errorLog)) {
                    seen.add(pack.getKey());
                }
            }
            for (Map.Entry<String, Pack> pack : inFolder(new File(dataFolder, IMPORT)).entrySet()) {
                add(pack.getKey(), pack.getValue(), areas, dataFolder, added, errorLog);
            }
            if (!added.isEmpty()) {
                areas.save(areasFile);
                log.accept("Added the areas " + added + " from their packs.");
            }
            if (!seen.equals(offered.getStringList(OFFERED))) {
                offered.set(OFFERED, seen);
                Files.createDirectories(offeredFile.getParentFile().toPath());
                offered.save(offeredFile);
            }
        } catch (IOException e) {
            errorLog.accept("Could not add areas from their packs: " + e);
        }
        return added;
    }

    /**
     * Unpacks the land of an area again. For an area that came from a pack and has lost
     * its template: it has no seed world to build one from.
     * @param jar the Boxed jar, or null if there is none
     * @param dataFolder Boxed's data folder
     * @param id area name
     * @param env dimension
     * @return true if the template is there now
     * @throws IOException if the pack cannot be read or the template cannot be written
     */
    public static boolean restore(File jar, File dataFolder, String id, Environment env) throws IOException {
        if (!markerFile(dataFolder, id).exists()) {
            return false;
        }
        try (JarFile file = open(jar)) {
            Pack pack = inFolder(new File(dataFolder, IMPORT)).get(id);
            if (pack == null || !pack.paths().contains(landPath(env))) {
                pack = inJar(file).get(id);
            }
            if (pack == null || !pack.paths().contains(landPath(env))) {
                return false;
            }
            unpack(pack, env, template(dataFolder, id, env));
            return true;
        }
    }

    private static JarFile open(File jar) throws IOException {
        return jar == null || !jar.isFile() ? null : new JarFile(jar);
    }

    /**
     * Adds one area, unless the server has an area with that name.
     * @return false if the pack could not be used
     */
    private static boolean add(String id, Pack pack, YamlConfiguration areas, File dataFolder, List<String> added,
            Consumer<String> errorLog) {
        if (!pack.paths().contains(SETTINGS) || !AreaManager.isValidName(id) || areas.contains(AREAS + "." + id)) {
            return true;
        }
        try {
            YamlConfiguration section = new YamlConfiguration();
            try (InputStream in = pack.open(SETTINGS)) {
                section.loadFromString(new String(in.readAllBytes(), StandardCharsets.UTF_8));
            }
            // The land first: without it the area would be built from its seed, which is not the same land
            for (Environment env : DIMENSIONS) {
                if (pack.paths().contains(landPath(env))) {
                    unpack(pack, env, template(dataFolder, id, env));
                    Files.write(markerFile(dataFolder, id).toPath(), new byte[0]);
                }
            }
            for (String path : pack.paths()) {
                if (path.startsWith(FILES + "/")) {
                    copy(pack, path, new File(dataFolder, path.substring(FILES.length() + 1)), dataFolder);
                }
            }
            section.getKeys(false).forEach(key -> areas.set(AREAS + "." + id + "." + key, section.get(key)));
            added.add(id);
            return true;
        } catch (IOException | InvalidConfigurationException | RuntimeException e) {
            errorLog.accept("The pack of area " + id + " cannot be used: " + e);
            return false;
        }
    }

    /**
     * Copies a file of a pack into the data folder. What is there already is the admin's.
     */
    private static void copy(Pack pack, String path, File to, File dataFolder) throws IOException {
        if (!inside(dataFolder, to) || to.exists()) {
            return;
        }
        Files.createDirectories(to.getParentFile().toPath());
        try (InputStream in = pack.open(path)) {
            Files.copy(in, to.toPath());
        }
    }

    private static void unpack(Pack pack, Environment env, File template) throws IOException {
        try (InputStream in = new BufferedInputStream(pack.open(landPath(env)))) {
            TemplatePack.unpack(in, template);
        }
    }

    private static boolean inside(File folder, File file) throws IOException {
        return file.getCanonicalFile().toPath().startsWith(folder.getCanonicalFile().toPath());
    }

    /**
     * @return the packs in the jar, by area name
     */
    static Map<String, Pack> inJar(JarFile jar) {
        Map<String, List<String>> paths = new TreeMap<>();
        if (jar != null) {
            Enumeration<JarEntry> entries = jar.entries();
            while (entries.hasMoreElements()) {
                JarEntry entry = entries.nextElement();
                String[] parts = entry.getName().split("/", 3);
                if (!entry.isDirectory() && parts.length == 3 && parts[0].equals(AREAS)) {
                    paths.computeIfAbsent(parts[1], k -> new ArrayList<>()).add(parts[2]);
                }
            }
        }
        Map<String, Pack> result = new TreeMap<>();
        paths.forEach((id, list) -> result.put(id, new Pack() {
            @Override
            public List<String> paths() {
                return list;
            }

            @Override
            public InputStream open(String path) throws IOException {
                return jar.getInputStream(jar.getEntry(AREAS + "/" + id + "/" + path));
            }
        }));
        return result;
    }

    /**
     * @return the packs in a folder, by area name
     */
    static Map<String, Pack> inFolder(File folder) throws IOException {
        Map<String, Pack> result = new TreeMap<>();
        File[] packs = folder.listFiles(File::isDirectory);
        if (packs == null) {
            return result;
        }
        for (File pack : packs) {
            List<String> list;
            try (Stream<Path> paths = Files.walk(pack.toPath())) {
                list = paths.filter(Files::isRegularFile).sorted()
                        .map(path -> pack.toPath().relativize(path).toString().replace(File.separatorChar, '/'))
                        .toList();
            }
            result.put(pack.getName(), new Pack() {
                @Override
                public List<String> paths() {
                    return list;
                }

                @Override
                public InputStream open(String path) throws IOException {
                    return Files.newInputStream(new File(pack, path).toPath());
                }
            });
        }
        return result;
    }
}
