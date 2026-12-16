package com.openggf.audio;

import com.openggf.audio.smps.DacData;
import com.openggf.audio.smps.SmpsLoader;
import com.openggf.audio.smps.SmpsSequencer.Region;
import com.openggf.game.GameServices;
import com.openggf.game.sonic2.audio.Sonic2AudioProfile;
import com.openggf.game.sonic2.audio.smps.Sonic2SfxData;
import com.openggf.tests.rules.RequiresRomCondition;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.Arrays;
import java.util.Map;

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

    @Test void allFourSceneScopesTakePriorityAndBusyMixesAreLeftAlone() {
        var audio = AudioManager.createDeviceFreePresentation();
        Object player = new Object();
        try (var first = audio.prepareSceneSamples(Map.of());
             var second = audio.prepareSceneSamples(Map.of());
             var third = audio.prepareSceneSamples(Map.of());
             var mix = audio.openMovementAudio(player)) {
            assertNull(audio.openMovementAudio(player));
            assertFalse(mix.isClosed());
            try (var fourth = audio.prepareSceneSamples(Map.of())) {
                assertTrue(mix.isClosed());
                assertNull(audio.openMovementAudio(player));
            }
            try (var resumed = audio.openMovementAudio(player)) {
                assertNotNull(resumed);
            }
        } finally {
            audio.destroy();
        }
    }

    @Test void localPeaksLimitTheWholeRemoteBlockWithoutModulatingItsSamples() {
        short[] constant = new short[8];
        Arrays.fill(constant, (short) 10_000);
        try (var mix = new RemoteMovementAudio(this,
                Map.of(GameSound.JUMP, constant, GameSound.SKID, constant), ignored -> {})) {
            mix.play(GameSound.JUMP);
            mix.play(GameSound.SKID);
            short[] local = {30_000, 0, -30_000, 0, 0, 0, 0, 0};
            mix.render(local, 4);
            assertArrayEquals(new short[]{32767, 2767, -27233, 2767, 2767, 2767, 2767, 2767}, local);
        }
    }

    @Test void longCuesReachTheirEndAndOnlyMatchingPresentationsReusePcm() {
        var cache = new MovementClip.Cache();
        var profile = new Sonic2AudioProfile();
        var loader = org.mockito.Mockito.mock(SmpsLoader.class);
        // One 90-tick PSG note followed by StopTrack.
        var cue = new Sonic2SfxData(new byte[]{0, 0, 1, 1, (byte) 0x80, (byte) 0x80,
                10, 0, 0, 0, (byte) 0x99, 90, (byte) 0xf2}, 0, 0, 0);
        org.mockito.Mockito.when(loader.loadSfx(1)).thenReturn(cue);
        var sounds = Map.of(GameSound.JUMP, 1);
        var dac = new DacData(Map.of(), Map.of());
        var first = cache.prepare(1, 48000, Region.NTSC, sounds, profile, loader, dac);
        var pcm = first.get(GameSound.JUMP);
        assertTrue(pcm.length > 96000 && pcm.length < 192000);
        assertTrue(peak(Arrays.copyOfRange(pcm, 96000, pcm.length)) > 100);
        assertEquals(0, pcm[pcm.length - 2]);
        assertEquals(0, pcm[pcm.length - 1]);
        assertSame(first, cache.prepare(1, 48000, Region.NTSC, sounds, profile, loader, dac));
        org.mockito.Mockito.verify(loader).loadSfx(1);
        var pal = cache.prepare(1, 48000, Region.PAL, sounds, profile, loader, dac);
        assertTrue(pal.get(GameSound.JUMP).length > pcm.length);
        var resampled = cache.prepare(1, 44100, Region.PAL, sounds, profile, loader, dac);
        assertTrue(resampled.get(GameSound.JUMP).length < pal.get(GameSound.JUMP).length);
        assertNotSame(resampled, cache.prepare(2, 44100, Region.PAL, sounds, profile, loader, dac));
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
                // Let the previous cue finish before testing an unsupported sound.
                int second = audio.outputSampleRate() * 2;
                short[] samples = new short[second * 4];
                for (int peer = 0; peer < 20; peer++) mix.play(sound);
                mix.render(samples, samples.length / 2);
                boolean supported = sound != GameSound.RING && profile.getSoundMap().containsKey(sound);
                assertEquals(supported, peak(samples) > 100, sound.name());
                assertEquals(0, peak(Arrays.copyOfRange(samples, second * 3, samples.length)), sound.name());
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
