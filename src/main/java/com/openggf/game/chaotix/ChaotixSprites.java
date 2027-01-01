package com.openggf.game.chaotix;

import com.openggf.data.RomByteReader;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import static com.openggf.game.chaotix.ChaotixRaster.UNIT;

/** Project the retail drawables into a 320-wide indexed sprite layer. */
final class ChaotixSprites {
    record Actor(int layer, int x, int y, int sprite, int animation, int scaleX, int scaleY, int[] extra) {
        int mode() {
            return sprite >>> 8;
        }

        int sheet() {
            return sprite & 255;
        }

        int flags() {
            return animation & 255;
        }

        int number() {
            return animation >>> 8;
        }

        int order() {
            return layer & 0xFC;
        }
    }

    record Scene(int cameraX, int cameraY, int first, int second, ChaotixHud hud, List<Actor> actors) {}

    private final RomByteReader rom;
    private final ChaotixSpriteBank art;
    private final ChaotixDissolve dissolve;
    private ChaotixRaster image;
    private ChaotixGeometry geometry;
    private ChaotixMap.Stage stage;
    private byte[] sky;

    ChaotixSprites(RomByteReader rom) {
        this.rom = rom;
        art = new ChaotixSpriteBank(rom);
        dissolve = new ChaotixDissolve(rom);
    }

    void begin(ChaotixMap.Stage stage, int height) throws IOException {
        this.stage = stage;
        sky = null;
        image = new ChaotixRaster(art, art.palette(stage), height);
        geometry = new ChaotixGeometry(rom, image, art.regionalOffset());
        dissolve.resetStage();
    }

    byte[] draw(Scene scene, int turn) throws IOException {
        image.begin(scene.first(), scene.second());
        if (sky == null) {
            for (var actor : scene.actors()) {
                if (actor.number() == 34 && actor.sprite() >>> 24 == 1 && art.hasSky(actor.sprite())) {
                    sky = art.sky(stage, image.height());
                    break;
                }
            }
        }
        if (sky != null) System.arraycopy(sky, 0, image.pixels(), 0, sky.length);
        // DrawObjects pushes the layer links and the drawables in opposite
        // directions. Within a layer the original pool traversal order wins.
        var ordered = new ArrayList<>(scene.actors());
        ordered.sort(Comparator.comparingInt(Actor::order).reversed());
        for (var actor : ordered) {
            int x = (short) (actor.x() - scene.cameraX());
            int y = (short) (actor.y() - scene.cameraY());
            if (actor.sprite() > 0xFFFF) {
                pieces(actor, x, y);
                continue;
            }
            switch (actor.mode()) {
                case 0 -> image.draw(actor.sheet(), actor.number(), x, y, actor.flags(), UNIT, UNIT);
                case 1 -> image.draw(actor.sheet(), actor.number(), x, y, actor.flags(), actor.scaleX(), actor.scaleY());
                case 2, 3, 4 -> geometry.draw(actor);
                case 6 -> dissolve.start(art.frame(actor.sheet(), actor.number()), actor.x(), actor.y(), actor.flags());
                default -> throw new IOException("Unsupported draw mode " + actor.mode());
            }
        }
        scene.hud().draw(rom, image, turn);
        dissolve.draw(image, scene.cameraX(), scene.cameraY());
        return image.pixels();
    }

    // sub_8811CA (main.asm:1373-1651). The top byte selects the mapping
    // type. Each piece has signed offsets and its own frame and orientation.
    private void pieces(Actor actor, int x, int y) throws IOException {
        int mode = actor.sprite() >>> 24;
        if (mode != 1 && mode != 2) throw new IOException("Unsupported mapping mode " + mode);
        int sx = mode == 1 ? UNIT : actor.scaleX();
        int sy = mode == 1 ? UNIT : actor.scaleY();
        if (sx == 0 || sy == 0) throw new IOException("Zero mapping scale");
        int address = actor.sprite() & 0xFFFFFF;
        boolean dynamic = address >= 0xFF0000;
        int start = address - (address >= 0x900000 ? 0x700000 : 0x880000);
        int count = 0;
        if (dynamic) {
            count = actor.extra().length / 2;
        } else {
            if (address < 0x880000 || address >= 0xA00000) throw new IOException("Unmapped sprite pieces");
            do {
                if (++count > 64) throw new IOException("Unterminated sprite pieces");
            } while (((rom.readU8(start + 4 * count - 1) ^ actor.flags()) & 128) == 0);
        }
        for (int i = count - 1; i >= 0; i--) {
            int offsets = dynamic ? actor.extra()[i * 2] : rom.readU16BE(start + 4 * i);
            int frame = dynamic ? actor.extra()[i * 2 + 1] : rom.readU16BE(start + 4 * i + 2);
            int dx = (byte) offsets * UNIT / sx;
            int dy = (byte) (offsets >>> 8) * UNIT / sy;
            if ((actor.flags() & 1) != 0) dx = -dx;
            if ((actor.flags() & 2) != 0) dy = -dy;
            image.draw(actor.number(), frame >>> 8, x + dx, y + dy, (actor.flags() ^ frame) & 0x7F, sx, sy);
        }
    }
}
