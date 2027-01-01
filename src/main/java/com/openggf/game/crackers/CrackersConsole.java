package com.openggf.game.crackers;

import com.openggf.audio.output.QueuedPcmSink;
import com.openggf.control.PlayerInputState;
import com.openggf.platform.PlatformRuntime;

import java.io.IOException;
import java.util.logging.Level;
import java.util.logging.Logger;

/** The launcher and standalone window share one controller, history and isolated output route. */
public final class CrackersConsole implements AutoCloseable {
    private static final Logger LOGGER = Logger.getLogger(CrackersConsole.class.getName());
    private final QueuedPcmSink speakers;
    private final CrackersPlayback playback;
    private final int volume;
    private boolean rewinding;

    public CrackersConsole(CrackersGame game, int volume, int historySeconds) {
        this.volume = Math.clamp(volume, 0, 100);
        speakers = this.volume == 0 ? null : openOutput();
        try {
            playback = new CrackersPlayback(game, speakers == null ? 0 : speakers.sampleRate(),
                    this::present, historySeconds);
        } catch (RuntimeException | Error failure) {
            if (speakers != null) speakers.close();
            throw failure;
        }
    }

    private static QueuedPcmSink openOutput() {
        try {
            return new QueuedPcmSink(PlatformRuntime.hostOrDesktop().openPcmDevice(true),
                    failure -> LOGGER.log(Level.WARNING, "Cartridge speaker stopped", failure),
                    System::nanoTime, LOGGER::warning);
        } catch (IllegalStateException | UnsatisfiedLinkError unavailable) {
            LOGGER.log(Level.WARNING, "No cartridge speaker available. Playing silently.", unavailable);
            return null;
        }
    }

    private void present(short[] pcm) {
        if (volume != 100) {
            for (int i = 0; i < pcm.length; i++) pcm[i] = (short) (pcm[i] * volume / 100);
        }
        speakers.acceptStereoPcm(pcm);
        speakers.updateDevice();
    }

    public void step(PlayerInputState one, PlayerInputState two, boolean rewind) throws IOException {
        if (rewind != rewinding && speakers != null) speakers.onReverseBoundary();
        rewinding = rewind;
        if (rewind) playback.rewind();
        else playback.step(one, two);
    }

    public void restart(CrackersGame.Stage stage, boolean twoPlayer) throws IOException {
        if (speakers != null) speakers.onReverseBoundary();
        playback.restart(stage, twoPlayer);
    }

    @Override public void close() {
        try { playback.close(); }
        finally { if (speakers != null) speakers.close(); }
    }
}
