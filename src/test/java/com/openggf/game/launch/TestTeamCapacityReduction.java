package com.openggf.game.launch;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.GameId;
import com.openggf.game.GameModule;
import com.openggf.game.save.SaveManager;
import com.openggf.game.save.SavePayloadReader;
import com.openggf.game.save.SaveSessionContext;
import com.openggf.game.save.SelectedTeam;
import com.openggf.game.session.WorldSession;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** The team-art refusal trims a team where the player chose it, and only there. */
class TestTeamCapacityReduction {
    @TempDir Path directory;

    private SonicConfigurationService config() {
        var config = SonicConfigurationService.createStandalone(directory.resolve("config"));
        config.setConfigValue(SonicConfiguration.TEST_MODE_ENABLED, false);
        return config;
    }

    private SonicConfigurationService reloaded() {
        return SonicConfigurationService.createStandalone(directory.resolve("config"));
    }

    private SaveManager saves() {
        return new SaveManager(directory.resolve("saves"));
    }

    @Test
    void configuredTeamIsTrimmedAndPersisted() throws Exception {
        var config = config();
        config.setConfigValue(SonicConfiguration.SIDEKICK_CHARACTER_CODE, "tails,knuckles,sonic");
        var offer = TeamCapacityReduction.resolve(config, null, "s3k", 2, saves());
        assertEquals(TeamCapacityReduction.Source.CONFIGURED_TEAM, offer.source());
        assertTrue(offer.reducible());
        offer.apply().run();
        assertEquals("tails,knuckles", config.getString(SonicConfiguration.SIDEKICK_CHARACTER_CODE));
        assertEquals("tails,knuckles", reloaded().getString(SonicConfiguration.SIDEKICK_CHARACTER_CODE));
    }

    @Test
    void hubLaunchTeamIsTrimmedInTheGamesLaunchProfile() throws Exception {
        var config = config();
        config.setConfigValue(SonicConfiguration.LAUNCH_S3K_SIDEKICK, "tails,knuckles,sonic");
        config.setSessionOverride(SonicConfiguration.SIDEKICK_CHARACTER_CODE, "tails,knuckles,sonic");
        var offer = TeamCapacityReduction.resolve(config, null, "s3k", 0, saves());
        assertEquals(TeamCapacityReduction.Source.LAUNCH_PROFILE, offer.source());
        offer.apply().run();
        assertEquals("none", reloaded().getString(SonicConfiguration.LAUNCH_S3K_SIDEKICK));
        assertEquals("", config.getString(SonicConfiguration.SIDEKICK_CHARACTER_CODE));
    }

    @Test
    void sessionOverrideFromElsewhereIsNotOffered() {
        var config = config();
        config.setConfigValue(SonicConfiguration.LAUNCH_S3K_SIDEKICK, "tails");
        // A recording, Stageplay or mod scene pinned this team for its session.
        config.setSessionOverride(SonicConfiguration.SIDEKICK_CHARACTER_CODE, "tails,knuckles,sonic");
        var offer = TeamCapacityReduction.resolve(config, null, "s3k", 1, saves());
        assertFalse(offer.reducible());
        assertEquals(1, offer.fittingSidekicks());
    }

    @Test
    void loadedSaveSlotTeamIsTrimmedInTheSlotKeepingItsProgress() throws Exception {
        var config = config();
        var saves = saves();
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("mainCharacter", "sonic");
        payload.put("sidekicks", List.of("tails", "knuckles", "tails"));
        payload.put("zone", 3);
        payload.put("lives", 7);
        saves.writeSlot("s3k", 2, payload);
        var team = new SelectedTeam("sonic", List.of("tails", "knuckles", "tails"));
        var world = world(GameId.S3K, SaveSessionContext.forSlot("s3k", 2, team, 3, 0));

        var offer = TeamCapacityReduction.resolve(config, world, "s3k", 1, saves);
        assertEquals(TeamCapacityReduction.Source.SAVE_SLOT, offer.source());
        offer.apply().run();

        var stored = saves.readSlotSummary("s3k", 2);
        assertTrue(stored.isLoadable());
        assertEquals(new SelectedTeam("sonic", List.of("tails")), SavePayloadReader.readTeam(stored.payload()));
        assertEquals(7, ((Number) stored.payload().get("lives")).intValue());
        assertEquals(3, ((Number) stored.payload().get("zone")).intValue());
    }

    @Test
    void newSlotTeamFromTheExtraTeamsListIsTrimmedInThatEntry() throws Exception {
        var config = config();
        config.setConfigValue(SonicConfiguration.DATA_SELECT_EXTRA_PLAYER_COMBOS,
                "knuckles,tails;sonic,tails,knuckles,sonic,tails");
        var team = new SelectedTeam("sonic", List.of("tails", "knuckles", "sonic", "tails"));
        var world = world(GameId.S3K, SaveSessionContext.forSlot("s3k", 4, team, 0, 0));

        var offer = TeamCapacityReduction.resolve(config, world, "s3k", 2, saves());
        assertEquals(TeamCapacityReduction.Source.EXTRA_TEAM, offer.source());
        offer.apply().run();
        assertEquals("knuckles,tails;sonic,tails,knuckles",
                reloaded().getString(SonicConfiguration.DATA_SELECT_EXTRA_PLAYER_COMBOS));
    }

    @Test
    void sessionTeamFromAModOrEditorIsNotOffered() {
        var config = config();
        config.setConfigValue(SonicConfiguration.SIDEKICK_CHARACTER_CODE, "tails");
        var team = new SelectedTeam("owner:hero", List.of("tails", "tails", "tails"));
        var world = world(GameId.S3K, SaveSessionContext.noSave("s3k", team, 0, 0));
        var offer = TeamCapacityReduction.resolve(config, world, "s3k", 1, saves());
        assertFalse(offer.reducible());
        assertEquals(TeamCapacityReduction.Source.FIXED, offer.source());
    }

    @Test
    void standaloneModTeamIsNotOffered() throws Exception {
        var config = config();
        var saves = saves();
        var team = new SelectedTeam("owner:hero", List.of("owner:a", "owner:b"));
        saves.writeSlot("mod", 1, Map.of("mainCharacter", "owner:hero", "sidekicks", List.of("owner:a", "owner:b")));
        var world = world(GameId.STANDALONE, SaveSessionContext.forSlot("mod", 1, team, 0, 0));
        assertFalse(TeamCapacityReduction.resolve(config, world, "s3k", 1, saves).reducible());
    }

    @Test
    void aMainCharacterThatAloneDoesNotFitHasNoOffer() {
        var config = config();
        config.setConfigValue(SonicConfiguration.SIDEKICK_CHARACTER_CODE, "tails,tails");
        var offer = TeamCapacityReduction.resolve(config, null, "s3k", -1, saves());
        assertFalse(offer.reducible());
        assertEquals(-1, offer.fittingSidekicks());
    }

    private static WorldSession world(GameId id, SaveSessionContext save) {
        WorldSession world = mock(WorldSession.class);
        GameModule module = mock(GameModule.class);
        when(module.getGameId()).thenReturn(id);
        when(world.getGameModule()).thenReturn(module);
        when(world.getSaveSessionContext()).thenReturn(save);
        return world;
    }
}
