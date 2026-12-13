package com.openggf.level;

import com.openggf.game.ShieldType;
import com.openggf.graphics.color.DisplayColorConverter;
import com.openggf.level.objects.ObjectManagerInternalAccess;
import com.openggf.level.objects.ObjectSpriteSheet;
import com.openggf.level.render.DynamicPatternBank;
import com.openggf.level.render.PlaneRasterizer;
import com.openggf.level.render.SpriteMappingRasterizer;
import com.openggf.level.render.ZonePictureSource;
import com.openggf.sprites.art.SpriteArtSet;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.sprites.playable.PlayableSpriteInternalAccess.DetachedAnimation;
import com.openggf.sprites.render.PlayerResidentBanks;

import java.util.function.IntUnaryOperator;

/** Detached, presentation-only copy. The live team's movement drives the outgoing
 * mapping and DPLC animation until it passes the join. No old world is retained. */
final class RunwayActor {
    private static final int SIZE = 80;
    private final DetachedAnimation animation;
    private final SpriteArtSet art;
    private final int[] colours = new int[64];
    private final DynamicPatternBank bank;
    private final ObjectSpriteSheet shield;
    private final SpriteMappingRasterizer.RasterizedFrame[] shieldFrames;
    // Hold the previous picture through command submission. No new 80x80
    // pixel array is needed on a long approach or when the player reverses.
    private final ZonePictureSource.Picture[] pictures = {
            new ZonePictureSource.Picture(SIZE, SIZE, new int[SIZE * SIZE]),
            new ZonePictureSource.Picture(SIZE, SIZE, new int[SIZE * SIZE])
    };
    private IntUnaryOperator shieldSequence;
    private int age;
    private int lastFrame = -1;
    private SpriteMappingRasterizer.RasterizedFrame body;
    private Pose pose;

    record Pose(ZonePictureSource.Picture pixels, int x, int y) { }

    RunwayActor(LevelManager level, ObjectSpriteSheet sheet) {
        var source = level.camera.getFocusedSprite();
        art = PlayerResidentBanks.presentationArt(source.getSpriteRenderer());
        bank = new DynamicPatternBank(0, art.bankSize());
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
        seed(source);
    }

    void seed(AbstractPlayableSprite source) {
        animation.seedFrom(source);
        age = 0;
        shieldSequence = source.getShieldType() == ShieldType.BASIC && shield != null
                ? ObjectManagerInternalAccess.plainShieldSequence(source.getShieldObject()) : null;
        pose = picture(source);
    }

    void advance(AbstractPlayableSprite live, int frame) {
        animation.advanceFrom(live, frame);
        age++;
        pose = picture(live);
    }

    void rebase(AbstractPlayableSprite live) {
        pose = new Pose(pose.pixels(), live.getCentreX(), live.getCentreY());
    }

    Pose visible() { return pose; }

    private Pose picture(AbstractPlayableSprite live) {
        int frame = animation.mappingFrame();
        if (frame < 0 || frame >= art.mappingFrames().size()) throw new IllegalStateException("Missing running pose");
        if (lastFrame != frame) {
            if (frame < art.dplcFrames().size() && art.dplcFrames().get(frame) != null) {
                bank.applyRequests(art.dplcFrames().get(frame).requests(), art.artTiles());
            }
            body = SpriteMappingRasterizer.rasterize(art.mappingFrames().get(frame),
                    art.dplcFrames().isEmpty() ? art.artTiles() : bank.getPatterns(), colours, art.paletteIndex(), 0);
            lastFrame = frame;
        }
        var picture = pictures[age & 1];
        int[] pixels = picture.argb();
        java.util.Arrays.fill(pixels, 0);
        // The nearer queue draws last. Obj01_Init (s2.asm:36179-36185)
        // puts the player in bucket 2 and Obj38_Main (s2.asm:42394-42401)
        // puts the plain shield in bucket 1.
        draw(pixels, body, animation.horizontalFlip(), animation.verticalFlip());
        if (shieldSequence != null) {
            int index = shieldSequence.applyAsInt(age);
            if (shieldFrames[index] == null) {
                shieldFrames[index] = SpriteMappingRasterizer.rasterize(shield.getFrame(index), shield.getPatterns(),
                        colours, shield.getPaletteIndex(), 0);
            }
            draw(pixels, shieldFrames[index], false, false);
        }
        return new Pose(picture, live.getCentreX(), live.getCentreY());
    }

    private static void draw(int[] pixels, SpriteMappingRasterizer.RasterizedFrame sprite,
                             boolean reverse, boolean inverted) {
        for (int j = 0; j < sprite.height(); j++) {
            int v = j - sprite.originY();
            int y = SIZE / 2 + (inverted ? -v - 1 : v);
            if (y < 0 || y >= SIZE) continue;
            for (int i = 0; i < sprite.width(); i++) {
                int colour = sprite.argb()[j * sprite.width() + i];
                if (colour == 0) continue;
                int u = i - sprite.originX();
                int x = SIZE / 2 + (reverse ? -u - 1 : u);
                if (x >= 0 && x < SIZE) pixels[y * SIZE + x] = colour;
            }
        }
    }
}
