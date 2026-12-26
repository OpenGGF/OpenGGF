// Derived from Doom: Copyright (C) 1993-1996 Id Software, Inc.; Copyright (C) 2005-2014 Simon Howard.
// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.stream.Stream;
import java.util.zip.CRC32;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;
import willitrun.api.Event;
import willitrun.core.Fixed;
import willitrun.core.Screen;
import willitrun.game.DoomApp;
import willitrun.game.Runs;
import willitrun.world.Defs;
import willitrun.world.Player;

/**
 * Plays key scripts and compares whole pictures with the original's by CRC32. The scripts and checksums are in
 * {@code willitrun/ui/<SHA-1 of the IWAD>.txt}, one step a line:
 *
 * <pre>
 * run name [skill episode map]    starts the game again, at the title or in a level
 * 12 key 13 0                     frame 12: a key, held until the next frame, and the character it types
 * 12 set health 50                health 50; or "attack" for damage, or "exit" to leave the level
 * 14 crc 1a2b3c4d                 the original's 320x200 palette indices after frame 14
 * 14 bar 1a2b3c4d                 the same for the status bar's 32 rows
 * end 20 1a2b3c4d                 stops before frame 20; one checksum for the same pictures at 528x224
 * </pre>
 *
 * The 320x200 checksums were made from the frames of a Chocolate Doom 3.1 build given the same keys, not from this
 * engine. The 528x224 ones have no original: they pin pictures that were looked at.
 */
class ScreensTest {
    private static final int WIDE = 528, WIDE_HEIGHT = 224;

    @TestFactory
    Stream<DynamicTest> picturesMatchTheOriginal() throws Exception {
        byte[] wad = Runs.wad();
        String sha1 = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-1").digest(wad));
        List<List<String[]>> runs = new ArrayList<>();
        try (InputStream in = ScreensTest.class.getResourceAsStream("/willitrun/ui/" + sha1 + ".txt")) {
            assumeTrue(in != null, "No reference pictures for the WAD with SHA-1 " + sha1);
            for (String line : new String(in.readAllBytes(), StandardCharsets.US_ASCII).split("\n")) {
                if (line.startsWith("#")) continue;
                if (line.startsWith("run ")) runs.add(new ArrayList<>());
                runs.getLast().add(line.split(" "));
            }
        } catch (IOException e) {
            throw new AssertionError(e);
        }
        return runs.stream().flatMap(run -> Stream.of(
                DynamicTest.dynamicTest(run.getFirst()[1], () -> play(wad, run, 320, 200)),
                DynamicTest.dynamicTest(run.getFirst()[1] + " wide", () -> play(wad, run, WIDE, WIDE_HEIGHT))));
    }

    private static void play(byte[] wad, List<String[]> run, int width, int height) {
        DoomApp app = Runs.app(wad, new Runs.MemoryStore());
        String[] first = run.getFirst(), end = run.getLast();
        if (first.length > 2)
            app.doom().control.newGame(Integer.parseInt(first[2]), Integer.parseInt(first[3]), Integer.parseInt(first[4]));
        Screen screen = new Screen(width, height);
        CRC32 all = new CRC32();
        List<String> wrong = new ArrayList<>();
        int at = 1, held = 1, pictures = 0;
        app.tic();
        for (int frame = 1; frame < Integer.parseInt(end[1]); frame++) {
            app.doom().pad.fire = false;
            for (int i = held; i < at; i++)
                if (run.get(i)[1].equals("key")) app.event(Event.up(Integer.parseInt(run.get(i)[2])));
            int from = held = at;
            for (; at < run.size() - 1 && Integer.parseInt(run.get(at)[0]) == frame; at++) act(app, run.get(at));
            app.tic();
            do {
                // Old pixels that a picture fails to cover would change its checksum.
                Arrays.fill(screen.pixels, (byte) 251);
                app.draw(screen, Fixed.FRACUNIT);
                if (app.doom().ui.wiping()) app.doom().ui.menuTicker();
                else break;
            } while (true);
            for (int i = from; i < at; i++) {
                String[] step = run.get(i);
                if (!step[1].equals("crc") && !step[1].equals("bar")) continue;
                pictures++;
                if (width != 320) {
                    // What the 3D view shows beside the original's picture is the renderer's business.
                    boolean view = app.doom().game.state == Defs.GS_LEVEL && !app.doom().game.automapActive;
                    int rows = view ? 32 : height;
                    all.update(screen.pixels, width * (height - rows), width * rows);
                    continue;
                }
                int rows = step[1].equals("bar") ? 32 : 200;
                CRC32 crc = new CRC32();
                crc.update(screen.pixels, 320 * (200 - rows), 320 * rows);
                if (crc.getValue() != Long.parseLong(step[2], 16)) wrong.add("frame " + frame);
            }
        }
        assertTrue(pictures > 0, "no pictures");
        assertEquals(List.of(), wrong, "pictures that differ from the original's");
        if (width != 320) assertEquals(end[2], Long.toHexString(all.getValue()), "the wide pictures");
    }

    private static void act(DoomApp app, String[] step) {
        Player player = app.doom().game.console();
        switch (step[1]) {
            case "key" -> {
                int key = Integer.parseInt(step[2]);
                app.event(Event.down(key, Integer.parseInt(step[3])));
                app.doom().pad.fire |= key == Event.CTRL;
            }
            case "set" -> {
                int value = Integer.parseInt(step[3]);
                switch (step[2]) {
                    case "health" -> player.health = player.mo.health = value;
                    case "attack" -> app.doom().actors.damage(player.mo, null, null, value);
                    case "exit" -> app.doom().control.exitLevel();
                    default -> throw new AssertionError(step[2]);
                }
            }
            default -> { }
        }
    }
}
