package com.openggf.game;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.control.InputHandler;
import com.openggf.game.launch.LaunchProfile;
import com.openggf.game.launch.LaunchProfileStore;
import com.openggf.game.launch.LaunchToggle;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.glfw.GLFW.*;

class TestMasterTitleHub {
    @TempDir Path directory;

    private MasterTitleScreen screen() {
        var config = SonicConfigurationService.createStandalone(directory);
        config.setConfigValue(SonicConfiguration.TEST_MODE_ENABLED, false);
        var screen = new MasterTitleScreen(config);
        screen.setStateForTest(MasterTitleScreen.State.ACTIVE);
        for (MasterTitleScreen.GameEntry game : MasterTitleScreen.GameEntry.values()) {
            screen.setRomAvailableForTest(game, true);
        }
        return screen;
    }

    @Test void extrasTabOpensTheChooserBeforeLaunchingAMod() {
        var screen = screen();
        var opened = new java.util.concurrent.atomic.AtomicInteger();
        screen.setTitleEntries(List.of("Time Attack"), (games, index) -> {
            assertEquals(0, index);
            assertTrue(games.contains("s2"));
            opened.incrementAndGet();
        });
        press(screen, GLFW_KEY_UP);
        assertEquals(TitleHubNavigation.Zone.TABS, screen.hubZoneForTest());
        press(screen, GLFW_KEY_RIGHT);
        press(screen, GLFW_KEY_RIGHT);
        press(screen, GLFW_KEY_ENTER);
        assertEquals(0, opened.get(), "Extras opens the chooser instead of launching a specific mod");
        press(screen, GLFW_KEY_ENTER);
        assertEquals(1, opened.get());
    }

    @Test void extrasIncludeAvailableDiscEvenWithoutACartridgeAndIgnoreStandaloneGames() {
        var config = SonicConfigurationService.createStandalone(directory);
        var screen = new MasterTitleScreen(config, new LaunchProfileStore(config), List.of(
                MasterTitleEntry.Hosted.of(GameId.SCD),
                new MasterTitleEntry.Standalone("example", "Example", false)));
        var observed = new java.util.ArrayList<List<String>>();
        screen.setTitleEntries(List.of("Practice"), (games, index) -> observed.add(games));
        screen.setHostedAvailabilityForTest(GameId.SCD, false, "Missing disc");
        screen.openExtrasRowForTest(0);
        screen.setHostedAvailabilityForTest(GameId.SCD, true, null);
        screen.openExtrasRowForTest(0);
        assertEquals(List.of(List.of(), List.of("scd")), observed);
    }

    @Test void leftRightChangesGameOnTheCardAndUpDownMovesBetweenRows() {
        var screen = screen();
        assertEquals(TitleHubNavigation.Zone.CARD, screen.hubZoneForTest(), "the hub opens on the game card");
        press(screen, GLFW_KEY_LEFT);
        assertEquals("s1", screen.getSelectedGameId());
        press(screen, GLFW_KEY_RIGHT);
        assertEquals("s2", screen.getSelectedGameId());

        press(screen, GLFW_KEY_DOWN);
        assertEquals(TitleHubNavigation.Zone.ACTIONS, screen.hubZoneForTest(),
                "the setup chips only report the launch; Down passes over them");
        press(screen, GLFW_KEY_ESCAPE);
        assertEquals(TitleHubNavigation.Zone.CARD, screen.hubZoneForTest(), "Back returns to the card");
        press(screen, GLFW_KEY_DOWN);
        press(screen, GLFW_KEY_UP);
        assertEquals(TitleHubNavigation.Zone.CARD, screen.hubZoneForTest(), "Up from the buttons skips the chips too");

        press(screen, GLFW_KEY_DOWN);
        assertEquals(TitleHubNavigation.Zone.ACTIONS, screen.hubZoneForTest());
        press(screen, GLFW_KEY_RIGHT);
        press(screen, GLFW_KEY_ENTER);
        assertTrue(screen.isLaunchConfigPanelOpenForTest(), "the second action is Game Setup");
        press(screen, GLFW_KEY_ESCAPE);
        assertFalse(screen.isLaunchConfigPanelOpenForTest(), "an unchanged setup closes without a prompt");
        press(screen, GLFW_KEY_LEFT);
        press(screen, GLFW_KEY_ENTER);
        assertTrue(screen.isGameSelected(), "the first action is Start");
    }

    @Test void enterOnTheCardStartsTheSelectedGame() {
        var screen = screen();
        press(screen, GLFW_KEY_ENTER);
        assertTrue(screen.isGameSelected());
        assertEquals("s2", screen.getSelectedGameId());
    }

    @Test void standaloneGamesOnlyOfferStart() {
        var config = SonicConfigurationService.createStandalone(directory);
        var screen = new MasterTitleScreen(config, new LaunchProfileStore(config),
                List.of(new MasterTitleEntry.Standalone("example-game", "Example Game", false)));
        screen.setStateForTest(MasterTitleScreen.State.ACTIVE);
        press(screen, GLFW_KEY_DOWN);
        assertEquals(TitleHubNavigation.Zone.ACTIONS, screen.hubZoneForTest(), "no chips: down goes to the actions");
        press(screen, GLFW_KEY_RIGHT);
        press(screen, GLFW_KEY_ENTER);
        press(screen, GLFW_KEY_ENTER);
        assertTrue(screen.isGameSelected(), "Start is the only action; the chooser offers New Game");
    }

    @Test void insideAnIsolatedSessionOnlyThePlayerCanExitAndSave() {
        var screen = screen();
        screen.useFixedLibrary();
        var quit = screen.hubLayout().tabs().getLast();
        assertTrue(quit.x() + quit.w() <= 295, "the host intercepts the top-right 25 pixels for Pause");
        press(screen, GLFW_KEY_ESCAPE);
        assertTrue(screen.isQuitPromptOpenForTest());
        press(screen, GLFW_KEY_DOWN);
        press(screen, GLFW_KEY_ENTER);
        assertFalse(screen.isQuitPromptOpenForTest());
        assertFalse(screen.consumeQuitRequest());
    }

    @Test void quitIsExplicitCancelableAndDispatchedToTheHostOnce() {
        var screen = screen();
        var exits = new java.util.concurrent.atomic.AtomicInteger();
        press(screen, GLFW_KEY_ESCAPE);
        assertTrue(screen.isQuitPromptOpenForTest(), "Back on the card asks to quit");
        press(screen, GLFW_KEY_ENTER); // Return is selected by default.
        TitleInputOwnership.routeQuit(screen, exits::incrementAndGet);
        assertEquals(0, exits.get());

        press(screen, GLFW_KEY_UP);
        for (int i = 0; i < 3; i++) press(screen, GLFW_KEY_RIGHT);
        press(screen, GLFW_KEY_ENTER);
        assertTrue(screen.isQuitPromptOpenForTest(), "the Quit tab opens the same prompt");
        press(screen, GLFW_KEY_ESCAPE);
        TitleInputOwnership.routeQuit(screen, exits::incrementAndGet);
        assertEquals(0, exits.get());
        press(screen, GLFW_KEY_ENTER);
        press(screen, GLFW_KEY_DOWN);
        press(screen, GLFW_KEY_ENTER);
        TitleInputOwnership.routeQuit(screen, exits::incrementAndGet);
        TitleInputOwnership.routeQuit(screen, exits::incrementAndGet);
        assertEquals(1, exits.get());
        assertFalse(screen.isGameSelected());
    }

    @Test void gameSetupIsReachableWithoutShortcut() {
        var screen = screen();
        press(screen, GLFW_KEY_DOWN);
        press(screen, GLFW_KEY_RIGHT);
        press(screen, GLFW_KEY_ENTER);
        assertTrue(screen.isLaunchConfigPanelOpenForTest());
        assertFalse(screen.isGameSelected());
    }

    @Test void fillCanBeSavedForOneGameWithoutChangingTheGlobalAspect() {
        var screen = screen();
        press(screen, GLFW_KEY_TAB);
        press(screen, GLFW_KEY_DOWN); // Team
        press(screen, GLFW_KEY_DOWN); // Aspect
        press(screen, GLFW_KEY_LEFT); // Follow Settings wraps to Fill
        assertTrue(screen.currentLaunchProfileForTest().isExperimental(LaunchProfile.Row.WIDESCREEN));
        press(screen, GLFW_KEY_TAB);
        assertFalse(screen.isLaunchConfigPanelOpenForTest());
        assertTrue(screen.hubChips().stream().anyMatch(chip -> chip.row() == LaunchProfile.Row.WIDESCREEN
                && chip.thisGameOnly() && chip.label().equals("Fill the screen")));
        var saved = SonicConfigurationService.createStandalone(directory);
        assertEquals("FILL_SCREEN", saved.getString(SonicConfiguration.LAUNCH_S2_ASPECT));
        assertEquals("NATIVE_4_3", saved.getString(SonicConfiguration.DISPLAY_ASPECT));
    }

    @Test void theKeyboardPassesOverTheSetupChips() {
        var screen = screen();
        assertFalse(screen.hubChips().isEmpty(), "the selected game shows setup chips");
        press(screen, GLFW_KEY_DOWN);
        assertEquals(TitleHubNavigation.Zone.ACTIONS, screen.hubZoneForTest());
        press(screen, GLFW_KEY_UP);
        press(screen, GLFW_KEY_UP);
        assertEquals(TitleHubNavigation.Zone.TABS, screen.hubZoneForTest());
        press(screen, GLFW_KEY_DOWN);
        press(screen, GLFW_KEY_DOWN);
        assertEquals(TitleHubNavigation.Zone.ACTIONS, screen.hubZoneForTest(),
                "chips never take focus; pointer clicks are covered by TestMasterTitleMouse");
    }

    @Test void developmentLaunchUsesTheAvailableDiscCard() {
        var config = SonicConfigurationService.createStandalone(directory);
        var disc = MasterTitleEntry.Hosted.of(GameId.SCD);
        var screen = new MasterTitleScreen(config, new LaunchProfileStore(config), List.of(
                new MasterTitleEntry.Suspended(disc, "Palmtree Panic", true), disc));
        screen.setStateForTest(MasterTitleScreen.State.ACTIVE);
        screen.setHostedAvailabilityForTest(GameId.SCD, false, "Missing disc");
        assertThrows(IllegalStateException.class, () -> screen.selectEntry(MasterTitleScreen.GameEntry.SONIC_CD));
        assertFalse(screen.isGameSelected());

        screen.setHostedAvailabilityForTest(GameId.SCD, true, null);
        screen.selectEntry(MasterTitleScreen.GameEntry.SONIC_CD);
        assertTrue(screen.isProgrammaticSelection());
        assertEquals(new MasterTitleEntry.Launch(disc, MasterTitleEntry.Action.NEW_GAME), screen.getSelectedLaunch());
    }

    @Test void hostedDiscWithS3kDonorShowsItsConfiguredTeam() {
        var config = SonicConfigurationService.createStandalone(directory);
        var store = new LaunchProfileStore(config);
        store.save(MasterTitleScreen.GameEntry.SONIC_CD, s3kDonorProfile());
        var screen = new MasterTitleScreen(config, store, List.of(MasterTitleEntry.Hosted.of(GameId.SCD)));
        screen.setHostedAvailabilityForTest(GameId.SCD, true, "");
        screen.setStateForTest(MasterTitleScreen.State.ACTIVE);

        assertAll(
                () -> assertEquals(List.of("FROM SONIC 3&K", "KNUCKLES & TAILS"),
                        screen.visibleHubChips().stream().limit(2).map(HubSetupChips.Chip::label).toList()),
                () -> assertTrue(screen.hubStatus().isEmpty(), "the card shows the configured team"));
        press(screen, GLFW_KEY_DOWN);
        assertTrue(screen.hubStatus().isEmpty(), "Start also uses the configured team");
    }

    @Test void cartridgeWithS3kSaveScreenStillHidesTheTeamChip() {
        var game = MasterTitleScreen.GameEntry.SONIC_2;
        var config = SonicConfigurationService.createStandalone(directory);
        var store = new LaunchProfileStore(config);
        store.save(game, s3kDonorProfile());
        var screen = new MasterTitleScreen(config, store, List.of(new MasterTitleEntry.Stock(game)));
        screen.setRomAvailableForTest(game, true);
        screen.setStateForTest(MasterTitleScreen.State.ACTIVE);

        assertEquals("FROM SONIC 3&K", screen.visibleHubChips().getFirst().label());
        assertTrue(screen.hubChips().stream().noneMatch(chip -> chip.row() == LaunchProfile.Row.MAIN_CHARACTER));
        assertEquals(HubSetupChips.SAVE_SCREEN_TEAM, HubSetupChips.plain(screen.hubStatus()));
        press(screen, GLFW_KEY_DOWN);
        assertEquals(HubSetupChips.SAVE_SCREEN_TEAM, HubSetupChips.plain(screen.hubStatus()));
    }

    private static LaunchProfile s3kDonorProfile() {
        return new LaunchProfile(LaunchToggle.DEFAULT, "s3k", LaunchToggle.DEFAULT, "global", "knuckles", "tails");
    }

    @Test void cancelledLaunchDraftDoesNotWriteAndFailedSaveCanBeRetried() {
        var config = SonicConfigurationService.createStandalone(directory);
        var store = new LaunchProfileStore(config) {
            boolean fail = true;
            @Override public void save(MasterTitleScreen.GameEntry game, LaunchProfile profile) {
                if (fail) {
                    fail = false;
                    throw new java.io.UncheckedIOException(new java.io.IOException("Read-only destination"));
                }
                super.save(game, profile);
            }
        };
        var screen = new MasterTitleScreen(config, store);
        screen.setStateForTest(MasterTitleScreen.State.ACTIVE);
        screen.setRomAvailableForTest(MasterTitleScreen.GameEntry.SONIC_2, true);
        press(screen, GLFW_KEY_TAB);
        for (int i = 0; i < 3; i++) press(screen, GLFW_KEY_DOWN); // Borrow from, Team, Aspect, Rewind
        press(screen, GLFW_KEY_RIGHT);
        press(screen, GLFW_KEY_ESCAPE);
        press(screen, GLFW_KEY_RIGHT);
        press(screen, GLFW_KEY_ENTER);
        assertFalse(screen.isLaunchConfigPanelOpenForTest(), "Discard closes Game Setup");
        assertEquals(LaunchToggle.DEFAULT, store.load(MasterTitleScreen.GameEntry.SONIC_2).rewind());

        press(screen, GLFW_KEY_TAB);
        for (int i = 0; i < 3; i++) press(screen, GLFW_KEY_DOWN); // Borrow from, Team, Aspect, Rewind
        press(screen, GLFW_KEY_RIGHT);
        press(screen, GLFW_KEY_ESCAPE);
        press(screen, GLFW_KEY_ENTER);
        assertTrue(screen.isLaunchConfigPanelOpenForTest(), "failed save retains editable draft");
        assertEquals(LaunchToggle.ON, screen.currentLaunchProfileForTest().rewind());
        assertEquals(LaunchToggle.DEFAULT, store.load(MasterTitleScreen.GameEntry.SONIC_2).rewind());
        press(screen, GLFW_KEY_ESCAPE);
        press(screen, GLFW_KEY_ENTER);
        assertFalse(screen.isLaunchConfigPanelOpenForTest());
        assertEquals(LaunchToggle.ON, store.load(MasterTitleScreen.GameEntry.SONIC_2).rewind());
    }

    @Test void romLogosKeepTheirAspectRatioInsideTheCard() {
        for (int[] source : new int[][] {{320, 224}, {256, 224}, {320, 160}}) {
            var logo = MasterTitleScreen.cardLogoLayout(source[0], source[1], 100, 34, 124, 76);
            assertTrue(logo.width() <= 124 && logo.height() <= 76);
            assertEquals((double) source[0] / source[1], (double) logo.width() / logo.height(), .03);
            assertTrue(logo.x() >= 100 && logo.x() + logo.width() <= 224, "centred inside the card");
        }
    }

    @Test void teamArtLimitOffersToReduceAnEditableTeamAndSavesItOnConfirm() {
        var screen = screen();
        var applied = new java.util.concurrent.atomic.AtomicInteger();
        screen.showTeamArtCapacityError("s3k", new com.openggf.game.launch.TeamCapacityReduction.Offer(5,
                com.openggf.game.launch.TeamCapacityReduction.Source.CONFIGURED_TEAM, applied::incrementAndGet));
        assertTrue(screen.errorPageOpenForTest());
        assertNotNull(screen.errorPageLayout().locate(), "the reduce button takes the action slot");
        assertTrue(String.join(" ", screen.errorPageLayout().detail()).contains("first 5 sidekicks"));
        press(screen, GLFW_KEY_ENTER);
        assertEquals(1, applied.get());
        assertFalse(screen.errorPageOpenForTest(), "the card is ready to launch the smaller team");
        assertEquals("s3k", screen.getSelectedGameId());
    }

    @Test void backingOutOfTheTeamArtLimitKeepsTheTeam() {
        var screen = screen();
        var applied = new java.util.concurrent.atomic.AtomicInteger();
        screen.showTeamArtCapacityError("s3k", new com.openggf.game.launch.TeamCapacityReduction.Offer(5,
                com.openggf.game.launch.TeamCapacityReduction.Source.SAVE_SLOT, applied::incrementAndGet));
        press(screen, GLFW_KEY_ESCAPE);
        assertEquals(0, applied.get());
        assertFalse(screen.errorPageOpenForTest());
    }

    @Test void aTeamThePlayerCannotEditGetsNoReduceButton() {
        var screen = screen();
        screen.showTeamArtCapacityError("s3k", new com.openggf.game.launch.TeamCapacityReduction.Offer(5,
                com.openggf.game.launch.TeamCapacityReduction.Source.FIXED, null));
        assertNull(screen.errorPageLayout().locate());
        assertTrue(String.join(" ", screen.errorPageLayout().detail()).contains("can't be reduced here"));
        press(screen, GLFW_KEY_ENTER);
        assertFalse(screen.errorPageOpenForTest());
    }

    @Test void aFailedReductionStaysOnThePageAndSaysSo() {
        var screen = screen();
        screen.showTeamArtCapacityError("s3k", new com.openggf.game.launch.TeamCapacityReduction.Offer(2,
                com.openggf.game.launch.TeamCapacityReduction.Source.CONFIGURED_TEAM,
                () -> { throw new java.io.IOException("read-only"); }));
        press(screen, GLFW_KEY_ENTER);
        assertTrue(screen.errorPageOpenForTest());
        assertNull(screen.errorPageLayout().locate(), "the failed offer is withdrawn");
        assertTrue(String.join(" ", screen.errorPageLayout().detail()).contains("could not be saved"));
    }

    @Test void incompatibleControllersNameBothModsOnTheGamesMenu() {
        var screen = screen();
        screen.showControllerConflict("s2", "First mode", "Second mode");
        assertTrue(screen.errorPageOpenForTest());
        assertNull(screen.errorPageLayout().locate());
        assertEquals("First mode · Second mode", String.join(" ", screen.errorPageLayout().detail()));
    }

    @Test void aModTurnedOffDuringPlayIsNamedWithItsReport() {
        var screen = screen();
        screen.showModFault("s1", "Slay the Robotnik", "~/OpenGGF/crash-reports/crash-20261226-120000-000.txt");
        assertTrue(screen.errorPageOpenForTest());
        assertNull(screen.errorPageLayout().locate(), "a mod fault offers no Locate ROM");
        String detail = String.join(" ", screen.errorPageLayout().detail());
        assertTrue(detail.contains("Slay the Robotnik"), detail);
        assertTrue(detail.contains("crash-20261226-120000-000.txt"), detail);
        press(screen, GLFW_KEY_ENTER);
        assertFalse(screen.errorPageOpenForTest(), "confirm goes back to the games");
    }

    @Test void anUnsavedModFaultReportSaysSo() {
        var screen = screen();
        screen.showModFault("s1", "Slay the Robotnik", null);
        assertTrue(String.join(" ", screen.errorPageLayout().detail()).contains("could not be saved"));
    }

    @Test void theLaunchAfterAFatalExitNamesItsReport() {
        var screen = screen();
        screen.showPreviousExit("~/OpenGGF/crash-reports/crash-20261226-120000-000.txt");
        assertTrue(screen.errorPageOpenForTest());
        assertNull(screen.errorPageLayout().locate());
        String detail = String.join(" ", screen.errorPageLayout().detail());
        assertTrue(detail.contains("closed after an error"), detail);
        assertTrue(detail.contains("crash-20261226-120000-000.txt"), detail);
        press(screen, GLFW_KEY_ENTER);
        assertFalse(screen.errorPageOpenForTest());
    }

    @Test void modChoicesThatCouldNotBeReadAreExplainedInFull() {
        var screen = screen();
        String message = com.openggf.i18n.UiMessages.text("menu.mods.settings_unreadable");
        screen.showModChoicesUnread(message);
        assertTrue(screen.errorPageOpenForTest());
        assertNull(screen.errorPageLayout().locate());
        assertEquals(message, String.join(" ", screen.errorPageLayout().detail()).replaceAll(" +", " "));
        press(screen, GLFW_KEY_ENTER);
        assertFalse(screen.errorPageOpenForTest());
    }

    static void press(MasterTitleScreen screen, int key) {
        var input = new InputHandler();
        input.handleKeyEvent(key, GLFW_PRESS);
        screen.update(input);
        input.handleKeyEvent(key, GLFW_RELEASE);
        input.update();
        screen.update(input);
    }

    @Test void twoKeyboardPlayersCanLaunchFromEachStockCardAndTheHostedDisc() {
        String previous = System.setProperty("openggf.sharedScreen", "true");
        try {
            for (var game : MasterTitleScreen.GameEntry.values()) {
                var config = SonicConfigurationService.createStandalone(directory.resolve(game.gameId));
                config.setConfigValue(SonicConfiguration.TEST_MODE_ENABLED, false);
                MasterTitleEntry entry = game == MasterTitleScreen.GameEntry.SONIC_CD
                        ? MasterTitleEntry.Hosted.of(GameId.SCD) : new MasterTitleEntry.Stock(game);
                var screen = new MasterTitleScreen(config, new LaunchProfileStore(config), List.of(entry));
                screen.setStateForTest(MasterTitleScreen.State.ACTIVE);
                screen.setRomAvailableForTest(game, true);
                if (entry instanceof MasterTitleEntry.Hosted)
                    screen.setHostedAvailabilityForTest(GameId.SCD, true, "");
                assertNull(screen.selectedCoop());
                press(screen, GLFW_KEY_DOWN);
                press(screen, GLFW_KEY_RIGHT);
                press(screen, GLFW_KEY_RIGHT);
                if (entry instanceof MasterTitleEntry.Stock) press(screen, GLFW_KEY_RIGHT);
                press(screen, GLFW_KEY_ENTER);
                if (screen.supportNoticeForTest() != null) press(screen, GLFW_KEY_ENTER);
                for (int i = 0; i < 2; i++) {
                    press(screen, GLFW_KEY_SPACE);
                    press(screen, GLFW_KEY_RIGHT_SHIFT);
                }
                assertFalse(screen.isGameSelected());
                press(screen, GLFW_KEY_ENTER);
                assertTrue(screen.isGameSelected(), game.gameId);
                assertEquals(entry, screen.getSelectedLaunch().entry());
                assertEquals(game.gameId, screen.selectedCoop().game().code());
                assertEquals(1, screen.selectedCoop().team().sidekicks().size());
            }
        } finally {
            if (previous == null) System.clearProperty("openggf.sharedScreen");
            else System.setProperty("openggf.sharedScreen", previous);
        }
    }
}
