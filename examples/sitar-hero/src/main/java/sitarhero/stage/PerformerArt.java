package sitarhero.stage;

import com.openggf.mods.scene.*;
import java.util.ArrayList;
import java.util.List;
import sitarhero.model.Role;

/**
 * One performer: native ROM body, arms and hands cut out around an original instrument prop.
 *
 * <p>{@link #notePlayed} starts a short gesture; the scene calls it only for judged
 * successful notes (or, on the title, for rehearsal noodles on a separate instance).
 * {@link #draw} places the figure by its native origin; {@link #footOffset} says how far
 * below that origin the lowest native pixel sits, so a stage can stand it on a floor.
 * Instrument props are new pixel art drawn here; every character pixel comes from the ROM.
 */
public final class PerformerArt {
    private record Layer(SceneSpriteSet set, int frame, int x, int y) { }
    private final List<Layer> layers = new ArrayList<>();
    private SceneSpriteSet character;
    private SceneSpriteSet tails;
    private final String performer;
    private final String game;
    private final PerformerMotion motion = new PerformerMotion();
    private PerformerRig rig;
    private SceneSprite glove;
    private int footOffset = Integer.MIN_VALUE;

    public PerformerArt(SceneRomArt rom, String performer) {
        this.performer = performer;
        game = rom.gameId();
        switch (performer) {
            case "sonic", "tails", "knuckles" -> {
                character = rom.character(performer);
                if (performer.equals("tails")) tails = rom.characterAccessory("tails");
            }
            case "robotnik" -> robotnik(rom);
            case "silver-sonic" -> {
                int[] palette = s2Palette(rom, 0x12); // PalPtr_DEZ, native Silver Sonic line 1
                layers.add(new Layer(rom.sprites(RomSpriteRequest.of(0x8BE12,
                        RomSpriteRequest.Compression.NEMESIS, 0x39E68, 1), palette), 5, 0, 0));
            }
            case "mecha-sonic" -> {
                int[] palette = s3Palette(rom, 0x0A973C);
                System.arraycopy(rom.palette(0x07D850, 16), 0, palette, 16, 16); // Pal_SSZGHZMisc
                layers.add(new Layer(rom.sprites(RomSpriteRequest.streamed(0x175A9E, 0x56E0,
                        0x1853AA, 0x185852, RomSpriteRequest.DplcLayout.OBJECT, 1), palette), 10, 0, 0));
            }
            case "egg-robo" -> {
                SceneSpriteSet set = rom.sprites(RomSpriteRequest.of(0x17B17E,
                        RomSpriteRequest.Compression.KOSINSKI_MODULED, 0x184F34, 0), s3Palette(rom, 0x0A973C));
                // Frame 1 includes the head, torso and glove; frame 2 is the gun.
                // The instrument replaces the gun, while native legs remain separate.
                layers.add(new Layer(set, 4, -0xC, 0x10));
                layers.add(new Layer(set, 1, 0, 0));
            }
            default -> throw new IllegalArgumentException("Unknown performer: " + performer);
        }
    }

    private void robotnik(SceneRomArt rom) {
        switch (rom.gameId()) {
            case "s1" -> layers.add(new Layer(rom.sprites(RomSpriteRequest.of(0x5E4CE,
                    RomSpriteRequest.Compression.NEMESIS, 0x01A1E4, 0), rom.characterPalette("sonic")), 0, 0, 0));
            case "s2" -> {
                int[] palette = s2Palette(rom, 0x0A); // PalPtr_WFZ + Pal_SonicTails
                // WFZ Robotnik composes three native banks at VRAM $500/$518/$564.
                int[] art = {0x8E886, 0x8EA5A, 0x8EE52};
                int[] offset = {0x500, 0x518, 0x564};
                for (int i = 0; i < art.length; i++) layers.add(new Layer(rom.sprites(
                        RomSpriteRequest.of(art[i], RomSpriteRequest.Compression.NEMESIS, 0x3D0EE, 0)
                                .withTileOffset(offset[i]), palette), 0, 0, 0));
            }
            default -> {
                int[] palette = s3Palette(rom, 0x0A8B7C);
                SceneSpriteSet ship = rom.sprites(RomSpriteRequest.of(0x0D771E,
                        RomSpriteRequest.Compression.NEMESIS, 0x06820C, 0), palette);
                // Child1_MakeRoboHead (sonic3k.asm:136733-136736) seats Robotnik at (0,-$1C) from his ship,
                // and the ship draws in front: he sits inside the glass dome, the rim across his chest.
                layers.add(new Layer(ship, 2, 0, SHIP_Y + SEAT_DY));
                layers.add(new Layer(ship, 5, 0, SHIP_Y));
                // The seated pose has no hands; FBZ Robotnik Stand frame 0 holds a native glove.
                glove = glove(rom.sprites(RomSpriteRequest.of(0x0D7EEC,
                        RomSpriteRequest.Compression.NEMESIS, 0x06847C, 0), palette).frame(0));
            }
        }
    }

    /**
     * In the Eggmobile the harp stands clear of his face on the right, low enough that its top
     * is level with the dome's, so it reaches no higher than the ship into a portrait's caption;
     * the synth and bongos sit {@link #seatDrop} rows below the bottom of his chest, showing his
     * mouth and collar above them, and the sitar lower still so its neck passes under his moustache.
     */
    static final int HARP_DX = 10;
    static int seatDrop(Role role) { return role == Role.SITAR ? 6 : role == Role.HARP ? 8 : 4; }

    /** Clear columns left between the hovering ship's harp and the right edge of its area. */
    static final int EDGE_SPARE = 3;

    /**
     * The rightmost column this performer and {@code role}'s prop draw, relative to the native origin
     * (key flashes and rings stay inside the prop).
     */
    public int rightExtent(Role role) {
        SceneImage body = rig().pixels.body().image();
        int right = -1;
        for (int col = body.width() - 1; col >= 0 && right < 0; col--)
            for (int row = 0; row < body.height(); row++) if (body.pixel(col, row) >>> 24 != 0) { right = col; break; }
        int prop = switch (role) { case BONGOS -> 22; case SYNTH -> 29; case HARP -> 32; case SITAR -> 16; };
        return Math.max(right - rig().pixels.body().originX(), prop + (hovers() && role == Role.HARP ? HARP_DX : 0));
    }

    /**
     * The origin column to draw at so the hovering ship's harp, pushed {@link #HARP_DX} right of its
     * pilot, ends {@link #EDGE_SPARE} columns inside {@code edge} (the first column past the area):
     * {@code x} itself when it already fits. Standing performers keep their place.
     */
    public int fitLeftOf(int x, int edge, Role role) {
        return hovers() ? Math.min(x, edge - 1 - EDGE_SPARE - rightExtent(role)) : x;
    }

    /** The Eggmobile's mapping origin below the performer's, and Robotnik's seat above the ship's. */
    static final int SHIP_Y = 8, SEAT_DY = -0x1C;

    /**
     * The clasped front glove of FBZ Robotnik Stand frame 0 (columns -5..1, rows -8..-3 from its
     * origin), keeping only the glove's white and blue-grey pixels, with its origin top centre.
     */
    private static SceneSprite glove(SceneSprite stand) {
        SceneImage cut = stand.image().crop(stand.originX() - 5, stand.originY() - 8, 7, 6);
        int[] pixels = cut.pixels();
        for (int i = 0; i < pixels.length; i++) {
            int p = pixels[i], r = p >> 16 & 255, b = p & 255;
            if (p >>> 24 == 0 || b < r || b <= 0x60) pixels[i] = 0;
        }
        return new SceneSprite(new SceneImage(7, 6, pixels), 3, 0);
    }

    private static int[] s3Palette(SceneRomArt rom, int zone) {
        int[] palette = new int[64];
        System.arraycopy(rom.palette(0x0A8A3C, 16), 0, palette, 0, 16);
        System.arraycopy(rom.palette(zone, 48), 0, palette, 16, 48);
        return palette;
    }
    private static int[] s2Palette(SceneRomArt rom, int id) {
        byte[] pointer = rom.read(0x2782 + id * 8, 4);
        int address = (pointer[1] & 255) << 16 | (pointer[2] & 255) << 8 | pointer[3] & 255;
        int[] palette = new int[64];
        System.arraycopy(rom.palette(0x29E2, 16), 0, palette, 0, 16);
        System.arraycopy(rom.palette(address, 48), 0, palette, 16, 48);
        return palette;
    }

    /** Called only for a judged note-on, including HOPO, chord and direct-drum hits. */
    public void notePlayed(Role role, int lanes, long ticks) { motion.notePlayed(role, lanes, ticks); }

    /**
     * Rows from the native origin down to the lowest native pixel of the resting figure
     * (body, arms and native feet; not the prop). Stand a performer on floor row {@code f}
     * by drawing it at {@code y = f - footOffset()}; hovering performers add their own lift.
     */
    public int footOffset() {
        if (footOffset == Integer.MIN_VALUE) {
            PerformerRig built = rig();
            int lowest = lowestRow(built.pixels.body().image()) - built.pixels.body().originY();
            for (var limb : built.pixels.limbs()) {
                int row = lowestRow(limb.nativePart.image());
                if (row >= 0) lowest = Math.max(lowest, limb.y + row - limb.nativePart.originY());
            }
            footOffset = lowest;
        }
        return footOffset;
    }

    /** True for the S3K Eggmobile, which floats above the stage rather than standing on it. */
    public boolean hovers() { return performer.equals("robotnik") && game.equals("s3k"); }

    /** Rows from the hovering ship's lowest pixel to a portrait's stage line: one clear row between. */
    static final int PORTRAIT_HOVER = 2;

    /**
     * A preview portrait standing on a 96-wide stage line at row {@code lineY}, under a caption that
     * {@code caption} draws. Standing performers draw the caption first. The hovering ship sinks to
     * {@link #PORTRAIT_HOVER} rows above the line, as low as it goes, and its caption is drawn after
     * the art ({@code caption.accept(true)}) so it stays readable where the dome still reaches it.
     */
    public void portrait(SceneCanvas c, int x, int lineY, int lineColor, long now, Role role, int lift,
                         java.util.function.Consumer<Boolean> caption) {
        if (!hovers()) caption.accept(false);
        c.fill(x - 48, lineY, 96, 3, lineColor);
        draw(c, x, lineY - footOffset() + (hovers() ? -PORTRAIT_HOVER : 0) + lift, now, role, false);
        if (hovers()) caption.accept(true);
    }

    private static int lowestRow(SceneImage image) {
        for (int y = image.height() - 1; y >= 0; y--)
            for (int x = 0; x < image.width(); x++) if ((image.pixel(x, y) >>> 24) != 0) return y;
        return -1;
    }

    private PerformerRig rig() {
        if (rig == null) {
            List<PerformerCutout.Positioned> pose = new ArrayList<>();
            if (character != null) {
                int[] frames = character.animationFrames(5);
                int frame = frames.length == 0 ? 0 : frames[0];
                pose.add(new PerformerCutout.Positioned(character.frame(frame), 0, 0));
            }
            for (Layer layer : layers) pose.add(new PerformerCutout.Positioned(layer.set().frame(layer.frame()), layer.x(), layer.y()));
            rig = PerformerRig.of(pose, performer, game);
        }
        return rig;
    }

    /**
     * Draws the performer with its native origin at (x, y) holding {@code role}'s prop.
     * {@code playing=false} (menus, pause, previews) clears pending gestures so a resumed
     * song never replays an old strike.
     */
    public void draw(SceneCanvas c, int x, int y, long ticks, Role role, boolean playing) {
        motion.beginDraw(ticks, playing);
        PerformerRig rig = rig();
        // Standing figures keep their feet planted; only the floating Eggmobile drifts.
        int bob = hovers() && ticks % 120 < 60 ? -1 : 0;
        SceneDraw style = SceneDraw.plain();
        // Obj_Tails_Tail_AniSelection: native standing tail frames $22..$26
        // share the body's origin; mapping frame zero is a transparent placeholder.
        if (tails != null) c.draw(tails.frame(0x22 + (int) (ticks / 8 % 5)), x, y + bob, style);
        c.draw(rig.pixels.body(), x, y + bob, style);
        if (rig.foot) {
            var foot = rig.pixels.limbs().get(rig.armCount);
            int kick = role == Role.BONGOS ? Math.max(0, motion.stroke(role, 16, ticks)) : 0;
            c.draw(foot.turn(0), x + foot.x, y + bob + foot.y + kick / 2, style);
        }
        int propX = hovers() && role == Role.HARP ? x + HARP_DX : x;
        int contactY = y + bob + rig.contactY + (hovers() ? seatDrop(role) : 0);
        // The kick pedal rests on the performer's own floor row, under its feet.
        int pedalY = y + bob + footOffset() - 3;
        instrument(c, propX, contactY - 3, pedalY, role, rig.pixels.body(), y + bob);
        if (role == Role.SYNTH) for (int lane = 0; lane < 5; lane++) {
            if (motion.age(role, 1 << lane, ticks) < 4) c.fill(x - 21 + lane * 10, contactY + 4, 5, 3, 0xFF9DE6FF);
        }
        if (glove != null) gloves(c, propX, contactY, role, ticks);
        for (int hand = 0; hand < rig.armCount; hand++) {
            var limb = rig.pixels.limbs().get(hand);
            int lanes = role == Role.BONGOS && rig.armCount > 1 ? (hand == 0 ? 5 : 10)
                    : role == Role.BONGOS ? 15 : role == Role.SYNTH && rig.armCount > 1 ? (hand == 0 ? 7 : 28) : 31;
            int stroke = motion.stroke(role, lanes, ticks);
            int turn = hand == 0 ? -stroke : stroke;
            if (role == Role.BONGOS && rig.armCount == 1
                    && motion.age(role, 10, ticks) < motion.age(role, 5, ticks)) turn = stroke;
            int dx = role == Role.HARP ? (hand == 0 ? 2 : 0) : 0;
            int dy = role == Role.SITAR || role == Role.HARP ? stroke / 2 : stroke;
            c.draw(limb.turn(Integer.signum(turn)), x + limb.x + dx, y + bob + limb.y + dy, style);
        }
        accents(c, propX, contactY, pedalY, role, ticks);
    }

    /**
     * The seated Eggmobile pilot's native gloves, one per hand, resting on the prop over the rim
     * and dropping with each judged stroke: {x, y from the contact row, lanes} per hand.
     */
    private void gloves(SceneCanvas c, int x, int contactY, Role role, long ticks) {
        int[][] hands = switch (role) {
            case SYNTH -> new int[][] {{-13, -3, 7}, {13, -3, 28}};
            case BONGOS -> new int[][] {{-13, -4, 5}, {12, -4, 10}};
            case HARP -> new int[][] {{12, -10, 31}, {20, -4, 31}};
            default -> new int[][] {{-12, -10, 31}, {7, 2, 31}};
        };
        for (int[] hand : hands) {
            int stroke = motion.stroke(role, hand[2], ticks);
            int dy = role == Role.SITAR || role == Role.HARP ? stroke / 2 : stroke;
            c.draw(glove, x + hand[0], contactY + hand[1] + dy, SceneDraw.plain());
        }
    }

    private void accents(SceneCanvas c, int x, int y, int pedalY, Role role, long ticks) {
        if (role == Role.BONGOS) {
            ring(c, x - 13, y, motion.age(role, 5, ticks), 0xFFFFD090);
            ring(c, x + 13, y, motion.age(role, 10, ticks), 0xFFFFD090);
            int age = hovers() ? PerformerMotion.RING_TICKS : motion.age(role, 16, ticks);
            if (age < 7) c.fill(x - 4, pedalY - 2 + (age < 4 ? 2 : 0), 8, 2, 0xFFFFE6A0);
            ring(c, x, pedalY - 2, age, 0xFF93DFFF);
        } else {
            for (int lane = 0; lane < 5; lane++) {
                int age = motion.age(role, 1 << lane, ticks);
                int px = role == Role.SYNTH ? x - 21 + lane * 10 : role == Role.HARP ? x + 2 + lane * 4 : x + 5;
                ring(c, px, role == Role.HARP ? y - 5 : y + 2, age, 0xFFB8F2FF);
            }
        }
    }

    /** The synth's leg grey, and the darker grey of the mount's joints. */
    static final int MOUNT_GREY = 0xFF8DA0BC, JOINT_GREY = 0xFF55657F;
    /** Rows from the case's underside down to where each strut meets the hull. */
    static final int STRUT_ROWS = 3;

    /**
     * Whether the synth rides a ship: only the hovering S3K Eggmobile. Robotnik's Sonic 1 and
     * Sonic 2 art stands on its own feet, so it keeps the floor legs.
     */
    boolean inShip() { return hovers(); }

    /**
     * Two short struts from the case's underside at {@code top}, angled inward from its corners
     * to the hull's edge {@link #STRUT_ROWS} rows below, read from the native ship's own pixels so
     * the feet follow the hull's shape. A joint marks both ends. The struts hang
     * from the case, so they bob with the ship. False, drawing nothing, when there is no hull there.
     */
    private static boolean mount(SceneCanvas c, int x, int top, SceneSprite body, int bodyY) {
        int foot = top + STRUT_ROWS, left = -1, right = -1;
        for (int col = x - 40; col < x && left < 0; col++) if (hull(body, x, bodyY, col, foot)) left = col;
        for (int col = x + 40; col > x && right < 0; col--) if (hull(body, x, bodyY, col, foot)) right = col - 1;
        if (left < 0 || right < 0) return false;
        int[][] struts = {{x - 28, left}, {x + 26, right}};
        for (int[] strut : struts) {
            for (int row = 0; row < STRUT_ROWS; row++)
                c.fill(strut[0] + (strut[1] - strut[0]) * row / STRUT_ROWS, top + row, 2, 1, MOUNT_GREY);
            c.fill(strut[0] - 1, top - 1, 4, 1, JOINT_GREY);
            c.fill(strut[1] - 1, foot, 4, 1, JOINT_GREY);
        }
        return true;
    }

    /** Whether the drawn body covers canvas pixel (col, row) with the body's origin at (x, bodyY). */
    private static boolean hull(SceneSprite body, int x, int bodyY, int col, int row) {
        int px = col - x + body.originX(), py = row - bodyY + body.originY();
        SceneImage image = body.image();
        return px >= 0 && py >= 0 && px < image.width() && py < image.height() && image.pixel(px, py) >>> 24 != 0;
    }

    private static void ring(SceneCanvas c, int x, int y, int age, int color) {
        if (age >= PerformerMotion.RING_TICKS) return;
        int radius = 3 + age / 3;
        int argb = ((PerformerMotion.RING_TICKS - age) * 180 / PerformerMotion.RING_TICKS << 24) | (color & 0xFFFFFF);
        // Sparse pixel arcs leave the hands and instrument legible at the native scale.
        c.fill(x - radius, y - 3, 1, 3, argb); c.fill(x + radius, y - 3, 1, 3, argb);
        c.fill(x - radius + 1, y - 5, 2, 1, argb); c.fill(x + radius - 2, y - 5, 2, 1, argb);
    }

    private void instrument(SceneCanvas c, int x, int y, int pedalY, Role role, SceneSprite body, int bodyY) {
        switch (role) {
            case BONGOS -> {
                // Behind the drums: it shows only where the floor is below their shells. The
                // hovering Eggmobile has no floor, so its drums rest on the hull without a pedal.
                if (!hovers()) c.fill(x - 5, pedalY, 10, 4, 0xFF555575);
                for (int i = 0; i < 2; i++) {
                    c.fill(x - 24 + i * 25, y + 4, 22, 17, 0xFF8D4424);
                    c.fill(x - 24 + i * 25, y + 3, 22, 5, 0xFFFFD090);
                    c.fill(x - 22 + i * 25, y + 9, 3, 10, 0xFFE8A04B);
                }
            }
            case SYNTH -> {
                c.fill(x - 30, y + 3, 60, 15, 0xFF283850);
                // An octave, C to C: eight white keys parted by the case colour. The player
                // stands behind the synth facing us, so we see the keybed from its far side:
                // the black keys sit flush with the white keys' near edge (the bottom here),
                // and low C is on our right, putting them over partings 2, 3, 4, 6 and 7.
                for (int i = 0; i < 8; i++) c.fill(x - 28 + i * 7, y + 6, 6, 10, 0xFFFFF4DB);
                for (int gap = 2; gap < 8; gap++) if (gap != 5) c.fill(x - 28 + gap * 7 - 2, y + 10, 3, 6, 0xFF141C32);
                // On the hovering Eggmobile the synth rides the ship on a mount; standing players keep floor legs.
                if (!inShip() || !mount(c, x, y + 18, body, bodyY)) {
                    c.fill(x - 25, y + 18, 3, 15, MOUNT_GREY); c.fill(x + 22, y + 18, 3, 15, MOUNT_GREY);
                }
            }
            case HARP -> {
                c.fill(x + 28, y - 20, 5, 46, 0xFFE6A329); c.fill(x + 2, y + 23, 31, 5, 0xFFE6A329);
                for (int i = 0; i < 6; i++) {
                    int height = 14 + i * 5;
                    c.fill(x + 4 + i * 4, y + 22 - height, 1, height, 0xFFFFF0AA);
                    c.fill(x + 2 + i * 4, y + 18 - height, 5, 4, 0xFFE6A329);
                }
            }
            default -> {
                // Stepped gourd silhouette and long stringed neck remain new prop art;
                // every pixel of the actor's foreground hands still comes from its ROM.
                c.fill(x + 1, y - 1, 13, 20, 0xFF743E23); c.fill(x - 2, y + 2, 19, 14, 0xFF743E23);
                c.fill(x + 2, y + 1, 11, 16, 0xFFE8A447); c.fill(x, y + 4, 15, 10, 0xFFE8A447);
                for (int i = 0; i < 7; i++) c.fill(x - 5 - i * 3, y + 4 - i * 2, 5, 5, 0xFFFFD277);
                c.fill(x + 5, y + 6, 5, 5, 0xFF3B2823);
                for (int i = 0; i < 31; i++) c.fill(x - 22 + i, y - 5 + i / 2, 1, 1, 0xFFFFE8AF);
                c.fill(x + 1, y + 17, 14, 2, 0xFFFFDC86);
            }
        }
    }
}
