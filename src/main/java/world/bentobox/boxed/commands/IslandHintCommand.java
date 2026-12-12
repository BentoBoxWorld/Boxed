package world.bentobox.boxed.commands;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.advancement.Advancement;

import io.papermc.paper.advancement.AdvancementDisplay;
import net.kyori.adventure.text.Component;
import world.bentobox.bentobox.api.commands.CompositeCommand;
import world.bentobox.bentobox.api.localization.TextVariables;
import world.bentobox.bentobox.api.user.User;
import world.bentobox.bentobox.database.objects.Island;
import world.bentobox.bentobox.util.Util;
import world.bentobox.boxed.Boxed;
import world.bentobox.boxed.advancements.HintManager;
import world.bentobox.boxed.advancements.HintManager.Answer;

/**
 * Tells a player the easiest advancement their box can earn as it is now. If there is
 * none, it says what the box is nearest to and what that lacks.
 *
 * @author tastybento
 */
public class IslandHintCommand extends CompositeCommand {

    private static final String PREFIX = "boxed.hint.";
    /**
     * The progress line is sent again this often, and this many more times
     */
    private static final long PROGRESS_TICKS = 20L;
    private static final int PROGRESS_REPEATS = 3;
    /**
     * Which of the general hints each player is given next
     */
    private final Map<UUID, Integer> turn = new HashMap<>();

    /**
     * @param parent the player command
     */
    public IslandHintCommand(CompositeCommand parent) {
        super(parent, "hint");
    }

    @Override
    public void setup() {
        this.setPermission("island.hint");
        this.setOnlyPlayer(true);
        this.setDescription(PREFIX + "description");
    }

    @Override
    public boolean execute(User user, String label, List<String> args) {
        Boxed addon = getAddon();
        Island island = addon.getAdvManager().getBox(user.getPlayer());
        if (island == null) {
            user.sendMessage("general.errors.no-island");
            return false;
        }
        HintManager hints = addon.getHints();
        if (!hints.isReady(island)) {
            // The land is still being looked at, which goes on by itself
            hints.prepare(island);
            general(user);
            // The game shows a line above the hotbar for about three seconds, so it is sent again to stay
            showProgress(user, hints, island);
            for (long delay = PROGRESS_TICKS; delay <= PROGRESS_TICKS * PROGRESS_REPEATS; delay += PROGRESS_TICKS) {
                Bukkit.getScheduler().runTaskLater(getPlugin(), () -> showProgress(user, hints, island), delay);
            }
            return true;
        }
        hints.ask(island).thenAccept(answer -> {
            if (user.isOnline()) {
                tell(user, addon, island, answer);
            }
        });
        return true;
    }

    /**
     * Gives a hint that is good for any box.
     */
    private void general(User user) {
        List<String> tips = user.getTranslation(PREFIX + "general").lines().filter(line -> !line.isBlank()).toList();
        if (!tips.isEmpty()) {
            int next = turn.merge(user.getUniqueId(), 1, Integer::sum);
            user.sendRawMessage(tips.get(next % tips.size()));
        }
    }

    /**
     * Says above the hotbar how far the look at the land has got.
     */
    private void showProgress(User user, HintManager hints, Island island) {
        if (user.isOnline()) {
            user.getPlayer().sendActionBar(user.getTranslationAsComponent(PREFIX + "progress", TextVariables.NUMBER,
                    String.valueOf(hints.getProgress(island))));
        }
    }

    private void tell(User user, Boxed addon, Island island, Answer answer) {
        switch (answer.kind()) {
        case HINT -> user.sendMessage(named(user, PREFIX + "try", answer.advancement(), TextVariables.NUMBER,
                String.valueOf(addon.getAdvManager().getScore(island, answer.advancement()))));
        case WAIT -> user.sendMessage(PREFIX + "wait", TextVariables.NUMBER, time(answer.seconds()));
        case STUCK -> {
            user.sendMessage(named(user, PREFIX + "stuck", answer.advancement(), "[needs]",
                    String.join("; ", answer.missing())));
            // A trader may have what the box lacks
            addon.getHints().stuck(island)
                    .ifPresent(stuck -> addon.getTraders().ask(user.getPlayer(), island, stuck));
        }
        case DONE -> user.sendMessage(PREFIX + "done");
        default -> user.sendMessage(PREFIX + "unknown");
        }
    }

    /**
     * Makes a message that names an advancement. The game's own advancements have titles
     * that only the player's game can translate, so the title and the description go into
     * the message as they are and not as text.
     */
    private Component named(User user, String reference, String advancement, String... variables) {
        NamespacedKey key = NamespacedKey.fromString(advancement);
        Advancement adv = key == null ? null : Bukkit.getAdvancement(key);
        AdvancementDisplay display = adv == null ? null : adv.getDisplay();
        // A name from the locale file goes before the advancement's own, as it does when one is earned
        String own = user.getTranslationOrNothing("boxed.advancements." + advancement);
        Component title;
        Component description = Component.empty();
        if (display == null) {
            title = Component.text(own.isEmpty() ? Util.prettifyText(advancement.substring(advancement.lastIndexOf('/') + 1)) : own);
        } else {
            title = own.isEmpty() ? display.title() : Component.text(own);
            description = display.description();
        }
        Component what = description;
        return user.getTranslationAsComponent(reference, variables)
                .replaceText(b -> b.matchLiteral(TextVariables.NAME).replacement(title))
                .replaceText(b -> b.matchLiteral(TextVariables.DESCRIPTION).replacement(what));
    }

    /**
     * @return minutes and seconds, like 4:05
     */
    static String time(long seconds) {
        return seconds / 60 + ":" + String.format("%02d", seconds % 60);
    }
}
