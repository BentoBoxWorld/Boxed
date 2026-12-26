package world.bentobox.boxed.reach;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;

import world.bentobox.boxed.reach.LandSurvey.Kind;
import world.bentobox.boxed.reach.Requirements.Alternative;

/**
 * Works out what a trader brings to a box that is stuck: the things the box lacks, as far
 * as they can be carried, and what the box can pay with.
 *
 * @author tastybento
 */
public final class TraderOffer {

    /**
     * Something the trader sells.
     * @param item the item
     * @param amount how many for one payment
     */
    public record Good(Material item, int amount) {
    }

    /**
     * What a box can pay with: an item, and the blocks of the land it comes from.
     */
    private record Payment(Material item, String blocks) {
    }

    /**
     * The most kinds of thing a trader brings, besides land deeds
     */
    public static final int MOST_GOODS = 4;
    private static final int MOST_OF_A_BLOCK = 16;
    private static final int A_PAIR = 2;
    private static final List<Payment> PAYMENTS = List.of(new Payment(Material.COBBLESTONE, "stone|cobblestone"),
            new Payment(Material.DIRT, "dirt|grass_block"), new Payment(Material.SAND, "sand"),
            new Payment(Material.GRAVEL, "gravel"), new Payment(Material.COBBLED_DEEPSLATE, "deepslate"));

    private TraderOffer() {
        // Only static methods
    }

    /**
     * @param hints what knows the land of the box, or null if nothing is known
     * @param size the size of the box
     * @return the common item the box has most of to pay with. Dirt if it has none of them.
     */
    public static Material payment(Hints hints, int size) {
        Material best = Material.DIRT;
        long most = 0;
        for (Payment payment : PAYMENTS) {
            long count = hints == null ? 0 : hints.count(Kind.BLOCK, payment.blocks(), size);
            if (count > most) {
                most = count;
                best = payment.item();
            }
        }
        return best;
    }

    /**
     * @param lacks the things a box lacks
     * @return what a trader can bring to make up for them: a block, a sapling for wood, a
     *         bucket for water or lava, an egg for an animal. Nothing for what cannot be
     *         carried, like a biome, a structure or a monster.
     */
    public static List<Good> goods(List<Alternative> lacks) {
        List<Good> goods = new ArrayList<>();
        for (Alternative lack : lacks) {
            Good good = good(lack);
            if (good != null && goods.size() < MOST_GOODS && goods.stream().noneMatch(g -> g.item() == good.item())) {
                goods.add(good);
            }
        }
        return goods;
    }

    private static Good good(Alternative lack) {
        for (String name : lack.names().toLowerCase(Locale.ENGLISH).split("\\|")) {
            Good good = null;
            if (lack.kind() == Kind.BLOCK) {
                good = block(name.trim(), lack.amount());
            } else if (lack.kind() == Kind.ENTITY) {
                good = egg(name.trim());
            }
            if (good != null) {
                return good;
            }
        }
        return null;
    }

    private static Good block(String name, int amount) {
        Pattern pattern = LandSurvey.pattern(name);
        // Of the woods, oak is the one every player knows
        if (pattern.matcher(Material.OAK_LOG.getKey().getKey()).matches()) {
            return carried(Material.OAK_LOG, amount);
        }
        for (Material material : Material.values()) {
            if (!material.isLegacy() && material.isBlock() && pattern.matcher(material.getKey().getKey()).matches()) {
                Good good = carried(material, amount);
                if (good != null) {
                    return good;
                }
            }
        }
        return null;
    }

    /**
     * @return the block as something that can be carried, or null if there is no such thing
     */
    private static Good carried(Material block, int amount) {
        if (block == Material.WATER) {
            return new Good(Material.WATER_BUCKET, 1);
        }
        if (block == Material.LAVA) {
            return new Good(Material.LAVA_BUCKET, 1);
        }
        String name = block.getKey().getKey();
        // Wood grows, so a tree to plant is worth more than a log
        for (String part : List.of("_log", "_leaves")) {
            Material sapling = name.endsWith(part)
                    ? Material.matchMaterial(name.substring(0, name.length() - part.length()) + "_sapling")
                    : null;
            if (sapling != null) {
                return new Good(sapling, A_PAIR);
            }
        }
        return block.isItem() ? new Good(block, Math.clamp(amount, 1, MOST_OF_A_BLOCK)) : null;
    }

    /**
     * @return a pair of eggs of a mob that does no harm, or null if it is not one
     */
    private static Good egg(String name) {
        NamespacedKey key = NamespacedKey.fromString(name);
        EntityType type = key == null ? null : Registry.ENTITY_TYPE.get(key);
        Class<?> mob = type == null ? null : type.getEntityClass();
        if (mob == null || !LivingEntity.class.isAssignableFrom(mob) || Enemy.class.isAssignableFrom(mob)) {
            return null;
        }
        Material egg = Material.matchMaterial(name + "_spawn_egg");
        return egg == null ? null : new Good(egg, A_PAIR);
    }
}
