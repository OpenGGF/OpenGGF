package com.openggf.mods.scene.host;

import com.openggf.audio.AudioManager;
import com.openggf.audio.AudioManagerInternalAccess;
import com.openggf.audio.StreamedMusicPort;
import com.openggf.audio.presentation.ScenePcmSource;
import com.openggf.mods.ModRuntimeFindingStore;
import com.openggf.mods.ModStateSaveResult;
import com.openggf.mods.code.ModContextTestAccess;
import com.openggf.mods.code.ModFaultBoundary;
import com.openggf.mods.scene.ModScene;
import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneContext;
import com.openggf.mods.scene.SceneMusicPlayer;
import com.openggf.mods.scene.ScenePreparedMusic;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.Arrays;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * A declared creator clip played while the visit's scene music player is live is mixed into
 * that player, so it is heard over the song; with no live player the driver route is unchanged.
 * Real scene host and real player over Sonic 1 ROM music; only the audio owner is a stub.
 */
@RequiresRom(SonicGame.SONIC_1)
class TestSceneClipsOverMusic {
    private static final int RATE = 8_000, CLIP_FRAMES = 2_000, CHUNK = 400;
    private static final short LEVEL = 1_000;
    @TempDir Path temp;
    private final ModSceneHost host = new ModSceneHost();
    private final StreamedMusicPort.SfxRef clipRef = new StreamedMusicPort.SfxRef("effects", "cheer");
    private final AtomicInteger decodes = new AtomicInteger();
    private AudioManager audio;
    private CapturingScene scene;
    private ScenePreparedMusic song;

    @BeforeEach
    void open() throws Exception {
        audio = mock(AudioManager.class);
        when(audio.outputSampleRate()).thenReturn(RATE);
        when(audio.consumedPresentationStereoFrames()).thenReturn(-1L);
        // Engine-only helpers are package-private; the bridge's call lands on the mock.
        when(AudioManagerInternalAccess.admitsSceneSfx(audio)).thenReturn(true);
        when(AudioManagerInternalAccess.sceneSfxVolume(audio)).thenReturn(1f);
        short[] constant = new short[CLIP_FRAMES];
        Arrays.fill(constant, LEVEL);
        when(AudioManagerInternalAccess.namespacedSfxPcm(audio, clipRef)).thenAnswer(ignored -> {
            decodes.incrementAndGet();
            return Optional.of(new StreamedMusicPort.SfxPcm(RATE, 1, constant.clone(), 1f));
        });
        when(audio.playNamespacedSfx(any())).thenReturn(true);
        SceneRomLibrary library = mock(SceneRomLibrary.class);
        when(library.sourceRom("s1")).thenReturn(com.openggf.game.GameServices.rom().getRom());
        scene = new CapturingScene();
        host.open(owned(scene), new SceneServices(audio, null, temp, null, () -> { }, () -> { }, library), 320, 224);
        song = scene.context.music().prepare("s1", 0x81, 120);
    }

    @AfterEach
    void close() { host.close(); }

    private SceneMusicPlayer start() { return scene.context.music().start(song, 0x3F, 0, false, 0); }

    private static short[] render(SceneMusicPlayer player, int frames) {
        short[] out = new short[frames * 2];
        ((ScenePcmSource) player).render(out, frames);
        return out;
    }

    private static short[] reference(SceneMusicPlayer player, int chunks) {
        short[] all = new short[chunks * CHUNK * 2];
        for (int i = 0; i < chunks; i++) System.arraycopy(render(player, CHUNK), 0, all, i * CHUNK * 2, CHUNK * 2);
        player.stop();
        return all;
    }

    @Test void aClipPlayedOverLiveMusicIsHeardAndTheSongIsUnchanged() {
        short[] song = reference(start(), 8);
        SceneMusicPlayer player = start();
        assertTrue(scene.context.audio().playSfx("cheer"), "the clip is admitted over live music");
        short[] mixed = new short[song.length];
        for (int i = 0; i < 8; i++) System.arraycopy(render(player, CHUNK), 0, mixed, i * CHUNK * 2, CHUNK * 2);
        assertEquals(8L * CHUNK, player.samplePosition(), "the song clock is unchanged");
        for (int frame = 0; frame < 8 * CHUNK; frame++) for (int c = 0; c < 2; c++) {
            int expected = frame < CLIP_FRAMES ? LEVEL : 0;
            int index = frame * 2 + c;
            if (Math.abs(song[index] + expected) < Short.MAX_VALUE)
                assertEquals(expected, mixed[index] - song[index], "clip, and only the clip, at frame " + frame);
        }
        verify(audio, never()).playNamespacedSfx(any());
        player.stop();
    }

    @Test void aClipAndThePartEchoAreHeardTogetherWithTheClockUnchanged() {
        int chunks = 20, clipChunk = 10, from = clipChunk * CHUNK;
        short[] dry = reference(start(), chunks);
        SceneMusicPlayer echoOnly = start();
        echoOnly.setPartEcho(RATE / 10, .4, 1);
        short[] echoed = reference(echoOnly, chunks);
        boolean ringing = false;
        for (int index = from * 2; index < (from + CLIP_FRAMES) * 2 && !ringing; index++) ringing = echoed[index] != dry[index];
        assertTrue(ringing, "the echo is ringing while the clip plays");

        SceneMusicPlayer player = start();
        player.setPartEcho(RATE / 10, .4, 1);
        short[] mixed = new short[echoed.length];
        for (int i = 0; i < chunks; i++) {
            if (i == clipChunk) assertTrue(scene.context.audio().playSfx("cheer"), "a clip is admitted over the echo");
            System.arraycopy(render(player, CHUNK), 0, mixed, i * CHUNK * 2, CHUNK * 2);
        }
        assertEquals((long) chunks * CHUNK, player.samplePosition(), "the song clock is unchanged");
        for (int frame = 0; frame < chunks * CHUNK; frame++) for (int c = 0; c < 2; c++) {
            int expected = frame >= from && frame < from + CLIP_FRAMES ? LEVEL : 0;
            int index = frame * 2 + c;
            if (Math.abs(echoed[index] + expected) < Short.MAX_VALUE)
                assertEquals(expected, mixed[index] - echoed[index], "song, echo and clip together at frame " + frame);
        }
        player.stop();
    }

    @Test void pauseFreezesTheClipAndResumeContinuesIt() {
        short[] song = reference(start(), 8);
        SceneMusicPlayer player = start();
        scene.context.audio().playSfx("cheer");
        short[] first = render(player, CHUNK);
        player.pause();
        for (short value : render(player, CHUNK)) assertEquals(0, value, "a paused player is silent, clip included");
        assertFalse(scene.context.audio().playSfx("cheer"), "a paused player declines new clips");
        player.resume();
        // The real audio owner relays resume back to its scene source; the stub does not.
        assertTrue(((ScenePcmSource) player).onHostResume());
        short[] mixed = new short[song.length];
        System.arraycopy(first, 0, mixed, 0, first.length);
        for (int i = 1; i < 8; i++) System.arraycopy(render(player, CHUNK), 0, mixed, i * CHUNK * 2, CHUNK * 2);
        int heard = 0;
        for (int frame = 0; frame < 8 * CHUNK; frame++) if (mixed[frame * 2] - song[frame * 2] == LEVEL) heard++;
        assertEquals(CLIP_FRAMES, heard, "the whole clip is heard once, resuming where it froze");
        player.stop();
    }

    @Test void stoppingTheSongEndsTheClipAndNothingLeaksIntoTheNextPlayer() {
        short[] song = reference(start(), 4);
        SceneMusicPlayer player = start();
        scene.context.audio().playSfx("cheer");
        render(player, CHUNK);
        player.stop();
        assertArrayEquals(song, reference(start(), 4), "a restarted song carries no clip from the last one");
        assertTrue(scene.context.audio().playSfx("cheer"), "with no live player the driver route answers");
        verify(audio).playNamespacedSfx(clipRef);
    }

    @Test void withNoLivePlayerTheDriverRouteIsUnchanged() {
        when(audio.playNamespacedSfx(clipRef)).thenReturn(false);
        assertFalse(scene.context.audio().playSfx("cheer"));
        verify(audio).playNamespacedSfx(clipRef);
        assertEquals(0, decodes.get(), "nothing is decoded for the driver route");
    }

    @Test void clipsAreDecodedOnceAndAFullMixerDeclines() {
        SceneMusicPlayer player = start();
        for (int i = 0; i < 8; i++) assertTrue(scene.context.audio().playSfx("cheer"));
        assertFalse(scene.context.audio().playSfx("cheer"), "eight busy voices decline a ninth clip");
        assertEquals(1, decodes.get(), "the clip is decoded once and reused");
        render(player, CLIP_FRAMES + CHUNK);
        assertTrue(scene.context.audio().playSfx("cheer"), "finished clips free their voices");
        when(AudioManagerInternalAccess.admitsSceneSfx(audio)).thenReturn(false);
        assertFalse(scene.context.audio().playSfx("cheer"), "suppressed SFX admission declines");
        verify(audio, never()).playNamespacedSfx(any());
        player.stop();
    }

    @Test void leavingTheSceneEndsAClipStillPlaying() {
        SceneMusicPlayer player = start();
        scene.context.audio().playSfx("cheer");
        render(player, CHUNK);
        host.close();
        verify(audio).setScenePcmSource(null);
        assertTrue(player.finished(), "the player, and the clip inside it, are gone with the visit");
        for (short value : render(player, CHUNK)) assertEquals(0, value);
    }

    private static com.openggf.mods.code.OwnedSceneFactory owned(CapturingScene scene) {
        var boundary = new ModFaultBoundary(Map.of(), new ModRuntimeFindingStore(),
                owners -> new ModStateSaveResult.Saved(), owners -> { });
        return ModContextTestAccess.ownedScene("effects", () -> scene, boundary);
    }

    private static final class CapturingScene implements ModScene {
        private SceneContext context;
        @Override public void enter(SceneContext context) { this.context = context; }
        @Override public void update(SceneContext context) { }
        @Override public void draw(SceneContext context, SceneCanvas canvas) { }
    }
}
