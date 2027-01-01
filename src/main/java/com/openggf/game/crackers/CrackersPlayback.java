package com.openggf.game.crackers;

import com.openggf.LevelFrameResult;
import com.openggf.control.InputActionMasks;
import com.openggf.control.PlayerInputState;
import com.openggf.debug.playback.Bk2FrameInput;
import com.openggf.game.session.GameplayModeContext.IsolatedHistory;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Objects;
import java.util.function.Consumer;

/** Live cartridge clock. Frames advance without a display or device during history expansion. */
public final class CrackersPlayback implements AutoCloseable {
    private static final int KEYFRAME = 10;
    private final CrackersGame game;
    private final CrackersAudio audio;
    private final IsolatedHistory history;
    private final Consumer<short[]> output;

    /** An output rate of zero runs without a synthesizer, e.g. for silent comparisons. */
    public CrackersPlayback(CrackersGame game, int sampleRate, Consumer<short[]> output, int seconds) {
        this.game = Objects.requireNonNull(game);
        this.output = Objects.requireNonNull(output);
        int retention = Math.multiplyExact(seconds, 60);
        audio = sampleRate == 0 ? null : CrackersAudioSetup.open(game.soundBank(), sampleRate);
        history = retention <= 0 ? null
                : new IsolatedHistory(game.history(), audio, this::replay, KEYFRAME, retention);
    }

    public void restart(CrackersGame.Stage stage, boolean twoPlayer) throws IOException {
        if (stage == null) game.reset();
        else game.start(stage, twoPlayer);
        if (history != null) history.reset();
    }

    public void step(PlayerInputState first, PlayerInputState second) throws IOException {
        step(new Bk2FrameInput(0, first.heldMask(), first.actionHeldMask(), first.startHeld(),
                second.heldMask(), second.actionHeldMask(), second.startHeld(), "live"));
    }

    private void step(Bk2FrameInput pads) throws IOException {
        advance(pads, true);
        if (history != null) history.record(pads);
    }

    private LevelFrameResult replay(Bk2FrameInput pads) {
        try {
            advance(pads, false);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return LevelFrameResult.GAMEPLAY_FRAME;
    }

    private void advance(Bk2FrameInput pads, boolean live) throws IOException {
        game.step(pad(pads.p1InputMask(), pads.p1ActionMask(), pads.p1StartPressed()),
                pad(pads.p2InputMask(), pads.p2ActionMask(), pads.p2StartPressed()));
        int sound = game.takeSound();
        if (audio != null) {
            short[] stereo = audio.advance(sound);
            if (live) output.accept(stereo);
        }
    }

    static int pad(int directions, int buttons, boolean start) {
        return (directions & 15)
                | ((buttons & InputActionMasks.ACTION_A) == 0 ? 0 : CrackersGame.A)
                | ((buttons & InputActionMasks.ACTION_B) == 0 ? 0 : CrackersGame.B)
                | ((buttons & InputActionMasks.ACTION_C) == 0 ? 0 : CrackersGame.C)
                | (start ? CrackersGame.START : 0);
    }

    public boolean rewind() {
        return history != null && history.rewind();
    }

    @Override
    public void close() {
        if (audio != null) audio.close();
    }
}
