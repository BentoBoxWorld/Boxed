package world.bentobox.boxed.commands;

import java.io.IOException;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

import org.bukkit.Bukkit;

import world.bentobox.bentobox.api.commands.CompositeCommand;
import world.bentobox.bentobox.api.localization.TextVariables;
import world.bentobox.bentobox.api.user.User;
import world.bentobox.bentobox.util.Util;
import world.bentobox.boxed.Boxed;
import world.bentobox.boxed.areas.Area;
import world.bentobox.boxed.workshop.AreaExporter;

/**
 * Writes an area out as a pack that another server can add the same area from: its
 * settings, its structures, its blueprints and its land.
 *
 * @author tastybento
 */
public class AdminAreasExportCommand extends CompositeCommand {

    private static final String PREFIX = "boxed.commands.boxadmin.areas.export.";
    private static final String NO_BLUEPRINTS = "noblueprints";
    private AreaExporter exporter;
    private boolean running;

    /**
     * @param parent the areas command
     */
    public AdminAreasExportCommand(CompositeCommand parent) {
        super(parent, "export");
    }

    @Override
    public void setup() {
        this.setPermission("admin.areas.export");
        this.setOnlyPlayer(false);
        this.setParametersHelp(PREFIX + "parameters");
        this.setDescription(PREFIX + "description");
    }

    /**
     * @param exporter what writes the pack. For tests.
     */
    void setExporter(AreaExporter exporter) {
        this.exporter = exporter;
    }

    @Override
    public boolean execute(User user, String label, List<String> args) {
        if (args.isEmpty() || args.size() > 2
                || (args.size() == 2 && !NO_BLUEPRINTS.equalsIgnoreCase(args.get(1)))) {
            this.showHelp(this, user);
            return false;
        }
        Boxed addon = getAddon();
        Area area = addon.getAreas().getArea(args.get(0).toLowerCase(Locale.ENGLISH));
        if (area == null) {
            user.sendMessage("boxed.commands.boxadmin.areas.unknown-area");
            return false;
        }
        if (running) {
            user.sendMessage(PREFIX + "busy");
            return false;
        }
        if (exporter == null) {
            exporter = new AreaExporter(addon);
        }
        try {
            exporter.writeSettings(area, args.size() == 1);
        } catch (IOException e) {
            failed(user, area, e);
            return false;
        }
        running = true;
        user.sendMessage(PREFIX + "started", TextVariables.NAME, area.id());
        // Packing takes a few minutes, so it is done off the main thread
        Bukkit.getScheduler().runTaskAsynchronously(getPlugin(), () -> pack(user, area));
        return true;
    }

    private void pack(User user, Area area) {
        int[] last = { -1 };
        try {
            long bytes = exporter.packLand(area, percent -> {
                if (percent != last[0]) {
                    last[0] = percent;
                    Bukkit.getScheduler().runTask(getPlugin(), () -> showProgress(user, percent));
                }
            });
            Bukkit.getScheduler().runTask(getPlugin(), () -> {
                running = false;
                user.sendMessage(PREFIX + "done", TextVariables.NAME, area.id(), "[file]",
                        exporter.packFolder(area).getPath(), "[size]",
                        String.format(Locale.ENGLISH, "%.1f", bytes / 1048576D));
                user.sendMessage(PREFIX + "how");
            });
        } catch (IOException | RuntimeException e) {
            Bukkit.getScheduler().runTask(getPlugin(), () -> {
                running = false;
                failed(user, area, e);
            });
        }
    }

    private void showProgress(User user, int percent) {
        if (user.isPlayer() && user.isOnline()) {
            user.getPlayer().sendActionBar(user.getTranslationAsComponent(PREFIX + "progress", TextVariables.NUMBER,
                    String.valueOf(percent)));
        }
    }

    private void failed(User user, Area area, Exception e) {
        getAddon().logError("Could not pack area " + area.id() + ": " + e);
        user.sendMessage(PREFIX + "failed");
    }

    @Override
    public Optional<List<String>> tabComplete(User user, String alias, List<String> args) {
        int parameter = AdminAreasCommand.parameter(this, args);
        String last = args.isEmpty() ? "" : args.get(args.size() - 1);
        if (parameter == 1) {
            return Optional.of(Util.tabLimit(
                    this.<Boxed>getAddon().getAreas().getAreas().stream().map(Area::id).toList(), last));
        }
        return parameter == 2 ? Optional.of(Util.tabLimit(List.of(NO_BLUEPRINTS), last)) : Optional.empty();
    }
}
