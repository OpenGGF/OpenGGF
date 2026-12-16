package com.openggf.audio;

import com.openggf.audio.session.OwnedSmpsAudioStream;
import com.openggf.audio.session.SmpsDriverSessionConfiguration;
import com.openggf.audio.session.SmpsPhysicalDevice;
import com.openggf.audio.smps.DacData;
import com.openggf.audio.smps.SmpsConfigBinding;
import com.openggf.audio.smps.SmpsCoordFlagHandlerOwner;
import com.openggf.audio.smps.SmpsCoordFlagRuntimeState;
import com.openggf.audio.smps.SmpsLoader;
import com.openggf.audio.smps.SmpsSequencer;
import com.openggf.audio.synth.ChipWriteObserver;

import java.util.Arrays;

/** Prepare a bounded stereo one-shot at level load, using a private paced SMPS session. */
final class MovementClip {
    private MovementClip() { }

    static short[] render(GameAudioProfile profile, SmpsLoader loader, DacData dac, int id, int rate) {
        var data = loader.loadSfx(id);
        if (data == null) return new short[0];
        String game = profile.presentationGameId();
        var handlers = new SmpsCoordFlagHandlerOwner(new SmpsCoordFlagRuntimeState());
        profile.configurePresentationCoordFlagHandlers(handlers);
        var base = profile.getSequencerConfig();
        var config = SmpsConfigBinding.bind(base,
                () -> base.getCoordFlagHandler() == null ? null : handlers.handlerFor(game));
        try (var stream = new OwnedSmpsAudioStream(game, 0,
                new SmpsPhysicalDevice.Settings(rate, false), profile.smpsPhysicalPolicy(),
                ChipWriteObserver.NONE, new SmpsDriverSessionConfiguration(profile.smpsStatefulCommandPolicy()))) {
            var driver = stream.logicalDriver();
            driver.setRegion(SmpsSequencer.Region.NTSC);
            var seq = new SmpsSequencer(data, dac, driver, () -> { }, config);
            seq.setSampleRate(rate);
            seq.setSfxMode(true);
            driver.addSequencer(seq, true);
            short[] samples = new short[rate * 2];
            short[] packet = new short[((rate + 59) / 60) * 2];
            int frames = 0;
            for (int tick = 1; tick <= 60 && !driver.isComplete(); tick++) {
                int count = tick * rate / 60 - frames;
                stream.serviceAndRenderFrame(packet, count);
                System.arraycopy(packet, 0, samples, frames * 2, count * 2);
                frames += count;
            }
            return Arrays.copyOf(samples, frames * 2);
        }
    }
}
