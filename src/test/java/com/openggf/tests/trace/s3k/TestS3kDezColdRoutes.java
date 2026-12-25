package com.openggf.tests.trace.s3k;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.configuration.WidescreenAspect;
import com.openggf.game.GameServices;
import com.openggf.game.session.SessionManager;
import com.openggf.game.sonic3k.constants.Sonic3kZoneIds;
import com.openggf.game.sonic3k.objects.badniks.ChainspikeBadnikInstance;
import com.openggf.level.objects.ExplosionObjectInstance;
import com.openggf.level.objects.NativeSstSlotAccess;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.tests.HeadlessTestFixture;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.trace.TraceCharacterState;
import com.openggf.trace.TraceData;
import com.openggf.trace.TraceExecutionModel;
import com.openggf.trace.TraceExecutionPhase;
import com.openggf.trace.TraceFrame;
import com.openggf.trace.TraceReplayBootstrap;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * #229. Play the original movie from a fresh Death Egg start table. Only the
 * existing lag scheduler selects a loop. The campaign never seeds this level.
 */
@RequiresRom(SonicGame.SONIC_3K)
class TestS3kDezColdRoutes {
    private static final Path RUN = Path.of(
            "src/test/resources/traces/s3k/runs/s3k-sonic-tails-complete-emeralds");

    // loc_7E98C (sonic3k.asm:168864-168878) charges the beam on even V-ints.
    // The clocks have opposite parity at launch, so compare up to the first
    // campaign hit. Changing the cold clock would change the route under test.
    private static final int FIRST_CAMPAIGN_BEAM_HIT = 17_686;

    private final EnumMap<SonicConfiguration, Object> previousSettings = new EnumMap<>(SonicConfiguration.class);

    @BeforeEach
    void configureOriginalTeam() {
        var config = SonicConfigurationService.getInstance();
        for (var key : List.of(SonicConfiguration.MAIN_CHARACTER_CODE,
                SonicConfiguration.SIDEKICK_CHARACTER_CODE, SonicConfiguration.DISPLAY_ASPECT)) {
            previousSettings.put(key, config.hasSessionOverride(key) ? config.getConfigValue(key) : null);
        }
        config.setSessionOverride(SonicConfiguration.MAIN_CHARACTER_CODE, "sonic");
        config.setSessionOverride(SonicConfiguration.SIDEKICK_CHARACTER_CODE, "tails");
        config.setSessionOverride(SonicConfiguration.DISPLAY_ASPECT, WidescreenAspect.NATIVE_4_3.name());
        config.resolveDisplayAspect();
    }

    @AfterEach
    void reset() {
        var config = SonicConfigurationService.getInstance();
        previousSettings.forEach((key, value) -> {
            if (value == null) config.clearSessionOverride(key);
            else config.setSessionOverride(key, value);
        });
        config.resolveDisplayAspect();
        SessionManager.clear();
    }

    @Test
    void originalPadsKeepBothPlayersAndCameraThroughInterruptedObjectPass() throws Exception {
        // This run names its Death Egg segment "ssz".
        var trace = TraceData.load(RUN.resolve("ssz"));
        var meta = trace.metadata();
        assertEquals(Sonic3kZoneIds.ZONE_DEZ, meta.zoneId());
        assertEquals(1, meta.act());
        assertEquals(468_982, meta.bk2FrameOffset());
        assertEquals("s3k-sonic-tails-complete-emeralds.bk2", meta.sourceBk2());
        assertEquals(4, trace.getFrame(FIRST_CAMPAIGN_BEAM_HIT).routine(), "campaign beam contact");

        var fixture = HeadlessTestFixture.builder()
                .withZoneAndAct(Sonic3kZoneIds.ZONE_DEZ, 0)
                .withFreshLevelStartLifecycle()
                .withRecording(RUN.resolve(meta.sourceBk2()).toAbsolutePath())
                .withRecordingStartFrame(meta.bk2FrameOffset())
                .build();
        var camera = fixture.camera();
        assertEquals(320, camera.getWidth());
        var level = GameServices.level();
        var objects = level.getObjectManager();
        int coldVInt = objects.getVblaCounter();
        int movieVInt = trace.getFrame(0).vblankCounter() - 1;
        int remaining = fixture.runner().getRecordingFramesRemaining();
        var beforeScroll = new ArrayList<Position>(1);
        fixture.runner().observeBeforeCameraScroll(() ->
                beforeScroll.add(new Position(camera.getX() & 0xffff, camera.getY() & 0xffff)));

        var timing = TraceExecutionModel.forGame(meta.game());
        var lagRows = new ArrayList<Integer>();
        var splitRows = new ArrayList<Integer>();
        int chainspikeBodySlot = -1;
        List<Integer> chainspikeChildSlots = List.of();
        for (int row = 0; row < FIRST_CAMPAIGN_BEAM_HIT; row++) {
            var raw = trace.getFrame(row);
            TraceFrame previous = row == 0 ? null : trace.getFrame(row - 1);
            String at = " at DEZ row " + row;
            beforeScroll.clear();
            var phase = timing.phaseFor(previous, raw);
            boolean lag = phase == TraceExecutionPhase.VBLANK_ONLY;
            if (lag) lagRows.add(row);
            int input = lag ? fixture.skipFrameFromRecording() : fixture.stepFrameFromRecording();
            assertEquals(raw.input(), input, "pad" + at);
            assertEquals(remaining - row - 1, fixture.runner().getRecordingFramesRemaining(), "cursor" + at);
            assertEquals(raw.gameplayFrameCounter(), level.getFrameCounter() & 0xffff, "level" + at);
            assertEquals((raw.vblankCounter() - movieVInt) & 0xffff,
                    (objects.getVblaCounter() - coldVInt) & 0xffff, "elapsed V-int" + at);
            assertEquals(raw.rings(), fixture.sprite().getRingCount(), "rings" + at);
            var tails = GameServices.sprites().getRegisteredSidekicks().getFirst();
            assertMotion(raw.primaryCharacterState(), fixture.sprite(), "Sonic" + at);
            assertMotion(raw.sidekick(), tails, "Tails" + at);
            assertEquals(trace.cpuStateForFrame(row, "tails").cpuRoutine(),
                    tails.getCpuController().getDiagnosticRomCpuRoutine(), "Tails CPU" + at);
            if (row >= 582 && row <= 584) {
                // Touch_EnemyNormal (sonic3k.asm:20981-21009) replaces the body.
                // Go_Delete_Sprite (sonic3k.asm:179227-179230) keeps the four
                // children in their own slots for the remainder of the pass.
                var bodies = objects.activeObjectsOfType(ChainspikeBadnikInstance.class);
                var children = objects.activeObjectsOfType(ChainspikeBadnikInstance.ChainspikeChild.class);
                assertEquals(row == 582 ? 1 : 0, bodies.size(), "Chainspike body" + at);
                assertEquals(row == 584 ? 0 : 4, children.size(), "Chainspike children" + at);
                var slots = children.stream().map(child -> child.getSlotIndex()).sorted().toList();
                if (row == 582) {
                    chainspikeBodySlot = bodies.getFirst().getSlotIndex();
                    chainspikeChildSlots = slots;
                } else if (row == 583) {
                    assertEquals(chainspikeChildSlots, slots, "retiring child slots" + at);
                    assertInstanceOf(ExplosionObjectInstance.class,
                            NativeSstSlotAccess.currentOwner(objects, chainspikeBodySlot), "body slot" + at);
                }
                for (var child : children) {
                    assertEquals(row == 582, child.publishesTouchResponseListEntryThisFrame(), "touch" + at);
                    assertEquals(row == 582, child.getCollisionFlags() != 0, "collision" + at);
                }
            }

            // LevelLoop (sonic3k.asm:7916-7932) ran both players before the
            // interrupt in Animate_Sprite. DeformBgLayer finished on the held row.
            // Compare both native observations against the same engine scroll.
            var completed = TraceReplayBootstrap.s3kFrameForGameplayComparison(
                    trace, row, previous, raw, phase);
            assertEquals(lag ? 0 : 1, beforeScroll.size(), "camera updates" + at);
            if (completed.cameraX() != raw.cameraX() || completed.cameraY() != raw.cameraY()) {
                splitRows.add(row);
                assertEquals(new Position(raw.cameraX(), raw.cameraY()), beforeScroll.getFirst(), "before scroll" + at);
            }
            assertEquals(completed.cameraX(), camera.getX() & 0xffff, "camera X" + at);
            assertEquals(completed.cameraY(), camera.getY() & 0xffff, "camera Y" + at);
        }
        assertEquals(List.of(16_448), splitRows);
        assertEquals(List.of(16_449, 17_383), lagRows);
    }

    private record Position(int x, int y) {}

    private static void assertMotion(TraceCharacterState expected, AbstractPlayableSprite actor, String at) {
        assertEquals(Motion.of(expected), Motion.of(TraceCharacterState.fromSprite(actor)), at);
    }

    // As in TraceBinder, ROM ground mode derives from the angle. Slot IDs
    // and presentation frames are outside the movement comparison.
    private record Motion(boolean present, short x, short y, int xSub, int ySub, short xSpeed,
                          short ySpeed, short gSpeed, byte angle, boolean air, boolean rolling,
                          int routine, int status) {
        static Motion of(TraceCharacterState s) {
            return new Motion(s.present(), s.x(), s.y(), s.xSub(), s.ySub(), s.xSpeed(), s.ySpeed(),
                    s.gSpeed(), s.angle(), s.air(), s.rolling(), s.routine(), s.statusByte());
        }
    }
}
