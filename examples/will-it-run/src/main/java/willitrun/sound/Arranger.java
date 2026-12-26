// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.sound;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Arranges a {@link Song} for the Mega Drive, as an SMPS package that OpenGGF plays with Sonic 3 &amp; Knuckles' own
 * sound driver: five FM channels, three PSG channels, and the drums as samples on the sixth FM channel.
 *
 * <p>The driver reads its tracks once in every 60 Hz frame, so notes start on whole frames. Each MIDI channel in turn,
 * the first being the most important, gets FM channels that are free for the whole of a note, then PSG channels.
 */
final class Arranger {
    /** The driver's own frame rate. */
    static final int FRAMES = 60;
    private static final int FM = 5, PSG = 3, LANES = FM + PSG;
    private static final int BASE = 0x8000, LARGEST = 0x8000, HEADER = 6 + 4 * (1 + FM) + 6 * PSG;
    private static final int REST = 0x80, FIRST_NOTE = 0x81, LAST_NOTE = 0xdf;
    private static final int PAN = 0xe0, DETUNE = 0xe1, VOLUME = 0xe4, TIE = 0xe7, VOICE = 0xef, STOP = 0xf2, SHAPE = 0xf5,
            JUMP = 0xf6, CALL = 0xf8, RETURN = 0xf9;
    /**
     * Songs are written well below the chip's full level. Each is turned up until its louder notes are this far below
     * it, which is where the ROMs' own songs sit. In 0.75 dB steps.
     */
    private static final int HEADROOM = 7;
    /** Long chords add up. This is the most they may, in decibels above one voice at full level. */
    private static final double FULLEST = 5;
    /** The PSG at full volume is this far below an FM voice, allowing for how a square wave stands out. In 0.75 dB steps. */
    private static final int PSG_BELOW = 8;

    private static final class Note {
        int start, end, channel, key, instrument, velocity;
    }

    private final MusicPlayer player;
    private final byte[] bank;
    private final int frames;
    private final boolean loop;
    /** The volume and pitch bend of each MIDI channel in every frame. */
    private final byte[][] volumes = new byte[16][], bends = new byte[16][];
    private final List<Note> notes = new ArrayList<>(), strikes = new ArrayList<>();
    private final List<TreeMap<Integer, Note>> lanes = new ArrayList<>();
    /** Added to every note's own level. */
    private final int turn;

    Arranger(Song song, byte[] genmidi, boolean loop) {
        player = new MusicPlayer(genmidi, 8000);
        bank = genmidi;
        this.loop = loop;
        frames = Math.max(1, frame(song.length));
        read(song);
        turn = turn();
        for (int i = 0; i < LANES; i++) lanes.add(new TreeMap<>());
        share();
    }

    /** The package's files by name, or null for a song that cannot be arranged. */
    static Map<String, byte[]> arrange(Song song, byte[] genmidi, boolean loop) {
        if (genmidi.length < MusicPlayer.HEADER + (MusicPlayer.INSTRUMENTS + MusicPlayer.PERCUSSION) * MusicPlayer.INSTRUMENT_SIZE)
            return null;
        return new Arranger(song, genmidi, loop).write();
    }

    private static int frame(long micros) { return (int) ((micros * FRAMES + 500_000) / 1_000_000); }

    // The score

    private void read(Song song) {
        int[] instruments = new int[16];
        int[] volume = new int[16], bend = new int[16], volumeFrom = new int[16], bendFrom = new int[16];
        Arrays.fill(volume, 100);
        Arrays.fill(bend, 64);
        for (int i = 0; i < 16; i++) {
            volumes[i] = new byte[frames];
            bends[i] = new byte[frames];
        }
        Map<Integer, Note> held = new HashMap<>();
        for (int i = 0; i < song.count; i++) {
            int event = song.events[i], channel = event >> 16 & 15, first = event >> 8 & 255, second = event & 255;
            int now = Math.min(frame(song.times[i]), frames);
            int kind = event >> 24;
            if (kind == Song.ON && second == 0) kind = Song.OFF;
            switch (kind) {
                case Song.OFF -> release(held.remove(channel << 8 | first), now);
                case Song.ON -> {
                    release(held.remove(channel << 8 | first), now);
                    if (now == frames || channel == Song.PERCUSSION && (first < 35 || first > 81)) break;
                    Note note = new Note();
                    note.start = now;
                    note.end = frames;
                    note.channel = channel;
                    note.key = channel == Song.PERCUSSION ? 60 : first;
                    note.instrument = channel == Song.PERCUSSION ? MusicPlayer.INSTRUMENTS + first - 35 : instruments[channel];
                    note.velocity = second;
                    held.put(channel << 8 | first, note);
                    (channel == Song.PERCUSSION ? strikes : notes).add(note);
                }
                case Song.PROGRAM -> instruments[channel] = first;
                case Song.CONTROL -> {
                    if (first == Song.VOLUME) {
                        Arrays.fill(volumes[channel], volumeFrom[channel], Math.max(now, volumeFrom[channel]), (byte) volume[channel]);
                        volumeFrom[channel] = now;
                        volume[channel] = second;
                    } else if (first == Song.ALL_NOTES_OFF) {
                        for (var entries = held.entrySet().iterator(); entries.hasNext(); ) {
                            var entry = entries.next();
                            if (entry.getKey() >> 8 != channel) continue;
                            release(entry.getValue(), now);
                            entries.remove();
                        }
                    }
                }
                case Song.BEND -> {
                    Arrays.fill(bends[channel], bendFrom[channel], Math.max(now, bendFrom[channel]), (byte) (bend[channel] - 64));
                    bendFrom[channel] = now;
                    bend[channel] = second;
                }
                default -> { }
            }
        }
        for (int i = 0; i < 16; i++) {
            Arrays.fill(volumes[i], volumeFrom[i], frames, (byte) volume[i]);
            Arrays.fill(bends[i], bendFrom[i], frames, (byte) (bend[i] - 64));
        }
    }

    private void release(Note note, int now) {
        if (note != null) note.end = Math.min(frames, Math.max(note.start + 1, now));
    }

    private int turn() {
        if (notes.isEmpty()) return HEADROOM;
        int[] levels = notes.stream().mapToInt(n -> player.level(n.velocity, volumes[n.channel][n.start])).sorted().toArray();
        double power = 0;
        for (Note n : notes) power += (n.end - n.start) * Math.pow(10, -0.075 * player.level(n.velocity, volumes[n.channel][n.start]));
        // A tenth of the notes are louder than the one looked at.
        return Math.max(HEADROOM - levels[levels.length / 10], (int) Math.round((10 * Math.log10(power / frames) - FULLEST) / 0.75));
    }

    /** The driver's volume, up to 127, for a note turned down this far. */
    private int volume(int level, int scaling, boolean psg, int quietest) {
        // A channel faded right out stays silent however far the song is turned up.
        level = level == 63 ? 127 : level + scaling;
        return psg ? 127 - 8 * Math.clamp((level + turn - PSG_BELOW) * 3 / 8, 0, 15) : 127 - Math.clamp(level + turn, 0, quietest);
    }

    /** Gives every note a channel of its own. */
    private void share() {
        notes.sort(Comparator.<Note>comparingInt(n -> n.channel).thenComparingInt(n -> n.start).thenComparingInt(n -> n.key));
        for (Note note : notes) {
            int lane = best(note, 0, FM);
            if (lane < 0 && player.level(note.velocity, volumes[note.channel][note.start]) < 63
                    && hertz(note, 0) >= 111) lane = best(note, FM, LANES);
            if (lane < 0) {
                // Nobody is free for all of it. Settle for the longest beginning.
                int longest = Math.max(3, (note.end - note.start) / 3);
                boolean high = hertz(note, 0) >= 111;
                for (int i = 0; i < (high ? LANES : FM); i++) {
                    var before = lanes.get(i).floorEntry(note.start);
                    if (before != null && before.getValue().end > note.start) continue;
                    Integer after = lanes.get(i).higherKey(note.start);
                    if (after != null && after - note.start > longest) {
                        longest = after - note.start;
                        lane = i;
                    }
                }
                if (lane < 0) continue;
                note.end = note.start + longest;
            }
            lanes.get(lane).put(note.start, note);
        }
    }

    /** The channel that leaves the most room around the note, so that neighbours can fade out. */
    private int best(Note note, int from, int to) {
        int best = -1, bestRoom = -1;
        for (int i = from; i < to; i++) {
            var before = lanes.get(i).floorEntry(note.start);
            var after = lanes.get(i).higherEntry(note.start);
            int ended = before == null ? 0 : before.getValue().end, begins = after == null ? frames : after.getKey();
            if (ended > note.start || begins < note.end) continue;
            int room = Math.min(30, note.start - ended) + Math.min(30, begins - note.end);
            if (before != null && before.getValue().instrument == note.instrument) room += 4;
            if (room > bestRoom) {
                bestRoom = room;
                best = i;
            }
        }
        return best;
    }

    private double hertz(Note note, int bend) {
        return Patches.hertz(player.frequency(note.instrument, 0, player.note(note.instrument, note.key), bend));
    }

    // The tracks

    /** One channel's commands, each kept whole so that repeats can become subroutines. */
    private static final class Track {
        final List<byte[]> commands = new ArrayList<>();
        int size;

        void add(int... bytes) {
            byte[] command = new byte[bytes.length];
            for (int i = 0; i < bytes.length; i++) command[i] = (byte) bytes[i];
            commands.add(command);
            size += command.length;
        }

        void rest(int count) {
            for (; count > 0; count -= 127) add(REST, Math.min(127, count));
        }

        void tie(int count) {
            for (; count > 0; count -= 127) add(TIE, Math.min(127, count));
        }
    }

    Map<String, byte[]> write() {
        // Less detail for the few scores that do not fit.
        for (int detail = 0; ; detail++) {
            Patches patches = new Patches(player, bank, 4 << detail);
            Drums drums = new Drums(bank, strikes(), frames, turn);
            List<Track> tracks = new ArrayList<>();
            tracks.add(drumTrack(drums));
            for (int i = 0; i < LANES; i++) tracks.add(track(lanes.get(i), i >= FM, patches, detail));
            byte[] song = song(tracks);
            if (song.length <= LARGEST && patches.voiceCount() <= 256 && patches.envelopes().size() <= 255) return files(song, patches, drums);
            if (detail == 5) return null;
        }
    }

    private List<Drums.Strike> strikes() {
        List<Drums.Strike> result = new ArrayList<>();
        for (Note n : strikes) {
            int volume = volumes[Song.PERCUSSION][n.start] & 255;
            if (player.level(n.velocity, volume) < 63)
                result.add(new Drums.Strike(n.start, n.instrument - MusicPlayer.INSTRUMENTS + 35, n.velocity, volume, n.end - n.start));
        }
        return result;
    }

    private Track drumTrack(Drums drums) {
        Track track = new Track();
        int now = 0;
        for (var hit : drums.hits.entrySet()) {
            int start = hit.getKey();
            track.rest(start - now);
            Integer next = drums.hits.higherKey(start);
            int length = (next == null ? frames : next) - start;
            track.add(FIRST_NOTE + hit.getValue(), Math.min(127, length));
            // A rest leaves the sample playing.
            track.rest(length - 127);
            now = start + length;
        }
        if (!drums.hits.isEmpty()) track.rest(frames - now);
        return track;
    }

    private Track track(TreeMap<Integer, Note> lane, boolean psg, Patches patches, int detail) {
        Track track = new Track();
        int now = 0, voice = -1, volume = -1, detune = Integer.MIN_VALUE;
        for (Note note : lane.values()) {
            byte[] loudness = volumes[note.channel], bend = bends[note.channel];
            int scaling = psg ? 0 : patches.scaling(note.instrument, note.key);
            int level = player.level(note.velocity, loudness[note.start]);
            if (level == 63) continue;
            track.rest(note.start - now);
            now = note.start;
            int quietest = 127, divisor = 1;
            if (psg) {
                int shape = patches.envelope(note.instrument);
                if (shape != voice) track.add(SHAPE, voice = shape);
            } else {
                Patches.Voice wanted = patches.voice(note.instrument, note.key, level);
                if (wanted.id() != voice) track.add(VOICE, voice = wanted.id());
                quietest = wanted.quietest();
                divisor = wanted.divisor();
            }
            int pitch = pitch(patches.hertz(note.instrument, note.key, bend[note.start]) / divisor, psg);
            int at = note.start;
            boolean started = false;
            while (at < note.end) {
                int turned = volume(level, scaling, psg, quietest);
                if (Math.abs(turned - volume) > (started ? detail : 0)) track.add(VOLUME, volume = turned);
                int fine = fine(patches.hertz(note.instrument, note.key, bend[at]) / divisor, pitch, psg);
                if (Math.abs(fine - detune) > 1 + 2 * detail || detune == Integer.MIN_VALUE) track.add(DETUNE, detune = fine);
                // On to the next frame in which something changes enough to matter.
                int next = at + 1;
                for (; next < note.end; next++) {
                    if (loudness[next] == loudness[next - 1] && bend[next] == bend[next - 1]) continue;
                    level = player.level(note.velocity, loudness[next]);
                    int then = fine(patches.hertz(note.instrument, note.key, bend[next]) / divisor, pitch, psg);
                    int louder = volume(level, scaling, psg, quietest);
                    if (Math.abs(louder - volume) > detail || Math.abs(then - detune) > 1 + 2 * detail) break;
                }
                int length = next - at;
                if (started) track.tie(length);
                else {
                    track.add(FIRST_NOTE + pitch, Math.min(127, length));
                    track.tie(length - 127);
                }
                started = true;
                at = next;
            }
            now = note.end;
        }
        if (!track.commands.isEmpty()) track.rest(frames - now);
        return track;
    }

    /** The driver's note: semitones above the FM channels' lowest C, or above C two octaves up for the PSG. */
    private static int pitch(double hertz, boolean psg) {
        double lowest = psg ? 65.406 : 16.352;
        int semitone = (int) Math.round(12 * Math.log(hertz / lowest) / Math.log(2));
        return Math.clamp(semitone, 0, psg ? 81 : 94);
    }

    /** How far the driver's table is from the pitch wanted, in the chip's own units. */
    private static int fine(double hertz, int pitch, boolean psg) {
        double wanted, table;
        if (psg) {
            table = Math.round(3_579_545 / 32.0 / (65.406 * Math.pow(2, pitch / 12.0)));
            wanted = 3_579_545 / 32.0 / hertz;
        } else {
            table = 644 * Math.pow(2, pitch % 12 / 12.0);
            wanted = hertz * (1 << 21) / 53_267 / (1 << pitch / 12);
        }
        return (int) Math.clamp(Math.round(wanted - table), -127, 127);
    }

    // The package

    /** Lays out the header and tracks. Tables here are little-endian, as the driver's Z80 is. */
    private byte[] song(List<Track> tracks) {
        int size = HEADER;
        for (Track track : tracks) size += track.size + 3;
        Repeats repeats = size > LARGEST ? new Repeats(tracks.stream().map(t -> t.commands).toList()) : null;
        int at = HEADER;
        List<List<byte[]>> written = new ArrayList<>(), routines = repeats == null ? List.of() : repeats.routines;
        for (int i = 0; i < tracks.size(); i++) written.add(repeats == null ? tracks.get(i).commands : repeats.tracks.get(i));
        int[] starts = new int[tracks.size()], calls = new int[routines.size()];
        for (int i = 0; i < starts.length; i++) {
            starts[i] = at;
            at += length(written.get(i)) + (written.get(i).isEmpty() || !loop ? 1 : 3);
        }
        for (int i = 0; i < calls.length; i++) {
            calls[i] = at;
            at += length(routines.get(i)) + 1;
        }
        byte[] song = new byte[at];
        song[2] = 1 + FM;
        song[3] = PSG;
        // One tick a frame.
        song[4] = 1;
        for (int i = 0; i < starts.length; i++) {
            word(song, i <= FM ? 6 + 4 * i : 6 + 4 * (1 + FM) + 6 * (i - 1 - FM), BASE + starts[i]);
            int end = copy(written.get(i), song, starts[i], calls);
            if (written.get(i).isEmpty() || !loop) song[end] = (byte) STOP;
            else {
                song[end] = (byte) JUMP;
                word(song, end + 1, BASE + starts[i]);
            }
        }
        for (int i = 0; i < calls.length; i++) song[copy(routines.get(i), song, calls[i], calls)] = (byte) RETURN;
        return song;
    }

    private static int length(List<byte[]> commands) {
        int length = 0;
        for (byte[] command : commands) length += command.length;
        return length;
    }

    private static int copy(List<byte[]> commands, byte[] to, int at, int[] calls) {
        for (byte[] command : commands) {
            System.arraycopy(command, 0, to, at, command.length);
            if ((command[0] & 255) == CALL) word(to, at + 1, BASE + calls[command[1] & 255 | (command[2] & 255) << 8]);
            at += command.length;
        }
        return at;
    }

    private static void word(byte[] to, int at, int value) {
        to[at] = (byte) value;
        to[at + 1] = (byte) (value >> 8);
    }

    private Map<String, byte[]> files(byte[] song, Patches patches, Drums drums) {
        Map<String, byte[]> files = new LinkedHashMap<>();
        StringBuilder assets = new StringBuilder(), keys = new StringBuilder(), shapes = new StringBuilder(), samples = new StringBuilder();
        byte[] table = patches.voices();
        for (int i = 0; i < patches.voiceCount(); i++) {
            asset(assets, "fm/" + i, "FM_VOICE", "voices/global.bin", Arrays.copyOfRange(table, 25 * i, 25 * i + 25));
            keys.append(i == 0 ? "" : ",").append("\"fm/").append(i).append('"');
        }
        if (table.length > 0) files.put("voices/global.bin", table);
        for (int i = 0; i < patches.envelopes().size(); i++) {
            String path = "psg/asset-%03d.bin".formatted(i + 1);
            asset(assets, "psg/" + i, "PSG_VOLUME", path, patches.envelopes().get(i));
            files.put(path, patches.envelopes().get(i));
            shapes.append(i == 0 ? "" : ",").append("{\"asset\":\"psg/").append(i).append("\",\"slot\":").append(i + 1).append('}');
        }
        for (int i = 0; i < drums.samples.size(); i++) {
            String path = "dac/asset-%03d.pcm".formatted(i);
            asset(assets, "dac/" + i, "DAC_SAMPLE", path, drums.samples.get(i));
            files.put(path, drums.samples.get(i));
            samples.append(i == 0 ? "" : ",").append("{\"asset\":\"dac/").append(i).append("\",\"note\":").append(FIRST_NOTE + i)
                    .append(",\"rate\":").append(drums.rate).append('}');
        }
        files.put("track.bin", song);
        String hash = hash(song);
        String manifest = """
                {"schemaVersion":4,"driver":"s3k","profile":"portable",
                "package":{"id":"will-it-run","name":"A song from the player's WAD","version":"1.0.0","authors":[],"license":null,"rights":null},
                "generator":{"tool":"Will It Run?","version":"1","openggfAudio":"0.8"},
                "provenance":{"containsRomDerivedData":false,"containsRetailSongData":false,"derivedFromRetailSong":null,"warnings":[]},
                "requires":{"stockAssets":false,"games":[]},"driverOptions":{},"source":null,
                "bank":{"form":"embedded","path":"track.bin","sha256":"%s","assembledSha256":"%s","base":%d,"headerOffset":0,
                "localVoiceCount":0,"previewFrames":%d,"relocations":[],"relocationsComplete":false,"fills":[]},
                "globalVoices":%s,"assets":[%s],"envelopeBindings":[%s],"dacBindings":[%s]}
                """.formatted(hash, hash, BASE, frames, table.length == 0 ? "null"
                : "{\"path\":\"voices/global.bin\",\"sha256\":\"" + hash(table) + "\",\"voices\":[" + keys + "]}", assets, shapes, samples);
        files.put("manifest.json", manifest.getBytes(StandardCharsets.UTF_8));
        return files;
    }

    private static void asset(StringBuilder to, String key, String kind, String path, byte[] bytes) {
        to.append(to.isEmpty() ? "" : ",").append("""
                {"key":"%s","kind":"%s","id":"%s","name":"%s","origin":{"type":"original"},"path":"%s","sha256":"%s"}"""
                .formatted(key, kind, key, key, path, hash(bytes)));
    }

    private static String hash(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}
