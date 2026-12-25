package com.openggf.audio;

import com.openggf.Engine;
import com.openggf.GameLoop;
import com.openggf.audio.presentation.AudioPresentationSnapshot;
import com.openggf.audio.presentation.PresentationMode;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.game.BonusStageType;
import com.openggf.game.GameMode;
import com.openggf.game.GameServices;
import com.openggf.game.sonic3k.audio.Sonic3kAudioProfile;
import com.openggf.game.sonic3k.audio.Sonic3kAudioRules;
import com.openggf.game.sonic3k.audio.Sonic3kMusic;
import com.openggf.game.sonic3k.objects.GumballItemObjectInstance;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.tools.HeadlessGameBoot;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@RequiresRom(SonicGame.SONIC_3K)
class TestS3kBonusStageMusic {
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void exitFadeAndActMusicLeaveEveryJingleSampleIntact(boolean sonic3Music) throws IOException {
        var control = AudioManagerInternalAccess.createDeviceFreePresentation();
        var exit = AudioManagerInternalAccess.createDeviceFreePresentation();
        try {
            for (var audio : List.of(control, exit)) {
                AudioManagerInternalAccess.installMatchedSource(audio, GameServices.rom().getRom(),
                        sonic3Music ? Sonic3kAudioProfile.withSonic3Music() : new Sonic3kAudioProfile(),
                        Sonic3kAudioRules.RULES);
                audio.playMusic(Sonic3kMusic.GUMBALL.id);
                audio.presentFrame(PresentationMode.FORWARD);
                audio.playMusic(Sonic3kMusic.EXTRA_LIFE.id);
                audio.presentFrame(PresentationMode.FORWARD);
            }
            try (var uninterrupted = control.attachShadowCaptureForTesting(60);
                 var leaving = exit.attachShadowCaptureForTesting(60)) {
                var expected = new short[uninterrupted.maxStereoFramesPerPacket() * 2];
                var actual = new short[leaving.maxStereoFramesPerPacket() * 2];
                boolean audible = false;
                exit.fadeOutMusic();
                for (int i = 0; i < 360; i++) {
                    if (i == 1) exit.playMusic(Sonic3kMusic.HCZ1.id);
                    control.presentFrame(PresentationMode.FORWARD);
                    exit.presentFrame(PresentationMode.FORWARD);
                    int frames = uninterrupted.drainPresentationFrame(expected);
                    assertEquals(frames, leaving.drainPresentationFrame(actual));
                    assertArrayEquals(expected, actual, "jingle packet " + i);
                    for (int sample = 0; sample < frames * 2; sample++) {
                        audible |= expected[sample] != 0;
                    }
                    if (control.captureLogicalSnapshot().presentation().pendingRestore()) break;
                }
                assertTrue(audible, "the control must contain sound");
                assertTrue(control.captureLogicalSnapshot().presentation().pendingRestore());
            }

            // A title request arriving on the restore pass also waits one pass.
            control.playMusic(Sonic3kMusic.HCZ1.id);
            assertExitMusic(control);

            // Rewinding to E2 FF must also restore the handoff, even after
            // the forward pass has consumed the original restore command.
            var endOfJingle = exit.captureLogicalSnapshot();
            assertTrue(endOfJingle.presentation().pendingRestore());
            assertExitMusic(exit);
            exit.restoreLogicalSnapshot(endOfJingle);
            assertExitMusic(exit);
        } finally {
            exit.destroy();
            control.destroy();
        }
    }

    private static void assertExitMusic(AudioManager exit) {
        exit.presentFrame(PresentationMode.FORWARD);
        assertMusic(Sonic3kMusic.GUMBALL, exit.captureLogicalSnapshot().presentation());
        exit.presentFrame(PresentationMode.FORWARD);
        assertMusic(Sonic3kMusic.HCZ1, exit.captureLogicalSnapshot().presentation());
    }

    @Test
    void oneUpFinishesAcrossBothGumballTitleCards() throws Exception {
        GameServices.graphics().initHeadless();
        var config = GameServices.configuration();
        boolean previous = config.getBoolean(SonicConfiguration.AUDIO_ENABLED);
        config.setConfigValue(SonicConfiguration.AUDIO_ENABLED, true);
        try (var boot = new HeadlessGameBoot(320, 224)) {
            var loop = boot.boot(RomTestUtils.ensureSonic3kRomAvailable().toPath(), 1, 0);
            step(loop);
            awaitMode(loop, GameMode.LEVEL);
            assertMusic(Sonic3kMusic.HCZ1, musicState());

            GameServices.audio().playMusic(GameMusic.EXTRA_LIFE);
            step(loop);
            GameServices.level().requestBonusStageEntry(BonusStageType.GUMBALL);
            checkTransition(loop, Sonic3kMusic.HCZ1, Sonic3kMusic.GUMBALL);
            awaitMode(loop, GameMode.BONUS_STAGE);

            // Put an ejected life ball in reach and let its normal object pass award it.
            var player = GameServices.camera().getFocusedSprite();
            int lives = GameServices.gameState().getLives();
            var ball = new ObjectSpawn(player.getCentreX(), player.getCentreY(), 0xEB, 0, 0, false, 0);
            GameServices.level().getObjectManager().addDynamicObject(new GumballItemObjectInstance(ball, 0, true));
            step(loop);
            assertEquals(lives + 1, GameServices.gameState().getLives());
            GameServices.bonusStage().requestExit();
            checkTransition(loop, Sonic3kMusic.GUMBALL, Sonic3kMusic.HCZ1);
            awaitMode(loop, GameMode.LEVEL);
        } finally {
            config.setConfigValue(SonicConfiguration.AUDIO_ENABLED, previous);
        }
    }

    private static void checkTransition(GameLoop loop, Sonic3kMusic source, Sonic3kMusic destination) {
        assertMusic(Sonic3kMusic.EXTRA_LIFE, musicState());
        boolean sawTitle = false;
        for (int i = 0; i < 360; i++) {
            step(loop);
            sawTitle |= loop.getCurrentGameMode() == GameMode.TITLE_CARD;
            var state = musicState();
            assertEquals(0, state.smpsLogical().fadeOutTimeout(), "Level's fade must leave the jingle alone");
            if (state.pendingRestore()) {
                assertTrue(sawTitle, "the jingle should reach its own end after the title card starts");
                // zUpdateMusic (Sound/Z80 Sound Driver.asm:662-716) skips
                // dispatch on the restore pass and reads the song on the next.
                step(loop);
                assertMusic(source, musicState());
                step(loop);
                assertMusic(destination, musicState());
                return;
            }
            assertMusic(Sonic3kMusic.EXTRA_LIFE, state);
        }
        fail("The one-up never reached its fade-to-previous command");
    }

    private static AudioPresentationSnapshot musicState() {
        return GameServices.audio().captureLogicalSnapshot().presentation();
    }

    private static void assertMusic(Sonic3kMusic expected, AudioPresentationSnapshot state) {
        assertEquals(expected.id, state.activeMusic().musicId());
        var music = state.smpsLogical().sequencers().stream().filter(track -> !track.sfx()).findFirst();
        assertTrue(music.isPresent(), "no music sequencer for " + expected);
        assertEquals(expected.id, music.get().source().id());
    }

    private static void awaitMode(GameLoop loop, GameMode mode) {
        for (int i = 0; i < 600 && loop.getCurrentGameMode() != mode; i++) step(loop);
        assertEquals(mode, loop.getCurrentGameMode());
    }

    private static void step(GameLoop loop) {
        loop.step();
        Engine.presentOuterAudioFrame(loop, false, false);
    }
}
