package com.openggf.game.chaotix;

import com.openggf.data.RomByteReader;
import com.openggf.game.chaotix.ChaotixSprites.Actor;

import java.util.ArrayList;
import java.util.List;

/** The skid effect is a moving object. Its random state belongs to the stage. */
final class ChaotixDust {
    private final List<Puff> puffs = new ArrayList<>();
    private final RomByteReader animation;
    private int seed;

    ChaotixDust(RomByteReader rom, ChaotixCharacter character) {
        // sub_88EA90 combines the two halves of CalcSine before CalcSqrt.
        // A cold stage has a clear startup word, and bit zero is forced.
        int angle = 1;
        int vector = (character.cos(angle) << 16) | (character.sin(angle) & 65535);
        seed = (int) Math.sqrt(Integer.toUnsignedLong(vector));
        animation = rom.window(rom.readU8(0x1F0) == 'A' ? 0x2BE5E : 0x2BDC8, 14);
    }

    // sub_8905FA (main.asm:31240-31248).
    private int next() {
        seed = (-5 * seed - 1) & 0xFFFF;
        return seed;
    }

    // sub_88B686 emits before the step applies deceleration. In the second
    // speed only the low 15 bits of a negative long are replaced.
    void skid(ChaotixPlayer p, int tick) {
        if ((tick & 1) != 0 || p.motion != 0x1A ||
                p.routine != ChaotixPlayer.GROUND && p.routine != ChaotixPlayer.CARRY) return;
        int vx = (short) next() >> 1;
        int vy = (next() & 0x7FFF) - 0x10000;
        puffs.add(new Puff(p.cx(), p.cy() + 16, vx, vy, p.layer, p.flips & 4));
    }

    // Obj3_0020, loc_8ABD5A. The first movement is made on allocation.
    void step() {
        puffs.removeIf(p -> --p.remaining < 0);
        for (var p : puffs) {
            p.x += p.vx;
            p.y += p.vy;
        }
    }

    void draw(List<Actor> actors) {
        for (var p : puffs) {
            int number = animation.readU8(p.remaining);
            actors.add(new Actor(p.layer, p.x >> 16, p.y >> 16, 35, (number << 8) | p.flags, 256, 256, EMPTY));
        }
    }

    private static final int[] EMPTY = {};

    private static final class Puff {
        int x, y, remaining = 14;
        final int vx, vy, layer, flags;

        Puff(int x, int y, int vx, int vy, int layer, int flags) {
            this.x = x << 16;
            this.y = y << 16;
            this.vx = vx;
            this.vy = vy;
            this.layer = layer;
            this.flags = flags;
        }
    }
}
