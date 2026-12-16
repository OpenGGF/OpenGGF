package com.openggf.audio;

import com.openggf.game.GameServices;
import com.openggf.tests.rules.RequiresRomCondition;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.*;

class TestRemoteMovementAudio {
    @Test void repeatsStepDownToTheFloorAndIdleRecoversGradually() {
        var envelope = new MovementDucking();
        for (int i = 0; i <= 20; i++) {
            assertEquals(Math.max(-12, -2 * i), 20 * Math.log10(envelope.trigger(i * 4)), 0.001);
        }
        assertEquals(-6, 20 * Math.log10(envelope.trigger(80 + 66)), 0.001);
        assertEquals(1, envelope.trigger(80 + 66 + 126));
    }

    @Test void retiringTheProducerDetachesOnlyItsOwnMovementMix() {
        var audio = AudioManager.createDeviceFreePresentation();
        Object player = new Object();
        try {
            var first = audio.openMovementAudio(player);
            audio.resetState();
            try (var next = audio.openMovementAudio(player)) {
                first.close();
                audio.observeMovementSound(player, GameSound.JUMP);
                assertNull(first.localSound());
                assertEquals(GameSound.JUMP, next.localSound());
            }
        } finally {
            audio.destroy();
        }
    }

    @ParameterizedTest @EnumSource(SonicGame.class)
    void movementClipsUseTheActiveCartridgeAndNeverReplaceLocalSamples(SonicGame game) {
        var rom = RequiresRomCondition.configureRomFixture(game);
        var audio = GameServices.audio();
        var profile = GameServices.module().getAudioProfile();
        audio.installMatchedSource(rom, profile, AudioTestSupport.rulesFor(profile));
        audio.setSoundMap(profile.getSoundMap());
        Object player = new Object();
        try (var mix = audio.openMovementAudio(player)) {
            mix.beginStep();
            audio.observeMovementSound(new Object(), GameSound.SKID);
            assertNull(mix.localSound());
            audio.observeMovementSound(player, GameSound.JUMP);
            assertEquals(GameSound.JUMP, mix.localSound());
            mix.beginStep();
            assertNull(mix.localSound());
            for (GameSound sound : new GameSound[]{GameSound.JUMP, GameSound.ROLLING, GameSound.SKID,
                    GameSound.SPINDASH_CHARGE, GameSound.SPINDASH_RELEASE, GameSound.RING}) {
                short[] samples = new short[audio.outputSampleRate() * 2];
                for (int peer = 0; peer < 20; peer++) mix.play(sound);
                mix.render(samples, samples.length / 2);
                boolean supported = sound != GameSound.RING && profile.getSoundMap().containsKey(sound);
                assertEquals(supported, peak(samples) > 100, sound.name());
            }
            // Twenty peers on one tick share one attack. The next burst is exactly one step quieter.
            var jump = new short[audio.outputSampleRate() * 2];
            for (int i = 0; i < 4; i++) mix.beginStep();
            mix.play(GameSound.JUMP);
            mix.render(jump, jump.length / 2);
            for (int i = 0; i < 126; i++) mix.beginStep();
            var recovered = new short[jump.length];
            mix.play(GameSound.JUMP);
            mix.render(recovered, recovered.length / 2);
            assertEquals(-2, 20 * Math.log10((double) peak(jump) / peak(recovered)), 0.02);
            for (int i = 0; i < 4; i++) mix.beginStep();
            var local = new short[1600];
            Arrays.fill(local, Short.MAX_VALUE);
            mix.play(GameSound.JUMP);
            mix.render(local, 800);
            for (short sample : local) assertEquals(Short.MAX_VALUE, sample);
            mix.setVolume(0);
            Arrays.fill(local, (short) 1234);
            mix.render(local, 800);
            for (short sample : local) assertEquals(1234, sample);
        } finally {
            audio.resetState();
        }
    }

    private static int peak(short[] samples) {
        int peak = 0;
        for (short sample : samples) peak = Math.max(peak, Math.abs((int) sample));
        return peak;
    }
}
