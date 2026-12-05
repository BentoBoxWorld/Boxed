package world.bentobox.boxed.generators.template;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.function.IntConsumer;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.InflaterInputStream;

import org.tukaani.xz.LZMA2Options;
import org.tukaani.xz.XZInputStream;
import org.tukaani.xz.XZOutputStream;

/**
 * A template packed tightly, to be passed on. A template file compresses each chunk by
 * itself so that any chunk can be read alone, which costs space. A pack holds the same
 * chunks as one stream, compressed together, and is a little over half the size. It cannot
 * be played from: it is unpacked into a template file once.
 * <p>
 * Layout: magic, then one xz stream of the half-width in chunks, the seed, the biomes of
 * every chunk and the data of every chunk, each chunk as its length and its bytes before
 * a template file compresses them.
 *
 * @author tastybento
 */
public final class TemplatePack {

    private static final int MAGIC = 0x42585031; // BXP1
    /**
     * Widest template a pack can hold, in chunks from the middle. Guards against damaged files.
     */
    private static final int MAX_SIZE = 512;
    /**
     * Largest chunk a pack can hold. Guards against damaged files.
     */
    private static final int MAX_CHUNK_BYTES = 64 * 1024 * 1024;
    /**
     * How hard to compress. 6 needs 9 MB of memory to unpack.
     */
    private static final int PRESET = 6;
    /**
     * How long and how deep the packer looks for a match. These are the "extreme" values of
     * xz: packing takes twice as long and the pack is an eighth smaller. Unpacking is not slower.
     */
    private static final int NICE_LENGTH = 273;
    private static final int DEPTH = 512;

    private TemplatePack() {
        // Only static methods
    }

    /**
     * Packs a template.
     * @param template a template file
     * @param to where the pack is written. It is not closed.
     * @param progress told the percentage done as it goes up
     * @throws IOException if the template cannot be read or the pack cannot be written
     */
    public static void pack(File template, OutputStream to, IntConsumer progress) throws IOException {
        new DataOutputStream(to).writeInt(MAGIC);
        try (TemplateFile file = new TemplateFile(template)) {
            LZMA2Options options = new LZMA2Options(PRESET);
            options.setNiceLen(NICE_LENGTH);
            options.setDepthLimit(DEPTH);
            XZOutputStream xz = new XZOutputStream(to, options);
            DataOutputStream out = new DataOutputStream(xz);
            int size = file.getSize();
            out.writeInt(size);
            out.writeLong(file.getSeed());
            for (RawBiomes biomes : file.readBiomes()) {
                out.writeBoolean(biomes != null);
                if (biomes != null) {
                    biomes.write(out);
                }
            }
            for (int x = -size; x < size; x++) {
                for (int z = -size; z < size; z++) {
                    byte[] chunk = inflate(file.read(x, z));
                    out.writeInt(chunk.length);
                    out.write(chunk);
                }
                progress.accept((x + size + 1) * 100 / (size * 2));
            }
            out.flush();
            xz.finish();
        }
    }

    /**
     * Unpacks a template. Nothing is left behind if it fails.
     * @param from a pack. It is not closed.
     * @param template the template file to make
     * @throws IOException if the pack cannot be read or the template cannot be written
     */
    public static void unpack(InputStream from, File template) throws IOException {
        if (new DataInputStream(from).readInt() != MAGIC) {
            throw new IOException("Not a packed Boxed template");
        }
        DataInputStream in = new DataInputStream(new XZInputStream(from));
        int size = in.readInt();
        if (size <= 0 || size > MAX_SIZE) {
            throw new IOException("The packed template is damaged");
        }
        long seed = in.readLong();
        int width = size * 2;
        RawBiomes[] biomes = new RawBiomes[width * width];
        for (int i = 0; i < biomes.length; i++) {
            if (in.readBoolean()) {
                biomes[i] = RawBiomes.read(in);
            }
        }
        // Closing the writer finishes the file, unless the build was given up
        try (TemplateFile.Writer writer = new TemplateFile.Writer(template, size, seed)) {
            try {
                for (int i = 0; i < biomes.length; i++) {
                    int length = in.readInt();
                    if (length < 0 || length > MAX_CHUNK_BYTES) {
                        throw new IOException("The packed template is damaged");
                    }
                    if (length > 0 || biomes[i] != null) {
                        writer.put(i / width - size, i % width - size, deflate(in.readNBytes(length)), biomes[i]);
                    }
                }
            } catch (IOException | RuntimeException e) {
                writer.abort();
                throw e;
            }
        }
    }

    private static byte[] inflate(byte[] data) throws IOException {
        if (data.length == 0) {
            return data;
        }
        try (InflaterInputStream in = new InflaterInputStream(new ByteArrayInputStream(data))) {
            return in.readAllBytes();
        }
    }

    private static byte[] deflate(byte[] data) throws IOException {
        if (data.length == 0) {
            return data;
        }
        ByteArrayOutputStream bytes = new ByteArrayOutputStream(data.length / 4 + 64);
        try (DeflaterOutputStream out = new DeflaterOutputStream(bytes)) {
            out.write(data);
        }
        return bytes.toByteArray();
    }
}
