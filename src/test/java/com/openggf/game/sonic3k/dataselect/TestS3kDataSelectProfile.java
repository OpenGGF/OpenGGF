package com.openggf.game.sonic3k.dataselect;

import com.openggf.game.session.SessionManager;
import com.openggf.game.DataSelectProvider;
import com.openggf.game.ZoneKey;
import com.openggf.game.ZoneRegistry;
import com.openggf.game.NoOpDataSelectProvider;
import com.openggf.game.dataselect.DataSelectDestination;
import com.openggf.game.dataselect.DataSelectExitTransition;
import com.openggf.game.dataselect.DataSelectHostProfile;
import com.openggf.game.dataselect.DataSelectSessionController;
import com.openggf.game.save.SaveSlotSummary;
import com.openggf.game.save.SaveSlotState;
import com.openggf.game.save.SelectedTeam;
import com.openggf.game.sonic3k.Sonic3kGameModule;
import com.openggf.game.sonic3k.audio.Sonic3kSfx;
import com.openggf.game.sonic3k.constants.Sonic3kZoneIds;
import com.openggf.game.sonic3k.dataselect.S3kCustomTeamPortraitComposer.PortraitKey;
import com.openggf.level.render.SpriteMappingFrame;
import com.openggf.level.render.SpriteMappingPiece;
import com.openggf.tests.TestEnvironment;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;

import java.util.List;
import java.util.Map;
import java.util.LinkedHashMap;
import java.util.OptionalInt;

import static org.junit.jupiter.api.Assertions.*;

@Isolated
class TestS3kDataSelectProfile {

    @BeforeAll
    static void configureEngineServices() {
        TestEnvironment.resetEngineOnly();
    }

    @AfterEach
    void clearSession() {
        SessionManager.clear();
    }

    @Test
    void soloCharacterKeepsItsPortraitAnchorInBothWindows() {
        var portrait = new SpriteMappingFrame(List.of(
                new SpriteMappingPiece(-16, -32, 4, 4, 0, false, false, 0, false)));
        var composer = new S3kCustomTeamPortraitComposer(List.of(), key -> key.frame() == 5 ? portrait : null);
        var solo = new SelectedTeam("duo:bird", List.of());
        for (var window : S3kCustomTeamPortraitComposer.Window.values()) {
            assertEquals(portrait, composer.compose(solo, window));
        }
    }

    @Test
    void wideLeaderClearsTheSaveSlotRailWithoutMovingItsPartner() {
        var portrait = new SpriteMappingFrame(List.of(
                new SpriteMappingPiece(-16, -32, 4, 4, 0, false, false, 0, false)));
        var composer = new S3kCustomTeamPortraitComposer(List.of(), key -> key.frame() == 5 ? portrait : null);
        var pair = new SelectedTeam("duo:bird", List.of("duo:partner"));
        var wide = composer.compose(pair, S3kCustomTeamPortraitComposer.Window.NO_SAVE);
        var slot = composer.compose(pair, S3kCustomTeamPortraitComposer.Window.SAVE_SLOT);
        assertEquals(-30, wide.pieces().getFirst().xOffset());
        assertEquals(-22, slot.pieces().getFirst().xOffset());
        assertEquals(wide.pieces().getLast(), slot.pieces().getLast());
    }

    @Test
    void pairedPortraitKeepsBothLayerOriginsAndFallsBackAsAUnit() {
        var pair = new SelectedTeam("duo:runner", List.of("duo:bird"));
        var swapped = new SelectedTeam("duo:bird", List.of("duo:runner"));
        var solo = new SpriteMappingPiece(-8, -24, 2, 3, 1, false, false, 0, false);
        var runner = new SpriteMappingPiece(-23, -28, 3, 3, 8, false, false, 0, false);
        var bird = new SpriteMappingPiece(-6, -40, 4, 3, 20, false, false, 1, false);
        var frames = new LinkedHashMap<PortraitKey, SpriteMappingFrame>();
        String bank = "portrait/duo:runner+duo:bird";
        frames.put(new PortraitKey("duo:runner", bank, 4), new SpriteMappingFrame(List.of(runner)));
        frames.put(PortraitKey.solo("duo:runner"), new SpriteMappingFrame(List.of(solo)));
        frames.put(PortraitKey.solo("duo:bird"), new SpriteMappingFrame(List.of(solo)));
        var composer = new S3kCustomTeamPortraitComposer(List.of(), frames::get);
        var fallback = composer.compose(pair);
        assertEquals(List.of(1, 1), fallback.pieces().stream().map(SpriteMappingPiece::tileIndex).toList());
        assertTrue(fallback.pieces().getLast().hFlip());
        frames.put(new PortraitKey("duo:bird", bank, 4), new SpriteMappingFrame(List.of(bird)));
        for (var window : S3kCustomTeamPortraitComposer.Window.values()) {
            assertEquals(List.of(runner, bird), composer.compose(pair, window).pieces());
            assertEquals(fallback, composer.compose(swapped, window));
        }
    }

    @Test
    void s3kGameModule_exposesDataSelectProvider() {
        Sonic3kGameModule module = new Sonic3kGameModule();
        DataSelectProvider provider = module.getDataSelectPresentationProvider();
        assertNotNull(provider);
        assertNotSame(NoOpDataSelectProvider.INSTANCE, provider,
                "S3K should provide a real DataSelectProvider, not the no-op stub");
        assertTrue(provider.getClass().getSimpleName().contains("DataSelect"));
    }

    @Test
    void s3kGameModule_exposesHostProfileSeparatelyFromPresentationProvider() {
        Sonic3kGameModule module = new Sonic3kGameModule();

        DataSelectHostProfile hostProfile = module.getDataSelectHostProfile();

        assertNotNull(hostProfile);
        assertEquals("s3k", hostProfile.gameCode());
        assertNotNull(module.getDataSelectPresentationProvider());
    }

    @Test
    void gameCode_returnsS3k() {
        S3kDataSelectProfile profile = new S3kDataSelectProfile();
        assertEquals("s3k", profile.gameCode());
    }

    @Test
    void exitTransition_usesNativeS3kEntryCueAndFadeCadence() {
        assertEquals(new DataSelectExitTransition(Sonic3kSfx.ENTER_SS.id, 0x28, 6, 1),
                new S3kDataSelectProfile().exitTransition());
    }

    @Test
    void slotCount_returnsEight() {
        S3kDataSelectProfile profile = new S3kDataSelectProfile();
        assertEquals(8, profile.slotCount());
    }

    @Test
    void payloadValidation_combinesCommonEmeraldRulesWithRegistryActLimits() {
        ZoneRegistry zones = org.mockito.Mockito.mock(ZoneRegistry.class);
        org.mockito.Mockito.when(zones.getActCount(0)).thenReturn(2);
        S3kDataSelectProfile profile = new S3kDataSelectProfile(() -> zones);
        var payload = validPayload();
        payload.put("act", 1);
        payload.put("chaosEmeralds", List.of(6));
        payload.put("superEmeralds", List.of(6));
        assertTrue(profile.isPayloadValid(payload));
        payload.put("act", 2);
        assertFalse(profile.isPayloadValid(payload));
        payload.put("act", 1);
        payload.put("superEmeralds", List.of(0));
        assertFalse(profile.isPayloadValid(payload));
        payload.put("superEmeralds", List.of());
        payload.put("chaosEmeralds", List.of(7));
        assertFalse(profile.isPayloadValid(payload));
    }

    @Test
    void payloadValidationRejectsMalformedOptionalSpecialStageProgress() {
        var profile = new S3kDataSelectProfile();
        var payload = validPayload();
        assertTrue(profile.isPayloadValid(payload), "Old saves remain valid");
        payload.put("collectedSpecialRings", 0xFFFF);
        payload.put("currentSpecialStageIndex", 6);
        assertTrue(profile.isPayloadValid(payload));
        for (Object invalid : java.util.Arrays.asList(-1, 65536, 0.5, "1", Double.NaN, null)) {
            payload.put("collectedSpecialRings", invalid);
            assertFalse(profile.isPayloadValid(payload));
        }
        payload.put("collectedSpecialRings", 1);
        for (Object invalid : java.util.Arrays.asList(-1, 7, 0.5, "1", Double.POSITIVE_INFINITY, null)) {
            payload.put("currentSpecialStageIndex", invalid);
            assertFalse(profile.isPayloadValid(payload));
        }
    }

    @Test
    void builtInTeams_containsExpectedCharacters() {
        S3kDataSelectProfile profile = new S3kDataSelectProfile();
        List<SelectedTeam> teams = profile.builtInTeams();
        assertEquals(4, teams.size());
        assertEquals("sonic", teams.get(0).mainCharacter());
        assertEquals(List.of("tails"), teams.get(0).sidekicks());
        assertEquals("sonic", teams.get(1).mainCharacter());
        assertTrue(teams.get(1).sidekicks().isEmpty());
        assertEquals("tails", teams.get(2).mainCharacter());
        assertTrue(teams.get(2).sidekicks().isEmpty());
        assertEquals("knuckles", teams.get(3).mainCharacter());
        assertTrue(teams.get(3).sidekicks().isEmpty());
    }

    @Test
    void summarizeFreshSlot_returnsEmpty() {
        S3kDataSelectProfile profile = new S3kDataSelectProfile();
        var summary = profile.summarizeFreshSlot(3);
        assertEquals(3, summary.slot());
        assertTrue(summary.payload().isEmpty());
    }

    @Test
    void taggedModZoneResolvesThroughEffectiveRegistry() {
        ZoneRegistry zones = org.mockito.Mockito.mock(ZoneRegistry.class);
        ZoneKey key = ZoneKey.mod("flappy", "sky");
        org.mockito.Mockito.when(zones.resolveZoneKey(key)).thenReturn(OptionalInt.of(22));
        org.mockito.Mockito.when(zones.getActCount(22)).thenReturn(4);
        S3kDataSelectProfile profile = new S3kDataSelectProfile(() -> zones);
        Map<String, Object> payload = validPayload();
        S3kSavedZone.write(payload, key);

        assertTrue(profile.isPayloadValid(payload));
        assertEquals(new DataSelectDestination(22, 0), profile.resolveLoadDestination(payload));
        payload.put("act", 3);
        assertEquals(new DataSelectDestination(22, 3), profile.resolveLoadDestination(payload));
        org.mockito.Mockito.when(zones.getActCount(22)).thenReturn(1);
        assertTrue(profile.isPayloadValid(payload));
        assertEquals(new DataSelectDestination(0, 0), profile.resolveLoadDestination(payload));
    }

    @Test
    void missingModOwnerFallsBackWithoutUsingStaleSyntheticIndex() {
        ZoneRegistry zones = org.mockito.Mockito.mock(ZoneRegistry.class);
        ZoneKey key = ZoneKey.mod("flappy", "sky");
        org.mockito.Mockito.when(zones.resolveZoneKey(key)).thenReturn(OptionalInt.empty());
        S3kDataSelectProfile profile = new S3kDataSelectProfile(() -> zones);
        Map<String, Object> payload = validPayload();
        S3kSavedZone.write(payload, key);

        assertEquals(new DataSelectDestination(Sonic3kZoneIds.ZONE_AIZ, 0),
                profile.resolveLoadDestination(payload));
    }

    @Test
    void legacyNumericSyntheticZoneNeverBindsToCurrentModCatalog() {
        ZoneRegistry zones = org.mockito.Mockito.mock(ZoneRegistry.class);
        org.mockito.Mockito.when(zones.getZoneCount()).thenReturn(23);
        S3kDataSelectProfile profile = new S3kDataSelectProfile(() -> zones);
        Map<String, Object> payload = validPayload();
        payload.put("zone", 22);

        assertFalse(profile.isPayloadValid(payload));
        assertEquals(new DataSelectDestination(Sonic3kZoneIds.ZONE_AIZ, 0),
                profile.resolveLoadDestination(payload));
    }

    @Test
    void registryFailureDoesNotMarkAValidSaveAsDamaged() {
        var fault = new IllegalStateException("registry unavailable");
        var profile = new S3kDataSelectProfile(() -> { throw fault; });
        var payload = validPayload();
        assertSame(fault, assertThrows(IllegalStateException.class, () -> profile.isPayloadValid(payload)));
        payload.put("zone", "not a zone");
        assertFalse(profile.isPayloadValid(payload));
    }

    private static Map<String, Object> validPayload() {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("zone", 0);
        payload.put("act", 0);
        payload.put("mainCharacter", "tails");
        payload.put("sidekicks", List.of());
        payload.put("lives", 3);
        payload.put("chaosEmeralds", List.of());
        payload.put("superEmeralds", List.of());
        payload.put("clear", false);
        payload.put("progressCode", 1);
        payload.put("clearState", 0);
        return payload;
    }

    @Test
    void extraCombos_parseSemicolonSeparatedTeams() {
        S3kDataSelectProfile profile = new S3kDataSelectProfile();
        var teams = profile.parseExtraTeams("sonic,knuckles;knuckles,tails");
        assertEquals(2, teams.size());
        assertEquals("sonic", teams.get(0).mainCharacter());
        assertEquals(List.of("knuckles"), teams.get(0).sidekicks());
        assertEquals("knuckles", teams.get(1).mainCharacter());
        assertEquals(List.of("tails"), teams.get(1).sidekicks());
    }

    @Test
    void extraCombos_nullOrBlank_returnsEmpty() {
        S3kDataSelectProfile profile = new S3kDataSelectProfile();
        assertTrue(profile.parseExtraTeams(null).isEmpty());
        assertTrue(profile.parseExtraTeams("").isEmpty());
        assertTrue(profile.parseExtraTeams("   ").isEmpty());
    }

    @Test
    void extraCombos_singleCharacter_noSidekicks() {
        S3kDataSelectProfile profile = new S3kDataSelectProfile();
        var teams = profile.parseExtraTeams("tails");
        assertEquals(1, teams.size());
        assertEquals("tails", teams.get(0).mainCharacter());
        assertTrue(teams.get(0).sidekicks().isEmpty());
    }

    @Test
    void extraCombos_preserveOwnerQualifiedCharacterKeys() {
        S3kDataSelectProfile profile = new S3kDataSelectProfile();

        var teams = profile.parseExtraTeams("owner-a:modchar,owner-b:modchar");

        assertEquals(1, teams.size());
        assertEquals("owner-a:modchar", teams.getFirst().mainCharacter());
        assertEquals(List.of("owner-b:modchar"), teams.getFirst().sidekicks());
    }

    @Test
    void clearRestartDestinations_sonicWithoutAllEmeralds_stopsAtDez() {
        S3kDataSelectProfile profile = new S3kDataSelectProfile();

        Map<String, Object> payload = Map.of(
                "zone", Sonic3kZoneIds.ZONE_DEZ,
                "act", 0,
                "mainCharacter", "sonic",
                "sidekicks", List.of("tails"),
                "chaosEmeralds", List.of(0, 2, 4),
                "clear", true,
                "progressCode", 13,
                "clearState", 1
        );
        List<DataSelectDestination> destinations = profile.clearRestartDestinations(payload);

        assertEquals(13, destinations.size());
        assertEquals(14, profile.clearRestartSelectionCount(payload));
        assertEquals(new DataSelectDestination(Sonic3kZoneIds.ZONE_AIZ, 0), destinations.getFirst());
        assertEquals(new DataSelectDestination(Sonic3kZoneIds.ZONE_DEZ, 0), destinations.getLast());
        assertFalse(destinations.contains(new DataSelectDestination(Sonic3kZoneIds.ZONE_DDZ, 0)));
    }

    @Test
    void clearRestartDestinations_sonicWithAllEmeralds_includesDdz() {
        S3kDataSelectProfile profile = new S3kDataSelectProfile();

        Map<String, Object> payload = Map.of(
                "zone", Sonic3kZoneIds.ZONE_DDZ,
                "act", 0,
                "mainCharacter", "sonic",
                "sidekicks", List.of(),
                "chaosEmeralds", List.of(0, 1, 2, 3, 4, 5, 6),
                "superEmeralds", List.of(0, 1, 2, 3, 4, 5, 6),
                "clear", true,
                "progressCode", 14,
                "clearState", 2
        );
        List<DataSelectDestination> destinations = profile.clearRestartDestinations(payload);

        assertEquals(14, destinations.size());
        assertEquals(15, profile.clearRestartSelectionCount(payload));
        assertEquals(new DataSelectDestination(Sonic3kZoneIds.ZONE_DDZ, 0), destinations.getLast());
        var tails = new LinkedHashMap<>(payload);
        tails.put("mainCharacter", "tails");
        assertEquals(new DataSelectDestination(Sonic3kZoneIds.ZONE_DEZ, 0),
                profile.clearRestartDestinations(tails).getLast());
    }

    @Test
    void defaultClearRestartIndex_sonicClearStartsOnTerminalClearGraphic() {
        S3kDataSelectProfile profile = new S3kDataSelectProfile();

        Map<String, Object> payload = Map.of(
                "zone", Sonic3kZoneIds.ZONE_DDZ,
                "act", 0,
                "mainCharacter", "sonic",
                "sidekicks", List.of(),
                "chaosEmeralds", List.of(0, 1, 2, 3, 4, 5, 6),
                "superEmeralds", List.of(0, 1, 2, 3, 4, 5, 6),
                "clear", true,
                "progressCode", 14,
                "clearState", 2
        );

        assertEquals(profile.clearRestartSelectionCount(payload) - 1, profile.defaultClearRestartIndex(payload));
    }

    @Test
    void defaultClearRestartIndex_knucklesClearStartsOnTerminalClearGraphic() {
        S3kDataSelectProfile profile = new S3kDataSelectProfile();

        Map<String, Object> payload = Map.of(
                "zone", Sonic3kZoneIds.ZONE_SSZ,
                "act", 1,
                "mainCharacter", "knuckles",
                "sidekicks", List.of(),
                "chaosEmeralds", List.of(0, 1, 2, 3, 4, 5, 6),
                "superEmeralds", List.of(0, 1, 2, 3, 4, 5, 6),
                "clear", true,
                "progressCode", 12,
                "clearState", 2
        );

        assertEquals(profile.clearRestartSelectionCount(payload) - 1, profile.defaultClearRestartIndex(payload));
    }

    @Test
    void clearRestartDestinations_knucklesUsesRestrictedEndingPath() {
        S3kDataSelectProfile profile = new S3kDataSelectProfile();

        Map<String, Object> payload = Map.of(
                "zone", Sonic3kZoneIds.ZONE_SSZ,
                "act", 1,
                "mainCharacter", "knuckles",
                "sidekicks", List.of(),
                "chaosEmeralds", List.of(0, 1, 2, 3, 4, 5, 6),
                "superEmeralds", List.of(0, 1, 2, 3, 4, 5, 6),
                "clear", true,
                "progressCode", 12,
                "clearState", 2
        );
        List<DataSelectDestination> destinations = profile.clearRestartDestinations(payload);

        assertEquals(12, destinations.size());
        assertEquals(13, profile.clearRestartSelectionCount(payload));
        assertTrue(destinations.contains(new DataSelectDestination(Sonic3kZoneIds.ZONE_HPZ, 1)));
        assertEquals(new DataSelectDestination(Sonic3kZoneIds.ZONE_SSZ, 1), destinations.getLast());
        var controller = new DataSelectSessionController(profile);
        controller.loadSlotSummaries(List.of(new SaveSlotSummary(
                1, SaveSlotState.VALID, payload)));
        controller.moveSelection(1);
        assertNull(controller.currentClearRestartDestination());
        controller.cycleClearRestart(-1);
        assertEquals(destinations.getLast(), controller.currentClearRestartDestination());
        assertEquals(1, controller.confirmSelection().act());
        controller.cycleClearRestart(1);
        assertEquals(destinations.getFirst(), controller.currentClearRestartDestination());
        controller.cycleClearRestart(-1);
        assertEquals(destinations.getLast(), controller.currentClearRestartDestination());
        assertFalse(destinations.contains(new DataSelectDestination(Sonic3kZoneIds.ZONE_DEZ, 0)));
        assertFalse(destinations.contains(new DataSelectDestination(Sonic3kZoneIds.ZONE_DDZ, 0)));
    }
}
