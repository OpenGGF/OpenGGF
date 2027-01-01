package com.openggf.game.chaotix;

import com.openggf.data.RomByteReader;
import com.openggf.game.chaotix.ChaotixPair.Body;
import com.openggf.game.chaotix.ChaotixPair.Controls;
import com.openggf.game.chaotix.ChaotixPair.Update;
import com.openggf.game.chaotix.ChaotixTether.Corner;
import com.openggf.game.chaotix.ChaotixTether.Point;

import java.io.BufferedReader;
import java.io.IOException;

import static com.openggf.game.chaotix.ChaotixInspector.word;

/** Standalone comparison. Only the centres, player conditions and controls are inputs. */
final class ChaotixContacts {
    private final RomByteReader rom;
    private final ChaotixLink link;
    private ChaotixPair pair;
    private int previousTick = -1;
    private int stages, samples, bent, twice, capped, alternate;

    ChaotixContacts(RomByteReader rom, ChaotixLink link) {
        this.rom = rom;
        this.link = link;
    }

    String compare(BufferedReader rows) throws IOException {
        String line;
        while ((line = rows.readLine()) != null) {
            String[] fields = line.split(" ", -1);
            try {
                switch (fields[0]) {
                    case "stage" -> start(fields);
                    case "end" -> {
                        if (fields.length != 2 || previousTick < 0 || word(fields[1]) != samples
                                || rows.readLine() != null) throw new IOException("Invalid contact totals");
                        return ("Matched %d %s and %d tether updates, %d bent (%d twice), "
                                + "%d capped, %d on the alternate path%n")
                                .formatted(stages, stages == 1 ? "foreground" : "foregrounds",
                                        samples, bent, twice, capped, alternate);
                    }
                    default -> check(fields);
                }
            } catch (IllegalArgumentException | IndexOutOfBoundsException e) {
                throw new IOException("Invalid contacts after sample " + samples, e);
            }
        }
        throw new IOException("Truncated contact observations");
    }

    private void start(String[] fields) throws IOException {
        if (fields.length != 5 || (stages > 0 && previousTick < 0)) throw new IOException("Invalid contact stage");
        var stage = new ChaotixMap.Stage(word(fields[1]), word(fields[2]), word(fields[3]));
        var map = ChaotixMap.read(rom, stage);
        if (!map.fingerprint().equals(fields[4])) throw new IOException("Foreground data differs for " + stage);
        pair = new ChaotixPair(map, rom, link);
        previousTick = -1;
        stages++;
    }

    private void check(String[] fields) throws IOException {
        if (pair == null || fields.length != 40) throw new IOException("Expected a stage and 40 fields");
        int[] v = new int[fields.length];
        for (int n = 0; n < v.length; n++) v[n] = word(fields[n]);
        if (previousTick != -1 && v[1] != ((previousTick + 1) & 0xFFFF)) {
            throw new IOException("Missing poll after " + previousTick);
        }
        previousTick = v[1];
        // ChaotixLinkProbe.ObserveStages writes both players as they were before
        // the poll followed by the controls for that update. Results begin at 23.
        var a = new Body(point(v, 2), v[4] | v[13] << 8, v[14], v[15], v[11], v[19], v[20]);
        var b = new Body(point(v, 5), v[7], v[8], v[16], v[12], v[21], v[22]);
        var controls = new Controls(v[9], v[10] != 0, v[17], (v[18] & 128) != 0);
        Update result = pair.step(a, b, controls);
        if (!matches(result, v)) {
            throw new IOException("Input %d, poll %d calculated %s. Observation %s"
                    .formatted(v[0], v[1], result, String.join(" ", fields)));
        }
        samples++;
        var route = result.tether().route();
        if (route.first() != null) bent++;
        if (route.first() != null && route.second() != null) twice++;
        if (result.link().marker() == 0xFFFF) capped++;
        if ((a.status() & b.status() & 2) != 0) alternate++;
    }

    private static Point point(int[] fields, int index) {
        return new Point((short) fields[index], (short) fields[index + 1]);
    }

    private static boolean matches(Update result, int[] v) {
        var route = result.tether().route();
        var lengths = result.tether().lengths();
        return matches(route.first(), v, 23) && matches(route.second(), v, 26)
                && lengths.first() == v[29] && lengths.middle() == v[30] && lengths.last() == v[31]
                && result.link().distance() == v[32] && result.link().marker() == v[33]
                && result.focus().equals(point(v, 34)) && result.angles().first() == v[36]
                && result.angles().second() == v[37] && result.firstPull() == v[38]
                && result.secondPull() == v[39];
    }

    private static boolean matches(Corner corner, int[] fields, int index) {
        // The game uses X=0 to mark an empty slot. The other two words can be stale.
        if (corner == null) return fields[index] == 0;
        return corner.point().equals(point(fields, index)) && corner.turn() == (short) fields[index + 2];
    }
}
