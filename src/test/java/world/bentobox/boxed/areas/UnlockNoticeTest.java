package world.bentobox.boxed.areas;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyFloat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.bukkit.Location;
import org.bukkit.Sound;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import com.google.common.collect.ImmutableSet;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.title.Title;
import world.bentobox.bentobox.api.user.User;
import world.bentobox.bentobox.managers.BlueprintsManager;
import world.bentobox.bentobox.managers.RanksManager;
import world.bentobox.boxed.Boxed;
import world.bentobox.boxed.CommonTestSetup;

/**
 * Tests the notice a team gets when its box unlocks the next area.
 */
class UnlockNoticeTest extends CommonTestSetup {

    private static final Area FIRST = new Area("default", 1L, "b", "s", 0, true, null, 50, 0, 0, 0, 0);
    private static final Area NEXT = new Area("ice_lands", 2L, "b", "s", 1, true, "default", 0, 0, 0, 0, 0);

    private Boxed addon;
    private AreaManager areas;
    private User user;
    private MockedStatic<User> mockedUser;
    private UnlockNotice notice;
    private final UUID uuid = UUID.randomUUID();

    @Override
    @BeforeEach
    public void setUp() {
        super.setUp();
        addon = mock(Boxed.class);
        areas = mock(AreaManager.class);
        when(addon.getAreas()).thenReturn(areas);
        when(addon.getPlugin()).thenReturn(plugin);
        when(addon.getPlayerCommand()).thenReturn(Optional.empty());
        when(addon.getAreaAt(0)).thenReturn(FIRST);
        when(areas.getUnlockedBy(FIRST)).thenReturn(List.of(NEXT));
        BlueprintsManager bpm = mock(BlueprintsManager.class);
        when(plugin.getBlueprintsManager()).thenReturn(bpm);
        when(bpm.getBlueprintBundles(addon)).thenReturn(Map.of());
        when(island.getCenter()).thenReturn(new Location(world, 0, 0, 0));
        when(island.getMemberSet(RanksManager.MEMBER_RANK)).thenReturn(ImmutableSet.of(uuid));
        user = mock(User.class);
        when(user.isOnline()).thenReturn(true);
        when(user.getPlayer()).thenReturn(mockPlayer);
        when(user.getTranslationAsComponent(any(String.class), any(String[].class))).thenReturn(Component.empty());
        mockedUser = Mockito.mockStatic(User.class);
        mockedUser.when(() -> User.getInstance(uuid)).thenReturn(user);
        notice = new UnlockNotice(addon);
    }

    @Override
    @AfterEach
    public void tearDown() throws Exception {
        mockedUser.closeOnDemand();
        super.tearDown();
    }

    @Test
    void testReachingTheSizeTellsTheTeam() {
        assertEquals(List.of(NEXT), notice.sizeChanged(island, 48, 51));
        verify(mockPlayer).showTitle(any(Title.class));
        verify(mockPlayer).playSound(any(org.bukkit.entity.Entity.class), eq(Sound.UI_TOAST_CHALLENGE_COMPLETE), anyFloat(),
                anyFloat());
        verify(user).sendMessage("boxed.unlocked.message", "[name]", "Ice Lands", "[number]", "50", "[label]",
                "boxed");
    }

    @Test
    void testOnlyTheStepOverTheSizeCounts() {
        assertTrue(notice.sizeChanged(island, 10, 49).isEmpty());
        assertTrue(notice.sizeChanged(island, 50, 60).isEmpty());
        // Shrinking back under it and growing again is told again, shrinking is not
        assertTrue(notice.sizeChanged(island, 60, 40).isEmpty());
        verify(mockPlayer, never()).showTitle(any(Title.class));
    }

    @Test
    void testNothingToUnlockSaysNothing() {
        when(areas.getUnlockedBy(FIRST)).thenReturn(List.of());
        assertTrue(notice.sizeChanged(island, 48, 51).isEmpty());
        // A closed area is not offered either
        when(areas.getUnlockedBy(FIRST)).thenReturn(List.of(new Area("ice_lands", 2L, "b", "s", 1, false, "default",
                0, 0, 0, 0, 0)));
        assertTrue(notice.sizeChanged(island, 48, 51).isEmpty());
        verify(mockPlayer, never()).showTitle(any(Title.class));
    }

    @Test
    void testPlayersWhoAreOfflineAreSkipped() {
        when(user.isOnline()).thenReturn(false);
        assertEquals(List.of(NEXT), notice.sizeChanged(island, 48, 51));
        verify(mockPlayer, never()).showTitle(any(Title.class));
    }
}
