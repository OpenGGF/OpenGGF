package com.openggf.audio;

import com.openggf.audio.smps.DacData;
import com.openggf.audio.smps.SmpsLoader;
import com.openggf.audio.smps.SmpsSequencer.Region;
import com.openggf.game.GameServices;
import com.openggf.game.sonic2.audio.Sonic2AudioProfile;
import com.openggf.game.sonic2.audio.smps.Sonic2SfxData;
import com.openggf.game.soniccd.CdDiscDataSource;
import com.openggf.game.soniccd.CdTestMedia;
import com.openggf.game.soniccd.SonicCdGameModule;
import com.openggf.sprites.playable.PlayerAbilityAudio;
import com.openggf.tools.GameplayCaptureSession;
import com.openggf.tests.rules.RequiresRomCondition;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.Arrays;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class TestRemoteMovementAudio {
    private static double db(MovementDucking ducking, String player, GameSound sound, long step) {
        return 20 * Math.log10(ducking.trigger(player, sound, step));
    }

    @Test void spindashCountsChargeAndReleaseTogetherInARollingWindowThenRecovers() {
        var ducking = new MovementDucking();
        for (int i = 0; i < 7; i++) {
            var cue = i % 2 == 0 ? GameSound.SPINDASH_CHARGE : GameSound.SPINDASH_RELEASE;
            assertEquals(Math.clamp(-6 * (i - 2), -18, 0), db(ducking, "a", cue, i * 20), 0.001);
        }
        assertEquals(-9, db(ducking, "a", GameSound.SPINDASH_CHARGE, 120 + 270), 0.001);
        assertEquals(0, db(ducking, "a", GameSound.SPINDASH_RELEASE, 120 + 360), 0.001);
        for (int step : new int[]{0, 110, 170, 180}) {
            assertEquals(0, db(ducking, "b", GameSound.SPINDASH_CHARGE, step), 0.001);
        }
        assertEquals(-6, db(ducking, "b", GameSound.SPINDASH_RELEASE, 200), 0.001);
    }

    @Test void fourJumpRepeatsReachTheFloorAndRecoverOverTwentySeconds() {
        var ducking = new MovementDucking();
        int step = 0;
        for (int expected : new int[]{0, -3, -6, -9, -12, -12}) {
            assertEquals(expected, db(ducking, "a", GameSound.JUMP, step), 0.001);
            step += 6;
        }
        assertEquals(-6, db(ducking, "a", GameSound.JUMP, step + 600), 0.001);
        assertEquals(0, db(ducking, "a", GameSound.JUMP, step + 600 + 1206), 0.001);
    }

    @Test void eachPlayerAndNoiseGroupHasItsOwnHistory() {
        var ducking = new MovementDucking();
        for (int i = 0; i <= 20; i++) {
            assertEquals(Math.max(-12, -2 * i), db(ducking, "a", GameSound.SKID, i * 4), 0.001);
        }
        assertEquals(0, db(ducking, "b", GameSound.SKID, 80), 0.001);
        assertEquals(0, db(ducking, "a", GameSound.ROLLING, 80), 0.001);
        assertEquals(-2, db(ducking, "a", GameSound.ROLLING, 84), 0.001);
        for (int i = 0; i < 6; i++) db(ducking, "a", GameSound.SPINDASH_CHARGE, 85 + i * 4);
        assertEquals(0, db(ducking, "a", GameSound.JUMP, 110), 0.001);
        assertEquals(0, db(ducking, "b", GameSound.SPINDASH_RELEASE, 110), 0.001);
        assertEquals(-6, db(ducking, "a", GameSound.SKID, 80 + 66), 0.001);
        assertEquals(0, db(ducking, "a", GameSound.SKID, 80 + 66 + 126), 0.001);
    }

    @Test void retiringTheProducerDetachesOnlyItsOwnMovementMix() {
        var audio = AudioManager.createDeviceFreePresentation();
        Object player = new Object();
        try (var request = audio.prepareMovementAudio(() -> player)) {
            var first = request.beginStep();
            audio.resetState();
            try (var next = request.beginStep()) {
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
             var request = audio.prepareMovementAudio(() -> player);
             var mix = request.beginStep()) {
            assertSame(mix, request.beginStep());
            audio.observeMovementSound(player, GameSound.JUMP);
            assertFalse(mix.isClosed());
            try (var fourth = audio.prepareSceneSamples(Map.of())) {
                assertTrue(mix.isClosed());
                assertEquals(GameSound.JUMP, request.localSound());
                assertNull(request.beginStep());
                assertNull(request.localSound());
                audio.playSfx(GameSound.ROLLING);
                assertEquals(GameSound.ROLLING, request.localSound());
            }
            try (var resumed = request.beginStep()) {
                assertNotNull(resumed);
            }
        } finally {
            audio.destroy();
        }
    }

    @Test void failedDetachLeavesASilentReclaimableSlot() {
        var audio = AudioManager.createDeviceFreePresentation();
        try (var first = audio.prepareSceneSamples(Map.of());
             var second = audio.prepareSceneSamples(Map.of());
             var third = audio.prepareSceneSamples(Map.of());
             var request = audio.prepareMovementAudio(() -> this);
             var worker = java.util.concurrent.Executors.newSingleThreadExecutor()) {
            var mix = request.beginStep();
            var result = worker.submit(mix::close);
            var failure = assertThrows(java.util.concurrent.ExecutionException.class, result::get);
            assertInstanceOf(IllegalStateException.class, failure.getCause());
            assertTrue(mix.isClosed());
            assertDoesNotThrow(mix::close);
            var resumed = request.beginStep();
            assertNotNull(resumed);
            assertNotSame(mix, resumed);
        } finally {
            audio.destroy();
        }
    }

    @Test void cdPublishesTheRollButDoesNotPlayAChargeForARivalsRoll() throws Exception {
        var settings = new GameplayCaptureSession.Settings(320, "sonic", "", "off", null, null, null);
        try (var disc = CdDiscDataSource.open(CdTestMedia.usaCue());
             var game = new GameplayCaptureSession(settings)) {
            game.enableAudio();
            game.boot(disc, new SonicCdGameModule(), 0, 0, settings);
            try (var mix = GameServices.audio().openMovementAudio(game.player())) {
                mix.beginStep();
                PlayerAbilityAudio.play(game.player(), GameSound.ROLLING);
                assertEquals(GameSound.ROLLING, mix.localSound());
                var samples = new short[8192 * 2];
                mix.play("rival", GameSound.ROLLING);
                mix.render(samples, samples.length / 2);
                assertEquals(0, peak(samples));
                mix.play("rival", GameSound.JUMP);
                mix.render(samples, samples.length / 2);
                assertTrue(peak(samples) > 100);
            }
        }
    }

    @Test void presentingDoesNotCountAsRunningOutOfSceneSlots() {
        var audio = AudioManager.createDeviceFreePresentation();
        audio.beginCaptureMode(48000, 60);
        try (var mix = audio.openMovementAudio(this)) {
            var attempted = new java.util.concurrent.atomic.AtomicBoolean();
            audio.setScenePcmSource((pcm, frames) -> {
                attempted.set(true);
                assertThrows(IllegalStateException.class, () -> audio.prepareSceneSamples(Map.of()));
            });
            audio.presentFrame(com.openggf.audio.presentation.PresentationMode.FORWARD);
            assertTrue(attempted.get());
            assertFalse(mix.isClosed());
        } finally {
            audio.endCaptureMode();
            audio.destroy();
        }
    }

    @Test void retriggerKeepsFadingInAfterThePreviousTailRunsOut() {
        var samples = new short[256 * 2];
        Arrays.fill(samples, 0, 248 * 2, (short) 10000);
        try (var mix = new RemoteMovementAudio(() -> this, Map.of(GameSound.JUMP, samples), 48000, ignored -> {})) {
            mix.play("a", GameSound.JUMP);
            mix.render(new short[248 * 2], 248);
            for (int i = 0; i < 4; i++) mix.beginStep();
            mix.play("a", GameSound.JUMP);
            var pcm = new short[100 * 2];
            mix.render(pcm, 100);
            int full = pcm[96 * 2];
            assertEquals(6500 * Math.pow(10, -3.0 / 20), full, 1);
            for (int frame = 0; frame < 96; frame++) {
                assertEquals(full * frame / 96.0, pcm[frame * 2], 1);
                assertEquals(pcm[frame * 2], pcm[frame * 2 + 1]);
            }
        }
    }

    @Test void simultaneousJumpersKeepSeparateVoicesAndGains() {
        try (var mix = new RemoteMovementAudio(() -> this, Map.of(GameSound.JUMP,
                new short[]{10000, 10000}), 48000, ignored -> {})) {
            var pcm = new short[2];
            mix.play("a", GameSound.JUMP);
            mix.render(pcm, 1);
            assertEquals(6500, pcm[0]);
            for (int i = 0; i < 4; i++) mix.beginStep();
            Arrays.fill(pcm, (short) 0);
            mix.play("a", GameSound.JUMP);
            mix.play("b", GameSound.JUMP);
            mix.render(pcm, 1);
            assertEquals(6500 + Math.round(6500 * Math.pow(10, -3.0 / 20)), pcm[0]);
        }
    }

    @Test void localPeaksLimitTheWholeRemoteBlockWithoutModulatingItsSamples() {
        short[] constant = new short[8];
        Arrays.fill(constant, (short) 10_000);
        try (var mix = new RemoteMovementAudio(() -> this,
                Map.of(GameSound.JUMP, constant, GameSound.SKID, constant), 48000, ignored -> {})) {
            mix.play("a", GameSound.JUMP);
            mix.play("a", GameSound.SKID);
            short[] local = {30_000, 0, -30_000, 0, 0, 0, 0, 0};
            mix.render(local, 4);
            assertArrayEquals(new short[]{32767, 2767, -27233, 2767, 2767, 2767, 2767, 2767}, local);
        }
    }

    @Test void limiterRampsIntoAPeakAndRecoversAcrossBlocksIncludingSilence() {
        var samples = new short[800];
        Arrays.fill(samples, (short) 10000);
        try (var mix = new RemoteMovementAudio(() -> this, Map.of(GameSound.JUMP, samples), 48000, ignored -> {})) {
            mix.play("a", GameSound.JUMP);
            short[] local = new short[320];
            local[256] = Short.MAX_VALUE;
            mix.render(local, 160);
            assertTrue(local[0] > 6400 && local[0] < 6500);
            assertTrue(local[96] < local[0] && local[96] > 0);
            assertEquals(local[96], local[97]);
            assertEquals(0, local[220]);
            assertEquals(Short.MAX_VALUE, local[256]);
            Arrays.fill(local, (short) 0);
            mix.render(local, 160);
            assertTrue(local[0] < 5);
            assertTrue(local[318] > 150 && local[318] < 200);
            mix.render(new short[14000], 7000);
            mix.play("b", GameSound.JUMP);
            Arrays.fill(local, (short) 0);
            mix.render(local, 160);
            assertEquals(6500, local[0]);
        }
    }

    @Test void levelSetupPreparesOnceAndOnlyANewSourceInvalidatesPcmAcrossResets() {
        var audio = AudioManager.createDeviceFreePresentation();
        var loader = org.mockito.Mockito.mock(SmpsLoader.class);
        var profile = new Sonic2AudioProfile() {
            @Override public SmpsLoader createSmpsLoader(com.openggf.data.Rom rom) { return loader; }
        };
        var sounds = Map.of(GameSound.JUMP, 1);
        var rom = com.openggf.data.Rom.fromReader(new com.openggf.data.RomByteReader(new byte[32]), "first");
        var other = com.openggf.data.Rom.fromReader(new com.openggf.data.RomByteReader(new byte[32]), "other");
        try {
            audio.installMatchedSource(rom, profile, AudioRules.DEFAULT);
            audio.setSoundMap(sounds);
            try (var request = audio.prepareMovementAudio(() -> this)) {
                org.mockito.Mockito.verify(loader).loadSfx(1);
                assertNotNull(request.beginStep());
                audio.resetState();
                audio.installMatchedSource(rom, profile, AudioRules.DEFAULT);
                audio.setSoundMap(sounds);
                assertNotNull(request.beginStep());
                org.mockito.Mockito.verify(loader).loadSfx(1);
                audio.resetState();
                audio.installMatchedSource(other, profile, AudioRules.DEFAULT);
                audio.setSoundMap(sounds);
                org.mockito.Mockito.verify(loader, org.mockito.Mockito.times(2)).loadSfx(1);
                assertNotNull(request.beginStep());
                org.mockito.Mockito.when(loader.loadSfx(2)).thenThrow(new IllegalStateException("missing clip"));
                audio.setSoundMap(Map.of(GameSound.JUMP, 2));
                assertNull(request.beginStep());
                audio.observeMovementSound(this, GameSound.JUMP);
                assertEquals(GameSound.JUMP, request.localSound());
            }
        } finally {
            audio.destroy();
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
        var first = cache.prepare(loader, 1, 48000, Region.NTSC, sounds, profile, loader, dac);
        var pcm = first.get(GameSound.JUMP);
        assertTrue(pcm.length > 96000 && pcm.length < 192000);
        assertTrue(peak(Arrays.copyOfRange(pcm, 96000, pcm.length)) > 100);
        assertEquals(0, pcm[pcm.length - 2]);
        assertEquals(0, pcm[pcm.length - 1]);
        assertSame(first, cache.prepare(loader, 1, 48000, Region.NTSC, sounds, profile, loader, dac));
        org.mockito.Mockito.verify(loader).loadSfx(1);
        var pal = cache.prepare(loader, 1, 48000, Region.PAL, sounds, profile, loader, dac);
        assertTrue(pal.get(GameSound.JUMP).length > pcm.length);
        var resampled = cache.prepare(loader, 1, 44100, Region.PAL, sounds, profile, loader, dac);
        assertTrue(resampled.get(GameSound.JUMP).length < pal.get(GameSound.JUMP).length);
        cache.resetGeneration();
        assertSame(resampled, cache.prepare(loader, 3, 44100, Region.PAL, sounds, profile, loader, dac));
        assertNotSame(resampled, cache.prepare(loader, 4, 44100, Region.PAL, sounds, profile, loader, dac));
    }

    @ParameterizedTest @EnumSource(SonicGame.class)
    void movementClipsUseTheActiveCartridgeAndNeverReplaceLocalSamples(SonicGame game) {
        var rom = RequiresRomCondition.configureRomFixture(game);
        var audio = GameServices.audio();
        var profile = GameServices.module().getAudioProfile();
        audio.installMatchedSource(rom, profile, AudioTestSupport.rulesFor(profile));
        audio.setSoundMap(profile.getSoundMap());
        Object player = new Object();
        try (var request = audio.prepareMovementAudio(() -> player);
             var mix = request.beginStep()) {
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
                for (int copy = 0; copy < 20; copy++) mix.play("a", sound);
                mix.render(samples, samples.length / 2);
                boolean supported = sound != GameSound.RING && profile.getSoundMap().containsKey(sound);
                assertEquals(supported, peak(samples) > 100, sound.name());
                assertEquals(0, peak(Arrays.copyOfRange(samples, second * 3, samples.length)), sound.name());
            }
            // Duplicate samples from the same performer count once. The second jump is 3 dB quieter.
            var jump = new short[audio.outputSampleRate() * 2];
            for (int i = 0; i < 4; i++) mix.beginStep();
            mix.play("a", GameSound.JUMP);
            mix.render(jump, jump.length / 2);
            for (int i = 0; i < 1206; i++) mix.beginStep();
            var recovered = new short[jump.length];
            mix.play("a", GameSound.JUMP);
            mix.render(recovered, recovered.length / 2);
            assertEquals(-3, 20 * Math.log10((double) peak(jump) / peak(recovered)), 0.02);
            for (int i = 0; i < 4; i++) mix.beginStep();
            var local = new short[1600];
            Arrays.fill(local, Short.MAX_VALUE);
            mix.play("a", GameSound.JUMP);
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
