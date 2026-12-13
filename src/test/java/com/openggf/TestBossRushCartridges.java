package com.openggf;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.game.GameServices;
import com.openggf.game.sonic1.constants.Sonic1AnimationIds;
import com.openggf.game.sonic1.objects.bosses.Sonic1FZBossInstance;
import com.openggf.game.sonic1.objects.bosses.Sonic1LZBossInstance;
import com.openggf.graphics.GraphicsManager;
import com.openggf.graphics.RgbaImage;
import com.openggf.graphics.ScreenshotCapture;
import com.openggf.level.LevelFrameRuntimeAccess;
import com.openggf.level.LevelManager;
import com.openggf.level.PreparedLevelWorkerTestSync;
import com.openggf.level.objects.SolidContact;
import com.openggf.mods.run.RunEndReason;
import com.openggf.sprites.NativePositionOps;
import com.openggf.tests.TestSessionOutputPaths;
import com.openggf.tools.PresentationOffscreenTestContext;
import openggf.bossrush.BossRushTestDriver;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.glfw.GLFW.*;

/** Runs the real bundled host against stock level events, bosses, rest inputs and retries. */
class TestBossRushCartridges extends BossRushSceneFixture {
    private Path output;
    private int timeAtEntry;
    private String arrivalFrom;

    @ParameterizedTest
    @CsvSource({"s1,GHZ", "s1,MZ", "s1,SYZ", "s1,LZ", "s1,SLZ", "s1,SBZ", "s1,FZ", "s2,WFZ", "s2,DEZ1"})
    void retry(String game, String id) throws Exception {
        boot(false, List.of(game));
        open(new BossRushTestDriver(id));
        approach(id);
        killPlayer();
        int failed = loop.hostedRuns.hudTimeFrames();
        advanceUntil(() -> driver.loads == 2, 750, id + " native death retry");
        assertEquals(3, driver.handle.playerRings());
        assertEquals(failed, loop.hostedRuns.hudTimeFrames());
        approach(id);
        resolve(id);
        advanceUntil(() -> driver.ended == RunEndReason.LEFT, 140, "return to results");
        assertEquals(1, driver.result().retries());
        assertTrue(driver.result().cleared());
        assertEquals(failed + driver.splitFrames().getFirst(), driver.result().totalFrames());
    }

    @ParameterizedTest
    @CsvSource({"GHZ,MZ", "MZ,SYZ", "SYZ,LZ", "LZ,SLZ", "SLZ,SBZ", "SBZ,FZ", "FZ,EHZ",
            "MTZ,WFZ", "WFZ,DEZ1", "DEZ1,DEZ2"})
    void cross(String first, String second) throws Exception {
        screenWidth = Integer.getInteger("openggf.test.trackWidth", WIDTH);
        boolean render = PresentationOffscreenTestContext.requested();
        try (var context = render ? PresentationOffscreenTestContext.openConfigured(screenWidth, HEIGHT,
                PresentationOffscreenTestContext.LegacyProfile.CORE_41) : null) {
            try {
                boot(render, List.of("s1", "s2"));
                if (render) {
                    output = TestSessionOutputPaths.diagnostics(Path.of("target"), "boss-rush-classics-" + screenWidth);
                    Files.createDirectories(output);
                }
                open(new BossRushTestDriver(first, second));
                var handle = driver.handle;
                approach(first);
                resolve(first);
                depart(first);
                assertSame(handle, driver.handle);
                assertEquals(1, driver.loads);
                arrivalFrom = first;
                approach(second);
                save(first + "-arena");
                resolve(second);
                advanceUntil(() -> driver.ended == RunEndReason.LEFT, 140, "return to results");
                assertTrue(driver.result().cleared());
                assertEquals(2, driver.splitFrames().size());
                assertEquals(driver.splitFrames().stream().mapToInt(Integer::intValue).sum(), driver.result().totalFrames());
            } finally {
                if (render) {
                    close();
                    GraphicsManager.getInstance().cleanup();
                }
            }
        }
    }

    @ParameterizedTest
    @CsvSource({"ALL,23,true", "RINGS,23,false", "SHIELD,0,true", "NONE,0,false"})
    void carryOnlyIntoLastFight(String carry, int rings, boolean shield) throws Exception {
        boot(false, List.of("s2"));
        open(BossRushTestDriver.finale("sonic", carry, "EHZ", "DEZ1", "DEZ2"));
        approach("EHZ");
        driver.handle.setPlayerLoadout(23, com.openggf.game.ShieldType.BASIC);
        resolve("EHZ");
        depart("EHZ");
        approach("DEZ1");
        var carried = shield ? com.openggf.game.ShieldType.BASIC : null;
        assertEquals(rings, driver.handle.playerRings(), "apply carry before the corridor pair");
        assertEquals(carried, driver.handle.playerShield());
        resolve("DEZ1");
        input.handleKeyEvent(right, GLFW_PRESS);
        advanceUntil(driver::restStopVisible, 1250, "final card");
        tick();
        pressPad(GLFW_GAMEPAD_BUTTON_X);
        assertFalse(driver.restStopVisible());
        approach("DEZ2");
        assertEquals(rings, driver.handle.playerRings());
        assertEquals(carried, driver.handle.playerShield());
        killPlayer();
        advanceUntil(() -> driver.loads == 2, 750, "retry at the filtered entry to Silver Sonic");
        assertEquals(rings, driver.handle.playerRings());
        assertEquals(carried, driver.handle.playerShield());
        assertEquals(0x170, player().getCentreX());
        assertEquals(1, driver.splitFrames().size());
        approach("DEZ1");
        assertEquals(rings, driver.handle.playerRings());
        assertEquals(carried, driver.handle.playerShield());
    }

    @ParameterizedTest
    @CsvSource({"320,false", "426,true"})
    void linkedRetry(int width, boolean afterWingFortress) throws Exception {
        screenWidth = width;
        boot(false, List.of("s1", "s2"));
        var route = afterWingFortress ? new String[]{"WFZ", "DEZ1", "DEZ2", "GHZ"}
                : new String[]{"DEZ1", "DEZ2", "GHZ"};
        open(new BossRushTestDriver(route));
        if (afterWingFortress) {
            approach("WFZ");
            resolve("WFZ");
            depart("WFZ");
        }
        int rings = driver.handle.playerRings();
        approach("DEZ1");
        resolve("DEZ1");
        depart("DEZ1");
        approach("DEZ2");
        killPlayer();
        int failed = loop.hostedRuns.hudTimeFrames();
        advanceUntil(() -> driver.loads == 2, 750, "linked retry");
        assertEquals(rings, driver.handle.playerRings());
        assertNull(driver.handle.playerShield(), "restore supplies from before the pair");
        assertEquals(0x170, player().getCentreX());
        assertEquals(afterWingFortress ? 1 : 0, driver.splitFrames().size());
        assertEquals(failed, loop.hostedRuns.hudTimeFrames());
        approach("DEZ1");
        resolve("DEZ1");
        depart("DEZ1");
        approach("DEZ2");
        resolve("DEZ2");
        depart("DEZ2");
        approach("GHZ");
        resolve("GHZ");
        advanceUntil(() -> driver.ended == RunEndReason.LEFT, 140, "return to results");
        assertEquals(1, driver.result().retries());
        assertTrue(driver.result().cleared());
        assertEquals(route.length, driver.splitFrames().size());
        assertTrue(driver.result().totalFrames() > driver.splitFrames().stream().mapToInt(Integer::intValue).sum());
    }

    @ParameterizedTest
    @CsvSource({"426,false", "320,true"})
    void classicChain(int width, boolean tails) throws Exception {
        screenWidth = width;
        boot(false, tails ? List.of("s2") : List.of("s1", "s2"));
        String[] ids = {"GHZ", "MZ", "SYZ", "LZ", "SLZ", "SBZ", "FZ", "EHZ", "CPZ", "ARZ",
                "CNZ", "HTZ", "MCZ", "OOZ", "MTZ", "WFZ", "DEZ1", "DEZ2"};
        if (tails) ids = java.util.Arrays.copyOfRange(ids, 7, ids.length);
        open(new BossRushTestDriver(tails, ids));
        var handle = driver.handle;
        for (String id : ids) {
            approach(id);
            resolve(id);
            if (!id.equals("DEZ2")) depart(id);
        }
        advanceUntil(() -> driver.ended == RunEndReason.LEFT, 140, "results after cross-game run");
        assertSame(handle, driver.handle);
        assertEquals(1, driver.loads);
        assertEquals(ids.length, driver.splitFrames().size());
        assertEquals(driver.splitFrames().stream().mapToInt(Integer::intValue).sum(), driver.result().totalFrames());
    }

    private void approach(String id) throws Exception {
        int elapsed = timeAtEntry = loop.hostedRuns.hudTimeFrames();
        int zone = List.of(IDS).indexOf(id);
        if (zone >= 0) {
            approach(ARENA_MIN[zone], ARENA_MAX[zone], elapsed);
            save(id + "-trigger");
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
        save(id + "-trigger");
        assertEquals(elapsed + 1, loop.hostedRuns.hudTimeFrames(), id + " clock runs");
    }

    private void resolve(String id) throws Exception {
        player().setInvulnerableFrames(2500);
        int zone = List.of(IDS).indexOf(id);
        if (zone >= 0) {
            defeat(timeAtEntry);
            save(id + "-resolved");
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
                            && y >= 0 && y < HEIGHT;
                }, 1200, id + " attackable body inside the viewport");
                input.handleKeyEvent(jump, GLFW_RELEASE);
                if (arrivalFrom != null) save(arrivalFrom + "-fight");
                hitDuringObjectPass(vulnerableBoss(), true);
            }
        }
        advanceUntil(() -> driver.step.bossDefeated(), id.equals("LZ") || id.equals("SBZ") ? 1600 : 16,
                id + " native resolution");
        player().setInvulnerableFrames(0);
        save(id + "-resolved");
        input.handleKeyEvent(right, GLFW_RELEASE);
    }

    private Sonic1FZBossInstance exposedCylinder() {
        return GameServices.level().getObjectManager().getActiveObjects().stream()
                .filter(Sonic1FZBossInstance.class::isInstance).map(Sonic1FZBossInstance.class::cast)
                .filter(b -> b.getState().routineSecondary == 2 && b.getY() > 0x510 && b.getY() < 0x5B0)
                .findFirst().orElse(null);
    }

    private void depart(String id) throws Exception {
        var source = GameServices.level();
        var linked = id.equals("DEZ1");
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
        boolean continued = false;
        int start = -1;
        int ringsAtOpening = -1;
        RgbaImage previous = null;
        for (int i = 0; i < 1650; i++) {
            if (id.equals("HTZ") && start < 0 && !player().getAir() && player().getCentreX() >= 0x2FEC) {
                input.handleKeyEvent(jump, GLFW_PRESS);
            }
            tick();
            assertTrue(driver.handle.isActive(), id + " keeps the run");
            assertFalse(loop.resolveFadeManager().isActive(), () -> id + " unexpected "
                    + loop.resolveFadeManager().getState() + " at " + driver.step
                    + ", camera %04x/%04x, player %04x/%04x".formatted((int) GameServices.camera().getX(),
                    (int) GameServices.camera().getY(), (int) player().getCentreX(), (int) player().getCentreY()));
            assertFalse(driver.step.playerDead(), () -> id + " alive during exit " + driver.step);
            assertEquals(clock, loop.hostedRuns.hudTimeFrames(), id + " clock paused");
            if (driver.restStopVisible() && start < 0) {
                assertEquals(id, driver.restStopSplitId());
                input.handleKeyEvent(jump, GLFW_RELEASE);
                start = i;
                ringsAtOpening = driver.handle.playerRings();
            }
            if (start < 0) continue;
            if (!linked && source == GameServices.level()) {
                assertEquals(ringsAtOpening, driver.handle.playerRings(), id + " no pickups while waiting");
                assertTrue(source.getRingManager().getActiveSpawns().isEmpty(), id + " arena rings retire with the floor");
            }
            int since = i - start;
            assertTrue(driver.step.race().suspended(), id + " holds the race clock");
            if (id.equals("SYZ") && since == 24) {
                assertFalse(player().isOnObject(), "the boss blocks have retired");
                assertFalse(player().getAir());
                assertEquals(0x561, player().getCentreY() + player().getYRadius() + 1,
                        "the runner stands on the donor's one-way surface");
            }
            if (!linked && since == 4) PreparedLevelWorkerTestSync.awaitSubmittedWork();
            if (source != GameServices.level()) {
                assertFalse(linked, "linked fights stay in their own native act");
                assertTrue(continued);
                assertFalse(driver.step.bossArenaActive());
                var target = GameServices.level();
                assertFalse(LevelFrameRuntimeAccess.onRunwayStrip(target));
                assertTrue(LevelFrameRuntimeAccess.runwayHoldsClock(target));
                assertTrue(player().getGSpeed() > 0, "carry running velocity");
                if (output != null) {
                    var first = drawRun();
                    ScreenshotCapture.savePNG(previous, output.resolve(id + "-before.png"));
                    ScreenshotCapture.savePNG(first, output.resolve(id + "-install.png"));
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
                            ScreenshotCapture.savePNG(frame, output.resolve(id + "-approach.png"));
                        }
                    }
                }
                return;
            }
            if (output != null) {
                previous = drawRun();
                if (since == 2 || since == 24 || linked && since == 240) {
                    ScreenshotCapture.savePNG(previous, output.resolve(id + "-run-" + since + ".png"));
                }
            }
            // Wing Fortress places rings across the native exit. Keep running
            // for several complete wraps past them before leaving the card.
            if (linked && !continued) {
                assertFalse(driver.step.bossArenaActive(), "the player controls the next lock");
                assertEquals(0, driver.step.heldMask(), "held right belongs to the linked rest menu");
                if (since == 36) {
                    pressPad(GLFW_GAMEPAD_BUTTON_DPAD_DOWN);
                    pressPad(GLFW_GAMEPAD_BUTTON_X);
                    assertEquals(com.openggf.game.ShieldType.BASIC, driver.handle.playerShield());
                    pressPad(GLFW_GAMEPAD_BUTTON_DPAD_UP);
                }
            }
            int hold = linked ? 600 : id.equals("WFZ") ? 240 : 28;
            if (!continued && since >= hold) {
                pad(GLFW_GAMEPAD_BUTTON_X);
                continued = true;
            } else {
                pads = NEUTRAL_PAD;
            }
            if (linked && continued && !driver.restStopVisible()) {
                assertSame(source, GameServices.level());
                assertFalse(LevelFrameRuntimeAccess.onRunwayStrip(source));
                assertFalse(driver.step.bossArenaActive());
                save(id + "-corridor");
                return;
            }
        }
        fail(id + " no native passage after escape " + driver.step);
    }

    private RgbaImage drawRun() {
        renderGameplay(LevelManager.LevelRenderOptions.gameplay());
        loop.renderHostedRunOverlay();
        return ScreenshotCapture.captureFramebuffer(screenWidth, HEIGHT);
    }

    private void save(String name) throws Exception {
        if (output != null) ScreenshotCapture.savePNG(drawRun(), output.resolve(name + ".png"));
    }
}
