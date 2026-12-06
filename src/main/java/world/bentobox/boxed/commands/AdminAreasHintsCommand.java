package world.bentobox.boxed.commands;

import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

import org.bukkit.Bukkit;

import world.bentobox.bentobox.api.commands.CompositeCommand;
import world.bentobox.bentobox.api.localization.TextVariables;
import world.bentobox.bentobox.api.user.User;
import world.bentobox.bentobox.util.Util;
import world.bentobox.boxed.Boxed;
import world.bentobox.boxed.areas.Area;
import world.bentobox.boxed.reach.GrowthSimulator.Blocked;
import world.bentobox.boxed.reach.Hints;

/**
 * Lists the hints a new box of an area would be given if its players did each one and asked
 * again, and says where the hints run out. This is the way players are led through the
 * area, so it shows an admin where a box gets stuck.
 *
 * @author tastybento
 */
public class AdminAreasHintsCommand extends CompositeCommand {

    private static final String PREFIX = "boxed.commands.boxadmin.areas.hints.";
    private static final String SIZE = "[size]";
    /**
     * How many hints are listed from the start and from the end
     */
    static final int SHOWN = 12;

    /**
     * @param parent the areas command
     */
    public AdminAreasHintsCommand(CompositeCommand parent) {
        super(parent, "hints");
    }

    @Override
    public void setup() {
        this.setPermission("admin.areas.hints");
        this.setOnlyPlayer(false);
        this.setParametersHelp(PREFIX + "parameters");
        this.setDescription(PREFIX + "description");
    }

    @Override
    public boolean execute(User user, String label, List<String> args) {
        if (args.size() != 1) {
            this.showHelp(this, user);
            return false;
        }
        Boxed addon = getAddon();
        Area area = addon.getAreas().getArea(args.get(0).toLowerCase(Locale.ENGLISH));
        CompletableFuture<Hints> land = area == null ? null : addon.getHints().of(area);
        if (land == null) {
            user.sendMessage(PREFIX + "unknown-area", "[areas]",
                    String.join(", ", addon.getAreas().getAreas().stream().map(Area::id).toList()));
            return false;
        }
        user.sendMessage(PREFIX + "started", TextVariables.NAME, area.id());
        int start = Math.max(1, addon.getSettings().getIslandProtectionRange());
        land.whenComplete((hints, error) -> Bukkit.getScheduler().runTask(getPlugin(), () -> {
            if (hints == null) {
                addon.logError("Could not look at the land of area " + area.id() + ": " + error);
                user.sendMessage(PREFIX + "failed");
            } else {
                report(user, hints, start);
            }
        }));
        return true;
    }

    private void report(User user, Hints hints, int start) {
        Set<String> earned = new HashSet<>();
        List<Hints.Step> steps = hints.path(start, earned);
        // The first few and the last few say most: how a box begins and where it stops
        boolean cut = steps.size() > SHOWN * 2;
        for (int i = 0; i < steps.size(); i++) {
            if (cut && i == SHOWN) {
                user.sendMessage(PREFIX + "more", TextVariables.NUMBER, String.valueOf(steps.size() - SHOWN * 2));
            }
            if (!cut || i < SHOWN || i >= steps.size() - SHOWN) {
                Hints.Step step = steps.get(i);
                user.sendMessage(PREFIX + "step", TextVariables.NUMBER, String.valueOf(i + 1), SIZE,
                        String.valueOf(step.size()), TextVariables.NAME, step.advancement(), "[score]",
                        String.valueOf(step.score()));
            }
        }
        int size = steps.isEmpty() ? start : steps.get(steps.size() - 1).size() + steps.get(steps.size() - 1).score();
        Optional<Blocked> nearest = hints.nearest(size, earned);
        if (nearest.isPresent()) {
            user.sendMessage(PREFIX + "stuck", TextVariables.NUMBER, String.valueOf(steps.size()), SIZE,
                    String.valueOf(size), TextVariables.NAME, nearest.get().advancement(), "[needs]",
                    String.join("; ", nearest.get().missing()));
        } else {
            user.sendMessage(PREFIX + "done", TextVariables.NUMBER, String.valueOf(steps.size()), SIZE,
                    String.valueOf(size));
        }
    }

    @Override
    public Optional<List<String>> tabComplete(User user, String alias, List<String> args) {
        if (AdminAreasCommand.parameter(this, args) == 1) {
            return Optional.of(Util.tabLimit(this.<Boxed>getAddon().getAreas().getAreas().stream().map(Area::id).toList(),
                    args.get(args.size() - 1)));
        }
        return Optional.empty();
    }
}
