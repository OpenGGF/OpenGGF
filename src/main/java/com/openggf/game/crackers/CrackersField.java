package com.openggf.game.crackers;

import com.openggf.data.RomByteReader;
import com.openggf.game.common.LinkedCartridge;
import com.openggf.game.competition.NativeMenuRaster;
import com.openggf.graphics.SpriteSatEntry;
import com.openggf.graphics.color.DisplayColorExpansion;

import java.io.IOException;
import java.util.ArrayList;

/** Fields, sub_81F8 and sub_82B2. These test maps have no terrain sensors or level objects. */
final class CrackersField {
    private final CrackersArtwork art;
    private final CrackersSprites sprites;
    private final CrackersLink link;
    private final int[] front, back;
    private final Flash left = new Flash(0x8572, 28), right = new Flash(0x85DE, 29);
    private final boolean electric;
    private CrackersSprites.Tether tether;
    private final CrackersControllers controls;
    final Walker first, second;
    int ticks, cameraX, cameraY, distance;

    CrackersField(LinkedCartridge image, boolean electric, boolean following) throws IOException {
        this.electric = electric;
        controls = new CrackersControllers(following);
        var rom = image.rom();
        art = new CrackersArtwork(rom);
        sprites = new CrackersSprites(rom, art.patterns);
        link = new CrackersLink(image, new CrackersMotion(image.sine()));
        first = new Walker(112, rom.readU32BE(0x87BC));
        second = new Walker(176, rom.readU32BE(0x87C0));
        // sub_8634 / loc_866E select the two sets of field assets.
        int source = electric ? 0x8670 : 0x863E;
        art.palette(0, 0x7E98, 32);
        art.palette(32, rom.readU32BE(source), 32);
        CrackersArtReader.field(art, rom.readU32BE(source + 10));
        if (electric) {
            // $048 + 627 is just beyond this upload. The final foreground
            // tile still shows the earlier 2x logo art from loc_6934.
            art.install(0x2BB, new CrackersLogo(rom).doubleTile(2, 6, 7));
        }
        front = map(rom.readU32BE(source + 20));
        back = map(rom.readU32BE(source + 34));
        art.common(0x580, 19, 20, 21, 22);
    }

    CrackersField(CrackersField source) {
        art = new CrackersArtwork(source.art);
        sprites = new CrackersSprites(art.rom, art.patterns);
        controls = new CrackersControllers(source.controls);
        first = new Walker(source.first);
        second = new Walker(source.second);
        link = source.link;
        front = source.front;
        back = source.back;
        electric = source.electric;
        tether = source.tether;
        ticks = source.ticks;
        cameraX = source.cameraX;
        cameraY = source.cameraY;
        distance = source.distance;
        left.index = source.left.index;
        left.remaining = source.left.remaining;
        right.index = source.right.index;
        right.remaining = source.right.remaining;
    }

    private int[] map(int address) {
        var rom = art.rom;
        int[] words = new int[64 * 64];
        int parts = rom.readU16BE(address) + 1;
        address += 2;
        for (int i = 0; i < parts; i++) {
            int offset = rom.readU16BE(address) / 2, base = rom.readU16BE(address + 2);
            int width = rom.readU16BE(address + 4) + 1, height = rom.readU16BE(address + 6) + 1;
            art.map(words, offset, 64, address + 8, width, height, base);
            address += 8 + width * height * 2;
        }
        return words;
    }

    void poll(int primary, int partner) {
        // Keep filling the delayed pad while Start is held.
        controls.poll(primary, partner, false, false);
    }

    void step(int primary, int partner, boolean paused, boolean oddDisplay) {
        poll(primary, partner);
        update(paused, oddDisplay);
    }

    void update(boolean paused, boolean oddDisplay) {
        if (paused) {
            int dx = controls.one.horizontal() << 18, dy = controls.one.vertical() << 18;
            first.x += dx;
            first.y += dy;
            second.x += dx;
            second.y += dy;
        }
        // sub_CCCA samples both centres before either walker takes a step.
        int x = first.x >> 16, y = first.y >> 16;
        int otherX = second.x >> 16, otherY = second.y >> 16;
        cameraX = Math.clamp(((x + otherX) >> 1) - 160, 0, 191);
        cameraY = Math.clamp(((y + otherY) >> 1) - 112, 0, 287);
        int dx = otherX - x, dy = otherY - y;
        distance = (int) Math.sqrt((long) dx * dx + (long) dy * dy);
        // The overhead walkers ignore velocity, but still use the hard limit on separation.
        int cap = link.table().cap();
        if (distance >= cap) {
            int angle = link.angle(dx, dy) ^ 0x80;
            first.x = second.x + (link.motion().cos(angle) * cap << 2);
            first.y = second.y + (link.motion().sin(angle) * cap << 2);
        }
        tether = CrackersSprites.Tether.between(second.x, second.y, first.x, first.y, oddDisplay);
        if (!paused) {
            first.walk(controls.one, art.rom);
            second.walk(controls.two, art.rom);
        }
        // loc_837C advances two independent flash scripts. The initial
        // zero byte wraps to 255 on the first decrement in sub_860A.
        if (electric) {
            left.step(art);
            right.step(art);
            if (ticks > 0 && ticks % 10 == 0) art.palette(51, 0x83EA + (ticks / 10 % 24) * 16, 8);
        } else if (ticks > 0 && ticks % 5 == 0) {
            art.palette(44, 0x835C + (ticks / 5 % 4) * 8, 4);
        }
        ticks++;
    }

    int[] pixels(DisplayColorExpansion expansion) {
        return pixels(expansion, 0);
    }

    int[] pixels(DisplayColorExpansion expansion, int pause) {
        var entries = new ArrayList<SpriteSatEntry>();
        if (tether != null) {
            sprites.field(entries, 0, first.frame, (first.x >> 16) - cameraX, (first.y >> 16) - cameraY, first.flips);
            sprites.field(entries, 1, second.frame, (second.x >> 16) - cameraX, (second.y >> 16) - cameraY, second.flips);
            sprites.tether(tether, ticks, true, cameraX, cameraY, entries);
        }
        var fg = new NativeMenuRaster.Plane(64, 64, front, -cameraX, cameraY);
        int[] lines = null;
        int backY = cameraY >> 1;
        if (!electric) {
            lines = new int[NativeMenuRaster.HEIGHT];
            for (int i = 0; i < lines.length; i++) lines[i] = ((i + backY) & 1) == 0 ? -3 * ticks : -5 * ticks;
        }
        var bg = new NativeMenuRaster.Plane(64, 64, back, -cameraX >> 1, backY, lines);
        return art.draw(fg, bg, entries, 32, true, expansion, pause);
    }

    private static final class Flash {
        final int script, colour;
        int index, remaining;
        Flash(int script, int colour) {
            this.script = script;
            this.colour = colour;
        }

        void step(CrackersArtwork art) {
            remaining = (remaining - 1) & 255;
            if (remaining != 0) return;
            index += 4;
            art.colour(colour, art.rom.readU16BE(script + index));
            remaining = art.rom.readS16BE(script + index + 2);
            if (remaining < 0) {
                index = 0;
                remaining = art.rom.readU16BE(script + 2);
            }
        }
    }

    static final class Walker {
        final int animations;
        int x, y = 112 << 16, animation, phase, frame, flips = 0x80;

        Walker(int x, int animations) {
            this.x = x << 16;
            this.animations = animations;
        }

        Walker(Walker source) {
            animations = source.animations;
            x = source.x;
            y = source.y;
            animation = source.animation;
            phase = source.phase;
            frame = source.frame;
            flips = source.flips;
        }

        // sub_821C moves both axes. Vertical motion wins for the animation.
        void walk(CrackersPad pad, RomByteReader rom) {
            int dx = pad.horizontal(), dy = pad.vertical();
            if (!(pad.following() && pad.leaderAction())) {
                x += dx << 17;
                y += dy << 17;
                if (dy != 0) {
                    animation = dy < 0 ? 6 : 2;
                    flips = 0x80;
                } else if (dx != 0) {
                    animation = 4;
                    flips = dx < 0 ? 0x80 : 0x88;
                } else if (animation != 0) {
                    phase = ((animation / 2 - 1) << 8) | (phase & 255);
                    animation = 0;
                }
            }
            // sub_8736 advances the fractional index after choosing this frame.
            int script = animations + rom.readU16BE(animations + animation);
            int last = rom.readU8(script + 1), restart = rom.readU8(script + 2) << 8;
            int current = phase;
            if ((current >> 8) > last) {
                current = phase = restart;
            } else {
                phase += rom.readU8(script);
                if ((phase >> 8) > last) phase = restart;
            }
            frame = rom.readU8(script + 3 + (current >> 8));
        }
    }
}
