package com.openggf;

import com.openggf.camera.Camera;
import com.openggf.control.InputActionMasks;
import com.openggf.debug.playback.Bk2FrameInput;
import com.openggf.game.GameServices;
import com.openggf.game.PlayableEntity;
import com.openggf.game.PowerUpObject;
import com.openggf.game.ShieldType;
import com.openggf.game.session.GameplayModeContext;
import com.openggf.game.session.GameplayRunPolicy;
import com.openggf.game.session.LevelEntryProvenance;
import com.openggf.game.session.SessionManager;
import com.openggf.game.sonic2.Sonic2LevelEventManager;
import com.openggf.game.sonic2.audio.Sonic2Music;
import com.openggf.game.sonic2.objects.bosses.Sonic2ARZBossInstance;
import com.openggf.game.sonic2.objects.bosses.Sonic2CNZBossInstance;
import com.openggf.game.sonic2.objects.bosses.Sonic2CPZBossInstance;
import com.openggf.game.sonic2.objects.bosses.Sonic2EHZBossInstance;
import com.openggf.graphics.GLCommand;
import com.openggf.graphics.RgbaImage;
import com.openggf.graphics.ScreenshotCapture;
import com.openggf.level.LevelFrameRuntimeAccess;
import com.openggf.level.LevelManager;
import com.openggf.level.PreparedLevelWorkerTestSync;
import com.openggf.level.RunwayBackgroundProbe;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.boss.AbstractBossInstance;
import com.openggf.mods.run.RunArea;
import com.openggf.mods.run.RunEndReason;
import com.openggf.mods.run.RunHandle;
import com.openggf.mods.run.RunHost;
import com.openggf.mods.run.RunLevelStart;
import com.openggf.mods.run.RunSpec;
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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.opentest4j.AssertionFailedError;

import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.*;

@RequiresRom(SonicGame.SONIC_2)
class TestS2BossRushRunwayAdvance {
    private static final int ACT_2 = 1;
    private static final int CPZ = 1;
    private static final int EHZ_X = 0x29B0;
    private static final int EHZ_Y = 0x0430;
    private static final int STRIP_LEFT = 0x2900;
    private static final int STRIP_RIGHT = 0x2C00;
    private static final int WRAP_CAMERA_X = 0x29A0;
    private static final int PERIOD = 0x80;
    private static final int CPZ_X = 0x2AA8;
    private static final int CPZ_Y = 0x04EC;
    private static final int CPZ_LOCK = 0x2A20;
    private static final int SPEED = 0x0600;
    private static final int FRACTION = 0x9A00;
    private static final int CARRIED_RINGS = 17;

    @Test
    void staysGroundedAcrossWrapsAndAdvancesTheSameRunIntoTheNativeCpzBoss() throws Exception {
        var fence = new RunArea(EHZ_X, EHZ_Y, 0x28F0, 0x2940, 0x388, 0x390);
        RunSpec spec = new RunSpec("s2", 0, ACT_2, "sonic", GameplayRunPolicy.isolatedAct(), fence);
        List<Entry> levelStarts = new ArrayList<>();
        RunHost host = new RunHost() {
            @Override public void onLevelReady(RunLevelStart start) {
                var player = GameServices.sprites().getMainPlayable();
                levelStarts.add(new Entry(player.getCentreX(), player.getCentreY()));
            }

            @Override public void onRunEnded(RunEndReason reason) {
                fail("The run ended during encounter advance: " + reason);
            }
        };
        if (PresentationOffscreenTestContext.requested()) {
            runWithCapture(spec, host, levelStarts);
            return;
        }
        var fixture = HeadlessTestFixture.builder().withZoneAndAct(0, ACT_2)
                .withEntryProvenance(LevelEntryProvenance.POSITIONED_ENTRY)
                .startPosition((short) EHZ_X, (short) EHZ_Y).startPositionIsCentre().build();
        beginPolicy(spec);
        var controller = new HostedRunController(GameServices.configuration());
        RunHandle handle = controller.begin(spec, host);
        controller.onLevelReady(false);
        var input = new com.openggf.control.InputHandler();
        runRoute(handle, fixture.sprite(), right -> {
            assertTrue(controller.admitStep(input));
            fixture.stepFrame(false, false, false, right, false);
        }, name -> null, levelStarts, false);
    }

    @Test
    void crossfadesTheBackgroundBeforeTheLiveEncounterIsInstalled() throws Exception {
        runBackgroundRoute(false);
    }

    @Test
    void leavingDuringTheFadeRetiresThePreviewTexture() throws Exception {
        runBackgroundRoute(true);
    }

    // BossRushEncounter.sonic2() at a89c978a79. The mod derives the strip
    // bounds and wrap point from the native escape camera and a 128 px block.
    record BossEntry(String name, int zone, int act, int x, int y, int music,
                     int arenaMin, int arenaMax, int runwaySource) {
        RunHandle.Encounter encounter() { return new RunHandle.Encounter(zone, act, x, y, music); }

        RunHandle.Runway runway() {
            int left = arenaMin & -PERIOD;
            int wrap = arenaMax + 2 * PERIOD;
            int right = (wrap + 800 + PERIOD - 1) & -PERIOD;
            return new RunHandle.Runway(runwaySource, 16, left, right, wrap);
        }
    }

    record BossHandoff(BossEntry source, BossEntry target) {
        @Override public String toString() { return source.name() + "-" + target.name(); }
    }

    private static List<BossHandoff> bossHandoffs() {
        var entries = List.of(
                new BossEntry("EHZ", 0, 1, 0x2980, 0x042C, 0x81, 0x28F0, 0x2940, 0x2900),
                new BossEntry("CPZ", 1, 1, 0x2AA8, 0x04EC, 0x8C, 0x2A20, 0x2A20, 0x2AD0),
                new BossEntry("ARZ", 2, 1, 0x2898, 0x0463, 0x86, 0x2A40, 0x2A40, 0x2AC0),
                new BossEntry("CNZ", 3, 1, 0x2918, 0x06EC, 0x83, 0x2860, 0x28E0, 0x2970),
                new BossEntry("HTZ", 4, 1, 0x2EC0, 0x0510, 0x94, 0x2EE0, 0x2F5E, 0x3090),
                new BossEntry("MCZ", 5, 1, 0x2178, 0x066C, 0x84, 0x20F0, 0x20F0, 0x21C0),
                new BossEntry("OOZ", 6, 1, 0x28C0, 0x024C, 0x8F, 0x2880, 0x28C0, 0x2980),
                new BossEntry("MTZ", 7, 2, 0x2B08, 0x04AC, 0x82, 0, 0, 0));
        return java.util.stream.IntStream.range(1, entries.size())
                .mapToObj(i -> new BossHandoff(entries.get(i - 1), entries.get(i))).toList();
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("bossHandoffs")
    void installsTheDisplayedRunwayAndDestinationBackground(BossHandoff handoff) throws Exception {
        org.junit.jupiter.api.Assumptions.assumeTrue(PresentationOffscreenTestContext.requested(),
                "The rendered runway route requires the configured surfaceless backend");
        var source = handoff.source();
        var encounter = handoff.target().encounter();
        var spec = new RunSpec("s2", source.zone(), source.act(), "sonic", GameplayRunPolicy.isolatedAct(), null);
        var settings = new GameplayCaptureSession.Settings(320, "sonic", "", "off", null, source.x(), source.y());
        try (var session = new GameplayCaptureSession(settings)) {
            session.boot(RomTestUtils.ensureSonic2RomAvailable().toPath(), source.zone(), source.act(), settings);
            beginPolicy(spec);
            var handle = session.loop().beginHostedRun(spec, new RunHost() { }, reason -> { });
            session.loop().announceHostedRunLevelReady(false);
            var level = GameServices.level();
            var camera = GameServices.camera();
            var player = session.player();
            var runway = source.runway();
            // Begin at the departure strip, after the stock arena has opened.
            camera.setX((short) (runway.wrapCameraX() - 64));
            NativePositionOps.writeXPosResetSubpixel(player, camera.getX() + camera.getWidth() / 2);
            // The Hill Top exit bank stands at 0x504, above the fight.
            if (source.name().equals("HTZ")) NativePositionOps.writeYPosResetSubpixel(player, 0x4F0);
            handle.startRunway(runway);
            handle.setPlayerLoadout(CARRIED_RINGS, ShieldType.BASIC);
            player.setGSpeed((short) SPEED);
            player.setXSpeed((short) SPEED);
            Runnable step = () -> session.step(new Bk2FrameInput(level.getFrameCounter(),
                    AbstractPlayableSprite.INPUT_RIGHT, 0, false, ""));
            var probe = new RunwayBackgroundProbe();
            probe.register();
            assertTrue(handle.prepareEncounter(encounter));
            PreparedLevelWorkerTestSync.awaitSubmittedWork();
            // The background waits for the ground the run started on to scroll away.
            for (int frame = 0; frame < 120 && !handle.encounterReady(); frame++) step.run();
            assertTrue(handle.encounterReady(), "destination completed its preview");
            assertTrue(probe.hasPreview());
            var liveState = probe.liveState();
            var outgoingTerrain = probe.drawDissolveTerrain();
            assertEquals(liveState, probe.liveState(), "preview drawing leaves live patterns, palette and scroll intact");
            var preview = probe.last();
            assertTrue(handle.advanceEncounter(encounter));
            step.run();
            assertEquals(encounter.zone(), level.getCurrentZone());
            assertEquals(encounter.act(), level.getCurrentAct());
            assertEquals(encounter.centreX(), player.getCentreX());
            assertEquals(encounter.centreY(), player.getCentreY());
            assertEquals(encounter.centreX() - camera.getWidth() / 2, camera.getX());
            probe.register();
            var firstTerrain = probe.drawDissolveTerrain();
            var live = probe.last();
            probe.captureInstallDifference(handoff.toString(), preview, live);
            assertSameRgb(preview, live, handoff + " installs the final preview background without a pop");
            assertSameRgb(outgoingTerrain, firstTerrain, handoff + " starts the dissolve at the last runway frame");
        }
    }

    @ParameterizedTest(name = "retire lowering ARZ pillars: {0}")
    @ValueSource(booleans = {false, true})
    void installsAllBossRunwaysInOneLiveChain(boolean retireLoweringPillars) throws Exception {
        org.junit.jupiter.api.Assumptions.assumeTrue(PresentationOffscreenTestContext.requested(),
                "The rendered runway chain requires the configured surfaceless backend");
        var handoffs = bossHandoffs();
        var first = handoffs.getFirst().source();
        var spec = new RunSpec("s2", first.zone(), first.act(), "sonic", GameplayRunPolicy.isolatedAct(), null);
        var settings = new GameplayCaptureSession.Settings(320, "sonic", "", "off", null, first.x(), first.y());
        try (var session = new GameplayCaptureSession(settings)) {
            session.boot(RomTestUtils.ensureSonic2RomAvailable().toPath(), first.zone(), first.act(), settings);
            beginPolicy(spec);
            var handle = session.loop().beginHostedRun(spec, new RunHost() { }, reason -> { });
            session.loop().announceHostedRunLevelReady(false);
            handle.setPlayerLoadout(CARRIED_RINGS, ShieldType.BASIC);
            var chain = new LiveBossChain(session, handle);
            for (var handoff : handoffs) chain.advance(handoff, retireLoweringPillars);
        }
    }

    /** Drives the native approach and escape inputs in the same world on both sides of every install. */
    private static final class LiveBossChain {
        private static final int RIGHT = AbstractPlayableSprite.INPUT_RIGHT;
        private static final int LEFT = AbstractPlayableSprite.INPUT_LEFT;
        private final GameplayCaptureSession session;
        private final RunHandle handle;
        private final RunwayBackgroundProbe probe = new RunwayBackgroundProbe();
        private final Camera camera = GameServices.camera();
        private final LevelManager level = GameServices.level();
        private final GameplayModeContext mode = SessionManager.getCurrentGameplayMode();
        private final AbstractPlayableSprite player;

        private LiveBossChain(GameplayCaptureSession session, RunHandle handle) {
            this.session = session;
            this.handle = handle;
            player = session.player();
            probe.register();
        }

        private void advance(BossHandoff handoff, boolean retireLoweringPillars) throws Exception {
            var source = handoff.source();
            var target = handoff.target().encounter();
            assertEquals(source.zone(), level.getCurrentZone());
            int installs = level.preparedLevelInstallCount();
            approach(source);
            defeat(source);
            // Exercise a hosted departure while the native ARZ pillars are still
            // lowering. Their deletion normally clears the shared shake flag.
            boolean retireShakingPillars = retireLoweringPillars && source.name().equals("ARZ");
            if (retireShakingPillars) {
                until(() -> GameServices.gameState().isScreenShakeActive(), 2, 0, false, "ARZ lowering rumble");
            } else {
                until(() -> camera.getMaxX() > source.arenaMax(), 850, 0, false, source.name() + " escape");
            }
            player.setInvulnerableFrames(0);
            if (source.name().equals("HTZ")) step(0, false);
            int departureX = source.name().equals("HTZ") ? 0x3090 : 0;
            boolean jumpToBank = source.name().equals("HTZ");
            if (jumpToBank) {
                until(() -> !player.getAir() && player.getCentreX() >= 0x2FEC, 160, RIGHT, false, "HTZ escape ledge");
            }
            if (!retireShakingPillars) {
                until(() -> player.getCentreX() >= departureX && (camera.getX() > source.arenaMax()
                                || player.getCentreX() > source.arenaMax() + 0x128),
                        200, RIGHT, jumpToBank, source.name() + " runway trigger");
            }
            int distanceToClear = source.arenaMax() + camera.getWidth() - camera.getX();
            var runway = source.runway();
            handle.startRunway(runway);
            assertTrue(handle.prepareEncounter(target));
            PreparedLevelWorkerTestSync.awaitSubmittedWork();
            runToHandoff(source, runway, distanceToClear, jumpToBank);
            var outgoing = probe.drawDissolveTerrain();
            var preview = probe.last();
            if (retireShakingPillars) {
                assertTrue(GameServices.gameState().isScreenShakeActive(),
                        "native pillar shake is still active at the install boundary");
            }
            assertTrue(handle.advanceEncounter(target));
            step(RIGHT, false);
            assertEquals(target.zone(), level.getCurrentZone());
            assertEquals(target.act(), level.getCurrentAct());
            assertEquals(installs + 1, level.preparedLevelInstallCount());
            assertSame(mode, SessionManager.getCurrentGameplayMode());
            assertTrue(handle.isActive());
            assertEquals(target.centreX(), player.getCentreX());
            assertEquals(target.centreY(), player.getCentreY());
            probe.register();
            var incoming = probe.drawDissolveTerrain();
            var live = probe.last();
            probe.captureInstallDifference("chain-" + handoff, preview, live);
            assertSameRgb(preview, live, handoff + " chain background at install");
            assertSameRgb(outgoing, incoming, handoff + " chain terrain at dissolve frame 0");
            assertFalse(GameServices.gameState().isScreenShakeActive(), handoff + " starts with a cleared shake flag");
        }

        private void approach(BossEntry source) {
            player.setInvulnerableFrames(2_000);
            step(0, false);
            int ledge = switch (source.name()) {
                case "HTZ" -> 0x2EF0;
                case "OOZ" -> 0x28EE;
                default -> -1;
            };
            if (ledge >= 0) until(() -> player.getCentreX() >= ledge, 140, RIGHT, false, source.name() + " approach ledge");
            until(() -> camera.getMinX() == source.arenaMin() && camera.getMaxX() == source.arenaMax(),
                    260, RIGHT, ledge >= 0, source.name() + " arena lock");
            if (source.name().equals("HTZ") || source.name().equals("CPZ")) {
                until(() -> player.getXSpeed() <= 0, 75, LEFT, ledge >= 0, source.name() + " approach brake");
            } else if (ledge >= 0) {
                for (int i = 0; i < 26; i++) step(RIGHT, true);
            }
            for (int i = 0; i < 4; i++) step(0, false);
        }

        private void defeat(BossEntry source) {
            until(() -> attackableBoss() != null, 700, 0, false, source.name() + " native boss");
            var boss = attackableBoss();
            if (boss instanceof Sonic2CNZBossInstance && boss.getState().invulnerabilityTimer != 0) {
                int health = boss.getState().hitCount;
                hit(boss, false);
                until(() -> boss.getState().hitCount == health - 1 && boss.getState().invulnerabilityTimer == 0,
                        150, 0, false, "CNZ first-hit recovery");
            }
            assertFalse(GameServices.gameState().isBossDefeatConfirmedThisStep());
            hit(boss, true);
            until(() -> GameServices.gameState().isBossDefeatConfirmedThisStep(), 12, 0, false,
                    source.name() + " native defeat confirmation");
        }

        private AbstractBossInstance attackableBoss() {
            return level.getObjectManager().getActiveObjects().stream()
                    .filter(AbstractBossInstance.class::isInstance).map(AbstractBossInstance.class::cast)
                    .filter(boss -> boss.getCollisionFlags() != 0 && !boss.getState().defeated && boss.getState().hitCount > 0)
                    .filter(boss -> boss instanceof Sonic2CNZBossInstance
                            || (boss instanceof Sonic2ARZBossInstance ? boss.getState().routine == 2
                            : (boss.getCollisionFlags() & 0xC0) == 0xC0))
                    .findFirst().orElse(null);
        }

        private void hit(AbstractBossInstance boss, boolean finalHit) {
            level.getObjectManager().addDynamicObject(new AbstractObjectInstance(
                    new ObjectSpawn(player.getCentreX(), player.getCentreY(), 0, 0, 0, false, 0), "Boss hit") {
                @Override public void appendRenderCommands(List<GLCommand> commands) { }
                @Override public void update(int frameCounter, PlayableEntity actor) {
                    if (finalHit) boss.collapseToFinalHit();
                    boss.onPlayerAttack(actor, null);
                    setDestroyed(true);
                }
            });
        }

        private void runToHandoff(BossEntry source, RunHandle.Runway runway, int distanceToClear, boolean jumping) {
            int jumpLead = switch (source.name()) {
                case "EHZ", "CPZ", "ARZ" -> 0x40;
                case "CNZ" -> 0xA0;
                case "MCZ" -> 0x30;
                default -> 0;
            };
            int start = camera.getX();
            int wraps = 0;
            for (int i = 0; i < 200; i++) {
                int before = camera.getX();
                if (wraps == 0 && jumpLead > 0 && before >= runway.wrapCameraX() - jumpLead) jumping = true;
                step(RIGHT, jumping);
                session.renderFrame();
                if (camera.getX() < before) {
                    wraps++;
                    jumping = false;
                }
                if (wraps > 0 && camera.getX() + wraps * PERIOD - start >= distanceToClear && handle.encounterReady()) {
                    assertTrue(probe.hasPreview());
                    return;
                }
            }
            fail(source.name() + " runway did not wrap and complete its preview");
        }

        private void until(BooleanSupplier done, int frames, int direction, boolean jump, String checkpoint) {
            for (int i = 0; i < frames && !done.getAsBoolean(); i++) step(direction, jump);
            assertTrue(done.getAsBoolean(), () -> checkpoint + " at camera " + camera.getX() + "," + camera.getY()
                    + " player " + player.getCentreX() + "," + player.getCentreY());
        }

        private void step(int direction, boolean jump) {
            session.step(new Bk2FrameInput(level.getFrameCounter(), direction,
                    jump ? InputActionMasks.ACTION_B : 0, false, ""));
            assertFalse(player.getDead(), () -> "alive in " + level.getCurrentZone() + " at " + player.getCentreX());
        }
    }

    private static void runBackgroundRoute(boolean leave) throws Exception {
        org.junit.jupiter.api.Assumptions.assumeTrue(PresentationOffscreenTestContext.requested(),
                "The rendered runway route requires the configured surfaceless backend");
        var fence = new RunArea(EHZ_X, EHZ_Y, 0x28F0, 0x2940, 0x388, 0x390);
        var spec = new RunSpec("s2", 0, ACT_2, "sonic", GameplayRunPolicy.isolatedAct(), fence);
        var settings = new GameplayCaptureSession.Settings(320, "sonic", "", "off", null, EHZ_X, EHZ_Y);
        try (var session = new GameplayCaptureSession(settings)) {
            session.boot(RomTestUtils.ensureSonic2RomAvailable().toPath(), 0, ACT_2, settings);
            beginPolicy(spec);
            var holdStep = new AtomicBoolean();
            RunHandle handle = session.loop().beginHostedRun(spec, new RunHost() {
                @Override public boolean admitStep(com.openggf.mods.run.RunInput input) {
                    return !holdStep.get();
                }
            }, reason -> { });
            session.loop().announceHostedRunLevelReady(false);
            var level = GameServices.level();
            var player = session.player();
            Consumer<Boolean> step = right -> session.step(new Bk2FrameInput(level.getFrameCounter(),
                    right ? AbstractPlayableSprite.INPUT_RIGHT : 0, 0, false, ""));
            defeatEhzBoss(player, step);
            int floorDelta = flatTileAdjustment(player);
            handle.startRunway(new RunHandle.Runway(STRIP_LEFT, 16, STRIP_LEFT, STRIP_RIGHT, WRAP_CAMERA_X));
            NativePositionOps.addYPosPreserveSubpixel(player, floorDelta);
            // The boss setup grants a long hurt timer. End that setup before
            // photographing the runway so native Sonic_Display doesn't blink.
            player.setInvulnerableFrames(0);
            handle.setPlayerLoadout(CARRIED_RINGS, null);
            player.setGSpeed((short) SPEED);
            player.setXSpeed((short) SPEED);
            var probe = new RunwayBackgroundProbe();
            probe.register();
            var encounter = new RunHandle.Encounter(CPZ, ACT_2, CPZ_X, CPZ_Y, Sonic2Music.CHEMICAL_PLANT.id);
            var output = TestSessionOutputPaths.diagnostics("boss-rush-background-crossfade");
            Files.createDirectories(output);
            try (var worker = PreparedLevelWorkerTestSync.holdWorker()) {
                assertTrue(handle.prepareEncounter(encounter));
                for (int frame = 0; frame < 120 && !LevelFrameRuntimeAccess.runwayOwnsPicture(level); frame++) {
                    step.accept(true);
                }
                assertTrue(LevelFrameRuntimeAccess.runwayOwnsPicture(level), "the arena has scrolled away");
                assertFalse(handle.encounterReady());
                assertFalse(probe.hasPreview());
                session.renderFrame();
                assertSameRgb(probe.outgoing(), probe.last(), "held worker leaves pure EHZ");
            }
            PreparedLevelWorkerTestSync.awaitSubmittedWork();
            assertFalse(handle.encounterReady());
            // Sample the ready build while holding the level clock so the actual
            // preview path renders its zero-opacity frame as well.
            int fadeStart = level.getFrameCounter();
            holdStep.set(true);
            step.accept(true);
            holdStep.set(false);
            assertEquals(fadeStart, level.getFrameCounter());
            assertTrue(probe.hasPreview());
            if (!leave) {
                var before = session.render();
                assertPlayerAndHud(probe, handle, player, before, "preview 0");
                ScreenshotCapture.savePNG(before, output.resolve("runway-before.png"));
            }

            for (int frame = 1; frame <= (leave ? 11 : 22); frame++) {
                step.accept(true);
                assertTrue(probe.hasPreview(), "ready worker starts before install");
                assertFalse(handle.encounterReady(), "mid-step readiness is held");
                var state = probe.liveState();
                var image = session.render();
                assertEquals(state, probe.liveState(), "drawing cannot change live pattern, palette or scroll state");
                var mixed = probe.last();
                var outgoing = probe.outgoing();
                var incoming = probe.incoming();
                assertCrossfade(outgoing, incoming, mixed, frame);
                if (frame == 1 && !leave) {
                    var damaged = mixed.copy();
                    damaged.setArgb(0, 0, mixed.argb(0, 0) ^ 4); // Change one channel of one pixel.
                    assertThrows(AssertionFailedError.class, () -> assertCrossfade(outgoing, incoming, damaged, 1));
                }
                if (frame == 11) {
                    assertFalse(handle.advanceEncounter(encounter), "advance requires a completed crossfade");
                    assertThrows(AssertionFailedError.class, () -> assertCrossfade(outgoing, incoming, outgoing, 11));
                    if (!leave) {
                        var reference = assertPlayerAndHud(probe, handle, player, image, "preview 11");
                        var failure = assertThrows(AssertionFailedError.class,
                                () -> reference.assertPlayer(reference.withoutPlayerOrHud(), "preview 11 without Sonic"));
                        assertTrue(failure.getMessage().contains("single opaque Sonic"), failure::getMessage);
                        ScreenshotCapture.savePNG(image, output.resolve("runway-midpoint.png"));
                    }
                }
                if (!leave && frame == 22) {
                    assertPlayerAndHud(probe, handle, player, image, "preview 22");
                    ScreenshotCapture.savePNG(image, output.resolve("runway-complete.png"));
                }
            }

            int texture = probe.previewTexture();
            assertTrue(org.lwjgl.opengl.GL11.glIsTexture(texture));
            if (leave) {
                handle.leave();
                step.accept(false);
                assertFalse(handle.isActive());
                assertFalse(probe.hasPreview());
                assertFalse(org.lwjgl.opengl.GL11.glIsTexture(texture));
                session.render();
                assertSameRgb(probe.outgoing(), probe.last(), "leave restores the live EHZ background");
                return;
            }

            // Match the Boss Rush integration route's airborne handoff. The hop
            // exposes incoming foreground pixels below a gap in the old plane.
            for (int frame = 0; frame < 12; frame++) {
                session.step(new Bk2FrameInput(level.getFrameCounter(), AbstractPlayableSprite.INPUT_RIGHT,
                        InputActionMasks.ACTION_B, false, ""));
            }
            assertTrue(player.getAir(), "install follows the runway hop");
            assertTrue(handle.encounterReady());
            var lastRunwayTerrain = probe.drawDissolveTerrain();
            var complete = probe.last();
            ScreenshotCapture.savePNG(lastRunwayTerrain, output.resolve("last-runway-terrain.png"));
            assertTrue(handle.advanceEncounter(encounter));
            step.accept(true);
            assertEquals(CPZ, level.getCurrentZone());
            assertFalse(probe.hasPreview());
            assertFalse(org.lwjgl.opengl.GL11.glIsTexture(texture));
            probe.register();
            var frameZeroTerrain = probe.drawDissolveTerrain();
            ScreenshotCapture.savePNG(frameZeroTerrain, output.resolve("install-frame-0.png"));
            assertSameRgb(lastRunwayTerrain, frameZeroTerrain, "frame 0 matches the entire last runway terrain");
            var install = session.render();
            assertSameRgb(complete, probe.last(), "first live CPZ background matches the final preview");
            assertPlayerAndHud(probe, handle, player, install, "install");
            ScreenshotCapture.savePNG(install, output.resolve("install.png"));
            for (int frame = 1; frame <= 22; frame++) {
                step.accept(true);
                if (frame == 11) ScreenshotCapture.savePNG(session.render(), output.resolve("install-plus-11.png"));
            }
            var frame22Terrain = probe.drawDissolveTerrain();
            var liveDestination = session.render(false);
            assertFalse(java.util.Arrays.equals(lastRunwayTerrain.pixels(), liveDestination.pixels()),
                    "the destination has different terrain pixels");
            assertSameRgb(liveDestination, frame22Terrain, "frame 22 matches the live destination");
            ScreenshotCapture.savePNG(frame22Terrain, output.resolve("install-frame-22.png"));
        }
    }

    private static RunwayBackgroundProbe.PlayerHudReference assertPlayerAndHud(
            RunwayBackgroundProbe probe, RunHandle handle, AbstractPlayableSprite player, RgbaImage image, String frame) {
        assertEquals(0, player.getInvulnerableFrames(), frame + " should not be blinking");
        assertFalse(player.isHurt() || player.getDead(), frame + " should show the running player");
        assertEquals(CARRIED_RINGS, handle.playerRings(), frame + " carries the runway ring count");
        var reference = probe.drawPlayerHudReference(player, CARRIED_RINGS);
        reference.assertPlayer(image, frame);
        reference.assertHud(image, frame);
        return reference;
    }

    private static void assertSameRgb(RgbaImage expected, RgbaImage actual, String label) {
        int differences = 0;
        int firstMismatch = -1;
        for (int i = 0; i < expected.pixels().length; i++) {
            if (((expected.pixels()[i] ^ actual.pixels()[i]) & 0xffffff) != 0) {
                if (firstMismatch < 0) firstMismatch = i;
                differences++;
            }
        }
        if (firstMismatch >= 0) {
            int x = firstMismatch % expected.width();
            int y = firstMismatch / expected.width();
            assertEquals(0, differences, "%s (first at %d,%d: expected #%06X, got #%06X)".formatted(
                    label, x, y, expected.argb(x, y) & 0xffffff, actual.argb(x, y) & 0xffffff));
        }
    }

    private static void assertCrossfade(RgbaImage outgoing, RgbaImage incoming, RgbaImage mixed, int frame) {
        int separated = 0;
        int mismatches = 0;
        int fixedPointMismatches = 0;
        // The measured contribution travels monotonically from 0 to 1, against
        // each frame's two endpoints (both native cameras keep moving).
        float opacity = frame / 22f;
        int alpha = Math.round(255 * opacity);
        for (int i = 0; i < mixed.pixels().length; i++) {
            for (int shift = 0; shift <= 16; shift += 8) {
                int a = (outgoing.pixels()[i] >>> shift) & 255;
                int b = (incoming.pixels()[i] >>> shift) & 255;
                int c = (mixed.pixels()[i] >>> shift) & 255;
                if (Math.abs(a - b) > 6) separated++;
                if (Math.abs(c - (a * (1 - opacity) + b * opacity)) > 1.01) mismatches++;
                // RGBA8 blending on Mesa can round alpha and each product before addition.
                // Require that calculation to explain the whole frame, including unchanged channels.
                int fixedPoint = (a * (255 - alpha) + 127) / 255 + (b * alpha + 127) / 255;
                if (c != fixedPoint) fixedPointMismatches++;
            }
        }
        assertTrue(separated > 500, "comparison includes visibly distinct backgrounds, frame " + frame);
        if (frame == 22) assertSameRgb(incoming, mixed, "full opacity");
        assertTrue(mismatches == 0 || fixedPointMismatches == 0,
                "Frame " + frame + " has " + mismatches + " linear and " + fixedPointMismatches
                        + " fixed-point channel mismatches");
    }

    private static void runWithCapture(RunSpec spec, RunHost host, List<Entry> levelStarts) throws Exception {
        var settings = new GameplayCaptureSession.Settings(320, "sonic", "", "off", null, EHZ_X, EHZ_Y);
        try (var session = new GameplayCaptureSession(settings)) {
            session.boot(RomTestUtils.ensureSonic2RomAvailable().toPath(), 0, ACT_2, settings);
            GameLoop loop = session.loop();
            beginPolicy(spec);
            RunHandle handle = loop.beginHostedRun(spec, host, reason -> fail("Returned to host: " + reason));
            loop.announceHostedRunLevelReady(false);
            var output = TestSessionOutputPaths.diagnostics("boss-rush-runway-advance");
            Files.createDirectories(output);
            runRoute(handle, session.player(), right -> session.step(new Bk2FrameInput(
                            GameServices.level().getFrameCounter(),
                            right ? AbstractPlayableSprite.INPUT_RIGHT : 0, 0, false, "")),
                    name -> {
                        RgbaImage image = session.render(!name.equals("outgoing-tiles"));
                        ScreenshotCapture.savePNG(image, output.resolve(name + ".png"));
                        return image;
                    }, levelStarts, true);
        }
    }

    private static void beginPolicy(RunSpec spec) {
        SessionManager.getCurrentGameplayMode().beginGameplayRun(spec.policy(), spec.zone(), spec.act());
    }

    private static void runRoute(RunHandle handle, AbstractPlayableSprite player, Consumer<Boolean> step,
                                 Capture capture, List<Entry> levelStarts, boolean productionLoop)
            throws IOException, InterruptedException {
        var level = GameServices.level();
        Camera camera = GameServices.camera();
        defeatEhzBoss(player, step);
        int oldPrepared = level.preparedLevelInstallCount();
        var encounter = new RunHandle.Encounter(CPZ, ACT_2, CPZ_X, CPZ_Y, Sonic2Music.CHEMICAL_PLANT.id);
        var ehz = level.getCurrentLevel();
        try (var worker = PreparedLevelWorkerTestSync.holdWorker()) {
            assertTrue(handle.prepareEncounter(CPZ, ACT_2));
            assertFalse(handle.encounterReady(), "submission is not readiness");
            assertFalse(handle.advanceEncounter(encounter), "an unfinished build cannot queue an advance");

            int floorDelta = flatTileAdjustment(player);
            camera.setScrollLocked(true);
            handle.startRunway(new RunHandle.Runway(STRIP_LEFT, 16, STRIP_LEFT, STRIP_RIGHT, WRAP_CAMERA_X));
            assertTrue(camera.getFrozen(), "a plain floor runway preserves the host's scroll lock");
            camera.setScrollLocked(false);
            NativePositionOps.addYPosPreserveSubpixel(player, floorDelta);
            player.setInvulnerableFrames(0);
            handle.setPlayerLoadout(CARRIED_RINGS, ShieldType.BASIC);
            player.setGSpeed((short) SPEED);
            player.setXSpeed((short) SPEED);
            player.setSubpixelRaw(FRACTION, player.getYSubpixelRaw());

            int wraps = 0;
            for (int frame = 0; frame < 180; frame++) {
                int oldX = camera.getX();
                int oldBg = bgLine120();
                int screenX = player.getCentreX() - camera.getXCopy();
                step.accept(true);
                assertFalse(player.getAir(), "grounded at runway frame " + frame);
                assertEquals(0, player.getAngle(), "flat runway");
                var stripObjects = level.getObjectManager().getActiveObjects().stream()
                        .filter(object -> !(object instanceof PowerUpObject))
                        .filter(object -> object.getX() >= STRIP_LEFT && object.getX() < STRIP_RIGHT).toList();
                assertTrue(stripObjects.isEmpty(), () -> "Arena objects entered the strip: " + stripObjects);
                if (camera.getX() < oldX) {
                    int continuousX = camera.getX() + (++wraps * PERIOD);
                    assertWrap(player, camera, screenX, continuousX, bgLine120());
                    assertTrue(Math.abs(bgLine120() - oldBg) <= 1, "no parallax jump at wrap " + wraps);
                    if (wraps == 1) {
                        capture.frame("wrap");
                        int staleAtWrap = -((camera.getX() + 15) >> 4);
                        assertThrows(AssertionFailedError.class,
                                () -> assertWrap(player, camera, screenX, continuousX, staleAtWrap));
                    }
                }
            }
            assertTrue(wraps >= 8, "at least eight wraps, observed " + wraps);

            assertFalse(handle.encounterReady(), "the build is still blocked after eight wraps");
            assertThrows(AssertionFailedError.class, () ->
                    assertTrue(handle.encounterReady(), "submission must fail a ready comparison"));
            assertFalse(handle.advanceEncounter(encounter));
            assertSame(ehz, level.getCurrentLevel(), "refused advance cannot synchronously switch the act");
            assertEquals(oldPrepared, level.preparedLevelInstallCount());
        }
        PreparedLevelWorkerTestSync.awaitSubmittedWork();
        assertFalse(handle.encounterReady(), "worker completion does not change the current step's sample");
        assertFalse(handle.advanceEncounter(encounter), "advance uses the same step's sample");
        step.accept(true);
        assertTrue(handle.encounterReady(), "the next step observes the completed preparation");
        assertFalse(handle.advanceEncounter(new RunHandle.Encounter(CPZ, 0, CPZ_X, CPZ_Y, -1)),
                "a ready build for CPZ2 cannot queue CPZ1");

        int sx = player.getCentreX() - camera.getXCopy();
        int sy = player.getCentreY() - camera.getYCopy();
        short oldV = GameServices.parallax().getVscrollFactorBG();
        RgbaImage outgoingTiles = capture.frame("outgoing-tiles");
        capture.frame("outgoing");
        assertTrue(handle.advanceEncounter(encounter), "advance reserves the matching completed build");
        assertTrue(handle.encounterReady(), "an accepted command does not resample mid-step");
        assertFalse(handle.advanceEncounter(encounter), "only one advance may be queued");
        assertEquals(oldPrepared, level.preparedLevelInstallCount(), "the install waits for the frame boundary");
        step.accept(true);

        assertFalse(handle.encounterReady(), "the next encounter has no preparation yet");

        assertTrue(handle.isActive());
        assertEquals(CPZ, level.getCurrentZone());
        assertEquals(ACT_2, level.getCurrentAct());
        assertEquals(oldPrepared + 1, level.preparedLevelInstallCount(), "installed the prepared destination");
        assertEquals(CPZ_X, player.getCentreX());
        assertEquals(CPZ_Y, player.getCentreY());
        assertEquals(sx, player.getCentreX() - camera.getXCopy());
        assertEquals(sy, player.getCentreY() - camera.getYCopy());
        assertEquals(SPEED, player.getGSpeed());
        assertEquals(FRACTION, player.getXSubpixelRaw());
        assertEquals(CARRIED_RINGS, handle.playerRings());
        assertEquals(ShieldType.BASIC, handle.playerShield());
        assertFalse(GameServices.gameState().isBossDefeatedFlag());
        assertEquals(CPZ, SessionManager.getCurrentGameplayMode().getRunZone());
        assertEquals(ACT_2, SessionManager.getCurrentGameplayMode().getRunAct());
        var events = ((Sonic2LevelEventManager) GameServices.module().getLevelEventProvider()).getCpzEventsForTest();
        assertEquals(0, events.getEventRoutine());
        assertTrue(camera.getX() < CPZ_LOCK);

        Scroll install = scroll();
        RgbaImage firstPicture = capture.frame("install");
        capture.frame("dissolve-00");
        if (outgoingTiles != null) {
            // The band between the HUD and Sonic contains only the tile planes.
            for (int y = 60; y < 100; y++) {
                for (int x = 0; x < outgoingTiles.width(); x++) {
                    assertEquals(outgoingTiles.argb(x, y), firstPicture.argb(x, y),
                            "install keeps the outgoing tile colours");
                }
            }
        }
        // Compare the next native scroll at precisely the install camera. The host's
        // normal Camera::updatePosition and its CPZ bounds resume after this row.
        camera.setFrozen(true);
        step.accept(true);
        camera.setFrozen(false);
        Scroll firstStep = scroll();
        assertEquals(firstStep, install, "the destination publishes scroll on the install frame");
        assertThrows(AssertionFailedError.class, () ->
                assertEquals(firstStep, new Scroll(oldV, install.line120()), "outgoing scroll must fail"));

        boolean locked = false;
        for (int frame = 2; frame <= 22; frame++) {
            step.accept(true);
            if (!locked && events.getEventRoutine() >= 4) {
                assertEquals(CPZ_LOCK, camera.getMinX());
                assertEquals(CPZ_LOCK, camera.getMaxX());
                assertEquals(1, GameServices.gameState().getCurrentBossId());
                capture.frame("cpz-arena-lock");
                locked = true;
            }
            if (frame == 11 || frame == 22) capture.frame("dissolve-" + frame);
        }
        assertTrue(locked);
        for (int i = 0; i < 90; i++) step.accept(false);
        assertEquals(6, events.getEventRoutine());
        assertTrue(level.getObjectManager().getActiveObjects().stream().anyMatch(Sonic2CPZBossInstance.class::isInstance));
        if (productionLoop) {
            assertEquals(1, levelStarts.size(), "seamless advance does not restart the hosted act");
            handle.retry();
            step.accept(false);
            assertEquals(CPZ, level.getRequestedZone(), "production retry is routed to CPZ");
            assertEquals(ACT_2, level.getRequestedAct());
            for (int frame = 0; frame < 200 && levelStarts.size() == 1; frame++) step.accept(false);
            assertEquals(2, levelStarts.size(), "retry announces a full load of the encounter");
            assertEquals(new Entry(CPZ_X, CPZ_Y), levelStarts.getLast(), "retry starts at the CPZ arrival");
        }
    }

    private static void assertWrap(AbstractPlayableSprite player, Camera camera, int screenX,
                                   int continuousX, int bg) {
        assertEquals(screenX, player.getCentreX() - camera.getXCopy(), "wrap preserves screen X");
        assertEquals(SPEED, player.getGSpeed(), "wrap preserves speed");
        assertEquals(FRACTION, player.getXSubpixelRaw(), "wrap preserves subpixel position");
        // SwScrl_EHZ: line 120 belongs to the near hill band at 1/16 camera speed.
        assertEquals(-((continuousX + 15) >> 4), bg, "wrap preserves background phase");
    }

    private static int flatTileAdjustment(AbstractPlayableSprite player) {
        var sensor = new GroundSensor(player, Direction.DOWN, (byte) 0, (byte) player.getYRadius(), true);
        int x = STRIP_LEFT - player.getCentreX();
        int distance = sensor.scan((short) x, (short) 0).distance();
        assertTrue(Math.abs(distance) <= 12);
        for (int pixel = 0; pixel < 16; pixel++) {
            var sample = sensor.scan((short) (x + pixel), (short) 0);
            assertNotEquals(0, sample.tileId(), "the source slice has native support");
            assertTrue(sample.angle() == 0 || (sample.angle() & 1) != 0);
            assertEquals(distance, sample.distance());
        }
        return distance;
    }

    private static void defeatEhzBoss(AbstractPlayableSprite player, Consumer<Boolean> step) {
        player.setInvulnerableFrames(600);
        for (int frame = 0; frame < 540; frame++) {
            step.accept(false);
            for (var object : GameServices.level().getObjectManager().getActiveObjects()) {
                if (object instanceof Sonic2EHZBossInstance boss && boss.getCollisionFlags() != 0) {
                    boss.collapseToFinalHit();
                    boss.onPlayerAttack(player, null);
                    assertTrue(boss.defeated());
                    return;
                }
            }
        }
        fail("Native EHZ boss never became vulnerable");
    }

    private static int bgLine120() { return (short) GameServices.parallax().getHScrollForShader()[120]; }

    private static Scroll scroll() {
        return new Scroll(GameServices.parallax().getVscrollFactorBG(), bgLine120());
    }

    private record Scroll(short v, int line120) { }
    private record Entry(int x, int y) { }

    @FunctionalInterface
    private interface Capture {
        RgbaImage frame(String name) throws IOException;
    }
}
