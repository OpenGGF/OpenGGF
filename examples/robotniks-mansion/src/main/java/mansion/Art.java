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
 * The bottom exists only in memory, assembled from the player's game.
 * Room plates are independent, so changing the light needs no texture update.
 */
final class Art {
    record Source(byte[][] rooms, byte[] guests, byte[] kit, byte[] manor, byte[] logo, byte[] kitchen, byte[] details, byte[] album) { }

    static final int WALK = 0, RUN = 8, PUSH = 12, SKID = 16, IDLE = 20, LOOK = 25, HURT = 26,
            SPIN = 27, TAILS = 32, TAIL = 35, RING = 40, DOCTOR = 44;
    private static final int WIDTH = 512, ACTORS = 448, DETAILS = ACTORS + 6 * 64, HEIGHT = DETAILS + 160;
    final SceneImage[] rooms;
    final SceneImage sheet, manor, logo, kitchen, album;
    final SceneDraw plain = SceneDraw.plain();
    final SceneDraw flip = plain.withFlipX(true);
    final SceneDraw flash = plain.withFlash(0xc0ffffdb);
    final SceneDraw flashFlip = flash.withFlipX(true);
    final SceneDraw dim = plain.withTint(0xff9292b6);
    final SceneDraw shadow = plain.withFlash(0xff242449);
    final SceneDraw faint = plain.withTint(0x70ffffff);

    Art(SceneArt decoder, Source source) {
        rooms = new SceneImage[source.rooms.length];
        for (int i = 0; i < rooms.length; i++) rooms[i] = decoder.png(source.rooms[i]);
        album = decoder.png(source.album);
        manor = decoder.png(source.manor);
        logo = decoder.png(source.logo);
        kitchen = decoder.png(source.kitchen);
        sheet = assemble(decoder.png(source.guests), decoder.png(source.kit), decoder.png(source.details), decoder.rom());
    }

    private SceneImage assemble(SceneImage guests, SceneImage kit, SceneImage details, SceneRomArt rom) {
        int[] pixels = new int[WIDTH * HEIGHT];
        System.arraycopy(guests.pixels(), 0, pixels, 0, WIDTH * guests.height());
        System.arraycopy(kit.pixels(), 0, pixels, WIDTH * 256, WIDTH * kit.height());
        System.arraycopy(details.pixels(), 0, pixels, WIDTH * DETAILS, WIDTH * details.height());
        var sonic = rom.character("sonic");
        // S3&K standing, pushing, braking and rolling frames, at native origins.
        int[] ids = {7, 8, 1, 2, 3, 4, 5, 6, 33, 34, 35, 36, 182, 183, 184, 185,
                157, 158, 159, 160, 186, 187, 188, 189, 190, 196, 141, 150, 151, 152, 153, 154};
        for (int i = 0; i < ids.length; i++) put(pixels, sonic.frame(ids[i]), i);
        var tails = rom.character("tails");
        var tail = rom.characterAccessory("tails");
        for (int i = 0; i < 3; i++) put(pixels, tails.frame(173 + i), TAILS + i);
        for (int i = 0; i < 5; i++) put(pixels, tail.frame(0x22 + i), TAIL + i);
        // Pal_Sonic and the shared stock object lines.
        int[] palette = new PaletteAssembly().rom(rom, 0x0A8A3C, 0, 16).rom(rom, 0x0A8B7C, 16, 48).build();
        try (var cache = new SceneArtCache(rom, 2)) {
            var ship = cache.sprites(StockSceneArt.S3K_ROBOTNIK_SHIP, palette);
            var ring = cache.sprites(StockSceneArt.S3K_RING, palette);
            for (int i = 0; i < 4; i++) {
                put(pixels, ring.frame(i), RING + i);
                put(pixels, ship.frame(i), DOCTOR + i);
            }
        }
        return new SceneImage(WIDTH, HEIGHT, pixels);
    }

    private void put(int[] pixels, SceneSprite sprite, int index) {
        int x0 = 32 - sprite.originX();
        int y0 = 32 - sprite.originY();
        int start = (ACTORS + (index / 8) * 64) * WIDTH + index % 8 * 64;
        for (int y = 0; y < sprite.height(); y++) {
            if (y0 + y < 0 || y0 + y >= 64) continue;
            for (int x = 0; x < sprite.width(); x++) {
                if (x0 + x < 0 || x0 + x >= 64) continue;
                pixels[start + (y0 + y) * WIDTH + x0 + x] = sprite.image().pixel(x, y);
            }
        }
    }

    void plate(SceneCanvas c, SceneImage image) {
        c.drawRegion(image, (image.width() - c.width()) / 2, 0, c.width(), 224,
                0, 0, c.width(), 224, plain);
    }

    void actor(SceneCanvas c, int id, int x, int y, int facing) {
        c.drawRegion(sheet, id % 8 * 64, ACTORS + id / 8 * 64, 64, 64,
                x - 32, y - 32, 64, 64, facing < 0 ? flip : plain);
    }

    void tails(SceneCanvas c, int x, int y, int time, int facing) {
        actor(c, TAIL + time / 4 % 5, x, y, facing);
        actor(c, TAILS + (time % 124 < 8 ? time / 4 % 2 + 1 : 0), x, y, facing);
    }

    void guest(SceneCanvas c, int row, int frame, int x, int y, int size, SceneDraw style) {
        c.drawRegion(sheet, frame * 64, row * 64, 64, 64, x - size / 2, y - size / 2, size, size, style);
    }

    void miniature(SceneCanvas c, int n, int x, int y, boolean lit, boolean open) {
        c.drawRegion(album, n * 72, lit ? 208 : 144, 72, 64, x - 36, y, 72, 64, open ? lit ? plain : dim : shadow);
    }

    void badge(SceneCanvas c, int n, int x, int y) {
        c.drawRegion(album, n * 64, 272, 64, 64, x - 32, y - 32, 64, 64, plain);
    }

    void letter(SceneCanvas c, int x, int y) {
        c.drawRegion(sheet, 0, DETAILS, 64, 64, x - 32, y - 32, 64, 64, plain);
    }

    void coupling(SceneCanvas c, int x, int y, int facing) {
        c.drawRegion(sheet, 86, DETAILS + 26, 20, 12, x - 10, y - 6, 20, 12, facing < 0 ? flip : plain);
    }

    void beam(SceneCanvas c, int x, int y, int facing, boolean extended) {
        int w = extended ? 165 : 114;
        c.drawRegion(sheet, extended ? 192 : 0, DETAILS + 64, w, 96,
                x - (facing < 0 ? w : 0), y - 79, w, 96, facing < 0 ? flip : plain);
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
        c.drawRegion(sheet, id % 8 * 64, 320 + id / 8 * 64, 64, 64, x - 32, y - 32, 64, 64, plain);
    }

    /** A square of the rope, sampling a complete bead, with no intervening fill batch. */
    void bead(SceneCanvas c, int colour, int x, int y, int radius) {
        c.drawRegion(sheet, colour * 32 + 9, 297, 14, 14,
                x - radius, y - radius, radius * 2, radius * 2, plain);
    }
}
