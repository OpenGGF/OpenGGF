package sonicbros.view;

import com.openggf.mods.scene.SceneBackdrop;
import com.openggf.mods.scene.SceneImage;
import com.openggf.mods.scene.SceneLevelKit;
import com.openggf.mods.scene.SceneRomArt;
import com.openggf.mods.scene.SceneSprite;
import sonicbros.content.Stages;

/**
 * Select-screen portrait and island-carving checks; invoked by TestSuperSonicBrosScene with the
 * real packaged mod and the S3K ROM.
 */
public final class StageArtChecks {
    private StageArtChecks() { }

    public static void check(SceneRomArt rom) {
        robotnikPortraitHasTheEggMobile(new Art(rom));
        narrowSolidPropsKeepTheirWholeHeight();
        iceCapCrystalsAreCutInOnePiece(rom);
    }

    /** The menus' Robotnik is the head in the Egg Mobile, not frame 0's head alone. */
    private static void robotnikPortraitHasTheEggMobile(Art art) {
        SceneSprite head = art.costumed("ship", 0, "robotnik", 0);
        SceneSprite mobile = art.costumed("ship", 5, "robotnik", 0);
        SceneSprite portrait = FighterArt.portraitSprite(art, "robotnik", 0);
        require(portrait.width() >= mobile.width() && portrait.height() >= mobile.height(),
                "the portrait sprite holds the whole Egg Mobile");
        // Every opaque pixel of the ship is in the portrait at the ship's origin.
        int dx = portrait.originX() - mobile.originX();
        int dy = portrait.originY() - mobile.originY();
        int missing = 0;
        for (int y = 0; y < mobile.height(); y++) {
            for (int x = 0; x < mobile.width(); x++) {
                int p = mobile.image().pixel(x, y);
                if ((p >>> 24) != 0 && portrait.image().pixel(x + dx, y + dy) != p) missing++;
            }
        }
        require(missing == 0, "the Egg Mobile is drawn over the head: " + missing + " ship pixels differ");
        // The 32-pixel menu portrait shows the ship: colours only the Egg Mobile frame uses.
        java.util.Set<Integer> headColours = new java.util.HashSet<>();
        for (int p : head.image().pixels()) headColours.add(p);
        java.util.Set<Integer> shipColours = new java.util.HashSet<>();
        for (int p : mobile.image().pixels()) if ((p >>> 24) != 0 && !headColours.contains(p)) shipColours.add(p);
        SceneImage face = art.portrait("robotnik", 0, 32);
        int shipPixels = 0;
        for (int p : face.pixels()) if (shipColours.contains(p)) shipPixels++;
        require(shipPixels > 40, "the select portrait shows the Egg Mobile around his head (" + shipPixels + " pixels)");
    }

    /**
     * A kit whose floor is row 64: a 12-column solid post with see-through edges stands in the
     * middle, a 70-column wall to its right, and a 10-column solid face at the left edge. The post
     * keeps its full height in every column; the wide wall and the edge face keep only their foot.
     */
    private static void narrowSolidPropsKeepTheirWholeHeight() {
        int size = 128;
        int[] px = new int[size * size];
        byte[] solid = new byte[size * size];
        for (int y = 64; y < size; y++) {
            for (int x = 0; x < size; x++) {
                px[y * size + x] = 0xFF806040;
                solid[y * size + x] = SceneLevelKit.SOLID;
            }
        }
        for (int y = 0; y < 64; y++) {
            for (int x = 0; x < 10; x++) px[y * size + x] = 0xFF4060A0;
            for (int x = 30; x < 42; x++) px[y * size + x] = 0xFF4060A0;
            if (y >= 40) for (int x : new int[] {28, 29, 42, 43}) if ((x + y) % 2 == 0) px[y * size + x] = 0xFF4060A0;
            for (int x = 50; x < 120; x++) px[y * size + x] = 0xFF4060A0;
        }
        SceneImage block = new SceneImage(size, size, px);
        SceneLevelKit kit = new SceneLevelKit() {
            @Override public int blockSize() { return size; }
            @Override public int columns() { return 1; }
            @Override public int rows() { return 1; }
            @Override public int blockCount() { return 2; }
            @Override public int block(int column, int row) { return column == 0 && row == 0 ? 1 : 0; }
            @Override public int[] playableArea() { return new int[] {0, 0, size, size}; }
            @Override public SceneImage blockImage(int id) { return block; }
            @Override public byte[] blockSolidity(int id) { return solid; }
            @Override public SceneBackdrop backdrop() { return null; }
            @Override public int[] palette() { return new int[64]; }
        };
        StageCarver carver = new StageCarver(kit);
        int[] keep = carver.keepAbove(0, carver.floorLine(0, 64, 124, 8));
        for (int x = 26; x < 46; x++) {
            require(keep[x] == StageCarver.KEEP_ABOVE, "post column " + x + " keeps the post's height: " + keep[x]);
        }
        for (int x = 50; x < 120; x++) require(keep[x] == StageCarver.WALL_FOOT, "wall column " + x + " keeps its foot");
        for (int x = 0; x < 10; x++) require(keep[x] == StageCarver.WALL_FOOT, "edge face column " + x + " keeps its foot");
    }

    /**
     * IceCap's island carries crystal pillars whose middles are opaque to the top: every column of
     * the island keeps the same height of art, so no crystal is cut into a trimmed middle between
     * full-height edges.
     */
    private static void iceCapCrystalsAreCutInOnePiece(SceneRomArt rom) {
        Stages.Stage ice = null;
        for (Stages.Stage s : new Stages().all()) if (s.name().equals("ICECAP")) ice = s;
        require(ice != null, "the IceCap stage");
        StageCarver carver = new StageCarver(rom.levelKit(ice.zone(), ice.act()));
        int[] floor = carver.floorLine(ice.x(), ice.floorY(), ice.width(), 12);
        int[] keep = carver.keepAbove(ice.x(), floor);
        int pillarColumns = 0;
        for (int i = 0; i < keep.length; i++) {
            require(keep[i] == StageCarver.KEEP_ABOVE, "IceCap column " + i + " keeps the crystals whole: " + keep[i]);
            int run = 0;
            while (run < StageCarver.KEEP_ABOVE && (carver.pixel(ice.x() + i, floor[i] - 1 - run) >>> 24) != 0) run++;
            if (run >= StageCarver.KEEP_ABOVE) pillarColumns++;
        }
        require(pillarColumns > 20, "the IceCap island still stands crystal pillars (" + pillarColumns + " columns)");
    }

    private static void require(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }
}
