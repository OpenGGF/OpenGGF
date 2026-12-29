package com.openggf;

import com.openggf.audio.AudioRequestObserver;
import com.openggf.control.InputHandler;
import com.openggf.game.BonusStageType;
import com.openggf.game.CheckpointState;
import com.openggf.game.GameMode;
import com.openggf.game.GameServices;
import com.openggf.game.PlayerCharacter;
import com.openggf.game.session.SessionManager;
import com.openggf.game.sonic3k.audio.Sonic3kMusic;
import com.openggf.game.sonic3k.objects.S3kResultsScreenObjectInstance;
import com.openggf.level.BigRingReturnState;
import com.openggf.level.objects.ObjectConstructionContext;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.tests.HeadlessTestFixture;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;

import static com.openggf.game.sonic3k.audio.Sonic3kMusic.*;
import static org.junit.jupiter.api.Assertions.*;

@RequiresRom(SonicGame.SONIC_3K)
class TestAiz2StarPostMusic {
    private GameLoop loop;
    private AbstractPlayableSprite player;
    private final List<Integer> music = new ArrayList<>();

    private void enter(int act) throws Exception {
        var builder = HeadlessTestFixture.builder().withZoneAndAct(0, act);
        if (act == 0) {
            // Start in Fire Breath's arena and let the fire change the layout.
            builder.withSkippedZoneIntro().startPosition((short) 0x2FB8, (short) 0x36B).startPositionIsCentre();
        }
        player = builder.build().sprite();
        loop = new GameLoop(new InputHandler());
        loop.setGameMode(GameMode.LEVEL);
        for (int i = 0; i < 4; i++) loop.step();
        GameServices.audio().setRequestObserver((kind, id) -> {
            if (kind == AudioRequestObserver.RequestClass.MUSIC) music.add(id);
        });
    }

    @AfterEach void detach() { GameServices.audio().setRequestObserver(AudioRequestObserver.NONE); }

    @ParameterizedTest
    @CsvSource({"2, AIZ2", "3, AIZ1", "4, AIZ2"})
    void touchingAPostDoesNotChangeMusicUntilDeath(int post, Sonic3kMusic restart) throws Exception {
        enter(1);
        savePost(post);
        checkResumes(AIZ2);
        dieAndRestart(restart);
    }

    @Test void specialStageReturnSetsTheHighBitForOneLoad() throws Exception {
        enter(1);
        savePost(3);
        int x = player.getCentreX(), y = player.getCentreY();
        var camera = GameServices.camera();
        GameServices.level().saveBigRingReturn(new BigRingReturnState(x, y, camera.getX(), camera.getY(),
                0, (byte) 12, (byte) 13, camera.getMaxY(), 0, 0, 0, 1, 3, 3, x, y, camera.getX(), camera.getY()));
        loop.setGameMode(GameMode.SPECIAL_STAGE_RESULTS);
        SpecialStageLifecycleTestAccess.owner(loop).doExitResultsScreen();
        finishReturn(AIZ2);
        assertFalse(GameServices.level().hasBigRingReturn());
        dieAndRestart(AIZ1);
    }

    @Test void bonusStageRestoresThePostForSuccessiveDeaths() throws Exception {
        enter(1);
        savePost(3);
        BonusStageSessionTestAccess.enter(loop, BonusStageType.GUMBALL);
        advanceUntil(() -> loop.getCurrentGameMode() == GameMode.BONUS_STAGE);
        music.clear();
        BonusStageSessionTestAccess.exit(loop);
        finishReturn(AIZ1);
        dieAndRestart(AIZ1);
        dieAndRestart(AIZ1);
    }

    @Test void actTwoTitleReplacesTheFireMusicAndRetiresThePost() throws Exception {
        enter(0);
        var level = GameServices.level();
        // AIZMinibossCutscene_End (sonic3k.asm:136961-136966) ends the
        // miniboss music after the layout has already changed.
        advanceUntil(() -> level.getCurrentAct() == 1 && music.contains(AIZ1.id));
        assertEquals(0, level.getApparentAct());
        var objects = level.getObjectManager();
        var services = objects.getObjectServices();
        checkResumes(AIZ1);
        savePost(3);
        objects.addDynamicObject(ObjectConstructionContext.construct(services,
                () -> new S3kResultsScreenObjectInstance(PlayerCharacter.SONIC_ALONE, 0)));
        var rewind = SessionManager.getCurrentGameplayMode().getRewindRegistry();
        var beforeResults = rewind.capture();
        advanceUntil(() -> level.getApparentAct() == 1 && music.contains(AIZ2.id));
        assertFalse(checkpoint().isActive());
        rewind.restore(beforeResults);
        assertEquals(3, checkpoint().getLastCheckpointIndex());
        assertEquals(AIZ1.id, level.getCurrentLevelMusicId());
        music.clear();
        advanceUntil(() -> level.getApparentAct() == 1 && music.contains(AIZ2.id));
        assertFalse(checkpoint().isActive(), "the act 2 title clears the post");
        checkResumes(AIZ2);
        dieAndRestart(AIZ2);
        assertEquals(0x18A0, player.getCentreX(), "Sonic_Start_Locations, AIZ2");
    }

    private void savePost(int index) {
        checkpoint().saveCheckpoint(index, player.getCentreX(), player.getCentreY(), false);
    }

    private void finishReturn(Sonic3kMusic expected) throws Exception {
        advanceUntil(this::playing);
        assertEquals(3, checkpoint().getStarPostActivationMark());
        assertEquals(List.of(expected.id), music);
        checkResumes(expected);
    }

    private boolean playing() {
        return loop.getCurrentGameMode() == GameMode.LEVEL && !GameServices.level().hasPendingFreshLevelTransitionBoundary();
    }

    private void dieAndRestart(Sonic3kMusic expected) throws Exception {
        var before = GameServices.level().getLevelGamestate();
        music.clear();
        assertTrue(player.applyCrushDeath());
        advanceUntil(() -> GameServices.level().getLevelGamestate() != before && playing());
        assertEquals(List.of(expected.id), music);
        checkResumes(expected);
    }

    private void checkResumes(Sonic3kMusic expected) throws Exception {
        player.giveInvincibility(1);
        music.clear();
        advanceUntil(() -> player.getInvincibleFrames() == 0);
        assertEquals(List.of(expected.id), music, "invincibility ended");
        var air = player.getDrowningController();
        air.setRemainingAirFromFixedCountdown(12);
        air.performFixedCountdownAirEvent(true);
        music.clear();
        air.replenishAir();
        assertEquals(List.of(expected.id), music, "air replenished");
    }

    private void advanceUntil(BooleanSupplier done) throws Exception {
        for (int i = 0; i < 1500 && !done.getAsBoolean(); i++) loop.step();
        assertTrue(done.getAsBoolean(), () -> loop.getCurrentGameMode() + " music " + music);
    }

    private static CheckpointState checkpoint() {
        return (CheckpointState) GameServices.level().getCheckpointState();
    }
}
