package com.openggf.game.crackers;

import com.openggf.control.InputActionMasks;
import com.openggf.control.PlayerInputState;
import com.openggf.data.RomByteReader;
import org.junit.jupiter.api.Test;

import java.io.IOException;

import static com.openggf.game.crackers.CrackersGame.*;
import static com.openggf.game.crackers.CrackersGame.Mode.*;
import static org.junit.jupiter.api.Assertions.*;

class TestCrackersGame {
    private static CrackersGame blankCartridge() throws IOException {
        var rom = TestCrackersSession.dotImage();
        // The logo has 256 groups of eight zero literals. Only the first
        // three columns of the synthetic selector have attractions.
        rom.putShort(0x6FA2, (short) 255);
        for (int i = 0; i < 3; i++) rom.putShort(0x8FB6 + i * 2, (short) 5);
        return new CrackersGame(TestCrackersSession.image(rom));
    }

    @Test void artTokensOverlapAndUseTheWidthInTheHeader() throws IOException {
        for (int width = 1; width <= 4; width++) {
            byte[] stream = {(byte) ((4 - width) << 6), 0, 0x20, 1, 2, (byte) ((1 << width) + 1), 3, 4, 5, 6, 7};
            var reader = RomByteReader.fromBytes(stream);
            byte[] bytes = new byte[10];
            assertEquals(10, CrackersArtReader.read(reader, 0, bytes));
            assertArrayEquals(new byte[]{1, 2, 1, 2, 1, 3, 4, 5, 6, 7}, bytes);
            assertThrows(IOException.class, () -> CrackersArtReader.read(reader, 0, new byte[9]));
            assertThrows(IOException.class, () -> CrackersArtReader.read(reader, 1, bytes));
            stream[2] = (byte) 0x80;
            assertThrows(IOException.class, () -> CrackersArtReader.read(RomByteReader.fromBytes(stream), 0, bytes));
        }
    }

    private void tap(CrackersGame game, int buttons) throws IOException {
        game.step(buttons, 0);
        game.step(0, 0);
    }

    @Test void heldStartDoesNotSkipTheTitleAndOptionSendsCommandsOnlyOnNewPresses() throws IOException {
        var game = blankCartridge();
        assertEquals(0xE1, game.takeSound());
        for (int i = 0; i < 20; i++) game.step(START, 0);
        assertEquals(TITLE, game.mode());
        tap(game, BUTTON_DOWN);
        tap(game, BUTTON_DOWN);
        tap(game, START);
        assertEquals(SOUND_TEST, game.mode());
        game.step(BUTTON_RIGHT | C, 0);
        assertEquals(0x81, game.takeSound());
        game.step(BUTTON_RIGHT | C, 0);
        assertEquals(-1, game.takeSound());
        tap(game, BUTTON_UP);
        tap(game, A);
        assertEquals(0x71, game.takeSound());
        tap(game, START);
        assertEquals(TITLE, game.mode());
        assertEquals(0xE0, game.takeSound());
    }

    @Test void emptySlotsAreEscapableAndTheSameSelectorCanEnterARealStage() throws IOException {
        var game = blankCartridge();
        for (int i = 0; i < 220; i++) game.step(0, 0);
        assertEquals(TITLE, game.mode());
        for (int i = 0; i < 3; i++) tap(game, BUTTON_DOWN);
        tap(game, START);
        assertEquals(SELECT, game.mode());
        tap(game, BUTTON_RIGHT);
        tap(game, BUTTON_RIGHT);
        tap(game, BUTTON_UP);
        assertTrue(game.emptySlot());
        tap(game, START);
        assertEquals(SELECT, game.mode());
        tap(game, B);
        assertEquals(TITLE, game.mode());
        tap(game, START);
        tap(game, BUTTON_UP);
        tap(game, START);
        assertEquals(Stage.SPEED_SLIDER, game.stage());
        assertEquals(CARD, game.mode());
        // tap has already advanced the first pair of rows. Finishing
        // the sweep and polling players each have a distinct wait.
        for (int i = 1; i < 64; i++) game.step(0, 0);
        assertFalse(game.awaitingStart());
        game.step(0, 0);
        assertTrue(game.awaitingStart());
        assertEquals(0x81, game.takeSound());
        tap(game, START);
        for (int i = 0; i < 68; i++) game.step(0, 0);
        assertEquals(PLAY, game.mode());
        game.step(START | A | B | C, 0);
        assertEquals(LOGO, game.mode());
    }

    @Test void fieldWalksDelayThePartnerButPausedMovementCarriesBoth() throws IOException {
        var image = TestCrackersSession.image(TestCrackersSession.dotImage());
        var field = new CrackersField(image, false, true);
        for (int i = 0; i < 16; i++) field.step(BUTTON_RIGHT | BUTTON_DOWN, 0, false, (i & 1) != 0);
        assertEquals(144, field.first.x >> 16);
        assertEquals(144, field.first.y >> 16);
        assertEquals(176, field.second.x >> 16);
        assertEquals(112, field.second.y >> 16);
        field.step(A, 0, false, false);
        assertEquals(176, field.second.x >> 16, "the held action stops the delayed partner");
        field.step(0, 0, false, true);
        assertEquals(178, field.second.x >> 16);
        assertEquals(114, field.second.y >> 16);
        var saved = new CrackersField(field);
        field.step(BUTTON_UP, 0, true, false);
        assertEquals(140, field.first.y >> 16);
        assertEquals(110, field.second.y >> 16);
        saved.step(0, 0, false, false);
        assertEquals(144, saved.first.y >> 16);
        assertEquals(116, saved.second.y >> 16);
    }

    @Test void rainbowPauseOffersBothResumeAndTheSpeedSliderExit() throws IOException {
        var game = blankCartridge();
        for (int i = 0; i < 220; i++) game.step(0, 0);
        for (int i = 0; i < 3; i++) tap(game, BUTTON_DOWN);
        tap(game, START);
        tap(game, START);
        assertEquals(FIELD, game.mode());
        tap(game, START);
        assertTrue(game.paused());
        tap(game, START);
        assertFalse(game.paused());
        tap(game, A);
        assertEquals(FIELD, game.mode());
        tap(game, START);
        tap(game, C);
        assertEquals(CARD, game.mode());
        assertEquals(Stage.SPEED_SLIDER, game.stage());
    }

    @Test void rewindCanLandDuringThePauseArtRestoreWithoutConsumingAnotherPress() throws IOException {
        var game = blankCartridge();
        game.start(Stage.SPEED_SLIDER, false);
        var none = PlayerInputState.neutral();
        var start = new PlayerInputState(0, 0, 0, 0, true, false);
        try (var playback = new CrackersPlayback(game, 0, ignored -> fail(), 1)) {
            playback.step(start, none);
            for (int i = 0; i < 4; i++) playback.step(none, none);
            assertTrue(game.paused());
            playback.step(start, none);
            for (int i = 0; i < 4; i++) playback.step(none, none);
            assertEquals(PLAY, game.mode());
            // The tenth display is also a keyframe. The restore is
            // pending there. Its continuation uses the preceding poll.
            for (int branch = 0; branch < 2; branch++) {
                playback.step(start, none);
                assertFalse(game.paused());
                playback.step(start, none);
                assertTrue(game.paused());
                assertTrue(playback.rewind());
                assertTrue(playback.rewind());
            }
            assertTrue(playback.rewind());
            playback.step(start, none);
            assertTrue(game.paused(), "Start on the last closing poll must be accepted");
        }
    }

    @Test void liveHistoryRestoresMenuCommandsAndBranchesFromHeldPads() throws IOException {
        var game = blankCartridge();
        var none = PlayerInputState.neutral();
        try (var playback = new CrackersPlayback(game, 0, ignored -> fail(), 1)) {
            for (int i = 0; i < 230; i++) playback.step(none, none);
            var down = new PlayerInputState(BUTTON_DOWN, 0, 0, 0, false, false);
            var start = new PlayerInputState(0, 0, 0, 0, true, false);
            playback.step(down, none);
            playback.step(none, none);
            playback.step(down, none);
            playback.step(start, none);
            assertEquals(SOUND_TEST, game.mode());
            assertTrue(playback.rewind());
            assertEquals(TITLE, game.mode());
            playback.step(down, none);
            playback.step(start, none);
            assertEquals(SOUND_TEST, game.mode(), "holding Down on the new branch cannot move twice");
            assertTrue(playback.rewind());
            playback.step(none, none);
            playback.step(down, none);
            playback.step(start, none);
            assertEquals(SELECT, game.mode());
            int frames = 0;
            while (playback.rewind()) frames++;
            assertTrue(frames >= 60 && frames < 70);
            assertEquals(LOGO, game.mode());
        }
        assertEquals(BUTTON_LEFT | B | START, CrackersPlayback.pad(BUTTON_LEFT, InputActionMasks.ACTION_B, true));
    }
}
