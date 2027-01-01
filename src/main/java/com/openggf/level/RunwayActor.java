package com.openggf.level;

import com.openggf.game.ShieldType;
import com.openggf.game.internal.CarriedShieldAnimation;
import com.openggf.graphics.color.DisplayColorConverter;
import com.openggf.level.objects.ObjectManagerInternalAccess;
import com.openggf.level.objects.ObjectSpriteSheet;
import com.openggf.level.render.DynamicPatternBank;
import com.openggf.level.render.PlaneRasterizer;
import com.openggf.level.render.SpriteMappingRasterizer;
import com.openggf.level.render.ZonePictureSource;
import com.openggf.physics.Direction;
import com.openggf.sprites.art.SpriteArtSet;
import com.openggf.sprites.managers.TailsTailPose;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.sprites.playable.PlayableSpriteInternalAccess.DetachedAnimation;
import com.openggf.sprites.render.PlayerResidentBanks;

import java.util.function.IntUnaryOperator;

/** Detached, presentation-only copy. The live team's movement drives the outgoing
 * mapping and DPLC animation until it passes the join. No old world is retained. */
final class RunwayActor {
    private static final int SIZE = 80;
    private final DetachedAnimation animation;
    private final FrameBank body;
    private final FrameBank tails;
    private final boolean separateTailArt;
    private int tailAnimation, tailStart;
    private TailsTailPose.Pose tailPose;
    // Keep palette indices through mapping composition. The waterline can
    // cut through an individual mapping (and its carried shield) in flight.
    private static final int[] INDICES = new int[64];
    static {
        for (int i = 1; i < INDICES.length; i++) INDICES[i] = i;
    }
    private final int[] colours = new int[64];
    private final int[] submerged = new int[64];
    private int waterline;
    private int surfaceInPicture;
    private final ObjectSpriteSheet shield;
    private final SpriteMappingRasterizer.RasterizedFrame[] shieldFrames;
    // Hold the previous picture through command submission. No new 80x80
    // pixel array is needed on a long approach or when the player reverses.
    private final ZonePictureSource.Picture[] pictures = {
            new ZonePictureSource.Picture(SIZE, SIZE, new int[SIZE * SIZE]),
            new ZonePictureSource.Picture(SIZE, SIZE, new int[SIZE * SIZE])
    };
    private IntUnaryOperator shieldSequence;
    private CarriedShieldAnimation.Playback outgoingPower;
    private final FrameBank powerBank = new FrameBank(null);
    private int age;
    private Pose pose;

    record Pose(ZonePictureSource.Picture pixels, int x, int y) { }

    RunwayActor(LevelManager level, ObjectSpriteSheet sheet) {
        var source = level.camera.getFocusedSprite();
        body = new FrameBank(PlayerResidentBanks.presentationArt(source.getSpriteRenderer()));
        var controller = source.getTailsTailsController();
        tails = controller == null || controller.getRenderer() == null ? null
                : new FrameBank(PlayerResidentBanks.presentationArt(controller.getRenderer()));
        separateTailArt = level.gameModule.hasSeparateTailsTailArt();
        shield = sheet;
        shieldFrames = new SpriteMappingRasterizer.RasterizedFrame[sheet == null ? 0 : sheet.getFrameCount()];
        var graphics = level.graphicsManager;
        var profile = graphics.getDisplayColorProfile();
        var expansion = graphics.getDisplayColorExpansion();
        var context = source.getSpriteRenderer().getRenderContext();
        for (int i = 0; i < colours.length; i++) {
            int line = i / 16;
            var palette = context == null ? null : context.getPalette(line);
            if (palette == null) palette = level.level.getPalette(line);
            int c = PlaneRasterizer.argb(palette.getColor(i % 16));
            colours[i] = 0xff000000 | DisplayColorConverter.toPackedRgb(
                    (c >>> 16) & 255, (c >>> 8) & 255, c & 255, profile, expansion);
        }
        animation = new DetachedAnimation(level.gameModule.getPlayableCharacterRegistry(), source);
        capture(level);
    }

    void capture(LevelManager level) {
        waterline = level.runway.waterline();
        if (waterline != Integer.MAX_VALUE) {
            for (int i = 1; i < submerged.length; i++) {
                int colour = com.openggf.graphics.GraphicsSceneInternalAccess.terrainColour(
                        level.graphicsManager, i / 16, i % 16, true);
                submerged[i] = colour == 0 ? colours[i] : colour;
            }
        }
        seed(level.camera.getFocusedSprite());
    }

    void seed(AbstractPlayableSprite source) {
        animation.seedFrom(source);
        age = 0;
        shieldSequence = source.getShieldType() == ShieldType.BASIC && shield != null
                ? ObjectManagerInternalAccess.plainShieldSequence(source.getShieldObject()) : null;
        pose = picture(source);
        // A cartridge without elemental shields equips a basic one on entry.
        // Keep the departing shield on the old side of the join in that case.
        outgoingPower = source.getShieldObject() instanceof CarriedShieldAnimation animated
                ? animated.detachedPlayback() : null;
    }

    void advance(AbstractPlayableSprite live, int frame) {
        animation.advanceFrom(live, frame);
        age++;
        pose = picture(live);
    }

    void rebase(AbstractPlayableSprite live) {
        if (waterline != Integer.MAX_VALUE) waterline += live.getCentreY() - pose.y();
        pose = new Pose(pose.pixels(), live.getCentreX(), live.getCentreY());
    }

    Pose visible() { return pose; }

    private Pose picture(AbstractPlayableSprite live) {
        surfaceInPicture = waterline == Integer.MAX_VALUE ? SIZE : SIZE / 2 + waterline - live.getCentreY();
        var runner = body.frame(animation.mappingFrame());
        var picture = pictures[age & 1];
        int[] pixels = picture.argb();
        java.util.Arrays.fill(pixels, 0);
        var power = live.getShieldObject() instanceof CarriedShieldAnimation animated ? animated.shieldPose() : null;
        if (age > 0 && outgoingPower != null && live.getShieldType() == ShieldType.BASIC) {
            power = outgoingPower.step(animation.horizontalFlip());
        }
        if (power != null && power.behind()) drawPower(pixels, power);
        // The nearer queue draws last. Obj01_Init (s2.asm:36179-36185)
        // puts the player in bucket 2 and Obj38_Main (s2.asm:42394-42401)
        // puts the plain shield in bucket 1.
        if (tails != null) drawTails(pixels, live);
        draw(pixels, runner, animation.horizontalFlip(), animation.verticalFlip(), animation.bodyOffsetY());
        if (power != null && !power.behind()) drawPower(pixels, power);
        if (shieldSequence != null) {
            int index = shieldSequence.applyAsInt(age);
            if (shieldFrames[index] == null) {
                shieldFrames[index] = SpriteMappingRasterizer.rasterize(shield.getFrame(index), shield.getPatterns(),
                        INDICES, shield.getPaletteIndex(), 0);
            }
            draw(pixels, shieldFrames[index], false, false, 0);
        }
        return new Pose(picture, live.getCentreX(), live.getCentreY());
    }

    // Obj05 is a separate sprite even when its mappings share the body sheet.
    // Sample the outgoing scripts without running a second controller or queuing live art.
    private void drawTails(int[] pixels, AbstractPlayableSprite live) {
        if (age == 0 || tailAnimation != animation.animationId()) {
            tailAnimation = animation.animationId();
            tailStart = age;
        }
        int tick = age - tailStart;
        if (TailsTailPose.sampleTick(separateTailArt, tailAnimation, tick) == tick) {
            tailPose = TailsTailPose.sample(separateTailArt, tailAnimation, tick,
                    live.getDirection() == Direction.LEFT, live.getXSpeed() / 256.0, live.getYSpeed() / 256.0);
        }
        if (tailPose != null) {
            draw(pixels, tails.frame(tailPose.mappingFrame()), tailPose.flipX(), tailPose.flipY(), 0);
        }
    }

    /** Use the shield's own script and priority, but the outgoing display colours. */
    private void drawPower(int[] pixels, CarriedShieldAnimation.Pose power) {
        if (powerBank.art != power.art()) powerBank.bind(power.art());
        draw(pixels, powerBank.frame(power.mappingFrame()), power.hFlip(), power.vFlip(), 0);
    }

    private final class FrameBank {
        private SpriteArtSet art;
        private DynamicPatternBank bank;
        private SpriteMappingRasterizer.RasterizedFrame picture;
        private int lastFrame;

        FrameBank(SpriteArtSet source) {
            if (source != null) bind(source);
        }

        void bind(SpriteArtSet source) {
            art = source;
            bank = new DynamicPatternBank(0, source.bankSize());
            lastFrame = -1;
        }

        SpriteMappingRasterizer.RasterizedFrame frame(int frame) {
            if (frame < 0 || frame >= art.mappingFrames().size()) {
                throw new IllegalStateException("Missing running pose");
            }
            if (frame != lastFrame) {
                var cues = art.dplcFrames();
                if (frame < cues.size() && cues.get(frame) != null) {
                    bank.applyRequests(cues.get(frame).requests(), art.artTiles());
                }
                picture = SpriteMappingRasterizer.rasterize(art.mappingFrames().get(frame),
                        cues.isEmpty() ? art.artTiles() : bank.getPatterns(), INDICES, art.paletteIndex(), 0);
                lastFrame = frame;
            }
            return picture;
        }
    }

    private void draw(int[] pixels, SpriteMappingRasterizer.RasterizedFrame sprite,
                             boolean reverse, boolean inverted, int offsetY) {
        for (int j = 0; j < sprite.height(); j++) {
            int v = j - sprite.originY();
            int y = SIZE / 2 + offsetY + (inverted ? -v - 1 : v);
            if (y < 0 || y >= SIZE) continue;
            int[] row = y < surfaceInPicture ? colours : submerged;
            for (int i = 0; i < sprite.width(); i++) {
                int index = sprite.argb()[j * sprite.width() + i];
                if (index == 0) continue;
                int u = i - sprite.originX();
                int x = SIZE / 2 + (reverse ? -u - 1 : u);
                if (x >= 0 && x < SIZE) pixels[y * SIZE + x] = row[index];
            }
        }
    }
}
