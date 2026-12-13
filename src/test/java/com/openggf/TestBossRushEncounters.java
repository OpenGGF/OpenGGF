package com.openggf;

import com.openggf.audio.AudioManager;
import com.openggf.audio.NullAudioBackend;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.control.GamepadStateSource;
import com.openggf.control.InputHandler;
import com.openggf.data.RomManager;
import com.openggf.debug.DebugOverlayManager;
import com.openggf.debug.PerformanceProfiler;
import com.openggf.debug.playback.PlaybackDebugManager;
import com.openggf.game.CrossGameFeatureProvider;
import com.openggf.game.GameServices;
import com.openggf.game.RomDetectionService;
import com.openggf.game.ShieldType;
import com.openggf.game.save.SavePaths;
import com.openggf.game.session.EngineContext;
import com.openggf.game.session.EngineServices;
import com.openggf.game.session.SessionManager;
import com.openggf.game.sonic2.objects.bosses.Sonic2ARZBossInstance;
import com.openggf.game.sonic2.objects.bosses.Sonic2CNZBossInstance;
import com.openggf.graphics.GraphicsManager;
import com.openggf.graphics.GraphicsSceneInternalAccess;
import com.openggf.graphics.SpriteSatInternalAccess;
import com.openggf.graphics.RgbaImage;
import com.openggf.graphics.ScreenshotCapture;
import com.openggf.level.LevelFrameRuntimeAccess;
import com.openggf.level.LevelManager;
import com.openggf.level.LevelHudCoverAccess;
import com.openggf.level.Pattern;
import com.openggf.level.PreparedLevelWorkerTestSync;
import com.openggf.level.RunwayBackgroundProbe;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.HudProfileAccess;
import com.openggf.level.objects.HudRenderManager;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.ShieldObjectInstance;
import com.openggf.level.objects.boss.AbstractBossInstance;
import com.openggf.mods.ModRuntimeFindingStore;
import com.openggf.mods.ModStateSaveResult;
import com.openggf.mods.code.ModContextTestAccess;
import com.openggf.mods.code.ModFaultBoundary;
import com.openggf.mods.code.OwnedTitleEntry;
import com.openggf.mods.run.RunEndReason;
import com.openggf.mods.scene.host.SceneSurface;
import com.openggf.physics.Direction;
import com.openggf.physics.GroundSensor;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.TestSessionOutputPaths;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import openggf.bossrush.BossRushTestDriver;
import com.openggf.tools.PresentationOffscreenTestContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.opentest4j.AssertionFailedError;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.glfw.GLFW.GLFW_GAMEPAD_BUTTON_DPAD_DOWN;
import static org.lwjgl.glfw.GLFW.GLFW_GAMEPAD_BUTTON_DPAD_UP;
import static org.lwjgl.glfw.GLFW.GLFW_GAMEPAD_BUTTON_X;
import static org.lwjgl.glfw.GLFW.GLFW_PRESS;
import static org.lwjgl.glfw.GLFW.GLFW_RELEASE;
import static org.lwjgl.opengl.GL11.*;

@RequiresRom(SonicGame.SONIC_2)
class TestBossRushEncounters {
    private static final String[] IDS = {"EHZ", "CPZ", "ARZ", "CNZ", "HTZ", "MCZ", "OOZ", "MTZ"};
    private static final int[] ARENA_MIN = {0x28F0, 0x2A20, 0x2A40, 0x2860, 0x2EE0, 0x20F0, 0x2880, 0x2AB0};
    private static final int[] ARENA_MAX = {0x2940, 0x2A20, 0x2A40, 0x28E0, 0x2F5E, 0x20F0, 0x28C0, 0x2AB0};
    private static final int WIDTH = 320;
    private static final int HEIGHT = 224;
    private static final int[] RUNWAY_FLOOR_Y = {0x0440, 0x0500, 0x04D0, 0x0700, 0x0504, 0x0680, 0x0260};
    // LevelSizeLoad (s2.asm:14703-14709) sets the bias to half the screen minus 16.
    // ScrollVerti (s2.asm:18167-18186) gives airborne movement $20 either side;
    // use that window as the framing envelope for both airborne and grounded wraps.
    private static final int NATIVE_CAMERA_Y_BIAS = HEIGHT / 2 - 16;
    private static final int NATIVE_CAMERA_Y_HALF_WINDOW = 0x20;
    private static final int DISSOLVE_MIDPOINT = 11;
    private static final int DISSOLVE_END = 22;
    // Leave the gameplay terrain pass enabled while filtering out player and object sprites.
    private static final LevelManager.LevelRenderOptions DISSOLVE_TERRAIN =
            new LevelManager.LevelRenderOptions(false, false, true, false, false, false, false);
    private static final List<GamepadStateSource.DeviceState> NEUTRAL_PAD = connectedPad(-1);

    @TempDir Path temp;
    private GameLoop loop;
    private Engine engine;
    private InputHandler input;
    private int right;
    private int jump;
    private BossRushTestDriver driver;
    private List<GamepadStateSource.DeviceState> pads = NEUTRAL_PAD;
    private int screenWidth = WIDTH;
    private Path rulesCaptureDirectory;
    private Path captureDirectory;
    private Path integrationCaptureDirectory;
    private Handoff handoff;
    private Dissolve dissolve;
    private int nextDissolveCheckpoint;
    private String previousSaveRoot;

    @BeforeEach
    void isolateSaveRoot() {
        previousSaveRoot = System.getProperty(SavePaths.ROOT_PROPERTY);
        System.setProperty(SavePaths.ROOT_PROPERTY, temp.resolve("saves").toString());
    }

    @AfterEach
    void restoreSaveRoot() {
        if (previousSaveRoot == null) System.clearProperty(SavePaths.ROOT_PROPERTY);
        else System.setProperty(SavePaths.ROOT_PROPERTY, previousSaveRoot);
    }

    @AfterEach
    void close() {
        if (loop != null) {
            loop.modSceneHost.cleanup();
            loop.closePresence();
            loop = null;
        }
        SessionManager.clear();
        Engine.clearGlobalInstance();
        AudioManager.getInstance().destroy();
        EngineServices.configure(EngineContext.fromLegacySingletonsForBootstrap());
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
        advanceUntil(() -> driver.ended == RunEndReason.LEFT, 120, "cold finish returns through a fade");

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
        advanceUntil(() -> driver.ended == RunEndReason.LEFT, 120, "retry finish returns through a fade");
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
        int floorY = RUNWAY_FLOOR_Y[zone];
        var runway = BossRushTestDriver.runway(zone);
        var actor = player();
        var floor = new GroundSensor(actor, Direction.DOWN, (byte) 0, (byte) 0, true);
        short y = (short) (floorY - 1 - actor.getCentreY());
        int x = runway.sourceX() - actor.getCentreX();
        int distance = floor.scan((short) x, y).distance();
        assertTrue(Math.abs(distance) <= 2, id + " surface near the departure floor");
        for (int pixel = 0; pixel < runway.sourceWidth(); pixel++) {
            var sample = floor.scan((short) (x + pixel), y);
            assertNotEquals(0, sample.tileId(), id + " native collision at slice pixel " + pixel);
            assertEquals(distance, sample.distance(), id + " level support at slice pixel " + pixel);
            assertTrue(sample.angle() == 0 || (sample.angle() & 1) != 0,
                    id + " flat support angle at slice pixel " + pixel);
        }
    }

    @Test
    void allEightBossesShareOneHostedRunAndDeathRetriesTheCurrentArrival() throws Exception {
        boolean render = PresentationOffscreenTestContext.requested();
        try (var context = render ? PresentationOffscreenTestContext.openConfigured(WIDTH, HEIGHT,
                PresentationOffscreenTestContext.LegacyProfile.CORE_41) : null) {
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
                        .withComparisonTimes(1_500, 455, 100, 260, 240, 97, 100, 100, 100));
                assertEntry(0, false, 0);
                var run = driver.handle;
                int elapsed = 0;
                for (int zone = 0; zone < IDS.length; zone++) {
                    approach(ARENA_MIN[zone], ARENA_MAX[zone], elapsed);
                    advanceUntil(() -> dissolve == null, DISSOLVE_END, "finish checking the arrival dissolve");
                    if (zone == 1) {
                        assertTrue(driver.hudRows().getFirst().endsWith("PB 0:01.66"));
                        assertTrue(driver.hudRows().getLast().endsWith("EHZ -0:00.10  RUN -0:00.10"));
                        saveOverlayCapture("splits-after-completed");
                    }
                    if (zone == 3) {
                        killPlayer();
                        elapsed = loop.hostedRuns.hudTimeFrames();
                        advanceUntil(() -> driver.loads == 2, 650, "Casino Night death reload");
                        assertEquals(zone, GameServices.level().getCurrentZone());
                        assertArrival(zone);
                        assertEquals(20, run.playerRings());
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
                        assertEquals(List.of("EHZ 0:07.48  PB -0:00.10", "TOTAL 0:07.48  RUN -0:00.10"),
                                driver.hudRows(), "deltas are available on the killing hit");
                    }
                    if (zone < IDS.length - 1) {
                        var world = SessionManager.getCurrentGameplayMode();
                        advanceSeamlessly(zone, elapsed, zone == 0 ? 17 : 20, ShieldType.BASIC);
                        assertSame(world, SessionManager.getCurrentGameplayMode());
                        assertSame(run, driver.handle);
                        assertEquals(zone < 3 ? 1 : 2, driver.loads, "only the native retry reloads the run");
                    }
                }
                advanceUntil(() -> driver.ended == RunEndReason.LEFT, 120, "Metropolis finishes the run");
                assertEquals(8, driver.splitFrames().size());
                assertEquals(new BossRushTestDriver.Result(true, elapsed, 1, 1, 20, ShieldType.BASIC, true),
                        driver.result());
                if (rulesCaptureDirectory != null) {
                    glClear(GL_COLOR_BUFFER_BIT | GL_DEPTH_BUFFER_BIT);
                    loop.modSceneHost.draw(SceneSurface.projection(WIDTH, HEIGHT), new int[]{0, 0, WIDTH, HEIGHT});
                    var results = ScreenshotCapture.captureFramebuffer(WIDTH, HEIGHT);
                    saveRulesCapture("results", results);
                    saveIntegrationCapture("results", results);
                }
                assertNull(dissolve, "the last transition completed its dissolve");
            } finally {
                if (render) {
                    close();
                    GraphicsManager.getInstance().cleanup();
                }
            }
        }
    }

    @Test
    void sharedStockRemainsDepletedAtTheSecondNativeRestCard() throws Exception {
        boolean render = PresentationOffscreenTestContext.requested();
        try (var context = render ? PresentationOffscreenTestContext.openConfigured(WIDTH, HEIGHT,
                PresentationOffscreenTestContext.LegacyProfile.CORE_41) : null) {
            try {
                boot(render);
                if (render) initRulesCaptureDirectory();
                open(new BossRushTestDriver(3, 3, false, false, true, 0, 1, 2)
                        .withComparisonTimes(1_500, 455, 100, 260));

                int elapsed = reachSharedStockRestStop(0, 0);
                pressPad(GLFW_GAMEPAD_BUTTON_DPAD_DOWN);
                assertEquals("SHIELD", driver.restStopFocus());
                pressPad(GLFW_GAMEPAD_BUTTON_X);
                pressPad(GLFW_GAMEPAD_BUTTON_DPAD_DOWN);
                assertEquals("RINGS", driver.restStopFocus());
                pressPad(GLFW_GAMEPAD_BUTTON_X);
                assertSupplies(17, ShieldType.BASIC, "first shared-stock take");
                assertTrue(driver.restStopOffersRings());
                pressPad(GLFW_GAMEPAD_BUTTON_DPAD_DOWN);
                pressPad(GLFW_GAMEPAD_BUTTON_X);
                PreparedLevelWorkerTestSync.awaitSubmittedWork();
                advanceUntil(() -> GameServices.level().getCurrentZone() == 1, 600, "advance to Chemical Plant");
                input.handleKeyEvent(right, GLFW_RELEASE);
                driver.arenaStep = -1;

                reachSharedStockRestStop(1, elapsed);
                assertEquals("CONTINUE", driver.restStopFocus());
                assertFalse(driver.restStopOffersShield(), "the first shield is still carried");
                assertTrue(driver.restStopOffersRings());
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
        advanceUntil(driver::restStopVisible, 600, "open the live rest card");
        tick();
        return elapsed + split;
    }

    private void advanceSeamlessly(int source, int elapsed, int rings, ShieldType shield) throws Exception {
        var level = GameServices.level();
        var camera = GameServices.camera();
        var runway = BossRushTestDriver.runway(source);
        int installCount = level.preparedLevelInstallCount();
        String route = IDS[source] + "-" + IDS[source + 1];
        boolean wrapped = false;
        boolean onRunway = false;
        boolean jumped = false;
        boolean holdingForContinue = source == 0 && driver.handle.playerShield() == null;
        boolean takeRefill = source == 1;
        int wraps = 0;
        // A hop clears foreground foliage in ARZ and lifts Sonic into the moving
        // camera's follow window where the outgoing arenas still cap its descent.
        int wrapJumpLead = switch (source) {
            case 0, 1, 2 -> 0x40;
            case 3 -> 0xA0;
            case 5 -> 0x30; // Hop later so the first wrap samples below the top of the follow window.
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
        handoff = new Handoff(source, route, elapsed, runway.left());
        input.handleKeyEvent(right, GLFW_PRESS);
        for (int frame = 0; frame < 1100; frame++) {
            int previousCameraX = camera.getX();
            boolean jumpToHillTopBank = source == 4 && !onRunway
                    && !player().getAir() && player().getCentreX() >= 0x2FEC;
            boolean jumpNearWrap = onRunway && wrapJumpLead > 0
                    && previousCameraX >= runway.wrapCameraX() - wrapJumpLead;
            if (!jumped && (jumpToHillTopBank || jumpNearWrap)) {
                input.handleKeyEvent(jump, GLFW_PRESS);
                jumped = true;
            }
            int screenX = player().getCentreX() - camera.getXCopy();
            Scroll previousScroll = scrollOutput();
            tick();
            assertEquals(elapsed, loop.hostedRuns.hudTimeFrames(), route + " clock through escape and runway");
            assertFalse(driver.step.actComplete(), route + " bypasses the prison");
            assertFalse(loop.resolveFadeManager().isActive(), route + " stays live after frame " + frame + " - " + driver.step + " maxX " + camera.getMaxX());
            assertTrue(driver.handle.isActive(), route + " keeps the hosted run alive");
            if (level.getCurrentZone() != source) {
                assertTrue(wrapped, route + " completes its first runway wrap before install");
                assertTrue(handoff.previewComplete, route + " completes the background crossfade before install");
                assertFalse(driver.restStopVisible(), route + " dismisses the rest stop before install");
                assertEquals(source + 1, level.getCurrentZone());
                assertEquals(installCount + 1, level.preparedLevelInstallCount(), route + " uses the prepared build");
                assertEquals(screenX, player().getCentreX() - camera.getXCopy(), route + " preserves screen X");
                assertArrival(source + 1);
                if (!holdingForContinue) {
                    assertEquals(BossRushTestDriver.referenceCameraX(source + 1), (int) camera.getXCopy(),
                            route + " arrives with the camera before the encounter");
                }
                pads = NEUTRAL_PAD;
                var hud = (HudRenderManager) LevelHudCoverAccess.hudIdentity(level);
                assertEquals(elapsed, HudProfileAccess.hostTimeFrames(hud), route + " rendered clock");
                assertSupplies(rings, shield, route + " dissolve frame 0");
                assertFalse(GameServices.gameState().isBossFightActive(), route + " awaits the native arena");
                dissolve = new Dissolve(source + 1, level.getCurrentAct(), level.getFrameCounter(), route,
                        rings, shield, handoff.background);
                nextDissolveCheckpoint = DISSOLVE_MIDPOINT;
                Scroll installScroll = scrollOutput();
                if (captureDirectory != null) {
                    assertNotNull(handoff.lastGameplay);
                    handoff.background.register();
                    var firstTerrain = drawGameplay(DISSOLVE_TERRAIN);
                    var liveBackground = handoff.background.last();
                    handoff.background.captureInstallDifference(route, handoff.lastPreview, liveBackground);
                    RunwayBackgroundProbe.assertSameRgb(handoff.lastPreview, liveBackground,
                            route + " installs the final preview background without a pop");
                    if (source == 0) {
                        var pixels = liveBackground.pixels().clone();
                        pixels[0] ^= 1;
                        var brokenBackground = new RgbaImage(WIDTH, HEIGHT, pixels);
                        var mismatch = assertThrows(AssertionFailedError.class,
                                () -> RunwayBackgroundProbe.assertSameRgb(handoff.lastPreview, brokenBackground,
                                        route + " deliberately corrupt install background"));
                        System.out.println("Background-pop negative control failed as expected. " + mismatch.getMessage());
                    }
                    assertEquals(handoff.lastTerrainPixel, firstTerrain.argb(160, 120),
                            route + " starts with the retained world");
                    assertDissolvePlayer(dissolve, route + " dissolve frame 0");
                }
                input.handleKeyEvent(right, GLFW_RELEASE);
                // Rebuild at the same destination camera and counter, after observing
                // the install picture. Native water and heat bands can animate on the next step.
                level.recomputeParallaxOnlyForCurrentFrame();
                Scroll destination = scrollOutput();
                assertScroll(destination, installScroll, route + " publishes destination scroll on install");
                if (source == 0) {
                    var failure = assertThrows(AssertionFailedError.class,
                            () -> assertScroll(destination, previousScroll, "deliberately stale outgoing scroll"));
                    System.out.println("Stale-scroll negative control failed as expected. " + failure.getMessage());
                }
                driver.arenaStep = -1;
                System.out.printf("%s installed at camera %04X after %d frames with clock %d%n",
                        route, (int) camera.getXCopy(), frame + 1, elapsed);
                handoff = null;
                return;
            }
            pads = NEUTRAL_PAD;
            boolean runwayNow = LevelFrameRuntimeAccess.excludesRunwayPlacement(level, runway.left());
            if (!onRunway && runwayNow) {
                assertTrue(camera.getX() > ARENA_MAX[source]
                                || player().getCentreX() > ARENA_MAX[source] + 0x128,
                        route + " starts only after the native boundary opens");
                assertTrue(driver.restStopVisible(), route + " opens a rest stop");
                assertEquals("CONTINUE", driver.restStopFocus(), route + " defaults to Continue");
                assertEquals(IDS[source], driver.restStopSplitId(),
                        route + " opens on the just-cleared split while Right is held");
                assertTrue(driver.restStopOffersRings(), route + " Restock offers rings");
                if (integrationCaptureDirectory != null) {
                    loop.renderHostedRunOverlay();
                    saveIntegrationCapture(route + "-rest-card", ScreenshotCapture.captureFramebuffer(WIDTH, HEIGHT));
                }
                if (holdingForContinue) {
                    assertTrue(driver.restStopOffersShield());
                    assertEquals(List.of("EHZ 0:07.48  PB -0:00.10", "TOTAL 0:07.48  RUN -0:00.10"),
                            driver.hudRows(), "completed deltas stay fixed on the runway");
                    saveOverlayCapture("rest-default");
                }
            }
            onRunway = runwayNow;
            if (onRunway) {
                int currentRings = !wrapped && (holdingForContinue || takeRefill) ? rings - 3 : rings;
                var currentShield = !wrapped && holdingForContinue ? null : shield;
                assertSupplies(currentRings, currentShield, route + " runway");
                assertFalse(player().isHurt(), route + " runway stays safe");
                assertEquals(0, player().getInvulnerableFrames(), route + " runway runs without invulnerability");
            }
            boolean justWrapped = onRunway && camera.getX() < previousCameraX;
            if (justWrapped && ++wraps == 2 && holdingForContinue) {
                assertTrue(driver.handle.encounterReady(), route + " prepared install is ready");
                assertTrue(driver.restStopVisible(), route + " waits through a second wrap for Continue");
                assertTrue(camera.getX() + wraps * BossRushTestDriver.runwayRepeatWidth() >= ARENA_MAX[source] + WIDTH,
                        route + " has cleared the old arena");
                pad(GLFW_GAMEPAD_BUTTON_X);
            }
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
                    assertFeetClear(route);
                }
                if (handoff.lastGameplay != null) {
                    ScreenshotCapture.savePNG(handoff.lastGameplay, captureDirectory.resolve(route + "-first-wrap.png"));
                }
                // The original wrap framing probe needs an uninterrupted approach. Use the
                // card after sampling that wrap, while the arena clearance is still in progress.
                if (holdingForContinue) {
                    claimFirstStopSupplies(elapsed, route);
                } else {
                    if (takeRefill) {
                        pressPad(GLFW_GAMEPAD_BUTTON_DPAD_UP);
                        assertEquals("RINGS", driver.restStopFocus());
                        pressPad(GLFW_GAMEPAD_BUTTON_X);
                        assertSupplies(rings, shield, route + " the next stop refills the ring grant");
                        pressPad(GLFW_GAMEPAD_BUTTON_DPAD_DOWN);
                        assertEquals("CONTINUE", driver.restStopFocus());
                    }
                    pad(GLFW_GAMEPAD_BUTTON_X);
                }
            }
        }
        fail(route + " did not install. Last step " + driver.step + ", camera " + (int) camera.getX());
    }

    private void claimFirstStopSupplies(int elapsed, String route) throws Exception {
        pressPad(GLFW_GAMEPAD_BUTTON_DPAD_DOWN);
        assertEquals("SHIELD", driver.restStopFocus());
        pressPad(GLFW_GAMEPAD_BUTTON_X);
        assertSupplies(14, ShieldType.BASIC, route + " shield grant");
        assertFalse(driver.restStopOffersShield());
        assertShieldAwardDraws();
        if (rulesCaptureDirectory != null) {
            captureShieldAward();
        }
        pressPad(GLFW_GAMEPAD_BUTTON_X);
        assertSupplies(14, ShieldType.BASIC, route + " second shield accept");
        pressPad(GLFW_GAMEPAD_BUTTON_DPAD_DOWN);
        assertEquals("RINGS", driver.restStopFocus());
        pressPad(GLFW_GAMEPAD_BUTTON_X);
        assertSupplies(17, ShieldType.BASIC, route + " ring grant");
        assertFalse(driver.restStopOffersRings());
        pressPad(GLFW_GAMEPAD_BUTTON_X);
        assertSupplies(17, ShieldType.BASIC, route + " second ring accept");
        pressPad(GLFW_GAMEPAD_BUTTON_DPAD_UP);
        assertEquals("CONTINUE", driver.restStopFocus());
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

        int floorY = RUNWAY_FLOOR_Y[source];
        int floorScreenY = floorY - viewport.top();
        int screenX = actor.getCentreX() - viewport.left();
        assertTrue(screenX >= 0 && screenX < viewport.width() && floorScreenY > screenY
                        && floorScreenY + Pattern.PATTERN_HEIGHT <= viewport.height(),
                route + " floor beneath the player is visible for a full pattern row at Y " + floorScreenY);
        var floor = new GroundSensor(actor, Direction.DOWN, (byte) 0, (byte) 0, true);
        var sample = floor.scan((short) 0, (short) (floorY - 1 - actor.getCentreY()));
        assertTrue(sample.tileId() != 0 && Math.abs(sample.distance()) <= 2,
                route + " visible surface supports the player");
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

    private static void assertFeetClear(String route) {
        var actor = player();
        int feet = actor.getCentreY() + actor.getYRadius();
        for (int y = feet - 4; y < feet; y++) {
            for (int x = actor.getCentreX() - 5; x <= actor.getCentreX() + 5; x++) {
                assertFalse(foregroundPixel(x, y, true),
                        "%s foreground covers a foot pixel at %04X/%04X".formatted(route, x, y));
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

    private static Scroll scrollOutput() {
        var parallax = GameServices.parallax();
        return new Scroll(parallax.getVscrollFactorBG(), parallax.getHScrollForShader().clone());
    }

    private static void assertScroll(Scroll expected, Scroll actual, String label) {
        assertEquals(expected.vertical(), actual.vertical(), label + " vertical");
        assertArrayEquals(expected.horizontal(), actual.horizontal(), label + " horizontal");
    }

    private record Scroll(short vertical, int[] horizontal) { }

    private static void assertArrival(int zone) {
        var arrival = BossRushTestDriver.arrival(zone);
        assertEquals(arrival.act(), GameServices.level().getCurrentAct());
        assertEquals(arrival.centreX(), player().getCentreX(), IDS[zone] + " arrival X");
        assertEquals(arrival.centreY(), player().getCentreY(), IDS[zone] + " arrival Y");
    }

    private RgbaImage drawGameplay() {
        return drawGameplay(LevelManager.LevelRenderOptions.gameplay());
    }

    private RgbaImage drawGameplay(LevelManager.LevelRenderOptions options) {
        var graphics = GameServices.graphics();
        GameServices.level().setClearColor();
        glClear(GL_COLOR_BUFFER_BIT | GL_DEPTH_BUFFER_BIT);
        GameServices.level().drawWithRenderOptions(GameServices.sprites(), options);
        GraphicsSceneInternalAccess.flushHostScene(graphics);
        assertEquals(GL_NO_ERROR, glGetError(), "headless gameplay draw");
        return ScreenshotCapture.captureFramebuffer(screenWidth, HEIGHT);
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
        advanceSeamlessly(0, firstSplit, 17, ShieldType.BASIC);
        assertSame(firstWorld, SessionManager.getCurrentGameplayMode());
        assertEquals(1, driver.loads);

        approach(0x2A20, 0x2A20, firstSplit);
        advanceUntil(() -> dissolve == null, DISSOLVE_END, "finish checking the arrival dissolve");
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
    void splitHudFollowsBothWidescreenAnchors() throws Exception {
        boolean render = PresentationOffscreenTestContext.requested();
        screenWidth = 400;
        try (var context = render ? PresentationOffscreenTestContext.openConfigured(screenWidth, HEIGHT,
                PresentationOffscreenTestContext.LegacyProfile.CORE_41) : null) {
            try {
                boot(render);
                if (render) initRulesCaptureDirectory();
                open(new BossRushTestDriver(3, 3, false, false, 0));
                approach(ARENA_MIN[0], ARENA_MAX[0], 0);
                int frames = defeat(0);
                advanceUntil(() -> driver.ended == RunEndReason.LEFT, 120, "save the comparison run");

                open(new BossRushTestDriver(3, 3, false, false, 0));
                assertEquals(frames, driver.previousBestTotal());
                assertEquals(frames, driver.previousBestSplit(0));
                approach(ARENA_MIN[0], ARENA_MAX[0], 0);
                assertTrue(driver.hudRows().getFirst().endsWith("PB 0:07.48"), "live split shows the target");
                assertTrue(driver.hudRows().getLast().endsWith("PB 0:07.48"), "live total shows the target");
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
            var before = drawGameplay();
            loop.renderHostedRunOverlay();
            var after = ScreenshotCapture.captureFramebuffer(screenWidth, HEIGHT);
            // Both panels share the native anchor even though the cartridge HUD
            // is hidden. Check the first border pixel and its untouched neighbour.
            for (int top : new int[]{8, 25}) {
                int x = expectedOrigin + 12;
                assertEquals(before.argb(x - 1, top), after.argb(x - 1, top), "outside the panel");
                assertNotEquals(before.argb(x, top), after.argb(x, top), "panel at anchored X");
                assertEquals(com.openggf.mods.ui.MenuTheme.CAP_FACE, after.argb(x, top), "panel border");
            }
            saveRulesCapture(name, after);
        }
    }

    private void initRulesCaptureDirectory() throws Exception {
        rulesCaptureDirectory = TestSessionOutputPaths.diagnostics(Path.of("target"), "boss-rush-rules-ui");
        Files.createDirectories(rulesCaptureDirectory);
    }

    private void saveRulesCapture(String name, RgbaImage frame) throws Exception {
        ScreenshotCapture.savePNG(frame, rulesCaptureDirectory.resolve(name + ".png"));
    }

    private void saveIntegrationCapture(String name, RgbaImage frame) throws Exception {
        ScreenshotCapture.savePNG(frame, integrationCaptureDirectory.resolve(name + ".png"));
    }

    private void saveOverlayCapture(String name) throws Exception {
        if (rulesCaptureDirectory != null) {
            drawGameplay();
            loop.renderHostedRunOverlay();
            saveRulesCapture(name, ScreenshotCapture.captureFramebuffer(screenWidth, HEIGHT));
        }
    }

    private void pressPad(int button) throws Exception {
        pad(button);
        tick();
        if (button == GLFW_GAMEPAD_BUTTON_X) {
            assertTrue(driver.input.menuAccept(), "the pad's mapped A supplies logical accept to the live scene");
        }
        pads = NEUTRAL_PAD;
        tick();
    }

    private void pad(int button) {
        pads = connectedPad(button);
    }

    private static List<GamepadStateSource.DeviceState> connectedPad(int button) {
        boolean[] buttons = new boolean[15];
        if (button >= 0) buttons[button] = true;
        return List.of(GamepadStateSource.DeviceState.connected(0, "Xbox Wireless Controller", buttons, 0, 0));
    }

    private void boot() throws Exception {
        boot(false);
    }

    private void boot(boolean render) throws Exception {
        // The cold title launch opens its ROM through this standalone configuration.
        var roms = RomManager.getInstance();
        SessionManager.clear();
        var config = SonicConfigurationService.createStandalone(temp);
        config.setConfigValue(SonicConfiguration.SONIC_2_ROM,
                RomTestUtils.ensureSonic2RomAvailable().getAbsolutePath());
        config.setConfigValue(SonicConfiguration.AUDIO_ENABLED, false);
        config.setConfigValue(SonicConfiguration.DISPLAY_ASPECT, screenWidth == WIDTH ? "NATIVE_4_3" : "WIDE_16_9");
        config.setConfigValue(SonicConfiguration.CONTROLLER_ENABLED, true);
        // The scripted native hops must not also accept a rest-stop choice.
        config.setConfigValue(SonicConfiguration.P1_B, "B");
        config.resolveDisplayAspect();
        var graphics = GraphicsManager.getInstance();
        if (!render) graphics.initHeadless();
        var audio = AudioManager.getInstance();
        audio.setBackend(new NullAudioBackend());
        var context = new EngineContext(config, graphics, audio, roms,
                PerformanceProfiler.getInstance(), DebugOverlayManager.getInstance(),
                PlaybackDebugManager.getInstance(), RomDetectionService.getInstance(), CrossGameFeatureProvider.getInstance());
        EngineServices.configure(context);
        if (render) {
            graphics.setHeadlessMode(false);
            graphics.init(Engine.RESOURCES_SHADERS_PIXEL_SHADER_GLSL);
            SpriteSatInternalAccess.allowDefaultStencilReuse(graphics);
            graphics.setProjectionMatrixBuffer(SceneSurface.projection(screenWidth, HEIGHT));
            graphics.setViewport(0, 0, screenWidth, HEIGHT);
            glViewport(0, 0, screenWidth, HEIGHT);
        }
        engine = new Engine(context);
        loop = engine.getGameLoop();
        input = new InputHandler(InputBindingFactory.supplier(config), () -> pads);
        loop.setInputHandler(input);
        right = config.getInt(SonicConfiguration.RIGHT);
        jump = config.getInt(SonicConfiguration.P1_B);
    }

    private void open(BossRushTestDriver scene) throws Exception {
        if (driver != null) loop.modSceneHost.cleanup();
        driver = scene;
        var boundary = new ModFaultBoundary(Map.of(), new ModRuntimeFindingStore(),
                ignored -> new ModStateSaveResult.Saved(), ignored -> { });
        var owned = ModContextTestAccess.ownedScene("boss-rush-test", () -> scene, boundary);
        engine.openTitleEntryScene(new OwnedTitleEntry("boss-rush-test", "Boss Rush", owned), List.of("s2"));
        advanceUntil(() -> scene.loads == 1, 150, "cold hosted launch");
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

    private void approach(int min, int max, int elapsed) throws Exception {
        tick();
        assertFalse(driver.step != null && driver.step.bossArenaActive(), "one idle step before the trigger");
        assertEquals(elapsed, loop.hostedRuns.hudTimeFrames());
        input.handleKeyEvent(right, GLFW_PRESS);
        int jumpFrom = switch (GameServices.level().getCurrentZone()) {
            case 4 -> 0x2EF0; // Hill Top lava trench
            case 6 -> 0x28EE; // Oil Ocean ledge
            default -> -1;
        };
        if (jumpFrom >= 0) {
            advanceUntil(() -> player().getCentreX() >= jumpFrom, 140, "reach the approach ledge");
            input.handleKeyEvent(jump, GLFW_PRESS);
        }
        advanceUntil(() -> driver.arenaStep >= 0, 260, "native arena flag rises");
        assertEquals(elapsed, loop.hostedRuns.hudTimeFrames(), "the trigger is the clock's zero point");
        advanceUntil(() -> GameServices.camera().getMinX() == min && GameServices.camera().getMaxX() == max,
                260, "native camera locks");
        if (GameServices.level().getCurrentZone() == 4) {
            // Brake onto the middle island after clearing the first lava gap.
            input.handleKeyEvent(right, GLFW_RELEASE);
            int left = GameServices.configuration().getInt(SonicConfiguration.LEFT);
            input.handleKeyEvent(left, GLFW_PRESS);
            advanceUntil(() -> player().getXSpeed() <= 0, 75, "brake onto Hill Top's middle island");
            input.handleKeyEvent(left, GLFW_RELEASE);
        } else if (jumpFrom >= 0) {
            for (int i = 0; i < 26; i++) tick();
        }
        if (jumpFrom >= 0) {
            input.handleKeyEvent(jump, GLFW_RELEASE);
        }
        input.handleKeyEvent(right, GLFW_RELEASE);
        if (GameServices.level().getCurrentZone() == 1 && player().getXSpeed() > 0) {
            int left = GameServices.configuration().getInt(SonicConfiguration.LEFT);
            input.handleKeyEvent(left, GLFW_PRESS);
            advanceUntil(() -> player().getXSpeed() <= 0, 48, "brake on the entry platform");
            input.handleKeyEvent(left, GLFW_RELEASE);
        }
        for (int i = 0; i < 4; i++) tick();
        assertEquals(min, GameServices.camera().getMinX());
        assertEquals(max, GameServices.camera().getMaxX());
        assertFalse(player().getDead());
    }

    private int defeat(int elapsed) throws Exception {
        advanceUntil(() -> vulnerableBoss() != null, 700, "boss spawns and opens a hit window");
        var boss = vulnerableBoss();
        assertEquals("Sonic2" + IDS[GameServices.level().getCurrentZone()] + "BossInstance",
                boss.getClass().getSimpleName(), "native boss class for this encounter");
        if (boss instanceof Sonic2CNZBossInstance && boss.getState().invulnerabilityTimer != 0) {
            // Obj51's shipped first-hit path starts its inherited timer before normal defeat handling.
            int startingHealth = boss.getState().hitCount;
            hitDuringObjectPass(boss, false);
            advanceUntil(() -> boss.getState().hitCount == startingHealth - 1
                            && boss.getState().invulnerabilityTimer == 0 && hasAttackableBody(boss),
                    150, "Casino Night's native first hit and recovery");
        }
        assertFalse(driver.step.bossDefeated());
        hitDuringObjectPass(boss, true);
        advanceUntil(() -> driver.step.bossDefeated(), 12, "the production final-hit path confirms defeat");
        assertFalse(driver.step.actComplete(), "the split is earlier than the prison");
        int split = Math.toIntExact(driver.step.ordinal() - driver.arenaStep);
        assertTrue(split > 0);
        assertEquals(split, driver.splitFrames().getLast());
        assertEquals(elapsed + split, loop.hostedRuns.hudTimeFrames());
        return split;
    }

    static void hitDuringObjectPass(AbstractBossInstance boss, boolean finalHit) {
        // Admit a native hit callback during the object pass. The boss itself confirms
        // defeat (including delayed confirmation in its own routine where applicable).
        GameServices.level().getObjectManager().addDynamicObject(new AbstractObjectInstance(
                new ObjectSpawn(player().getCentreX(), player().getCentreY(), 0, 0, 0, false, 0), "Boss hit") {
            @Override public void appendRenderCommands(List<com.openggf.graphics.GLCommand> commands) { }

            @Override public void update(int frameCounter, com.openggf.game.PlayableEntity actor) {
                if (finalHit) boss.collapseToFinalHit();
                boss.onPlayerAttack(actor, null);
                setDestroyed(true);
            }
        });
    }

    private static AbstractBossInstance vulnerableBoss() {
        return GameServices.level().getObjectManager().getActiveObjects().stream()
                .filter(AbstractBossInstance.class::isInstance).map(AbstractBossInstance.class::cast)
                .filter(TestBossRushEncounters::hasAttackableBody)
                .findFirst().orElse(null);
    }

    private static boolean hasAttackableBody(AbstractBossInstance boss) {
        int flags = boss.getCollisionFlags();
        if (flags == 0 || boss.getState().hitCount <= 0 || boss.getState().defeated) return false;
        if (boss instanceof Sonic2CNZBossInstance) {
            // Obj51's raw collision byte describes the body. The electric field is a separate region.
            return true;
        }
        if (boss instanceof Sonic2ARZBossInstance) {
            // Obj89 confirms a final hit in its own hover routine after descending between the pillars.
            return boss.getState().routine == 2;
        }
        return (flags & 0xC0) == 0xC0;
    }

    private void killPlayer() throws Exception {
        driver.handle.setPlayerLoadout(0, null);
        assertTrue(player().applyHurtOrDeathIgnoringIFrames(player().getCentreX(), false, false));
        advanceUntil(() -> driver.step.playerDead(), 10, "native zero-ring damage becomes death");
    }

    private static AbstractPlayableSprite player() {
        return (AbstractPlayableSprite) GameServices.camera().getFocusedSprite();
    }

    private void tick() throws Exception {
        int previousFrame = handoff == null ? -1 : GameServices.level().getFrameCounter();
        if (!loop.ownsGameplayFadeLifecycle()) loop.resolveFadeManager().update();
        loop.step();
        if (handoff != null) handoff.observe(previousFrame);
        checkDissolve();
    }

    private final class Handoff {
        private final int source;
        private final String route;
        private final int elapsed;
        private final int runwayLeft;
        private final RunwayBackgroundProbe background = new RunwayBackgroundProbe();
        private boolean started;
        private int fadeStart = -1;
        private boolean previewComplete;
        private RgbaImage lastPreview;
        private RgbaImage lastGameplay;
        private int lastTerrainPixel;

        private Handoff(int source, String route, int elapsed, int runwayLeft) {
            this.source = source;
            this.route = route;
            this.elapsed = elapsed;
            this.runwayLeft = runwayLeft;
        }

        private void observe(int previousFrame) throws Exception {
            var level = GameServices.level();
            if (level.getCurrentZone() != source || !LevelFrameRuntimeAccess.excludesRunwayPlacement(level, runwayLeft)) {
                return;
            }
            assertEquals(elapsed, loop.hostedRuns.hudTimeFrames(), route + " runway and rest-card clock");
            if (!started) {
                // This overload submits on runway entry. Keep the unpaced script
                // from racing the worker while leaving readiness to the next live step.
                PreparedLevelWorkerTestSync.awaitSubmittedWork();
                started = true;
                if (integrationCaptureDirectory != null) background.register();
            }
            if (fadeStart < 0 && background.hasPreview()) fadeStart = previousFrame;
            previewComplete = background.previewComplete();
            if (driver.handle.encounterReady()) {
                assertTrue(previewComplete, route + " readiness includes the background crossfade");
            }
            if (integrationCaptureDirectory != null) {
                lastGameplay = drawGameplay();
                if (previewComplete) lastPreview = background.last();
                if (fadeStart >= 0 && level.getFrameCounter() - fadeStart == DISSOLVE_MIDPOINT) {
                    saveIntegrationCapture(route + "-crossfade-midpoint", lastGameplay);
                }
                if (previewComplete && !driver.restStopVisible() && driver.handle.encounterReady()) {
                    lastTerrainPixel = drawGameplay(DISSOLVE_TERRAIN).argb(160, 120);
                }
            }
        }
    }

    private void checkDissolve() throws Exception {
        if (dissolve == null) {
            return;
        }
        var level = GameServices.level();
        assertEquals(dissolve.zone(), level.getCurrentZone(), dissolve.route() + " dissolve zone");
        assertEquals(dissolve.act(), level.getCurrentAct(), dissolve.route() + " dissolve act");
        int age = level.getFrameCounter() - dissolve.installFrame();
        assertTrue(age >= 0, dissolve.route() + " dissolve frame counter must stay in the destination");
        if (age < nextDissolveCheckpoint) {
            return;
        }
        String label = dissolve.route() + " dissolve frame " + nextDissolveCheckpoint;
        assertEquals(nextDissolveCheckpoint, age, label + " is sampled on time");
        assertFalse(player().getDead(), label + " player is alive");
        assertFalse(loop.resolveFadeManager().isActive(), label + " is in the live scene");
        assertSupplies(dissolve.rings(), dissolve.shield(), label);
        if (captureDirectory != null) assertDissolvePlayer(dissolve, label);
        if (age == DISSOLVE_MIDPOINT) {
            assertBodyVisible(label);
            if (captureDirectory != null) {
                var picture = drawGameplay();
                String name = dissolve.route() + "-dissolve-midpoint";
                ScreenshotCapture.savePNG(picture, captureDirectory.resolve(name + ".png"));
                saveIntegrationCapture(name, picture);
            }
            nextDissolveCheckpoint = DISSOLVE_END;
        } else {
            dissolve = null;
        }
    }

    private void assertDissolvePlayer(Dissolve current, String label) {
        var playerOnly = new LevelManager.LevelRenderOptions(true, false, true, false, true, true, true);
        current.background().assertOpaquePlayer(player(), drawGameplay(playerOnly), label);
    }

    private record Dissolve(int zone, int act, int installFrame, String route, int rings, ShieldType shield,
                            RunwayBackgroundProbe background) { }

    private void advanceUntil(BooleanSupplier done, int limit, String phase) throws Exception {
        for (int i = 0; i < limit && !done.getAsBoolean(); i++) tick();
        assertTrue(done.getAsBoolean(), () -> phase + " after " + limit + " frames"
                + (driver.step == null ? "" : ", last step " + driver.step)
                + (GameServices.cameraOrNull() == null ? "" : ", camera %04X/%04X".formatted(
                        (int) GameServices.camera().getX(), (int) GameServices.camera().getY())));
    }
}
