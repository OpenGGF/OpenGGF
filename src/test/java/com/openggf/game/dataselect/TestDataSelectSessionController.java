package com.openggf.game.dataselect;

import com.openggf.game.CharacterDefinition;
import com.openggf.game.CharacterKey;
import com.openggf.game.GameId;
import com.openggf.game.PlayableCharacterRegistry;
import com.openggf.game.PlayerCharacter;
import com.openggf.game.launch.DonationPlan;
import com.openggf.game.save.SaveSessionContext;
import com.openggf.game.save.SaveSlotState;
import com.openggf.game.save.SaveSlotSummary;
import com.openggf.game.save.SelectedTeam;
import com.openggf.game.session.SessionManager;
import com.openggf.game.sonic3k.Sonic3kGameModule;
import com.openggf.sprites.playable.SecondaryAbility;
import com.openggf.tests.TestEnvironment;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TestDataSelectSessionController {

    @Test
    void customTeamOnlyReplacesAnUnsupportedSavedRosterForThisLaunch() {
        var plan = DonationPlan.parse(GameId.S1,
                List.of("tails", "knuckles"), "s2,s3k;save=s3k");
        var original = new SelectedTeam("knuckles", List.of("tails"));
        var save = SaveSessionContext.forSlot("s1", 2, original, 3, 1);
        var launch = NativeDataSelectLaunchFlow.customLaunchContext(save, List.of("sonic"), plan);
        assertEquals(new SelectedTeam("tails", List.of("knuckles")), launch.selectedTeam());
        assertEquals(original, save.selectedTeam());
        assertEquals(2, launch.activeSlot().orElseThrow());
        assertEquals(3, launch.startZone());
        assertEquals(1, launch.startAct());
        var nativeSave = SaveSessionContext.forSlot("s1", 3,
                new SelectedTeam("sonic", List.of()), 3, 1);
        assertSame(nativeSave, NativeDataSelectLaunchFlow.customLaunchContext(nativeSave, List.of("sonic"), plan));
        assertSame(launch, NativeDataSelectLaunchFlow.customLaunchContext(launch, List.of("sonic"), plan));
    }

    @Test
    void aLeaderOnlyPatchCannotSupplyASavedSidekick() {
        var plan = DonationPlan.parse(GameId.S2,
                List.of("sonic", "tails"), "s2,s2;save=s3k");
        var savedTeam = new SelectedTeam("sonic", List.of("knuckles"));
        var save = SaveSessionContext.forSlot("s2", 1, savedTeam, 2, 0);
        var launch = NativeDataSelectLaunchFlow.customLaunchContext(save, List.of("sonic", "tails", "knuckles"), plan);
        assertEquals(new SelectedTeam("sonic", List.of("tails")), launch.selectedTeam());
        assertEquals(savedTeam, save.selectedTeam());
    }

    @Test
    void noSaveStartUsesHostNewGameDestination() {
        StubHostProfile hostProfile = new StubHostProfile();
        DataSelectSessionController controller = new DataSelectSessionController(hostProfile);
        controller.loadAvailableTeams(null);
        controller.loadSlotSummaries(List.of());
        controller.menuModel().setSelectedRow(0);

        DataSelectAction action = controller.confirmSelection();

        assertEquals(DataSelectActionType.NO_SAVE_START, action.type());
        assertEquals(hostProfile.newGameDestination,
                new DataSelectDestination(action.zone(), action.act()));
    }

    @Test
    void newSlotStartUsesHostNewGameDestination() {
        StubHostProfile hostProfile = new StubHostProfile();
        DataSelectSessionController controller = new DataSelectSessionController(hostProfile);
        controller.loadAvailableTeams(null);
        controller.loadSlotSummaries(List.of(SaveSlotSummary.empty(1)));
        controller.menuModel().setSelectedRow(1);

        DataSelectAction action = controller.confirmSelection();

        assertEquals(DataSelectActionType.NEW_SLOT_START, action.type());
        assertEquals(hostProfile.newGameDestination,
                new DataSelectDestination(action.zone(), action.act()));
    }

    @Test
    void clearRestartDestinations_comeFromHostProfile() {
        StubHostProfile hostProfile = new StubHostProfile();
        DataSelectSessionController controller = new DataSelectSessionController(hostProfile);

        controller.loadAvailableTeams(null);
        controller.loadSlotSummaries(List.of(
                SaveSlotSummary.empty(1),
                new SaveSlotSummary(2, SaveSlotState.VALID, Map.of(
                        "zone", 7,
                        "act", 1,
                        "clear", true,
                        "mainCharacter", "knuckles",
                        "sidekicks", List.of()
                ))
        ));
        controller.menuModel().setSelectedRow(2);

        assertEquals(hostProfile.clearRestartTargets, controller.currentClearRestartDestinations());
        DataSelectAction action = controller.confirmSelection();
        assertEquals(DataSelectActionType.CLEAR_RESTART, action.type());
        assertEquals(90, action.zone());
        assertEquals(2, action.act());
        assertEquals(new SelectedTeam("knuckles", List.of()), action.team());
    }

    @Test
    void loadAvailableTeams_usesHostProfileForExtraTeams() {
        StubHostProfile hostProfile = new StubHostProfile();
        DataSelectSessionController controller = new DataSelectSessionController(hostProfile);

        controller.loadAvailableTeams("sonic,knuckles");

        assertEquals(List.of(
                new SelectedTeam("sonic", List.of()),
                new SelectedTeam("tails", List.of()),
                new SelectedTeam("sonic", List.of("knuckles"))
        ), controller.availableTeams());
        assertEquals("sonic,knuckles", hostProfile.lastExtraTeamsRaw);
    }

    @Test
    void nativeMenuOffersRegisteredPairsAndSolosOnceOnNoSaveAndEmptySlots() {
        var runner = CharacterKey.mod("duo", "runner");
        var bird = CharacterKey.mod("duo", "bird");
        var module = new Sonic3kGameModule() {
            @Override public PlayableCharacterRegistry getPlayableCharacterRegistry() {
                var stock = super.getPlayableCharacterRegistry();
                var sonic = stock.find(CharacterKey.SONIC).orElseThrow();
                var tails = stock.find(CharacterKey.TAILS).orElseThrow();
                return stock.register(runner, new CharacterDefinition(runner, "Runner", sonic.spriteFactory(),
                                null, PlayerCharacter.SONIC_AND_TAILS, SecondaryAbility.NONE, false,
                                sonic.artSupplier(), null, Set.of(), null, null, null, bird))
                        .register(bird, new CharacterDefinition(bird, "Bird", tails.spriteFactory(),
                                tails.respawnStrategyFactory(), PlayerCharacter.TAILS_ALONE, SecondaryAbility.FLY,
                                false, tails.artSupplier()));
            }
        };
        var controller = new DataSelectSessionController(module.getDataSelectHostProfile());
        var pair = new SelectedTeam("duo:runner", List.of("duo:bird"));
        var runnerSolo = new SelectedTeam("duo:runner", List.of());
        var birdSolo = new SelectedTeam("duo:bird", List.of());
        var stock = controller.hostProfile().builtInTeams();
        try {
            TestEnvironment.configureGameModuleFixture(module);
            NativeDataSelectLaunchFlow.loadAvailableTeams(controller, null);
            controller.loadSlotSummaries(List.of());
            var expected = new ArrayList<>(stock);
            expected.addAll(List.of(pair, runnerSolo, birdSolo));
            assertEquals(expected, controller.availableTeams());
            controller.cycleTeam(stock.size());
            assertEquals(pair, controller.confirmSelection().team());
            controller.moveSelection(1);
            controller.cycleTeam(-1);
            assertEquals(birdSolo, controller.confirmSelection().team());

            NativeDataSelectLaunchFlow.loadAvailableTeams(controller, "duo:bird;sonic,knuckles");
            assertEquals(List.of(birdSolo, new SelectedTeam("sonic", List.of("knuckles")), pair, runnerSolo),
                    controller.availableTeams().subList(stock.size(), controller.availableTeams().size()));
        } finally {
            SessionManager.clear();
        }
        NativeDataSelectLaunchFlow.loadAvailableTeams(controller, null);
        assertEquals(stock, controller.availableTeams());
    }

    @Test
    void controller_loadsSlotSummaries_andProducesLoadActionWithoutRendering() {
        StubHostProfile hostProfile = new StubHostProfile();
        DataSelectSessionController controller = new DataSelectSessionController(hostProfile);

        controller.loadAvailableTeams(null);
        controller.loadSlotSummaries(List.of(
                new SaveSlotSummary(1, SaveSlotState.VALID, Map.of(
                        "zone", 4,
                        "act", 0,
                        "mainCharacter", "sonic",
                        "sidekicks", List.of("tails")
                ))
        ));
        controller.menuModel().setSelectedRow(1);

        assertEquals(2, controller.slotSummaries().size());
        assertEquals(SaveSlotState.EMPTY, controller.slotSummaries().get(1).state());

        DataSelectAction action = controller.confirmSelection();

        assertEquals(DataSelectActionType.LOAD_SLOT, action.type());
        assertEquals(1, action.slot());
        assertEquals(4, action.zone());
        assertEquals(0, action.act());
        assertEquals(new SelectedTeam("sonic", List.of("tails")), action.team());
        assertSame(controller.menuModel(), controller.model());
    }

    @Test
    void hashWarningSlot_cannotLaunchOrClearRestart() {
        StubHostProfile hostProfile = new StubHostProfile();
        DataSelectSessionController controller = new DataSelectSessionController(hostProfile);

        controller.loadAvailableTeams(null);
        controller.loadSlotSummaries(List.of(
                new SaveSlotSummary(1, SaveSlotState.HASH_WARNING, Map.of(
                        "zone", 4,
                        "act", 0,
                        "clear", true,
                        "mainCharacter", "sonic",
                        "sidekicks", List.of("tails")
                ))
        ));
        controller.menuModel().setSelectedRow(1);

        assertEquals(List.of(), controller.currentClearRestartDestinations());

        DataSelectAction action = controller.confirmSelection();

        assertEquals(DataSelectActionType.NONE, action.type());
    }

    @Test
    void unavailableSlot_isPreservedAndCannotStartNewGameOverFile() {
        StubHostProfile hostProfile = new StubHostProfile();
        DataSelectSessionController controller = new DataSelectSessionController(hostProfile);

        controller.loadAvailableTeams(null);
        controller.loadSlotSummaries(List.of(SaveSlotSummary.unavailable(1)));
        controller.menuModel().setSelectedRow(1);

        assertEquals(SaveSlotState.UNAVAILABLE, controller.slotSummaries().get(0).state());
        assertEquals(List.of(), controller.currentClearRestartDestinations());

        DataSelectAction action = controller.confirmSelection();

        assertEquals(DataSelectActionType.NONE, action.type(),
                "Transiently unreadable save slots must not be treated as fresh slots");
    }

    @Test
    void presentationProvider_injectsControllerIntoDelegate_andConsumePendingActionDelegatesToController() {
        StubHostProfile hostProfile = new StubHostProfile();
        DataSelectSessionController controller = new DataSelectSessionController(hostProfile);
        DataSelectPresentationProvider presentationProvider =
                new DataSelectPresentationProvider(ignored -> new StubProvider(), controller);

        StubProvider delegate = (StubProvider) presentationProvider.delegate();
        DataSelectAction queued = new DataSelectAction(
                DataSelectActionType.LOAD_SLOT, 2, 5, 1, new SelectedTeam("tails", List.of()));
        controller.queuePendingAction(queued);

        assertSame(controller, delegate.getSessionController());
        assertEquals(queued, delegate.consumePendingAction());
        assertEquals(DataSelectActionType.NONE, delegate.consumePendingAction().type());
        assertTrue(delegate.controllerAttached);
    }

    @Test
    void deleteMode_isModalUntilARealSlotIsChosen() {
        StubHostProfile hostProfile = new StubHostProfile();
        DataSelectSessionController controller = new DataSelectSessionController(hostProfile);

        controller.loadAvailableTeams(null);
        controller.loadSlotSummaries(List.of(
                new SaveSlotSummary(1, SaveSlotState.VALID, Map.of(
                        "zone", 4,
                        "act", 0,
                        "mainCharacter", "sonic",
                        "sidekicks", List.of()
                )),
                SaveSlotSummary.empty(2)
        ));
        controller.menuModel().setSelectedRow(controller.deleteRowIndex());

        assertEquals(DataSelectActionType.NONE, controller.confirmSelection().type());
        assertTrue(controller.menuModel().isDeleteMode());

        controller.menuModel().setSelectedRow(0);
        assertEquals(DataSelectActionType.NONE, controller.confirmSelection().type());
        assertTrue(controller.menuModel().isDeleteMode());

        controller.menuModel().setSelectedRow(controller.deleteRowIndex());
        assertEquals(DataSelectActionType.NONE, controller.confirmSelection().type());
        assertTrue(controller.menuModel().isDeleteMode());

        controller.menuModel().setSelectedRow(1);
        DataSelectAction action = controller.confirmSelection();
        assertEquals(DataSelectActionType.DELETE_SLOT, action.type());
        assertEquals(1, action.slot());
    }

    @Test
    void presentationProvider_rejectsFactoryDelegatesThatCannotReceiveController() {
        StubHostProfile hostProfile = new StubHostProfile();
        DataSelectSessionController controller = new DataSelectSessionController(hostProfile);
        DataSelectPresentationProvider presentationProvider =
                new DataSelectPresentationProvider(ignored -> new NonAttachableProvider(), controller);

        IllegalStateException error = assertThrows(IllegalStateException.class, presentationProvider::delegate);
        assertTrue(error.getMessage().contains("controller"));
    }

    private static final class StubHostProfile implements DataSelectHostProfile {
        private final DataSelectDestination newGameDestination = new DataSelectDestination(7, 1);
        private final List<DataSelectDestination> clearRestartTargets = List.of(
                new DataSelectDestination(90, 2),
                new DataSelectDestination(91, 0)
        );
        private String lastExtraTeamsRaw;

        @Override
        public DataSelectDestination newGameDestination() {
            return newGameDestination;
        }

        @Override
        public String gameCode() {
            return "stub";
        }

        @Override
        public int slotCount() {
            return 2;
        }

        @Override
        public List<SelectedTeam> builtInTeams() {
            return List.of(
                    new SelectedTeam("sonic", List.of()),
                    new SelectedTeam("tails", List.of())
            );
        }

        @Override
        public List<SelectedTeam> parseExtraTeams(String raw) {
            lastExtraTeamsRaw = raw;
            if (raw == null || raw.isBlank()) {
                return List.of();
            }
            return List.of(new SelectedTeam("sonic", List.of("knuckles")));
        }

        @Override
        public SaveSlotSummary summarizeFreshSlot(int slot) {
            return SaveSlotSummary.empty(slot);
        }

        @Override
        public boolean isPayloadValid(Map<String, Object> payload) {
            return true;
        }

        @Override
        public List<DataSelectDestination> clearRestartDestinations(Map<String, Object> payload) {
            return Boolean.TRUE.equals(payload.get("clear")) ? clearRestartTargets : List.of();
        }
    }

    private static final class StubProvider extends AbstractDataSelectProvider {
        private boolean controllerAttached;

        @Override
        public void initialize() {
        }

        @Override
        public void update(com.openggf.control.InputHandler input) {
        }

        @Override
        public void draw() {
        }

        @Override
        public void setClearColor() {
        }

        @Override
        public void reset() {
        }

        @Override
        public State getState() {
            return State.INACTIVE;
        }

        @Override
        public boolean isExiting() {
            return false;
        }

        @Override
        public boolean isActive() {
            return false;
        }

        @Override
        protected void attachSessionController(DataSelectSessionController controller) {
            super.attachSessionController(controller);
            controllerAttached = true;
        }
    }

    private static final class NonAttachableProvider implements com.openggf.game.DataSelectProvider {
        @Override
        public void initialize() {
        }

        @Override
        public void update(com.openggf.control.InputHandler input) {
        }

        @Override
        public void draw() {
        }

        @Override
        public void setClearColor() {
        }

        @Override
        public void reset() {
        }

        @Override
        public State getState() {
            return State.INACTIVE;
        }

        @Override
        public boolean isExiting() {
            return false;
        }

        @Override
        public boolean isActive() {
            return false;
        }
    }
}
