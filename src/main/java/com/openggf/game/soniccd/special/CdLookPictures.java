package com.openggf.game.soniccd.special;

import com.openggf.configuration.WidescreenAspect;
import com.openggf.game.soniccd.program.CdProgramScreenRenderer.Sprite;
import com.openggf.game.specialstage.look.LookImage;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static com.openggf.game.soniccd.special.CdLookFrame.*;
import static com.openggf.game.soniccd.special.CdLookFrame.Kind.*;

/** Unpacks the mappings, scenery and counters a smooth display needs. */
final class CdLookPictures {
    private final CdSpecialStage stage;
    private final CdSpecialStageScreen screen;
    private final Map<Long, LookImage> cache = new HashMap<>();
    private final Map<Integer, Size> sizes = new HashMap<>();
    private int serial, nextRow;
    private final LookImage scenery = new LookImage(++serial, 512, 352, 0, 0, new byte[512 * 352]);
    CdLookPictures(CdSpecialStageSession game) {
        stage = game.stage();
        screen = game.screen();
    }

    Actor actor(Kind kind, int id, int tile, int pointer, int animation, int frame,
                int x, int y, int age, byte[] sonic) {
        long key = (long) tile << 32 | Integer.toUnsignedLong(pointer);
        LookImage image = cache.computeIfAbsent(key,
                ignored -> mapping(stage.sprites().mapping(tile, pointer), sonic));
        if (image == null) return null;
        Size size = kind == UFO || kind == SHADOW
                ? sizes.computeIfAbsent(image.id, ignored -> size(image)) : Size.UNIT;
        return new Actor(kind, id, animation, frame, image, x, y, size, 1, 1, age);
    }

    /** A mapping includes blank tiles. Measure the drawing itself when growing between distance slots. */
    private static Size size(LookImage picture) {
        int left = picture.width, right = 0, top = picture.height, bottom = 0;
        for (int i = 0; i < picture.pixels.length; i++) if (picture.pixels[i] != 0) {
            left = Math.min(left, i % picture.width);
            right = Math.max(right, i % picture.width + 1);
            top = Math.min(top, i / picture.width);
            bottom = Math.max(bottom, i / picture.width + 1);
        }
        return new Size(Math.max(1, right - left), Math.max(1, bottom - top));
    }

    /**
     * Screen widths keyed by distance from Sonic. ObjUFO_Draw
     * (scddisasm/src/Special Stage/Objects/UFO/Main.asm:379-408) indexes
     * the table every 16 dots and holds the last drawing beyond $500.
     * Use the middle of each run of equal frames as its exact size.
     */
    double[] saucerWidths() {
        var sprite = stage.ufos().ufos().getFirst().sprite;
        byte[] frames = stage.ufoDistanceFrames();
        double[] widths = new double[0x500 + 1];
        int from = 0, last = 0;
        for (int i = 0; i <= 0x50; ) {
            int after = i + 1;
            while (after <= 0x50 && frames[after] == frames[i]) after++;
            int middle = after > 0x50 ? 0x500 : (i + after) * 8;
            var script = sprite.scripts.script(frames[i] & 255);
            int w = size(mapping(stage.sprites().mapping(sprite.tile, script.frames()[0]), null)).width();
            for (int j = from; j <= middle; j++) {
                widths[j] = i == 0 ? w : last + (w - last) * (double) (j - from) / (middle - from);
            }
            last = w;
            from = middle;
            i = after;
        }
        return widths;
    }

    /** A first paused choice of a 3D size holds the exact sprite dots on the screen. */
    List<Actor> copied(CdSpecialStageSession game) {
        var wide = game.wideSprites(WidescreenAspect.SUPER_32_9.pixelWidth());
        var pieces = wide.isEmpty() ? screen.sprites : wide;
        LookImage image = mapping(pieces.stream()
                .filter(p -> p.y() > -32 && p.y() < CdSpecialStageScreen.HEIGHT).toList(), null);
        return image == null ? List.of() : List.of(new Actor(STILL, 0, 0, 0, image, 0, 0, Size.UNIT));
    }

    private LookImage mapping(List<Sprite> pieces, byte[] pending) {
        if (pieces.isEmpty()) return null;
        int x = 512, y = 512, r = -512, b = -512;
        for (var p : pieces) {
            x = Math.min(x, p.x());
            y = Math.min(y, p.y());
            r = Math.max(r, p.x() + 8 * (1 + (p.size() >> 2 & 3)));
            b = Math.max(b, p.y() + 8 * (1 + (p.size() & 3)));
        }
        int width = r - x;
        byte[] pixels = new byte[width * (b - y)];
        for (var p : pieces) {
            int w = 1 + (p.size() >> 2 & 3), h = 1 + (p.size() & 3);
            for (int col = 0; col < w; col++) for (int row = 0; row < h; row++) {
                int dx = (p.tile() & 0x800) == 0 ? col : w - 1 - col;
                int dy = (p.tile() & 0x1000) == 0 ? row : h - 1 - row;
                paint(pixels, width, p.x() - x + dx * 8, p.y() - y + dy * 8, p.tile() + col * h + row, pending);
            }
        }
        return new LookImage(++serial, width, b - y, -x, -y, pixels);
    }

    private void paint(byte[] out, int width, int x, int y, int tile) {
        paint(out, width, x, y, tile, null);
    }

    private void paint(byte[] out, int width, int x, int y, int tile, byte[] pending) {
        int start = (tile & 0x7ff) * 32;
        boolean sonic = pending != null && start >= 0xbc00 && start < 0xbf00;
        byte[] art = sonic ? pending : screen.tiles;
        if (sonic) start -= 0xbc00;
        for (int j = 0; j < 8; j++) for (int i = 0; i < 8; i++) {
            int u = (tile & 0x800) == 0 ? i : 7 - i, v = (tile & 0x1000) == 0 ? j : 7 - j;
            int colour = art[start + v * 4 + u / 2] >> ((1 - (u & 1)) * 4) & 15;
            int at = (y + j) * width + x + i;
            if (colour != 0 && out[at] == 0) out[at] = (byte) ((tile >> 9 & 48) + colour);
        }
    }

    /** Build the two planes a few tile rows at a time as the first poses arrive.
     * The bottom 96 lines of B show through transparent map dots. */
    LookImage scenery(int rows) {
        int end = Math.min(28, nextRow + rows);
        while (nextRow < end) {
            int row = nextRow++;
            boolean swap = row < 16 && screen.bInFront(row);
            for (int col = 0; col < 64; col++) {
                int index = row * 64 + col;
                if (row == 0 || row >= 3 && row < 16) {
                    paint(scenery.pixels, 512, col * 8, row * 8, swap ? screen.planeB[index] : screen.planeA[index]);
                }
                paint(scenery.pixels, 512, col * 8, 128 + row * 8, swap ? screen.planeA[index] : screen.planeB[index]);
            }
        }
        return scenery;
    }

    List<Actor> counters(int margin) {
        List<Actor> result = new ArrayList<>();
        for (int row = 1; row <= 2; row++) for (int col = 0; col < 32; col++) {
            int tile = screen.planeA[row * 64 + col];
            if ((tile & 0x7ff) == 0) continue;
            var picture = cache.computeIfAbsent((long) tile, key -> {
                byte[] pixels = new byte[64];
                paint(pixels, 8, 0, 0, tile);
                return new LookImage(++serial, 8, 8, 0, 0, pixels);
            });
            int x = col * 8 + (col < 8 ? -margin : col >= 22 ? margin : 0);
            result.add(new Actor(Kind.HUD, col, 0, tile, picture, x, row * 8, Size.UNIT));
        }
        return result;
    }
}
