package com.openggf;

import com.openggf.game.mutators.MonitorContent;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.game.GameServices;
import com.openggf.game.ShieldType;
import com.openggf.game.session.SessionManager;
import com.openggf.graphics.GraphicsManager;
import com.openggf.graphics.RgbaImage;
import com.openggf.graphics.ScreenshotCapture;
import com.openggf.level.LevelFrameRuntimeAccess;
import com.openggf.level.LevelManager;
import com.openggf.level.LevelHudCoverAccess;
import com.openggf.level.Pattern;
import com.openggf.level.PreparedLevelWorkerTestSync;
import com.openggf.level.RunwayBackgroundProbe;
import com.openggf.level.RunwayGroundCheck;
import com.openggf.level.objects.HudProfileAccess;
import com.openggf.level.objects.HudRenderManager;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.ShieldObjectInstance;
import com.openggf.game.sonic2.objects.SuperSonicStarsObjectInstance;
import com.openggf.game.sonic2.objects.bosses.Sonic2CNZBossInstance;
import com.openggf.mods.run.RunEndReason;
import com.openggf.mods.scene.host.SceneSurface;
import com.openggf.physics.Direction;
import com.openggf.tests.TestSessionOutputPaths;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import openggf.bossrush.BossRushTestDriver;
import com.openggf.tools.PresentationOffscreenTestContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.glfw.GLFW.GLFW_GAMEPAD_BUTTON_DPAD_DOWN;
import static org.lwjgl.glfw.GLFW.GLFW_GAMEPAD_BUTTON_DPAD_UP;
import static org.lwjgl.glfw.GLFW.GLFW_GAMEPAD_BUTTON_X;
import static org.lwjgl.glfw.GLFW.GLFW_PRESS;
import static org.lwjgl.glfw.GLFW.GLFW_RELEASE;
import static org.lwjgl.opengl.GL11.*;

@RequiresRom(SonicGame.SONIC_2)
class TestBossRushEncounters extends BossRushSceneFixture {
    // LevelSizeLoad (s2.asm:14703-14709) sets the bias to half the screen minus 16.
    // ScrollVerti (s2.asm:18167-18186) gives airborne movement $20 either side;
    // use that window as the framing envelope for both airborne and grounded wraps.
    private static final int NATIVE_CAMERA_Y_BIAS = HEIGHT / 2 - 16;
    private static final int NATIVE_CAMERA_Y_HALF_WINDOW = 0x20;
    private Path rulesCaptureDirectory;
    private Path captureDirectory;
    private Path integrationCaptureDirectory;
    private Handoff handoff;
    private Crossing crossing;
    private boolean drawStrip;
    @Test
    void oilOceanCockpitShowsEggmanAboveTheHull() throws Exception {
        try (var context = PresentationOffscreenTestContext.openConfigured(WIDTH, HEIGHT,
                PresentationOffscreenTestContext.LegacyProfile.ENGINE_CORE)) {
            try {
                boot(true);
                open(new BossRushTestDriver(3, 3, false, false, 6));
                approach(ARENA_MIN[6], ARENA_MAX[6], 0);
                advanceUntil(() -> vulnerableBoss() != null, 700, "submarine arrives");
                var boss = vulnerableBoss();
                advanceUntil(() -> boss.getState().routineSecondary == 4, 200, "submarine surfaces");
                var frame = drawGameplay();
                int x = boss.getX() - GameServices.camera().getX();
                int y = boss.getY() - GameServices.camera().getY();
                // Obj55's 24x16 cockpit includes Eggman's red jacket. The hull behind it is black.
                int red = 0;
                for (int row = y - 16; row < y; row++) {
                    for (int column = x - 7; column < x + 7; column++) {
                        int rgb = frame.argb(column, row);
                        if ((rgb >> 16 & 255) > 100 && (rgb >> 8 & 255) < 60) red++;
                    }
                }
                assertTrue(red > 5, "visible red jacket pixels: " + red);
            } finally {
                close();
                GraphicsManager.getInstance().cleanup();
            }
        }
    }

    @ParameterizedTest(name = "{0}, cold and retry")
    @CsvSource({
            "EHZ, 0, 0x28F0, 0x2940",
            "CPZ, 1, 0x2A20, 0x2A20",
            "ARZ, 2, 0x2A40, 0x2A40",
            "CNZ, 3, 0x2860, 0x28E0",
            "HTZ, 4, 0x2EE0, 0x2F5E",
            "MCZ, 5, 0x20F0, 0x20F0",
            "OOZ, 6, 0x2880, 0x28C0",
            "MTZ, 7, 0x2AB0, 0x2AB0"
    })
    void qualifiesColdAndAfterNativeDeathRetry(String id, int zone, int min, int max) throws Exception {
        boot();
        open(new BossRushTestDriver(3, 3, false, false, zone));
        assertEntry(zone, false, 0);
        approach(min, max, 0);
        defeat(0);
        awaitVictoriousExit("cold finish returns through a fade");

        open(new BossRushTestDriver(3, 3, false, false, zone));
        assertEntry(zone, false, 0);
        approach(min, max, 0);
        killPlayer();
        int failedFrames = loop.hostedRuns.hudTimeFrames();
        assertTrue(failedFrames > 0, "the failed fight costs time");
        for (int i = 0; i < 12; i++) {
            tick();
            assertEquals(failedFrames, loop.hostedRuns.hudTimeFrames(), "death animation pauses the clock");
        }
        advanceUntil(() -> driver.loads == 2, 650, "native fast death reload");
        assertEntry(zone, true, failedFrames);
        assertEquals(3, driver.handle.playerRings(), "the retry restores entry supplies");
        approach(min, max, failedFrames);
        defeat(failedFrames);
        awaitVictoriousExit("retry finish returns through a fade");
    }


    @ParameterizedTest(name = "{0} native runway floor")
    @CsvSource({
            "EHZ, 0",
            "CPZ, 1",
            "ARZ, 2",
            "CNZ, 3",
            "HTZ, 4",
            "MCZ, 5",
            "OOZ, 6"
    })
    void probeDeparture(String id, int zone) throws Exception {
        boot();
        open(new BossRushTestDriver(3, 3, false, false, zone));
        var runway = BossRushTestDriver.runway(zone);
        int size = GameServices.level().getCurrentLevel().getBlockPixelSize();
        assertEquals(size, runway.sourceWidth());
        assertEquals(0, runway.sourceX() % size);
        // Check the original donor before the strip exists. Both feet
        // must be able to follow its native profile across the repeat.
        int previous = RunwayGroundCheck.surfaceAt(runway.sourceX() + size - 1, runway.floorY());
        for (int x = 0; x < size; x++) {
            int surface = RunwayGroundCheck.surfaceAt(runway.sourceX() + x, runway.floorY());
            assertTrue(Math.abs(surface - previous) <= 2, id + " discontinuity at " + x);
            previous = surface;
        }
    }

    @Test
    void allEightBossesShareOneHostedRunAndDeathRetriesTheCurrentArrival() throws Exception {
        boolean render = PresentationOffscreenTestContext.requested();
        try (var context = render ? PresentationOffscreenTestContext.openConfigured(WIDTH, HEIGHT,
                PresentationOffscreenTestContext.LegacyProfile.ENGINE_CORE) : null) {
            try {
                boot(render);
                if (render) {
                    captureDirectory = TestSessionOutputPaths.diagnostics(Path.of("target"), "boss-rush-seamless-chain");
                    Files.createDirectories(captureDirectory);
                    integrationCaptureDirectory = TestSessionOutputPaths.diagnostics(
                            Path.of("target"), "boss-rush-mvp-integration");
                    Files.createDirectories(integrationCaptureDirectory);
                    initRulesCaptureDirectory();
                }
                open(new BossRushTestDriver(3, 3, false, false, 0, 1, 2, 3, 4, 5, 6, 7)
                        .withPitStops("EVERY_BOSS")
                        .withComparisonTimes(1_500, 455, 100, 260, 240, 97, 100, 100, 100));
                assertEntry(0, false, 0);
                var run = driver.handle;
                int elapsed = 0;
                for (int zone = 0; zone < IDS.length; zone++) {
                    approach(ARENA_MIN[zone], ARENA_MAX[zone], elapsed);
                    assertNull(crossing, "the player crossed the join before the lock");
                    if (zone == 1) {
                        assertEquals(100, driver.previousBestSplit(1));
                        assertEquals(new BossRushTestDriver.Comparison("EHZ", 449, 449, -6L, -6L),
                                driver.lastComparison());
                        saveOverlayCapture("splits-after-completed");
                    }
                    if (zone == 3) {
                        if (render) verifyPreparedSlotDisplay();
                        killPlayer();
                        elapsed = loop.hostedRuns.hudTimeFrames();
                        advanceUntil(() -> driver.loads == 2, 650, "Casino Night death reload");
                        assertEquals(zone, GameServices.level().getCurrentZone());
                        assertArrival(zone);
                        assertEquals(34, run.playerRings());
                        assertEquals(ShieldType.BASIC, run.playerShield());
                        assertEquals(elapsed, loop.hostedRuns.hudTimeFrames());
                        approach(ARENA_MIN[zone], ARENA_MAX[zone], elapsed);
                    }
                    player().setInvulnerableFrames(2_000);
                    if (zone == 0) {
                        run.setPlayerLoadout(14, null);
                    }
                    elapsed += defeat(elapsed);
                    if (zone == 0) {
                        assertEquals(new BossRushTestDriver.Comparison("EHZ", 449, 449, -6L, -6L),
                                driver.lastComparison(), "deltas are available on the killing hit");
                    }
                    if (zone < IDS.length - 1) {
                        var world = SessionManager.getCurrentGameplayMode();
                        // The running jumps in Casino Night and Mystic Cave
                        // also land on a box, after the two deliberate climbs.
                        int supplies = switch (zone) {
                            case 0 -> 24;
                            case 1, 2 -> 34;
                            case 3, 4 -> 44;
                            default -> 54;
                        };
                        advanceSeamlessly(zone, elapsed, supplies, ShieldType.BASIC);
                        assertNotSame(world, SessionManager.getCurrentGameplayMode());
                        assertSame(run, driver.handle);
                        assertEquals(zone < 3 ? 1 : 2, driver.loads, "only the native retry reloads the run");
                    }
                }
                awaitVictoriousExit("Metropolis finishes the run");
                assertEquals(8, driver.splitFrames().size());
                assertEquals(new BossRushTestDriver.Result(true, elapsed, 1, 1, 54, ShieldType.BASIC, true),
                        driver.result());
                if (rulesCaptureDirectory != null) {
                    glClear(GL_COLOR_BUFFER_BIT | GL_DEPTH_BUFFER_BIT);
                    loop.modSceneHost.draw(SceneSurface.projection(WIDTH, HEIGHT), new int[]{0, 0, WIDTH, HEIGHT});
                    var results = ScreenshotCapture.captureFramebuffer(WIDTH, HEIGHT);
                    saveRulesCapture("results", results);
                    saveIntegrationCapture("results", results);
                }
                assertNull(crossing, "the last entrance was crossed");
            } finally {
                if (render) {
                    close();
                    GraphicsManager.getInstance().cleanup();
                }
            }
        }
    }

    private void verifyPreparedSlotDisplay() {
        var slots = assertInstanceOf(com.openggf.game.sonic2.Sonic2ZoneFeatureProvider.class,
                GameServices.level().getZoneFeatureProvider());
        assertFalse(slots.getSlotMachineRenderer().isInitialized(), "unused overlay stays off the worker");
        var camera = GameServices.camera();
        slots.registerSlotDisplay(camera.getX() + 112, camera.getY() + 120);
        drawGameplay();
        assertTrue(slots.getSlotMachineRenderer().isInitialized(), "the overlay pass owns GL initialization");
    }

    @Test
    void sharedStockRemainsDepletedAtTheSecondNativeStop() throws Exception {
        boolean render = PresentationOffscreenTestContext.requested();
        try (var context = render ? PresentationOffscreenTestContext.openConfigured(WIDTH, HEIGHT,
                PresentationOffscreenTestContext.LegacyProfile.ENGINE_CORE) : null) {
            try {
                boot(render);
                if (render) initRulesCaptureDirectory();
                drawStrip = render;
                open(new BossRushTestDriver(3, 3, false, false, true, 0, 1, 2)
                        .withPitStops("EVERY_BOSS")
                        .withComparisonTimes(1_500, 455, 100, 260));

                int elapsed = reachSharedStockRestStop(0, 0);
                takeMonitor(MonitorContent.BASIC_SHIELD);
                assertSupplies(14, ShieldType.BASIC, "save the single ring box for Chemical Plant");
                assertTrue(driver.restStopOffersRings());
                leaveStop();
                PreparedLevelWorkerTestSync.awaitSubmittedWork();
                advanceUntil(() -> GameServices.level().getCurrentZone() == 1, 600, "advance to Chemical Plant");
                input.handleKeyEvent(right, GLFW_RELEASE);
                driver.arenaStep = -1;

                reachSharedStockRestStop(1, elapsed);
                assertFalse(driver.restStopOffersShield(), "the first shield is still carried");
                assertTrue(driver.restStopOffersRings());
                var climb = new BossRushStopInput(1);
                var stop = LevelFrameRuntimeAccess.runwayStop(GameServices.level());
                // Jump onto the right lip of the native stationary lift.
                for (int i = 0; i < 360 && !stop.onPlatform(); i++) {
                    steerStop(climb.seek(driver.stopView(), driver.monitorX(MonitorContent.RINGS)));
                    tick();
                }
                assertTrue(stop.onPlatform());
                // There is no running start on a single lift. Face the box
                // and spin dash from the edge (Sonic_CheckSpindash (s2.asm:37555-37574),
                // Sonic_UpdateSpindash (s2.asm:37589-37603)).
                steerStop(com.openggf.sprites.playable.AbstractPlayableSprite.INPUT_LEFT);
                tick();
                advanceUntil(() -> driver.stopView().runnerX() <= driver.monitorX(MonitorContent.RINGS) + 26,
                        28, "push up to the casing");
                steerStop(0);
                advanceUntil(() -> player().getGSpeed() == 0, 28, "stop on the lift");
                int down = GameServices.configuration().getInt(com.openggf.configuration.SonicConfiguration.DOWN);
                input.handleKeyEvent(down, GLFW_PRESS);
                tick();
                input.handleKeyEvent(jump, GLFW_PRESS);
                tick();
                input.handleKeyEvent(jump, GLFW_RELEASE);
                input.handleKeyEvent(down, GLFW_RELEASE);
                boolean rolledOnLift = false;
                for (int i = 0; i < 12 && driver.stopView().hit() == null; i++) {
                    rolledOnLift |= player().getRolling() && !player().getAir() && stop.onPlatform();
                    tick();
                }
                assertTrue(rolledOnLift, "roll across the lift");
                assertEquals(MonitorContent.RINGS, driver.stopView().hit());
                // Obj26_Break (s2.asm:25675-25688) releases a pusher into the air.
                assertTrue(player().getRolling(), "the roll breaks the raised box");
                assertSupplies(14, ShieldType.BASIC, "a roll breaks the box before payoff");
                assertFalse(driver.restStopOffersRings());
                steerStop(com.openggf.sprites.playable.AbstractPlayableSprite.INPUT_LEFT);
                advanceUntil(() -> driver.stopView().runnerX() <= 28, 100, "leave room for the next box");
                steerStop(0);
                advanceUntil(() -> !driver.handle.runwayRewardPending(), 40, "icon reaches the apex");
                assertSupplies(24, ShieldType.BASIC, "the same roll cannot spend more stock");
                saveOverlayCapture("rest-shared-stock-chemical-plant");
            } finally {
                if (render) {
                    close();
                    GraphicsManager.getInstance().cleanup();
                }
            }
        }
    }

    private int reachSharedStockRestStop(int zone, int elapsed) throws Exception {
        approach(ARENA_MIN[zone], ARENA_MAX[zone], elapsed);
        player().setInvulnerableFrames(2_000);
        if (zone == 0) {
            driver.handle.setPlayerLoadout(14, null);
        }
        int split = defeat(elapsed);
        advanceUntil(() -> GameServices.camera().getMaxX() > ARENA_MAX[zone], 850, "native escape opens the runway");
        player().setInvulnerableFrames(0);
        input.handleKeyEvent(right, GLFW_PRESS);
        advanceUntil(driver::restStopVisible, 600, "open the live stop");
        tick();
        return elapsed + split;
    }

    private void advanceSeamlessly(int source, int elapsed, int rings, ShieldType shield) throws Exception {
        var level = GameServices.level();
        var camera = GameServices.camera();
        var runway = BossRushTestDriver.runway(source);
        String route = IDS[source] + "-" + IDS[source + 1];
        boolean wrapped = false;
        boolean onRunway = false;
        boolean jumped = false;
        boolean collectBoth = source == 0 && driver.handle.playerShield() == null;
        boolean takeRefill = source == 1;
        // Tails carries the wrap jump as far as the first ring box.
        boolean jumpPickup = source == 3 || source == 5 || source == 0 && !collectBoth;
        boolean landingOnRings = jumpPickup;
        // A hop clears foreground foliage in ARZ and lifts Sonic into the moving
        // camera's follow window where the outgoing arenas still cap its descent.
        // When the escape itself passes the first wrap, hop as the native
        // camera approaches its end. The stop then opens during the jump.
        int escapeEnd = switch (source) {
            case 1 -> 0x2C30; // Obj5D_Main_Retreat (s2.asm:61805-61822)
            case 2 -> 0x2C00; // Obj89_Main_SubC (s2.asm:65388-65400)
            case 5 -> 0x2240; // Obj57_Main_SubC (s2.asm:66466-66478)
            default -> 0;
        };
        advanceUntil(() -> camera.getMaxX() > ARENA_MAX[source] || driver.step.playerDead(),
                850, route + " native escape widens the bounds");
        assertFalse(driver.step.playerDead(), route + " alive at escape: " + driver.step);
        // The scripted fight's invulnerability must not mask runway damage or blink in the capture.
        player().setInvulnerableFrames(0);
        if (source == 4) {
            // Start from Hill Top's island one frame later so the first wrap shows
            // Sonic through the alternating native shield animation.
            tick();
        }
        handoff = new Handoff(source, route, elapsed);
        input.handleKeyEvent(right, GLFW_PRESS);
        for (int frame = 0; frame < 1100; frame++) {
            int previousCameraX = camera.getX();
            int previousCameraY = camera.getY();
            int previousY = player().getCentreY();
            int speedY = player().getYSpeed();
            boolean jumpToHillTopBank = source == 4 && !onRunway
                    && !player().getAir() && player().getCentreX() >= 0x2FEC;
            boolean jumpNearWrap = switch (source) {
                case 0 -> onRunway && previousCameraX >= runway.wrapCameraX() - 0x40;
                case 3 -> onRunway && !player().getAir() && previousCameraX >= runway.wrapCameraX() - 0x60;
                default -> escapeEnd > 0 && camera.getMaxX() >= escapeEnd - 0x20;
            };
            if (!jumped && (jumpToHillTopBank || jumpNearWrap)) {
                input.handleKeyEvent(jump, GLFW_PRESS);
                jumped = true;
            }
            int screenX = player().getCentreX() - camera.getXCopy();
            tick();
            assertEquals(elapsed, loop.hostedRuns.hudTimeFrames(), route + " clock through escape and runway");
            assertFalse(driver.step.actComplete(), route + " bypasses the prison");
            assertFalse(loop.resolveFadeManager().isActive(), route + " stays live after frame " + frame + " - " + driver.step + " maxX " + camera.getMaxX());
            assertTrue(driver.handle.isActive(), route + " keeps the hosted run alive");
            if (level != GameServices.level()) {
                var next = GameServices.level();
                var destination = BossRushTestDriver.arrival(source + 1);
                var entry = destination.encounter();
                assertTrue(wrapped, route + " completes its first runway wrap before publication");
                assertFalse(driver.restStopVisible(), route + " dismissed the rest stop");
                assertEquals(source + 1, next.getCurrentZone());
                assertEquals(entry.act(), next.getCurrentAct());
                assertEquals(screenX, player().getCentreX() - GameServices.camera().getXCopy(), 1,
                        route + " preserves screen X");
                assertTrue(player().getCentreX() < entry.centreX(), route + " must run into the approach");
                assertTrue(LevelFrameRuntimeAccess.runwayHoldsClock(next));
                assertSupplies(rings, shield, route + " publication");
                assertFalse(GameServices.gameState().isBossFightActive(), route + " awaits the native arena");
                pads = NEUTRAL_PAD;
                var hud = (HudRenderManager) LevelHudCoverAccess.hudIdentity(next);
                assertEquals(elapsed, HudProfileAccess.hostTimeFrames(hud), route + " rendered clock");
                // The repeat bank precedes the native retry marker. Its left edge
                // is the physical seam the runner crosses.
                crossing = new Crossing((entry.centreX() & ~15) - destination.leadIn(), route, elapsed);
                crossing.observe(handoff.lastGameplay);
                assertTrue(GameServices.camera().getXCopy() + WIDTH <= crossing.joinX, route + " join is outside the visible world");
                driver.arenaStep = -1;
                System.out.printf("%s installed at camera %04X after %d frames with clock %d%n",
                        route, (int) GameServices.camera().getXCopy(), frame + 1, elapsed);
                handoff = null;
                return;
            }
            pads = NEUTRAL_PAD;
            boolean runwayNow = LevelFrameRuntimeAccess.onRunwayStrip(level);
            if (!onRunway && runwayNow) {
                // The capsule can sit a storey above the unlocked floor.
                // Opening the track must preserve the player's trajectory.
                assertEquals(previousY + (speedY >> 8), player().getCentreY(), 1, route + " opening height");
                // ScrollVerti.doScroll_fast (s2.asm:18219-18226).
                assertTrue(Math.abs(camera.getY() - previousCameraY) <= 16, route + " vertical camera step");
                assertTrue(camera.getX() > ARENA_MAX[source]
                                || player().getCentreX() > ARENA_MAX[source] + 0x128,
                        route + " starts only after the native boundary opens");
                assertTrue(driver.restStopVisible(), route + " opens a rest stop");
                assertTrue(driver.stopView().runnerX() < 0, route + " stop begins ahead of the player");
                assertEquals(IDS[source], driver.restStopSplitId(),
                        route + " opens on the just-cleared split while Right is held");
                assertTrue(driver.restStopOffersRings(), route + " Restock offers rings");
                if (integrationCaptureDirectory != null) {
                    loop.renderHostedRunOverlay();
                    saveIntegrationCapture(route + "-stop", ScreenshotCapture.captureFramebuffer(WIDTH, HEIGHT));
                }
                if (collectBoth) {
                    assertTrue(driver.restStopOffersShield());
                    assertEquals(new BossRushTestDriver.Comparison("EHZ", 449, 449, -6L, -6L),
                            driver.lastComparison(), "completed deltas stay fixed on the runway");
                    saveOverlayCapture("rest-default");
                }
            }
            onRunway = runwayNow;
            if (onRunway) {
                if (landingOnRings && driver.stopView() != null && driver.stopView().hit() == MonitorContent.RINGS) {
                    assertTrue(player().getRolling() && player().getAir(), "break the monitor in mid-jump");
                    landingOnRings = false;
                }
                boolean pending = landingOnRings || jumpPickup && driver.handle.runwayRewardPending()
                        || !wrapped && (collectBoth || takeRefill);
                int currentRings = pending ? rings - 10 : rings;
                var currentShield = !wrapped && collectBoth ? null : shield;
                assertSupplies(currentRings, currentShield, route + " runway " + driver.stopView());
                assertFalse(player().isHurt(), route + " runway stays safe");
                assertEquals(0, player().getInvulnerableFrames(), route + " runway runs without invulnerability");
            }
            // A runner who is sliding back down a verge can move the camera
            // left by a few pixels. Only a whole bank rebase is a wrap.
            boolean justWrapped = onRunway && previousCameraX - camera.getX() > runway.sourceWidth() / 2;
            if (justWrapped && !wrapped) {
                wrapped = true;
                assertBodyVisible(route + " first wrap");
                assertWrapFraming(source, route);
                if (jumped) {
                    input.handleKeyEvent(jump, GLFW_RELEASE);
                }
                if (source == 4) {
                    assertFalse(player().getAir(), route + " first wrap is grounded");
                    assertTrue(player().getGSpeed() > 0, route + " player runs across the grass");
                    assertGrassAtFeet(route);
                }
                if (handoff.lastGameplay != null) {
                    ScreenshotCapture.saveFramePNG(handoff.lastGameplay, captureDirectory.resolve(route + "-first-wrap.png"));
                }
                // Sample the first wrap at speed before jumping on a box.
                if (collectBoth) {
                    claimFirstStopSupplies(elapsed, route);
                } else if (takeRefill) {
                    takeMonitor(MonitorContent.RINGS);
                    assertSupplies(rings, shield, route + " the next stop refills the ring grant");
                }
                steerStop(com.openggf.sprites.playable.AbstractPlayableSprite.INPUT_RIGHT);
            }
        }
        fail(route + " did not install. Last step " + driver.step + ", camera " + (int) camera.getX());
    }

    private void claimFirstStopSupplies(int elapsed, String route) throws Exception {
        takeMonitor(MonitorContent.RINGS);
        assertSupplies(24, null, route + " ring grant");
        assertFalse(driver.restStopOffersRings());
        takeMonitor(MonitorContent.BASIC_SHIELD);
        assertSupplies(24, ShieldType.BASIC, route + " shield grant");
        assertFalse(driver.restStopOffersShield());
        assertShieldAwardDraws();
        if (rulesCaptureDirectory != null) captureShieldAward();
        pressPad(GLFW_GAMEPAD_BUTTON_X);
        assertSupplies(24, ShieldType.BASIC, route + " jumping where the box was cannot grant it twice");
        assertTrue(driver.restStopVisible(), route + " the player is still in the stop");
        assertEquals(elapsed, loop.hostedRuns.hudTimeFrames(), "clock stays frozen through supply actions");
    }

    private void assertShieldAwardDraws() {
        assertBodyVisible("shield award");
        assertEquals(0, player().getInvulnerableFrames(), "the shield award frame has no fixture blink");
        assertTrue(GameServices.level().getObjectManager().getActiveObjects().stream()
                .filter(ShieldObjectInstance.class::isInstance).map(ShieldObjectInstance.class::cast)
                .anyMatch(shield -> shield.isShieldFor(player(), ShieldType.BASIC) && !shield.isDestroyed()),
                "the native shield object is active for Sonic");
    }

    private void captureShieldAward() throws Exception {
        // Sonic 2's plain shield alternates an opaque expanded frame with a smaller frame.
        // Both frames should draw the shield. Capture the one where Sonic also contributes pixels.
        for (int sample = 0; sample < 2; sample++) {
            var view = driver.handle.viewport();
            int x = player().getCentreX() - view.left();
            int y = player().getCentreY() - view.top();
            var complete = drawAwardFrame(true, true);
            var withoutShield = drawAwardFrame(true, false);
            assertTrue(differentPixelsNear(complete, withoutShield, x, y), "the native shield contributes pixels");
            var withoutSonic = drawAwardFrame(false, true);
            if (differentPixelsNear(complete, withoutSonic, x, y)) {
                saveRulesCapture("rest-after-shield", complete);
                return;
            }
            if (sample == 0) {
                tick();
            }
        }
        fail("Sonic and the native shield must both contribute pixels within two animation frames");
    }

    private RgbaImage drawAwardFrame(boolean includePlayer, boolean includeObjects) {
        drawGameplay(new LevelManager.LevelRenderOptions(includePlayer, includeObjects, true, true, true, true, true));
        loop.renderHostedRunOverlay();
        return ScreenshotCapture.captureFramebuffer(screenWidth, HEIGHT);
    }

    private static boolean differentPixelsNear(RgbaImage actual, RgbaImage control, int x, int y) {
        for (int py = Math.max(0, y - 24); py < Math.min(actual.height(), y + 24); py++) {
            for (int px = Math.max(0, x - 24); px < Math.min(actual.width(), x + 24); px++) {
                if (actual.argb(px, py) != control.argb(px, py)) return true;
            }
        }
        return false;
    }

    private void assertSupplies(int rings, ShieldType shield, String label) {
        assertEquals(rings, driver.handle.playerRings(), label + " rings");
        assertEquals(shield, driver.handle.playerShield(), label + " shield");
    }

    private static void assertBodyVisible(String label) {
        assertFalse(player().isHidden(), label + " player is shown");
        assertTrue(player().shouldRefreshRenderFlagThisFrame(), label + " submits the player's body");
    }

    private void assertWrapFraming(int source, String route) {
        var actor = player();
        var viewport = driver.handle.viewport();
        int screenY = actor.getCentreY() - viewport.top();
        // ScrollVerti (s2.asm:18144-18155) compensates five pixels for a rolling player.
        int followY = screenY - (actor.getRolling() ? 5 : 0);
        int top = NATIVE_CAMERA_Y_BIAS - NATIVE_CAMERA_Y_HALF_WINDOW;
        int bottom = NATIVE_CAMERA_Y_BIAS + NATIVE_CAMERA_Y_HALF_WINDOW;
        assertTrue(followY >= top && followY <= bottom,
                "%s first wrap screen Y %d (follow Y %d) outside native window %d..%d"
                        .formatted(route, screenY, followY, top, bottom));

        int floorY = RunwayGroundCheck.surfaceAt(actor.getCentreX(), BossRushTestDriver.runway(source).floorY());
        int floorScreenY = floorY - viewport.top();
        int screenX = actor.getCentreX() - viewport.left();
        assertTrue(screenX >= 0 && screenX < viewport.width() && floorScreenY > screenY
                        && floorScreenY + Pattern.PATTERN_HEIGHT <= viewport.height(),
                route + " floor beneath the player is visible for a full pattern row at Y " + floorScreenY);
        assertTrue(hasVisibleFloorPixels(actor.getCentreX(), floorY),
                route + " floor has foreground pixels below the player");
        System.out.printf("%s first wrap screen Y=%d, floor Y=%d%n", route, screenY, floorScreenY);
    }

    private static boolean hasVisibleFloorPixels(int centreX, int floorY) {
        for (int y = floorY; y < floorY + Pattern.PATTERN_HEIGHT; y++) {
            for (int x = centreX - 5; x <= centreX + 5; x++) {
                if (foregroundPixel(x, y, false)) return true;
            }
        }
        return false;
    }

    private static void assertGrassAtFeet(String route) {
        var actor = player();
        int feet = actor.getCentreY() + actor.getYRadius();
        // The grass bank starts at $3080. Only the tufts in its top
        // four pixels can overlap the shoes. The adjacent lava has a
        // high-priority overlay which must never follow the runner.
        assertEquals(0x504, feet + 1, route);
        var terrain = GameServices.level().getCurrentLevel();
        int size = terrain.getBlockPixelSize();
        int grass = terrain.getMap().getValue(0, 0x3080 / size, 0x500 / size) & 0xff;
        var bank = terrain.getBlock(grass);
        for (int x = actor.getCentreX() - 5; x <= actor.getCentreX() + 5; x++) {
            var cell = GameServices.level().getChunkDescAt((byte) 0, x, feet);
            assertSame(bank.getChunkDesc(x % size / 16, 0), cell, route + " native grass priority");
            for (int y = feet - Pattern.PATTERN_HEIGHT; y < 0x500; y++) {
                assertFalse(foregroundPixel(x, y, true),
                        "%s foreground above the grass at %04X/%04X".formatted(route, x, y));
            }
        }
    }

    private static boolean foregroundPixel(int x, int y, boolean priorityOnly) {
        var level = GameServices.level();
        var descriptor = level.getChunkDescAt((byte) 0, x, y);
        if (descriptor == null) {
            return false;
        }
        int tileX = descriptor.getHFlip() ? 15 - (x & 15) : x & 15;
        int tileY = descriptor.getVFlip() ? 15 - (y & 15) : y & 15;
        var terrain = level.getCurrentLevel();
        var pattern = terrain.getChunk(descriptor.getChunkIndex()).getPatternDesc(tileX >>> 3, tileY >>> 3);
        int pixelX = pattern.getHFlip() ? 7 - (tileX & 7) : tileX & 7;
        int pixelY = pattern.getVFlip() ? 7 - (tileY & 7) : tileY & 7;
        return (!priorityOnly || pattern.getPriority()) && terrain.getPattern(pattern.getPatternIndex()).getPixel(pixelX, pixelY) != 0;
    }

    private static void assertArrival(int zone) {
        var arrival = BossRushTestDriver.arrival(zone).encounter();
        assertEquals(arrival.act(), GameServices.level().getCurrentAct());
        assertEquals(arrival.centreX(), player().getCentreX(), IDS[zone] + " arrival X");
        assertEquals(arrival.centreY(), player().getCentreY(), IDS[zone] + " arrival Y");
    }

    @Test
    void carryThenRestartRunUsesTheLauncherFade() throws Exception {
        boot();
        open(new BossRushTestDriver(3, 2, true, true, 0, 1));
        assertEntry(0, false, 0);
        assertEquals("tails", driver.ready.spec().character());
        // Isolate the handoff from native shield loss and deferred ring spills in the first fight.
        player().setInvulnerableFrames(1_200);
        approach(0x28F0, 0x2940, 0);
        driver.handle.setPlayerLoadout(17, ShieldType.BASIC);
        var firstWorld = SessionManager.getCurrentGameplayMode();
        int firstSplit = defeat(0);
        assertEquals(17, driver.handle.playerRings());
        assertEquals(ShieldType.BASIC, driver.handle.playerShield(), "shield at the killing hit");
        advanceSeamlessly(0, firstSplit, 27, ShieldType.BASIC);
        assertNotSame(firstWorld, SessionManager.getCurrentGameplayMode());
        assertEquals(1, driver.loads);

        approach(0x2A20, 0x2A20, firstSplit);
        assertNull(crossing, "Tails crossed the join before the lock");
        killPlayer();
        int beforeRestart = loop.hostedRuns.hudTimeFrames();
        assertTrue(beforeRestart > firstSplit);
        advanceUntil(() -> driver.loads == 2, 120, "restart run launches the first encounter");
        assertEntry(0, false, beforeRestart);
        assertEquals(3, driver.handle.playerRings());
        assertNull(driver.handle.playerShield());
        assertEquals(List.of(), driver.splitFrames());
        approach(0x28F0, 0x2940, beforeRestart);
        killPlayer();
        advanceUntil(() -> driver.ended == RunEndReason.LEFT, 120, "the last life ends the run");
        assertEquals(2, driver.loads, "restarting a run did not replenish lives");
    }

    /**
     * An entrance can lie inside its own arena: Chemical Plant $2AA8 in
     * $2A20, Casino Night $2918 in $2860-$28E0, Mystic Cave $2178 in $20F0
     * and Metropolis $2B08 in $2AB0. After a seamless runway arrival each
     * boss must survive its sweeps across the landing extension. The route
     * repeats the full chain's native moves, including its Casino Night retry.
     */
    @ParameterizedTest(name = "{0}")
    @org.junit.jupiter.params.provider.ValueSource(ints = {1, 3, 5, 7})
    void bossSurvivesItsSeamlessRunwayArrival(int target) throws Exception {
        boot();
        open(new BossRushTestDriver(3, 3, false, false, 0, 1, 2, 3, 4, 5, 6, 7)
                .withPitStops("EVERY_BOSS")
                .withComparisonTimes(1_500, 455, 100, 260, 240, 97, 100, 100, 100));
        var run = driver.handle;
        int elapsed = 0;
        for (int zone = 0; zone < target; zone++) {
            approach(ARENA_MIN[zone], ARENA_MAX[zone], elapsed);
            if (zone == 3) {
                killPlayer();
                elapsed = loop.hostedRuns.hudTimeFrames();
                advanceUntil(() -> driver.loads == 2, 650, "Casino Night death reload");
                approach(ARENA_MIN[zone], ARENA_MAX[zone], elapsed);
            }
            player().setInvulnerableFrames(2_000);
            if (zone == 0) run.setPlayerLoadout(14, null);
            elapsed += defeat(elapsed);
            int supplies = switch (zone) {
                case 0 -> 24;
                case 1, 2 -> 34;
                case 3, 4 -> 44;
                default -> 54;
            };
            advanceSeamlessly(zone, elapsed, supplies, ShieldType.BASIC);
        }
        int loads = driver.loads;
        approach(ARENA_MIN[target], ARENA_MAX[target], elapsed);
        assertEquals(loads, driver.loads, "a seamless arrival, not a reload");
        String name = "Sonic2" + IDS[target] + "BossInstance";
        advanceUntil(() -> bossNamed(name) != null, 700, name + " spawns");
        var boss = bossNamed(name);
        int entranceX = BossRushTestDriver.arrival(target).encounter().centreX();
        boolean crossedEntrance = false;
        for (int i = 0; i < 1_200; i++) {
            player().setInvulnerableFrames(120);
            assertDoesNotThrow(this::tick, IDS[target] + " fight frame " + i);
            assertFalse(driver.step.playerDead(), IDS[target] + " fight frame " + i);
            assertSame(boss, bossNamed(name), IDS[target] + " boss stays live, fight frame " + i);
            crossedEntrance |= boss.getX() < entranceX;
        }
        assertTrue(crossedEntrance, IDS[target] + " boss swept left of the runway entrance");
        assertFalse(driver.step.bossDefeated());
        defeat(elapsed);
    }

    /** Obj7E has no placement to read a position from, and it belongs to the runner, not the arena. */
    @Test
    void superSonicKeepsHisSparklesOnTheRunway() throws Exception {
        boot();
        GameServices.configuration().setSessionOverride(SonicConfiguration.DEBUG_VIEW_ENABLED, true);
        open(new BossRushTestDriver(3, 3, false, false, 0, 1).withPitStops("OFF"));
        approach(ARENA_MIN[0], ARENA_MAX[0], 0);
        int superKey = GameServices.configuration().getInt(SonicConfiguration.SUPER_SONIC_DEBUG_KEY);
        input.handleKeyEvent(superKey, GLFW_PRESS);
        tick();
        input.handleKeyEvent(superKey, GLFW_RELEASE);
        var stars = superStars();
        assertEquals(1, stars.size());
        player().setInvulnerableFrames(2_000);
        defeat(0);
        input.handleKeyEvent(right, GLFW_PRESS);
        advanceUntil(() -> LevelFrameRuntimeAccess.onRunwayStrip(GameServices.level()), 850, "the runway starts");
        assertTrue(player().isSuperSonic());
        assertEquals(stars, superStars(), "the runner's own sparkles");
        advanceUntil(() -> player().getGSpeed() >= 0x800, 120, "fast enough to sparkle");
        tick();
        int wraps = 0;
        int previous = player().getCentreX();
        for (int i = 0; i < 90; i++) {
            tick();
            if (player().getCentreX() < previous) wraps++;
            previous = player().getCentreX();
            int behind = previous - stars.getFirst().getX();
            assertTrue(behind >= 0 && behind < 200, "the sparkle trails him, " + behind + " px behind");
        }
        assertTrue(wraps > 1, "the ground repeated under him");
        PreparedLevelWorkerTestSync.awaitSubmittedWork();
        advanceUntil(() -> GameServices.level().getCurrentZone() == 1, 2_500, "the runway reaches Chemical Plant");
        assertFalse(player().isSuperSonic(), "each arena starts with the normal form");
        assertTrue(superStars().isEmpty());
    }

    private static List<SuperSonicStarsObjectInstance> superStars() {
        return GameServices.level().getObjectManager().getActiveObjects().stream()
                .filter(SuperSonicStarsObjectInstance.class::isInstance)
                .map(SuperSonicStarsObjectInstance.class::cast).toList();
    }

    /**
     * Casino Night's entrance ($2918) lies inside its own arena ($2860-$28E0),
     * so the arrival's stitched ground covers the arena's left side. Once
     * LevEvents_CNZ2 has locked the room, that side must be the native bowl
     * and wall again, as on a cold start. The run then hands over to Hill Top.
     */
    @ParameterizedTest(name = "{0} wide")
    @org.junit.jupiter.params.provider.ValueSource(ints = {320, 400, 528})
    void casinoNightKeepsItsArenaAfterARunwayArrival(int width) throws Exception {
        screenWidth = width;
        boot();
        open(new BossRushTestDriver(3, 3, false, false, 2, 3, 4).withPitStops("OFF"));
        approach(ARENA_MIN[2], ARENA_MAX[2], 0);
        player().setInvulnerableFrames(2_000);
        int elapsed = defeat(0);
        input.handleKeyEvent(right, GLFW_PRESS);
        advanceUntil(() -> LevelFrameRuntimeAccess.onRunwayStrip(GameServices.level()), 850, "the runway starts");
        // This unpaced loop can outrun the destination's background build, which is submitted a few frames in.
        for (int i = 0; i < 5; i++) tick();
        PreparedLevelWorkerTestSync.awaitSubmittedWork();
        advanceUntil(() -> GameServices.level().getCurrentZone() == 3, 2_500, "the runway reaches Casino Night");
        input.handleKeyEvent(right, GLFW_RELEASE);
        int loads = driver.loads;
        approach(ARENA_MIN[3], ARENA_MAX[3], elapsed);
        assertEquals(loads, driver.loads, "a seamless arrival, not a reload");
        var level = GameServices.level();
        var map = level.getCurrentLevel().getMap();
        int size = level.getCurrentLevel().getBlockPixelSize();
        int entrance = BossRushTestDriver.arrival(3).encounter().centreX();
        for (int x = ARENA_MIN[3]; x < entrance; x += 16) {
            for (int y = 0x600; y < 0x700; y += 16) {
                var block = level.getCurrentLevel().getBlock(map.getValue(0, x / size, y / size) & 0xFF);
                int expected = block.getChunkDesc(x % size / 16, y % size / 16).get();
                assertEquals(expected, level.getChunkDescAt((byte) 0, x, y).get(),
                        String.format("native arena terrain at %04X,%04X", x, y));
            }
        }
        player().setInvulnerableFrames(2_000);
        defeat(elapsed);
        advanceUntil(() -> !driver.handle.bossDefeatPlaying(), 900, "the escape ends");
        input.handleKeyEvent(right, GLFW_PRESS);
        // As above: wait for the build itself, not for however many unpaced steps it takes.
        advanceUntil(() -> LevelFrameRuntimeAccess.onRunwayStrip(GameServices.level()), 850, "the second runway starts");
        for (int i = 0; i < 5; i++) tick();
        PreparedLevelWorkerTestSync.awaitSubmittedWork();
        advanceUntil(() -> GameServices.level().getCurrentZone() == 4 || driver.step.playerDead(), 2_000,
                "the runway hands over to Hill Top");
        assertFalse(driver.step.playerDead(), "the runner survives the hand-over");
    }

    @Test
    void casinoNightKeepsTheCapsuleFloorWhenTailsOutrunsTheEscape() throws Exception {
        boot();
        open(new BossRushTestDriver(3, 3, false, true, 3, 4).withPitStops("OFF"));
        approach(ARENA_MIN[3], ARENA_MAX[3], 0);
        player().setInvulnerableFrames(2_000);
        defeat(0);
        player().setInvulnerableFrames(0);

        // Build up speed from the left side and follow Eggman onto the raised exit.
        int left = GameServices.configuration().getInt(SonicConfiguration.LEFT);
        input.handleKeyEvent(left, GLFW_PRESS);
        for (int i = 0; i < 200; i++) tick();
        input.handleKeyEvent(left, GLFW_RELEASE);
        input.handleKeyEvent(right, GLFW_PRESS);
        advanceUntil(() -> LevelFrameRuntimeAccess.onRunwayStrip(GameServices.level()), 900, "the runway starts");
        assertTrue(driver.handle.viewport().top() + HEIGHT < 0x700, "the bowl is below the screen");
        for (int i = 0; i < 5; i++) tick();
        PreparedLevelWorkerTestSync.awaitSubmittedWork();
        advanceUntil(() -> GameServices.level().getCurrentZone() == 4 || driver.step.playerDead(),
                2_000, "the runway reaches Hill Top");
        assertFalse(driver.step.playerDead(), "Tails must still have ground under him");
    }

    private static com.openggf.level.objects.boss.AbstractBossInstance bossNamed(String name) {
        return GameServices.level().getObjectManager().getActiveObjects().stream()
                .filter(o -> o.getClass().getSimpleName().equals(name))
                .map(com.openggf.level.objects.boss.AbstractBossInstance.class::cast).findFirst().orElse(null);
    }

    /**
     * The approach scans for objects on its landing extension until the
     * destination's trigger runs. That hold is runway rewind state: after a
     * rewind to before the trigger, the replay must scan again and match a
     * straight run. A probe placed on the extension shows the scan.
     */
    @Test
    void runwayArrivalReplaysTheSameAfterRewindingPastTheTrigger() throws Exception {
        boot();
        open(new BossRushTestDriver(3, 3, false, false, 2, 3));
        approach(ARENA_MIN[2], ARENA_MAX[2], 0);
        player().setInvulnerableFrames(2_000);
        defeat(0);
        input.handleKeyEvent(right, GLFW_PRESS);
        advanceUntil(() -> LevelFrameRuntimeAccess.onRunwayStrip(GameServices.level()), 850, "the runway starts");
        // This unpaced loop can outrun the destination's background build, which is submitted a few frames in.
        for (int i = 0; i < 5; i++) tick();
        PreparedLevelWorkerTestSync.awaitSubmittedWork();
        advanceUntil(() -> driver.currentEncounterId().equals("CNZ") && GameServices.level().getCurrentZone() == 3,
                2_500, "the runway installs Casino Night");
        assertFalse(driver.step.bossArenaActive(), "the snapshot precedes the arena trigger");
        var registry = SessionManager.getCurrentGameplayMode().getRewindRegistry();
        var beforeTrigger = registry.capture();

        List<String> straight = arrivalReplay();
        assertTrue(straight.stream().anyMatch(row -> row.endsWith("arena=true")), "the straight run triggers the arena");
        assertNotNull(casinoNightBoss(), "the straight run reaches the fight");
        registry.restore(beforeTrigger);
        assertEquals(straight, arrivalReplay(), "the rewound run replays the straight run");
    }

    private List<String> arrivalReplay() throws Exception {
        int probeX = 0x2918 - 0x20; // on the landing extension, left of the Casino Night entrance
        var probe = new AbstractObjectInstance(new ObjectSpawn(probeX, 0x6EC, 0, 0, 0, false, 0), "Runway probe") {
            @Override public void appendRenderCommands(List<com.openggf.graphics.GLCommand> commands) { }
            @Override public void update(int frameCounter, com.openggf.game.PlayableEntity actor) { }
        };
        var objects = GameServices.level().getObjectManager();
        var rows = new java.util.ArrayList<String>();
        for (int i = 0; i < 260; i++) {
            if (i == 0) objects.addDynamicObject(probe);
            player().setInvulnerableFrames(120);
            tick();
            var boss = casinoNightBoss();
            rows.add(i + " player=" + player().getCentreX() + "," + player().getCentreY()
                    + " camera=" + GameServices.camera().getX()
                    + " probe=" + objects.getActiveObjects().contains(probe)
                    + " boss=" + (boss == null ? "-" : boss.getX() + "," + boss.getY())
                    + " arena=" + driver.step.bossArenaActive());
        }
        return rows;
    }

    private static Sonic2CNZBossInstance casinoNightBoss() {
        return GameServices.level().getObjectManager().getActiveObjects().stream()
                .filter(Sonic2CNZBossInstance.class::isInstance).map(Sonic2CNZBossInstance.class::cast)
                .findFirst().orElse(null);
    }

    @Test
    void noLivesEndsOnTheFirstNativeDeath() throws Exception {
        boot();
        open(new BossRushTestDriver(0, 0, false, false, 0));
        assertEntry(0, false, 0);
        approach(0x28F0, 0x2940, 0);
        killPlayer();
        advanceUntil(() -> driver.ended == RunEndReason.LEFT, 120, "one attempt with no lives");
        assertEquals(1, driver.loads);
        assertEquals(List.of(), driver.splitFrames());
        int failedFrames = Math.toIntExact(driver.step.ordinal() - driver.arenaStep);
        assertTrue(failedFrames > 0);
        assertEquals(new BossRushTestDriver.Result(false, failedFrames, 1, 0, 0, null, true), driver.result());
    }

    @Test
    void stockHudFollowsBothWidescreenAnchors() throws Exception {
        boolean render = PresentationOffscreenTestContext.requested();
        screenWidth = 400;
        try (var context = render ? PresentationOffscreenTestContext.openConfigured(screenWidth, HEIGHT,
                PresentationOffscreenTestContext.LegacyProfile.ENGINE_CORE) : null) {
            try {
                boot(render);
                if (render) initRulesCaptureDirectory();
                open(new BossRushTestDriver(3, 3, false, false, 0));
                approach(ARENA_MIN[0], ARENA_MAX[0], 0);
                int frames = defeat(0);
                awaitVictoriousExit("save the comparison run");

                open(new BossRushTestDriver(3, 3, false, false, 0));
                assertEquals(frames, driver.previousBestTotal());
                assertEquals(frames, driver.previousBestSplit(0));
                approach(ARENA_MIN[0], ARENA_MAX[0], 0);
                runHudAnchor("DEFAULT", 40, "splits-default");
                runHudAnchor("LEFT_EDGE", 0, "splits-left-edge");
            } finally {
                if (render) {
                    close();
                    GraphicsManager.getInstance().cleanup();
                }
            }
        }
    }

    private void runHudAnchor(String anchor, int expectedOrigin, String name) throws Exception {
        var graphics = GameServices.graphics();
        var config = GameServices.configuration();
        config.setConfigValue(SonicConfiguration.DISPLAY_HUD_ANCHOR, anchor);
        var hud = (HudRenderManager) LevelHudCoverAccess.hudIdentity(GameServices.level());
        HudProfileAccess.applyDisplaySettings(hud, config);
        if (rulesCaptureDirectory != null) {
            assertEquals(expectedOrigin, HudProfileAccess.nativeOriginX(graphics, screenWidth));
            LevelHudCoverAccess.setCovered(GameServices.level(), true);
            var before = drawGameplay();
            var level = GameServices.level();
            LevelHudCoverAccess.setCovered(level, false);
            level.setForceHudSuppressed(true);
            try {
                assertArrayEquals(before.pixels(), drawGameplay().pixels(),
                        "native HUD suppression also applies to the run's clock and stock");
            } finally {
                level.setForceHudSuppressed(false);
            }
            var after = drawGameplay();
            loop.renderHostedRunOverlay();
            assertArrayEquals(after.pixels(), ScreenshotCapture.captureFramebuffer(screenWidth, HEIGHT).pixels(),
                    "the native HUD owns the full scoreboard");
            for (int top : new int[]{8, 24, 40, 200}) {
                int ink = 0;
                for (int y = top; y < top + 16; y++) {
                    for (int x = 0; x < expectedOrigin + 120; x++) {
                        if (before.argb(x, y) == after.argb(x, y)) continue;
                        assertTrue(x >= expectedOrigin + 16, "left edge of the anchored HUD");
                        ink++;
                    }
                }
                assertTrue(ink > 30, "native HUD row at " + top);
            }
            saveRulesCapture(name, after);
        }
    }

    private void initRulesCaptureDirectory() throws Exception {
        rulesCaptureDirectory = TestSessionOutputPaths.diagnostics(Path.of("target"), "boss-rush-rules-ui");
        Files.createDirectories(rulesCaptureDirectory);
    }

    private void saveRulesCapture(String name, RgbaImage frame) throws Exception {
        ScreenshotCapture.saveFramePNG(frame, rulesCaptureDirectory.resolve(name + ".png"));
    }

    private void saveIntegrationCapture(String name, RgbaImage frame) throws Exception {
        ScreenshotCapture.saveFramePNG(frame, integrationCaptureDirectory.resolve(name + ".png"));
    }

    private void saveOverlayCapture(String name) throws Exception {
        if (rulesCaptureDirectory != null) {
            drawGameplay();
            loop.renderHostedRunOverlay();
            saveRulesCapture(name, ScreenshotCapture.captureFramebuffer(screenWidth, HEIGHT));
        }
    }

    private void assertEntry(int zone, boolean retry, int elapsed) {
        var start = driver.ready;
        assertEquals(zone, start.spec().zone());
        assertEquals(retry, start.deathRestart());
        assertFalse(start.spec().policy().zoneIntros());
        assertFalse(start.spec().area().cameraFenced());
        assertEquals(start.spec().area().spawnX(), player().getCentreX());
        // Initial floor contact can lower Tails by the difference in standing radii.
        int spawnY = start.spec().area().spawnY();
        int centreY = player().getCentreY();
        int standingOffset = 0x13 - player().getStandYRadius();
        assertTrue(centreY >= spawnY && centreY <= spawnY + standingOffset,
                () -> "spawn Y after initial floor contact: " + centreY + " (requested " + spawnY + ")");
        assertEquals(Direction.RIGHT, player().getDirection());
        assertFalse(GameServices.gameState().isBossFightActive(), "entry precedes the native flag");
        assertEquals(elapsed, loop.hostedRuns.hudTimeFrames());
    }

    @Override
    void tick() throws Exception {
        super.tick();
        if (handoff != null) handoff.observe();
        if (crossing != null) crossing.observe(null);
        if (drawStrip && driver != null && driver.handle != null && driver.handle.isActive()
                && LevelFrameRuntimeAccess.onRunwayStrip(GameServices.levelOrNull())) drawGameplay();
    }

    private final class Handoff {
        private final int source;
        private final String route;
        private final int elapsed;
        private final RunwayBackgroundProbe background = new RunwayBackgroundProbe();
        private int steps;
        private RgbaImage lastGameplay;

        private Handoff(int source, String route, int elapsed) {
            this.source = source;
            this.route = route;
            this.elapsed = elapsed;
        }

        private void observe() throws Exception {
            var level = GameServices.level();
            if (level.getCurrentZone() != source || !LevelFrameRuntimeAccess.onRunwayStrip(level)) {
                return;
            }
            assertEquals(elapsed, loop.hostedRuns.hudTimeFrames(), route + " runway and stop clock");
            assertTrue(driver.step.race().suspended(), route + " race suspension");
            if (++steps == 5) PreparedLevelWorkerTestSync.awaitSubmittedWork();
            assertFalse(background.hasPreview(), route + " only the outgoing world is visible");
            if (integrationCaptureDirectory != null) lastGameplay = drawGameplay();
        }
    }

    private final class Crossing {
        private final int joinX;
        private final String route;
        private final int elapsed;
        private int age;
        private RgbaImage previous;

        private Crossing(int joinX, String route, int elapsed) {
            this.joinX = joinX;
            this.route = route;
            this.elapsed = elapsed;
        }

        private void observe(RgbaImage departing) throws Exception {
            assertEquals(elapsed, loop.hostedRuns.hudTimeFrames(), route + " approach is untimed");
            assertFalse(loop.resolveFadeManager().isActive(), route + " has no scene transition");
            assertFalse(driver.step.playerDead(), route + " safe approach");
            if (captureDirectory != null) {
                var image = drawGameplay();
                var join = driver.handle.runwayJoin();
                assertNotNull(join, route + " terrain boundary");
                assertEquals(joinX - GameServices.camera().getXCopy(), join.x(), 16, route + " fixed join");
                if (departing != null) {
                    saveIntegrationCapture(route + "-before", departing);
                    previous = departing;
                }
                assertFalse(java.util.Arrays.equals(previous.pixels(), image.pixels()), route + " repeated frame " + age);
                previous = image;
                if (age == 0 || age == 24 || player().getCentreX() >= joinX) {
                    loop.renderHostedRunOverlay();
                    saveIntegrationCapture(route + "-approach-" + age,
                            ScreenshotCapture.captureFramebuffer(WIDTH, HEIGHT));
                }
            }
            age++;
            if (player().getCentreX() >= joinX) crossing = null;
        }
    }
}
