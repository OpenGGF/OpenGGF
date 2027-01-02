package com.openggf.game.soniccd.special;

import com.openggf.game.soniccd.special.CdSkyPlace.Plate;
import com.openggf.game.specialstage.look.LookImage;
import com.openggf.game.specialstage.look.LookKit;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static com.openggf.game.soniccd.special.CdSkyPlace.*;
import static com.openggf.platform.gl.GL.*;

/** Everything in a backdrop that stays as it is, painted once when the display opens. */
final class CdSkyPlates implements LookKit.Resource {
    private static final int GL_RGBA32F = 0x8814;
    /** Lines at either edge of a strip that repeat it, so that its neighbours don't show through where it is drawn small. */
    private static final int ROOM = 3;

    private final CdSkyPlace place;
    private final LookImage dots;
    private final int fine;
    /** They stay until the end. The driver may still be at work on one, and who throws it away waits for that. */
    private final Map<String, LookKit.Program> paints = new HashMap<>();
    private final List<Integer> textures = new ArrayList<>();
    private final List<String> layout = new ArrayList<>();
    private int numbers, lines, wide;
    /** The strips, a thing that stands by itself, and a map of what each dot is or how high a wave is there. */
    private int sheet, single, map, billows, banks, bank;
    private CdDoctor doctor;
    /** What is largest: stage 1's Earth, stage 2's giant or stage 5's dome. Then up to four things that hover. */
    private float[] ball = {0, 0, 1}, hovering = new float[16];

    /**
     * The driver goes on translating the shaders on threads of its own. So they all come first, with those that stay
     * right behind them, and {@link #paint} last.
     */
    CdSkyPlates(CdSkyPlace place, LookImage dots) throws IOException {
        this.place = place;
        this.dots = whole(dots, place.swapped());
        fine = Math.min(place.fine, isEmbedded() ? 4 : 6);
        int strips = 0;
        for (Plate each : place.plates) {
            if (!paints.containsKey(each.shader())) paints.put(each.shader(), new LookKit.Program("common/fullscreen.vert", each.shader()));
            int from = each.from() - each.plane(), to = each.to() - each.plane();
            if (each.kind() == Kind.SINGLE) layout.add("SINGLE vec3(" + from + ", " + to + ", " + each.wide() + ")");
            if (each.kind() != Kind.STRIP) continue;
            layout.add("STRIP" + strips++ + " vec4(" + from + ", " + to + ", " + (lines + ROOM - from / (float) each.far()) + ", " + each.far() + ")");
            lines += high(each);
            wide = each.wide();
        }
        layout.add("SHEET vec2(" + wide + ", " + lines + ")");
    }

    /** Where the strips lie in the sheet, for cd/behind.glsl. */
    String[] layout() { return layout.toArray(String[]::new); }

    void paint(LookKit.Screen screen) {
        int line = 0;
        numbers = keep(LookKit.entries(dots));
        sheet = picture(wide * fine, lines * fine);
        for (Plate each : place.plates) {
            boolean strip = each.kind() == Kind.STRIP, tile = each.kind() == Kind.TILE;
            int its = strip || each.kind() == Kind.SINGLE ? fine : 1, picture = strip ? sheet : picture(each.wide() * its, high(each) * its);
            var paint = paints.get(each.shader()).use();
            int left = facts(paint, each);
            paint(screen, paint, each, picture, left, strip ? line : 0, its);
            if (strip) {
                line += high(each);
            } else if (each.shader().equals("modern/billows.frag")) {
                billows = picture;
            } else if (each.kind() == Kind.MAP) {
                map = picture;
                // As the disc's planes, it goes round sideways.
                glBindTexture(GL_TEXTURE_2D, map);
                glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_REPEAT);
            } else {
                single = picture;
                halve(single, tile, tile);
            }
        }
        halve(sheet, true, false);
        if (place == SPACE) map = CdFlow.slope(keep(glGenTextures()), dots.pixels);
        if (place == DREAM) map = CdFlow.ring(keep(glGenTextures()), dots.pixels);
        if (place == DEEP) map = numbers(DOTS / 8, 1, CdBalls.strings(dots.pixels));
    }

    /** Each plane from top to bottom, also where the disc swaps them. */
    private static LookImage whole(LookImage art, int[] swapped) {
        byte[] out = art.pixels.clone();
        int from = swapped[0] * DOTS, behind = HORIZON * DOTS + from, length = swapped[1] * DOTS - from;
        System.arraycopy(art.pixels, from, out, behind, length);
        System.arraycopy(art.pixels, behind, out, from, length);
        return new LookImage(0, DOTS, art.height, 0, 0, out);
    }

    private static int high(Plate plate) {
        return (plate.to() - plate.from()) / plate.far() + (plate.kind() == Kind.STRIP ? 2 * ROOM : 0);
    }

    private int keep(int texture) {
        textures.add(texture);
        return texture;
    }

    /** What a plate's shader can't find out for itself. Returns the plate's first column. */
    private int facts(LookKit.Program paint, Plate plate) {
        int left = 0;
        LookImage seen = dots;
        switch (plate.shader()) {
            case "cd/planets.frag" -> {
                byte[] filled = dots.pixels.clone();
                float[] balls = CdBalls.planets(dots.pixels, 20, plate.to(), filled);
                paint.array("uBalls", balls);
                for (int i = 0; i < balls.length; i += 4) if (balls[i + 2] > ball[2]) ball = Arrays.copyOfRange(balls, i, i + 3);
                seen = new LookImage(0, DOTS, dots.height, 0, 0, filled);
            }
            case "cd/crystals.frag" -> {
                var crystals = new CdCrystals(dots.pixels, plate.from());
                paint.texture("uStones", 1, numbers(CdCrystals.COLUMNS, crystals.lines(), crystals.data()));
            }
            case "cd/clouds.frag" -> {
                if (banks == 0) {
                    bank = place == SKY ? 0 : 2;
                    var heads = place == SKY ? CdClouds.banks(dots.pixels) : CdClouds.bank(dots.pixels);
                    banks = numbers(CdClouds.MOST, heads.capacity() / 4 / CdClouds.MOST, heads);
                }
                paint.texture("uBillows", 1, billows).texture("uHeads", 3, banks).set("uBank", bank++);
            }
            case "cd/land.frag" -> {
                paint.texture("uBillows", 1, billows);
                ball = plate.from() < HORIZON / 2 ? CdBalls.clock(dots.pixels) : new float[3];
                if (plate.kind() == Kind.SINGLE) left = CdBalls.hovering(dots.pixels, plate, hovering, ball);
                paint.array("uBalls", plate.kind() == Kind.STRIP && plate.from() > BACK ? CdBalls.observatories(dots.pixels) : new float[8]);
            }
            case "cd/castle.frag" -> paint.texture("uBillows", 1, billows).texture("uBlocks", 3, numbers(CdCastle.WIDE, CdCastle.HIGH, CdCastle.blocks(dots.pixels)));
            case "cd/towers.frag" -> {
                var towers = new CdTowers(dots.pixels);
                ball = towers.pyramid;
                paint.texture("uTowers", 1, numbers(HORIZON, CdTowers.MOST, towers.towers));
            }
            case "cd/wild.frag" -> paint.texture("uBillows", 1, billows);
            case "cd/works.frag" -> paint.texture("uWorks", 1, numbers(CdWorks.WIDE, CdWorks.HIGH, CdWorks.parts(dots.pixels)));
            case "cd/overhead.frag" -> {
                ball = CdBalls.overhead(dots.pixels);
                left = Math.round(ball[0]) - plate.wide() / 2;
            }
            case "cd/doctor.frag", "cd/moustache.frag", "cd/badge.frag" -> {
                if (doctor == null) doctor = new CdDoctor(dots.pixels);
                left = CdDoctor.MIDDLE - plate.wide() / 2;
                paint.array("uFace", doctor.face).array("uBadge", doctor.badge);
                hovering = doctor.stars;
            }
            case "cd/base.frag" -> paint.array("uBalls", CdBalls.domes(dots.pixels));
            case "cd/giant.frag" -> {
                ball = CdBalls.giant(dots.pixels);
                left = Math.round(ball[0]) - plate.wide() / 2;
            }
            case "cd/rib.frag" -> {
                ball = CdBalls.dome(dots.pixels);
                left = -plate.wide() / 2;
            }
            default -> { }
        }
        paint.texture("uDots", 0, seen == dots ? numbers : keep(LookKit.entries(seen))).texture("uMap", 2, map).set("uBall", ball[0], ball[1], ball[2]);
        return left;
    }

    private int numbers(int width, int height, FloatBuffer data) {
        int id = keep(glGenTextures());
        glActiveTexture(GL_TEXTURE0);
        glBindTexture(GL_TEXTURE_2D, id);
        glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA32F, width, height, 0, GL_RGBA, GL_FLOAT, data);
        LookKit.filter(GL_NEAREST, GL_CLAMP_TO_EDGE);
        return id;
    }

    private int picture(int width, int height) {
        int id = keep(glGenTextures());
        glActiveTexture(GL_TEXTURE0);
        glBindTexture(GL_TEXTURE_2D, id);
        glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, width, height, 0, GL_RGBA, GL_UNSIGNED_BYTE, (ByteBuffer) null);
        LookKit.filter(GL_LINEAR, GL_CLAMP_TO_EDGE);
        return id;
    }

    /** From a line of the texture on, in eight parts. A game that goes on meanwhile waits for one of them at most. */
    private static void paint(LookKit.Screen screen, LookKit.Program paint, Plate plate, int texture, int left, int line, int fine) {
        int width = plate.wide() * fine, height = high(plate) * fine, parts = plate.kind().compareTo(Kind.TILE) < 0 ? 8 : 1, room = plate.kind() == Kind.STRIP ? ROOM * plate.far() : 0;
        int buffer = glGenFramebuffers();
        glBindFramebuffer(GL_FRAMEBUFFER, buffer);
        glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, texture, 0);
        glViewport(0, line * fine, width, height);
        paint.set("uPart", left, plate.from() - room, plate.wide() * plate.far(), plate.to() - plate.from() + 2 * room)
                .set("uEnds", plate.from(), plate.to()).set("uTexel", (float) plate.far() / fine);
        glEnable(GL_SCISSOR_TEST);
        for (int i = 0; i < parts; i++) {
            glScissor(width / parts * i, line * fine, width / parts, height);
            screen.draw();
            LookKit.giveWay();
        }
        glDisable(GL_SCISSOR_TEST);
        glDeleteFramebuffers(buffer);
    }

    private static void halve(int texture, boolean sideways, boolean upwards) {
        glActiveTexture(GL_TEXTURE0);
        glBindTexture(GL_TEXTURE_2D, texture);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, sideways ? GL_REPEAT : GL_CLAMP_TO_EDGE);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, upwards ? GL_REPEAT : GL_CLAMP_TO_EDGE);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR_MIPMAP_LINEAR);
        glGenerateMipmap(GL_TEXTURE_2D);
    }

    /** @param pixel how many lines there are to one */
    void show(LookKit.Program sky, double pixel) {
        sky.texture("uSheet", 0, sheet).texture("uSingle", 1, single).texture("uMap", 2, map).set("uBall", ball[0], ball[1], ball[2]).array("uBalls", hovering)
                .set("uFine", (float) (Math.log(fine * pixel) / Math.log(2)));
    }

    @Override public void close() {
        paints.values().forEach(LookKit.Program::close);
        for (int each : textures) glDeleteTextures(each);
    }
}
