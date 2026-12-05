package sonicbros.ui;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/**
 * How long each voice clip in this mod's audio manifest lasts, in scene ticks (60 a second).
 * The lengths are read from the clips themselves when the mod registers: an Ogg Vorbis stream's
 * last page carries its total sample count (the granule position) and the first page its sample
 * rate, so nothing is decoded and no length is typed in by hand.
 */
public final class VoiceClips {
    /** Scene ticks per second. */
    public static final int TICK_RATE = 60;
    /** A clip larger than this is not a voice line. */
    public static final int MAX_CLIP_BYTES = 1 << 20;

    /** Reads one mod asset by its manifest path. */
    @FunctionalInterface
    public interface Reader {
        byte[] read(String assetPath) throws IOException;
    }

    private final Map<String, Integer> ticks;

    private VoiceClips(Map<String, Integer> ticks) {
        this.ticks = Map.copyOf(ticks);
    }

    /** No clips: every line is one tick long (for hosts and tests without the mod's assets). */
    public static VoiceClips none() {
        return new VoiceClips(Map.of());
    }

    /**
     * Every OGG sound effect declared in {@code manifestYaml} ({@code - id:} followed by its
     * {@code assetPath:}), measured by reading the clip through {@code reader}.
     */
    public static VoiceClips read(String manifestYaml, Reader reader) throws IOException {
        Map<String, Integer> ticks = new HashMap<>();
        String id = null;
        for (String raw : manifestYaml.split("\n")) {
            String line = raw.strip();
            if (line.startsWith("- id:")) id = value(line.substring(5));
            else if (line.startsWith("assetPath:") && id != null) {
                String path = value(line.substring(10));
                if (path.endsWith(".ogg")) ticks.put(id, ticksOf(reader.read(path), path));
                id = null;
            }
        }
        return new VoiceClips(ticks);
    }

    private static String value(String s) {
        String v = s.strip();
        if (v.length() >= 2 && (v.startsWith("\"") && v.endsWith("\"") || v.startsWith("'") && v.endsWith("'"))) {
            v = v.substring(1, v.length() - 1);
        }
        return v;
    }

    /** The clip's length in ticks, rounded up, or 0 for an id the manifest does not declare. */
    public int ticks(String id) {
        return ticks.getOrDefault(id, 0);
    }

    /** The measured ids and their lengths, for tests. */
    public Map<String, Integer> all() {
        return ticks;
    }

    static int ticksOf(byte[] ogg, String name) throws IOException {
        long samples = samples(ogg);
        int rate = sampleRate(ogg);
        if (samples <= 0 || rate <= 0) throw new IOException(name + ": no Vorbis length");
        return (int) ((samples * TICK_RATE + rate - 1) / rate);
    }

    /** The sample rate from the Vorbis identification header on the first page. */
    public static int sampleRate(byte[] ogg) throws IOException {
        if (!capture(ogg, 0)) throw new IOException("not an Ogg stream");
        int body = 27 + (ogg[26] & 0xFF);
        // Identification packet: type 1, "vorbis", version (4), channels (1), sample rate (4, little-endian).
        if (body + 16 > ogg.length || ogg[body] != 1
                || !"vorbis".equals(new String(ogg, body + 1, 6, StandardCharsets.US_ASCII))) {
            throw new IOException("not an Ogg Vorbis stream");
        }
        return (int) le(ogg, body + 12, 4);
    }

    /**
     * The total sample count: the granule position of the stream's last page that sets one,
     * walking the pages from the start by their header and segment sizes.
     */
    public static long samples(byte[] ogg) throws IOException {
        long last = -1;
        int at = 0;
        while (at < ogg.length) {
            if (!capture(ogg, at)) throw new IOException("broken Ogg page at byte " + at);
            int segments = ogg[at + 26] & 0xFF;
            if (at + 27 + segments > ogg.length) throw new IOException("truncated Ogg page at byte " + at);
            int size = 27 + segments;
            for (int i = 0; i < segments; i++) size += ogg[at + 27 + i] & 0xFF;
            long granule = le(ogg, at + 6, 8);
            if (granule != -1) last = granule;
            at += size;
        }
        if (at != ogg.length || last < 0) throw new IOException("no complete Ogg stream with a granule position");
        return last;
    }

    private static boolean capture(byte[] b, int at) {
        return at + 27 <= b.length && b[at] == 'O' && b[at + 1] == 'g' && b[at + 2] == 'g' && b[at + 3] == 'S'
                && b[at + 4] == 0;
    }

    private static long le(byte[] b, int at, int n) {
        long v = 0;
        for (int i = n - 1; i >= 0; i--) v = (v << 8) | (b[at + i] & 0xFF);
        return v;
    }
}
