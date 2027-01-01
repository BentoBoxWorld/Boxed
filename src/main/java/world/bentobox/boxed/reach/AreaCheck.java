package world.bentobox.boxed.reach;

import java.io.File;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.IntConsumer;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.eclipse.jdt.annotation.Nullable;

import world.bentobox.bentobox.blueprints.Blueprint;
import world.bentobox.boxed.Boxed;
import world.bentobox.boxed.advancements.BuiltInAdvancements;
import world.bentobox.boxed.advancements.StartBiome;
import world.bentobox.boxed.areas.Area;
import world.bentobox.boxed.areas.BoxHeight;
import world.bentobox.boxed.areas.BoxStart;
import world.bentobox.boxed.generators.template.Template;

/**
 * Works out whether some land can be played to the end: what a box holds at each size, and
 * how far a box grows when every advancement in reach is earned. Everything the check needs
 * from the server is collected first, on the main thread, so the check itself can run off it.
 *
 * @author tastybento
 */
public class AreaCheck {

    private static final String MINECRAFT = "minecraft:";

    private static final String REQUIREMENTS_FILE = "requirements.yml";

    /**
     * What a check found.
     * @param survey what the land holds at each box size
     * @param result how the box grew
     * @param summary the result in a sentence
     * @param bounty what the starter blueprint gives a new box
     * @param fromBounty the advancements that can be earned with the starter blueprint alone,
     *                   without anything from the land
     * @param curve how much comes within reach as a box grows
     */
    public record Outcome(LandSurvey survey, GrowthSimulator.Result result, String summary, StarterBounty bounty,
            List<String> fromBounty, List<ReachSizes.Step> curve) {
    }

    private final Template normal;
    private final Template nether;
    private final Requirements requirements;
    private final YamlConfiguration structures;
    private final Map<String, Integer> scores;
    /**
     * The biomes that earn each advancement that is only for walking into a biome. Empty if
     * the biome a box starts in scores like any other.
     */
    private final Map<String, Set<String>> biomeEntries;
    private final StarterBounty starter;
    private final int startSize;
    private int startX;
    private int startZ;

    /**
     * Collects what a check needs. Call on the main thread.
     * @param addon Boxed
     * @param normal the overworld land
     * @param nether the Nether land, or null if there is none
     * @param structuresFile name of the file that lists the structures placed in each new box,
     *                       or null if there are none
     * @param blueprintArea the area whose starter blueprint new boxes will be given
     */
    public AreaCheck(Boxed addon, Template normal, @Nullable Template nether, @Nullable String structuresFile,
            Area blueprintArea) {
        this(addon, normal, nether, structuresFile == null ? new YamlConfiguration()
                : YamlConfiguration.loadConfiguration(new File(addon.getDataFolder(), structuresFile)), blueprintArea);
    }

    /**
     * Collects what a check needs. Call on the main thread.
     * @param addon Boxed
     * @param normal the overworld land
     * @param nether the Nether land, or null if there is none
     * @param structures the structures placed in each new box, as a structures file has them
     * @param blueprintArea the area whose starter blueprint new boxes will be given
     */
    public AreaCheck(Boxed addon, Template normal, @Nullable Template nether, YamlConfiguration structures,
            Area blueprintArea) {
        this(addon, normal, nether, structures, new BoxHeight(addon).getBlueprint(blueprintArea));
        BoxStart start = addon.getAreas().getStart(blueprintArea.id());
        if (start != null) {
            setStart(start.dx(), start.dz());
        }
    }

    /**
     * Collects what a check needs. Call on the main thread.
     * @param addon Boxed
     * @param normal the overworld land
     * @param nether the Nether land, or null if there is none
     * @param structures the structures placed in each new box, as a structures file has them
     * @param blueprint the starter blueprint new boxes will be given, or null if there is none
     */
    public AreaCheck(Boxed addon, Template normal, @Nullable Template nether, YamlConfiguration structures,
            @Nullable Blueprint blueprint) {
        this.normal = normal;
        this.nether = nether;
        File folder = addon.getDataFolder();
        if (!new File(folder, REQUIREMENTS_FILE).exists()) {
            addon.saveResource(REQUIREMENTS_FILE, false);
        }
        this.requirements = new Requirements(YamlConfiguration.loadConfiguration(new File(folder, REQUIREMENTS_FILE)),
                addon::logWarning);
        this.structures = structures;
        this.scores = getScores(folder, BuiltInAdvancements.list(addon));
        this.biomeEntries = YamlConfiguration.loadConfiguration(new File(folder, "advancements.yml"))
                .getBoolean(StartBiome.SETTING, false) ? Map.of() : StartBiome.read(addon);
        // The whole blueprint is in the box, down to its lowest block
        this.starter = BoxHeight.getBounty(blueprint, StarterBounty.WHOLE);
        this.startSize = Math.max(1, addon.getSettings().getIslandProtectionRange());
    }

    /**
     * Says that boxes start somewhere other than the middle of the land. A box then takes
     * in what is near its start first and has all its land only when it is larger by the
     * offset.
     * @param dx blocks east of the middle that a box starts
     * @param dz blocks south of the middle that a box starts
     */
    public void setStart(int dx, int dz) {
        this.startX = dx;
        this.startZ = dz;
    }

    private LandSurvey newSurvey() {
        LandSurvey survey = new LandSurvey(normal.getSize() * 16 + Math.max(Math.abs(startX), Math.abs(startZ)));
        survey.setStart(startX, startZ);
        return survey;
    }

    /**
     * Looks at the land alone: the blocks, biomes and mobs of the templates. This is what
     * takes the time, and it is the same for as long as the land is. Can be called from any
     * thread.
     * @param normalLand the overworld land
     * @param netherLand the Nether land, or null if there is none
     * @param progress told the percentage of the land looked at as it goes up
     * @return what the land holds
     */
    public LandSurvey survey(Template normalLand, @Nullable Template netherLand, IntConsumer progress) {
        LandSurvey survey = newSurvey();
        // Each dimension is half of the work
        if (netherLand == null) {
            survey.addTemplate(normalLand, false, progress);
        } else {
            survey.addTemplate(normalLand, false, percent -> progress.accept(percent / 2));
            survey.addTemplate(netherLand, true, percent -> progress.accept(50 + percent / 2));
        }
        return survey;
    }

    /**
     * Adds what a box has besides its land: the starter blueprint, the structures and
     * what the requirements say comes with those.
     */
    private LandSurvey complete(LandSurvey survey) {
        starter.addTo(survey);
        survey.addStructures(structures.getConfigurationSection("normal"), false);
        survey.addStructures(structures.getConfigurationSection("nether"), true);
        survey.addWholeStructures(structures.getStringList("whole.normal"), false);
        survey.addWholeStructures(structures.getStringList("whole.nether"), true);
        requirements.applyTo(survey);
        return survey;
    }

    /**
     * Looks at the land once, to answer later what a box of it can earn at any size. Can be
     * called from any thread.
     * @param depths how many steps each advancement is from the start of its tab
     * @param land what {@link #survey} found. It is added to.
     * @return what knows the next thing to do
     */
    public Hints hints(Map<String, Integer> depths, LandSurvey land) {
        return new Hints(complete(land), requirements, scores(), depths);
    }

    /**
     * @return the advancements that grow a box of this land
     */
    public Set<String> scored() {
        return scores.keySet();
    }

    /**
     * Runs the check. Can be called from any thread.
     * @return what was found
     */
    public Outcome run() {
        LandSurvey survey = complete(survey(normal, nether, percent -> { }));
        Map<String, Integer> growth = scores();
        GrowthSimulator.Result result = new GrowthSimulator(survey, requirements, growth, startSize).run();
        return new Outcome(survey, result, ReachReport.summary(result), starter, fromBounty(),
                new ReachSizes(survey, requirements).curve(growth));
    }

    /**
     * Plays out a box that has only the starter blueprint, to find what the blueprint gives
     * away. The box still grows as it earns, so mobs that need room can turn up.
     */
    private List<String> fromBounty() {
        LandSurvey only = newSurvey();
        starter.addTo(only);
        requirements.applyTo(only);
        return new GrowthSimulator(only, requirements, scores(), startSize).run().earned().stream()
                .map(GrowthSimulator.Earned::advancement).toList();
    }

    /**
     * @return how much each advancement grows a box of this land. The advancements for
     *         walking into the biome the box starts in grow it by nothing: a player has them
     *         at once.
     */
    private Map<String, Integer> scores() {
        String biome = biomeEntries.isEmpty() ? null : StartBiome.of(normal, startX, startZ);
        if (biome == null) {
            return scores;
        }
        Map<String, Integer> result = new HashMap<>(scores);
        biomeEntries.forEach((id, biomes) -> {
            if (biomes.contains(biome)) {
                result.computeIfPresent(id, (k, v) -> 0);
            }
        });
        return result;
    }

    /**
     * @return how much each advancement grows the box, from advancements.yml
     */
    private static Map<String, Integer> getScores(File folder, Map<String, Boolean> builtIn) {
        Map<String, Integer> scores = new HashMap<>();
        YamlConfiguration config = YamlConfiguration.loadConfiguration(new File(folder, "advancements.yml"));
        ConfigurationSection adv = config.getConfigurationSection("advancements");
        if (adv != null) {
            adv.getKeys(false).forEach(k -> scores.put(k.contains(":") ? k : MINECRAFT + k, adv.getInt(k)));
        }
        // Boxed's own advancements score what an unlisted advancement does, unless they are
        // listed, which is by the part of the name after the colon
        int unlisted = config.getInt("settings.unknown-advancement-increase", 0);
        int root = config.getInt("settings.default-root-increase", 0);
        builtIn.forEach((id, isRoot) -> {
            String name = id.substring(id.indexOf(':') + 1);
            int score = adv != null && adv.contains(name) ? adv.getInt(name) : unlisted;
            scores.put(id, Boolean.TRUE.equals(isRoot) ? root : score);
            // A listed name was taken above for one of the game's own. It is this one instead.
            if (!id.startsWith(MINECRAFT) && !builtIn.containsKey(MINECRAFT + name)) {
                scores.remove(MINECRAFT + name);
            }
        });
        return scores;
    }

    /**
     * @return the starter blocks of an area, by position relative to the centre of the box
     */
}
