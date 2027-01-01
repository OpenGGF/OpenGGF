package com.openggf.game.chaotix;

import com.openggf.data.RomByteReader;
import com.openggf.game.chaotix.ChaotixSpriteBank.Span;

import java.util.ArrayList;
import java.util.List;

/** The disappearing pickup loses one art span at a time, after the HUD draws. */
final class ChaotixDissolve {
    private static final int SINE = 0x7B148;
    private final RomByteReader rom;
    private final Scatter random = new Scatter();
    private final List<Particle> particles = new ArrayList<>();
    private List<Span> spans = List.of();
    private int x;
    private int y;
    private int flags;
    private int first;
    private int last;

    ChaotixDissolve(RomByteReader rom) {
        this.rom = rom;
    }

    void resetStage() {
        particles.clear();
        first = last = 0;
    }

    void start(List<Span> spans, int x, int y, int flags) {
        this.spans = spans;
        this.x = x;
        this.y = y;
        this.flags = flags;
        first = 0;
        last = spans.size();
    }

    // SH2Program+$2C0A. Shed the bottom span into particles, keep the rest
    // of the sprite intact. Source coordinates stay relative to the pickup.
    void draw(ChaotixRaster image, int cameraX, int cameraY) {
        if (first < last) {
            int shed = (flags & 2) != 0 ? first++ : --last;
            emit(spans.get(shed));
            for (int i = first; i < last; i++) {
                Span s = spans.get(i);
                for (int j = 0; j < s.pixels().length; j++) {
                    int colour = s.pixels()[j] & 255;
                    if (colour == 0) continue;
                    int left = x + offset(s.x() + j, 1) - cameraX;
                    image.span(left, left + 1, y + offset(s.y(), 2) - cameraY, colour);
                }
            }
        }
        for (var iter = particles.iterator(); iter.hasNext();) {
            if (!iter.next().draw(image, cameraX, cameraY)) iter.remove();
        }
    }

    private int offset(int coordinate, int mask) {
        return (flags & mask) == 0 ? coordinate : -1 - coordinate;
    }

    private void emit(Span span) {
        for (int i = 0; i < span.pixels().length; i++) {
            int colour = span.pixels()[i] & 255;
            if (colour != 0) {
                particles.add(new Particle(x + offset(span.x() + i, 1),
                        y + offset(span.y(), 2), colour, random.next()));
            }
        }
    }

    private final class Particle {
        private final int originX, originY, colour;
        private final int lifetime, acceleration, angle;
        private int age;

        Particle(int x, int y, int colour, int sample) {
            this.originX = x;
            this.originY = y;
            this.colour = colour;
            lifetime = 4 + (sample & 31);
            acceleration = 7 + ((sample >>> 8) & 7);
            angle = 32 + ((sample >>> 16) & 63);
        }

        // SH2Program+$29BC..$2A60 and +$2CFE. Signed 2.14 sine/cosine.
        boolean draw(ChaotixRaster image, int cameraX, int cameraY) {
            if (age > lifetime) return false;
            int square = age * age;
            int radius = 5 * age + ((acceleration * square) >> 8);
            int dx = (radius * rom.readS16BE(SINE + 2 * (angle + 64))) >> 16;
            int dy = (radius * rom.readS16BE(SINE + 2 * angle) + (square << 9)) >> 16;
            int left = originX + dx - cameraX;
            int top = originY + dy - cameraY;
            if (left < 0 || left >= ChaotixRaster.WIDTH || top < 0 || top >= image.height()) return false;
            image.span(left, left + 1, top, colour);
            age++;
            return true;
        }
    }

    // SH2Program+$8DC seeds +$328C with zero once. Particle allocation
    // consumes this sequence across successive demos, including offscreen spawns.
    private static final class Scatter {
        private final int[] values = new int[55];
        private int cursor = 31;

        Scatter() {
            int a = 1, b = 0;
            for (int k = 55; k > 0; k--) {
                int diff = b - a;
                b = a;
                a = diff;
                values[k * 21 % 55] = diff;
            }
            for (int mix = 0; mix < 3; mix++) {
                for (int i = 0; i < 55; i++) values[i] -= values[(i + 31) % 55];
            }
        }

        int next() {
            if (--cursor == 0) cursor = 55;
            int from = cursor - 1;
            int target = (from + 31) % 55;
            values[target] = values[from] - values[target];
            return values[target];
        }
    }
}
