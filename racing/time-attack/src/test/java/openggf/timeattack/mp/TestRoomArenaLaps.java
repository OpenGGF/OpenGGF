package openggf.timeattack.mp;

import com.openggf.game.arena.ArenaMode;
import com.openggf.game.arena.ArenaOptions;
import com.openggf.game.arena.MonitorRule;
import com.openggf.mods.run.TrackKind;
import com.openggf.net.protocol.ControlJsonCodec;
import com.openggf.net.protocol.ControlMessage;
import openggf.timeattack.CompetitionRoomSettings;
import openggf.timeattack.TimeAttackRuntime;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** A Competition room's arena lap total: host setting -> round config -> wire -> launch -> RunSpec. */
class TestRoomArenaLaps {
    @Test
    void hostLapSettingReachesTheRunSpecAndTheRecordedStart(@TempDir Path dir) {
        var settings = new CompetitionRoomSettings(CompetitionRoomSettings.Mode.COMPETITION,
                MonitorRule.COMPETITION_ITEMS, 60, 10, 7);
        var setup = new RaceSession.RoundSetup("s3k", 3, 0, "knuckles", "OPEN", null, 300, null,
                TrackKind.ARENA, settings);
        ControlMessage.RoundConfig config = RaceSession.roundConfigFor(setup);
        assertEquals(7, config.laps());
        assertEquals("ITEMS", config.monitors());

        var codec = new ControlJsonCodec();
        var start = new ControlMessage.RoundStart(config, 1000, 61000,
                new ControlMessage.RaceLaunch(1, 1, config, "p", 0, "fp", "knuckles", 1000, 61000, false));
        var wire = (ControlMessage.RoundStart) codec.decode(codec.encode(null, start)).message();
        assertEquals(7, wire.config().laps());

        var request = RaceSession.launchRequestFor(wire.launch(), "knuckles");
        assertTrue(request.competition());
        assertEquals(new ArenaOptions(ArenaMode.MATCH_RACE, 7), request.arenaOptions());
        var runtime = new TimeAttackRuntime(new openggf.timeattack.GhostStore(dir), dir.resolve("id"), () -> false);
        runtime.armForLaunch(request);
        assertEquals(new ArenaOptions(ArenaMode.MATCH_RACE, 7), runtime.runSpec().arenaOptions());
        assertEquals(MonitorRule.COMPETITION_ITEMS, runtime.runSpec().policy().monitors());
    }

    @Test
    void actRoundsKeepDefaultArenaOptionsAndRoomSettingsBoundTheTotal() {
        var config = new ControlMessage.RoundConfig("s2", 0, 0, 60, "OPEN", null, "ACT", "COMPETITION", "OFF", 60, 10, 2);
        var request = RaceSession.launchRequestFor(
                new ControlMessage.RaceLaunch(1, 1, config, "p", 0, "fp", "sonic", 1000, 61000, false), "sonic");
        assertEquals(ArenaOptions.DEFAULT, request.arenaOptions());
        assertEquals(5, CompetitionRoomSettings.defaults().laps());
        assertThrows(IllegalArgumentException.class, () -> new CompetitionRoomSettings(
                CompetitionRoomSettings.Mode.COMPETITION, MonitorRule.OFF, 60, 10, 0));
        assertThrows(IllegalArgumentException.class, () -> new CompetitionRoomSettings(
                CompetitionRoomSettings.Mode.COMPETITION, MonitorRule.OFF, 60, 10, 10));
        assertEquals(List.of("9 LAPS", "COMP ONLY"), openggf.timeattack.ui.TrackBadges.of(
                openggf.timeattack.TimeAttackTrackCatalog.arenas().getFirst(), 9));
    }
}
