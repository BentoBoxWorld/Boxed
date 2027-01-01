package world.bentobox.boxed.advancements;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import org.bukkit.World.Environment;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import world.bentobox.boxed.AdvancementsManager;
import world.bentobox.boxed.Boxed;
import world.bentobox.boxed.CommonTestSetup;
import world.bentobox.boxed.Settings;
import world.bentobox.boxed.advancements.HintManager.Answer;
import world.bentobox.boxed.advancements.HintManager.Kind;
import world.bentobox.boxed.areas.Area;
import world.bentobox.boxed.areas.AreaManager;
import world.bentobox.boxed.generators.template.Template;
import world.bentobox.boxed.objects.IslandAdvancements;
import world.bentobox.boxed.reach.Hints;
import world.bentobox.boxed.reach.LandSurvey;
import world.bentobox.boxed.reach.Requirements;

/**
 * Tests what a box is told when its players ask for a hint, and how often.
 */
class HintManagerTest extends CommonTestSetup {

    private static final String LOG = "minecraft:story/get_log";
    private static final String STONE = "minecraft:story/mine_stone";
    private static final String IRON = "minecraft:story/smelt_iron";
    private static final String YAML = """
            advancements:
              story/get_log:
                - block:*_log
              story/mine_stone:
                - block:*_log
                - block:stone
              story/smelt_iron:
                - block:iron_ore
            """;

    private Boxed addon;
    private HintManager manager;
    private IslandAdvancements has;
    private final AtomicLong now = new AtomicLong(1_000_000L);
    private final AtomicInteger looks = new AtomicInteger();
    private CompletableFuture<Hints> land;

    @Override
    @BeforeEach
    public void setUp() {
        super.setUp();
        YamlConfiguration config = new YamlConfiguration();
        try {
            config.loadFromString(YAML);
        } catch (org.bukkit.configuration.InvalidConfigurationException e) {
            throw new IllegalStateException(e);
        }
        Requirements requirements = new Requirements(config, new ArrayList<String>()::add);
        LandSurvey survey = new LandSurvey(100);
        survey.add(LandSurvey.Kind.BLOCK, "oak_log", 1, 4);
        survey.add(LandSurvey.Kind.BLOCK, "stone", 1, 50);
        survey.add(LandSurvey.Kind.BLOCK, "iron_ore", 6, 2);
        requirements.applyTo(survey);
        Map<String, Integer> scores = new HashMap<>();
        requirements.getAdvancements().forEach(name -> scores.put(name, 1));
        land = CompletableFuture.completedFuture(new Hints(survey, requirements, scores, Map.of()));

        addon = mock(Boxed.class);
        Area area = new Area("hills", 1L, "biomes.yml", "structures.yml", 0, true, null, 0, 0, 0, 0, 0);
        AreaManager areas = mock(AreaManager.class);
        when(addon.getAreas()).thenReturn(areas);
        when(addon.getAreaAt(any(Integer.class))).thenReturn(area);
        Template land0 = mock(Template.class);
        when(areas.getTemplate(area, Environment.NORMAL)).thenReturn(land0);
        when(addon.getPlugin()).thenReturn(plugin);
        when(addon.getSettings()).thenReturn(new Settings());
        AdvancementsManager advancements = mock(AdvancementsManager.class);
        when(addon.getAdvManager()).thenReturn(advancements);
        has = new IslandAdvancements("box");
        when(advancements.getIsland(island)).thenReturn(has);
        when(island.getUniqueId()).thenReturn("box");
        when(island.getCenter()).thenReturn(location);
        when(island.getProtectionRange()).thenReturn(2);
        manager = new HintManager(addon, now::get, (a, template) -> {
            looks.incrementAndGet();
            return land;
        });
    }

    @Override
    @AfterEach
    public void tearDown() throws Exception {
        super.tearDown();
    }

    private Answer ask() {
        CompletableFuture<Answer> answer = manager.ask(island);
        ArgumentCaptor<Runnable> task = ArgumentCaptor.forClass(Runnable.class);
        verify(sch, atLeastOnce()).runTask(any(), task.capture());
        task.getValue().run();
        return answer.join();
    }

    @Test
    void testTheSameHintIsGivenUntilItIsDone() {
        assertFalse(manager.isReady(island));
        assertEquals(0, manager.getProgress(island));
        assertEquals(new Answer(Kind.HINT, LOG, List.of(), 0), ask());
        assertTrue(manager.isReady(island));
        assertEquals(100, manager.getProgress(island));
        now.addAndGet(5_000L);
        assertEquals(LOG, ask().advancement());
        // The land is only looked at once
        assertEquals(1, looks.get());
    }

    @Test
    void testANewHintHasToBeWaitedFor() {
        ask();
        has.getAdvancements().add(LOG);
        now.addAndGet(60_000L);
        Answer wait = ask();
        assertEquals(Kind.WAIT, wait.kind());
        assertEquals(240, wait.seconds());
        now.addAndGet(240_000L);
        assertEquals(new Answer(Kind.HINT, STONE, List.of(), 0), ask());
        // That one has its own wait
        has.getAdvancements().add(STONE);
        assertEquals(Kind.STUCK, ask().kind());
    }

    @Test
    void testNoWaitWhenTheCooldownIsOff() {
        addon.getSettings();
        Settings settings = new Settings();
        settings.setHintCooldown(0);
        when(addon.getSettings()).thenReturn(settings);
        ask();
        has.getAdvancements().add(LOG);
        assertEquals(STONE, ask().advancement());
    }

    @Test
    void testAStuckBoxIsToldWhatItLacksAndNeverHasToWait() {
        has.getAdvancements().addAll(List.of(LOG, STONE));
        Answer stuck = ask();
        assertEquals(Kind.STUCK, stuck.kind());
        assertEquals(IRON, stuck.advancement());
        assertTrue(stuck.missing().get(0).contains("iron_ore"), stuck.missing().toString());
        // Once the box has grown, the iron is a hint
        when(island.getProtectionRange()).thenReturn(6);
        assertEquals(new Answer(Kind.HINT, IRON, List.of(), 0), ask());
        has.getAdvancements().add(IRON);
        assertEquals(Kind.DONE, ask().kind());
    }

    @Test
    void testLandThatChangedIsLookedAtAgain() {
        ask();
        manager.clear();
        assertFalse(manager.isReady(island));
        ask();
        assertEquals(2, looks.get());
    }

    @Test
    void testNoAnswerWithoutLand() {
        land = CompletableFuture.failedFuture(new IllegalStateException("broken"));
        assertEquals(Kind.UNKNOWN, ask().kind());
        verify(addon).logError(any());
        // A box that is in no area
        when(addon.getAreaAt(any(Integer.class))).thenReturn(null);
        assertEquals(Kind.UNKNOWN, manager.ask(island).join().kind());
    }
}
