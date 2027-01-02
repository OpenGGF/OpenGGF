package com.openggf;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.game.GameServices;
import com.openggf.game.sonic1.constants.Sonic1AnimationIds;
import com.openggf.game.sonic1.objects.bosses.Sonic1FZBossInstance;
import com.openggf.game.sonic1.objects.bosses.Sonic1LZBossInstance;
import com.openggf.graphics.RgbaImage;
import com.openggf.graphics.ScreenshotCapture;
import com.openggf.level.LevelFrameRuntimeAccess;
import com.openggf.level.LevelManager;
import com.openggf.level.PreparedLevelWorkerTestSync;
import com.openggf.level.objects.SolidContact;
import com.openggf.sprites.NativePositionOps;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.glfw.GLFW.*;

/** Shared approaches and scripted boss contacts for the two classic cartridges. */
abstract class BossRushClassicRoute extends BossRushSceneFixture {
    Path output;
    String prefix = "";
    private int timeAtEntry;
    String arrivalFrom;

    void approach(String id) throws Exception {
        int elapsed = timeAtEntry = loop.hostedRuns.hudTimeFrames();
        int zone = List.of(IDS).indexOf(id);
        if (zone >= 0) {
            approach(ARENA_MIN[zone], ARENA_MAX[zone], elapsed);
            saveClassic(id + "-trigger");
            return;
        }
        input.handleKeyEvent(right, GLFW_PRESS);
        tick(); // discard the outgoing arena sample at the install boundary
        if (id.equals("MZ")) {
            // Hop onto the first stone bank, then jump over the second lava pool.
            advanceUntil(() -> player().getCentreX() >= 0x1758 && !player().getAir(), 480, "Marble ridge");
            input.handleKeyEvent(jump, GLFW_PRESS);
            tick();
            input.handleKeyEvent(jump, GLFW_RELEASE);
            advanceUntil(() -> !player().getAir() && player().getCentreX() >= 0x1800, 140, "Marble bank");
            advanceUntil(() -> player().getCentreX() >= 0x1830, 140, "Marble second takeoff");
            input.handleKeyEvent(jump, GLFW_PRESS);
        }
        advanceUntil(() -> driver.step != null && driver.step.bossArenaActive(), 600, id + " native trigger");
        assertEquals(elapsed, loop.hostedRuns.hudTimeFrames(), "start the clock at the trigger");
        if (id.equals("MZ")) input.handleKeyEvent(jump, GLFW_RELEASE);
        if (!List.of("LZ", "FZ", "SBZ").contains(id)) input.handleKeyEvent(right, GLFW_RELEASE);
        tick();
        saveClassic(id + "-trigger");
        assertEquals(elapsed + 1, loop.hostedRuns.hudTimeFrames(), id + " clock runs");
    }

    void resolve(String id) throws Exception {
        player().setInvulnerableFrames(2500);
        int zone = List.of(IDS).indexOf(id);
        if (zone >= 0) {
            defeat(timeAtEntry);
            saveResolution(id);
            return;
        }
        switch (id) {
            case "SBZ" -> { } // Eggman must walk up to the switch and drop the floor.
            case "LZ" -> {
                advanceUntil(() -> vulnerableBoss() instanceof Sonic1LZBossInstance boss
                        && boss.getState().routineSecondary >= 2, 300, "ship starts climbing");
                input.handleKeyEvent(right, GLFW_RELEASE);
                // Assist the climb to the summit while the ship runs its own waypoint sequence.
                NativePositionOps.writeXPosResetSubpixel(player(), 0x1EF0);
                NativePositionOps.writeYPosResetSubpixel(player(), 0xEC);
                player().setXSpeed((short) 0);
                player().setYSpeed((short) 0);
                player().setGSpeed((short) 0);
            }
            case "FZ" -> {
                advanceUntil(() -> exposedCylinder() != null, 800, "Eggman descends into the room");
                assertArenaFramed(id);
                var boss = exposedCylinder();
                duringObjectPass(() -> {
                    boss.collapseToFinalHit();
                    int y = player().getCentreY();
                    NativePositionOps.writeYPosResetSubpixel(player(), boss.getY());
                    player().setAnimationId(Sonic1AnimationIds.ROLL);
                    boss.onSolidContact(player(), new SolidContact(false, true, false, false, false), 0);
                    NativePositionOps.writeYPosResetSubpixel(player(), y);
                });
            }
            default -> {
                if (id.equals("SYZ")) {
                    // Brake on the central blocks before Eggman reaches the last one.
                    int left = GameServices.configuration().getInt(SonicConfiguration.LEFT);
                    input.handleKeyEvent(left, GLFW_PRESS);
                    advanceUntil(() -> player().getGSpeed() <= 0, 90, "brake on the Spring Yard floor");
                    input.handleKeyEvent(left, GLFW_RELEASE);
                } else if (id.equals("WFZ")) {
                    // ObjC5_CaseBoundary (s2.asm:81399-81411) lowers the camera maximum.
                    // Jump up onto the platforms to bring the laser case into view on a cold start.
                    advanceUntil(() -> vulnerableBoss() != null, 1200, "Wing Fortress opens the case");
                    if (vulnerableBoss().getY() < GameServices.camera().getY()) input.handleKeyEvent(jump, GLFW_PRESS);
                }
                advanceUntil(() -> {
                    var boss = vulnerableBoss();
                    if (boss == null) return false;
                    if (id.equals("MZ") && boss.getState().routineSecondary == 0) return false; // still flying in
                    var camera = GameServices.camera();
                    int x = boss.getX() - camera.getX();
                    int y = boss.getY() - camera.getY();
                    return x >= 0 && x < screenWidth && boss.getX() < camera.getMaxX() + WIDTH
                            && y >= 0 && y < screenHeight;
                }, 1200, id + " attackable body inside the viewport");
                input.handleKeyEvent(jump, GLFW_RELEASE);
                if (!id.equals("WFZ")) assertArenaFramed(id);
                if (arrivalFrom != null) saveClassic(arrivalFrom + "-fight");
                hitDuringObjectPass(vulnerableBoss(), true);
            }
        }
        advanceUntil(() -> driver.step.bossDefeated(), id.equals("LZ") || id.equals("SBZ") ? 1600 : 16,
                id + " native resolution");
        player().setInvulnerableFrames(0);
        saveResolution(id);
        input.handleKeyEvent(right, GLFW_RELEASE);
    }

    private void saveResolution(String id) throws Exception {
        saveClassic(id + "-resolved");
        if (output == null) return;
        var join = driver.handle.runwayJoin();
        // The support's widest part extends 24 pixels to the right of the join.
        assertTrue(join == null || join.x() + 24 <= 0, () -> id + " still shows its approach " + join);
    }

    private Sonic1FZBossInstance exposedCylinder() {
        return GameServices.level().getObjectManager().getActiveObjects().stream()
                .filter(Sonic1FZBossInstance.class::isInstance).map(Sonic1FZBossInstance.class::cast)
                .filter(b -> b.getState().routineSecondary == 2 && b.getY() > 0x510 && b.getY() < 0x5B0)
                .findFirst().orElse(null);
    }

    void depart(String id) throws Exception {
        var source = GameServices.level();
        var linked = id.equals("DEZ1");
        boolean expectedStop = driver.pitStopDueAfter(driver.splitFrames().size() - 1);
        int clock = loop.hostedRuns.hudTimeFrames();
        int zone = List.of(IDS).indexOf(id);
        if (zone >= 0) {
            int loads = driver.loads;
            advanceUntil(() -> GameServices.camera().getMaxX() > ARENA_MAX[zone]
                            || driver.step.playerDead() || driver.loads != loads,
                    850, id + " native escape widens the bounds");
            assertFalse(driver.step.playerDead(), () -> id + " safe escape " + driver.step);
            assertEquals(loads, driver.loads, id + " no restart waiting for the escape");
            player().setInvulnerableFrames(0);
        }
        input.handleKeyEvent(right, GLFW_PRESS);
        boolean continued = !expectedStop;
        int start = -1;
        int ringsAtOpening = -1;
        boolean raisedOilOceanView = false;
        boolean drawn = false;
        boolean climbLip = id.equals("HTZ") && player().getCentreY() > 0x500;
        RgbaImage previous = null;
        for (int i = 0; i < 1650; i++) {
            if (linked && expectedStop && driver.startsRunway()) input.handleKeyEvent(jump, GLFW_PRESS);
            if (start < 0 && screenWidth > 426 && id.equals("CNZ")) {
                // Clear the right flipper instead of running back down the bowl.
                input.handleKeyEvent(jump, i % 90 >= 30 && i % 90 < 70 ? GLFW_PRESS : GLFW_RELEASE);
            }
            if (id.equals("HTZ") && start < 0) {
                // The wide lock can leave the runner against the first lip.
                // Hop onto it, then use the island as the run-up across the gap.
                if (climbLip && i < 12) input.handleKeyEvent(jump, i < 3 ? GLFW_PRESS : GLFW_RELEASE);
                if (!player().getAir() && player().getCentreX() >= 0x2FEC) input.handleKeyEvent(jump, GLFW_PRESS);
            }
            tick();
            assertTrue(driver.handle.isActive(), id + " keeps the run");
            assertFalse(loop.resolveFadeManager().isActive(), () -> id + " unexpected "
                    + loop.resolveFadeManager().getState() + " at " + driver.step
                    + ", camera %04x/%04x, player %04x/%04x".formatted((int) GameServices.camera().getX(),
                    (int) GameServices.camera().getY(), (int) player().getCentreX(), (int) player().getCentreY()));
            assertFalse(driver.step.playerDead(), () -> id + " alive during exit " + driver.step);
            assertEquals(clock, loop.hostedRuns.hudTimeFrames(), id + " clock paused");
            if (!expectedStop) {
                assertFalse(driver.restStopVisible(), id + " should not open a pit stop");
                assertNull(driver.stopView(), id + " should not open a stop view");
                if (linked && !driver.currentEncounterId().equals(id)) {
                    assertSame(source, GameServices.level());
                    assertFalse(LevelFrameRuntimeAccess.onRunwayStrip(source));
                    assertTrue(driver.step.race().suspended(), "the held race clock extends through the corridor");
                    assertFalse(driver.step.bossArenaActive());
                    saveClassic(id + "-corridor");
                    return;
                }
            }
            boolean opened = expectedStop ? driver.restStopVisible()
                    : !linked && (source != GameServices.level() || LevelFrameRuntimeAccess.onRunwayStrip(source));
            if (opened && start < 0) {
                assertEquals(id, driver.restStopSplitId());
                if (!linked && source == GameServices.level()) {
                    com.openggf.level.RunwayGroundCheck.departure(id, driver.exitExtensionX());
                }
                input.handleKeyEvent(jump, GLFW_RELEASE);
                start = i;
                ringsAtOpening = driver.handle.playerRings();
            }
            if (start < 0) continue;
            if (!linked && source == GameServices.level()) {
                assertEquals(ringsAtOpening, driver.handle.playerRings(), id + " no pickups while waiting");
                assertTrue(!LevelFrameRuntimeAccess.runwayOwnsPicture(source)
                        || source.getRingManager().getActiveSpawns().isEmpty(), id + " arena rings leave with the room");
            }
            int since = i - start;
            if (output != null && driver.restStopVisible()) verifyMovingSupplies(id);
            if (!drawn && output != null && driver.restStopVisible()
                    && driver.stopView().runnerX() >= 161) {
                saveClassic(id + "-stop");
                verifyStopPicture(id, linked);
                drawn = true;
            }
            if (linked) {
                // No RunStep is emitted while the native act is held. Its
                // last sample still describes the completed fight.
                assertTrue(LevelFrameRuntimeAccess.runwayHoldsClock(source), id + " holds the race clock");
            } else {
                assertTrue(driver.step.race().suspended(), id + " holds the race clock");
            }
            if (id.equals("SYZ") && since == 24 && source == GameServices.level()) {
                assertFalse(player().isOnObject(), "the boss blocks have retired");
                assertFalse(player().getAir());
                assertEquals(0x561, player().getCentreY() + player().getYRadius() + 1,
                        "the runner stands on the donor's one-way surface");
            }
            if (!linked && since == 4 && source == GameServices.level()) PreparedLevelWorkerTestSync.awaitSubmittedWork();
            if (id.equals("OOZ") && expectedStop && !continued) {
                // LevEvents_OOZ2_Routine3 (s2.asm:21376-21381) locks the top
                // below the headroom required by the capsule bank's monitors.
                var camera = GameServices.camera();
                if (since == 0) assertEquals(0x1D8, camera.getMinY());
                if (driver.restStopVisible()) {
                    raisedOilOceanView |= camera.getMinY() < 0x1D8;
                } else {
                    assertTrue(raisedOilOceanView, "the stop borrowed headroom");
                    assertSame(source, GameServices.level());
                    assertEquals(0x1D8, camera.getMinY());
                    assertEquals(0x1D8, camera.getMinYTarget());
                }
            }
            if (!driver.restStopVisible()) continued = true;
            if (source != GameServices.level()) {
                assertFalse(linked, "linked fights stay in their own native act");
                assertTrue(continued);
                assertFalse(driver.step.bossArenaActive());
                var target = GameServices.level();
                assertFalse(LevelFrameRuntimeAccess.onRunwayStrip(target));
                assertTrue(LevelFrameRuntimeAccess.runwayHoldsClock(target));
                com.openggf.level.RunwayGroundCheck.approach("after " + id);
                assertTrue(player().getGSpeed() > 0, "carry running velocity");
                if (output != null) {
                    var first = drawRun();
                    ScreenshotCapture.saveFramePNG(previous, output.resolve(prefix + id + "-before.png"));
                    ScreenshotCapture.saveFramePNG(first, output.resolve(prefix + id + "-install.png"));
                    assertFalse(java.util.Arrays.equals(previous.pixels(), first.pixels()), id + " no repeated picture");
                    assertTrue(driver.handle.runwayJoin().x() >= GameServices.camera().getWidth(),
                            "publish before the boundary is visible");
                    for (int step = 1; step <= 24; step++) {
                        tick();
                        var frame = drawRun();
                        assertFalse(loop.resolveFadeManager().isActive());
                        if (step == 24) {
                            assertTrue(driver.handle.runwayJoin().x() < GameServices.camera().getWidth(),
                                    "the physical join enters from ahead");
                            assertStockJoin(frame, driver.handle.runwayJoin().x(), id);
                            ScreenshotCapture.saveFramePNG(frame, output.resolve(prefix + id + "-approach.png"));
                        }
                    }
                }
                return;
            }
            if (output != null) {
                previous = drawRun();
                if (since == 2 || since == 24 || linked && since == 240) {
                    ScreenshotCapture.saveFramePNG(previous, output.resolve(prefix + id + "-run-" + since + ".png"));
                }
            }
            if (linked && since == 0) {
                assertLinkedEntrance();
                assertFalse(driver.stopView().grounded(), "the opening jump reaches the new runner");
                steerStop(0);
                checkStopPause();
            }
            if (linked && since == 36 && driver.restStopOffersShield()) {
                takeMonitor(com.openggf.game.mutators.MonitorContent.BASIC_SHIELD);
                assertEquals(com.openggf.game.ShieldType.BASIC, driver.handle.playerShield());
            }
            if (linked && since == 600) steerStop(com.openggf.sprites.playable.AbstractPlayableSprite.INPUT_RIGHT);
            if (linked && continued) {
                assertSame(source, GameServices.level());
                assertFalse(LevelFrameRuntimeAccess.onRunwayStrip(source));
                var held = driver.step;
                tick();
                assertNotSame(held, driver.step, "the corridor resumes on the next input");
                assertTrue(driver.step.race().suspended(), "the held race clock extends through the corridor");
                assertFalse(driver.step.bossArenaActive());
                saveClassic(id + "-corridor");
                return;
            }
        }
        fail(id + " no native passage after escape " + driver.step);
    }

    private void checkStopPause() throws Exception {
        var start = driver.stopView();
        var held = driver.step;
        int pause = GameServices.configuration().getInt(SonicConfiguration.PAUSE_KEY);
        input.handleKeyEvent(pause, GLFW_PRESS);
        tick();
        assertTrue(loop.isPaused(), "Start can pause the hosted stop");
        input.handleKeyEvent(pause, GLFW_RELEASE);
        for (int i = 0; i < 48; i++) tick();
        assertEquals(start, driver.stopView(), "a paused airborne runner stays in place");
        input.handleKeyEvent(pause, GLFW_PRESS);
        tick();
        input.handleKeyEvent(pause, GLFW_RELEASE);
        assertFalse(loop.isPaused());
        assertSame(held, driver.step, "the fight stays held through pause and resume");
    }

    /** Exercise the creator boundary as well as the two-plane shader. */
    private void assertStockJoin(RgbaImage frame, int edge, String id) {
        int width = com.openggf.camera.CameraPresentationAccess.width(GameServices.camera());
        int anchor = com.openggf.level.objects.HudProfileAccess.nativeOriginX(GameServices.graphics(), width);
        int support = 0, labels = 0;
        for (int x = 0; x < screenWidth; x++) {
            int column = (2 * x + 1) * width / (2 * screenWidth);
            if (column >= edge && column < edge + 2) {
                for (int y = 64; y < 128; y++) {
                    if (frame.argb(x, y) == com.openggf.mods.ui.MenuTheme.CAP_EDGE) support++;
                }
            }
            // Final Zone's front wall covers the whole label area when the
            // exit runs past it. Both yellow rows must stay over that wall.
            if (id.equals("FZ") && column >= anchor + 16 && column < anchor + 56) {
                for (int y = 8; y < 40; y++) {
                    if ((frame.argb(x, y) & 0xFFFFFF) == 0xFFFF00) labels++;
                }
            }
        }
        assertTrue(support > 32, id + " missing support at " + edge + " pixels=" + support);
        if (id.equals("FZ")) assertTrue(labels >= 300, "SCORE and TIME over the wall, ink=" + labels);
    }

    private RgbaImage drawRun() {
        renderGameplay(LevelManager.LevelRenderOptions.gameplay());
        loop.renderHostedRunOverlay();
        return captureViewport();
    }

    void saveClassic(String name) throws Exception {
        if (output != null) ScreenshotCapture.saveFramePNG(drawRun(), output.resolve(prefix + name + ".png"));
    }
}
