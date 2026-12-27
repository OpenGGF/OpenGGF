package com.openggf.audio;

import com.openggf.audio.presentation.PresentationMode;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.mods.ModRuntimeFindingStore;
import com.openggf.mods.ModStateSaveResult;
import com.openggf.mods.code.ModContextTestAccess;
import com.openggf.mods.code.ModFaultBoundary;
import com.openggf.mods.scene.ModScene;
import com.openggf.mods.scene.SceneAudio;
import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneContext;
import com.openggf.mods.scene.host.ModSceneHost;
import com.openggf.mods.scene.host.SceneServices;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;
import java.util.Arrays;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;

@Isolated
class TestStageplayAudioSamples {
    private final AudioManager audio=AudioManager.getInstance();
    @BeforeEach void prepare() {
        audio.resetState(); SonicConfigurationService.getInstance().resetToDefaults();
        audio.setBackend(new NullAudioBackend());
    }
    @AfterEach void cleanup() {audio.endCaptureMode();audio.resetState();audio.setBackend(new NullAudioBackend());}
    private StreamedMusicPort.SfxPcm sample(short value,int frames,float gain) {
        short[] data=new short[frames]; Arrays.fill(data,value);
        return new StreamedMusicPort.SfxPcm(48000,1,data,gain);
    }
    private short[] frame(PresentationMode mode) {
        audio.presentFrame(mode); short[] pcm=new short[1600]; assertEquals(800,audio.drainCaptureFrame(pcm));return pcm;
    }
    @Test void voicesMixIntoExistingSceneCaptureAndCloseOnlyTheirOwnScope() {
        audio.setScenePcmSource((pcm,frames)->Arrays.fill(pcm,0,frames*2,(short)100));
        var offered=sample((short)1000,2400,.5f);
        try(var first=audio.prepareSceneSamples(Map.of("voice",offered));
            var second=audio.prepareSceneSamples(Map.of("voice",sample((short)2000,2400,1)))) {
            Arrays.fill(offered.samples(),(short)30000);
            first.play("voice",1); second.play("voice",.5f); audio.beginCaptureMode(48000,60);
            short[] mixed=frame(PresentationMode.FORWARD); for(short value:mixed)assertEquals(1600,value);
            first.close(); short[] remaining=frame(PresentationMode.FORWARD); for(short value:remaining)assertEquals(1100,value);
            second.stop(); short[] base=frame(PresentationMode.FORWARD); for(short value:base)assertEquals(100,value);
        }
    }
    @Test void pauseDoesNotConsumePreparedVoicesAndAdmissionIsBounded() {
        try(var scope=audio.prepareSceneSamples(Map.of("voice",sample((short)1234,800,1)))) {
            scope.play("voice",1); audio.beginCaptureMode(48000,60);
            for(short value:frame(PresentationMode.SILENT))assertEquals(0,value);
            for(short value:frame(PresentationMode.FORWARD))assertEquals(1234,value);
            for(short value:frame(PresentationMode.FORWARD))assertEquals(0,value);
            assertThrows(IllegalArgumentException.class,()->scope.play("missing",1));
            for(int i=0;i<32;i++)scope.play("voice",1);
            assertThrows(IllegalStateException.class,()->scope.play("voice",1));
        }
    }
    @Test void replacedProducerExpiresPlaybackButStillAllowsSafeOwnedCleanup() {
        var scope=audio.prepareSceneSamples(Map.of("voice",sample((short)10,800,1)));
        audio.resetState(); assertThrows(IllegalStateException.class,()->scope.play("voice",1));
        assertDoesNotThrow(scope::stop); assertDoesNotThrow(scope::close); assertDoesNotThrow(scope::close);
    }

    @Test void generatedCuesAreCopiedMixOverTheBaseAndEndWithTheVisit() {
        var host = new ModSceneHost();
        var boundary = new ModFaultBoundary(Map.of(), new ModRuntimeFindingStore(),
                ignored -> new ModStateSaveResult.Saved(), ignored -> { });
        SceneAudio[] retained = new SceneAudio[1];
        var scene = ModContextTestAccess.ownedScene("cues", () -> new ModScene() {
            @Override public void enter(SceneContext ctx) { retained[0] = ctx.audio(); }
            @Override public void update(SceneContext ctx) { }
            @Override public void draw(SceneContext ctx, SceneCanvas canvas) { }
        }, boundary);
        var services = new SceneServices(audio, null, null, null, () -> { }, () -> { });
        var cue = new short[2400];
        Arrays.fill(cue, (short) 1200);
        audio.setScenePcmSource((pcm, frames) -> Arrays.fill(pcm, 0, frames * 2, (short) 123));
        audio.beginCaptureMode(48000, 60);
        var config = SonicConfigurationService.getInstance();
        try {
            host.open(scene, services, 320, 224);
            var live = retained[0];
            config.setSessionOverride(SonicConfiguration.AUDIO_SFX_VOLUME, 50);
            assertTrue(live.playGeneratedSfx(24000, cue));
            Arrays.fill(cue, (short) 5000);
            for (short value : frame(PresentationMode.FORWARD)) assertEquals(723, value);
            host.beginRunReturn();
            assertFalse(live.playGeneratedSfx(24000, cue));
            for (short value : frame(PresentationMode.FORWARD)) assertEquals(123, value);
            host.resume(com.openggf.mods.run.RunEndReason.ACT_COMPLETED);
            assertTrue(live.playGeneratedSfx(24000, cue));
            host.suspend();
            assertFalse(live.playGeneratedSfx(24000, cue));
            for (short value : frame(PresentationMode.FORWARD)) assertEquals(123, value);
            host.open(scene, services, 320, 224);
            assertFalse(live.playGeneratedSfx(24000, cue));
            config.setSessionOverride(SonicConfiguration.AUDIO_SFX_VOLUME, 0);
            for (int i = 0; i < 32; i++) assertTrue(retained[0].playGeneratedSfx(24000, cue));
            assertFalse(retained[0].playGeneratedSfx(24000, cue));
            for (short value : frame(PresentationMode.FORWARD)) assertEquals(123, value);
            host.close();
            assertFalse(retained[0].playGeneratedSfx(24000, cue));
            for (short value : frame(PresentationMode.FORWARD)) assertEquals(123, value);
        } finally {
            config.clearSessionOverride(SonicConfiguration.AUDIO_SFX_VOLUME);
            host.cleanup();
        }
    }

    @Test void aMovingSampleTurnsAndFadesWithoutClicksAndEndsWithTheVisit() {
        var host = new ModSceneHost();
        SceneAudio[] retained = new SceneAudio[1];
        var scene = ModContextTestAccess.ownedScene("samples", () -> new ModScene() {
            @Override public void enter(SceneContext ctx) { retained[0] = ctx.audio(); }
            @Override public void update(SceneContext ctx) { }
            @Override public void draw(SceneContext ctx, SceneCanvas canvas) { }
        }, new ModFaultBoundary(Map.of(), new ModRuntimeFindingStore(), ignored -> new ModStateSaveResult.Saved(), ignored -> { }));
        var services = new SceneServices(audio, null, null, null, () -> { }, () -> { });
        var hum = new short[48000];
        Arrays.fill(hum, (short) 8000);
        audio.beginCaptureMode(48000, 60);
        try {
            host.open(scene, services, 320, 224);
            var voice = retained[0].playSample(48000, hum, .5f, 0).orElseThrow();
            Arrays.fill(hum, (short) 0);
            for (short value : frame(PresentationMode.FORWARD)) assertEquals(4000, value, 1);
            // Hard left: the near side keeps its level and the far side slides down over one block.
            voice.set(.5f, -1);
            short[] turning = frame(PresentationMode.FORWARD);
            for (int i = 0; i < 800; i++) {
                assertEquals(4000, turning[2 * i], 1);
                assertEquals(4000 * (1 - (i + 1) / 800.0), turning[2 * i + 1], 8);
            }
            short[] turned = frame(PresentationMode.FORWARD);
            assertEquals(4000, turned[0], 1);
            assertEquals(0, turned[1]);
            assertThrows(IllegalArgumentException.class, () -> voice.set(1, 2));
            voice.stop();
            assertTrue(voice.playing(), "it still has to fade");
            short[] fading = frame(PresentationMode.FORWARD);
            assertTrue(fading[0] > 3900 && Math.abs(fading[1598]) < 20);
            assertFalse(voice.playing());

            for (int i = 0; i < 32; i++) assertTrue(retained[0].playSample(48000, new short[4800], 1, 0).isPresent());
            assertTrue(retained[0].playSample(48000, new short[4800], 1, 0).isEmpty(), "every voice is busy");
            host.close();
            assertTrue(retained[0].playSample(48000, new short[4800], 1, 0).isEmpty());
        } finally {
            host.cleanup();
        }
    }
}
