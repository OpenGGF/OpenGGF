package com.openggf.game.soniccd.special;

import com.openggf.configuration.WidescreenAspect;
import com.openggf.game.soniccd.program.CdProgramScreenRenderer.Sprite;
import com.openggf.game.specialstage.look.LookImage;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static com.openggf.game.soniccd.special.CdLookFrame.*;
import static com.openggf.game.soniccd.special.CdLookFrame.Kind.*;

/** Reads DrawObject before clipping. Sonic's tiles become available only after his draw. */
final class CdLookPictures {
    private final CdSpecialStage stage;
    private final CdSpecialStageScreen screen;
    private final Map<Long, LookImage> cache = new HashMap<>();
    private final Set<CdSpecialSprites.Sprite> delayed = new HashSet<>();
    private final List<Draw> drawings = new ArrayList<>();
    private final Map<Integer, Size> sizes = new HashMap<>();
    private int serial, nextRow;
    private final LookImage scenery = new LookImage(++serial, 512, 352, 0, 0, new byte[512 * 352]);
    private record Draw(CdSpecialSprites.Sprite source, int pointer, Kind kind, int id, int x, int y) {}

    CdLookPictures(CdSpecialStageSession game) {
        stage = game.stage();
        screen = game.screen();
    }

    void begin() {
        drawings.clear();
        delayed.clear();
    }

    void delay(CdSpecialSprites.Sprite body) { delayed.add(body); }

    void drawn(CdSpecialSprites.Sprite s, int pointer, boolean visible) {
        if (delayed.contains(s)) return;
        int slot = 0;
        Kind kind;
        if (s.scripts == stage.shadowScripts() && s != stage.sonicShadow()
                || s.scripts == stage.ufoRingScripts() || s.scripts == stage.ufoShoeScripts()) {
            // Follow the target through the old screen edges. The previous
            // shadow's visibility bit is about a different point in time.
            kind = s.scripts == stage.shadowScripts() ? SHADOW : UFO;
            slot = stage.ufos().slotOf(s);
        } else if (!visible) return;
        else if (s == stage.sonicSprite()) kind = SONIC;
        else if (s == stage.sonicShadow()) kind = SONIC_SHADOW;
        else if (s == stage.titleCard().textSprite) kind = TEXT;
        else if (s == stage.titleCard().barSprite) kind = BAR;
        else if (s == stage.timeStone().sprite) kind = STONE;
        else if (s == stage.timeStone().sparkle1 || s == stage.timeStone().sparkle2) {
            kind = SPARKLE;
            slot = s == stage.timeStone().sparkle1 ? 1 : 2;
        } else if (s == stage.splash().sprite) kind = SPLASH;
        else if (s == stage.effects().item.sprite) kind = ITEM;
        else if ((slot = find(stage.effects().rings, s)) >= 0) kind = RING;
        else if ((slot = find(stage.effects().dust, s)) >= 0) kind = DUST;
        else if ((slot = find(stage.effects().explosions, s)) >= 0) kind = EXPLOSION;
        else return;
        drawings.add(new Draw(s, pointer, kind, slot, s.x - 128, s.y - 128));
    }

    private static int find(CdSpecialEffects.Slot[] slots, CdSpecialSprites.Sprite s) {
        for (int i = 0; i < slots.length; i++) if (slots[i].sprite == s) return i;
        return -1;
    }

    /** Start from an already running stage, for example on the entry fade or a paused switch. */
    void read() {
        begin();
        if (stage.splash().present) read(stage.splash().sprite);
        if (stage.titleCard().textAlive) read(stage.titleCard().textSprite);
        if (stage.titleCard().barAlive) read(stage.titleCard().barSprite);
        var stone = stage.timeStone();
        if (stone.present) read(stone.sprite);
        if (stone.sparkles) {
            read(stone.sparkle1);
            read(stone.sparkle2);
        }
        var effects = stage.effects();
        for (var slot : effects.dust) if (slot.present) read(slot.sprite);
        read(stage.sonicSprite());
        read(stage.sonicShadow());
        if (effects.item.present) read(effects.item.sprite);
        for (var slot : effects.rings) if (slot.present) read(slot.sprite);
        for (var slot : effects.explosions) if (slot.present) read(slot.sprite);
        for (var u : stage.ufos().ufos()) read(u);
        read(stage.ufos().timeUfo());
    }

    private void read(CdSpecialStageUfos.Ufo u) {
        if (u == null || !u.alive || u.routine == 0) return;
        if (u.routine == 1 && u.drawDelay == 0 || u.timer == 60) read(u.sprite);
        if (u.shadowAlive) read(u.shadow);
    }

    private void read(CdSpecialSprites.Sprite s) {
        if (s != null) drawn(s, s.scripts.script(s.anim.anim).frames()[s.anim.frame], (s.flags & CdSpecialSprites.NO_DRAW) == 0);
    }

    List<Actor> actors(int textX) {
        List<Actor> actors = new ArrayList<>(drawings.size());
        if (!stage.titleCard().textAlive && textX < CdSpecialStageSession.TEXT_EXIT
                && drawings.stream().noneMatch(d -> d.kind == TEXT)) {
            var s = stage.titleCard().textSprite;
            drawings.add(0, new Draw(s, s.scripts.script(s.anim.anim).frames()[s.anim.frame], TEXT, 0, textX, 112));
        }
        for (var d : drawings) {
            var s = d.source;
            long key = (long) s.tile << 32 | Integer.toUnsignedLong(d.pointer);
            LookImage image = cache.computeIfAbsent(key,
                    ignored -> mapping(stage.sprites().mapping(d.source, d.pointer), true));
            if (image == null) continue;
            Size size = d.kind == UFO || d.kind == SHADOW
                    ? sizes.computeIfAbsent(image.id, ignored -> size(image)) : Size.UNIT;
            actors.add(new Actor(d.kind, d.id, s.anim.anim, s.anim.frame, image, d.x, d.y, size));
        }
        return List.copyOf(actors);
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

    /** A first choice during pause, or the first picture after a rewind,
     * has no previous mappings. CopySprites has already saved the exact
     * pieces and Sonic's tiles for that picture. Keep them together. */
    List<Actor> copied(CdSpecialStageSession game) {
        var wide = game.wideSprites(WidescreenAspect.SUPER_32_9.pixelWidth());
        var pieces = wide.isEmpty() ? screen.sprites : wide;
        LookImage image = mapping(pieces.stream()
                .filter(p -> p.y() > -32 && p.y() < CdSpecialStageScreen.HEIGHT).toList(), false);
        return image == null ? List.of() : List.of(new Actor(STILL, 0, 0, 0, image, 0, 0, Size.UNIT));
    }

    private LookImage mapping(List<Sprite> pieces, boolean pending) {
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
        paint(out, width, x, y, tile, false);
    }

    private void paint(byte[] out, int width, int x, int y, int tile, boolean pending) {
        int start = (tile & 0x7ff) * 32;
        boolean sonic = pending && start >= 0xbc00 && start < 0xbf00;
        byte[] art = sonic ? stage.sonicArt : screen.tiles;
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
