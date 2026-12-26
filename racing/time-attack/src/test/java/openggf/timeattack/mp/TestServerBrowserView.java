package openggf.timeattack.mp;

import com.openggf.mods.scene.SceneKeys;
import com.openggf.net.protocol.ControlMessage;
import openggf.timeattack.ui.FakeViewInput;
import openggf.timeattack.ui.MenuCue;
import openggf.timeattack.ui.RecordingSceneCanvas;
import org.junit.jupiter.api.Test;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The master room browser scene view. */
class TestServerBrowserView {
    private final FakeViewInput input = new FakeViewInput();
    private final List<MenuCue> cues = new ArrayList<>();
    private final RecordingActions actions = new RecordingActions();

    /** A directory that answers from scripted futures, then from a fixed room list. */
    private static final class Directory implements RoomDirectory {
        final Deque<CompletableFuture<ControlMessage.RoomListResult>> scripted = new ArrayDeque<>();
        final List<Integer> requestedPages = new ArrayList<>();
        List<ControlMessage.RoomSummary> rooms;
        boolean open = true;

        Directory(List<ControlMessage.RoomSummary> rooms) {
            this.rooms = rooms;
        }

        @Override public boolean isOpen() { return open; }

        @Override
        public CompletableFuture<ControlMessage.RoomListResult> listRooms(String gameId, int page) {
            assertEquals("s2", gameId);
            requestedPages.add(page);
            if (!scripted.isEmpty()) return scripted.poll();
            return CompletableFuture.completedFuture(new ControlMessage.RoomListResult(rooms, page, 1));
        }
    }

    private static final class RecordingActions implements ServerBrowserView.Actions {
        final List<ControlMessage.RoomSummary> joined = new ArrayList<>();
        final List<String> created = new ArrayList<>();
        int backs;
        int codes;

        @Override public void join(ControlMessage.RoomSummary room) { joined.add(room); }
        @Override public void create(String routing) { created.add(routing); }
        @Override public void back() { backs++; }
        @Override public void joinCode() { codes++; }
    }

    private long nowMillis;

    private void nextRefresh(ServerBrowserView view) {
        nowMillis += 2000;
        input.idle(view::update);
    }

    private ServerBrowserView browser(Directory directory) {
        return new ServerBrowserView(directory, "s2", actions, cues::add, () -> nowMillis);
    }

    private static ControlMessage.RoomSummary room(String id) {
        return new ControlMessage.RoomSummary(id, "Room " + id, "s2", 0, 0, "OPEN", 1, 8, "RELAY", true);
    }

    @Test
    void visibleActionsCreateAndRefresh() {
        Directory directory = new Directory(List.of());
        ServerBrowserView view = browser(directory);
        input.tapRight(view::update);
        input.tapEnter(view::update);
        assertEquals(List.of("DIRECT"), actions.created);
        input.tapDown(view::update);
        input.tapDown(view::update);
        input.tapEnter(view::update);
        nextRefresh(view);
        assertEquals(2, directory.requestedPages.size());
        assertTrue(actions.joined.isEmpty());
    }

    @Test
    void everyRoomRemainsReachablePastTheVisiblePage() {
        List<ControlMessage.RoomSummary> rooms = IntStream.range(0, 14).mapToObj(i ->
                new ControlMessage.RoomSummary("room" + i, "Room " + i, "s2", 0, 0,
                        "OPEN", 1, 8, "RELAY", true)).toList();
        ServerBrowserView view = browser(new Directory(rooms));
        for (int i = 0; i < 13; i++) input.tapDown(view::update);
        input.tapEnter(view::update);
        assertEquals(List.of(rooms.get(13)), actions.joined);
        input.tapDown(view::update);
        input.tapEnter(view::update);
        assertEquals(List.of("RELAY"), actions.created);
    }

    @Test
    void backWinsOverSimultaneousAccept() {
        ServerBrowserView view = browser(new Directory(List.of()));
        input.clear();
        input.back = true;
        input.accept = true;
        view.update(input);
        assertEquals(1, actions.backs);
        assertTrue(actions.created.isEmpty());
    }

    @Test
    void longRoomLabelsStayBoundedAndSelectionScrollsIntoView() {
        List<ControlMessage.RoomSummary> rooms = IntStream.range(0, 14).mapToObj(i ->
                new ControlMessage.RoomSummary("room" + i, "Room" + i + "-" + "long".repeat(30), "s2", 0, 0,
                        "OPEN", 1, 8, "RELAY", false)).toList();
        ServerBrowserView view = browser(new Directory(rooms));
        for (int i = 0; i < 13; i++) input.tapDown(view::update);
        RecordingSceneCanvas canvas = new RecordingSceneCanvas(320);
        view.draw(canvas);
        // Room names are player-chosen and drawn with the name font.
        assertTrue(canvas.shows("Room13-"));
        assertFalse(canvas.shows("Room0-"));
        canvas.assertFillsOnScreen();
    }

    @Test
    void transportCompletionOnlyPublishesDuringUpdateAndKeepsRoomIdentity() throws Exception {
        var a = room("a");
        var b = room("b");
        Directory directory = new Directory(List.of(a, b));
        var future = new CompletableFuture<ControlMessage.RoomListResult>();
        directory.scripted.add(CompletableFuture.completedFuture(new ControlMessage.RoomListResult(List.of(a, b), 0, 1)));
        directory.scripted.add(future);
        ServerBrowserView view = browser(directory);
        input.idle(view::update);
        input.tapDown(view::update);
        input.tapKey(view::update, SceneKeys.R);
        nextRefresh(view);
        Thread transport = new Thread(() -> future.complete(new ControlMessage.RoomListResult(List.of(b, a), 0, 1)));
        transport.start();
        transport.join();
        RecordingSceneCanvas canvas = new RecordingSceneCanvas(320);
        view.draw(canvas);
        int aTop = canvas.nameTopAnywhere("Room a");
        int bTop = canvas.nameTopAnywhere("Room b");
        assertTrue(aTop != Integer.MIN_VALUE && aTop < bTop, "Drawing must not consume transport results");
        input.tapEnter(view::update);
        assertEquals(List.of(b), actions.joined);
    }

    @Test
    void resultAfterLeavingCannotReviveBrowser() {
        Directory directory = new Directory(List.of());
        var future = new CompletableFuture<ControlMessage.RoomListResult>();
        directory.scripted.add(future);
        ServerBrowserView view = browser(directory);
        input.tapEscape(view::update);
        future.complete(new ControlMessage.RoomListResult(List.of(room("late")), 0, 1));
        input.tapEnter(view::update);
        assertEquals(1, actions.backs);
        assertTrue(actions.joined.isEmpty());
        assertTrue(actions.created.isEmpty());
    }

    @Test
    void disappearedSelectionMovesToRefreshRatherThanJoiningReplacement() {
        var a = room("a");
        var b = room("b");
        Directory directory = new Directory(List.of(a, b));
        var future = new CompletableFuture<ControlMessage.RoomListResult>();
        directory.scripted.add(CompletableFuture.completedFuture(new ControlMessage.RoomListResult(List.of(a, b), 0, 1)));
        directory.scripted.add(future);
        ServerBrowserView view = browser(directory);
        input.idle(view::update);
        input.tapKey(view::update, SceneKeys.R);
        nextRefresh(view);
        future.complete(new ControlMessage.RoomListResult(List.of(b), 0, 1));
        input.tapEnter(view::update);
        assertTrue(actions.joined.isEmpty());
        assertTrue(actions.created.isEmpty());
        nextRefresh(view);
        assertEquals(3, directory.requestedPages.size());
    }

    @Test
    void pagingBoundariesStaySilentAndRefreshFailureIsAnnouncedOnceOnUpdate() {
        ControlMessage.RoomSummary room = new ControlMessage.RoomSummary("room", "Room", "s2", 0, 0,
                "OPEN", 1, 8, "RELAY", true);
        Directory directory = new Directory(List.of(room));
        CompletableFuture<ControlMessage.RoomListResult> refresh = new CompletableFuture<>();
        directory.scripted.add(CompletableFuture.completedFuture(new ControlMessage.RoomListResult(List.of(room), 0, 1)));
        directory.scripted.add(refresh);
        ServerBrowserView view = browser(directory);
        input.tapLeft(view::update);
        input.tapRight(view::update);
        assertTrue(cues.isEmpty(), cues.toString());
        input.tapEnter(view::update);
        assertEquals(List.of(room), actions.joined);
        input.tapDown(view::update); // Create
        input.tapEnter(view::update);
        assertEquals(List.of("RELAY"), actions.created);
        input.tapDown(view::update); // Code
        input.tapDown(view::update); // Refresh
        input.tapEnter(view::update);
        assertEquals(List.of(MenuCue.CONFIRM, MenuCue.NAVIGATE, MenuCue.CONFIRM, MenuCue.NAVIGATE, MenuCue.NAVIGATE, MenuCue.CONFIRM), cues);
        nextRefresh(view);
        refresh.completeExceptionally(new IllegalStateException("Offline"));
        assertEquals(MenuCue.CONFIRM, cues.getLast(), "A transport callback must not report feedback");
        input.idle(view::update);
        assertEquals(MenuCue.ERROR, cues.getLast());
        int count = cues.size();
        input.idle(view::update);
        assertEquals(count, cues.size(), "One failed request is announced once");
        RecordingSceneCanvas canvas = new RecordingSceneCanvas(320);
        view.draw(canvas);
        assertTrue(canvas.shows("Room list unavailable"), canvas.joined());
    }

    @Test
    void lostMasterConnectionIsShownAndRefreshIsRefused() {
        Directory directory = new Directory(List.of());
        ServerBrowserView view = browser(directory);
        directory.open = false;
        input.idle(view::update);
        cues.clear();
        input.tapKey(view::update, SceneKeys.R);
        assertEquals(List.of(MenuCue.ERROR), cues);
        RecordingSceneCanvas canvas = new RecordingSceneCanvas(320);
        view.draw(canvas);
        assertTrue(canvas.shows("Master connection lost"), canvas.joined());
    }
    @Test
    void joinByCodeIsAVisibleActionAndHasAKeyboardShortcut() {
        ServerBrowserView view = browser(new Directory(List.of()));
        input.idle(view::update);
        input.tapDown(view::update);
        input.tapEnter(view::update);
        assertEquals(1, actions.codes);
        input.tapKey(view::update, SceneKeys.J);
        assertEquals(2, actions.codes);
        for (int width : new int[] {320, 400, 800}) {
            RecordingSceneCanvas canvas = new RecordingSceneCanvas(width);
            view.draw(canvas);
            canvas.assertFillsOnScreen();
            assertTrue(canvas.shows("Join by code"));
        }
    }

    @Test
    void browserShowsEffectiveRoomMode() {
        ControlMessage.RoomSummary room = new ControlMessage.RoomSummary("room", "Room", "s2", 0, 0,
                "OPEN", 1, 8, "RELAY", true, "QUICK_CHAT");
        ServerBrowserView view = new ServerBrowserView(new Directory(List.of(room)), "s2", actions,
                cues::add, () -> 0L, com.openggf.net.protocol.ChatMode.FULL_CHAT);
        input.idle(view::update);
        RecordingSceneCanvas wide = new RecordingSceneCanvas(400);
        view.draw(wide);
        assertTrue(wide.shows("RELAY") && wide.shows("QUICK CHAT"), wide.joined());
        wide.assertFillsOnScreen();
        // A 320-pixel row gives the chat mode way to the sharing label; Details names it.
        RecordingSceneCanvas canvas = new RecordingSceneCanvas(320);
        view.draw(canvas);
        assertTrue(canvas.shows("RELAY") && canvas.shows("SHARED TIMES"), canvas.joined());
        canvas.assertFillsOnScreen();
        input.tapKey(view::update, SceneKeys.F1);
        String details = openggf.timeattack.ui.FullTextReaderProbe.readAll(input, view::update, view::draw,
                view::detailsVisibleLines, view::detailsFirstLine);
        assertTrue(details.contains(com.openggf.net.protocol.ChatMode.QUICK_CHAT.label()), details);
    }

    @Test
    void theCreateRowNeverPromisesRelayFullChatTheMasterWillNotGrant() {
        // The master caps relay chat (production: Quick Chat) without announcing it; direct rooms keep the choice.
        ServerBrowserView view = new ServerBrowserView(new Directory(List.of()), "s2", actions,
                cues::add, () -> 0L, com.openggf.net.protocol.ChatMode.FULL_CHAT);
        input.idle(view::update);
        for (int width : new int[] {320, 400}) {
            RecordingSceneCanvas canvas = new RecordingSceneCanvas(width);
            view.draw(canvas);
            canvas.assertFillsOnScreen();
            assertTrue(canvas.shows("Relay, quick chat"), canvas.joined());
            assertFalse(canvas.shows("full chat"), "a relay room is never promised Full Chat");
        }
        input.tapRight(view::update);
        RecordingSceneCanvas direct = new RecordingSceneCanvas(320);
        view.draw(direct);
        assertTrue(direct.shows("Direct, full chat"), "the player's own host keeps Full Chat");
        input.tapKey(view::update, SceneKeys.F1);
        String details = openggf.timeattack.ui.FullTextReaderProbe.readAll(input, view::update, view::draw,
                view::detailsVisibleLines, view::detailsFirstLine);
        assertTrue(details.contains("Direct, full chat"), details);

        ServerBrowserView off = new ServerBrowserView(new Directory(List.of()), "s2", actions,
                cues::add, () -> 0L, com.openggf.net.protocol.ChatMode.OFF);
        input.idle(off::update);
        RecordingSceneCanvas quiet = new RecordingSceneCanvas(320);
        off.draw(quiet);
        assertTrue(quiet.shows("Relay, chat off"), "a stricter request is kept");
    }

    @Test
    void aRefusedCreateStaysWholeOverAnEmptyListUntilThePlayerActs() {
        long[] now = {0};
        Directory directory = new Directory(List.of());
        ServerBrowserView view = new ServerBrowserView(directory, "s2", actions, cues::add, () -> now[0]);
        input.idle(view::update);
        view.showStatus(RaceSession.NEW_PLAYER_CANNOT_HOST);
        for (int pass = 0; pass < 2; pass++) {
            for (int width : new int[] {320, 400}) {
                RecordingSceneCanvas canvas = new RecordingSceneCanvas(width);
                view.draw(canvas);
                canvas.assertFillsOnScreen();
                assertTrue(canvas.shows(RaceSession.NEW_PLAYER_CANNOT_HOST), "the whole refusal is drawn at " + width);
            }
            // The next automatic refresh must not replace the refusal.
            int requests = directory.requestedPages.size();
            now[0] += 2100;
            input.idle(view::update);
            input.idle(view::update);
            assertTrue(directory.requestedPages.size() > requests, "the room list refreshed");
        }
        input.tapDown(view::update);
        RecordingSceneCanvas moved = new RecordingSceneCanvas(320);
        view.draw(moved);
        assertFalse(moved.shows(RaceSession.NEW_PLAYER_CANNOT_HOST), "moving on clears the report");
    }

    @Test
    void browserLabelsTheTimesSharedInCasualRooms() {
        ControlMessage.RoomSummary room = new ControlMessage.RoomSummary("room", "Room", "s2", 0, 0,
                "OPEN", 1, 8, "RELAY", false);
        ServerBrowserView view = browser(new Directory(List.of(room)));
        input.idle(view::update);

        for (int width : new int[] {320, 400}) {
            RecordingSceneCanvas canvas = new RecordingSceneCanvas(width);
            view.draw(canvas);
            canvas.assertFillsOnScreen();
            assertTrue(canvas.shows("SHARED TIMES") && canvas.shows("UNVERIFIED"), canvas.joined());
            assertFalse(canvas.shows("NO SHARED TIMES"), "casual hosts send named standings to the room");
        }
        input.tapKey(view::update, SceneKeys.F1);
        String details = openggf.timeattack.ui.FullTextReaderProbe.readAll(input, view::update, view::draw,
                view::detailsVisibleLines, view::detailsFirstLine).replaceAll("\\s+", " ");
        assertTrue(details.contains("Times shared in this room · Unverified"), details);
        assertTrue(details.contains("Room members see names and times"), details);
        assertTrue(details.contains("recorded inputs"), details);
    }

    @Test
    void readsTheCompleteSelectedRoomAndFailureBeforeJoining() {
        String name = "部屋e\u0301🚀".repeat(35) + "ROOM_NAME_TAIL";
        var room = new ControlMessage.RoomSummary("id", name, "s2", 0, 0, "OPEN", 1, 8, "RELAY", true);
        ServerBrowserView view = browser(new Directory(List.of(room)));
        input.idle(view::update);
        view.showStatus("Join failed " + "reason ".repeat(90) + "ERROR_TAIL");
        input.tapKey(view::update, SceneKeys.F1);
        String read = openggf.timeattack.ui.FullTextReaderProbe.readAll(input, view::update, view::draw,
                view::detailsVisibleLines, view::detailsFirstLine);
        assertTrue(read.contains(openggf.timeattack.ui.FullTextReader.readable(name)));
        assertTrue(read.contains("ERROR_TAIL"));
        input.tapEnter(view::update);
        assertTrue(actions.joined.isEmpty());
        assertTrue(actions.created.isEmpty());
        assertEquals(0, actions.codes);
        assertEquals(0, actions.backs);
    }


    @Test
    void roomsShowTheirTrackAndACompetitionModeTag() {
        ControlMessage.RoomSummary arena = new ControlMessage.RoomSummary("a", "Arena night", "s3k", 2, 0, "OPEN", 3, 8,
                "RELAY", false, "FULL_CHAT", "ARENA", "COMPETITION");
        ControlMessage.RoomSummary act = new ControlMessage.RoomSummary("b", "Practice", "s3k", 0, 0, "OPEN", 1, 8,
                "DIRECT", true, "FULL_CHAT");
        RoomDirectory directory = new RoomDirectory() {
            @Override public boolean isOpen() { return true; }
            @Override public CompletableFuture<ControlMessage.RoomListResult> listRooms(String gameId, int page) {
                return CompletableFuture.completedFuture(new ControlMessage.RoomListResult(List.of(arena, act), 0, 1));
            }
        };
        ServerBrowserView view = new ServerBrowserView(directory, "s3k", actions, cues::add, () -> 0L);
        input.idle(view::update);
        input.idle(view::update);
        for (int width : new int[] {320, 400}) {
            RecordingSceneCanvas canvas = new RecordingSceneCanvas(width);
            view.draw(canvas);
            assertTrue(canvas.shows("CHROME GADGET"), "the arena's ROM zone name, from its track key");
            assertTrue(canvas.shows("ANGEL ISLAND 1"));
            assertTrue(canvas.shows("COMPETITION") && canvas.shows("TIME ATTACK"),
                    "listed modes differ, so every room carries its mode tag");
            assertTrue(canvas.shows("UNVERIFIED"), "an unverified Competition room publishes labelled times");
            assertTrue(canvas.shows("SHARED TIMES"), "both rooms say their times stay in the room");
            canvas.assertFillsOnScreen();
        }
        input.tapKey(view::update, SceneKeys.F1);
        String details = openggf.timeattack.ui.FullTextReaderProbe.readAll(input, view::update, view::draw,
                view::detailsVisibleLines, view::detailsFirstLine);
        assertTrue(details.contains("Competition") && details.contains("Chrome Gadget"), details);
    }

    @Test
    void officialRoomsCarryAnOfficialTagAndSayNobodyHostsThem() {
        ControlMessage.RoomSummary official = new ControlMessage.RoomSummary(OfficialRooms.roomId("s2-classics"),
                "Official Sonic 2 Classics Room", "s2", 0, 0, "OPEN", 3, 16, "RELAY", false, "QUICK_CHAT");
        ControlMessage.RoomSummary mine = new ControlMessage.RoomSummary("r-7", "Mine", "s2", 1, 0, "OPEN", 1, 8,
                "RELAY", false, "QUICK_CHAT");
        ServerBrowserView view = browser(new Directory(List.of(official, mine)));
        input.idle(view::update);
        for (int width : new int[] {320, 400}) {
            RecordingSceneCanvas canvas = new RecordingSceneCanvas(width);
            view.draw(canvas);
            assertTrue(canvas.shows("OFFICIAL"), "the official room is marked at " + width);
            assertTrue(canvas.shows("3/16"), "its player count still shows at " + width);
            canvas.assertFillsOnScreen();
        }
        input.tapKey(view::update, SceneKeys.F1);
        String details = openggf.timeattack.ui.FullTextReaderProbe.readAll(input, view::update, view::draw,
                view::detailsVisibleLines, view::detailsFirstLine);
        assertTrue(details.contains("Official Sonic 2 Classics Room") && details.contains("official room"), details);
        assertTrue(details.contains("Rounds start on their own"), details);
    }

    @Test
    void fastPageChangeAndRefreshShareOneLaterRequest() {
        Directory directory = new Directory(List.of(room("b")));
        directory.scripted.add(CompletableFuture.completedFuture(
                new ControlMessage.RoomListResult(List.of(room("a")), 0, 2)));
        var now = new java.util.concurrent.atomic.AtomicLong(100);
        ServerBrowserView view = new ServerBrowserView(directory, "s2", actions, cues::add, now::get);
        input.idle(view::update);
        now.set(200);
        input.tapRight(view::update);
        input.tapKey(view::update, SceneKeys.R);
        assertEquals(List.of(0), directory.requestedPages);
        now.set(2100);
        input.idle(view::update);
        assertEquals(List.of(0, 1), directory.requestedPages);
        assertFalse(cues.contains(MenuCue.ERROR));
    }

    @Test
    void disappearingLastPageFetchesTheRemainingRooms() {
        Directory directory = new Directory(List.of(room("back")));
        directory.scripted.add(CompletableFuture.completedFuture(
                new ControlMessage.RoomListResult(List.of(room("a")), 0, 2)));
        directory.scripted.add(CompletableFuture.completedFuture(
                new ControlMessage.RoomListResult(List.of(), 1, 1)));
        var now = new java.util.concurrent.atomic.AtomicLong(100);
        ServerBrowserView view = new ServerBrowserView(directory, "s2", actions, cues::add, now::get);
        input.idle(view::update);
        input.tapRight(view::update);
        now.set(2100);
        input.idle(view::update);
        input.idle(view::update);
        now.set(4100);
        input.idle(view::update);
        input.idle(view::update);
        assertEquals(0, directory.requestedPages.getLast());
        RecordingSceneCanvas canvas = new RecordingSceneCanvas(320);
        view.draw(canvas);
        assertTrue(canvas.shows("1 of 1"), canvas.joined());
    }

    @Test
    void failedJoinSurvivesAutomaticRecoveryFromADisappearingPage() {
        Directory directory = new Directory(List.of(room("back")));
        directory.scripted.add(CompletableFuture.completedFuture(
                new ControlMessage.RoomListResult(List.of(room("a")), 0, 2)));
        directory.scripted.add(CompletableFuture.completedFuture(
                new ControlMessage.RoomListResult(List.of(room("last")), 1, 2)));
        directory.scripted.add(CompletableFuture.completedFuture(
                new ControlMessage.RoomListResult(List.of(), 1, 1)));
        ServerBrowserView view = browser(directory);
        input.idle(view::update);
        input.tapRight(view::update);
        nextRefresh(view);
        input.idle(view::update);
        input.tapEnter(view::update);
        assertEquals(List.of(room("last")), actions.joined);
        view.showStatus("Join failed");

        for (int page : List.of(1, 0)) {
            nextRefresh(view);
            input.idle(view::update);
            assertEquals(page, directory.requestedPages.getLast());
            RecordingSceneCanvas canvas = new RecordingSceneCanvas(320);
            view.draw(canvas);
            assertTrue(canvas.shows("Join failed"), canvas.joined());
        }
    }

    @Test
    void downBeforeTheFirstReplyReachesCreate() {
        Directory directory = new Directory(List.of());
        directory.scripted.add(new CompletableFuture<>());
        ServerBrowserView view = browser(directory);
        input.tapDown(view::update);
        input.tapEnter(view::update);
        assertEquals(List.of("RELAY"), actions.created);
    }
}
