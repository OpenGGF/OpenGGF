package com.openggf.game;

import com.openggf.audio.AudioRequestObserver;
import com.openggf.audio.NullAudioBackend;
import com.openggf.data.Rom;
import com.openggf.game.sonic1.Sonic1GameModule;
import com.openggf.game.sonic1.audio.Sonic1Music;
import com.openggf.game.patch.PatchContext;
import com.openggf.game.sonic2.Sonic2GameModule;
import com.openggf.game.sonic2.audio.Sonic2Music;
import com.openggf.game.sonic2.competition.Sonic2CompetitionPlayerState;
import com.openggf.game.sonic2.kis2.Kis2GamePatch;
import com.openggf.game.sonic3k.audio.Sonic3kMusic;
import com.openggf.tests.SingletonResetExtension;
import com.openggf.tests.TestEnvironment;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.util.ArrayList;
import java.util.List;

import static com.openggf.audio.AudioTestSupport.installAudio;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.mockito.Mockito.mock;

@ExtendWith(SingletonResetExtension.class)
class TestCampaignScoreLives {
    @Test
    @RequiresRom(SonicGame.SONIC_2)
    void sonic2CampaignAwardsScoreLivesAndCompetitionKeepsItsOwnBank() {
        assertCampaignScoreLives(Sonic2Music.EXTRA_LIFE.id);
        assertScoreCap(GameServices.gameState());

        var first = new Sonic2CompetitionPlayerState().gameState();
        var second = new Sonic2CompetitionPlayerState().gameState();
        first.addScore(50_000);
        first.addScore(50_000);
        second.addScore(50_000);
        assertEquals(5, first.getLives());
        assertEquals(4, second.getLives());
    }

    @Test
    @RequiresRom(SonicGame.SONIC_2)
    void knucklesInSonic2AwardsScoreLivesAndCapsScore() {
        var module = new Kis2GamePatch().apply(new Sonic2GameModule(), mock(PatchContext.class));
        TestEnvironment.configureGameModuleFixture(module);
        assertCampaignScoreLives(Sonic2Music.EXTRA_LIFE.id);
        assertScoreCap(GameServices.gameState());
    }

    @Test
    @RequiresRom(SonicGame.SONIC_1)
    void sonic1DomesticRev01AwardsScoreLivesAndRetainsThresholdOnContinue() {
        installSonic1(TestEnvironment.currentRom(), false);
        assertCampaignScoreLives(Sonic1Music.EXTRA_LIFE.id);
        var game = GameServices.gameState();
        game.addContinue();
        assertTrue(game.consumeContinue());
        game.addScore(100_000);
        assertEquals(3, game.getLives());
        game.addScore(50_000);
        assertEquals(4, game.getLives());
        assertScoreCap(game);
    }

    @Test
    @RequiresRom(SonicGame.SONIC_1)
    void sonic1OverseasRev01AndDomesticRev00KeepTheirNoAwardBranches() throws Exception {
        installSonic1(TestEnvironment.currentRom(), true);
        assertSonic1NoAward();

        String rev00Path = System.getProperty("sonic1.rev00.rom.path");
        assumeTrue(rev00Path != null, "verified REV00 ROM required");
        try (var rom = new Rom()) {
            assertTrue(rom.open(rev00Path));
            installSonic1(rom, false);
            assertSonic1NoAward();
        }
    }

    private static void installSonic1(Rom rom, boolean overseasConsole) {
        var module = new Sonic1GameModule(overseasConsole);
        module.bindRetailRom(rom);
        TestEnvironment.configureGameModuleFixture(module);
    }

    private static void assertSonic1NoAward() {
        var game = GameServices.gameState();
        game.addScore(50_000);
        game.addScore(50_000);
        assertEquals(3, game.getLives());
        assertScoreCap(game);
    }

    private static void assertScoreCap(GameStateManager game) {
        game.addScore(Integer.MAX_VALUE);
        assertEquals(9_999_990, game.getScore());
    }

    @Test
    @RequiresRom(SonicGame.SONIC_2)
    void rewindRestoresThresholdAndContinueResetsIt() {
        var game = GameServices.gameState();
        var registry = TestEnvironment.activeGameplayMode().getRewindRegistry();
        game.addScore(49_990);
        var before = registry.capture();
        game.addScore(10);
        registry.restore(before);
        game.addScore(10);
        assertEquals(4, game.getLives(), "the restored score threshold can award a life again");

        game.addContinue();
        assertTrue(game.consumeContinue());
        game.addScore(50_000);
        assertEquals(4, game.getLives(), "the continue restarts the score and its threshold");
    }

    @Test
    @RequiresRom(SonicGame.SONIC_2)
    void largeAdditionAdvancesOneThresholdPerAddPointsCall() {
        var game = GameServices.gameState();
        game.addScore(110_000);
        assertEquals(4, game.getLives());
        game.addScore(10);
        assertEquals(5, game.getLives());
        game.addScore(10);
        assertEquals(5, game.getLives());
    }

    @Test
    @RequiresRom(SonicGame.SONIC_3K)
    void sonic3kCapsScoreAndAwardsScoreLives() {
        var game = GameServices.gameState();
        assertScoreCap(game);
        game.resetSession();
        assertCampaignScoreLives(Sonic3kMusic.EXTRA_LIFE.id);
    }

    private static void assertCampaignScoreLives(int extraLifeCue) {
        var audio = GameServices.audio();
        audio.setBackend(new NullAudioBackend());
        var profile = GameServices.module().getAudioProfile();
        installAudio(audio, profile);
        var jingles = new ArrayList<Integer>();
        audio.setRequestObserver((type, id) -> {
            if (type == AudioRequestObserver.RequestClass.MUSIC) jingles.add(id);
        });
        try {
            var game = GameServices.gameState();
            NativeGameStateOps.restoreLives(game, 254);
            game.addScore(49_990);
            assertEquals(254, game.getLives());
            game.addScore(10);
            assertEquals(255, game.getLives());
            game.resetForLevel();
            game.addScore(49_990);
            assertEquals(255, game.getLives());
            game.addScore(10);
            assertEquals(0, game.getLives());
            assertEquals(List.of(extraLifeCue, extraLifeCue), jingles);
        } finally {
            audio.setRequestObserver(null);
        }
    }
}
