package world.bentobox.boxed.reach;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Locale;
import java.util.List;
import java.util.Map;
import java.util.function.IntConsumer;
import java.util.regex.Pattern;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

import org.bukkit.block.Biome;
import org.bukkit.block.data.BlockData;
import org.bukkit.configuration.ConfigurationSection;

import world.bentobox.bentobox.blueprints.dataobjects.BlueprintCreatureSpawner;
import world.bentobox.boxed.generators.chunks.AbstractBoxedChunkGenerator.ChestData;
import world.bentobox.boxed.generators.chunks.AbstractBoxedChunkGenerator.EntityData;
import world.bentobox.boxed.generators.template.Template;
import world.bentobox.boxed.generators.template.TemplateChunk;

/**
 * What the land of an area holds, and how big a box has to be to hold it. A box covers
 * the whole height of the world, so only the horizontal distance from the centre matters.
 * <p>
 * Everything is recorded under a kind and a lower-case name, for example {@code block} and
 * {@code iron_ore}. The kinds are in {@link Kind}.
 *
 * @author tastybento
 */
public class LandSurvey {

    private static final String WHOLE = "whole";
    private static final int FORMAT = 1;
    /**
     * No land is wider than this. Guards against a damaged survey.
     */
    private static final int LARGEST = 60000;

    /**
     * The kinds of thing a survey records. The nether has its own kinds because a resource
     * in the nether can only be used once the player can get there.
     */
    public enum Kind {
        BLOCK, BIOME, ENTITY, STRUCTURE, NETHER_BLOCK, NETHER_BIOME, NETHER_ENTITY, NETHER_STRUCTURE;

        /**
         * @return how the kind is written in the requirements file, e.g. nether-block
         */
        public String label() {
            return name().toLowerCase(Locale.ENGLISH).replace('_', '-');
        }

        /**
         * @return true if this kind is in the nether
         */
        public boolean isNether() {
            return name().startsWith("NETHER");
        }
    }

    private final int radius;
    private int startX;
    private int startZ;
    private final Map<Kind, Map<String, int[]>> counts = new EnumMap<>(Kind.class);

    /**
     * @param radius the largest box size, which is the distance from the centre of the land to its edge
     */
    public LandSurvey(int radius) {
        this.radius = radius;
    }

    /**
     * @return the largest box size
     */
    public int getRadius() {
        return radius;
    }

    /**
     * Says that boxes start somewhere other than the middle of the land. Sizes are then
     * measured from there. Call before anything is added, and make the survey with a radius
     * that is larger by the offset, which is the size at which such a box has all its land.
     * @param dx blocks east of the middle that a box starts
     * @param dz blocks south of the middle that a box starts
     */
    public void setStart(int dx, int dz) {
        this.startX = dx;
        this.startZ = dz;
    }

    /**
     * @param x block x relative to the middle of the land
     * @param z block z relative to the middle of the land
     * @return the smallest box size that includes the block
     */
    private int size(int x, int z) {
        return sizeFor(x - startX, z - startZ);
    }

    /**
     * The box size needed to take in a block.
     * @param x block x relative to the centre of the box
     * @param z block z relative to the centre of the box
     * @return the smallest box size that includes the block
     */
    public static int sizeFor(int x, int z) {
        // A box of size s covers -s to s - 1 on both axes
        return Math.max(x >= 0 ? x + 1 : -x, z >= 0 ? z + 1 : -z);
    }

    /**
     * Records one or more of something.
     * @param kind kind of thing
     * @param name its name
     * @param size the box size needed to take it in. Anything beyond the land is ignored.
     * @param amount how many
     */
    public void add(Kind kind, String name, int size, int amount) {
        if (size <= radius) {
            counter(kind, name)[Math.max(size, 1)] += amount;
        }
    }

    private int[] counter(Kind kind, String name) {
        return counts.computeIfAbsent(kind, k -> new HashMap<>()).computeIfAbsent(name.toLowerCase(Locale.ENGLISH),
                k -> new int[radius + 1]);
    }

    /**
     * Counts how many things of a kind are in a box.
     * @param kind kind of thing
     * @param names names separated by |, each of which may use * as a wildcard
     * @param size box size
     * @return how many there are in a box of that size
     */
    public long count(Kind kind, String names, int size) {
        Pattern pattern = pattern(names);
        long total = 0;
        for (Map.Entry<String, int[]> en : counts.getOrDefault(kind, Map.of()).entrySet()) {
            if (pattern.matcher(en.getKey()).matches()) {
                for (int i = 1; i <= Math.min(size, radius); i++) {
                    total += en.getValue()[i];
                }
            }
        }
        return total;
    }

    /**
     * Finds the box size at which there are enough things of a kind.
     * @param kind kind of thing
     * @param names names separated by |, each of which may use * as a wildcard
     * @param amount how many are needed
     * @return the smallest box size that holds that many, or -1 if the land never does
     */
    public int sizeNeeded(Kind kind, String names, int amount) {
        Pattern pattern = pattern(names);
        long[] bySize = new long[radius + 1];
        counts.getOrDefault(kind, Map.of()).forEach((name, c) -> {
            if (pattern.matcher(name).matches()) {
                for (int i = 1; i <= radius; i++) {
                    bySize[i] += c[i];
                }
            }
        });
        long total = 0;
        for (int i = 1; i <= radius; i++) {
            total += bySize[i];
            if (total >= amount) {
                return i;
            }
        }
        return -1;
    }

    /**
     * @param kind kind of thing
     * @return the names recorded for the kind and the smallest box size that holds one
     */
    public Map<String, Integer> firstSizes(Kind kind) {
        Map<String, Integer> result = new HashMap<>();
        counts.getOrDefault(kind, Map.of()).forEach((name, c) -> {
            for (int i = 1; i <= radius; i++) {
                if (c[i] > 0) {
                    result.put(name, i);
                    break;
                }
            }
        });
        return result;
    }

    /**
     * Packs the survey, so that it can be kept.
     * @return the survey as bytes
     */
    public byte[] toBytes() {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(new GZIPOutputStream(bytes))) {
            out.writeInt(FORMAT);
            out.writeInt(radius);
            out.writeInt(startX);
            out.writeInt(startZ);
            out.writeInt(counts.size());
            for (Map.Entry<Kind, Map<String, int[]>> kind : counts.entrySet()) {
                out.writeUTF(kind.getKey().name());
                out.writeInt(kind.getValue().size());
                for (Map.Entry<String, int[]> en : kind.getValue().entrySet()) {
                    out.writeUTF(en.getKey());
                    write(out, en.getValue());
                }
            }
        } catch (IOException e) {
            // Nothing is written to but memory
            throw new UncheckedIOException(e);
        }
        return bytes.toByteArray();
    }

    /**
     * Most sizes have none of a thing, so only the ones that do are written.
     */
    private static void write(DataOutputStream out, int[] counter) throws IOException {
        int filled = 0;
        for (int count : counter) {
            if (count != 0) {
                filled++;
            }
        }
        out.writeInt(filled);
        for (int size = 0; size < counter.length; size++) {
            if (counter[size] != 0) {
                out.writeShort(size);
                out.writeInt(counter[size]);
            }
        }
    }

    /**
     * Unpacks a survey.
     * @param bytes what {@link #toBytes()} gave
     * @return the survey
     * @throws IOException if the bytes are not a survey
     */
    public static LandSurvey fromBytes(byte[] bytes) throws IOException {
        try (DataInputStream in = new DataInputStream(new GZIPInputStream(new ByteArrayInputStream(bytes)))) {
            if (in.readInt() != FORMAT) {
                throw new IOException("Not a land survey of this version");
            }
            int radius = in.readInt();
            if (radius < 0 || radius > LARGEST) {
                throw new IOException("The land survey is damaged");
            }
            LandSurvey survey = new LandSurvey(radius);
            survey.setStart(in.readInt(), in.readInt());
            for (int kinds = in.readInt(); kinds > 0; kinds--) {
                Kind kind = Kind.valueOf(in.readUTF());
                for (int names = in.readInt(); names > 0; names--) {
                    int[] counter = survey.counter(kind, in.readUTF());
                    for (int filled = in.readInt(); filled > 0; filled--) {
                        counter[in.readUnsignedShort()] = in.readInt();
                    }
                }
            }
            return survey;
        } catch (IllegalArgumentException | ArrayIndexOutOfBoundsException e) {
            throw new IOException("The land survey is damaged", e);
        }
    }

    /**
     * @param names names separated by |, each of which may use * as a wildcard
     * @return a pattern that matches any of them
     */
    static Pattern pattern(String names) {
        StringBuilder sb = new StringBuilder();
        for (String name : names.toLowerCase(Locale.ENGLISH).split("\\|")) {
            if (!sb.isEmpty()) {
                sb.append('|');
            }
            sb.append(Pattern.quote(name.trim()).replace("*", "\\E.*\\Q"));
        }
        return Pattern.compile(sb.toString());
    }

    /**
     * Records the blocks, biomes and mobs of a template.
     * @param template the land of an area in one dimension
     * @param nether true if the template is the nether
     */
    public void addTemplate(Template template, boolean nether) {
        addTemplate(template, nether, percent -> { });
    }

    /**
     * Records the blocks, biomes and mobs of a template.
     * @param template the land of an area in one dimension
     * @param nether true if the template is the nether
     * @param progress told the percentage done as it goes up
     */
    public void addTemplate(Template template, boolean nether, IntConsumer progress) {
        // Block data and biome objects are shared within a template, so they can be looked up by identity
        Map<BlockData, int[]> blockCounters = new IdentityHashMap<>();
        Map<Biome, int[]> biomeCounters = new IdentityHashMap<>();
        int chunks = template.getSize();
        for (int chunkX = -chunks; chunkX < chunks; chunkX++) {
            for (int chunkZ = -chunks; chunkZ < chunks; chunkZ++) {
                TemplateChunk chunk = template.getChunk(chunkX, chunkZ);
                if (chunk != null) {
                    addBlocks(chunk, chunkX << 4, chunkZ << 4, nether, blockCounters);
                    addBiomes(template, chunkX, chunkZ, nether, biomeCounters);
                    addEntities(chunk, chunkX << 4, chunkZ << 4, nether);
                    addSpawners(chunk, chunkX << 4, chunkZ << 4, nether);
                }
            }
            progress.accept((chunkX + chunks + 1) * 100 / (chunks * 2));
        }
    }

    private void addBlocks(TemplateChunk chunk, int baseX, int baseZ, boolean nether, Map<BlockData, int[]> counters) {
        Kind kind = nether ? Kind.NETHER_BLOCK : Kind.BLOCK;
        chunk.forEachBlock((x, y, z, data) -> {
            int size = size(baseX + x, baseZ + z);
            if (size <= radius) {
                counters.computeIfAbsent(data, d -> counter(kind, d.getMaterial().getKey().getKey()))[size]++;
            }
        });
    }

    /**
     * Biomes are stored every four blocks. The one at sea level stands for the column, and a
     * few higher and lower pick up the cave and mountain biomes.
     */
    private void addBiomes(Template template, int chunkX, int chunkZ, boolean nether, Map<Biome, int[]> counters) {
        Kind kind = nether ? Kind.NETHER_BIOME : Kind.BIOME;
        for (int cell = 0; cell < 16; cell++) {
            int x = (cell & 3) << 2;
            int z = (cell >> 2) << 2;
            int size = size((chunkX << 4) + x, (chunkZ << 4) + z);
            for (int y : BIOME_HEIGHTS) {
                Biome biome = size <= radius ? template.getBiome(chunkX, chunkZ, x, y, z) : null;
                if (biome != null) {
                    counters.computeIfAbsent(biome, b -> counter(kind, b.getKey().getKey()))[size]++;
                }
            }
        }
    }

    private void addEntities(TemplateChunk chunk, int baseX, int baseZ, boolean nether) {
        for (EntityData e : chunk.getEntities()) {
            add(nether ? Kind.NETHER_ENTITY : Kind.ENTITY, e.entity().getType().getKey().getKey(),
                    size(baseX + e.relativeLoc().getBlockX(), baseZ + e.relativeLoc().getBlockZ()), 1);
        }
    }

    /**
     * A spawner is as good as the mob it makes, so it is recorded as that mob.
     */
    private void addSpawners(TemplateChunk chunk, int baseX, int baseZ, boolean nether) {
        for (ChestData tile : chunk.getChests()) {
            BlueprintCreatureSpawner spawner = tile.chest().getCreatureSpawner();
            if (spawner != null && spawner.getSpawnedType() != null) {
                add(nether ? Kind.NETHER_ENTITY : Kind.ENTITY, spawner.getSpawnedType().getKey().getKey(),
                        size(baseX + tile.relativeLoc().getBlockX(), baseZ + tile.relativeLoc().getBlockZ()), 1);
            }
        }
    }

    private static final int[] BIOME_HEIGHTS = { 64, 32, 0, -32, -52, 100, 160 };

    /**
     * Records the blocks of the starter blueprint, which every new box is given.
     * @param blocks block data strings by position relative to the centre of the box
     */
    public void addBlueprint(Map<org.bukkit.util.Vector, String> blocks) {
        blocks.forEach((pos, data) -> {
            // "minecraft:oak_log[axis=y]" names the block oak_log
            String name = data.replaceFirst("^minecraft:", "").replaceFirst("\\[.*$", "");
            if (!name.equals("air")) {
                add(Kind.BLOCK, name, sizeFor(pos.getBlockX(), pos.getBlockZ()), 1);
            }
        });
    }

    /**
     * Records the whole structures that are part of an area's land. Each counts as the
     * pieces it is made of, so that what asks for a village house is met by a village.
     * @param zones each structure's name, then its corners with x and z from the middle of the box
     * @param nether true if they are in the nether
     */
    public void addWholeStructures(List<String> zones, boolean nether) {
        for (String zone : zones) {
            String[] p = zone.split(",");
            try {
                // The box reaches the structure when it reaches its nearest edge
                int x = nearest(Integer.parseInt(p[1].trim()), Integer.parseInt(p[4].trim()), startX);
                int z = nearest(Integer.parseInt(p[3].trim()), Integer.parseInt(p[6].trim()), startZ);
                for (String name : piecesOf(p[0].trim())) {
                    add(nether ? Kind.NETHER_STRUCTURE : Kind.STRUCTURE, name, size(x, z), 1);
                }
            } catch (NumberFormatException | ArrayIndexOutOfBoundsException _) {
                // Not a structure entry
            }
        }
    }

    /**
     * @return the place between two edges that is nearest to where a box starts
     */
    private static int nearest(int min, int max, int start) {
        return Math.clamp(start, Math.min(min, max), Math.max(min, max));
    }

    /**
     * @param id the game's name for a whole structure
     * @return names in the style of the pieces it is built from, which is what the rules
     *         about structures are written in
     */
    public static List<String> piecesOf(String id) {
        if (id.startsWith("village_")) {
            String kind = "village/" + id.substring(8) + "/";
            return List.of(kind + WHOLE, kind + "villagers/" + WHOLE, "village/common/iron_golem",
                    "village/common/animals/cat_" + WHOLE, "village/common/animals/horses_" + WHOLE,
                    "village/common/animals/cows_" + WHOLE, "village/common/animals/pigs_" + WHOLE,
                    "village/common/animals/sheep_" + WHOLE);
        }
        String folder = switch (id) {
        case "mansion" -> "woodland_mansion";
        case "bastion_remnant" -> "bastion";
        case "ocean_ruin_cold", "ocean_ruin_warm" -> "underwater_ruin";
        case "shipwreck_beached" -> "shipwreck";
        case "nether_fossil" -> "nether_fossils";
        default -> family(id);
        };
        return List.of(folder + "/" + WHOLE);
    }

    /**
     * Ruined portals and abandoned camps come in a kind for each sort of land, and all of a
     * kind are built from the same pieces.
     */
    private static String family(String id) {
        for (String family : List.of("ruined_portal", "abandoned_camp")) {
            if (id.startsWith(family)) {
                return family;
            }
        }
        return id;
    }

    /**
     * Records the structures that are placed in every new box of an area.
     * @param section a dimension's section of a structures file: "x,y,z" to "name,rotation,mirror"
     * @param nether true if the section is for the nether
     */
    public void addStructures(ConfigurationSection section, boolean nether) {
        if (section == null) {
            return;
        }
        for (String key : section.getKeys(false)) {
            String[] xyz = key.split(",");
            String value = section.getString(key, "");
            try {
                int size = size(Integer.parseInt(xyz[0].trim()), Integer.parseInt(xyz[2].trim()));
                add(nether ? Kind.NETHER_STRUCTURE : Kind.STRUCTURE, value.split(",")[0].trim(), size, 1);
            } catch (NumberFormatException | ArrayIndexOutOfBoundsException _) {
                // Not a structure entry
            }
        }
    }
}
