package openggf.racing.server.tools;

import com.openggf.debug.playback.Bk2FrameInput;
import com.openggf.debug.playback.Bk2Movie;
import com.openggf.debug.playback.Bk2MovieLoader;
import com.openggf.net.ghost.GhostFrame;
import openggf.racing.server.tools.TimeAttackRouteTool.Route;
import openggf.racing.server.tools.TimeAttackVideoPeers.Playback;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;

class TestTimeAttackRoutes {
    private static Route route(int id) {
        int length = 8 + id;
        return new Route(IntStream.range(0, length).mapToObj(i -> new GhostFrame(
                id, i, 1, false, false, i == length - 1, 2, false)).toList(), id % 3);
    }

    @Test void requiresTheMaintainedBootPrefixButAllowsNewGameplay() throws IOException {
        var reference = new Bk2MovieLoader().load(Path.of(TimeAttackRouteTool.DEFAULT_MOVIE));
        var frames = new ArrayList<>(reference.getFrames().subList(0, 841));
        frames.set(840, new Bk2FrameInput(840, 0, 0, true, "|..|.......S|........|"));
        TimeAttackRouteTool.checkPrefix(new Bk2Movie(Path.of("new.bk2"), reference.getLogKey(),
                reference.getHeaderMetadata(), frames, 1), reference);
        frames.set(839, new Bk2FrameInput(839, 0, 0, true, "|..|.......S|........|"));
        IOException failure = assertThrows(IOException.class, () -> TimeAttackRouteTool.checkPrefix(
                new Bk2Movie(Path.of("bad.bk2"), reference.getLogKey(), reference.getHeaderMetadata(), frames, 1),
                reference));
        assertTrue(failure.getMessage().contains("frame 839"));
        assertThrows(IOException.class, () -> TimeAttackRouteTool.checkPrefix(
                new Bk2Movie(Path.of("short.bk2"), reference.getLogKey(), reference.getHeaderMetadata(),
                        frames.subList(0, 839), 1), reference));
    }

    @Test void loadsOnlyGhostFilesInNameOrderAndRejectsEmptyOrBrokenSets(@TempDir Path dir) throws IOException {
        Files.writeString(dir.resolve("run01.bk2.log"), "recorded");
        assertThrows(IOException.class, () -> TimeAttackRouteTool.readRoutes(dir));
        Path last = dir.resolve("run02.ghost");
        TimeAttackRouteTool.write(last, route(2));
        TimeAttackRouteTool.write(dir.resolve("run01.ghost"), route(1));
        assertEquals(List.of(route(2)), TimeAttackRouteTool.readRoutes(last));
        assertEquals(List.of(route(1), route(2)), TimeAttackRouteTool.readRoutes(dir));
        Files.writeString(last, "broken");
        assertThrows(IOException.class, () -> TimeAttackRouteTool.readRoutes(dir));
    }

    @Test void identifiesInadmissibleMovementBeforeJoiningTheRoom(@TempDir Path dir) throws IOException {
        var frames = List.of(new GhostFrame(1, 0xffff, 0, false, false, false, 2, false),
                new GhostFrame(1, 1, 0, false, false, false, 2, false),
                new GhostFrame(1, 38, 0, false, false, true, 2, false));
        TimeAttackRouteTool.write(dir.resolve("high.ghost"), new Route(frames, 0));
        IOException failure = assertThrows(IOException.class, () -> TimeAttackRouteTool.readRoutes(dir));
        assertTrue(failure.getMessage().contains("high.ghost frame 2"));
        assertEquals(failure.getMessage(), assertThrows(IOException.class,
                () -> TimeAttackRouteTool.readRoutes(dir.resolve("high.ghost"))).getMessage());
        assertEquals(1, GhostPackSchedule.admittedSourceFrame(0, 1, frames, 0));
    }

    @Test void staggerPreservesEveryPoseAndClockAcrossUnequalRoutes() {
        var routes = IntStream.range(0, 30).mapToObj(TestTimeAttackRoutes::route).toList();
        int[] uses = new int[routes.size()];
        for (int bot = 0; bot < 255; bot++) {
            Playback playback = new Playback(routes, bot);
            Route expected = routes.get(bot % routes.size());
            assertEquals(bot, playback.startFrame());
            int end = bot + expected.frames().size() - 1;
            assertEquals(end + 1, playback.remainingAtRecordedSpeed(-1));
            for (int elapsed = bot; elapsed <= end; elapsed++) {
                assertFalse(playback.finished());
                var pose = playback.next(elapsed);
                if (elapsed == bot) uses[pose.x()]++;
                assertEquals(expected.frames().get(elapsed - bot), pose);
                assertEquals(end - elapsed, playback.remainingAtRecordedSpeed(elapsed));
            }
            assertTrue(playback.finished());
            assertEquals(expected.firstInput(), playback.firstInput());
            assertEquals(expected.frames().size() - 1, playback.finishFrame());
        }
        for (int count : uses) assertTrue(count == 8 || count == 9);
    }

    @Test void singleRouteStillFollowsTheAdmittedPackSchedule() {
        Route route = route(20);
        // Original 28-pose recording, sampled at ticks 5, 10 and 15, then the last tick.
        int[][] expected = {{0, 8, 17, 26, 16}, {1, 1, 2, 3, 121}, {2, 6, 13, 20, 20}, {3, 3, 6, 9, 43}};
        for (int[] row : expected) {
            Playback playback = new Playback(List.of(route), row[0]);
            assertEquals(0, playback.startFrame());
            for (int elapsed = 0; elapsed <= row[4]; elapsed++) {
                GhostFrame frame = playback.next(elapsed);
                if (elapsed == 5 || elapsed == 10 || elapsed == 15) {
                    assertEquals(route.frames().get(row[elapsed / 5]), frame);
                }
                assertEquals(elapsed == row[4], playback.finished());
            }
            assertEquals(row[4], playback.finishFrame());
        }
    }
}
