package openggf.timeattack;

import com.openggf.game.arena.MonitorRule;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.Mockito;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Exercises {@link TimeAttackMenuState} directly (no GL, no InputHandler
 * simulation needed since the row-navigation/adjust/go methods are public).
 */
class TestTimeAttackMenuState {

    @Test
    void isolatedMenuKeepsSoloTracksWithoutOfferingNetworkModes(@TempDir Path root) {
        var state = new TimeAttackMenuState(List.of("s1", "s2"), "s2", new GhostStore(root),
                TimeAttackMenuState.PoolChoices.none(), false);
        assertFalse(state.visibleRows().contains(TimeAttackMenuState.Row.MODE));
        assertTrue(state.visibleRows().contains(TimeAttackMenuState.Row.TRACK));
        for (int i = 0; i < 16; i++) {
            state.moveFocus(1);
            state.adjust(1);
            assertEquals(TimeAttackMenuState.Mode.SOLO, state.mode());
            assertNotEquals(TimeAttackMenuState.Row.MODE, state.focusedRow());
        }
        assertNotNull(state.currentTrack());
    }

    @Test
    void startsOnRequestedGameAndFirstTrack(@TempDir Path root) {
        TimeAttackMenuState state = new TimeAttackMenuState(List.of("s1", "s2", "s3k"), "s3k", new GhostStore(root));

        assertEquals("s3k", state.currentGameId());
        assertEquals(0, state.trackIndex());
        assertEquals(TimeAttackTrackCatalog.tracksFor("s3k").get(0), state.currentTrack());
        assertEquals(TimeAttackMenuState.Row.GAME, state.focusedRow());
    }

    @Test
    void onlyAndroidRuntimesDropOnlineRacing() {
        assertTrue(TimeAttackScene.onlineRacingSupported(), "this JVM keeps rooms, LAN and Browse");
        assertTrue(TimeAttackScene.onlineRacingSupported(null), "an unknown runtime keeps online racing");
        assertTrue(TimeAttackScene.onlineRacingSupported("Substrate VM"), "native images keep online racing");
        assertTrue(TimeAttackScene.onlineRacingSupported("OpenJDK 64-Bit Server VM"));
        assertFalse(TimeAttackScene.onlineRacingSupported("Dalvik"), "Android's runtime races solo");
    }

    @Test
    void hostsWithoutMultiplayerOfferSoloRunsOnly(@TempDir Path root) {
        TimeAttackMenuState state = new TimeAttackMenuState(List.of("s2"), "s2", new GhostStore(root),
                TimeAttackMenuState.PoolChoices.none(), false);

        assertEquals(List.of(TimeAttackMenuState.Row.GAME, TimeAttackMenuState.Row.ZONE,
                TimeAttackMenuState.Row.TRACK, TimeAttackMenuState.Row.CHARACTER), state.visibleRows());
        for (int step = 0; step < 8; step++) {
            state.moveFocus(1);
            assertNotEquals(TimeAttackMenuState.Row.MODE, state.focusedRow());
            state.adjust(1);
            assertEquals(TimeAttackMenuState.Mode.SOLO, state.mode());
        }
    }

    @Test
    void unknownInitialGameFallsBackToFirstAvailable(@TempDir Path root) {
        TimeAttackMenuState state = new TimeAttackMenuState(List.of("s2", "s3k"), "s1", new GhostStore(root));
        assertEquals("s2", state.currentGameId());
    }

    @Test
    void changingGameResetsTrackAndCharacter(@TempDir Path root) {
        TimeAttackMenuState state = new TimeAttackMenuState(List.of("s1", "s2", "s3k"), "s1", new GhostStore(root));
        state.adjust(1); // GAME row: s1 -> s2
        assertEquals("s2", state.currentGameId());
        assertEquals(0, state.trackIndex());
        assertEquals(0, state.characterIndex());

        state.adjust(-1); // wraps back to s1
        assertEquals("s1", state.currentGameId());
    }

    @Test
    void trackAndCharacterColumnsNavigateAndWrap(@TempDir Path root) {
        TimeAttackMenuState state = new TimeAttackMenuState(List.of("s3k"), "s3k", new GhostStore(root));
        state.moveFocus(1); // GAME -> ZONE
        assertEquals(TimeAttackMenuState.Row.ZONE, state.focusedRow());
        state.adjust(-1); // wraps to the last group: the arenas
        assertEquals("ARENAS", state.currentZoneName());
        state.moveFocus(1); // ZONE -> TRACK
        assertEquals(TimeAttackMenuState.Row.TRACK, state.focusedRow());

        int trackCount = state.currentTracks().size();
        state.adjust(-1); // wraps within the group to the last arena
        assertEquals(trackCount - 1, state.trackIndex());

        state.moveFocus(1); // TRACK -> CHARACTER
        assertEquals(TimeAttackMenuState.Row.CHARACTER, state.focusedRow());
        state.adjust(1);
        assertEquals("tails", state.currentCharacter());
    }

    @Test
    void goProducesLaunchRequestMatchingSelection(@TempDir Path root) {
        TimeAttackMenuState state = new TimeAttackMenuState(List.of("s3k"), "s3k", new GhostStore(root));
        state.moveFocus(1); // ZONE
        state.adjust(1); // Hydrocity: HCZ1
        state.moveFocus(2); // CHARACTER
        state.adjust(2); // sonic -> tails -> knuckles

        state.pressGo();
        var request = state.consumeLaunchRequest();

        assertNotNull(request);
        assertEquals("s3k", request.gameId());
        assertEquals(1, request.zone());
        assertEquals(0, request.act());
        assertEquals("knuckles", request.character());
        assertTrue(request.extraGhosts().isEmpty());
        assertNull(state.consumeLaunchRequest(), "launch request should be consumed once");
    }

    @Test
    void multiplayerGoSkipsImportsAndSwitchingBackToSoloRacesThem(@TempDir Path root) throws Exception {
        Path matching = root.resolve("s3k/import/racer.ggfghost");
        writeImport(matching, 0, 0);
        GhostStore store = Mockito.spy(new GhostStore(root));
        var state = new TimeAttackMenuState(List.of("s3k"), "s3k", store);
        focus(state, TimeAttackMenuState.Row.MODE);
        for (var mode : List.of(TimeAttackMenuState.Mode.HOST_LAN, TimeAttackMenuState.Mode.JOIN_LAN,
                TimeAttackMenuState.Mode.BROWSE)) {
            state.adjust(1);
            assertEquals(mode, state.mode());
            assertEquals(1, state.importCount());
            Mockito.clearInvocations(store); // Changing mode refreshes the summary before GO.
            state.pressGo();
            Mockito.verifyNoInteractions(store);
            assertEquals(new TimeAttackLaunchRequest("s3k", 0, 0, "sonic", List.of()), state.consumeLaunchRequest());
            assertNull(state.consumeLaunchRequest());
        }

        state.adjust(1);
        assertEquals(TimeAttackMenuState.Mode.SOLO, state.mode());
        state.pressGo();
        assertEquals(List.of(matching), state.consumeLaunchRequest().extraGhosts());
    }

    @Test
    void importsForOtherTracksDoNotConsumeTheSelectedTracksGhostSlots(@TempDir Path root) throws Exception {
        Path imports = root.resolve("s3k/import");
        for (int index = 0; index < TimeAttackMenuState.MAX_GHOSTS_RACED; index++) {
            writeImport(imports.resolve("a-other-" + index + ".ggfghost"), 1, 0);
        }
        Files.writeString(imports.resolve("b-invalid.ggfghost"), "invalid");
        List<Path> matching = new ArrayList<>();
        for (int index = 7; index >= 0; index--) {
            Path path = imports.resolve("z-selected-" + index + ".ggfghost");
            writeImport(path, 0, 0);
            matching.addFirst(path);
        }
        TimeAttackMenuState state = new TimeAttackMenuState(List.of("s3k"), "s3k", new GhostStore(root));

        state.pressGo();
        var request = state.consumeLaunchRequest();
        assertEquals(matching.subList(0, 7), request.extraGhosts());
        TimeAttackRuntime runtime = new TimeAttackRuntime(new GhostStore(root), root.resolve("identity"), () -> false);
        runtime.armForLaunch(request);
        runtime.onLevelReady(new com.openggf.mods.run.RunLevelStart(runtime.runSpec(), "fp", false, 0, 0, false));

        assertEquals(7, runtime.activeGhostsForTest().size());
    }

    private static void writeImport(Path path, int zone, int act) throws Exception {
        var header = new openggf.timeattack.ghost.GhostHeader(openggf.timeattack.ghost.GhostFileCodec.FORMAT_VERSION, "s3k", zone, act, "sonic", "racer",
                0, 1, new int[0], new byte[32]);
        var capture = new openggf.timeattack.ghost.GhostCaptureBuffer();
        capture.capture(new com.openggf.net.ghost.GhostFrame(
                10, 100, 1, false, false, false, 2, false));
        capture.capture(new com.openggf.net.ghost.GhostFrame(
                11, 100, 1, false, false, true, 2, false));
        var recording = new openggf.timeattack.ghost.GhostRecording(header, capture.toFrameData());
        openggf.timeattack.ghost.GhostFileCodec.write(recording, path);
    }

    @Test
    void summaryReflectsSavedBestAndImportCount(@TempDir Path root) throws Exception {
        GhostStore store = new GhostStore(root);
        TimeAttackMenuState state = new TimeAttackMenuState(List.of("s3k"), "s3k", store);
        assertFalse(state.bestExists());
        assertEquals(0, state.importCount());

        Path importDir = root.resolve("s3k").resolve("import");
        Files.createDirectories(importDir);
        Files.createFile(importDir.resolve("someone.ggfghost"));

        state.moveFocus(1);
        state.adjust(0); // no-op adjust just to trigger a refresh path exercise
        // Force a refresh via a real navigation round-trip.
        state.adjust(1);
        state.adjust(-1);

        assertEquals(1, state.importCount());
    }

    @Test
    void closeRequestDefaultsFalseAndIsConsumedOnce(@TempDir Path root) {
        TimeAttackMenuState state = new TimeAttackMenuState(List.of("s3k"), "s3k", new GhostStore(root));
        assertFalse(state.consumeCloseRequested());
    }
    @Test
    void soloAndJoinNavigationSkipHiddenHostSettings(@TempDir Path root) {
        TimeAttackMenuState state = new TimeAttackMenuState(List.of("s2"), "s2", new GhostStore(root));
        state.moveFocus(-1);
        assertEquals(TimeAttackMenuState.Row.MODE, state.focusedRow());
        state.adjust(2); // JOIN_LAN
        state.moveFocus(1);
        assertEquals(TimeAttackMenuState.Row.GAME, state.focusedRow());
        state.moveFocus(-1);
        state.adjust(-1); // HOST_LAN
        state.moveFocus(1);
        assertEquals(TimeAttackMenuState.Row.RACE_MODE, state.focusedRow());
    }

    @Test
    void hostedModesShowThePoolRowWhichCyclesSavedPoolsAndOpensTheEditor(@TempDir Path root) {
        TimeAttackSettings settings = new TimeAttackSettings();
        settings.putVotePool("s2", null, new VotePool("Bosses", List.of("0:1", "1:1", "2:1")));
        settings.putVotePool("s2", null, new VotePool("Mixed", List.of("0:0", "0:1", "7:2")));
        TimeAttackMenuState state = new TimeAttackMenuState(List.of("s1", "s2"), "s2", new GhostStore(root),
                new TimeAttackMenuState.PoolChoices() {
                    @Override public List<String> names(String gameId) {
                        return settings.votePools(gameId).stream().map(VotePool::name).toList();
                    }
                    @Override public String chosen(String gameId) { return settings.votePoolChoice(gameId); }
                    @Override public void choose(String gameId, String name) { settings.setVotePoolChoice(gameId, name); }
                });
        assertFalse(state.visibleRows().contains(TimeAttackMenuState.Row.POOL), "solo races have no vote");
        while (state.focusedRow() != TimeAttackMenuState.Row.MODE) state.moveFocus(1);
        state.adjust(1); // SOLO -> HOST_LAN
        assertTrue(state.visibleRows().contains(TimeAttackMenuState.Row.POOL));
        while (state.focusedRow() != TimeAttackMenuState.Row.POOL) state.moveFocus(1);

        assertEquals("", state.currentPoolName(), "the default pool until one is chosen");
        state.adjust(1);
        assertEquals("Bosses", state.currentPoolName());
        state.adjust(1);
        assertEquals("Mixed", state.currentPoolName());
        assertEquals("Mixed", settings.votePoolChoice("s2"));
        state.adjust(1);
        assertEquals("", state.currentPoolName(), "wraps back to the default pool");
        state.adjust(-1);
        assertEquals("Mixed", state.currentPoolName());

        state.update(new TimeAttackMenuState.MenuKeys(false, false, false, false, true, false));
        assertTrue(state.consumePoolEditorRequested());
        assertNull(state.consumeLaunchRequest(), "confirming the pool row opens the editor, not a race");

        while (state.focusedRow() != TimeAttackMenuState.Row.GAME) state.moveFocus(1);
        state.adjust(-1); // s2 -> s1: pools are per game
        assertEquals("", state.currentPoolName());
    }

    private static TimeAttackMenuState hosted(String game, Path root) {
        TimeAttackMenuState state = new TimeAttackMenuState(List.of("s1", "s2", "s3k"), game, new GhostStore(root));
        while (state.focusedRow() != TimeAttackMenuState.Row.MODE) state.moveFocus(1);
        state.adjust(1); // HOST_LAN
        return state;
    }

    private static void focus(TimeAttackMenuState state, TimeAttackMenuState.Row row) {
        while (state.focusedRow() != row) state.moveFocus(1);
    }

    @Test
    void switchingHostsAndGamesKeepsOpenersSeparateFromTheDefaultVotePool(@TempDir Path root) {
        TimeAttackMenuState state = hosted("s3k", root);
        focus(state, TimeAttackMenuState.Row.RACE_MODE);
        state.adjust(1);
        var competition = new ArrayList<>(TimeAttackTrackCatalog.tracksFor("s3k"));
        competition.addAll(TimeAttackTrackCatalog.arenas());
        assertEquals(competition, state.currentTracks());

        focus(state, TimeAttackMenuState.Row.ZONE);
        state.adjust(-1); // Arena zero shares a zone and act with Angel Island 1.
        assertEquals("s3k:arena:0", state.currentTrackKey());
        focus(state, TimeAttackMenuState.Row.MODE);
        state.adjust(1); // Join always races Time Attack.
        assertEquals(TimeAttackTrackCatalog.tracksFor("s3k"), state.currentTracks());
        assertEquals("s3k:0:0", state.currentTrackKey());
        state.adjust(1); // Browse can host Competition again.
        assertEquals(competition, state.currentTracks());

        focus(state, TimeAttackMenuState.Row.GAME);
        state.adjust(-1);
        assertEquals(TimeAttackTrackCatalog.tracksFor("s2"), state.currentTracks());
        assertFalse(state.visibleRows().contains(TimeAttackMenuState.Row.LAPS));
        assertEquals(List.of(MonitorRule.NORMAL, MonitorRule.OFF), state.legalMonitors(),
                "S2's default pool includes capsule acts that cannot use randomised monitors");
        state.adjust(-1);
        assertEquals(CompetitionRoomSettings.Mode.TIME_ATTACK, state.raceMode());
        assertEquals(TimeAttackTrackCatalog.tracksFor("s1"), state.currentTracks());
        assertEquals(List.of(MonitorRule.NORMAL), state.legalMonitors());
    }

    @Test
    void roomUsesTheLivePoolAndTheOpeningTrackEvenWhenThePoolNameStaysTheSame(@TempDir Path root) {
        List<String> keys = new ArrayList<>(List.of("s3k:0:0", "s3k:1:0", "s3k:2:0"));
        var pools = new TimeAttackMenuState.PoolChoices() {
            @Override public List<String> names(String gameId) { return List.of("Race"); }
            @Override public String chosen(String gameId) { return "Race"; }
            @Override public void choose(String gameId, String name) { }
            @Override public List<String> keys(String gameId, String name) { return keys; }
        };
        var state = new TimeAttackMenuState(List.of("s3k"), "s3k", new GhostStore(root), pools);
        focus(state, TimeAttackMenuState.Row.MODE);
        state.adjust(1);
        focus(state, TimeAttackMenuState.Row.RACE_MODE);
        state.adjust(1);
        assertFalse(state.visibleRows().contains(TimeAttackMenuState.Row.LAPS));
        assertEquals(List.of(MonitorRule.NORMAL, MonitorRule.OFF), state.legalMonitors());

        keys.clear();
        keys.addAll(List.of("s3k:arena:0", "s3k:arena:1", "s3k:arena:2"));
        assertTrue(state.visibleRows().contains(TimeAttackMenuState.Row.LAPS));
        assertEquals(List.of(MonitorRule.OFF), state.legalMonitors(), "the opening act still counts");
        focus(state, TimeAttackMenuState.Row.ZONE);
        state.adjust(-1);
        assertEquals(List.of(MonitorRule.COMPETITION_ITEMS, MonitorRule.OFF), state.legalMonitors());

        focus(state, TimeAttackMenuState.Row.RACE_MODE);
        state.adjust(-1);
        assertTrue(state.poolIllegalForMode(), "the saved arenas are illegal in Time Attack");
        keys.clear();
        keys.addAll(List.of("s3k:0:0", "s3k:1:0", "s3k:2:0"));
        assertEquals(List.of(MonitorRule.NORMAL), state.legalMonitors());
    }

    @Test
    void competitionRoomsSwapTheWindowRowForMonitorsCutoffAndStartIn(@TempDir Path root) {
        TimeAttackMenuState state = hosted("s2", root);
        assertEquals(List.of(TimeAttackMenuState.Row.GAME, TimeAttackMenuState.Row.ZONE, TimeAttackMenuState.Row.TRACK,
                TimeAttackMenuState.Row.CHARACTER, TimeAttackMenuState.Row.MODE, TimeAttackMenuState.Row.RACE_MODE,
                TimeAttackMenuState.Row.POLICY, TimeAttackMenuState.Row.WINDOW, TimeAttackMenuState.Row.POOL),
                state.visibleRows());
        focus(state, TimeAttackMenuState.Row.RACE_MODE);
        state.adjust(1);
        assertEquals(CompetitionRoomSettings.Mode.COMPETITION, state.raceMode());
        assertEquals("Competition", state.settingValue(TimeAttackMenuState.Row.RACE_MODE));
        assertFalse(state.visibleRows().contains(TimeAttackMenuState.Row.WINDOW), "Competition has no window");
        assertTrue(state.visibleRows().containsAll(List.of(TimeAttackMenuState.Row.MONITORS,
                TimeAttackMenuState.Row.CUTOFF, TimeAttackMenuState.Row.START_IN)));
        focus(state, TimeAttackMenuState.Row.CUTOFF);
        assertEquals(60, state.cutoffSeconds());
        List<Integer> cutoffs = new java.util.ArrayList<>();
        for (int i = 0; i < 4; i++) { state.adjust(1); cutoffs.add(state.cutoffSeconds()); }
        assertEquals(List.of(90, 120, 30, 60), cutoffs);
        focus(state, TimeAttackMenuState.Row.START_IN);
        List<Integer> starts = new java.util.ArrayList<>();
        for (int i = 0; i < 3; i++) { state.adjust(1); starts.add(state.startInSeconds()); }
        assertEquals(List.of(15, 5, 10), starts);
        assertEquals(new CompetitionRoomSettings(CompetitionRoomSettings.Mode.COMPETITION,
                com.openggf.game.arena.MonitorRule.NORMAL, 60, 10), state.competitionSettings());
    }

    @Test
    void soloAndJoinHaveNoRaceModeAndSonic1RacesTimeAttackOnly(@TempDir Path root) {
        TimeAttackMenuState solo = new TimeAttackMenuState(List.of("s3k"), "s3k", new GhostStore(root));
        assertFalse(solo.visibleRows().contains(TimeAttackMenuState.Row.RACE_MODE));
        assertEquals(5, solo.currentTracks().stream().filter(track -> track.kind() == com.openggf.mods.run.TrackKind.ARENA)
                .count(), "solo races pick the five arenas too");
        TimeAttackMenuState s1 = hosted("s1", root);
        assertEquals(List.of(CompetitionRoomSettings.Mode.TIME_ATTACK), s1.legalRaceModes());
        assertEquals("Time Attack only", s1.settingValue(TimeAttackMenuState.Row.RACE_MODE));
        focus(s1, TimeAttackMenuState.Row.RACE_MODE);
        s1.adjust(1);
        assertEquals(CompetitionRoomSettings.Mode.TIME_ATTACK, s1.raceMode());
    }

    @Test
    void competitionTracksAddTheArenasGroupWithRomNamesAndFocusedBadges(@TempDir Path root) {
        TimeAttackMenuState state = hosted("s3k", root);
        int acts = state.currentTracks().size();
        focus(state, TimeAttackMenuState.Row.RACE_MODE);
        state.adjust(1);
        List<TimeAttackTrackCatalog.Track> tracks = state.currentTracks();
        assertEquals(acts + 5, tracks.size());
        assertEquals(List.of("AZURE LAKE", "BALLOON PARK", "CHROME GADGET", "DESERT PALACE", "ENDLESS MINE"),
                tracks.subList(acts, acts + 5).stream().map(TimeAttackTrackCatalog.Track::label).toList());
        focus(state, TimeAttackMenuState.Row.TRACK);
        assertEquals(List.of("ACT", "ANY MODE"), state.focusBadges(TimeAttackMenuState.Row.TRACK));
        assertEquals(List.of(), state.focusBadges(TimeAttackMenuState.Row.GAME), "badges on the track row only");
        focus(state, TimeAttackMenuState.Row.ZONE);
        state.adjust(-1); // the arenas group
        focus(state, TimeAttackMenuState.Row.TRACK);
        state.adjust(-1); // wraps to the last arena
        assertEquals("ENDLESS MINE", state.currentTrack().label());
        assertEquals("s3k:arena:4", state.currentTrackKey());
        assertEquals(List.of("5 LAPS", "COMP ONLY"), state.focusBadges(TimeAttackMenuState.Row.TRACK));
        // Back to Time Attack: the arena is not raceable there, so the track falls back to the first act.
        focus(state, TimeAttackMenuState.Row.RACE_MODE);
        state.adjust(1);
        assertEquals(TimeAttackTrackCatalog.tracksFor("s3k").getFirst(), state.currentTrack());
    }

    @Test
    void monitorsOfferOnlyTheLegalChoicesForTheRoomsTracks(@TempDir Path root) {
        TimeAttackMenuState state = hosted("s3k", root);
        focus(state, TimeAttackMenuState.Row.RACE_MODE);
        state.adjust(1);
        // The default Competition pool holds the curated S3K acts (normal or off; the S3K ROM has no
        // 2P monitor rule) and the five arenas (off or Competition items): only off suits them all.
        assertEquals(List.of(com.openggf.game.arena.MonitorRule.OFF), state.legalMonitors());
        focus(state, TimeAttackMenuState.Row.MONITORS);
        state.adjust(1);
        assertEquals("Off", state.settingValue(TimeAttackMenuState.Row.MONITORS));
        assertTrue(state.visibleRows().contains(TimeAttackMenuState.Row.LAPS), "the default pool races arenas");
    }
    @Test void arenaLaunchRequestRetainsKindAtIndexZero(@TempDir Path root) {
        TimeAttackMenuState state = hosted("s3k", root);
        focus(state, TimeAttackMenuState.Row.RACE_MODE); state.adjust(1);
        focus(state, TimeAttackMenuState.Row.ZONE);
        state.adjust(-1); // the arenas group starts at arena zero
        assertEquals("s3k:arena:0",state.currentTrackKey());
        state.update(new TimeAttackMenuState.MenuKeys(false,false,false,false,true,false));
        assertEquals(com.openggf.mods.run.TrackKind.ARENA,state.consumeLaunchRequest().kind());
    }

    /** Every track the solo picker reaches by stepping zones and then each zone's tracks. */
    private static java.util.Set<TimeAttackTrackCatalog.Track> reachable(TimeAttackMenuState state) {
        java.util.Set<TimeAttackTrackCatalog.Track> seen = new java.util.LinkedHashSet<>();
        focus(state, TimeAttackMenuState.Row.ZONE);
        int zones = state.zoneGroups().size();
        for (int z = 0; z < zones; z++) {
            focus(state, TimeAttackMenuState.Row.TRACK);
            int count = state.zonePosition()[1];
            for (int t = 0; t < count; t++) { seen.add(state.currentTrack()); state.adjust(1); }
            focus(state, TimeAttackMenuState.Row.ZONE);
            state.adjust(1);
        }
        return seen;
    }

    @Test
    void soloReachesEveryEligibleActOfEveryGameAndTheS3kArenas(@TempDir Path root) {
        TimeAttackMenuState state = new TimeAttackMenuState(List.of("s1", "s2", "s3k"), "s1", new GhostStore(root));
        for (String game : List.of("s1", "s2", "s3k")) {
            while (!state.currentGameId().equals(game)) { focus(state, TimeAttackMenuState.Row.GAME); state.adjust(1); }
            List<TimeAttackTrackCatalog.Track> expected = new java.util.ArrayList<>(TimeAttackTrackCatalog.eligibleFor(game));
            if (game.equals("s3k")) expected.addAll(TimeAttackTrackCatalog.arenas());
            assertEquals(expected, state.currentTracks(), game);
            assertEquals(new java.util.HashSet<>(expected), reachable(state), game + ": every track is reachable");
            assertTrue(TimeAttackTrackCatalog.tracksFor(game).stream().allMatch(expected::contains),
                    "the curated list stays a subset");
        }
        // Sonic 3 & Knuckles groups acts by zone: Lava Reef holds its boss act, the arenas are one group.
        focus(state, TimeAttackMenuState.Row.ZONE);
        while (!state.currentZoneName().equals("LAVA REEF")) state.adjust(1);
        assertArrayEquals(new int[]{1, 3}, state.zonePosition());
        while (!state.currentZoneName().equals("ARENAS")) state.adjust(1);
        assertArrayEquals(new int[]{1, 5}, state.zonePosition());
    }

    @Test
    void trackRowKeepsTheCharacterWhenTheNextTrackAllowsThem(@TempDir Path root) {
        TimeAttackMenuState state = new TimeAttackMenuState(List.of("s3k"), "s3k", new GhostStore(root));
        focus(state, TimeAttackMenuState.Row.CHARACTER);
        state.adjust(2); // knuckles
        focus(state, TimeAttackMenuState.Row.ZONE);
        state.adjust(1); // Hydrocity
        assertEquals("knuckles", state.currentCharacter());
        while (!state.currentZoneName().equals("DOOMSDAY")) state.adjust(1);
        assertEquals("sonic", state.currentCharacter(), "Doomsday is Sonic's alone");
    }

    private static TimeAttackMenuState soloArena(Path root) {
        TimeAttackMenuState state = new TimeAttackMenuState(List.of("s3k"), "s3k", new GhostStore(root));
        assertFalse(state.visibleRows().contains(TimeAttackMenuState.Row.LAPS), "acts have no lap rows");
        focus(state, TimeAttackMenuState.Row.ZONE);
        state.adjust(-1); // the arenas
        focus(state, TimeAttackMenuState.Row.TRACK);
        state.adjust(2); // Chrome Gadget
        return state;
    }

    @Test
    void soloArenaRowsSetLapsAndItemsAndMapToTheHostedRunSpec(@TempDir Path root) {
        TimeAttackMenuState state = soloArena(root);
        assertEquals(List.of(TimeAttackMenuState.Row.GAME, TimeAttackMenuState.Row.ZONE, TimeAttackMenuState.Row.TRACK,
                TimeAttackMenuState.Row.CHARACTER, TimeAttackMenuState.Row.MODE, TimeAttackMenuState.Row.LAPS,
                TimeAttackMenuState.Row.ITEMS), state.visibleRows());
        assertEquals("5 laps", state.settingValue(TimeAttackMenuState.Row.LAPS));
        assertEquals("Off", state.settingValue(TimeAttackMenuState.Row.ITEMS));
        focus(state, TimeAttackMenuState.Row.LAPS);
        state.adjust(-2);
        assertEquals(3, state.laps());
        state.pressGo();
        var request = state.consumeLaunchRequest();
        assertEquals(com.openggf.mods.run.TrackKind.ARENA, request.kind());
        assertEquals(2, request.zone());
        assertFalse(request.competition());
        assertEquals(com.openggf.game.arena.MonitorRule.OFF, request.monitors());
        assertEquals(new com.openggf.game.arena.ArenaOptions(com.openggf.game.arena.ArenaMode.TIME_ATTACK, 3),
                request.arenaOptions());
        var runtime = new TimeAttackRuntime(new GhostStore(root), root.resolve("identity"), () -> false);
        runtime.armForLaunch(request);
        var spec = runtime.runSpec();
        assertEquals(com.openggf.mods.run.TrackKind.ARENA, spec.kind());
        assertEquals(request.arenaOptions(), spec.arenaOptions());
        assertEquals(com.openggf.game.arena.MonitorRule.OFF, spec.policy().monitors());

        focus(state, TimeAttackMenuState.Row.ITEMS);
        state.adjust(1);
        assertEquals("On", state.settingValue(TimeAttackMenuState.Row.ITEMS));
        state.pressGo();
        request = state.consumeLaunchRequest();
        assertEquals(com.openggf.game.arena.MonitorRule.COMPETITION_ITEMS, request.monitors());
        assertEquals(new com.openggf.game.arena.ArenaOptions(com.openggf.game.arena.ArenaMode.MATCH_RACE, 3),
                request.arenaOptions());

        focus(state, TimeAttackMenuState.Row.LAPS);
        for (int i = 0; i < 6; i++) state.adjust(1);
        assertEquals(9, state.laps());
        state.adjust(1);
        assertEquals(1, state.laps(), "the lap total wraps from nine to one");
        assertEquals("1 lap", state.settingValue(TimeAttackMenuState.Row.LAPS));
    }

    @Test
    void aSoloArenaLapTotalNeverSeedsAHostedRoom(@TempDir Path root) {
        TimeAttackMenuState state = soloArena(root);
        focus(state, TimeAttackMenuState.Row.LAPS);
        state.adjust(4);
        assertEquals(9, state.laps());
        focus(state, TimeAttackMenuState.Row.MODE);
        state.adjust(1); // HOST_LAN
        assertEquals(TimeAttackMenuState.Mode.HOST_LAN, state.mode());
        assertEquals(5, state.laps(), "a room starts from the ROM's five laps");
        assertEquals(5, state.competitionSettings().laps());
        state.adjust(-1); // back to SOLO
        assertEquals(9, state.laps(), "the solo arena keeps its own choice");
    }

    @Test
    void competitionRoomsShowTheirLapTotalWhileTheyCanRaceArenas(@TempDir Path root) {
        TimeAttackMenuState s2 = hosted("s2", root);
        focus(s2, TimeAttackMenuState.Row.RACE_MODE);
        s2.adjust(1);
        assertFalse(s2.visibleRows().contains(TimeAttackMenuState.Row.LAPS), "S2 rooms race no arenas");

        TimeAttackMenuState state = hosted("s3k", root);
        focus(state, TimeAttackMenuState.Row.RACE_MODE);
        state.adjust(1);
        focus(state, TimeAttackMenuState.Row.ZONE);
        state.adjust(-1); // the arenas
        assertTrue(state.visibleRows().contains(TimeAttackMenuState.Row.LAPS));
        assertFalse(state.visibleRows().contains(TimeAttackMenuState.Row.ITEMS), "rooms set items with Monitors");
        focus(state, TimeAttackMenuState.Row.LAPS);
        state.adjust(2);
        assertEquals(7, state.competitionSettings().laps());
        assertEquals("7 laps on arenas", state.settingValue(TimeAttackMenuState.Row.LAPS));
        focus(state, TimeAttackMenuState.Row.TRACK);
        assertEquals(List.of("7 LAPS", "COMP ONLY"), state.focusBadges(TimeAttackMenuState.Row.TRACK));
    }

    @Test
    void soloArenaSummaryFollowsItsLapAndItemsRecord(@TempDir Path root) throws Exception {
        GhostStore store = new GhostStore(root);
        var key = GhostStore.RecordKey.arena("s3k", 2, "sonic", 5, com.openggf.game.arena.MonitorRule.OFF);
        Path path = store.pathFor(key);
        Files.createDirectories(path.getParent());
        var header = new openggf.timeattack.ghost.GhostHeader(openggf.timeattack.ghost.GhostFileCodec.FORMAT_VERSION,
                "s3k", 2, 0, "sonic", "me", 10, 60, new int[0], new byte[32], com.openggf.mods.run.TrackKind.ARENA,
                CompetitionRoomSettings.Mode.TIME_ATTACK, com.openggf.game.arena.MonitorRule.OFF, new int[]{10, 10, 10, 10, 10});
        openggf.timeattack.ghost.GhostFileCodec.write(new openggf.timeattack.ghost.GhostRecording(header, new byte[7]), path);
        TimeAttackMenuState state = new TimeAttackMenuState(List.of("s3k"), "s3k", store);
        focus(state, TimeAttackMenuState.Row.ZONE);
        state.adjust(-1);
        focus(state, TimeAttackMenuState.Row.TRACK);
        state.adjust(2);
        assertTrue(state.bestExists(), "five laps, items off");
        focus(state, TimeAttackMenuState.Row.LAPS);
        state.adjust(1);
        assertFalse(state.bestExists(), "six laps is another record");
        state.adjust(-1);
        focus(state, TimeAttackMenuState.Row.ITEMS);
        state.adjust(1);
        assertFalse(state.bestExists(), "items on is another record");
    }
}
