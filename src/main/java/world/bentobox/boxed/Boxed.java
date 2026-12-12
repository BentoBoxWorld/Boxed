package world.bentobox.boxed;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Map.Entry;
import java.util.stream.Stream;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.World.Environment;
import org.bukkit.WorldCreator;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.SpawnCategory;
import org.bukkit.generator.BiomeProvider;
import org.bukkit.generator.ChunkGenerator;
import org.eclipse.jdt.annotation.NonNull;
import org.eclipse.jdt.annotation.Nullable;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import world.bentobox.bentobox.api.addons.GameModeAddon;
import world.bentobox.bentobox.api.commands.admin.DefaultAdminCommand;
import world.bentobox.bentobox.api.commands.island.DefaultPlayerCommand;
import world.bentobox.bentobox.api.configuration.Config;
import world.bentobox.bentobox.api.configuration.WorldSettings;
import world.bentobox.bentobox.api.flags.Flag;
import world.bentobox.bentobox.api.flags.Flag.Mode;
import world.bentobox.bentobox.api.flags.Flag.Type;
import world.bentobox.bentobox.api.hooks.Hook;
import world.bentobox.bentobox.database.json.BentoboxTypeAdapterFactory;
import world.bentobox.bentobox.api.user.User;
import world.bentobox.bentobox.blueprints.BundleAvailability;
import world.bentobox.bentobox.blueprints.dataobjects.BlueprintBundle;
import world.bentobox.bentobox.database.objects.Island;
import world.bentobox.bentobox.hooks.WorldManagementHook;
import world.bentobox.bentobox.managers.BlueprintsManager;
import world.bentobox.bentobox.managers.island.NewIslandLocationStrategy;
import world.bentobox.boxed.advancements.BuiltInAdvancements;
import world.bentobox.boxed.areas.Area;
import world.bentobox.boxed.areas.AreaLocationStrategy;
import world.bentobox.boxed.areas.AreaManager;
import world.bentobox.boxed.areas.AreaPacks;
import world.bentobox.boxed.areas.AreaRules;
import world.bentobox.bentobox.managers.RanksManager;
import world.bentobox.boxed.workshop.StarterMaker;
import world.bentobox.boxed.advancements.HintManager;
import world.bentobox.boxed.advancements.TraderManager;
import world.bentobox.boxed.commands.AdminAreasCommand;
import world.bentobox.boxed.commands.IslandHintCommand;
import world.bentobox.boxed.commands.AdminPlaceStructureCommand;
import world.bentobox.boxed.generators.biomes.BoxedBiomeGenerator;
import world.bentobox.boxed.generators.biomes.NetherSeedBiomeGenerator;
import world.bentobox.boxed.generators.biomes.SeedBiomeGenerator;
import world.bentobox.boxed.generators.chunks.AbstractBoxedChunkGenerator;
import world.bentobox.boxed.generators.chunks.BoxedChunkGenerator;
import world.bentobox.boxed.generators.chunks.BoxedSeedChunkGenerator;
import world.bentobox.boxed.generators.template.Template;
import world.bentobox.boxed.generators.template.TemplateBuilder;
import world.bentobox.boxed.generators.template.TemplateChunk;
import world.bentobox.boxed.listeners.AdvancementListener;
import world.bentobox.boxed.listeners.BoxCleaner;
import world.bentobox.boxed.listeners.EnderPearlListener;
import world.bentobox.boxed.listeners.FortressMobsListener;
import world.bentobox.boxed.listeners.NewAreaListener;
import world.bentobox.boxed.listeners.TraderListener;
import world.bentobox.boxed.listeners.WorkshopListener;
import world.bentobox.boxed.workshop.BiomeStyles;
import world.bentobox.boxed.workshop.WorkshopManager;

/**
 * Main Boxed class - provides a survival game inside a box
 * @author tastybento
 */
public class Boxed extends GameModeAddon {

    public static final Flag MOVE_BOX = new Flag.Builder("MOVE_BOX", Material.COMPOSTER)
            .mode(Mode.BASIC)
            .type(Type.PROTECTION)
            .defaultRank(RanksManager.OWNER_RANK)
            .build();
    public static final Flag ALLOW_MOVE_BOX = new Flag.Builder("ALLOW_MOVE_BOX", Material.COMPOSTER)
            .mode(Mode.BASIC)
            .type(Type.WORLD_SETTING)
            .defaultSetting(true)
            .build();
    private static final String NETHER = "_nether";
    private static final String AREAS_FOLDER = "areas";
    private static final String REBUILD_MARKER = "rebuild";
    private static final String REGENERATE = "regenerate";
    private static final String THE_END = "_the_end";

    // Settings
    private Settings settings;
    private AbstractBoxedChunkGenerator worldGen;
    private NewAreaListener newAreaListener;
    private BoxCleaner boxCleaner;
    private AbstractBoxedChunkGenerator netherGen;
    private AbstractBoxedChunkGenerator endGen;
    private AreaManager areas;
    private WorkshopManager workshop;
    private BuiltInAdvancements builtIn;


    private final Config<Settings> configObject = new Config<>(this, Settings.class);
    private AdvancementsManager advManager;
    private HintManager hints;
    private TraderManager traders;
    private final Map<World, ChunkGenerator> generatorMap = new HashMap<>();
    private final Map<String, ChunkGenerator> generatorMaps = new HashMap<>();
    private BiomeProvider boxedBiomeProvider;

    @Override
    public void onLoad() {
        // Save the default config from config.yml
        saveDefaultConfig();
        // Load settings from config.yml. This will check if there are any issues with it too.
        loadSettings();
        // The biome styles that come with Boxed. Admins add their own to the same folder.
        for (String style : List.of("natural", "rings", "random", "none")) {
            saveResource(BiomeStyles.FOLDER + "/" + style + ".yml", false);
        }

        // Register commands
        playerCommand = new DefaultPlayerCommand(this) {
            @Override
            public void setup() {
                super.setup();
                new IslandHintCommand(this);
            }
        };

        adminCommand = new DefaultAdminCommand(this) {
            @Override
            public void setup()
            {
                super.setup();
                new AdminPlaceStructureCommand(this);
                new AdminAreasCommand(this);
            }
        };
    }

    private boolean loadSettings() {
        // Load settings again to get worlds
        settings = configObject.loadConfigObject();
        if (settings == null) {
            // Disable
            logError("Boxed settings could not load! Addon disabled.");
            setState(State.DISABLED);
            return false;
        }
        // Initialize the Generator because createWorlds will be run after onLoad
        this.worldGen = new BoxedChunkGenerator(this);
        generatorMaps.put(settings.getWorldName(), worldGen);

        // Nether generator
        this.netherGen = new BoxedChunkGenerator(this);
        generatorMaps.put(settings.getWorldName() + NETHER, netherGen);

        // End generator
        this.endGen = new BoxedChunkGenerator(this);
        generatorMaps.put(settings.getWorldName() + THE_END, endGen);

        // Areas and the generators of their seed worlds. Areas are only loaded once because
        // they hold the open templates.
        if (areas == null) {
            saveResource("areas.yml", false);
            // Areas that come with Boxed, or were put in the import folder, are added first
            AreaPacks.install(getFile(), getDataFolder(), this::log, this::logError);
            areas = new AreaManager(YamlConfiguration.loadConfiguration(new File(getDataFolder(), "areas.yml")),
                    new File(getDataFolder(), AREAS_FOLDER + File.separator + "grid.yml"), settings.getSeed(),
                    this::logError);
        }
        areas.getAreas().forEach(this::registerSeedGenerators);

        return true;
    }

    @Override
    public void onEnable() {
        // BentoBox loads the blueprints later, and adds bedrock to starters that do not name its place
        File blueprints = new File(getDataFolder(), BlueprintsManager.FOLDER_NAME);
        StarterMaker.repair(blueprints, this::logError)
                .forEach(name -> log("Gave the starter " + name + " its origin, so no bedrock is added to it"));
        // Check for recommended addons
        if (this.getPlugin().getAddonsManager().getAddonByName("Border").isEmpty()) {
            this.logWarning("Boxed normally requires the Border addon.");
        }
        if (this.getPlugin().getAddonsManager().getAddonByName("InvSwitcher").isEmpty()) {
            this.logWarning("Boxed normally requires the InvSwitcher addon for per-world Advancements.");
        }
        // Advancements manager
        advManager = new AdvancementsManager(this);
        hints = new HintManager(this);
        traders = new TraderManager(this);
        // Make flags only applicable to this game mode
        MOVE_BOX.setGameModes(Collections.singleton(this));
        ALLOW_MOVE_BOX.setGameModes(Collections.singleton(this));
        // Register protection flag with BentoBox
        getPlugin().getFlagsManager().registerFlag(this, ALLOW_MOVE_BOX);
        if (ALLOW_MOVE_BOX.isSetForWorld(getOverWorld())) {
            getPlugin().getFlagsManager().registerFlag(this, MOVE_BOX);
        } else {
            getPlugin().getFlagsManager().unregister(MOVE_BOX);
        }

        // Register listeners
        this.registerListener(new AdvancementListener(this));
        this.registerListener(new EnderPearlListener(this));
        this.registerListener(new TraderListener(this));
        this.registerListener(new FortressMobsListener(this));
        newAreaListener = new NewAreaListener(this);
        this.registerListener(newAreaListener);
        boxCleaner = new BoxCleaner(this);
        this.registerListener(boxCleaner);
        // An area that was being worked on when the server stopped is still there
        workshop = new WorkshopManager(this);
        workshop.load();
        this.registerListener(new WorkshopListener(this, workshop));
        // The advancements that come with Boxed, so that no data pack is needed
        builtIn = new BuiltInAdvancements(this);
        this.registerListener(builtIn);
        log("Registered " + builtIn.register() + " advancements of Boxed's own");

        // Register placeholders
        PlaceholdersManager phManager  = new PlaceholdersManager(this);
        getPlugin().getPlaceholdersManager().registerPlaceholder(this,"visited_island_advancements", phManager::getCountByLocation);
        getPlugin().getPlaceholdersManager().registerPlaceholder(this,"island_advancements", phManager::getCount);

    }

    @Override
    public void onDisable() {
        // Save the advancements cache
        getAdvManager().save();
        // Save the structures that have not been placed yet
        if (newAreaListener != null) {
            newAreaListener.saveNow();
        }
        if (hints != null) {
            hints.shutdown();
        }
        if (areas != null) {
            areas.removeTemplates().forEach(this::close);
        }
    }

    @Override
    public void onReload() {
        if (loadSettings()) {
            log("Reloaded Boxed settings");
        }
    }

    /**
     * @return the settings
     */
    public Settings getSettings() {
        return settings;
    }

    @Override
    public void createWorlds() {
        String worldName = settings.getWorldName().toLowerCase(Locale.ENGLISH);
        // Get the land of every area ready before the game worlds ask for it
        for (Area area : areas.getAreas()) {
            boolean regenerate = checkRebuildRequest(area);
            loadTemplate(area, worldName, Environment.NORMAL, area.centreX(), area.centreZ(), regenerate);
            if (settings.isNetherGenerate()) {
                loadTemplate(area, worldName, Environment.NETHER, area.netherCentreX(), area.netherCentreZ(),
                        regenerate);
            }
            if (settings.isEndGenerate()) {
                loadTemplate(area, worldName, Environment.THE_END, area.endCentreX(), area.endCentreZ(), regenerate);
            }
        }
        // Create overworld
        if (getServer().getWorld(worldName) == null) {
            log("Creating Boxed world ...");
        }
        islandWorld = getWorld(worldName, World.Environment.NORMAL);

        // Make the nether if it does not exist
        if (settings.isNetherGenerate()) {
            if (getServer().getWorld(worldName + NETHER) == null) {
                log("Creating Boxed's Nether...");
            }
            netherWorld = getWorld(worldName, World.Environment.NETHER);
        }
        // Make the End if it does not exist
        if (settings.isEndGenerate()) {
            if (getServer().getWorld(worldName + THE_END) == null) {
                log("Creating Boxed's End...");
            }
            endWorld = getWorld(worldName, World.Environment.THE_END);
        }
    }

    /**
     * @param area area
     * @param env environment
     * @return the template file for the area and environment
     */
    public File getTemplateFile(Area area, Environment env) {
        return new File(getAreaFolder(area), env.name().toLowerCase(Locale.ENGLISH) + ".bxt");
    }

    /**
     * Opens the template of an area for an environment. If there is no usable template file,
     * the area's seed world is loaded, the template is built from it and the seed world is
     * unloaded again. This only happens once; after that the seed world is not needed to run
     * the server.
     * @param area area
     * @param worldName name of the game overworld
     * @param env environment
     * @param seedX block x of the centre of the area in the seed world
     * @param seedZ block z of the centre of the area in the seed world
     * @param regenerate true to throw away the seed world and generate it again
     */
    private void loadTemplate(Area area, String worldName, Environment env, int seedX, int seedZ,
            boolean regenerate) {
        String name = switch (env) {
        case NETHER -> "Nether";
        case THE_END -> "End";
        default -> "overworld";
        };
        String what = "the " + name + " land of the " + area.id() + " area";
        String seedWorldName = area.seedWorldName(worldName, env);
        File file = getTemplateFile(area, env);
        int size = worldGen.getSize();
        Gson gson = templateGson();
        Template template = openTemplate(file, gson, size, area.seed());
        if (template == null && unpackLand(area, env, what)) {
            template = openTemplate(file, gson, size, area.seed());
        }
        if (template == null) {
            log("Building " + what + " from its seed world. This only happens once...");
            long start = System.currentTimeMillis();
            WorldCreator creator = WorldCreator
                    .name(seedWorldName)
                    .generator(generatorMaps.get(seedWorldName))
                    .environment(env)
                    .seed(area.seed());
            World seedWorld = creator.createWorld();
            if (seedWorld != null && regenerate) {
                seedWorld = regenerateSeedWorld(seedWorld, creator);
            }
            if (seedWorld == null) {
                logError("Could not create seed world " + seedWorldName);
                return;
            }
            try {
                new TemplateBuilder(seedWorld, seedX >> 4, seedZ >> 4, size, gson, this::log).build(file,
                        area.seed());
            } catch (IOException e) {
                logError("Could not build " + what + ": " + e);
                getPlugin().logStacktrace(e);
            }
            // The seed world is saved so the template can be rebuilt from it later
            if (!Bukkit.unloadWorld(seedWorld, true)) {
                logWarning("Could not unload seed world " + seedWorldName);
            }
            log("Built " + what + " in " + (System.currentTimeMillis() - start) / 1000 + " seconds");
            template = openTemplate(file, gson, size, area.seed());
        }
        if (template == null) {
            logError("There is no template for " + what + ". Boxes there will be empty!");
        } else {
            close(areas.setTemplate(area, env, template));
        }
    }

    /**
     * An area that came from a pack has no seed world to build its land from, so land that
     * has gone is unpacked again.
     * @return true if the land was unpacked
     */
    private boolean unpackLand(Area area, Environment env, String what) {
        if (!AreaPacks.markerFile(getDataFolder(), area.id()).exists()) {
            return false;
        }
        try {
            if (!getTemplateFile(area, env).exists()
                    && AreaPacks.restore(getFile(), getDataFolder(), area.id(), env)) {
                log("Unpacked " + what + " again");
                return true;
            }
        } catch (IOException e) {
            logError("Could not unpack " + what + ": " + e);
        }
        logWarning("The " + area.id() + " area came from a pack and " + what
                + " cannot be used, so it is made again from the seed. It will not be the land the area was made with.");
        return false;
    }

    /**
     * Opens a template file if it exists and matches the current settings.
     * @return the template, or null if it has to be built
     */
    private Template openTemplate(File file, Gson gson, int size, long seed) {
        if (!file.exists()) {
            return null;
        }
        try {
            Template template = new Template(file, gson, this::logError);
            if (template.getSize() == size && template.getSeed() == seed) {
                return template;
            }
            log(file + " was built with a different seed or area radius, so it will be rebuilt");
            template.close();
        } catch (IOException e) {
            logError("Could not read " + file + ", so it will be rebuilt: " + e.getMessage());
        }
        return null;
    }

    private void close(@Nullable Template template) {
        if (template != null) {
            try {
                template.close();
            } catch (IOException e) {
                logError("Could not close a template: " + e.getMessage());
            }
        }
    }

    /**
     * Gives an area its land while the server is running. The land the area had before, if
     * any, is closed.
     * @param area area
     * @param env environment
     * @param file a finished template file
     * @throws IOException if the file cannot be read
     */
    public void setLand(Area area, Environment env, File file) throws IOException {
        close(areas.setTemplate(area, env, readTemplate(file)));
        // The biome boxes start in may be another one now
        if (advManager != null) {
            advManager.getStartBiome().clear();
        }
        if (hints != null) {
            hints.clear();
        }
    }

    /**
     * Closes the land of an area so that its files can be replaced.
     * @param area area
     */
    public void clearLand(Area area) {
        areas.removeTemplates(area).forEach(this::close);
    }

    /**
     * @param file a template file
     * @return the land in the file
     * @throws IOException if the file cannot be read
     */
    public Template readTemplate(File file) throws IOException {
        return new Template(file, templateGson(), this::logError);
    }

    /**
     * @return gson that can read and write the blocks and entities of a template
     */
    public Gson templateGson() {
        return new GsonBuilder().excludeFieldsWithoutExposeAnnotation().enableComplexMapKeySerialization()
                .disableHtmlEscaping().registerTypeAdapterFactory(new BentoboxTypeAdapterFactory(getPlugin()))
                .create();
    }

    /**
     * Makes the generators of an area's seed worlds known, so that world management plugins
     * can load them and the area's land can be rebuilt later.
     * @param area area
     */
    public void registerSeedGenerators(Area area) {
        String worldName = settings.getWorldName().toLowerCase(Locale.ENGLISH);
        SeedBiomeGenerator normal = new SeedBiomeGenerator(this, area.biomes(), area.centreX(), area.centreZ());
        normal.setPatches(areas.getPatches(area.id(), Environment.NORMAL));
        NetherSeedBiomeGenerator nether = new NetherSeedBiomeGenerator(this, area.biomes(), area.netherCentreX(),
                area.netherCentreZ());
        nether.setPatches(areas.getPatches(area.id(), Environment.NETHER));
        generatorMaps.put(area.seedWorldName(worldName, false),
                new BoxedSeedChunkGenerator(this, Environment.NORMAL, normal));
        generatorMaps.put(area.seedWorldName(worldName, true),
                new BoxedSeedChunkGenerator(this, Environment.NETHER, nether));
        // The End is the game's own: the main island with nothing changed
        generatorMaps.put(area.seedWorldName(worldName, Environment.THE_END),
                new BoxedSeedChunkGenerator(this, Environment.THE_END));
    }

    /**
     * @return the cleaner that puts the land of deleted boxes back
     */
    public BoxCleaner getBoxCleaner() {
        return boxCleaner;
    }

    /**
     * @return the areas that boxes can be made in
     */
    public AreaManager getAreas() {
        return areas;
    }

    /**
     * @return the advancements that come with Boxed, or null if Boxed has not been enabled
     */
    public BuiltInAdvancements getBuiltIn() {
        return builtIn;
    }

    /**
     * @return the workshop, where admins make new areas
     */
    public WorkshopManager getWorkshop() {
        return workshop;
    }

    /**
     * Gets the area that a chunk of the game world is in.
     * @param chunkZ chunk z in the game world
     * @return the area
     */
    public Area getAreaAt(int chunkZ) {
        return areas.getAreaAtRow(AbstractBoxedChunkGenerator.rowCalc(chunkZ, worldGen.getSize()));
    }

    /**
     * Gets the land that the boxes at a chunk of the game world are made from.
     * @param env environment
     * @param chunkZ chunk z in the game world
     * @return the template, or null if there is none
     */
    @Nullable
    public Template getTemplate(Environment env, int chunkZ) {
        return areas.getTemplate(getAreaAt(chunkZ), env);
    }

    /**
     * Gets the land for a chunk of the game world.
     * @param env environment
     * @param chunkX chunk x in the game world
     * @param chunkZ chunk z in the game world
     * @return the chunk, or null if there is none
     */
    @Nullable
    public TemplateChunk getTemplateChunk(Environment env, int chunkX, int chunkZ) {
        Template template = getTemplate(env, chunkZ);
        return template == null ? null : template.getChunk(worldGen.repeatCalc(chunkX), worldGen.repeatCalc(chunkZ));
    }

    /**
     * Gets the middle of the box position that a location is in. Box positions are a fixed
     * grid, so this works whether or not anyone has a box there.
     * @param location a location in the game world
     * @return the middle of the box position, at the same height as the location
     */
    public Location getBoxCentre(Location location) {
        int pitch = worldGen.getSize() * 2 * 16;
        int x = Math.floorDiv(location.getBlockX() + pitch / 2, pitch) * pitch;
        int z = Math.floorDiv(location.getBlockZ() + pitch / 2, pitch) * pitch;
        return new Location(location.getWorld(), x, location.getBlockY(), z);
    }

    /**
     * Gets the file that lists the structures placed in new boxes of the area at a location.
     * @param location a location in the game world
     * @return the area's structures file, which may not exist yet
     */
    public File getStructuresFile(Location location) {
        return new File(getDataFolder(), getAreaAt(location.getBlockZ() >> 4).structures());
    }

    /**
     * Boxes are placed in the area that matches the blueprint bundle the player picked. The
     * box is refused if the area is closed or the player has not unlocked it.
     */
    @Override
    public NewIslandLocationStrategy getNewIslandLocationStrategy(User user, String blueprintBundle,
            Island oldIsland) throws IOException {
        return new AreaLocationStrategy(this, new AreaRules(this).check(user, blueprintBundle, oldIsland));
    }

    /**
     * Areas that are closed or not built yet are not offered to players. Areas a player has
     * not unlocked, or already has a box in, are shown but cannot be picked.
     */
    @Override
    public BundleAvailability getBundleAvailability(User user, BlueprintBundle bundle, Island oldIsland) {
        return new AreaRules(this).availability(user, bundle.getUniqueId(), oldIsland);
    }

    /**
     * Boxed only plays properly when its helper addons are set up a certain way, so it asks
     * them for that instead of leaving it to the admin. The admin can refuse in each addon's
     * config.
     */
    @Override
    public Map<String, Object> getRequestedSettings(String addonName) {
        return switch (addonName) {
        // Advancements grow the box, so they must not come in from other worlds, and each of a
        // player's boxes needs its own. A box needs its own inventory too, or the items
        // from one box would earn the item advancements of the next straight away.
        case "InvSwitcher" -> Map.of("options.advancements", true, "options.islands.active", true,
                "options.islands.advancements", true, "options.islands.inventory", true);
        // The game is the box, so players must not be able to walk out of it
        case "Border" -> Map.of("return-teleport", true);
        default -> Map.of();
        };
    }

    /**
     * A player has at most one box in an area, so a box with no name is listed by its area:
     * the display name of the area's blueprint bundle, or the area's name if it has none.
     */
    @Override
    public String getIslandLabel(User user, Island island) {
        Area area = getAreaAt(island.getCenter().getBlockZ() >> 4);
        BlueprintBundle bundle = getPlugin().getBlueprintsManager().getBlueprintBundles(this).get(area.id());
        return bundle == null || bundle.getDisplayName() == null || bundle.getDisplayName().isBlank() ? area.id()
                : bundle.getDisplayName();
    }

    /**
     * @param area area
     * @return the folder that holds the area's templates
     */
    public File getAreaFolder(Area area) {
        return new File(getDataFolder(), AREAS_FOLDER + File.separator + area.id());
    }

    /**
     * Asks for the land of an area to be built again the next time the server starts.
     * @param area area
     * @param regenerate true to also throw away the area's seed worlds, so that changes to
     *                   its seed or biomes take effect. False rebuilds from the seed worlds
     *                   as they are, which keeps any changes made to them by hand.
     * @return true if the request was saved
     */
    public boolean requestRebuild(Area area, boolean regenerate) {
        File marker = new File(getAreaFolder(area), REBUILD_MARKER);
        try {
            Files.createDirectories(marker.getParentFile().toPath());
            Files.writeString(marker.toPath(), regenerate ? REGENERATE : "");
            return true;
        } catch (IOException e) {
            logError("Could not save rebuild request for area " + area.id() + ": " + e.getMessage());
            return false;
        }
    }

    /**
     * Acts on a rebuild request left by {@link #requestRebuild(Area, boolean)}: removes the
     * area's templates so that they are built again.
     * @return true if the seed worlds must be thrown away too
     */
    private boolean checkRebuildRequest(Area area) {
        File marker = new File(getAreaFolder(area), REBUILD_MARKER);
        if (!marker.exists()) {
            return false;
        }
        boolean regenerate = false;
        try {
            regenerate = REGENERATE.equals(Files.readString(marker.toPath()).strip());
            for (Environment env : Environment.values()) {
                Files.deleteIfExists(getTemplateFile(area, env).toPath());
            }
            Files.delete(marker.toPath());
            log("The land of the " + area.id() + " area will be rebuilt as requested.");
        } catch (IOException e) {
            logError("Could not act on the rebuild request for area " + area.id() + ": " + e.getMessage());
        }
        return regenerate;
    }

    /**
     * Throws away a seed world and makes it again from nothing.
     * @return the new seed world, or null if it could not be made
     */
    private World regenerateSeedWorld(World seedWorld, WorldCreator creator) {
        File folder = seedWorld.getWorldFolder();
        // Be very sure this is a seed world before deleting anything
        if (!folder.getName().startsWith("seed") || !Bukkit.unloadWorld(seedWorld, false)) {
            logError("Could not regenerate seed world " + seedWorld.getName() + ". Using it as it is.");
            return seedWorld;
        }
        try (Stream<Path> files = Files.walk(folder.toPath())) {
            for (Path path : files.sorted(Comparator.reverseOrder()).toList()) {
                Files.delete(path);
            }
        } catch (IOException e) {
            logError("Could not delete seed world " + folder + ": " + e.getMessage());
        }
        return creator.createWorld();
    }

    /**
     * Registers a world with world management plugins
     *
     * @param world the World to register
     */
    private void registerToWorldManagementPlugins(@NonNull World world) {
        if (getPlugin().getHooks() != null) {
            for (Hook hook : getPlugin().getHooks().getHooks()) {
                if (hook instanceof final WorldManagementHook worldManagementHook) {
                    if (Bukkit.isPrimaryThread()) {
                        worldManagementHook.registerWorld(world, true);
                    } else {
                        Bukkit.getScheduler().runTask(getPlugin(), () -> worldManagementHook.registerWorld(world, true));
                    }
                }
            }
        }
    }

    /**
     * Get the chunk generator for a Boxed world
     * @param env - nether, normal, or end
     * @return the chunkGenerator for the environment
     */
    public AbstractBoxedChunkGenerator getChunkGenerator(Environment env) {
        return switch (env) {
        case NETHER -> netherGen;
        case THE_END -> endGen;
        default -> worldGen;
        };
    }

    /**
     * Gets a world or generates a new world if it does not exist
     * @param worldName2 - the overworld name
     * @param env - the environment
     * @return world loaded or generated
     */
    private World getWorld(String worldName2, Environment env) {
        // Set world name
        worldName2 = env.equals(World.Environment.NETHER) ? worldName2 + NETHER : worldName2;
        worldName2 = env.equals(World.Environment.THE_END) ? worldName2 + THE_END : worldName2;
        boxedBiomeProvider = new BoxedBiomeGenerator(this);
        World w = WorldCreator
                .name(worldName2)
                .generator(getChunkGenerator(env))
                .environment(env)
                .seed(settings.getSeed())
                .createWorld();
        // Set spawn rates
        if (w != null) {
            setSpawnRates(w);
        }
        // Store main generators
        generatorMap.put(w, getChunkGenerator(env));
        return w;

    }

    /**
     * @return the boxedBiomeProvider
     */
    public BiomeProvider getBoxedBiomeProvider() {
        return boxedBiomeProvider;
    }

    private void setSpawnRates(World w) {
        if (getSettings().getSpawnLimitMonsters() > 0) {
            w.setSpawnLimit(SpawnCategory.MONSTER, getSettings().getSpawnLimitMonsters());
        }
        if (getSettings().getSpawnLimitAmbient() > 0) {
            w.setSpawnLimit(SpawnCategory.AMBIENT, getSettings().getSpawnLimitAmbient());
        }
        if (getSettings().getSpawnLimitAnimals() > 0) {
            w.setSpawnLimit(SpawnCategory.ANIMAL, getSettings().getSpawnLimitAnimals());
        }
        if (getSettings().getSpawnLimitWaterAnimals() > 0) {
            w.setSpawnLimit(SpawnCategory.WATER_ANIMAL, getSettings().getSpawnLimitWaterAnimals());
        }
        if (getSettings().getTicksPerAnimalSpawns() > 0) {
            w.setTicksPerSpawns(SpawnCategory.ANIMAL, getSettings().getTicksPerAnimalSpawns());
        }
        if (getSettings().getTicksPerMonsterSpawns() > 0) {
            w.setTicksPerSpawns(SpawnCategory.MONSTER, getSettings().getTicksPerMonsterSpawns());
        }
    }

    @Override
    public WorldSettings getWorldSettings() {
        return getSettings();
    }

    @Override
    public @Nullable ChunkGenerator getDefaultWorldGenerator(String worldName, String id) {
        for (Entry<String, ChunkGenerator> en : generatorMaps.entrySet()) {
            if (en.getKey().equalsIgnoreCase(worldName)) {
                return en.getValue();
            }
        }
        return null;
    }

    @Override
    public void saveWorldSettings() {
        if (settings != null) {
            configObject.saveConfigObject(settings);
        }
    }

    /* (non-Javadoc)
     * @see world.bentobox.bentobox.api.addons.Addon#allLoaded()
     */
    @Override
    public void allLoaded() {
        // Save settings. This will occur after all addons have loaded
        this.saveWorldSettings();
        // Register generators for worlds with multiverse etc.
        this.log("Registering Boxed worlds with other plugins (if applicable)...");
        generatorMap.keySet().forEach(this::registerToWorldManagementPlugins);
        forgetMissingEndBlueprints();
    }

    /**
     * Boxed's bundles used to name an End blueprint that does not exist, which did no harm
     * while there was no End. Nothing is pasted in the End, so the name is taken out of any
     * bundle that still has it. An End blueprint that an admin has really made is left alone.
     */
    private void forgetMissingEndBlueprints() {
        BlueprintsManager manager = getPlugin().getBlueprintsManager();
        if (manager == null) {
            return;
        }
        manager.getBlueprintBundles(this).values().forEach(bundle -> {
            String name = bundle.getBlueprint(Environment.THE_END);
            if (name != null && !manager.getBlueprints(this).containsKey(name)) {
                bundle.clearBlueprint(Environment.THE_END);
                manager.saveBlueprintBundle(this, bundle);
                log("Took the End blueprint '" + name + "', which does not exist, out of blueprint bundle "
                        + bundle.getUniqueId());
            }
        });
    }

    /**
     * @return what tells players the next thing their box can do
     */
    public HintManager getHints() {
        return hints;
    }

    /**
     * @return what sends a trader to a box that is stuck
     */
    public TraderManager getTraders() {
        return traders;
    }

    /**
     * @return the advManager
     */
    public AdvancementsManager getAdvManager() {
        return advManager;
    }
}
