package com.openggf.game;

import com.openggf.configuration.SonicConfigurationService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static com.openggf.game.TestMasterTitleHub.press;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The hub opens the guide once per run, keeps the old onboarding for session-less hubs, and lists it in Extras. */
class TestMasterTitleSetupGuide {
    @TempDir Path dir;

    private MasterTitleScreen hub(SonicConfigurationService config, SetupGuideSession session, boolean games) {
        var screen = new MasterTitleScreen(config);
        screen.setStateForTest(MasterTitleScreen.State.ACTIVE);
        if (games) screen.setRomAvailableForTest(MasterTitleScreen.GameEntry.SONIC_2, true);
        if (session != null) screen.setSetupGuideSession(session, -1);
        return screen;
    }

    @Test void aHubWithoutASessionKeepsTheEarlierStartupRule() {
        var config = SonicConfigurationService.createStandalone(dir);
        var empty = hub(config, null, false);
        empty.openStartupChildForTest();
        assertTrue(empty.onboardingOpenForTest(), "no games: Add your games, as before");
        assertNull(empty.setupGuideForTest());
        assertTrue(empty.extrasRowsForTest().isEmpty(), "no Extras entry without a session");
    }

    @Test void theGuideOpensOnItsOwnOncePerRunEvenWhenTheHubIsRebuilt() {
        var config = SonicConfigurationService.createStandalone(dir);
        var session = new SetupGuideSession(false);
        var first = hub(config, session, true);
        first.openStartupChildForTest();
        assertNotNull(first.setupGuideForTest());
        var rebuilt = hub(config, session, false);
        rebuilt.openStartupChildForTest();
        assertNull(rebuilt.setupGuideForTest(), "same run: never a second time");
        assertFalse(rebuilt.onboardingOpenForTest(), "and no second startup page of any kind");
    }

    @Test void aHubOpenedFromPlayNeverStartsTheGuideOverThePausedGame() {
        var config = SonicConfigurationService.createStandalone(dir);
        var session = new SetupGuideSession(false);
        var paused = hub(config, session, true);
        paused.setSuspendedGame(new MasterTitleEntry.Suspended(new MasterTitleEntry.Stock(MasterTitleScreen.GameEntry.SONIC_2),
                "Emerald Hill Zone, Act 1", true), 2, 2, new byte[16]);
        paused.openStartupChildForTest();
        assertNull(paused.setupGuideForTest());
        assertFalse(session.automaticOpenUsed(), "the run's one automatic opening is still available");
        var later = hub(config, session, true);
        later.openStartupChildForTest();
        assertNotNull(later.setupGuideForTest(), "the next hub without a paused game may open it");
    }

    @Test void aSettledGuideLeavesTheEarlierRuleInPlace() throws Exception {
        var config = SonicConfigurationService.createStandalone(dir);
        SetupGuidePreset.skip(config);
        var hub = hub(config, new SetupGuideSession(true), false);
        hub.openStartupChildForTest();
        assertNull(hub.setupGuideForTest());
        assertTrue(hub.onboardingOpenForTest(), "skipped with no games: Add your games still helps");
    }

    @Test void extrasListsTheGuideLastAndOpensItAsAReentry() throws Exception {
        var config = SonicConfigurationService.createStandalone(dir);
        SetupGuidePreset.skip(config);
        var hub = hub(config, new SetupGuideSession(false), true);
        hub.setTitleEntries(List.of("Time Attack"), (games, index) -> { });
        List<String> rows = hub.extrasRowsForTest();
        assertEquals(2, rows.size());
        assertEquals("Time Attack", rows.getFirst());
        hub.openExtrasRowForTest(1);
        assertNotNull(hub.setupGuideForTest(), "Extras opens the guide whatever its saved state");
        assertTrue(hub.setupGuideForTest().offersKeep(), "a re-entry offers Keep my settings");
    }

    @Test void raceOnlineEnablesTheInstalledCardAndOpensBrowseInOnePress() {
        var config = SonicConfigurationService.createStandalone(dir);
        var stock = new MasterTitleEntry.Stock(MasterTitleScreen.GameEntry.SONIC_2);
        var disabled = onlineCard(false);
        var enabled = onlineCard(true);
        var cues = new ArrayList<MasterTitleScreen.AudioCue>();
        var hub = new MasterTitleScreen(config, new com.openggf.game.launch.LaunchProfileStore(config),
                List.of(stock, disabled), cues::add);
        hub.setStateForTest(MasterTitleScreen.State.ACTIVE);
        var enabledCount = new AtomicInteger();
        var opened = new ArrayList<MasterTitleEntry.ModGame>();
        hub.setModGameOpener(opened::add);
        hub.setOnlineGameCard(disabled.gameId(), () -> true, () -> {
            enabledCount.incrementAndGet();
            hub.replaceEntries(List.of(stock, enabled));
            hub.setRomAvailableForTest(stock.game(), true);
            hub.openEnabledOnlineCard();
            return true;
        });
        var session = new SetupGuideSession(false);
        session.keep(new SetupGuideSession.Progress(MenuSetupGuide.Step.TOGETHER.ordinal(),
                SetupGuidePreset.MULTIPLAYER, 0));
        hub.setSetupGuideSession(session, -1);
        hub.openStartupChildForTest();
        var guide = hub.setupGuideForTest();
        assertEquals(0, guide.focus());
        var row = guide.togetherRows().getFirst();
        assertTrue(row.selectable());
        assertEquals("Turn on Time Attack and browse online rooms", row.note());

        hub.update(new com.openggf.control.InputHandler());
        press(hub, GLFW_KEY_ENTER);
        hub.finishPendingModApply();
        assertNull(hub.setupGuideForTest());
        assertFalse(hub.isModManagerOpenForTest());
        assertEquals(1, enabledCount.get());
        assertEquals(List.of(enabled), opened, "the named online entry opens Browse");
        assertEquals(List.of(MasterTitleScreen.AudioCue.CONFIRM), cues);
    }

    @Test void aBuildWithoutTimeAttackHasNoOnlineCardEvenIfPreviouslyKept() {
        var config = SonicConfigurationService.createStandalone(dir);
        var card = onlineCard(true);
        TestMasterTitleHub.keepOnShelf(config, card.gameId());
        var hub = hub(config, new SetupGuideSession(false), true);
        hub.setOnlineGameCard(card.gameId());
        var opened = new ArrayList<MasterTitleEntry.ModGame>();
        hub.setModGameOpener(opened::add);
        assertFalse(hub.launchDevelopmentModGame(card.owner()));
        assertTrue(opened.isEmpty());
    }

    private static MasterTitleEntry.ModGame onlineCard(boolean ready) {
        return new MasterTitleEntry.ModGame("time-attack", "online", "Online Time Attack",
                "Race other players", "any", "online", ready, null);
    }
}
