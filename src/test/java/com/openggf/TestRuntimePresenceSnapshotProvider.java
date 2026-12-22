package com.openggf;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.control.LogicalInputSnapshot;
import com.openggf.control.PlayerInputState;
import com.openggf.data.Rom;
import com.openggf.game.BonusStageType;
import com.openggf.game.EmeraldRewardKind;
import com.openggf.game.GameMode;
import com.openggf.game.GameModule;
import com.openggf.game.GameServices;
import com.openggf.game.LevelGamestate;
import com.openggf.game.SpecialStageProvider;
import com.openggf.game.SpecialStageStartupPolicy;
import com.openggf.game.nativemenu.NativeMenuScreen;
import com.openggf.game.session.SessionManager;
import com.openggf.game.sonic2.Sonic2GameModule;
import com.openggf.game.sonic2.competition.Sonic2CompetitionHost;
import com.openggf.game.sonic2.competition.Sonic2CompetitionScreen;
import com.openggf.game.sonic2.competition.Sonic2CompetitionSession;
import com.openggf.game.sonic3k.Sonic3kGameModule;
import com.openggf.game.soniccd.SonicCdGameModule;
import com.openggf.integration.presence.PresenceFormatter;
import com.openggf.integration.presence.PresencePayload;
import com.openggf.integration.presence.RuntimePresenceSnapshotProvider;
import com.openggf.tests.SingletonResetExtension;
import com.openggf.tests.TestEnvironment;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(SingletonResetExtension.class)
class TestRuntimePresenceSnapshotProvider {
    private final PresenceFormatter formatter = new PresenceFormatter();
    private GameLoop loop;
    private RuntimePresenceSnapshotProvider presence;
    private NativeMenuScreen screen;

    private void start(GameModule module) {
        SessionManager.openGameplaySession(module);
        var context = TestEnvironment.activeGameplayMode();
        context.getWorldSession().setApparentAct(1);
        var level = new LevelGamestate();
        level.setTimerFrames(4980);
        context.getLevelManager().resetLevelGamestate(level);
        var config = mock(SonicConfigurationService.class);
        when(config.getString(SonicConfiguration.MAIN_CHARACTER_CODE)).thenReturn("sonic");
        when(config.getString(SonicConfiguration.SIDEKICK_CHARACTER_CODE)).thenReturn("tails");
        loop = new GameLoop() {
            @Override NativeMenuScreen getNativeMenuScreen() { return screen; }
        };
        presence = new RuntimePresenceSnapshotProvider(loop, config);
    }

    @AfterEach
    void tearDown() {
        if (loop != null) loop.closePresence();
        SessionManager.clear();
    }

    private PresencePayload activity() {
        return formatter.format(presence.capture(), true, true);
    }

    @Test
    void retryAndResultsShowThePlayedLayoutEvenWhenTheEntryCursorAndResetProviderDiffer() {
        var provider = mock(SpecialStageProvider.class);
        when(provider.hasSpecialStages()).thenReturn(true);
        when(provider.consumeStageIndexForEntry(any())).thenReturn(4);
        when(provider.isInitialized()).thenReturn(true);
        when(provider.getCurrentStage()).thenReturn(4);
        start(new Sonic3kGameModule() {
            @Override public SpecialStageProvider getSpecialStageProvider() { return provider; }
        });
        var level = activity();
        assertEquals("ANGEL ISLAND Act 2 as Sonic & Tails - 1:23", level.state());

        loop.enterSpecialStage();
        assertEquals(0, loop.recordedSpecialStageIdentity(GameMode.SPECIAL_STAGE));
        var playing = presence.capture();
        assertEquals(new PresencePayload("OpenGGF - Sonic 3 & Knuckles", "Special Stage 5 as Sonic & Tails"),
                formatter.format(playing, true, true));
        assertEquals("Sonic & Tails", formatter.format(playing, true, false).state());
        assertEquals(0, playing.timerFrames());

        GameServices.fade().holdWhite();
        SpecialStageLifecycleTestAccess.owner(loop).enterResultsScreen(false);
        when(provider.getCurrentStage()).thenReturn(0);
        var results = presence.capture();
        assertFalse(playing.sameExceptTimer(results));
        assertEquals("Special Stage 5 Results as Sonic & Tails", activity().state());
        assertEquals("Sonic & Tails", formatter.format(results, true, false).state());
        loop.setGameMode(GameMode.TITLE_CARD);
        assertEquals(level, activity());
    }

    @Test
    void superEmeraldStagesAreDistinctFromTheSameNumberInTheFirstSet() {
        start(new Sonic3kGameModule());
        var provider = mock(SpecialStageProvider.class);
        when(provider.isInitialized()).thenReturn(true);
        SpecialStageLifecycleTestAccess.owner(loop).doEnterSpecialStage(provider, 0, false,
                SpecialStageStartupPolicy.FAST, EmeraldRewardKind.SUPER_EMERALD);
        assertEquals("Special Stage 1 (Super Emerald) as Sonic & Tails", activity().state());
    }

    @ParameterizedTest
    @CsvSource({"GUMBALL, Gumball Machine", "GLOWING_SPHERE, Glowing Spheres", "SLOT_MACHINE, Slot Machine"})
    void bonusTitleAndPlayUseTheActiveCoordinatorAndReturnToLevelDetails(BonusStageType type, String label)
            throws Exception {
        start(new Sonic3kGameModule());
        var level = activity();
        var bonus = GameServices.module().getBonusStageProvider();
        bonus.onEnter(type, null);
        SessionManager.getCurrentGameplayMode().setActiveBonusStageProvider(bonus);
        loop.enterBonusTitleCardAfterLevelLoadBoundary();
        var title = presence.capture();
        assertEquals("Bonus Stage (" + label + ") as Sonic & Tails", activity().state());
        assertEquals("Sonic & Tails", formatter.format(title, true, false).state());
        TitleCardLifecycleTestAccess.release(loop);
        assertEquals(GameMode.BONUS_STAGE, loop.getCurrentGameMode());
        assertEquals(title, presence.capture());
        bonus.onExit();
        loop.setGameMode(GameMode.TITLE_CARD);
        assertEquals(level, activity());
    }

    @Test
    void missingStageIdentityNeverFallsBackToTheCurrentLevelOrInventsStageOne() {
        start(new Sonic3kGameModule());
        loop.setGameMode(GameMode.SPECIAL_STAGE);
        assertEquals("Special Stage as Sonic & Tails", activity().state());
        loop.setGameMode(GameMode.BONUS_STAGE);
        assertEquals("Bonus Stage as Sonic & Tails", activity().state());
    }

    @Test
    void cdSpecialStageUsesTheGameTitleAndOneBasedStageNumber() {
        start(new SonicCdGameModule());
        var provider = mock(SpecialStageProvider.class);
        when(provider.isInitialized()).thenReturn(true);
        when(provider.getCurrentStage()).thenReturn(7);
        loop.doEnterSpecialStage(provider, 7, false);
        assertEquals("OpenGGF - Sonic CD", activity().details());
        assertTrue(activity().state().startsWith("Special Stage 8 as "));
    }

    @Test
    void competitiveHalfpipeAndResultsBelongToTheTwoPlayers() {
        start(new Sonic2GameModule());
        var session = new Sonic2CompetitionSession();
        screen = new Sonic2CompetitionScreen(session, mock(Sonic2CompetitionHost.class), null, mock(Rom.class));
        var selectSpecial = PlayerInputState.of(10, 10, 0, 0, true, true);
        session.updateMenu(LogicalInputSnapshot.ofPlayers(selectSpecial, PlayerInputState.neutral()), true);
        loop.setGameMode(screen.mode());
        assertEquals(new PresencePayload("OpenGGF - Sonic 2", "2P Special Stage 5"), activity());
        session.completeSpecialStage();
        loop.setGameMode(screen.mode());
        assertEquals("2P Special Stage 5 Results", activity().state());
        assertTrue(formatter.format(presence.capture(), true, false).state().isBlank());
    }
}
