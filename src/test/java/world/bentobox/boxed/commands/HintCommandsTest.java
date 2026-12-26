package world.bentobox.boxed.commands;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import world.bentobox.bentobox.api.commands.CompositeCommand;
import world.bentobox.bentobox.api.user.User;
import world.bentobox.boxed.AdvancementsManager;
import world.bentobox.boxed.Boxed;
import world.bentobox.boxed.CommonTestSetup;
import world.bentobox.boxed.Settings;
import world.bentobox.boxed.advancements.HintManager;
import world.bentobox.boxed.advancements.HintManager.Answer;
import world.bentobox.boxed.advancements.HintManager.Kind;
import world.bentobox.boxed.areas.Area;
import world.bentobox.boxed.areas.AreaManager;
import world.bentobox.boxed.reach.Hints;
import world.bentobox.boxed.reach.LandSurvey;
import world.bentobox.boxed.reach.Requirements;

/**
 * Tests the command that gives a player a hint and the one that lists an area's hints.
 */
class HintCommandsTest extends CommonTestSetup {

    private static final String PREFIX = "boxed.hint.";
    private static final String ADMIN = "boxed.commands.boxadmin.areas.hints.";
    private static final String LOG = "minecraft:story/get_log";

    private Boxed addon;
    private HintManager hints;
    private AdvancementsManager advancements;
    private CompositeCommand parent;
    private User user;

    @Override
    @BeforeEach
    public void setUp() {
        super.setUp();
        addon = mock(Boxed.class);
        hints = mock(HintManager.class);
        advancements = mock(AdvancementsManager.class);
        when(addon.getHints()).thenReturn(hints);
        when(addon.getAdvManager()).thenReturn(advancements);
        when(addon.getSettings()).thenReturn(new Settings());
        when(advancements.getBox(mockPlayer)).thenReturn(island);
        when(advancements.getScore(island, LOG)).thenReturn(3);
        CompositeCommand top = mock(CompositeCommand.class);
        parent = mock(CompositeCommand.class);
        when(parent.getParent()).thenReturn(top);
        when(parent.getAddon()).thenReturn(addon);
        when(parent.getTopLabel()).thenReturn("box");
        when(parent.getPermissionPrefix()).thenReturn("");
        when(parent.getWorld()).thenReturn(world);
        when(parent.getSubCommands()).thenReturn(new HashMap<>());
        user = mock(User.class);
        when(user.getPlayer()).thenReturn(mockPlayer);
        when(user.isOnline()).thenReturn(true);
        when(user.getTranslationOrNothing(anyString())).thenReturn("");
        when(user.getTranslationAsComponent(anyString(), any(String[].class)))
                .thenAnswer(i -> Component.text(i.getArgument(0) + " [name] [description]"));
    }

    @Override
    @AfterEach
    public void tearDown() throws Exception {
        super.tearDown();
    }

    private String told() {
        ArgumentCaptor<Component> message = ArgumentCaptor.forClass(Component.class);
        verify(user).sendMessage(message.capture());
        return PlainTextComponentSerializer.plainText().serialize(message.getValue());
    }

    private void answer(Kind kind, List<String> missing, long seconds) {
        when(hints.ask(island))
                .thenReturn(CompletableFuture.completedFuture(new Answer(kind, LOG, missing, seconds)));
    }

    @Test
    void testAHintNamesTheAdvancement() {
        answer(Kind.HINT, List.of(), 0);
        when(hints.isReady(island)).thenReturn(true);
        mockedBukkit.when(() -> org.bukkit.Bukkit.getAdvancement(any())).thenReturn(null);
        assertTrue(new IslandHintCommand(parent).execute(user, "hint", List.of()));
        // With nothing to show for the advancement, its name is made readable
        assertEquals(PREFIX + "try Get Log ", told());
        verify(user).getTranslationAsComponent(PREFIX + "try", "[number]", "3");
    }

    @Test
    void testAGeneralHintIsGivenWhileTheLandIsLookedAt() {
        when(hints.getProgress(island)).thenReturn(40);
        when(user.getUniqueId()).thenReturn(java.util.UUID.randomUUID());
        when(user.getTranslation(PREFIX + "general")).thenReturn("Dig down.\n\nPlant a tree.\n");
        IslandHintCommand cmd = new IslandHintCommand(parent);
        assertTrue(cmd.execute(user, "hint", List.of()));
        assertTrue(cmd.execute(user, "hint", List.of()));
        assertTrue(cmd.execute(user, "hint", List.of()));
        // The hints take turns
        org.mockito.InOrder order = org.mockito.Mockito.inOrder(user);
        order.verify(user).sendRawMessage("Plant a tree.");
        order.verify(user).sendRawMessage("Dig down.");
        order.verify(user).sendRawMessage("Plant a tree.");
        // The land is looked at meanwhile, and the player sees how far that has got
        verify(hints, times(3)).prepare(island);
        verify(hints, never()).ask(island);
        verify(user, times(3)).getTranslationAsComponent(PREFIX + "progress", "[number]", "40");
        verify(mockPlayer, times(3)).sendActionBar(any(Component.class));
        // The line is sent again for a few seconds so that it stays
        org.mockito.ArgumentCaptor<Runnable> again = org.mockito.ArgumentCaptor.forClass(Runnable.class);
        verify(sch, times(9)).runTaskLater(any(), again.capture(), org.mockito.ArgumentMatchers.anyLong());
        again.getValue().run();
        verify(mockPlayer, times(4)).sendActionBar(any(Component.class));
    }

    @Test
    void testTheTitleAndDescriptionOfTheAdvancementAreUsed() {
        answer(Kind.HINT, List.of(), 0);
        when(hints.isReady(island)).thenReturn(true);
        org.bukkit.advancement.Advancement adv = mock(org.bukkit.advancement.Advancement.class);
        io.papermc.paper.advancement.AdvancementDisplay display = mock(
                io.papermc.paper.advancement.AdvancementDisplay.class);
        when(adv.getDisplay()).thenReturn(display);
        when(display.title()).thenReturn(Component.text("Getting Wood"));
        when(display.description()).thenReturn(Component.text("Punch a tree"));
        mockedBukkit.when(() -> org.bukkit.Bukkit.getAdvancement(any())).thenReturn(adv);
        assertTrue(new IslandHintCommand(parent).execute(user, "hint", List.of()));
        assertEquals(PREFIX + "try Getting Wood Punch a tree", told());
    }

    @Test
    void testTheOtherAnswers() {
        when(hints.isReady(island)).thenReturn(true);
        mockedBukkit.when(() -> org.bukkit.Bukkit.getAdvancement(any())).thenReturn(null);
        IslandHintCommand cmd = new IslandHintCommand(parent);
        answer(Kind.WAIT, List.of(), 245);
        cmd.execute(user, "hint", List.of());
        verify(user).sendMessage(PREFIX + "wait", "[number]", "4:05");
        answer(Kind.DONE, List.of(), 0);
        cmd.execute(user, "hint", List.of());
        verify(user).sendMessage(PREFIX + "done");
        answer(Kind.UNKNOWN, List.of(), 0);
        cmd.execute(user, "hint", List.of());
        verify(user).sendMessage(PREFIX + "unknown");
        answer(Kind.STUCK, List.of("block iron_ore (first at size 6)", "block coal_ore"), 0);
        cmd.execute(user, "hint", List.of());
        verify(user).getTranslationAsComponent(PREFIX + "stuck", "[needs]",
                "block iron_ore (first at size 6); block coal_ore");
    }

    @Test
    void testAPlayerWithNoBoxGetsNoHint() {
        when(advancements.getBox(mockPlayer)).thenReturn(null);
        assertFalse(new IslandHintCommand(parent).execute(user, "hint", List.of()));
        verify(user).sendMessage("general.errors.no-island");
        verify(hints, never()).ask(any());
    }

    private Hints land() throws Exception {
        YamlConfiguration config = new YamlConfiguration();
        config.loadFromString("""
                advancements:
                  story/get_log:
                    - block:*_log
                  story/mine_stone:
                    - block:stone
                  story/smelt_iron:
                    - block:iron_ore
                """);
        Requirements requirements = new Requirements(config, new ArrayList<String>()::add);
        LandSurvey survey = new LandSurvey(100);
        survey.add(LandSurvey.Kind.BLOCK, "oak_log", 1, 4);
        survey.add(LandSurvey.Kind.BLOCK, "stone", 2, 50);
        survey.add(LandSurvey.Kind.BLOCK, "iron_ore", 9, 2);
        requirements.applyTo(survey);
        Map<String, Integer> scores = new HashMap<>();
        requirements.getAdvancements().forEach(name -> scores.put(name, 2));
        return new Hints(survey, requirements, scores, Map.of());
    }

    private void runScheduled() {
        ArgumentCaptor<Runnable> task = ArgumentCaptor.forClass(Runnable.class);
        verify(sch, atLeastOnce()).runTask(any(), task.capture());
        task.getValue().run();
    }

    @Test
    void testTheAdminIsShownTheWayABoxIsLedAndWhereItStops() throws Exception {
        Area area = new Area("hills", 1L, "biomes.yml", "structures.yml", 0, true, null, 0, 0, 0, 0, 0);
        AreaManager areas = mock(AreaManager.class);
        when(addon.getAreas()).thenReturn(areas);
        when(areas.getArea("hills")).thenReturn(area);
        when(areas.getAreas()).thenReturn(List.of(area));
        when(hints.of(area)).thenReturn(CompletableFuture.completedFuture(land()));
        when(parent.getPlugin()).thenReturn(plugin);
        AdminAreasHintsCommand cmd = new AdminAreasHintsCommand(parent);
        assertTrue(cmd.execute(user, "hints", List.of("Hills")));
        runScheduled();
        verify(user).sendMessage(ADMIN + "step", "[number]", "1", "[size]", "1", "[name]", LOG, "[score]", "2");
        verify(user).sendMessage(ADMIN + "step", "[number]", "2", "[size]", "3", "[name]",
                "minecraft:story/mine_stone", "[score]", "2");
        // The box is size 5 and the iron is at 9
        verify(user).sendMessage(ADMIN + "stuck", "[number]", "2", "[size]", "5", "[name]",
                "minecraft:story/smelt_iron", "[needs]", "block iron_ore (first at size 9)");

        assertFalse(cmd.execute(user, "hints", List.of("nowhere")));
        verify(user).sendMessage(ADMIN + "unknown-area", "[areas]", "hills");
        assertFalse(cmd.execute(user, "hints", List.of()));
        assertEquals(List.of("hills"), cmd.tabComplete(user, "hints", List.of("areas", "hints", "")).orElseThrow());
    }
}
