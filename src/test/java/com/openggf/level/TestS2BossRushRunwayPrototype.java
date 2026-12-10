package com.openggf.level;

import com.openggf.camera.Camera;
import com.openggf.debug.playback.Bk2FrameInput;
import com.openggf.game.GameServices;
import com.openggf.game.mutation.MutationEffects;
import com.openggf.game.render.SpecialRenderEffect;
import com.openggf.game.render.SpecialRenderEffectContext;
import com.openggf.game.render.SpecialRenderEffectStage;
import com.openggf.game.session.LevelEntryProvenance;
import com.openggf.game.sonic2.Sonic2LevelEventManager;
import com.openggf.game.sonic2.audio.Sonic2Music;
import com.openggf.game.sonic2.objects.bosses.Sonic2CPZBossInstance;
import com.openggf.game.sonic2.objects.bosses.Sonic2EHZBossInstance;
import com.openggf.graphics.RgbaImage;
import com.openggf.graphics.ScreenshotCapture;
import com.openggf.physics.Direction;
import com.openggf.physics.GroundSensor;
import com.openggf.sprites.NativePositionOps;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.tests.HeadlessTestFixture;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.TestSessionOutputPaths;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.tools.GameplayCaptureSession;
import com.openggf.tools.PresentationOffscreenTestContext;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

import static com.openggf.level.SeamlessLevelTransitionRequest.ObjectSurvivalPolicy.CLEAN_ENTRY;
import static com.openggf.level.SeamlessLevelTransitionRequest.TransitionType.RELOAD_TARGET_LEVEL;
import static org.junit.jupiter.api.Assertions.*;

/** Research probe for Boss Rush design §6, using the stock REV01 S2 EHZ2 and CPZ2 layouts. */
@RequiresRom(SonicGame.SONIC_2)
class TestS2BossRushRunwayPrototype {
    private static final int ACT_2 = 1;
    private static final int CPZ = 1;
    private static final int EHZ_BOSS_START_X = 0x29B0;
    private static final int EHZ_BOSS_START_Y = 0x0430;
    private static final int PERIOD = 0x80; // One S2 layout cell.
    private static final int WRAP_CAMERA_X = 0x29A0;
    private static final int RUNWAY_FRAMES = 180;
    private static final int CPZ_ENTRY_X = 0x2AA8;
    private static final int CPZ_ENTRY_Y = 0x04EC;
    private static final int CPZ_LOCK_CAMERA_X = 0x2A20;

    @Test
    void repeatsEhzGroundWhilePreparingCpzThenHandsOffToNativeEvents() throws Exception {
        if (!PresentationOffscreenTestContext.requested()) {
            var fixture = HeadlessTestFixture.builder()
                    .withZoneAndAct(0, ACT_2)
                    .withEntryProvenance(LevelEntryProvenance.POSITIONED_ENTRY)
                    .startPosition((short) EHZ_BOSS_START_X, (short) EHZ_BOSS_START_Y)
                    .startPositionIsCentre()
                    .build();
            runProbe(fixture.sprite(), right -> fixture.stepFrame(false, false, false, right, false),
                    name -> null);
            return;
        }

        var settings = new GameplayCaptureSession.Settings(320, "sonic", "", "off", null,
                EHZ_BOSS_START_X, EHZ_BOSS_START_Y);
        try (var session = new GameplayCaptureSession(settings)) {
            session.boot(RomTestUtils.ensureSonic2RomAvailable().toPath(), 0, ACT_2, settings);
            var out = TestSessionOutputPaths.diagnostics("boss-rush-runway");
            Files.createDirectories(out);
            runProbe(session.player(), right -> session.step(new Bk2FrameInput(GameServices.level().getFrameCounter(),
                    right ? AbstractPlayableSprite.INPUT_RIGHT : 0, 0, false, "")), name -> {
                BackgroundReadback background = null;
                if (name.equals("04-before-install") || name.equals("05-install")) {
                    background = new BackgroundReadback(session.width(), GameplayCaptureSession.HEIGHT);
                    GameServices.specialRenderEffectRegistry().register(background);
                }
                RgbaImage image = session.render();
                ScreenshotCapture.savePNG(image, out.resolve(name + ".png"));
                if (background != null) {
                    assertNotNull(background.image, "background pass produced a picture");
                    assertEquals(2L, Arrays.stream(background.image.pixels()).distinct().limit(2).count(),
                            "background contains rendered scenery");
                    var difference = ScreenshotCapture.imagesMatch(image, background.image, 0);
                    assertTrue(difference.diffCount() > 1_000, "background excludes foreground and sprites");
                    ScreenshotCapture.savePNG(background.image, out.resolve(name + "-background.png"));
                }
                return image;
            });
        }
    }

    private static void runProbe(AbstractPlayableSprite player, Consumer<Boolean> step, Capture capture)
            throws Exception {
        LevelManager manager = GameServices.level();
        Camera camera = GameServices.camera();
        defeatEhzBoss(player, step);

        int preparedBefore = manager.preparedLevelInstallCount();
        assertTrue(manager.prepareActTransitionLevelLoad(CPZ, ACT_2, null));
        // Queue a barrier behind the real worker job. The unpaced test loop can finish
        // 180 simulated frames faster than gameplay does. Never wait in the install step.
        var workerFinished = new CountDownLatch(1);
        var barrier = new LevelLoadPreparer();
        barrier.prepare(barrier, 0, null, () -> {
            workerFinished.countDown();
            return null;
        });

        var floor = findFlatEhzFloor(player);
        repeatEhzFloor(manager, floor);
        NativePositionOps.addYPosPreserveSubpixel(player, floor.heightAdjustment());
        player.setInvulnerableFrames(0);
        player.setRingCount(17);
        player.giveShield();
        player.setGSpeed((short) 0x580);
        player.setXSpeed((short) 0x580);
        camera.setMaxX((short) 0x2A00);
        int wraps = 0;
        int firstWrapFrame = -2;
        int beforeWrapBgScroll = 0;
        for (int frame = 0; frame < RUNWAY_FRAMES; frame++) {
            camera.setMinX((short) 0x2900);
            step.accept(true);
            assertEquals(0, manager.getCurrentZone(), "EHZ keeps simulating on the runway");
            assertFalse(player.getAir(), "grounded on runway frame " + frame);
            assertEquals(0, player.getAngle(), "flat ground on runway frame " + frame);
            if (camera.getX() >= WRAP_CAMERA_X) {
                boolean first = wraps == 0;
                if (first) {
                    firstWrapFrame = frame;
                    beforeWrapBgScroll = (short) GameServices.parallax().getHScrollForShader()[120];
                    capture.frame("01-before-wrap");
                }
                wrapPlayerAndCamera(player, camera);
                wraps++;
                if (first) {
                    capture.frame("02-wrap");
                }
            } else if (frame == firstWrapFrame + 1) {
                int nextBgScroll = (short) GameServices.parallax().getHScrollForShader()[120];
                System.out.printf("Wrap: camera rebased by -%d, BG line 120 scroll %d -> %d on the next step%n",
                        PERIOD, beforeWrapBgScroll, nextBgScroll);
                capture.frame("03-after-wrap");
            }
        }
        assertTrue(wraps >= 5, "multiple runway wraps");
        assertTrue(workerFinished.await(10, TimeUnit.SECONDS), "prepared worker completed");
        barrier.discard();

        int screenX = player.getCentreX() - camera.getXCopy();
        int screenY = player.getCentreY() - camera.getYCopy();
        int worldCameraX = camera.getX();
        int worldCameraY = camera.getY();
        int oldBgX = GameServices.parallax().getBgCameraX();
        short oldBgY = GameServices.parallax().getVscrollFactorBG();
        int oldBgHScroll = (short) GameServices.parallax().getHScrollForShader()[120];
        short groundSpeed = player.getGSpeed();
        short xSpeed = player.getXSpeed();
        int dx = CPZ_ENTRY_X - player.getCentreX();
        int dy = CPZ_ENTRY_Y - player.getCentreY();
        RgbaImage outgoing = capture.frame("04-before-install");

        manager.requestSeamlessTransition(SeamlessLevelTransitionRequest.builder(RELOAD_TARGET_LEVEL)
                .targetZoneAct(CPZ, ACT_2)
                .playerOffset(dx, dy)
                .cameraOffset(dx, dy)
                .preserveOffsetCameraPosition(true)
                .preserveLevelGamestate(true)
                .objectSurvivalPolicy(CLEAN_ENTRY)
                .showInLevelTitleCard(false)
                .musicOverrideId(Sonic2Music.CHEMICAL_PLANT.id)
                .build());
        step.accept(true);

        assertEquals(CPZ, manager.getCurrentZone());
        assertEquals(ACT_2, manager.getCurrentAct());
        assertEquals(preparedBefore + 1, manager.preparedLevelInstallCount(), "install took the worker build");
        assertEquals(CPZ_ENTRY_X, player.getCentreX());
        assertEquals(CPZ_ENTRY_Y, player.getCentreY());
        assertEquals(screenX, player.getCentreX() - camera.getXCopy());
        assertEquals(screenY, player.getCentreY() - camera.getYCopy());
        assertTrue(camera.getX() < CPZ_LOCK_CAMERA_X, "arrival is before the native camera lock");
        assertEquals(groundSpeed, player.getGSpeed());
        assertEquals(xSpeed, player.getXSpeed());
        assertEquals(17, player.getRingCount());
        assertTrue(player.hasShield());
        assertFalse(GameServices.gameState().isBossDefeatedFlag());
        var events = ((Sonic2LevelEventManager) GameServices.module().getLevelEventProvider()).getCpzEventsForTest();
        assertEquals(0, events.getEventRoutine());
        assertFalse(events.isCpzWaterTriggered());
        RgbaImage incoming = capture.frame("05-install");

        System.out.printf("Runway: %d executed steps, %d wraps; player screen (%d,%d), speed $%04X%n",
                RUNWAY_FRAMES, wraps, screenX, screenY, xSpeed);
        System.out.printf("Install: FG camera ($%04X,$%04X) -> ($%04X,$%04X); "
                        + "BG source X/V/line120 %d/%d/%d -> %d/%d/%d%n",
                worldCameraX, worldCameraY, (int) camera.getX(), (int) camera.getY(),
                oldBgX, (int) oldBgY, oldBgHScroll, GameServices.parallax().getBgCameraX(),
                (int) GameServices.parallax().getVscrollFactorBG(),
                (int) (short) GameServices.parallax().getHScrollForShader()[120]);
        if (outgoing != null) {
            compareCutoverPixels(outgoing, incoming);
        }

        int lockSteps = 0;
        while (events.getEventRoutine() < 4 && lockSteps < 30) {
            step.accept(true);
            lockSteps++;
            assertFalse(player.getAir(), "CPZ entry stays grounded on approach step " + lockSteps);
            assertEquals(0, player.getAngle(), "CPZ approach ground angle");
            if (lockSteps == 1) {
                capture.frame("05a-first-cpz-step");
                System.out.printf("First CPZ step BG source X/V/line120 %d/%d/%d%n",
                        GameServices.parallax().getBgCameraX(),
                        (int) GameServices.parallax().getVscrollFactorBG(),
                        (int) (short) GameServices.parallax().getHScrollForShader()[120]);
            }
        }
        assertEquals(4, events.getEventRoutine());
        assertEquals(CPZ_LOCK_CAMERA_X, camera.getMinX());
        assertEquals(CPZ_LOCK_CAMERA_X, camera.getMaxX());
        assertEquals(1, GameServices.gameState().getCurrentBossId());
        capture.frame("06-cpz-lock");
        for (int i = 0; i < 90; i++) {
            step.accept(false);
        }
        assertEquals(6, events.getEventRoutine());
        assertTrue(manager.getObjectManager().getActiveObjects().stream()
                .anyMatch(Sonic2CPZBossInstance.class::isInstance));
        System.out.printf("Native CPZ lock: %d steps after install%n", lockSteps);
    }

    private static void defeatEhzBoss(AbstractPlayableSprite player, Consumer<Boolean> step) {
        player.setInvulnerableFrames(600);
        for (int frame = 0; frame < 540; frame++) {
            step.accept(false);
            var boss = GameServices.level().getObjectManager().getActiveObjects().stream()
                    .filter(Sonic2EHZBossInstance.class::isInstance)
                    .map(Sonic2EHZBossInstance.class::cast)
                    .filter(candidate -> candidate.getCollisionFlags() != 0)
                    .findFirst();
            if (boss.isPresent()) {
                boss.get().collapseToFinalHit();
                boss.get().onPlayerAttack(player, null);
                assertTrue(boss.get().defeated());
                return;
            }
        }
        fail("Native EHZ boss never became vulnerable");
    }

    private static FloorSource findFlatEhzFloor(AbstractPlayableSprite player) {
        int feetY = player.getCentreY() + player.getYRadius();
        var sensor = new GroundSensor(player, Direction.DOWN, (byte) 0, (byte) player.getYRadius(), true);
        for (int width : new int[] { PERIOD, Chunk.CHUNK_WIDTH }) {
            for (int x = 0x2900; x < 0x2C00; x += width) {
                int dx = x - player.getCentreX();
                var first = sensor.scan((short) dx, (short) 0);
                int adjustment = first.distance();
                if (Math.abs(adjustment) > 12) {
                    continue;
                }
                boolean flat = true;
                for (int pixel = 0; pixel < width; pixel++) {
                    var sample = sensor.scan((short) (dx + pixel), (short) 0);
                    // Player_Angle rounds an odd collision angle (e.g. $FF for a
                    // full solid tile) to the current cardinal direction. Require
                    // real support and a constant height as well as that angle.
                    boolean floorAngle = sample.angle() == 0 || (sample.angle() & 1) != 0;
                    if (sample.tileId() == 0 || !floorAngle || sample.distance() != adjustment) {
                        flat = false;
                        break;
                    }
                }
                if (flat) {
                    System.out.printf("EHZ flat source: world X=$%04X, width=%d, floor adjustment=%d%n",
                            x, width, adjustment);
                    return new FloorSource(x, width, adjustment, (feetY + adjustment + 1) / PERIOD);
                }
            }
        }
        throw new AssertionError("No flat native EHZ terrain within 12 pixels of the departure floor");
    }

    private static void repeatEhzFloor(LevelManager manager, FloorSource floor) {
        Level level = manager.getCurrentLevel();
        Map map = level.getMap();
        int sourceColumn = floor.x() / PERIOD;
        GameServices.zoneLayoutMutationPipeline().queue(context -> {
            for (int row = 0; row < map.getHeight(); row++) {
                int cell = Byte.toUnsignedInt(map.getValue(0, sourceColumn, row));
                if (row == floor.blockRow() && floor.width() < PERIOD) {
                    // Only the floor row needs stitching. Copy into an unreferenced layout
                    // block so the native background and its source definitions remain intact.
                    int side = level.getChunksPerBlockSide();
                    int stripeColumn = (floor.x() % PERIOD) / Chunk.CHUNK_WIDTH;
                    int[] block = level.getBlock(cell).saveState();
                    for (int y = 0; y < side; y++) {
                        int start = y * side;
                        Arrays.fill(block, start, start + side, block[start + stripeColumn]);
                    }
                    cell = unusedBlock(level);
                    context.surface().restoreBlockState(cell, block);
                }
                for (int x = 0x2900; x < 0x2C00; x += PERIOD) {
                    context.surface().setBlockInMapWithoutRedraw(0, x / PERIOD, row, cell);
                }
            }
            return MutationEffects.foregroundRedraw();
        });
        manager.flushQueuedLayoutMutations();
    }

    private static int unusedBlock(Level level) {
        boolean[] used = new boolean[256];
        for (byte cell : level.getMap().getData()) {
            used[Byte.toUnsignedInt(cell)] = true;
        }
        for (int index = 1; index < Math.min(level.getBlockCount(), used.length); index++) {
            if (!used[index]) {
                return index;
            }
        }
        throw new AssertionError("EHZ has no unreferenced block for a repeated floor strip");
    }

    private record FloorSource(int x, int width, int heightAdjustment, int blockRow) {}

    private static void wrapPlayerAndCamera(AbstractPlayableSprite player, Camera camera) {
        int playerScreenX = player.getCentreX() - camera.getXCopy();
        int xFraction = player.getXSubpixelRaw();
        short speed = player.getGSpeed();
        NativePositionOps.addXPosPreserveSubpixel(player, -PERIOD);
        camera.setX((short) (camera.getX() - PERIOD));
        assertEquals(playerScreenX, player.getCentreX() - camera.getXCopy());
        assertEquals(xFraction, player.getXSubpixelRaw());
        assertEquals(speed, player.getGSpeed());
    }

    private static void compareCutoverPixels(RgbaImage before, RgbaImage after) {
        int upper = 0;
        int lower = 0;
        for (int y = 0; y < before.height(); y++) {
            for (int x = 0; x < before.width(); x++) {
                if (before.argb(x, y) != after.argb(x, y)) {
                    if (y < 100) {
                        upper++;
                    } else if (y >= 190) {
                        lower++;
                    }
                }
            }
        }
        assertTrue(upper > 1_000, "cutover visibly changes the upper background");
        assertTrue(lower > 1_000, "cutover visibly changes the lower terrain");
        System.out.printf("Cutover pixel changes: upper rows 0-99 = %d; lower rows 190-223 = %d%n", upper, lower);
    }

    private static final class BackgroundReadback implements SpecialRenderEffect {
        private final int width;
        private final int height;
        private RgbaImage image;

        private BackgroundReadback(int width, int height) {
            this.width = width;
            this.height = height;
        }

        @Override
        public SpecialRenderEffectStage stage() {
            return SpecialRenderEffectStage.AFTER_BACKGROUND;
        }

        @Override
        public void render(SpecialRenderEffectContext context) {
            if (image == null) {
                // Queue the read after the background GPU commands and ahead of Plane A.
                context.graphicsManager().registerCommand((cx, cy, cw, ch) ->
                        image = ScreenshotCapture.captureFramebuffer(width, height));
            }
        }
    }

    @FunctionalInterface
    private interface Capture {
        RgbaImage frame(String name) throws IOException;
    }
}
