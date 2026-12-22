package threeislands.art;

import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneDraw;
import com.openggf.mods.scene.SceneSprite;
import com.openggf.mods.scene.SceneSpriteSet;
import com.openggf.mods.scene.art.SpriteComposition;
import java.util.ArrayList;
import java.util.List;
import threeislands.core.EnemyKind;
import threeislands.core.HeroId;
import threeislands.core.Kinds;

/**
 * Draws foes standing on (or hovering over) a floor. Badniks cycle their ROM frames; the big
 * Sonic 3 &amp; Knuckles bosses are assembled from several ROM sprites at the child offsets their
 * objects use. Those layouts follow Slay the Robotnik's {@code EnemyVisuals}, which cites the
 * disassembly child tables for each (ChildObjDat entries and the objects' offsets).
 */
public final class EnemyArt {
    /** One sprite of a multi-part foe, offset from the foe's origin. */
    private record Part(SceneSprite sprite, float dx, float dy, boolean flip) {
    }

    private final Art art;
    private final Heroes heroes;

    public EnemyArt(Art art, Heroes heroes) {
        this.art = art;
        this.heroes = heroes;
    }

    /** Playable hero represented by {@code kind} when it uses a character sprite sheet, or null for badniks/machines. */
    public static HeroId playableHero(EnemyKind kind) {
        if (kind != null && kind.art.equals("s3k:knuckles")) return HeroId.KNUCKLES;
        return null;
    }

    /** True when {@code kind} is rendered from a playable character's ROM sprite sheet (e.g. rival Knuckles). */
    public static boolean isPlayableSprite(EnemyKind kind) {
        return playableHero(kind) != null;
    }

    /** True when every sprite this foe needs decoded. */
    public boolean available(EnemyKind kind) {
        HeroId hero = playableHero(kind);
        if (hero != null) return heroes.available("s3k", hero);
        return !parts(kind, 0).isEmpty();
    }

    /** Loads every sprite set a foe uses (called while a loading screen is up). */
    public void preload(EnemyKind kind) {
        parts(kind, 0);
    }

    /**
     * Draws {@code kind} facing left with its lowest pixel on {@code floorY}; fliers hover
     * a little higher. Returns the drawn height in pixels (for cursors and numbers).
     */
    public int draw(SceneCanvas canvas, EnemyKind kind, double x, double floorY, long ticks, SceneDraw style) {
        return draw(canvas, kind, x, floorY, ticks, style, Heroes.IDLE);
    }

    /**
     * Draws {@code kind} using {@code pose} when it is a playable-character sprite (such as
     * {@link Heroes#HURT} on a rival hit); badniks and machines ignore {@code pose}.
     */
    public int draw(SceneCanvas canvas, EnemyKind kind, double x, double floorY, long ticks, SceneDraw style, int pose) {
        HeroId hero = playableHero(kind);
        if (hero != null) {
            heroes.draw(canvas, "s3k", hero, pose, x, floorY, true, ticks, style, -1);
            return 40;
        }
        SpriteComposition.Placement placed = placement(kind, x, floorY, ticks, style);
        if (placed == null) {
            // A missing game: draw an outline so the battle still reads.
            double hover = hover(kind, ticks);
            canvas.fill((int) x - 12, (int) (floorY - 28 - hover), 24, 28, 0x80FFFFFF);
            return 28;
        }
        placed.draw(canvas);
        return (int) (floorY - placed.bounds().top());
    }

    /**
     * Draws the Convergence Engine during its multi-stage defeat finale: panicking inside the
     * shell while explosions build ({@code breakupTicks < 0}), then splitting into falling
     * ROM machine parts as Eggman ejects in the Egg Mobile ({@code s3k:ship_lbz} frame 5,
     * defeated head frame 3, thruster flame frame 6) and flees off the upper-right edge.
     */
    public int drawConvergenceFinale(SceneCanvas canvas, double x, double floorY, long ticks,
            int dyingTicks, int breakupTicks, SceneDraw style) {
        float baseOriginY = (float) (floorY - 8.0 - restBottom(EnemyKind.CONVERGENCE_ENGINE));
        if (breakupTicks < 0) {
            // Intact machine with Robotnik panicking (frame 2) or defeated (frame 3) in the cockpit.
            int headFrame = dyingTicks >= 110 ? 3 : 2;
            List<Part> parts = bigArmParts(ticks, headFrame);
            if (parts.isEmpty()) return 120;
            var composition = new SpriteComposition(parts.stream().map(p -> new SpriteComposition.Part(
                    p.sprite(), p.dx(), p.dy(), p.flip())).toList());
            SpriteComposition.Placement placed = composition.place(
                    (float) x, baseOriginY, style.withFlipX(false).withFlipY(false));
            placed.draw(canvas);
            return (int) (floorY - placed.bounds().top());
        }
        // Phase: machine parts break apart and sink below the floor under gravity.
        double t = breakupTicks;
        float pieceAlpha = breakupTicks <= 44 ? 1f : Math.max(0f, 1f - (breakupTicks - 44) / 18f);
        SceneDraw pieceStyle = style.withAlpha(pieceAlpha).withFlipX(false).withFlipY(false);
        if (pieceAlpha > 0f) {
            // {frame, restDx, restDy, vx, vy, gravity}
            double[][] pieces = {
                {1,   0,   -0x18, -0.9, -2.1, 0.16}, // dome spikes
                {0,   0xC, -0x14,  0.2, -0.4, 0.13}, // armored torso
                {3,   0x21, 0x0B,  1.1, -1.1, 0.15}, // upper arm
                {2,   0x14, 0x22,  0.7, -0.5, 0.16}, // elbow
                {4,  -0x16, 0x20, -1.1, -0.8, 0.15}, // forearm
                {8,  -0x36, 0x20, -1.7, -1.4, 0.16}, // claw
            };
            SceneSpriteSet boss = art.sprites("s3k:lbz_boss2");
            if (boss != null) {
                for (double[] p : pieces) {
                    int frame = (int) p[0];
                    if (frame >= boss.frameCount()) continue;
                    SceneSprite sprite = boss.frame(frame);
                    if (sprite == null) continue;
                    double px = x + p[1] + p[3] * t;
                    double py = baseOriginY + p[2] + p[4] * t + 0.5 * p[5] * t * t;
                    if (py - sprite.height() < canvas.height() + 16) {
                        canvas.draw(sprite, (float) px, (float) py, pieceStyle);
                    }
                }
            }
        }
        // Eggman ejecting in the standalone Egg Mobile (Map_RobotnikShip frame 5 + defeated head 3 + flame 6).
        SceneSpriteSet ship = art.sprites("s3k:ship_lbz");
        if (ship != null && ship.frameCount() > 6) {
            boolean fleeing = breakupTicks >= 16;
            double eggX;
            double eggY;
            if (!fleeing) {
                eggX = x;
                eggY = Math.max(54.0, baseOriginY - 2.0 * t + 0.04 * t * t);
            } else {
                double u = breakupTicks - 16;
                eggX = x + 1.4 * u + 0.14 * u * u;
                eggY = Math.max(54.0, baseOriginY - 21.8 - 0.12 * u);
            }
            if (eggX < canvas.width() + 48 && eggY > -48) {
                SceneDraw shipDraw = SceneDraw.plain().withFlipX(fleeing);
                if (fleeing) {
                    SceneSprite flame = ship.frame(6);
                    if (flame != null) canvas.draw(flame, (float) (eggX - 0x1E), (float) eggY, shipDraw);
                }
                SceneSprite head = ship.frame(3);
                if (head != null) canvas.draw(head, (float) eggX, (float) (eggY - 0x1C), shipDraw);
                SceneSprite hull = ship.frame(5);
                if (hull != null) canvas.draw(hull, (float) eggX, (float) eggY, shipDraw);
            }
        }
        return 120;
    }

    private List<Part> bigArmParts(long ticks, int headFrame) {
        List<Part> parts = new ArrayList<>();
        // Obj_LBZFinalBoss2: Robotnik's cockpit (ship 8) on the arm's shoulder (1, 0), the
        // upper arm (3, 2) and the claw (4-7 forearm, 8-$B tip) cycling its grab.
        if (headFrame < 2 && ticks % 2 == 0) add(parts, "s3k:lbz_boss2_l0", 0xC, 0x38, -0x14, false);
        add(parts, "s3k:lbz_boss2", 1, 0, -0x18, false);
        add(parts, "s3k:ship_lbz", headFrame, 0, -0x1C, false);
        add(parts, "s3k:ship_lbz", 8, 0, 0, false);
        add(parts, "s3k:lbz_boss2", 0, 0xC, -0x14, false);
        int[] tip = {8, 9, 0xA, 9, 8, 0xB};
        int[] fore = {4, 5, 6, 5, 4, 7};
        int step = headFrame >= 2 ? 0 : (int) ((ticks / 10) % 6);
        add(parts, "s3k:lbz_boss2", 3, 0x21, 0xB, false);
        add(parts, "s3k:lbz_boss2", tip[step], -0x36, 0x20, false);
        add(parts, "s3k:lbz_boss2", 2, 0x14, 0x22, false);
        add(parts, "s3k:lbz_boss2", fore[step], -0x16, 0x20, false);
        return parts;
    }

    /**
     * Where {@code kind} draws at {@code ticks} with its floor at ({@code x}, {@code floorY}):
     * the screen bounds of every sprite it would emit, or null when its art is missing or it is
     * drawn as a hero.
     */
    public SpriteComposition.Bounds bounds(EnemyKind kind, double x, double floorY, long ticks) {
        if (kind.art.equals("s3k:knuckles")) return null;
        SpriteComposition.Placement placed = placement(kind, x, floorY, ticks, SceneDraw.plain());
        return placed == null ? null : placed.bounds();
    }

    /** Ticks covering every animation a foe runs: hover, claw and blink cycles all repeat within it. */
    public static final int CYCLE = 360;

    /**
     * The most {@code kind} rises above its floor over a whole {@link #CYCLE}, hover included
     * (0 while its art is not decoded).
     */
    public int reach(EnemyKind kind) {
        Integer known = reach.get(kind);
        if (known != null) return known;
        if (kind.art.equals("s3k:knuckles")) return 40;
        float most = 0;
        for (int t = 0; t < CYCLE; t++) {
            SpriteComposition.Bounds b = bounds(kind, 0, 0, t);
            if (b == null) return 0;
            most = Math.max(most, -b.top());
        }
        int value = (int) Math.ceil(most);
        reach.put(kind, value);
        return value;
    }

    private final java.util.Map<EnemyKind, Integer> reach = new java.util.EnumMap<>(EnemyKind.class);
    private final java.util.Map<EnemyKind, Float> restBottom = new java.util.EnumMap<>(EnemyKind.class);

    private static double hover(EnemyKind kind, long ticks) {
        // Badniks float clear of the floor; a boss is heavy, so it only bobs gently, keeping the
        // largest ones below the turn strip (BattleScreen.CEILING) at the ROM's own size.
        if (kind.motion == Kinds.FLY) return (kind.boss ? 8 : 26) + Math.sin(ticks / 18.0) * (kind.boss ? 2 : 3);
        if (kind.motion == Kinds.HOP) return Math.abs(Math.sin(ticks / 14.0)) * 6;
        return 0;
    }

    /**
     * Deepest local bottom pixel of {@code kind} across its full animation cycle. Pinning
     * {@code originY} to this constant baseline keeps the foe's body rock-steady instead of
     * jittering vertically whenever a limb, jet or orbiting orb shifts the frame's bottom edge.
     */
    private float restBottom(EnemyKind kind) {
        Float known = restBottom.get(kind);
        if (known != null) return known;
        float deepest = Float.NEGATIVE_INFINITY;
        for (int t = 0; t < CYCLE; t++) {
            List<Part> frameParts = parts(kind, t);
            if (frameParts.isEmpty()) return 0f;
            var comp = new SpriteComposition(frameParts.stream().map(p -> new SpriteComposition.Part(
                    p.sprite(), p.dx(), p.dy(), p.flip())).toList());
            deepest = Math.max(deepest, comp.bounds().bottom());
        }
        float value = Float.isFinite(deepest) ? deepest : 0f;
        restBottom.put(kind, value);
        return value;
    }

    private SpriteComposition.Placement placement(EnemyKind kind, double x, double floorY, long ticks, SceneDraw style) {
        List<Part> parts = parts(kind, ticks);
        if (parts.isEmpty()) return null;
        float scale = kind.scale / 100f;
        var composition = new SpriteComposition(parts.stream().map(p -> new SpriteComposition.Part(
                p.sprite(), p.dx(), p.dy(), p.flip())).toList());
        float originY = (float) (floorY - hover(kind, ticks) - restBottom(kind) * scale);
        // Recipes own their facing; the caller's tint/flash remains local styling.
        return composition.place((float) x, originY, style.withScale(scale).withFlipX(false).withFlipY(false));
    }

    private List<Part> parts(EnemyKind kind, long ticks) {
        List<Part> parts = new ArrayList<>();
        switch (kind.art) {
            case "boss:flame_craft" -> {
                // Obj_AIZEndBoss: Robotnik's head and cockpit (ship frame 8) above the body (0),
                // two arms (1 and $2A) and their propellers (4..6).
                add(parts, "s3k:ship_aiz", (ticks / 6) % 2 == 0 ? 0 : 1, 0, -0x14 - 0x1C, false);
                add(parts, "s3k:ship_aiz", 8, 0, -0x14, false);
                add(parts, "s3k:aiz_end_boss", 0, 0, 0, false);
                add(parts, "s3k:aiz_end_boss", 1, 0x14, -4, false);
                add(parts, "s3k:aiz_end_boss", 0x2A, -0x14, -4, false);
                int prop = 4 + (int) ((ticks / 3) % 3);
                add(parts, "s3k:aiz_end_boss", prop, 0x14 - 0x1C, -4, false);
                add(parts, "s3k:aiz_end_boss", prop, -0x14 + 0x1C, -4, true);
            }
            case "boss:screw_mobile" -> {
                // Obj_HCZEndBoss: Egg Mobile with the screw (2-5), its housing (1) and depth charges (6).
                add(parts, "s3k:ship_hcz", (ticks / 6) % 2 == 0 ? 0 : 1, 0, -0x10, false);
                add(parts, "s3k:hcz_end_boss", 6, 0x23, 0x12, false);
                add(parts, "s3k:ship_hcz", 5, 0, 0xC, false);
                add(parts, "s3k:hcz_end_boss", 2 + (int) ((ticks / 2) % 4), 0, 0x24, false);
                add(parts, "s3k:hcz_end_boss", 1, 0, 0x1C, false);
                add(parts, "s3k:hcz_end_boss", 6, 0x1B, 0xA, false);
                add(parts, "s3k:hcz_end_boss", 6, 0x13, 0xA, false);
                add(parts, "s3k:hcz_end_boss", 0, 0, 0, false);
            }
            case "boss:beam_rocket" -> {
                // Obj_LBZFinalBoss1: the orbiting orb (frames $C-$E), Robotnik in cockpit $C,
                // the rocket body (1, 0) and its nose (2).
                double a = ticks * Math.PI * 2 / 256;
                int[] orb = {0xC, 0xD, 0xE, 0xD, 0xC};
                add(parts, "s3k:lbz_boss1", orb[(int) ((ticks / 2) % 5)], (float) Math.sin(a) * 32,
                        -0x14 + (float) Math.cos(a) * 32, false);
                add(parts, "s3k:ship_lbz", (ticks / 6) % 2 == 0 ? 0 : 1, 0, -0x1C, false);
                add(parts, "s3k:ship_lbz", 0xC, 0, 0, false);
                add(parts, "s3k:lbz_boss1", 1, 0, 0x34, false);
                add(parts, "s3k:lbz_boss1", 0, 0, 8, false);
                add(parts, "s3k:lbz_boss1", 2, 0, -0x14, false);
            }
            case "boss:big_arm" -> parts.addAll(bigArmParts(ticks, (ticks / 6) % 2 == 0 ? 0 : 1));
            case "boss:egg_robo" -> {
                // ChildObjDat_919D0: gun arm (2) at (-$1C,-4) and legs (4-6) at (-$C,$1C) behind
                // the body, which alternates 1/3 (backpack flame).
                double phase = ticks * Math.PI * 2 / 126;
                int legs = Math.cos(phase) > 0.2 ? 6 : Math.cos(phase) < -0.2 ? 4 : 5;
                add(parts, "s3k:egg_robo", 2, -0x1C, -4, false);
                add(parts, "s3k:egg_robo", legs, -0xC, 0x1C, false);
                add(parts, "s3k:egg_robo", ticks % 2 == 0 ? 1 : 3, 0, 0, false);
            }
            default -> {
                int[] frames = kind.frameList();
                int frame = frames[(int) ((ticks / Math.max(1, kind.ticks)) % frames.length)];
                add(parts, kind.art, frame, 0, 0, false);
            }
        }
        return parts;
    }

    private void add(List<Part> parts, String key, int frame, float dx, float dy, boolean flip) {
        SceneSpriteSet set = art.sprites(key);
        if (set == null || frame < 0 || frame >= set.frameCount()) return;
        SceneSprite sprite = set.frame(frame);
        if (sprite != null && sprite.width() > 1) parts.add(new Part(sprite, dx, dy, flip));
    }
}
