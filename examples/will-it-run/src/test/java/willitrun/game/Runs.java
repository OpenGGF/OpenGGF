// Derived from Doom: Copyright (C) 1993-1996 Id Software, Inc.; Copyright (C) 2005-2014 Simon Howard.
// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.game;

import java.io.IOException;
import java.io.InputStream;
import java.io.PrintStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Assumptions;
import willitrun.api.AudioOut;
import willitrun.api.SaveStore;

/**
 * Starts the game without a host. Also a command line that writes demos' states in the reference build's format:
 *
 * <pre>java -cp target/will-it-run-core/main:target/will-it-run-core/test:examples/will-it-run/src/main/resources \
 *     willitrun.game.Runs [iwad] [DEMO1,DEMO2...] [output directory] [detail tics, comma separated]</pre>
 */
public final class Runs {
    static final long FNV_START = 0xcbf29ce484222325L;

    private Runs() { }

    /** The player's WAD from DOOM_WAD; skips the calling test when there is none. */
    public static byte[] wad() {
        String path = System.getenv("DOOM_WAD");
        Assumptions.assumeTrue(path != null && !path.isBlank(), "DOOM_WAD is not set");
        try {
            return Files.readAllBytes(Path.of(path));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static long fnv(long hash, String text) {
        for (int i = 0; i < text.length(); i++) hash = (hash ^ text.charAt(i)) * 0x100000001b3L;
        return hash;
    }

    /** Files in memory. */
    public static final class MemoryStore implements SaveStore {
        public final Map<String, byte[]> files = new HashMap<>();
        @Override public byte[] read(String name) { return files.get(name); }
        @Override public boolean write(String name, byte[] data) {
            if (!name.matches("[a-z0-9._-]{1,64}") || data.length > 4 << 20) return false;
            files.put(name, data.clone());
            return true;
        }
    }

    public static DoomApp app(byte[] wad, SaveStore saves) {
        return app(wad, saves, new AudioOut() {
            @Override public Voice play(int sampleRate, short[] mono, float volume, float pan) { return null; }
            @Override public void song(Map<String, byte[]> smpsPackage) { }
            @Override public void stopSong() { }
            @Override public void songVolume(int percent) { }
        });
    }

    public static DoomApp app(byte[] wad, SaveStore saves, AudioOut out) {
        return new DoomApp(wad, resource("tables.bin"), resource("info.bin"), saves, out);
    }

    public static byte[] resource(String name) {
        try (InputStream in = Runs.class.getResourceAsStream("/willitrun/" + name)) {
            return in.readAllBytes();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public static void main(String[] args) throws IOException {
        byte[] wad = Files.readAllBytes(Path.of(args[0]));
        List<String> detail = args.length > 3 ? List.of(args[3].split(",")) : List.of();
        for (String demo : args[1].split(",")) {
            DoomApp app = app(wad, new MemoryStore());
            app.doom().control.playDemo(demo);
            int tics = 0;
            try (PrintStream out = new PrintStream(Path.of(args[2], demo + ".state").toFile())) {
                for (app.tic(); app.doom().game.demoPlayback; app.tic()) {
                    String line = StateDump.line(app.doom());
                    if (line == null) continue;
                    if (detail.contains("" + app.doom().game.leveltime)) out.print(StateDump.detail(app.doom()));
                    out.println(line);
                    tics++;
                }
            } catch (RuntimeException e) {
                e.printStackTrace();
            }
            System.out.println(demo + ": " + tics + " tics");
        }
    }
}
