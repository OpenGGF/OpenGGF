package sonicbros.ui;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/**
 * How long each voice clip in this mod's audio manifest lasts, in scene ticks (60 a second).
 * The lengths are read from the clips themselves when the mod registers: an Ogg Vorbis stream's
 * last page carries its total sample count (the granule position) and the first page its sample
 * rate, so nothing is decoded and no length is typed in by hand.
 *
 * <p>A clip has two lengths. Its <em>speech</em> length is how long the words last: the voice
 * queue waits that long before the next line, so a reverb tail rings on under it. The announcer's
 * clips carry it as the Vorbis comment {@code SPEECH_SAMPLES} (written by
 * {@code tools/bake_announcer.py}); a clip without the tag speaks for its whole length. Its
 * <em>file</em> length includes the tail.
 */
public final class VoiceClips {
    /** Scene ticks per second. */
    public static final int TICK_RATE = 60;
    /** A clip larger than this is not a voice line. */
    public static final int MAX_CLIP_BYTES = 1 << 20;
    /** The Vorbis comment that carries a clip's speech length in samples. */
    public static final String SPEECH_TAG = "SPEECH_SAMPLES";

    /** Reads one mod asset by its manifest path. */
    @FunctionalInterface
    public interface Reader {
        byte[] read(String assetPath) throws IOException;
    }

    /** One clip's lengths in ticks, and whether its speech length came from the tag. */
    record Clip(int speechTicks, int fileTicks, boolean tagged) {}

    private final Map<String, Clip> clips;

    private VoiceClips(Map<String, Clip> clips) {
        this.clips = Map.copyOf(clips);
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
        Map<String, Clip> clips = new HashMap<>();
        String id = null;
        for (String raw : manifestYaml.split("\n")) {
            String line = raw.strip();
            if (line.startsWith("- id:")) id = value(line.substring(5));
            else if (line.startsWith("assetPath:") && id != null) {
                String path = value(line.substring(10));
                if (path.endsWith(".ogg")) clips.put(id, clipOf(reader.read(path), path));
                id = null;
            }
        }
        return new VoiceClips(clips);
    }

    private static String value(String s) {
        String v = s.strip();
        if (v.length() >= 2 && (v.startsWith("\"") && v.endsWith("\"") || v.startsWith("'") && v.endsWith("'"))) {
            v = v.substring(1, v.length() - 1);
        }
        return v;
    }

    /**
     * How long the line's words last in ticks, rounded up: what the voice queue waits before the
     * next line. 0 for an id the manifest does not declare.
     */
    public int ticks(String id) {
        Clip clip = clips.get(id);
        return clip == null ? 0 : clip.speechTicks();
    }

    /** The whole clip's length in ticks, rounded up, reverb tail included; 0 for an undeclared id. */
    public int fileTicks(String id) {
        Clip clip = clips.get(id);
        return clip == null ? 0 : clip.fileTicks();
    }

    /** Whether the clip carries its speech length as the {@link #SPEECH_TAG} comment. */
    public boolean tagged(String id) {
        Clip clip = clips.get(id);
        return clip != null && clip.tagged();
    }

    /** The measured ids and their speech lengths, for tests. */
    public Map<String, Integer> all() {
        Map<String, Integer> speech = new HashMap<>();
        clips.forEach((id, clip) -> speech.put(id, clip.speechTicks()));
        return speech;
    }

    static Clip clipOf(byte[] ogg, String name) throws IOException {
        long samples = samples(ogg);
        int rate = sampleRate(ogg);
        if (samples <= 0 || rate <= 0) throw new IOException(name + ": no Vorbis length");
        long speech = speechSamples(ogg);
        if (speech > samples) throw new IOException(name + ": " + SPEECH_TAG + " " + speech + " is longer than the clip");
        return new Clip(ticksOf(speech < 0 ? samples : speech, rate), ticksOf(samples, rate), speech >= 0);
    }

    private static int ticksOf(long samples, int rate) {
        return (int) ((samples * TICK_RATE + rate - 1) / rate);
    }

    /**
     * The {@link #SPEECH_TAG} comment's sample count, or -1 when the clip has none. The comment
     * header is the stream's second packet, reassembled from the page segments it spans.
     */
    public static long speechSamples(byte[] ogg) throws IOException {
        byte[] comments = packet(ogg, 1);
        // Comment packet: type 3, "vorbis", vendor (length-prefixed), then a counted list of length-prefixed
        // KEY=value strings; all lengths are 32-bit little-endian.
        if (comments.length < 15 || comments[0] != 3
                || !"vorbis".equals(new String(comments, 1, 6, StandardCharsets.US_ASCII))) {
            throw new IOException("no Vorbis comment header");
        }
        int at = 7;
        at += 4 + (int) field(comments, at);
        long count = field(comments, at);
        at += 4;
        String key = SPEECH_TAG + "=";
        for (long i = 0; i < count; i++) {
            int length = (int) field(comments, at);
            at += 4;
            if (length < 0 || at + length > comments.length) throw new IOException("broken Vorbis comment");
            String comment = new String(comments, at, length, StandardCharsets.UTF_8);
            at += length;
            if (comment.regionMatches(true, 0, key, 0, key.length())) {
                try {
                    long value = Long.parseLong(comment.substring(key.length()).strip());
                    if (value > 0) return value;
                } catch (NumberFormatException ignored) {
                    // Falls through to the error below.
                }
                throw new IOException("bad " + comment);
            }
        }
        return -1;
    }

    private static long field(byte[] b, int at) throws IOException {
        if (at < 0 || at + 4 > b.length) throw new IOException("truncated Vorbis comment header");
        return le(b, at, 4);
    }

    /** Packet {@code index} (0 is the identification header) of the stream's first logical bitstream. */
    private static byte[] packet(byte[] ogg, int index) throws IOException {
        ByteArrayOutputStream current = new ByteArrayOutputStream();
        int packets = 0;
        int at = 0;
        while (at < ogg.length) {
            if (!capture(ogg, at)) throw new IOException("broken Ogg page at byte " + at);
            int segments = ogg[at + 26] & 0xFF;
            if (at + 27 + segments > ogg.length) throw new IOException("truncated Ogg page at byte " + at);
            int data = at + 27 + segments;
            for (int i = 0; i < segments; i++) {
                int lacing = ogg[at + 27 + i] & 0xFF;
                if (data + lacing > ogg.length) throw new IOException("truncated Ogg page at byte " + at);
                if (packets == index) current.write(ogg, data, lacing);
                data += lacing;
                if (lacing < 255) {
                    if (packets == index) return current.toByteArray();
                    packets++;
                }
            }
            at = data;
        }
        throw new IOException("the Ogg stream ends before packet " + index);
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
