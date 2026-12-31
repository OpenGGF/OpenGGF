package mansion;

import com.openggf.mods.scene.SceneArt;
import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneDraw;
import com.openggf.mods.scene.SceneImage;
import com.openggf.mods.scene.SceneRomArt;
import com.openggf.mods.scene.SceneSprite;
import com.openggf.mods.scene.art.PaletteAssembly;
import com.openggf.mods.scene.art.SceneArtCache;
import com.openggf.mods.scene.art.StockSceneArt;

/**
 * Build one sheet on entry. The top holds the original guests and props.
 * The actor strip exists only in memory, assembled from the player's game.
 * Room plates are independent, so changing the light needs no texture update.
 */
final class Art {
    record Source(byte[][] rooms, byte[] guests, byte[] kit, byte[] manor, byte[] logo, byte[] kitchen,
                  byte[] details, byte[] album, byte[] props, byte[] company, byte[] cards, byte[] umbrella) { }

    static final int WALK = 0, RUN = 8, PUSH = 12, SKID = 16, IDLE = 20, LOOK = 25, HURT = 26,
            SPIN = 27, TAILS = 32, RING = 40, DOCTOR = 44, SHIP = 54, DUCK = 55;
    static final int FOX_WALK = 56, BEND = 64, FLY = 65, RISE = 66, RAISE = 69, POINT = 70,
            JUMP = 71, RECEIVE = 72, HANDS = 73;
    private static final int SWISH = 35, ROTOR = 67;
    static final int LID = 8, PARTNER = 9, KEY = 10;
    private static final int WIDTH = 768, ACTORS = 448, DETAILS = ACTORS + 6 * 64, PROPS = DETAILS + 160, HEIGHT = PROPS + 1056;
    final SceneImage[] rooms;
    final SceneImage sheet, manor, logo, kitchen, album, cards;
    final SceneDraw plain = SceneDraw.plain();
    final SceneDraw flip = plain.withFlipX(true);
    final SceneDraw cold = plain.withTint(0xff816fac);
    final SceneDraw shadowFlip = cold.withFlipX(true);
    final SceneDraw moon = plain.withTint(0xffbdace2);
    final SceneDraw upsideDown = flip.withFlipY(true);
    final SceneDraw blueTurn = upsideDown.withTint(0xffbdace2);
    final SceneDraw flash = plain.withFlash(0xc0ffffdb);
    final SceneDraw flashFlip = flash.withFlipX(true);
    final SceneDraw velvet = plain.withTint(0xff562c92);
    final SceneDraw velvetFlip = velvet.withFlipX(true);
    final SceneDraw dim = plain.withTint(0xff9292b6);
    final SceneDraw shadow = plain.withFlash(0xff242449);
    final SceneDraw faint = plain.withTint(0x70ffffff);
    private record Cell(int u, int v, int size, int originX) { }
    private final Cell[] actors = new Cell[HANDS + 1];

    Art(SceneArt decoder, Source source) {
        rooms = new SceneImage[source.rooms.length];
        for (int i = 0; i < rooms.length; i++) rooms[i] = decoder.png(source.rooms[i]);
        album = decoder.png(source.album);
        manor = decoder.png(source.manor);
        logo = decoder.png(source.logo);
        kitchen = decoder.png(source.kitchen);
        cards = decoder.png(source.cards);
        sheet = assemble(decoder.png(source.guests), decoder.png(source.kit), decoder.png(source.details),
                decoder.png(source.props), decoder.png(source.company), decoder.png(source.umbrella), decoder.rom());
    }

    private static void copy(int[] pixels, int x, int y, SceneImage page) {
        int[] data = page.pixels();
        for (int row = 0; row < page.height(); row++)
            System.arraycopy(data, row * page.width(), pixels, (y + row) * WIDTH + x, page.width());
    }

    private SceneImage assemble(SceneImage guests, SceneImage kit, SceneImage details, SceneImage props,
                                SceneImage company, SceneImage umbrella, SceneRomArt rom) {
        int[] pixels = new int[WIDTH * HEIGHT];
        copy(pixels, 0, 0, guests);
        copy(pixels, 0, 256, kit);
        copy(pixels, 0, DETAILS, details);
        copy(pixels, 0, PROPS, props);
        // 32 x 160 left between the temple marks and the control icons.
        copy(pixels, 480, PROPS + 736, umbrella);
        motes(pixels);
        Keepsake.ink(pixels, WIDTH, DETAILS + 74);
        copy(pixels, 512, 0, company);
        looseHorn(pixels, details);
        // The stove through the kitchen door, beside the dust masks.
        for (int y = 0; y < 84; y++) {
            for (int x = 0; x < 32; x++) {
                int at = (DETAILS + 64 + y) * WIDTH + 128 + x;
                pixels[at] = kitchen.pixel(476 + 2 * x, 7 + 3 * y / 2);
            }
        }
        // The last inset of the entrance strip has the 128x96 projectile
        // effects. Pack them next to the lamp so a volley never swaps sheets.
        for (int y = 0; y < 96; y++)
            for (int x = 0; x < 128; x++)
                pixels[(DETAILS + 64 + y) * WIDTH + 384 + x] = cards.pixel(384 + x, y);
        // A gold catch needs a badge while the book is closed. Keep the
        // stamps and a white texel for the HUD on the same page as the rope.
        for (int y = 0; y < 64; y++) {
            for (int x = 0; x < 128; x++) pixels[(DETAILS + y) * WIDTH + 256 + x] = album.pixel(x, 272 + y);
        }
        pixels[pixels.length - 1] = 0xffffffff;
        var sonic = rom.character("sonic");
        // S3&K standing, pushing, braking and rolling frames, at native origins.
        int[] ids = {7, 8, 1, 2, 3, 4, 5, 6, 33, 34, 35, 36, 182, 183, 184, 185,
                157, 158, 159, 160, 186, 187, 188, 189, 190, 196, 141, 150, 151, 152, 153, 154};
        for (int i = 0; i < ids.length; i++) put(pixels, sonic.frame(ids[i]), i);
        put(pixels, sonic.frame(156), DUCK);
        put(pixels, sonic.frame(149), RECEIVE);
        put(pixels, sonic.frame(166), HANDS);
        var tails = rom.character("tails");
        var tail = rom.characterAccessory("tails");
        for (int i = 0; i < 3; i++) put(pixels, tails.frame(173 + i), TAILS + i);
        for (int i = 0; i < 5; i++) put(pixels, tail.frame(0x22 + i), SWISH + i);
        for (int i = 0; i < 2; i++) put(pixels, tail.frame(0x27 + i), ROTOR + i);
        int[] fox = {7, 8, 1, 2, 3, 4, 5, 6, 153, 160, 161};
        for (int i = 0; i < fox.length; i++) put(pixels, tails.frame(fox[i]), FOX_WALK + i);
        put(pixels, tails.frame(149), RAISE);
        put(pixels, tails.frame(155), POINT);
        put(pixels, tails.frame(129), JUMP);
        // Pal_Sonic and the shared stock object lines.
        int[] palette = new PaletteAssembly().rom(rom, 0x0A8A3C, 0, 16).rom(rom, 0x0A8B7C, 16, 48).build();
        try (var cache = new SceneArtCache(rom, 2)) {
            var ship = cache.sprites(StockSceneArt.S3K_ROBOTNIK_SHIP, palette);
            put(pixels, ship.frame(5), SHIP);
            var ring = cache.sprites(StockSceneArt.S3K_RING, palette);
            for (int i = 0; i < 4; i++) {
                put(pixels, ring.frame(i), RING + i);
                put(pixels, ship.frame(i), DOCTOR + i);
            }
        }
        return new SceneImage(WIDTH, HEIGHT, pixels);
    }

    /** Turn the workbench horn, without its plinth or Sonic's glove.
     * Eight poses fit beside the last two rows of loose objects. */
    private void looseHorn(int[] pixels, SceneImage details) {
        int[] sine = {0, 12, 16, 12, 0, -12, -16, -12};
        for (int i = 0; i < 8; i++) {
            int u = 384 + i % 4 * 32, v = PROPS + 512 + i / 4 * 32;
            int sin = sine[i], cos = sine[(i + 2) % 8];
            for (int y = -16; y < 16; y++) {
                for (int x = -16; x < 16; x++) {
                    int a = 164 + ((x * cos + y * sin + 8) >> 4);
                    int b = 32 + ((y * cos - x * sin + 8) >> 4);
                    if (a >= 150 && a < 178 && b >= 21 && b < 44)
                        pixels[(v + 16 + y) * WIDTH + u + 16 + x] = details.pixel(a, b);
                }
            }
        }
    }

    void airborne(SceneCanvas c, int frame, int x, int y, SceneDraw style) {
        prop(c, 384 + (frame & 3) * 32, 512 + (frame & 4) * 8, 32, x, y, style);
    }

    void doorway(SceneCanvas c, int x, int opening, boolean leaving) {
        c.drawRegion(sheet, 128, DETAILS + 64, opening, 84, x, 80, opening, 84, leaving ? plain : velvet);
    }

    /** Tiny alpha masks in the old beam's space. A tilted flake, a soft
     * speck near the lens and a glint each cost just one quad. */
    private static void motes(int[] pixels) {
        String[] rows = {
                "..... ..... ..... ..... ..... ..... ..2.. ..4..",
                "..... ..... ..3.. ...4. .4... ..21. .262. ..8..",
                "..9.. .293. .392. ..96. .69.. .2962 26962 48984",
                "..... ..... ..2.. .45.. ..54. .1681 .262. ..8..",
                "..... ..... ..... ..... ..... ..21. ..2.. ..4.."
        };
        for (int y = 0; y < rows.length; y++) {
            for (int x = 0; x < 40; x++) {
                char ink = rows[y].charAt(x + x / 5);
                int alpha = ink == '.' ? 0 : (ink - '0') * 255 / 9;
                pixels[(DETAILS + 64 + y) * WIDTH + x] = alpha << 24 | 0xffffff;
            }
        }
    }

    void mote(SceneCanvas c, int n, int x, int y, SceneDraw colour) {
        c.drawRegion(sheet, n * 5, DETAILS + 64, 5, 5, x - 2, y - 2, 5, 5, colour);
    }

    void boy(SceneCanvas c, int x, int y, int height, int time, SceneDraw style) {
        int w = 32 * height / 36;
        c.drawRegion(sheet, time % 143 < 7 ? 32 : 0, DETAILS + 74, 32, 36,
                x - w / 2, y - height / 2, w, height, style);
    }

    void star(SceneCanvas c, int x, int y, int scale) {
        c.drawRegion(sheet, 64, DETAILS + 74, 18, 14, x - 9 * scale, y - 7 * scale,
                18 * scale, 14 * scale, plain);
    }

    private void put(int[] pixels, SceneSprite sprite, int index) {
        // In the 50 px strip, Tails' walking tips reach 28 px behind his
        // origin. Keep the extra space on that side even when mirrored.
        int n = index < FOX_WALK ? index : index - FOX_WALK + TAILS;
        Cell cell = actors[index] = index < TAILS || index >= FOX_WALK
                ? new Cell(n % 10 * 50, ACTORS + n / 10 * 50, 50, index >= FOX_WALK && index <= JUMP ? 28 : 25)
                : new Cell(index % 8 * 64, ACTORS + index / 8 * 64, 64, 32);
        int x0 = cell.originX - sprite.originX();
        int y0 = cell.size / 2 - sprite.originY() + (index == SHIP ? 14 : 0);
        int start = cell.v * WIDTH + cell.u;
        for (int y = 0; y < sprite.height(); y++) {
            if (y0 + y < 0 || y0 + y >= cell.size) continue;
            for (int x = 0; x < sprite.width(); x++) {
                if (x0 + x < 0 || x0 + x >= cell.size) continue;
                pixels[start + (y0 + y) * WIDTH + x0 + x] = sprite.image().pixel(x, y);
            }
        }
    }

    void plate(SceneCanvas c, SceneImage image) {
        c.drawRegion(image, (image.width() - c.width()) / 2, 0, c.width(), 224,
                0, 0, c.width(), 224, plain);
    }

    void actor(SceneCanvas c, int id, int x, int y, int facing) {
        actor(c, id, x, y, 1, facing < 0 ? flip : plain);
    }

    void actor(SceneCanvas c, int id, int x, int y, int scale, SceneDraw style) {
        Cell cell = actors[id];
        int size = cell.size * scale;
        int origin = style.flipX() ? cell.size - cell.originX : cell.originX;
        c.drawRegion(sheet, cell.u, cell.v, cell.size, cell.size,
                x - origin * scale, y - size / 2, size, size, style);
    }

    /** Same two layers for the stage, wall shadow and speech ribbon.
     * The walk and the jump already have both tails in the body frame. */
    void fox(SceneCanvas c, int pose, int x, int y, int time, int scale, SceneDraw style) {
        if (pose == FLY || pose == RISE) {
            int phase = pose == RISE ? time : time / 2;
            actor(c, ROTOR + (phase & 1), x, y, scale, style);
        } else if (pose == TAILS || pose == BEND || pose == POINT || pose == RAISE) {
            actor(c, SWISH + time / 8 % 5, x, y, scale, style);
            if (pose == TAILS && time % 124 < 8) pose += 1 + time / 4 % 2;
        }
        actor(c, pose, x, y, scale, style);
    }

    void tails(SceneCanvas c, int x, int y, int time, int facing) {
        fox(c, TAILS, x, y, time, 1, facing < 0 ? flip : plain);
    }

    void guest(SceneCanvas c, int row, int frame, int x, int y, int size, SceneDraw style) {
        if (row < 3 || row == LID) {
            c.drawRegion(sheet, frame * 64, (row == LID ? 3 : row) * 64, 64, 64,
                    x - size / 2, y - size / 2, size, size, style);
        } else {
            int index = row == PARTNER ? 5 : row == KEY ? 6 : row - 3;
            panel(c, index * 128, frame, x, y, size, style);
        }
    }

    void portrait(SceneCanvas c, int guest, int frame, int x, int y, int size) {
        if (guest == Tug.Guest.DUET.ordinal()) {
            guest(c, Art.PARTNER, frame, x + size / 5, y - size / 6, size * 2 / 3, plain);
            guest(c, guest, frame, x - size / 5, y + size / 6, size * 2 / 3, flip);
        } else guest(c, guest, frame, x, y, size, flip);
    }

    void pilot(SceneCanvas c, int x, int y, int expression) {
        actor(c, DOCTOR + expression, x, y - 29, 1);
        actor(c, SHIP, x, y - 14, 1);
    }

    void treasure(SceneCanvas c, int id, int x, int y, int size) {
        if (id < 4) object(c, id, x, y, size);
        else panel(c, 896, id - 4, x, y, size * 55 / 64, plain);
    }

    /** Four columns of 64 pixel poses in the right panel of the actor sheet. */
    void panel(SceneCanvas c, int top, int cell, int x, int y, int size, SceneDraw style) {
        c.drawRegion(sheet, 512 + cell % 4 * 64, top + cell / 4 * 64, 64, 64,
                x - size / 2, y - size / 2, size, size, style);
    }

    void small(SceneCanvas c, int cell, int x, int y, SceneDraw style) {
        c.drawRegion(sheet, 512 + cell % 8 * 32, 1216 + cell / 8 * 32, 32, 32,
                x - 16, y - 16, 32, 32, style);
    }

    void prop(SceneCanvas c, int u, int v, int size, int x, int y, SceneDraw style) {
        c.drawRegion(sheet, u, PROPS + v, size, size, x - size / 2, y - size / 2, size, size, style);
    }

    void umbrella(SceneCanvas c, int sx, int sy, int w, int h, int x, int y, SceneDraw ink) {
        c.drawRegion(sheet, 480 + sx, PROPS + 736 + sy, w, h, x, y, w, h, ink);
    }

    void piece(SceneCanvas c, RoomProps.Kind kind, int angle, int x, int y, SceneDraw normal, SceneDraw inverted) {
        int small = kind.ordinal() - RoomProps.Kind.BRUSH.ordinal();
        if (small >= 0) small(c, 16 + small * 16 + angle, x, y, normal);
        else prop(c, angle % 8 * 48, kind.ordinal() * 48, 48, x, y, angle >= 8 ? inverted : normal);
    }

    /** Keep the hat brim and the spout inside their own cubbies. The
     * other silhouettes fit at native size even on a six-place shelf. */
    void shelfPiece(SceneCanvas c, RoomProps.Kind kind, int span, int x, int y, SceneDraw style) {
        int ink = switch (kind) {
            case POT -> 41;
            case CAKE -> 39;
            case RED_HAT -> 33;
            default -> 0;
        };
        if (ink <= span - 6) {
            piece(c, kind, 0, x, y, style, flip);
            return;
        }
        int size = (span - 6) * 48 / ink;
        c.drawRegion(sheet, 0, PROPS + kind.ordinal() * 48, 48, 48, x - size / 2, y - size / 2, size, size, style);
    }

    void warning(SceneCanvas c, int sx, int sy, int w, int h, int x, int y, SceneDraw ink) {
        c.drawRegion(sheet, 384 + sx, DETAILS + 64 + sy, w, h, x - w / 2, y - h / 2, w, h, ink);
    }

    void hem(SceneCanvas c, int colour, int x, int y, int h, int side, int gust, int beat, boolean lit) {
        SceneDraw style = lit ? side > 0 ? plain : flip
                : colour == 0 ? side > 0 ? velvet : velvetFlip : side > 0 ? cold : shadowFlip;
        int sx = colour * 40;
        int pin = x - (side > 0 ? 34 : 6);
        if (Math.abs(gust) < 2) {
            c.drawRegion(sheet, sx, PROPS + 928, 40, 70, pin, y, 40, h, style);
            return;
        }
        // Let a fold travel down the cloth, tightening around the brass tie.
        int height = h - Math.abs(gust) * 2 / 5;
        for (int i = 0; i < 14; i++) {
            int fold = RoomView.wave(beat - i * 2 + side * 3, 33, 7);
            int dx = gust * i * (12 + i + fold) / 320;
            int top = height * i / 14;
            int bottom = height * (i + 1) / 14;
            c.drawRegion(sheet, sx, PROPS + 928 + 5 * i, 40, 5,
                    pin + dx, y + top, 40, bottom - top, style);
        }
    }

    void streak(SceneCanvas c, int frame, int x, int y, SceneDraw style) {
        // The first four tiles share their corners with the hanging hems.
        c.drawRegion(sheet, 32 * frame + 2, PROPS + 998, 28, 26, x - 14, y - 12, 28, 26, style);
    }

    void halo(SceneCanvas c, int frame, int x, int y, int d, SceneDraw style) {
        c.drawRegion(sheet, 128 + 64 * frame, PROPS + 928, 64, 64, x - d / 2, y - d / 2, d, d, style);
    }

    void curl(SceneCanvas c, int frame, int x, int y, SceneDraw style) {
        c.drawRegion(sheet, 64 * frame, PROPS + 1024, 64, 31, x - 32, y - 15, 64, 31, style);
    }

    void cue(SceneCanvas c, int frame, int x, int y, int facing) {
        prop(c, frame * 32, 896, 32, x, y, facing > 0 ? flip : plain);
    }

    void miniature(SceneCanvas c, int n, int x, int y, int w, boolean lit, boolean open) {
        int tile = n < 4 ? n : n == 10 ? 4 : n + 1;
        c.drawRegion(album, tile * 72 + 36 - w / 2, lit ? 208 : 144, w, 64,
                x - w / 2, y, w, 64, open ? lit ? plain : dim : shadow);
    }

    void badge(SceneCanvas c, int n, int x, int y, int size) {
        c.drawRegion(sheet, 256 + n * 64, DETAILS, 64, 64, x - size / 2, y - size / 2, size, size, plain);
    }

    void solid(SceneCanvas c, int x, int y, int w, int h, SceneDraw colour) {
        if (w > 0) c.drawRegion(sheet, WIDTH - 1, HEIGHT - 1, 1, 1, x, y, w, h, colour);
    }

    void letter(SceneCanvas c, int x, int y) {
        c.drawRegion(sheet, 0, DETAILS, 64, 64, x - 32, y - 32, 64, 64, plain);
    }

    void coupling(SceneCanvas c, int x, int y, int facing) {
        c.drawRegion(sheet, 86, DETAILS + 26, 20, 12, x - 10, y - 6, 20, 12, facing < 0 ? flip : plain);
    }

    void workbench(SceneCanvas c, int x, int y, boolean extended) {
        // The bench carries the instrument by itself, without the leading glove.
        c.drawRegion(sheet, extended ? 192 : 128, DETAILS, 64, 64, x - 32, y - 32, 64, 64, plain);
    }

    void horn(SceneCanvas c, int x, int y, int side, int frame) {
        c.drawRegion(sheet, frame * 48, 256, 48, 32, x - (side > 0 ? 16 : 32), y - 16,
                48, 32, side > 0 ? plain : flip);
    }

    void icon(SceneCanvas c, int id, int x, int y) {
        icon(c, id, x, y, plain);
    }

    void icon(SceneCanvas c, int id, int x, int y, SceneDraw style) {
        c.drawRegion(sheet, id % 16 * 32, 256 + id / 16 * 32, 32, 32, x - 16, y - 16, 32, 32, style);
    }

    void object(SceneCanvas c, int id, int x, int y) {
        object(c, id, x, y, 64);
    }

    void object(SceneCanvas c, int id, int x, int y, int size) {
        c.drawRegion(sheet, id % 8 * 64, 320 + id / 8 * 64, 64, 64,
                x - size / 2, y - size / 2, size, size, plain);
    }

    /** A square of the rope, sampling a complete bead, with no intervening fill batch. */
    void bead(SceneCanvas c, int colour, int x, int y, int radius) {
        c.drawRegion(sheet, colour * 32 + 9, 297, 14, 14,
                x - radius, y - radius, radius * 2, radius * 2, plain);
    }
}
