package world.bentobox.boxed.commands;

import java.util.Map;
import java.util.EnumMap;
import java.util.Comparator;
import java.io.File;
import java.util.ArrayList;
import java.io.IOException;
import java.nio.file.Files;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.World.Environment;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerTeleportEvent.TeleportCause;

import world.bentobox.bentobox.api.commands.CompositeCommand;
import world.bentobox.bentobox.api.localization.TextVariables;
import world.bentobox.bentobox.api.user.User;
import world.bentobox.bentobox.blueprints.dataobjects.BlueprintBundle;
import world.bentobox.bentobox.managers.BlueprintsManager;
import world.bentobox.bentobox.util.Util;
import org.eclipse.jdt.annotation.Nullable;
import world.bentobox.boxed.reach.CheckDigest;
import world.bentobox.boxed.reach.LandSurvey;
import world.bentobox.boxed.reach.StartOre;
import world.bentobox.boxed.workshop.AreaMaker;
import world.bentobox.boxed.workshop.StartVein;
import world.bentobox.boxed.workshop.Workshop;
import world.bentobox.boxed.Boxed;
import world.bentobox.boxed.areas.Area;
import world.bentobox.boxed.areas.AreaLocationStrategy;
import world.bentobox.boxed.generators.template.Template;
import world.bentobox.boxed.reach.AreaCheck;
import world.bentobox.boxed.reach.ReachReport;

/**
 * Admin command that lists the areas. Its sub-commands visit an area, make a new one and
 * ask for an area's land to be rebuilt.
 *
 * @author tastybento
 */
public class AdminAreasCommand extends CompositeCommand {

    private static final String PREFIX = "boxed.commands.boxadmin.areas.";

    private static final String UNKNOWN_AREA = PREFIX + "unknown-area";

    public AdminAreasCommand(CompositeCommand parent) {
        super(parent, "areas");
    }

    @Override
    public void setup() {
        this.setPermission("admin.areas");
        this.setOnlyPlayer(false);
        this.setDescription(PREFIX + "description");
        new Tp(this);
        new Rebuild(this);
        new Clean(this);
        new Check(this);
        new AdminAreasFindCommand(this);
        new AdminAreasEditCommand(this);
        new AdminAreasSpotsCommand(this);
        new AdminAreasMakeCommand(this);
        new AdminAreasBiomeCommand(this);
        new AdminAreasStructuresCommand(this);
        new AdminAreasBlueprintCommand(this);
        new AdminAreasStartCommand(this);
        new AdminAreasChainCommand(this);
        new AdminAreasExportCommand(this);
        new AdminAreasHintsCommand(this);
    }

    @Override
    public boolean execute(User user, String label, List<String> args) {
        if (!args.isEmpty()) {
            this.showHelp(this, user);
            return false;
        }
        Boxed addon = getAddon();
        user.sendMessage(PREFIX + "header");
        for (Area area : addon.getAreas().getAreas()) {
            long boxes = addon.getOverWorld() == null ? 0 : addon.getIslands().getIslands(addon.getOverWorld()).stream()
                    .filter(i -> i.getOwner() != null)
                    .filter(i -> addon.getAreaAt(i.getCenter().getBlockZ() >> 4).equals(area)).count();
            user.sendMessage(PREFIX + "entry", TextVariables.NAME, area.id(), "[row]", String.valueOf(area.row()),
                    "[seed]", String.valueOf(area.seed()), TextVariables.NUMBER, String.valueOf(boxes));
            if (!area.enabled()) {
                user.sendMessage(PREFIX + "entry-closed");
            }
            if (area.requires() != null) {
                Area required = addon.getAreas().getArea(area.requires());
                user.sendMessage(PREFIX + "entry-requires", TextVariables.NAME, area.requires(), TextVariables.NUMBER,
                        String.valueOf(required == null ? 0 : required.unlockSize()));
            }
        }
        return true;
    }

    /**
     * Works out which parameter of a command is being typed. BentoBox gives tab completion
     * everything typed after the top command, so the labels of the commands on the way down
     * (for example "areas" and "find") come before the parameters.
     * @param command the command being completed
     * @param args everything typed after the top command
     * @return 1 for the first parameter, 2 for the second and so on
     */
    static int parameter(CompositeCommand command, List<String> args) {
        int labels = 0;
        for (CompositeCommand c = command; c.getParent() != null; c = c.getParent()) {
            labels++;
        }
        return args.size() - labels;
    }

    /**
     * Makes the blueprint bundle that players pick to get a box in an area, if there is not
     * one already. It starts with the same blueprints as an existing bundle. The default
     * bundle is not always called "default", so the first bundle that has an overworld
     * blueprint is used.
     * @param addon Boxed
     * @param name name of the area
     */
    public static void createBundle(Boxed addon, String name) {
        BlueprintsManager manager = addon.getPlugin().getBlueprintsManager();
        if (manager.getBlueprintBundles(addon).containsKey(name)) {
            return;
        }
        BlueprintBundle source = manager.getBlueprintBundles(addon).values().stream()
                .filter(b -> b.getBlueprint(World.Environment.NORMAL) != null)
                .min(Comparator.comparingInt(BlueprintBundle::getSlot)).orElse(null);
        BlueprintBundle bundle = new BlueprintBundle();
        bundle.setUniqueId(name);
        bundle.setDisplayName(Util.prettifyText(name));
        bundle.setDescription(List.of("A box in the " + Util.prettifyText(name) + " area"));
        Map<World.Environment, String> blueprints = new EnumMap<>(World.Environment.class);
        // A map, because a box is land to explore
        bundle.setIcon(org.bukkit.Material.FILLED_MAP);
        if (source != null) {
            for (World.Environment env : World.Environment.values()) {
                // Nothing is pasted in the End: its land is the whole of it
                if (env != World.Environment.THE_END && source.getBlueprint(env) != null) {
                    blueprints.put(env, source.getBlueprint(env));
                }
            }
        } else {
            // The blueprints that come with Boxed
            blueprints.put(World.Environment.NORMAL, "island");
            blueprints.put(World.Environment.NETHER, "nether");
        }
        bundle.setBlueprints(blueprints);
        bundle.setSlot(manager.getBlueprintBundles(addon).size());
        manager.addBlueprintBundle(addon, bundle);
        manager.saveBlueprintBundle(addon, bundle);
    }

    private static Optional<List<String>> areaNames(Boxed addon, List<String> args) {
        if (args.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(Util.tabLimit(addon.getAreas().getAreas().stream().map(Area::id).toList(),
                args.get(args.size() - 1)));
    }

    /**
     * Teleports the admin to the land of an area, at the spot where its next box will go, so
     * the land can be looked at and structures placed before any player has a box there.
     * Admins who cannot walk outside the border are put in spectator mode.
     */
    static class Tp extends CompositeCommand {

        Tp(CompositeCommand parent) {
            super(parent, "tp");
        }

        @Override
        public void setup() {
            this.setPermission("admin.areas.tp");
            this.setOnlyPlayer(true);
            this.setParametersHelp(PREFIX + "tp.parameters");
            this.setDescription(PREFIX + "tp.description");
        }

        @Override
        public boolean execute(User user, String label, List<String> args) {
            if (args.size() != 1) {
                this.showHelp(this, user);
                return false;
            }
            Boxed addon = getAddon();
            Area area = addon.getAreas().getArea(args.get(0).toLowerCase(Locale.ENGLISH));
            if (area == null) {
                user.sendMessage(UNKNOWN_AREA);
                return false;
            }
            World world = addon.getOverWorld();
            Location spot = new AreaLocationStrategy(addon, area).peekNextLocation(world);
            user.sendMessage(PREFIX + "tp.teleporting", TextVariables.NAME, area.id());
            // Load the chunk first so the highest block is known
            world.getChunkAtAsync(spot).thenRun(() -> {
                Location to = world.getHighestBlockAt(spot).getLocation().add(0.5, 1, 0.5);
                // Players are kept inside boxes by the Border addon, and there is no box here.
                // Those who can walk outside the border keep their game mode. Anyone else is
                // made a spectator, which Border leaves alone.
                Player player = user.getPlayer();
                boolean free = player.isOp() || player.hasPermission(getPermissionPrefix() + "border.bypass");
                if (!free && player.getGameMode() != GameMode.SPECTATOR) {
                    player.setGameMode(GameMode.SPECTATOR);
                    user.sendMessage(PREFIX + "tp.spectator");
                }
                Util.teleportAsync(user.getPlayer(), to, TeleportCause.COMMAND);
            });
            return true;
        }

        @Override
        public Optional<List<String>> tabComplete(User user, String alias, List<String> args) {
            return areaNames(getAddon(), args);
        }
    }

    /**
     * Asks for the land of an area to be built again when the server next starts.
     */
    static class Rebuild extends CompositeCommand {

        private static final String REGENERATE = "regenerate";

        Rebuild(CompositeCommand parent) {
            super(parent, "rebuild");
        }

        @Override
        public void setup() {
            this.setPermission("admin.areas.rebuild");
            this.setOnlyPlayer(false);
            this.setParametersHelp(PREFIX + "rebuild.parameters");
            this.setDescription(PREFIX + "rebuild.description");
        }

        @Override
        public boolean execute(User user, String label, List<String> args) {
            if (args.isEmpty() || args.size() > 2 || (args.size() == 2 && !REGENERATE.equalsIgnoreCase(args.get(1)))) {
                this.showHelp(this, user);
                return false;
            }
            Boxed addon = getAddon();
            Area area = addon.getAreas().getArea(args.get(0).toLowerCase(Locale.ENGLISH));
            if (area == null) {
                user.sendMessage(UNKNOWN_AREA);
                return false;
            }
            boolean regenerate = args.size() == 2;
            if (!addon.requestRebuild(area, regenerate)) {
                user.sendMessage(PREFIX + "rebuild.failed");
                return false;
            }
            user.sendMessage(PREFIX + (regenerate ? "rebuild.success-regenerate" : "rebuild.success"),
                    TextVariables.NAME, area.id());
            return true;
        }

        @Override
        public Optional<List<String>> tabComplete(User user, String alias, List<String> args) {
            if (parameter(this, args) == 2) {
                return Optional.of(Util.tabLimit(List.of(REGENERATE), args.get(args.size() - 1)));
            }
            return areaNames(getAddon(), args);
        }
    }

    /**
     * Puts the land of a box position back the way the area's template has it. Useful after
     * trying out structures in a position nobody has a box in.
     */
    static class Clean extends CompositeCommand {

        Clean(CompositeCommand parent) {
            super(parent, "clean");
        }

        @Override
        public void setup() {
            this.setPermission("admin.areas.clean");
            this.setOnlyPlayer(false);
            this.setParametersHelp(PREFIX + "clean.parameters");
            this.setDescription(PREFIX + "clean.description");
        }

        @Override
        public boolean execute(User user, String label, List<String> args) {
            Boxed addon = getAddon();
            Location location;
            if (args.isEmpty() && user.isPlayer() && addon.inWorld(user.getLocation())) {
                location = user.getLocation();
            } else if (args.size() == 2 && Util.isInteger(args.get(0), true) && Util.isInteger(args.get(1), true)) {
                location = new Location(addon.getOverWorld(), Integer.parseInt(args.get(0)), 0,
                        Integer.parseInt(args.get(1)));
            } else {
                this.showHelp(this, user);
                return false;
            }
            Location centre = addon.getBoxCentre(location);
            if (!addon.getBoxCleaner().clean(location)) {
                user.sendMessage(PREFIX + "clean.in-use");
                return false;
            }
            user.sendMessage(PREFIX + "clean.success", TextVariables.XYZ, centre.getBlockX() + "," + centre.getBlockZ());
            return true;
        }
    }

    /**
     * Writes the full report of a check, and the curve on its own for a spreadsheet or a chart.
     * @param addon Boxed
     * @param folder folder to write into
     * @param name what was checked
     * @param outcome the check
     * @return the report file, or null if it could not be written
     */
    @Nullable
    public static File writeReport(Boxed addon, File folder, String name, AreaCheck.Outcome outcome) {
        File report = new File(folder, "reachability.txt");
        try {
            Files.createDirectories(folder.toPath());
            int start = Math.max(1, addon.getSettings().getIslandProtectionRange());
            List<String> lines = new ArrayList<>(ReachReport.lines(name, outcome.survey(), outcome.result(),
                    outcome.bounty(), outcome.fromBounty()));
            lines.add("");
            lines.add("== Where a box would run dry ==");
            List<String> dry = ReachReport.dryPoints(outcome.curve(), start);
            lines.addAll(dry.isEmpty() ? List.of("  nowhere: there is always something within reach")
                    : dry.stream().map(d -> "  " + d).toList());
            Files.write(report.toPath(), lines);
            Files.write(new File(folder, "reach-curve.csv").toPath(), ReachReport.curveLines(outcome.curve()));
            return report;
        } catch (IOException e) {
            addon.logError("Could not write " + report + ": " + e.getMessage());
            return null;
        }
    }

    /**
     * Says what a check found in a few lines: how far the box grows, how many of the points
     * are within reach and what the rest are short of.
     * @param user who to tell
     * @param digest the check in numbers
     * @param label the admin command, for the hints
     */
    static void sendDigest(User user, CheckDigest digest, String label) {
        user.sendMessage(PREFIX + "check.points", "[earned]", String.valueOf(digest.earnedPoints()), "[total]",
                String.valueOf(digest.totalPoints()), TextVariables.NUMBER, String.valueOf(digest.percent()));
        user.sendMessage(PREFIX + (digest.finalSize() >= digest.maxSize() ? "check.fills" : "check.stops"), "[size]",
                String.valueOf(digest.finalSize()), "[max]", String.valueOf(digest.maxSize()));
        for (CheckDigest.Lack lack : CheckDigest.Lack.values()) {
            if (digest.count(lack) > 0) {
                user.sendMessage(PREFIX + "check.lack." + lack.name().toLowerCase(Locale.ENGLISH), TextVariables.NUMBER,
                        String.valueOf(digest.count(lack)), TextVariables.LABEL, label);
            }
        }
    }

    /**
     * Says how much ore a small box has under it, and warns when it is little: the check
     * can find that a box fills its land in the end while its player is stuck at the start.
     * @param user who to tell
     * @param survey what the land holds at each box size, or null if it is not known
     */
    static void sendOre(User user, @Nullable LandSurvey survey) {
        if (survey == null) {
            return;
        }
        StartOre ore = StartOre.of(survey);
        user.sendMessage(PREFIX + (ore.isShort() ? "check.ore-short" : "check.ore"), "[iron]",
                ore.iron1() + ", " + ore.iron2() + ", " + ore.iron4() + ", " + ore.iron8(), "[coal]",
                String.valueOf(ore.coal()), "[size]", String.valueOf(StartOre.SIZE));
    }

    /**
     * Says that ore was put under the start of the area being worked on, if any was.
     * @param user who to tell
     * @param added what was added, or null if nothing was
     */
    static void sendOreAdded(User user, StartVein.@Nullable Added added) {
        if (added != null && added.any()) {
            user.sendMessage(PREFIX + "check.ore-added", "[iron]", String.valueOf(added.iron()), "[coal]",
                    String.valueOf(added.coal()));
        }
    }

    /**
     * Plays out how a box grows. With the name of an area it checks that area. With no name
     * it checks the area being worked on, at the place that is picked, as it stands now.
     */
    static class Check extends CompositeCommand {

        private AreaMaker maker;

        Check(CompositeCommand parent) {
            super(parent, "check");
        }

        @Override
        public void setup() {
            this.setPermission("admin.areas.check");
            this.setOnlyPlayer(false);
            this.setParametersHelp(PREFIX + "check.parameters");
            this.setDescription(PREFIX + "check.description");
        }

        /**
         * For tests
         * @param maker the maker to use
         */
        void setMaker(AreaMaker maker) {
            this.maker = maker;
        }

        @Override
        public boolean execute(User user, String label, List<String> args) {
            Boxed addon = getAddon();
            if (args.size() > 1) {
                this.showHelp(this, user);
                return false;
            }
            if (args.isEmpty()) {
                return checkWorkshop(user);
            }
            Area area = addon.getAreas().getArea(args.get(0).toLowerCase(Locale.ENGLISH));
            Template normal = area == null ? null : addon.getAreas().getTemplate(area, Environment.NORMAL);
            if (area == null || normal == null) {
                user.sendMessage(PREFIX + "check.unknown-area", TextVariables.LABEL, getTopLabel(), "[areas]",
                        String.join(", ", addon.getAreas().getAreas().stream().map(Area::id).toList()));
                return false;
            }
            Template nether = addon.getAreas().getTemplate(area, Environment.NETHER);
            // Everything is read on the main thread. Only the survey of the land runs off it.
            AreaCheck check = new AreaCheck(addon, normal, nether, area.structures(), area);
            user.sendMessage(PREFIX + "check.started", TextVariables.NAME, area.id());
            Bukkit.getScheduler().runTaskAsynchronously(getPlugin(), () -> {
                AreaCheck.Outcome outcome = check.run();
                File report = writeReport(addon, addon.getAreaFolder(area), area.id(), outcome);
                Bukkit.getScheduler().runTask(getPlugin(), () -> {
                    addon.log("Area " + area.id() + ": " + outcome.summary());
                    sendDigest(user, CheckDigest.of(outcome.result()), getTopLabel());
                    sendOre(user, outcome.survey());
                    user.sendMessage(PREFIX + "check.report", "[file]", report == null ? "-" : report.getPath());
                });
            });
            return true;
        }

        /**
         * Checks the area being worked on, where it stands.
         */
        private boolean checkWorkshop(User user) {
            Boxed addon = getAddon();
            if (maker == null) {
                maker = new AreaMaker(addon, addon.getWorkshop());
            }
            Workshop workshop = addon.getWorkshop().get().orElse(null);
            if (workshop == null) {
                user.sendMessage(PREFIX + "check.no-workshop", TextVariables.LABEL, getTopLabel());
                return false;
            }
            if (addon.getWorkshop().isBusy()) {
                user.sendMessage(PREFIX + "make.busy");
                return false;
            }
            if (!workshop.hasCentre(Environment.NORMAL)) {
                user.sendMessage(PREFIX + "make.no-centre", TextVariables.LABEL, getTopLabel());
                return false;
            }
            sendOreAdded(user, addon.getWorkshop().addStartOre());
            user.sendMessage(PREFIX + "check.started-here");
            maker.checkHere(percent -> {
                if (user.isPlayer()) {
                    user.getPlayer().sendActionBar(user.getTranslationAsComponent(PREFIX + "make.progress",
                            TextVariables.NUMBER, String.valueOf(percent)));
                }
            }).whenComplete((checked, error) -> {
                if (error != null) {
                    addon.logError("Could not check the area being worked on: " + error);
                    user.sendMessage(PREFIX + "make.failed");
                    return;
                }
                addon.log("The area being worked on: " + checked.outcome().summary());
                CheckDigest digest = CheckDigest.of(checked.outcome().result());
                sendDigest(user, digest, getTopLabel());
                sendOre(user, checked.outcome().survey());
                user.sendMessage(PREFIX + "check.report", "[file]",
                        checked.report() == null ? "-" : checked.report().getPath());
                user.sendMessage(PREFIX + "check.next", TextVariables.LABEL, getTopLabel());
            });
            return true;
        }

        @Override
        public Optional<List<String>> tabComplete(User user, String alias, List<String> args) {
            return areaNames(getAddon(), args);
        }
    }
}
