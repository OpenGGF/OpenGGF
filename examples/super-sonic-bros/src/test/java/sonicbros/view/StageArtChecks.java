package sonicbros.view;

import com.openggf.mods.scene.SceneBackdrop;
import com.openggf.mods.scene.SceneImage;
import com.openggf.mods.scene.SceneLevelKit;
import com.openggf.mods.scene.SceneRomArt;
import com.openggf.mods.scene.SceneSprite;
import java.util.List;
import sonicbros.content.Roster;
import sonicbros.content.Stages;
import sonicbros.sim.Arena;
import sonicbros.sim.Fighter;
import sonicbros.sim.FighterDef;
import sonicbros.sim.Match;
import sonicbros.sim.Pad;
import sonicbros.sim.Rules;

/**
 * Select-screen portrait and island-carving checks; invoked by {@link StageArtTest} with the S3K ROM.
 */
public final class StageArtChecks {
    private StageArtChecks() { }

    public static void check(SceneRomArt rom) {
        robotnikPortraitHasTheEggMobile(new Art(rom));
        narrowSolidPropsKeepTheirWholeHeight();
        // IceCap's two crystal pillar stacks stand whole on the island (about 130 rows each).
        require(tallestStandingArt(rom, "ICECAP") >= 100, "the IceCap island draws its crystal pillars whole");
        // Mushroom Hill's pulley ratchet is machinery, not scenery: nothing there stands taller
        // than the mushrooms.
        require(tallestStandingArt(rom, "MUSHROOM HILL") < StageCarver.PROP_HEIGHT,
                "the Mushroom Hill island leaves the pulley ratchet out");
        standingArtIsShownWholeOrNotAtAll(rom, "ICECAP");
        standingArtIsShownWholeOrNotAtAll(rom, "MUSHROOM HILL");
        icecapPlatformsBobClearOfThePillars(rom);
        sandopolisSandIsTheTop(rom);
        groundEndsCleanlyOnEveryStage(rom);
        hydrocityFloodsInItsWaterPalette(rom);
        skySanctuarySkyIsUntouched(rom);
    }

    /**
     * Below Hydrocity's water line the island, its platforms and the background are drawn again
     * in Pal_HCZ1_Water: most of their pixels must change colour, or the rising water is invisible.
     */
    private static void hydrocityFloodsInItsWaterPalette(SceneRomArt rom) {
        Stages.Stage stage = null;
        for (Stages.Stage s : new Stages().all()) if (s.name().equals("HYDROCITY")) stage = s;
        require(stage != null, "the HYDROCITY stage");
        StageBuilder.Built built = StageBuilder.build(rom, stage);
        require(built.flood() != null, "Hydrocity has a flood");
        require(changed(built.island(), built.flood().island()) > 0.5, "the flooded island changes colour ("
                + changed(built.island(), built.flood().island()) + ")");
        require(changed(built.backdrop().image(), built.flood().backdrop().image()) > 0.5,
                "the flooded background changes colour (" + changed(built.backdrop().image(), built.flood().backdrop().image()) + ")");
        // Sprites below the line take the water palette too: Sonic's blue turns.
        int blue = 0x2449DB;
        require(built.flood().recolour().colour(blue) != blue, "a fighter's blue changes under water");
        // Obj_HCZWaveSplash's surface frames 1-3 draw something.
        for (int f = 1; f <= 3; f++) {
            SceneImage img = built.flood().surface().frame(f).image();
            require(img.width() >= 32 && changed(img, new SceneImage(img.width(), img.height(), new int[img.width() * img.height()])) > 0,
                    "water surface frame " + f + " draws (" + img.width() + "x" + img.height() + ")");
        }
    }

    /**
     * Sky Sanctuary's sky is drawn as the act has it: no wash over the backdrop, and loading the
     * bouncy clouds' art leaves the backdrop's colours alone. A 0x38001040 wash added for the
     * clouds had turned the whole sky grey-blue.
     */
    private static void skySanctuarySkyIsUntouched(SceneRomArt rom) {
        Stages.Stage stage = null;
        for (Stages.Stage s : new Stages().all()) if (s.name().equals("SKY SANCTUARY")) stage = s;
        require(stage != null, "the SKY SANCTUARY stage");
        require(stage.tint() == 0, "Sky Sanctuary draws its sky without a wash");
        StageBuilder.Built built = StageBuilder.build(rom, stage);
        SceneImage plain = rom.levelKit(stage.zone(), stage.act()).backdrop().image();
        require(changed(plain, built.backdrop().image()) == 0, "the clouds leave the Sky Sanctuary backdrop's colours alone");
    }

    /** The share of {@code a}'s opaque pixels that {@code b} draws in another colour. */
    private static double changed(SceneImage a, SceneImage b) {
        int opaque = 0;
        int diff = 0;
        for (int y = 0; y < a.height(); y++) {
            for (int x = 0; x < a.width(); x++) {
                int p = a.pixel(x, y);
                if ((p >>> 24) == 0) continue;
                opaque++;
                if ((p & 0xFFFFFF) != (b.pixel(x, y) & 0xFFFFFF)) diff++;
            }
        }
        return opaque == 0 ? 0 : diff / (double) opaque;
    }

    /** Every piece a stage draws (island first, then platforms), with its act column. */
    private record Drawn(String what, int levelX, SceneImage image) { }

    private static List<Drawn> pieces(Stages.Stage stage, StageBuilder.Built built) {
        List<Drawn> out = new java.util.ArrayList<>();
        out.add(new Drawn(stage.name() + " island", stage.x(), built.island()));
        for (int i = 0; i < built.platforms().size(); i++) {
            StageBuilder.PlatformArt p = built.platforms().get(i);
            // Zone objects (Marble Garden's rotating platform, Launch Base's shuttle ...) are sprites, not carved.
            if (p.sprites() == null) out.add(new Drawn(stage.name() + " platform " + i, p.levelX(), p.image()));
        }
        return out;
    }

    /**
     * Sandopolis's floor has a striped dune wall behind it in the act, opaque all the way up. The
     * white sand is the top of every Sandopolis piece: nothing is drawn above the floor line. The
     * carver used to keep a nine-row strip of the wall there with its top six rows faded, so each
     * piece wore a band of half-transparent orange stripes.
     */
    private static void sandopolisSandIsTheTop(SceneRomArt rom) {
        Stages.Stage stage = null;
        for (Stages.Stage s : new Stages().all()) if (s.name().equals("SANDOPOLIS")) stage = s;
        require(stage != null, "the SANDOPOLIS stage");
        StageCarver carver = new StageCarver(rom.levelKit(stage.zone(), stage.act()));
        int above = 0;
        for (Drawn d : pieces(stage, StageBuilder.build(rom, stage))) {
            int[] surface = carver.carve(d.levelX(), stage.floorY(), d.image().width(), 12, 1, 1, 0).surface();
            for (int i = 0; i < d.image().width(); i++) {
                for (int r = 0; r < surface[i]; r++) if ((d.image().pixel(i, r) >>> 24) != 0) above++;
            }
        }
        require(above == 0, "Sandopolis draws " + above + " pixels of its dune wall above the sand");
    }

    /**
     * On every stage, the art each island and platform draws above its floor line is clean: fully
     * opaque or not drawn (no half-faded strip of a wall or rail), every drawn pixel joined to the
     * ground through other drawn pixels (8-connected down to the floor row: no loose speck or
     * orphan cluster), and each platform's floor level within {@link StageCarver#LEVEL_FLOOR} rows,
     * since its collision is a flat line (Angel Island's platforms were cut from a hillside sloping
     * 16 rows, so fighters sank into one end).
     */
    private static void groundEndsCleanlyOnEveryStage(SceneRomArt rom) {
        StringBuilder faults = new StringBuilder();
        for (Stages.Stage stage : new Stages().all()) {
            StageCarver carver = new StageCarver(rom.levelKit(stage.zone(), stage.act()));
            List<Drawn> drawn = pieces(stage, StageBuilder.build(rom, stage));
            for (int k = 0; k < drawn.size(); k++) {
                Drawn d = drawn.get(k);
                SceneImage im = d.image();
                int w = im.width();
                int[] surface = carver.carve(d.levelX(), stage.floorY(), w, 12, 1, 1, 0).surface();
                int faded = 0;
                boolean[] grounded = new boolean[w * im.height()];
                java.util.ArrayDeque<int[]> queue = new java.util.ArrayDeque<>();
                for (int i = 0; i < w; i++) {
                    for (int r = surface[i]; r < im.height(); r++) {
                        if ((im.pixel(i, r) >>> 24) == 0) continue;
                        grounded[r * w + i] = true;
                        queue.add(new int[] {i, r});
                    }
                }
                while (!queue.isEmpty()) {
                    int[] at = queue.poll();
                    for (int di = -1; di <= 1; di++) {
                        for (int dr = -1; dr <= 1; dr++) {
                            int ni = at[0] + di;
                            int nr = at[1] + dr;
                            if (ni < 0 || nr < 0 || ni >= w || nr >= im.height() || grounded[nr * w + ni]) continue;
                            if ((im.pixel(ni, nr) >>> 24) == 0) continue;
                            grounded[nr * w + ni] = true;
                            queue.add(new int[] {ni, nr});
                        }
                    }
                }
                int loose = 0;
                for (int i = 0; i < w; i++) {
                    for (int r = 0; r < surface[i]; r++) {
                        int a = im.pixel(i, r) >>> 24;
                        if (a != 0 && a != 255) faded++;
                        if (a != 0 && !grounded[r * w + i]) loose++;
                    }
                }
                if (faded > 0) faults.append(d.what()).append(": ").append(faded).append(" half-faded pixels above the floor\n");
                if (loose > 0) faults.append(d.what()).append(": ").append(loose).append(" loose pixels above the floor\n");
                if (k > 0) {
                    int rise = StageCarver.rise(surface);
                    if (rise > StageCarver.LEVEL_FLOOR) {
                        faults.append(d.what()).append(": floor rises ").append(rise).append(" rows across a flat platform\n");
                    }
                }
            }
        }
        require(faults.isEmpty(), "stage pieces end untidily above their floor:\n" + faults);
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
     * On the named stage's island and every platform, art standing on the ground (above the grass
     * or snow fringe, outside walls trimmed to their foot) is drawn whole or not at all: every
     * opaque act pixel next to a drawn one is drawn too. The carver used to slice IceCap's crystal
     * pillars and Mushroom Hill's pulley ratchet at a fixed height, and platform crops ran through
     * crystals and flowers.
     */
    private static void standingArtIsShownWholeOrNotAtAll(SceneRomArt rom, String name) {
        Stages.Stage stage = null;
        for (Stages.Stage s : new Stages().all()) if (s.name().equals(name)) stage = s;
        require(stage != null, "the " + name + " stage");
        StageCarver carver = new StageCarver(rom.levelKit(stage.zone(), stage.act()));
        StageBuilder.Built built = StageBuilder.build(rom, stage);
        int cut = wholeOrNothing(carver, stage.x(), stage.floorY(), built.island(), name + " island");
        for (int i = 0; i < built.platforms().size(); i++) {
            StageBuilder.PlatformArt p = built.platforms().get(i);
            cut += wholeOrNothing(carver, p.levelX(), stage.floorY(), p.image(), name + " platform " + i);
        }
        require(cut == 0, name + ": " + cut + " drawn pixels of standing art are cut from the rest of it");
    }

    private static int wholeOrNothing(StageCarver carver, int x, int floorY, SceneImage image, String what) {
        int width = image.width();
        int[] floor = carver.floorLine(x, floorY, width, 12);
        int[] keep = carver.keepAbove(x, floor);
        int fringe = carver.fringe(x, floor);
        // The image row of each column's floor depends only on the floor and the art kept above it.
        int[] surface = carver.carve(x, floorY, width, 12, 1, 1, 0).surface();
        int cut = 0;
        for (int i = 0; i < width; i++) {
            if (keep[i] != StageCarver.KEEP_ABOVE) continue;
            for (int d = fringe; d < StageCarver.TALL_PROP_HEIGHT; d++) {
                if (!drawn(image, surface, i, d)) continue;
                int y = floor[i] - 1 - d;
                for (int di = -1; di <= 1; di++) {
                    for (int dy = -1; dy <= 1; dy++) {
                        int ni = i + di;
                        int ny = y + dy;
                        if ((carver.pixel(x + ni, ny) >>> 24) == 0) continue;
                        if (ni < 0 || ni >= width) {
                            cut++;
                            continue;
                        }
                        int nd = floor[ni] - 1 - ny;
                        if (nd < fringe || keep[ni] != StageCarver.KEEP_ABOVE) continue;
                        if (!drawn(image, surface, ni, nd)) cut++;
                    }
                }
            }
        }
        if (cut > 0) System.err.println(what + ": " + cut + " cut pixels");
        return cut;
    }

    /** How many rows above its floor the named stage's island draws art, at most. */
    private static int tallestStandingArt(SceneRomArt rom, String name) {
        Stages.Stage stage = null;
        for (Stages.Stage s : new Stages().all()) if (s.name().equals(name)) stage = s;
        require(stage != null, "the " + name + " stage");
        StageCarver carver = new StageCarver(rom.levelKit(stage.zone(), stage.act()));
        SceneImage image = StageBuilder.build(rom, stage).island();
        int[] surface = carver.carve(stage.x(), stage.floorY(), image.width(), 12, 1, 1, 0).surface();
        int tallest = 0;
        for (int i = 0; i < image.width(); i++) {
            for (int d = 0; d < surface[i]; d++) if (drawn(image, surface, i, d)) tallest = Math.max(tallest, d + 1);
        }
        return tallest;
    }

    /** Whether the image draws column {@code i}'s act pixel {@code d} rows above its floor. */
    private static boolean drawn(SceneImage image, int[] surface, int i, int d) {
        int r = surface[i] - 1 - d;
        return r >= 0 && r < image.height() && (image.pixel(i, r) >>> 24) != 0;
    }

    /**
     * IceCap's two ledges stand outboard of the crystal pillar stacks and bob up and down: no
     * opaque platform pixel touches (or sits next to) opaque island art at any frame of the bob,
     * every fighter's single full jump from the island clears the ledge at its highest, and a
     * fighter that lands on a ledge rides it for whole cycles, its feet on the moving top every
     * frame.
     */
    private static void icecapPlatformsBobClearOfThePillars(SceneRomArt rom) {
        Stages.Stage stage = null;
        for (Stages.Stage s : new Stages().all()) if (s.name().equals("ICECAP")) stage = s;
        require(stage != null, "the ICECAP stage");
        StageBuilder.Built built = StageBuilder.build(rom, stage);
        Arena arena = built.arena();
        require(arena.platforms.size() == 2, "IceCap has two ledges");
        SceneImage island = built.island();
        int ix0 = (int) Math.floor(built.islandX());
        int iy0 = (int) Math.floor(built.islandY());
        double highest = 0;
        for (int i = 0; i < 2; i++) {
            Arena.Platform p = arena.platforms.get(i);
            require(p.motion() instanceof sonicbros.sim.Motion.Sine bob && bob.period() > 0 && bob.ay() > 0 && bob.ax() == 0,
                    "IceCap ledge " + i + " bobs vertically");
            int period = ((sonicbros.sim.Motion.Sine) p.motion()).period();
            StageBuilder.PlatformArt pa = built.platforms().get(i);
            require(pa.image().width() == (int) Math.round(p.x1() - p.x0()), "ledge " + i + " art spans its collision");
            // Neither IceCap ledge may carry stray cut crystal pixels above its snow fringe.
            StageCarver carver = new StageCarver(rom.levelKit(stage.zone(), stage.act()));
            StageCarver.Piece carved = carver.carve(pa.levelX(), stage.floorY(), pa.image().width(), 12, 20, 9,
                    stage.zone() * 57L + i);
            int[] pFloor = carver.floorLine(pa.levelX(), stage.floorY(), pa.image().width(), 12);
            int pFringe = carver.fringe(pa.levelX(), pFloor);
            int stray = 0;
            for (int x = 0; x < pa.image().width(); x++) {
                for (int d = pFringe; d < carved.surface()[x]; d++) {
                    if (drawn(pa.image(), carved.surface(), x, d)) stray++;
                }
            }
            require(stray == 0, "IceCap ledge " + i + " has stray cut pixels above its snow fringe (" + stray
                    + " at levelX=" + pa.levelX() + ")");
            int touching = 0;
            for (long f = 0; f < period; f++) {
                highest = Math.min(highest, p.top(f));
                int ax = (int) Math.floor(p.left(f) + pa.offsetX());
                int ay = (int) Math.floor(p.top(f) + pa.offsetY());
                for (int y = 0; y < pa.image().height(); y++) {
                    for (int x = 0; x < pa.image().width(); x++) {
                        if ((pa.image().pixel(x, y) >>> 24) == 0) continue;
                        for (int dy = -1; dy <= 1; dy++) {
                            for (int dx = -1; dx <= 1; dx++) {
                                int u = ax + x + dx - ix0;
                                int v = ay + y + dy - iy0;
                                if (u >= 0 && v >= 0 && u < island.width() && v < island.height()
                                        && (island.pixel(u, v) >>> 24) != 0) touching++;
                            }
                        }
                    }
                }
            }
            require(touching == 0, "IceCap ledge " + i + " touches island art during its bob (" + touching + ")");
        }
        Roster roster = new Roster();
        for (FighterDef def : roster.all()) {
            Match m = new Match(new Rules(), arena, List.of(new Match.Entrant(def, 0, 0, 0),
                    new Match.Entrant(roster.byId("sonic"), 0, 1, 0)), 1);
            Pad[] idle = {Pad.none(), Pad.none()};
            while (m.frame == 0) m.step(idle);
            Fighter f = m.fighters.get(0);
            double floor = arena.surfaceAt(0);
            f.x = 0;
            f.y = floor;
            double apex = floor;
            Pad[] pads = {new Pad(Pad.JUMP, Pad.JUMP), Pad.none()};
            for (int t = 0; t < 90; t++) {
                m.step(pads);
                pads[0] = new Pad(Pad.JUMP, 0);
                apex = Math.min(apex, f.y);
            }
            require(apex <= highest - 4, def.id + "'s full jump (" + (floor - apex)
                    + " px) clears the IceCap ledges at their highest (top " + highest + ")");
        }
        for (int i = 0; i < 2; i++) {
            Arena.Platform p = arena.platforms.get(i);
            Match m = new Match(new Rules(), arena, List.of(new Match.Entrant(roster.byId("sonic"), 0, 0, 0),
                    new Match.Entrant(roster.byId("knuckles"), 0, 1, 0)), 1);
            Pad[] idle = {Pad.none(), Pad.none()};
            while (m.frame == 0) m.step(idle);
            Fighter f = m.fighters.get(0);
            double cx = (p.x0() + p.x1()) / 2;
            f.x = cx;
            f.y = p.top(m.frame) - 24;
            f.vy = 0;
            f.ground = -1;
            f.state = Fighter.State.AIR;
            for (int t = 0; t < 60 && f.ground != i + 1; t++) m.step(idle);
            require(f.ground == i + 1, "a fighter dropped onto IceCap ledge " + i + " lands on it");
            for (int t = 0; t < 2 * ((sonicbros.sim.Motion.Sine) p.motion()).period(); t++) {
                m.step(idle);
                require(f.ground == i + 1 && f.y == p.top(m.frame) && f.x == cx,
                        "the fighter rides IceCap ledge " + i + " at frame " + m.frame + ": y " + f.y + " top "
                                + p.top(m.frame) + " x " + f.x + " ground " + f.ground);
            }
        }
    }

    private static void require(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }
}
