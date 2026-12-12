package world.bentobox.boxed.reach;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.bukkit.Material;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import world.bentobox.boxed.CommonTestSetup;
import world.bentobox.boxed.reach.LandSurvey.Kind;
import world.bentobox.boxed.reach.Requirements.Alternative;
import world.bentobox.boxed.reach.Requirements.Type;
import world.bentobox.boxed.reach.TraderOffer.Good;

/**
 * Tests what a trader brings to a box that is stuck and what it takes for it.
 */
class TraderOfferTest extends CommonTestSetup {

    @Override
    @BeforeEach
    public void setUp() {
        super.setUp();
    }

    @Override
    @AfterEach
    public void tearDown() throws Exception {
        super.tearDown();
    }

    private static Alternative lack(Kind kind, String names, int amount) {
        return new Alternative(Type.RESOURCE, kind, names, amount);
    }

    @Test
    void testWoodIsBroughtAsATreeToPlant() {
        assertEquals(List.of(new Good(Material.OAK_SAPLING, 2)), TraderOffer.goods(List.of(lack(Kind.BLOCK, "*_log", 1))));
        assertEquals(List.of(new Good(Material.BIRCH_SAPLING, 2)),
                TraderOffer.goods(List.of(lack(Kind.BLOCK, "birch_leaves", 1))));
    }

    @Test
    void testABlockIsBroughtAsItIsAndAsManyAsAreNeeded() {
        assertEquals(List.of(new Good(Material.IRON_ORE, 3)), TraderOffer.goods(List.of(lack(Kind.BLOCK, "iron_ore", 3))));
        assertEquals(List.of(new Good(Material.SAND, 16)), TraderOffer.goods(List.of(lack(Kind.BLOCK, "sand", 200))));
    }

    @Test
    void testWaterAndLavaComeInBuckets() {
        assertEquals(List.of(new Good(Material.WATER_BUCKET, 1), new Good(Material.LAVA_BUCKET, 1)),
                TraderOffer.goods(List.of(lack(Kind.BLOCK, "water", 1), lack(Kind.BLOCK, "lava", 1))));
    }

    @Test
    void testAnAnimalIsBroughtAsEggsButAMonsterIsNot() {
        assertEquals(List.of(new Good(Material.COW_SPAWN_EGG, 2)), TraderOffer.goods(List.of(lack(Kind.ENTITY, "cow", 1))));
        assertTrue(TraderOffer.goods(List.of(lack(Kind.ENTITY, "zombie", 1))).isEmpty());
        // The first of several that can be carried
        assertEquals(List.of(new Good(Material.PIG_SPAWN_EGG, 2)),
                TraderOffer.goods(List.of(lack(Kind.ENTITY, "blaze|pig|cow", 1))));
    }

    @Test
    void testWhatCannotBeCarriedIsLeftOut() {
        assertTrue(TraderOffer.goods(List.of(lack(Kind.BIOME, "desert", 1), lack(Kind.STRUCTURE, "igloo/top", 1),
                lack(Kind.NETHER_BLOCK, "netherrack", 1), lack(Kind.BLOCK, "no_such_block", 1))).isEmpty());
    }

    @Test
    void testTheSameThingIsBroughtOnceAndNoMoreThanFourThings() {
        List<Good> goods = TraderOffer.goods(List.of(lack(Kind.BLOCK, "sand", 1), lack(Kind.BLOCK, "sand", 4),
                lack(Kind.BLOCK, "clay", 1), lack(Kind.BLOCK, "gravel", 1), lack(Kind.BLOCK, "ice", 1),
                lack(Kind.BLOCK, "pumpkin", 1)));
        assertEquals(List.of(Material.SAND, Material.CLAY, Material.GRAVEL, Material.ICE),
                goods.stream().map(Good::item).toList());
    }

    @Test
    void testTheBoxPaysWithWhatItHasMostOf() throws Exception {
        YamlConfiguration config = new YamlConfiguration();
        config.loadFromString("advancements: {}");
        Requirements requirements = new Requirements(config, new ArrayList<String>()::add);
        LandSurvey survey = new LandSurvey(100);
        survey.add(Kind.BLOCK, "stone", 1, 50);
        survey.add(Kind.BLOCK, "dirt", 1, 30);
        survey.add(Kind.BLOCK, "grass_block", 1, 30);
        survey.add(Kind.BLOCK, "stone", 4, 500);
        Hints hints = new Hints(survey, requirements, Map.of(), Map.of());
        assertEquals(Material.DIRT, TraderOffer.payment(hints, 2));
        assertEquals(Material.COBBLESTONE, TraderOffer.payment(hints, 4));
        // With nothing known, or nothing there, it is dirt
        assertEquals(Material.DIRT, TraderOffer.payment(null, 4));
        assertEquals(Material.DIRT, TraderOffer.payment(new Hints(new LandSurvey(10), requirements, Map.of(), Map.of()), 4));
    }
}
