package com.openggf;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.game.GameId;
import com.openggf.game.GameServices;
import com.openggf.game.arena.MonitorRule;
import com.openggf.game.session.EngineServices;
import com.openggf.mods.run.TrackKind;
import com.openggf.mods.scene.ModScene;
import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneContext;
import com.openggf.net.ghost.GhostFrame;
import com.openggf.net.ghost.GhostFrameCodec;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import openggf.racing.server.verifier.AttemptReplayHarness;
import openggf.timeattack.AttemptInputRecording;
import openggf.timeattack.CompetitionRoomSettings;
import openggf.timeattack.GhostStore;
import openggf.timeattack.TimeAttackLaunchRequest;
import openggf.timeattack.TimeAttackRuntime;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;

import static com.openggf.sprites.playable.AbstractPlayableSprite.INPUT_LEFT;
import static com.openggf.sprites.playable.AbstractPlayableSprite.INPUT_RIGHT;
import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.glfw.GLFW.GLFW_PRESS;
import static org.lwjgl.glfw.GLFW.GLFW_RELEASE;

/** Drive live GameLoop input, then replay the resulting recording in a separate session. */
class TestHostedReplayParity extends BossRushSceneFixture implements TimeAttackRuntime.AttemptListener {
    private final List<GhostFrame> frames = new ArrayList<>();
    private int attempts;
    private TimeAttackRuntime runtime;
    private Path rom;

    @Override public void onAttemptBegan(int ordinal) { frames.clear(); attempts++; }
    @Override public void onFrameSampled(int ordinal, GhostFrame frame) { frames.add(frame); }
    @Override public void onAttemptVoided(int ordinal) {}
    @Override public void onAttemptFinished(int ordinal, int time, int first, int finish,
                                            byte[] hash, AttemptInputRecording recording) {}

    @Test @RequiresRom(SonicGame.SONIC_1)
    void greenHill() throws Exception {
        retry("s1", 0);
    }

    @Test @RequiresRom(SonicGame.SONIC_2)
    void emeraldHill() throws Exception {
        Sample retry = retry("s2", 0);
        // Sonic_MoveRight (s2.asm:36945-36963) selects SonAni_Walk (s2.asm:38692).
        // A fresh walk starts at $0F, even if the previous run ended at speed.
        assertEquals(0x0F, retry.live().getFirst().mappingFrame());
    }

    @Test @RequiresRom(SonicGame.SONIC_3K)
    void launchBase() throws Exception {
        retry("s3k", 6);
    }

    @ParameterizedTest
    @RequiresRom(SonicGame.SONIC_2)
    @CsvSource({"3, sonic", "4, sonic", "6, sonic", "7, sonic", "3, tails", "6, tails", "7, tails"})
    void midAirRetry(int zone, String character) throws Exception {
        start(new TimeAttackLaunchRequest("s2", zone, 0, character, List.of()));
        advanceUntil(() -> frames.size() >= 35, 120, "start moving");
        input.handleKeyEvent(jump, GLFW_PRESS);
        tick();
        assertTrue(player().getAir());
        input.handleKeyEvent(jump, GLFW_RELEASE);
        verifyRetry(INPUT_RIGHT);
    }

    @Test @RequiresRom(SonicGame.SONIC_2)
    void rollingRetry() throws Exception {
        start(new TimeAttackLaunchRequest("s2", 3, 0, "sonic", List.of()));
        advanceUntil(() -> frames.size() >= 115, 160, "approach the Casino Night slope");
        int down = GameServices.configuration().getInt(SonicConfiguration.DOWN);
        input.handleKeyEvent(right, GLFW_RELEASE);
        input.handleKeyEvent(down, GLFW_PRESS);
        tick();
        assertTrue(player().getRolling() && !player().getAir());
        input.handleKeyEvent(down, GLFW_RELEASE);
        input.handleKeyEvent(right, GLFW_PRESS);
        verifyRetry(INPUT_RIGHT);
    }

    @Test @RequiresRom(SonicGame.SONIC_2)
    void underwaterRetry() throws Exception {
        start(new TimeAttackLaunchRequest("s2", 2, 1, "sonic", List.of()));
        advanceUntil(() -> player().isInWater(), 400, "enter Aquatic Ruin water");
        verifyRetry(INPUT_RIGHT);
    }

    @Test @RequiresRom(SonicGame.SONIC_2)
    void hurtRetry() throws Exception {
        start(new TimeAttackLaunchRequest("s2", 0, 0, "sonic", List.of()));
        advanceUntil(() -> player().isHurt(), 400, "take a hit in Emerald Hill");
        verifyRetry(INPUT_RIGHT);
    }

    @Test @RequiresRom(SonicGame.SONIC_3K)
    void leftFacingLaunchBaseRetry() throws Exception {
        start(new TimeAttackLaunchRequest("s3k", 6, 0, "sonic", List.of()));
        advanceUntil(() -> frames.size() >= 35, 120, "start moving");
        input.handleKeyEvent(right, GLFW_RELEASE);
        input.handleKeyEvent(GameServices.configuration().getInt(SonicConfiguration.LEFT), GLFW_PRESS);
        advanceUntil(() -> player().getRenderHFlip(), 60, "face left");
        verifyRetry(INPUT_LEFT);
    }

    private void verifyRetry(int direction) throws Exception {
        Sample retry = retryHolding(direction);
        close();
        verify("retry", retry);
    }

    @Test @RequiresRom(SonicGame.SONIC_2)
    void emeraldHillCheckpoint() throws Exception {
        competition("s2", 0, 1, TrackKind.ACT);
        jumpRepeatedly(13, 30, 2300);
        assertTrue(frames.stream().anyMatch(f -> f.respawnReset() && f.progress() > 0),
                "route must respawn after activating a star post");
        verifyCompetition(2300);
    }

    @Test @RequiresRom(SonicGame.SONIC_3K)
    void marbleGardenRespawn() throws Exception {
        competition("s3k", 2, 0, TrackKind.ACT);
        jumpRepeatedly(40, 40, 2300);
        assertTrue(frames.stream().anyMatch(GhostFrame::respawnReset), "route must reload the act");
        verifyCompetition(2300);
    }

    @Test @RequiresRom(SonicGame.SONIC_3K)
    void azureLake() throws Exception {
        competition("s3k", 0, 0, TrackKind.ARENA);
        verifyCompetition(380); // include the native countdown and the start of the race
    }

    private void competition(String game, int zone, int act, TrackKind kind) throws Exception {
        start(new TimeAttackLaunchRequest(game, zone, act, "sonic", List.of(), kind,
                CompetitionRoomSettings.Mode.COMPETITION, MonitorRule.OFF, false));
    }

    private void jumpRepeatedly(int first, int period, int steps) throws Exception {
        // Schedule against recorded steps. The initial sprite pass consumes a tick but no input.
        for (int i = 0; i < steps + 220 && frames.size() < steps; i++) {
            int elapsed = frames.size() - first;
            if (elapsed >= 0 && elapsed % period == 0) input.handleKeyEvent(jump, GLFW_PRESS);
            if (elapsed % period == 20) input.handleKeyEvent(jump, GLFW_RELEASE);
            tick();
        }
        assertEquals(steps, frames.size());
    }

    private void verifyCompetition(int steps) throws Exception {
        Sample sample = sample(steps);
        assertEquals(INPUT_RIGHT, sample.recording().heldMaskAt(0));
        close();
        verify("competition", sample);
    }

    private Sample retry(String game, int zone) throws Exception {
        start(new TimeAttackLaunchRequest(game, zone, 0, "sonic", List.of()));
        Sample initial = sample(90);
        assertEquals(INPUT_RIGHT, initial.recording().heldMaskAt(0));
        Sample retry = retryHolding(INPUT_RIGHT);
        close();
        assertAll(() -> verify("launch", initial), () -> verify("retry", retry));
        return retry;
    }

    private Sample retryHolding(int direction) throws Exception {
        runtime.requestRetry();
        advanceUntil(() -> attempts == 2, 180, "retry");
        Sample retry = sample(90);
        assertEquals(direction, retry.recording().heldMaskAt(0));
        return retry;
    }

    private void start(TimeAttackLaunchRequest request) throws Exception {
        boot(false, List.of(request.gameId()));
        var key = GameId.fromCode(request.gameId()).romGame().configurationKey();
        rom = Path.of(EngineServices.current().configuration().getString(key));
        runtime = new TimeAttackRuntime(new GhostStore(temp.resolve("ghosts")), temp.resolve("identity"), () -> false);
        runtime.setAttemptListener(this);
        runtime.armForLaunch(request);
        input.handleKeyEvent(right, GLFW_PRESS);
        launch(new ModScene() {
            @Override public void enter(SceneContext context) {
                runtime.attachHandle(context.gameplay().launch(runtime.runSpec(), runtime));
            }
            @Override public void update(SceneContext context) {}
            @Override public void draw(SceneContext context, SceneCanvas canvas) {}
        }, () -> attempts == 1);
    }

    private record Sample(AttemptInputRecording recording, List<GhostFrame> live) {}

    private Sample sample(int steps) throws Exception {
        advanceUntil(() -> frames.size() >= steps, steps + 220, "hosted frames");
        // The listener receives the recording only at the finish. Snapshot this prefix
        // before retry discards it, without forcing an artificial act completion.
        var field = TimeAttackRuntime.class.getDeclaredField("inputRecording");
        field.setAccessible(true);
        var recording = (AttemptInputRecording) field.get(runtime);
        assertEquals(frames.size(), recording.frameCount());
        return new Sample(AttemptInputRecording.decodeChecked(recording.encode()), List.copyOf(frames));
    }

    private void verify(String phase, Sample sample) throws Exception {
        var replay = new ArrayList<GhostFrame>();
        var result = AttemptReplayHarness.replay(sample.recording(), rom, replay::add);
        assertNull(result.failureReason());
        var digest = MessageDigest.getInstance("SHA-256");
        var encoded = new byte[GhostFrameCodec.BYTES];
        for (var frame : sample.live()) {
            GhostFrameCodec.encode(frame, encoded, 0);
            digest.update(encoded);
        }
        assertEquals(sample.live().size(), result.framesSimulated(), phase);
        assertEquals(HexFormat.of().formatHex(digest.digest()), result.ghostStreamHashHex(),
                () -> phase + " first different ghost frame at step "
                        + java.util.Arrays.mismatch(sample.live().toArray(), replay.toArray()));
    }
}
