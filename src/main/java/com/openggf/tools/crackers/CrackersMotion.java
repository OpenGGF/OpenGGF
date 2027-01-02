package com.openggf.tools.crackers;

import com.openggf.data.RomByteReader;

import java.io.BufferedReader;
import java.io.IOException;

/**
 * Compare one calculation at a time with CrackersLinkProbe's observations (#1866).
 * The inputs describe calls to sub_CBC0. No position or game state carries between calls.
 */
record CrackersMotion(RomByteReader sine) {
    private static final String HEADER = "vx vy ground angle flags linkAngle pull dx dy";
    private static final int LIMIT = 16 << 16;

    record Delta(int x, int y) {}
    record Comparison(int calls, int usingLowBits) {}

    // sub_CBC0 multiplies signed 8.8 speeds by 2.14 samples and keeps a 16.16 result.
    static int component(int speed, int sample) {
        return (speed * sample) >> 6;
    }

    private int sin(int angle) {
        return sine.readS16BE(angle * 2);
    }

    private int cos(int angle) {
        return sine.readS16BE((angle + 64) * 2);
    }

    Delta displacement(int vx, int vy, int ground, int angle, int flags, int linkAngle, int pull) {
        if ((flags & 8) != 0) {
            angle ^= 0x80;
        }
        if (ground != 0) {
            vx += component(ground, cos(angle));
            vy += component(ground, sin(angle));
            // The ROM skips the pull when the projected speed cancels the incoming motion.
            if ((vx | vy) != 0) {
                vx += component(pull, cos(linkAngle));
                vy += component(pull, sin(linkAngle));
            }
        }
        // loc_CC0E and loc_CC30 limit each component independently.
        return new Delta(Math.clamp(vx, -LIMIT, LIMIT), Math.clamp(vy, -LIMIT, LIMIT));
    }

    Comparison compare(BufferedReader observations) throws IOException {
        if (!HEADER.equals(observations.readLine())) {
            throw new IOException("Expected CrackersLinkProbe movement observations");
        }
        int calls = 0;
        int usingLowBits = 0;
        String line;
        while ((line = observations.readLine()) != null) {
            calls++;
            String[] fields = line.split(" ", -1);
            if (fields.length != 9) {
                throw new IOException("Expected nine fields for movement call " + calls);
            }
            try {
                var actual = displacement(Integer.parseInt(fields[0]), Integer.parseInt(fields[1]),
                        Short.parseShort(fields[2]), unsignedByte(fields[3]), unsignedByte(fields[4]),
                        unsignedByte(fields[5]), Short.parseShort(fields[6]));
                var expected = new Delta(Integer.parseInt(fields[7]), Integer.parseInt(fields[8]));
                if (!actual.equals(expected)) {
                    throw new IOException("Movement call %d expected %s, calculated %s"
                            .formatted(calls, expected, actual));
                }
                if (((actual.x | actual.y) & 0xFF) != 0) {
                    usingLowBits++;
                }
            } catch (NumberFormatException e) {
                throw new IOException("Invalid input for movement call " + calls, e);
            }
        }
        if (calls == 0) {
            throw new IOException("No movement calls recorded");
        }
        return new Comparison(calls, usingLowBits);
    }

    private static int unsignedByte(String value) {
        int number = Integer.parseInt(value);
        if (number < 0 || number > 255) {
            throw new NumberFormatException("Expected unsigned byte");
        }
        return number;
    }
}
