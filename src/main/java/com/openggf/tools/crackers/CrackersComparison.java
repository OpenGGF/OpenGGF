package com.openggf.tools.crackers;

import com.openggf.graphics.color.DisplayColorExpansion;

import java.io.BufferedReader;
import java.io.IOException;
import java.util.Arrays;

/** Compare a fresh stage against CrackersLinkProbe --steps. Never import observed gameplay state. */
final class CrackersComparison {
    static final String HEADER = "p1 p2 distance cameraX cameraY backX backY "
            + "one.x one.y one.vx one.vy one.speed one.pull one.angle one.linkAngle one.flags one.state one.animation one.phase "
            + "two.x two.y two.vx two.vy two.speed two.pull two.angle two.linkAngle two.flags two.state two.animation two.phase ended rings ringHash rgb";
    private static final String[] FIELDS = HEADER.split(" ");

    private CrackersComparison() {}

    static int verify(CrackersSession session, BufferedReader input) throws IOException {
        if (!HEADER.equals(input.readLine())) throw new IOException("Expected CrackersLinkProbe --steps observations");
        var scene = new CrackersScene(session);
        int step = 0, mismatches = 0;
        String firstDifference = null;
        for (String line; (line = input.readLine()) != null; ) {
            if (session.finished()) throw new IOException("Unexpected input after the stage ended");
            String[] fields = line.split(" ", -1);
            if (fields.length != FIELDS.length) throw new IOException("Wrong field count on update " + step);
            try {
                int one = Integer.parseInt(fields[0]), two = Integer.parseInt(fields[1]);
                if (((one | two) & ~0x7F) != 0) throw new IOException("Invalid controller sample on update " + step);
                scene.step(one, two);
                int i = compare(fields, step, 0, session.primary(), session.secondary(), session.distance,
                        session.cameraX, session.cameraY, session.backX, session.backY);
                i = comparePlayer(fields, step, i, session.first);
                i = comparePlayer(fields, step, i, session.second);
                i = compare(fields, step, i, session.finished() ? 1 : 0,
                        session.objects.ringCount(), session.objects.ringHash());
                // Keep checking motion after a display difference. Any bad
                // picture still fails the comparison, including the last one.
                int expected = Integer.parseInt(fields[i]);
                int actual = Arrays.hashCode(scene.pixels(DisplayColorExpansion.LIMITED));
                if (expected != actual) {
                    mismatches++;
                    if (firstDifference == null) {
                        firstDifference = "Update " + step + " rgb expected " + expected + " but got " + actual;
                    }
                }
            } catch (NumberFormatException badNumber) {
                throw new IOException("Expected decimal fields on update " + step, badNumber);
            }
            step++;
        }
        if (step == 0) throw new IOException("No gameplay updates");
        if (firstDifference != null) {
            throw new IOException(firstDifference + ". Gameplay matched " + step + "/" + step
                    + ", RGB matched " + (step - mismatches) + "/" + step);
        }
        return step;
    }

    private static int comparePlayer(String[] fields, int step, int i, CrackersPlayer p) throws IOException {
        int flags = (p.grounded ? 1 : 0) | (p.secondBank ? 2 : 0) | (p.left ? 8 : 0) | (p.highPriority ? 0x80 : 0);
        return compare(fields, step, i, p.x, p.y, p.vx, p.vy, p.speed, p.pull, p.angle, p.linkAngle,
                flags, p.state.id, p.animation, p.phase);
    }

    private static int compare(String[] fields, int step, int i, int... actual) throws IOException {
        for (int value : actual) {
            int expected = Integer.parseInt(fields[i]);
            if (value != expected) {
                throw new IOException("Update " + step + " " + FIELDS[i] + " expected " + expected + " but got " + value);
            }
            i++;
        }
        return i;
    }
}
