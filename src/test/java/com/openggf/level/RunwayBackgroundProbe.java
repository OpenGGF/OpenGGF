package com.openggf.level;

import com.openggf.game.GameServices;
import com.openggf.game.render.SpecialRenderEffect;
import com.openggf.game.render.SpecialRenderEffectContext;
import com.openggf.game.render.SpecialRenderEffectStage;
import com.openggf.graphics.ArenaMaskState;
import com.openggf.graphics.GraphicsSceneInternalAccess;
import com.openggf.graphics.PatternAtlas;
import com.openggf.graphics.PatternAtlasRange;
import com.openggf.graphics.RgbaImage;
import com.openggf.graphics.ScreenshotCapture;
import com.openggf.graphics.color.DisplayColorConverter;
import com.openggf.level.objects.ObjectArtKeys;
import com.openggf.level.objects.ObjectManagerInternalAccess;
import com.openggf.level.objects.ObjectSpriteSheet;
import com.openggf.level.render.ScenePresentationPass;
import com.openggf.level.render.SpriteMappingRasterizer;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.tests.TestSessionOutputPaths;

import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.opengl.GL11.*;
import static org.lwjgl.opengl.GL30.*;

/** Background-only readback and state observations for the hosted runway route. */
public final class RunwayBackgroundProbe implements SpecialRenderEffect {
    // Keep the same gameplay terrain lane as the full run while excluding its
    // player and object passes. The isolated route has no rings in the viewport.
    private static final LevelManager.LevelRenderOptions DISSOLVE_TERRAIN =
            new LevelManager.LevelRenderOptions(false, false, true, false, false, false, false);

    private RgbaImage last;
    private final LevelManager level = GameServices.level();

    private int outputWidth = 320;
    private boolean reading = true;
    public void finishReadback() { reading = false; }
    public void register() { GameServices.specialRenderEffectRegistry().register(this); }
    public void register(int width) {
        outputWidth = width;
        register();
    }

    /** Use real native DPLC addresses plus distinctive session tiles which
     * the next level does not itself upload. Read the actual staged GL page. */
    public SessionArt reservePlayerAndSessionArt() {
        var atlas = level.graphicsManager.getPatternAtlas();
        var player = com.openggf.sprites.render.PlayerResidentBanks.presentationArt(
                level.camera.getFocusedSprite().getSpriteRenderer());
        var bank = atlas.getEntry(player.basePatternIndex());
        assertNotNull(bank, "native player bank");
        var saved = new ArrayList<PatternAtlas.Entry>();
        for (int id : new int[]{PatternAtlasRange.WATER_SURFACE.base() + 0x4000,
                PatternAtlasRange.TRANSIENT_EFFECTS.base() + 0x1000,
                PatternAtlasRange.MENU_AND_DATA_SELECT.base() + 0x7fff}) {
            var tile = new Pattern();
            tile.setPixel(3, 5, (byte) (7 + saved.size()));
            saved.add(atlas.cachePattern(tile, id));
        }
        return new SessionArt(bank, saved);
    }

    public record SessionArt(PatternAtlas.Entry player, java.util.List<PatternAtlas.Entry> tiles) {
        public void verifyInstalledArt() {
            var atlas = GameServices.graphics().getPatternAtlas();
            assertEquals(player, atlas.getEntry(player.patternId()), "native bank moved");
            int read = glGetInteger(GL_READ_FRAMEBUFFER_BINDING);
            int target = GL_READ_FRAMEBUFFER;
            int fbo = glGenFramebuffers();
            try {
                glBindFramebuffer(target, fbo);
                var pixel = org.lwjgl.BufferUtils.createByteBuffer(4);
                for (int i = 0; i < tiles.size(); i++) {
                    var saved = tiles.get(i);
                    assertEquals(saved, atlas.getEntry(saved.patternId()), "session bank moved");
                    glFramebufferTexture2D(target, GL_COLOR_ATTACHMENT0,
                            GL_TEXTURE_2D, atlas.getTextureId(saved.atlasIndex()), 0);
                    glReadPixels(saved.tileX() * 8 + 3, saved.tileY() * 8 + 5, 1, 1, GL_RED, GL_UNSIGNED_BYTE, pixel);
                    assertEquals(7 + i, pixel.get(0) & 255, "resident pattern " + saved.patternId());
                }
            } finally {
                glBindFramebuffer(target, read);
                glDeleteFramebuffers(fbo);
            }
        }
    }

    private int[] expected;
    private int[] plain;

    /** The staging admission runs before the next physics and animation pass. */
    /** Compare actual terrain with the foreground sheet retained for the next world. */
    public static void verifyRunwayFloor(RgbaImage frame, String id) {
        var live = GameServices.level();
        var image = live.runway.groundImage();
        int floor = live.runway.displayedFloor();
        int phase = live.runway.sourcePhase();
        int x0 = live.camera.getFocusedSprite().getCentreX() - live.camera.getXCopy();
        // What is left of the arena still covers the floor at the left of the picture.
        var room = live.runway.capture().room();
        int roomEnd = room == null ? 0 : room.right() + Chunk.CHUNK_WIDTH - live.camera.getX();
        int checked = 0;
        for (int y = Math.max(0, floor); y < Math.min(frame.height(), floor + 22); y++) {
            int row = (y - floor + image.height() / 2) * image.width();
            for (int x = 0; x < frame.width(); x++) {
                // A 426px output samples 400 logical pixels at pixel centres.
                int logical = (2 * x + 1) * live.cachedScreenWidth / (2 * frame.width());
                if (Math.abs(logical - x0) < 64 || logical < roomEnd) continue;
                int pixel = image.argb()[row + Math.floorMod(logical + phase, image.width())];
                if ((pixel >>> 24) == 0) continue;
                int actual = frame.argb(x, y);
                if (((pixel ^ actual) & 0xffffff) != 0) {
                    fail("%s foreground mismatch at %d,%d wanted %06x got %06x".formatted(
                            id, x, y, pixel & 0xffffff, actual & 0xffffff));
                }
                checked++;
            }
        }
        // Ask for as much of it as the picture has room for beyond the arena.
        int clear = Math.max(0, live.cachedScreenWidth - Math.max(roomEnd, x0 + 64));
        int wanted = room == null ? 1024 : clear * 8;
        int found = checked;
        assertTrue(found >= wanted, () -> id + " needs a visible floor at y " + floor + ", saw " + found + " of " + wanted);
    }

    public void captureSourceShield() {
        var nativeArt = level.gameModule.getObjectArtProvider().getSheet(
                ObjectArtKeys.SHIELD);
        expected = new RunwayActor(level, nativeArt).visible().pixels().argb();
        plain = new RunwayActor(level, null).visible().pixels().argb();
    }

    public boolean checkSourceShield() {
        var actual = level.runway.gameChange().outgoingActor();
        if (actual == null) return false;
        assertFalse(Arrays.equals(plain, expected), "control must include visible shield pixels");
        assertArrayEquals(expected, actual.argb(), "incoming palette remap changed the departing shield");
        return true;
    }

    /** Compare real, overlapping mapping pixels at the seam. A body-only
     * control makes the assertion fail when the two queue buckets are reversed. */
    public final class ShieldOverlap {
        private final AbstractPlayableSprite runner = level.camera.getFocusedSprite();
        private final com.openggf.game.PowerUpObject power = runner.getShieldObject();
        private final RunwayActor body = new RunwayActor(level, null);
        private final ObjectSpriteSheet sheet =
                level.gameModule.getObjectArtProvider().getSheet(ObjectArtKeys.SHIELD);
        private final int[] colours = new int[64];
        private java.util.function.IntUnaryOperator sequence;
        private int age;
        private final int[] contacts = new int[level.runway.sourcePeriod()];

        public ShieldOverlap() {
            // Probe the whole live bank before retirement. Compare the
            // projected actor with actual floor contacts, including dips.
            var sensor = new com.openggf.physics.GroundSensor(runner, com.openggf.physics.Direction.DOWN,
                    (byte) 0, (byte) 0, true);
            int start = level.runway.foregroundStrip().recipe().left();
            int y = level.runway.standingFloor() - 1;
            for (int i = 0; i < contacts.length; i++) {
                var hit = sensor.scan((short) (start + i - runner.getCentreX()), (short) (y - runner.getCentreY()));
                assertNotNull(hit);
                assertNotEquals(0, hit.tileId());
                contacts[i] = hit.distance();
            }
            rememberLaunchColumn((runner.getXSubpixelRaw() + (runner.getGSpeed() << 8)) >> 16);
            var graphics = level.graphicsManager;
            for (int i = 0; i < colours.length; i++) {
                var rgb = level.level.getPalette(i / 16).getColor(i % 16);
                colours[i] = 0xff000000 | DisplayColorConverter.toPackedRgb(
                        rgb.r & 255, rgb.g & 255, rgb.b & 255, graphics.getDisplayColorProfile(),
                        graphics.getDisplayColorExpansion());
            }
        }

        public int check(RgbaImage image) {
            var live = GameServices.level();
            var track = live.runway.approach;
            if (sequence == null) {
                sequence = ObjectManagerInternalAccess.plainShieldSequence(power);
                body.seed(runner);
            } else {
                body.advance(live.camera.getFocusedSprite(), live.frameCounter);
            }
            var pose = track.actor.visible();
            int index = sequence.applyAsInt(age++);
            int distance = track.joinX - pose.x();
            if (distance < 0 || distance > 24) return 0;
            var shield = SpriteMappingRasterizer.rasterize(sheet.getFrame(index),
                    sheet.getPatterns(), colours, sheet.getPaletteIndex(), 0);
            var bare = body.visible().pixels();
            int phase = launchPhase + track.joinX - track.drawnJoin().x() - track.left;
            int playerX = pose.x() - com.openggf.camera.CameraPresentationAccess.leftWithShake(live.camera);
            int centre = playerX + phase;
            int radius = live.camera.getFocusedSprite().getXRadius();
            int rise = Math.min(contacts[Math.floorMod(centre - radius, contacts.length)],
                    contacts[Math.floorMod(centre + radius, contacts.length)]);
            int overlap = 0;
            for (int i = 0; i < shield.argb().length; i++) {
                int expected = shield.argb()[i];
                int dx = i % shield.width() - shield.originX(), dy = i / shield.width() - shield.originY();
                int offset = (dy + bare.height() / 2) * bare.width() + dx + bare.width() / 2;
                int underneath = bare.argb()[offset];
                if (expected == 0 || underneath == 0 || underneath == expected || dx >= distance) continue;
                assertEquals(expected, pose.pixels().argb()[offset], "shield must cover the player");
                int x = playerX + dx;
                int y = pose.y() - track.floorY + track.drawnJoin().floorY() + dy + rise;
                int u = Math.floorMod(x + phase, launchGround.width());
                int v = y - track.drawnJoin().floorY() + launchHeight + launchGround.height() / 2;
                if ((launchGround.argb()[v * launchGround.width() + u] >>> 24) == 128) continue;
                assertEquals(expected & 0xffffff, image.argb(x, y) & 0xffffff,
                        "shield at the join " + x + "," + y + " age " + age + " distance " + distance);
                overlap++;
            }
            return overlap;
        }
    }

    public boolean seedingBank() {
        var change = level.runway.gameChange();
        return change != null && change.retainingStrip();
    }

    public int contactHeight() {
        return level.runway.standingFloor();
    }

    public boolean retainingRunner() {
        return level.spritePresentationRenderer().hasRunwayStrip();
    }

    /** The published arena sample used for this gameplay draw, including its fade. */
    public static int opaqueLeftColumns(int outputWidth) {
        var level = GameServices.level();
        var mask = level.spritePresentationRenderer().displayedArenaMask();
        int width = com.openggf.camera.CameraPresentationAccess.width(level.camera);
        int x = 0;
        while (x < outputWidth && mask.opacityAt((2 * x + 1) * width / (2 * outputWidth)) >= 1f) x++;
        return x;
    }

    public boolean maskVisible() {
        return arenaMask().visible(level.cachedScreenWidth);
    }

    public ArenaMaskState arenaMask() {
        var sample = level.spritePresentationRenderer().boundsMask.sample();
        return sample != null ? sample : LevelScrollPresentation.captureArenaMask(level);
    }

    /** Drive the unmodified level's own background at the continuous camera
     * position, bypassing only the encounter's movement limits and foreground. */
    public void advanceNativeBackground(int x, int y) {
        assertFalse(level.runway.onStrip());
        level.camera.setX((short) x);
        level.camera.setY((short) y);
        level.advanceLevelFrameCounter();
        level.frameRuntimeUpdater.updateParallaxAndAnimatedContent();
    }

    public int backgroundY() { return level.parallaxManager.getVscrollFactorBG(); }

    @Override public SpecialRenderEffectStage stage() { return SpecialRenderEffectStage.AFTER_BACKGROUND; }
    @Override public void render(SpecialRenderEffectContext context) {
        if (!reading) return;
        context.graphicsManager().registerCommand((x, y, w, h) ->
                last = ScreenshotCapture.captureFramebuffer(outputWidth, level.cachedScreenHeight));
    }

    /** Just the outgoing pose still visible at the seam. Its sky is
     * intentionally free to move while the worker is running. */
    public static int retainedPoseHash() {
        var track = GameServices.level().runway.approach;
        if (track == null || track.actor == null) return 0;
        var pose = track.actor.visible();
        return pose.x() - pose.pixels().width() / 2 >= track.joinX
                ? 0 : Arrays.hashCode(pose.pixels().argb());
    }

    public int streamedColumns() {
        var manager = GameServices.level().tilemapManager;
        return manager.foregroundStreamedColumnCount + manager.foregroundCoveredColumnCount;
    }
    private com.openggf.level.render.ZonePictureSource.Picture launchGround;
    private int launchPhase, launchHeight;

    public void rememberLaunchColumn(int lastStride) {
        launchGround = level.runway.groundImage();
        launchHeight = level.runway.standingFloor() - level.runway.groundRow();
        // The last input is still on the old runway. Its camera is
        // retired by publication and cannot be consulted on the jump.
        launchPhase = level.runway.sourcePhase() + lastStride;
    }

    /** The post may cover the front of the sprite, never the trailing
     * half of a jump stopped against the entrance. High-priority foreground
     * pixels (including flowers) must still win over the runner. */
    public void assertVisibleAgainstWall(RgbaImage frame) {
        var active = GameServices.level();
        var track = active.runway.approach;
        var pose = track.actor.visible();
        var image = pose.pixels();
        int left = com.openggf.camera.CameraPresentationAccess.leftWithShake(active.camera);
        int x = pose.x() - left;
        int y = pose.y() - track.floorY + track.drawnJoin().floorY();
        assertTrue(y - active.camera.getFocusedSprite().getYRadius() >= 23,
                "jump reached the status panel at " + x + "," + y);
        int phase = launchPhase + track.joinX - track.drawnJoin().x() - track.left;
        int visible = 0;
        for (int dy = -8; dy < 8; dy++) {
            for (int dx = -8; dx < 0; dx++) {
                int pixel = image.argb()[(image.height() / 2 + dy) * image.width() + image.width() / 2 + dx];
                if ((pixel >>> 24) == 0) continue;
                int u = Math.floorMod(x + dx + phase, launchGround.width());
                int v = y + dy - track.drawnJoin().floorY() + launchHeight + launchGround.height() / 2;
                int terrain = launchGround.argb()[v * launchGround.width() + u];
                if (terrain >>> 24 == 128) pixel = terrain;
                else visible++;
                int sx = ((x + dx) * 2 + 1) * frame.width() / (2 * active.cachedScreenWidth);
                assertEquals(pixel & 0xFFFFFF, frame.argb(sx, y + dy) & 0xFFFFFF,
                        "airborne sprite priority at " + sx + "," + (y + dy));
            }
        }
        assertTrue(visible > 0, "jump completely hidden by the foreground");
    }

    public int wrappedDistance() { return level.runway.distance(); }
    public boolean hasRetainedTerrain() { return level.spritePresentationRenderer().hasRunwayTerrain(); }
    public boolean hasPreview() { return level.runway.background() != null; }
    public boolean previewComplete() { return hasPreview() && level.runway.background().complete(); }
    public RgbaImage last() { return assertNotNullPicture(last); }

    private static RgbaImage assertNotNullPicture(RgbaImage image) {
        assertNotNull(image, "AFTER_BACKGROUND readback must run");
        return image;
    }

    public RgbaImage outgoing() {
        level.spritePresentationRenderer().renderBackgroundShader(new ArrayList<>());
        GraphicsSceneInternalAccess.flushHostScene(GameServices.graphics());
        return ScreenshotCapture.captureFramebuffer(320, 224);
    }

    public RgbaImage incoming() {
        var picture = level.runway.background().picture(level.getFrameCounter(), 320, 224);
        return new RgbaImage(picture.width(), picture.height(), picture.argb());
    }

    public void captureInstallDifference(String route, RgbaImage preview, RgbaImage live) throws IOException {
        var diff = new RgbaImage(preview.width(), preview.height(), new int[preview.pixels().length]);
        boolean mismatch = false;
        for (int i = 0; i < diff.pixels().length; i++) {
            boolean changed = ((preview.pixels()[i] ^ live.pixels()[i]) & 0xffffff) != 0;
            diff.pixels()[i] = changed ? 0xffffffff : 0xff000000;
            mismatch |= changed;
        }
        if (mismatch) {
            var output = TestSessionOutputPaths.diagnostics("boss-rush-background-install");
            Files.createDirectories(output);
            ScreenshotCapture.savePNG(preview, output.resolve(route + "-preview.png"));
            ScreenshotCapture.savePNG(live, output.resolve(route + "-live.png"));
            ScreenshotCapture.savePNG(diff, output.resolve(route + "-diff.png"));
        }
    }

    public int previewTexture() throws ReflectiveOperationException {
        var pass = RunwayBackground.class.getDeclaredField("pass");
        pass.setAccessible(true);
        var texture = ScenePresentationPass.class.getDeclaredField("sceneryTexture");
        texture.setAccessible(true);
        return texture.getInt(pass.get(level.runway.background()));
    }

    public RgbaImage drawDissolveTerrain() {
        level.setClearColor();
        glClear(GL_COLOR_BUFFER_BIT | GL_DEPTH_BUFFER_BIT);
        level.drawWithRenderOptions(GameServices.sprites(), DISSOLVE_TERRAIN);
        GraphicsSceneInternalAccess.flushHostScene(GameServices.graphics());
        return ScreenshotCapture.captureFramebuffer(320, 224);
    }

    public PlayerHudReference drawPlayerHudReference(AbstractPlayableSprite player, int rings) {
        var withoutPlayerOrHud = drawWithoutPlayer(true);
        drawPlayerOnce(player);
        var graphics = GameServices.graphics();
        var camera = GameServices.camera();
        int cameraX = camera.getXWithShake();
        int cameraY = camera.getYWithShake();

        var digits = Integer.toString(rings);
        int palette = GameServices.module().getObjectArtProvider().getHudTextPaletteLine();
        var desc = new PatternDesc(0x8000 | palette << 13);
        for (int digit = 0; digit < digits.length(); digit++) {
            // Stock S2 RINGS counter is right-aligned in three 8x16 cells.
            int x = 88 - 8 * (digits.length() - digit) + cameraX;
            int tile = PatternAtlasRange.HUD.base() + 2 * (digits.charAt(digit) - '0');
            graphics.renderPatternWithId(tile, desc, x, 40 + cameraY);
            graphics.renderPatternWithId(tile + 1, desc, x, 48 + cameraY);
        }
        graphics.flushWithCamera((short) cameraX, (short) cameraY, (short) 320, (short) 224);
        return new PlayerHudReference(withoutPlayerOrHud, ScreenshotCapture.captureFramebuffer(320, 224), rings);
    }

    public void assertOpaquePlayer(AbstractPlayableSprite player, RgbaImage actual, String frame) {
        // Omit other objects from both pictures so the alternating shield mapping
        // cannot hide the body. Keep rings enabled to retain the gameplay terrain pass.
        var withoutPlayer = drawWithoutPlayer(false);
        drawPlayerOnce(player);
        var once = ScreenshotCapture.captureFramebuffer(320, 224);
        assertTrue(PlayerHudReference.differences(once, withoutPlayer, 0, 0, 320, 224) > 50,
                frame + " reference contains visible Sonic pixels");
        assertSameRgb(once, actual, frame + " single opaque Sonic");
    }

    public static void assertSameRgb(RgbaImage expected, RgbaImage actual, String frame) {
        assertEquals(0, PlayerHudReference.differences(expected, actual, 0, 0, 320, 224), frame);
    }

    private RgbaImage drawWithoutPlayer(boolean includeObjects) {
        level.setClearColor();
        glClear(GL_COLOR_BUFFER_BIT | GL_DEPTH_BUFFER_BIT);
        level.drawWithRenderOptions(GameServices.sprites(),
                new LevelManager.LevelRenderOptions(false, includeObjects, true, false, true, true, true));
        GraphicsSceneInternalAccess.flushHostScene(GameServices.graphics());
        return ScreenshotCapture.captureFramebuffer(320, 224);
    }

    private void drawPlayerOnce(AbstractPlayableSprite player) {
        var graphics = GameServices.graphics();
        var camera = GameServices.camera();
        // The filtered scene has already rendered the native terrain priority mask.
        graphics.setUseSpritePriorityShader(true);
        graphics.setCurrentSpriteHighPriority(player.isHighPriority());
        try {
            player.getSpriteRenderer().drawFrame(player.getMappingFrame(),
                    player.getRenderCentreX(), player.getRenderCentreY(), player.getRenderHFlip(), player.getRenderVFlip());
            graphics.flushWithCamera(camera.getXWithShake(), camera.getYWithShake(), (short) 320, (short) 224);
        } finally {
            graphics.setUseSpritePriorityShader(false);
            graphics.setCurrentSpriteHighPriority(false);
        }
    }

    public record PlayerHudReference(RgbaImage withoutPlayerOrHud, RgbaImage once, int rings) {
        public void assertPlayer(RgbaImage actual, String frame) {
            assertTrue(differences(once, withoutPlayerOrHud, 0, 56, 320, 200) > 50,
                    frame + " reference contains visible Sonic pixels");
            assertEquals(0, differences(once, actual, 0, 56, 320, 200), frame + " single opaque Sonic");
        }

        public void assertHud(RgbaImage actual, String frame) {
            assertTrue(differences(once, withoutPlayerOrHud, 64, 40, 88, 56) > 20,
                    frame + " reference contains ring digits");
            assertEquals(0, differences(once, actual, 64, 40, 88, 56), frame + " HUD reads " + rings);
        }

        private static int differences(RgbaImage a, RgbaImage b, int left, int top, int right, int bottom) {
            int count = 0;
            for (int y = top; y < bottom; y++) {
                for (int x = left; x < right; x++) {
                    if (((a.argb(x, y) ^ b.argb(x, y)) & 0xffffff) != 0) count++;
                }
            }
            return count;
        }
    }

    public record LiveState(int tiles, int palette, int scroll, int backgroundY) { }

    public LiveState liveState() {
        var current = level.getCurrentLevel();
        var scratch = new byte[Pattern.PATTERN_SIZE_IN_MEM];
        int tiles = 1;
        var graphics = GameServices.graphics();
        for (int i = 0; i < current.getPatternCount(); i++) {
            current.getPattern(i).copyInto(scratch, 0);
            tiles = 31 * tiles + Arrays.hashCode(scratch);
            tiles = 31 * tiles + java.util.Objects.hashCode(graphics.getPatternAtlas().getEntry(i));
        }
        int palette = 1;
        for (int line = 0; line < current.getPaletteCount(); line++) {
            for (int i = 0; i < 16; i++) {
                var c = current.getPalette(line).getColor(i);
                palette = 31 * palette + (c.r & 255) * 65536 + (c.g & 255) * 256 + (c.b & 255);
            }
        }
        return new LiveState(tiles, palette, Arrays.hashCode(GameServices.parallax().getHScroll()),
                GameServices.parallax().getVscrollFactorBG());
    }
}
