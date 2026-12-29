package com.openggf;

import com.openggf.audio.AudioRequestObserver;
import com.openggf.control.InputHandler;
import com.openggf.game.CheckpointState;
import com.openggf.game.GameMode;
import com.openggf.game.GameServices;
import com.openggf.game.sonic3k.audio.Sonic3kMusic;
import com.openggf.level.BigRingReturnState;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.tests.HeadlessTestFixture;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.ArrayList;
import java.util.List;
import java.util.OptionalInt;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Angel Island's third star post is past the fire but before the miniboss, so act 1's tune is
 * still playing there. loc_61FC (sonic3k.asm:7705-7718) keeps it when a death restarts the act.
 */
@RequiresRom(SonicGame.SONIC_3K)
class TestAiz2StarPostMusic {
    @ParameterizedTest
    @CsvSource({"2, AIZ2", "3, AIZ1", "4, AIZ2"})
    void aDeathRestartsTheTunePlayingAtThatPost(int post, Sonic3kMusic expected) throws Exception {
        HeadlessTestFixture.builder().withZoneAndAct(0, 1).build();
        var loop = new GameLoop(new InputHandler());
        loop.setGameMode(GameMode.LEVEL);
        for (int i = 0; i < 4; i++) loop.step();
        var player = (AbstractPlayableSprite) GameServices.camera().getFocusedSprite();
        checkpoint().saveCheckpoint(post, player.getCentreX(), player.getCentreY(), false);
        var before = GameServices.level().getLevelGamestate();
        var played = new ArrayList<Integer>();
        GameServices.audio().setRequestObserver((kind, id) -> {
            if (kind == AudioRequestObserver.RequestClass.MUSIC) played.add(id);
        });
        try {
            assertTrue(player.applyCrushDeath());
            for (int i = 0; i < 900 && GameServices.level().getLevelGamestate() == before; i++) loop.step();
            for (int i = 0; i < 4; i++) loop.step();
        } finally {
            GameServices.audio().setRequestObserver(AudioRequestObserver.NONE);
        }

        assertNotSame(before, GameServices.level().getLevelGamestate(), "the death reloads the act");
        assertEquals(List.of(expected.id), played);
        assertEquals(expected.id, GameServices.level().getCurrentLevelMusicId(), "and it resumes after a power-up");
    }

    /** The special stage sets bit 7 of Last_star_post_hit (sonic3k.asm:12157), so post 3 no longer matches. */
    @Test
    void aSpecialStageReturnStartsActTwosTune() throws Exception {
        HeadlessTestFixture.builder().withZoneAndAct(0, 1).build();
        checkpoint().saveCheckpoint(3, 0x400, 0x400, false);
        GameServices.level().saveBigRingReturn(new BigRingReturnState(
                0x400, 0x400, 0x380, 0x380, 12, (byte) 0xC, (byte) 0xD, 0x590, 0, 0));

        assertEquals(OptionalInt.of(Sonic3kMusic.AIZ2.id), GameServices.level().prepareCurrentLevelMusic());
    }

    private static CheckpointState checkpoint() {
        return assertInstanceOf(CheckpointState.class, GameServices.level().getCheckpointState());
    }
}
