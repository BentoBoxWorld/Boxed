package world.bentobox.boxed.areas;

import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

import org.bukkit.Sound;
import org.bukkit.entity.Player;

import net.kyori.adventure.title.Title;
import world.bentobox.bentobox.api.commands.CompositeCommand;
import world.bentobox.bentobox.api.localization.TextVariables;
import world.bentobox.bentobox.api.user.User;
import world.bentobox.bentobox.blueprints.dataobjects.BlueprintBundle;
import world.bentobox.bentobox.database.objects.Island;
import world.bentobox.bentobox.managers.RanksManager;
import world.bentobox.bentobox.util.Util;
import world.bentobox.boxed.Boxed;

/**
 * Tells the players of a box when it has grown enough to unlock the next area: a title, a
 * sound and a message that says how to start a box there.
 *
 * @author tastybento
 */
public class UnlockNotice {

    private static final String PREFIX = "boxed.unlocked.";
    private final Boxed addon;

    /**
     * @param addon Boxed
     */
    public UnlockNotice(Boxed addon) {
        this.addon = addon;
    }

    /**
     * Call when the size of a box has changed.
     * @param island the box
     * @param oldSize the size it had
     * @param newSize the size it has now
     * @return the areas that the box has just unlocked. Empty most of the time.
     */
    public List<Area> sizeChanged(Island island, int oldSize, int newSize) {
        if (island.getCenter() == null) {
            return List.of();
        }
        Area area = addon.getAreaAt(island.getCenter().getBlockZ() >> 4);
        int needed = area.unlockSize();
        if (needed <= 0 || oldSize >= needed || newSize < needed) {
            return List.of();
        }
        List<Area> unlocked = addon.getAreas().getUnlockedBy(area).stream().filter(Area::enabled).toList();
        if (unlocked.isEmpty()) {
            return unlocked;
        }
        String names = unlocked.stream().map(this::nameOf).collect(Collectors.joining(", "));
        String label = addon.getPlayerCommand().map(CompositeCommand::getLabel).orElse("boxed");
        for (UUID uuid : island.getMemberSet(RanksManager.MEMBER_RANK)) {
            User user = User.getInstance(uuid);
            if (user != null && user.isOnline()) {
                tell(user, names, String.valueOf(needed), label);
            }
        }
        return unlocked;
    }

    private void tell(User user, String names, String size, String label) {
        Player player = user.getPlayer();
        player.showTitle(Title.title(user.getTranslationAsComponent(PREFIX + "title", new String[0]),
                user.getTranslationAsComponent(PREFIX + "subtitle", TextVariables.NAME, names)));
        player.playSound(player.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1F, 1F);
        user.sendMessage(PREFIX + "message", TextVariables.NAME, names, TextVariables.NUMBER, size,
                TextVariables.LABEL, label);
    }

    /**
     * @return what players see an area called: the name of its blueprint bundle
     */
    private String nameOf(Area area) {
        BlueprintBundle bundle = addon.getPlugin().getBlueprintsManager().getBlueprintBundles(addon).get(area.id());
        return bundle == null || bundle.getDisplayName() == null ? Util.prettifyText(area.id())
                : bundle.getDisplayName();
    }
}
