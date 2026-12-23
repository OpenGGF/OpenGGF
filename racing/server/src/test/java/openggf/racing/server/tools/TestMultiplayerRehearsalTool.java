package openggf.racing.server.tools;

import com.openggf.net.protocol.ControlMessage;
import openggf.timeattack.mp.RoomDirectory;
import openggf.timeattack.mp.ServerBrowserView;
import openggf.timeattack.ui.FakeViewInput;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.fail;
import static org.lwjgl.glfw.GLFW.*;

class TestMultiplayerRehearsalTool {
    @Test
    void relayGuestWaitsForTheHostAndPicksItsRoomOnEachVisit() throws Exception {
        var official = room("official-s1-rotation");
        var other = room("r-1");
        var host = room("r-2");
        var joined = new ArrayList<String>();
        var actions = new ServerBrowserView.Actions() {
            @Override public void join(ControlMessage.RoomSummary room) { joined.add(room.roomId()); }
            @Override public void create(String routing) { fail("unexpected create"); }
            @Override public void back() { fail("unexpected back"); }
        };
        var input = new FakeViewInput();
        var visible = new ArrayList<>(List.of(official, other));
        var directory = new RoomDirectory() {
            @Override public boolean isOpen() { return true; }
            @Override public CompletableFuture<ControlMessage.RoomListResult> listRooms(String gameId, int page) {
                return CompletableFuture.completedFuture(new ControlMessage.RoomListResult(List.copyOf(visible), page, 1));
            }
        };
        var browser = new ServerBrowserView(directory, "s1", actions, cue -> { }, () -> 0L);
        input.idle(browser::update);
        assertEquals(GLFW_KEY_UNKNOWN, MultiplayerRehearsalTool.hostedRoomKey(browser, host.roomId()));

        // Same display name, two different positions as other players leave.
        visible.add(host);
        for (int visit = 1; visit <= 2; visit++) {
            browser = new ServerBrowserView(directory, "s1", actions, cue -> { }, () -> 0L);
            input.idle(browser::update);
            for (int step = 0; step < visible.size(); step++) {
                int key = MultiplayerRehearsalTool.hostedRoomKey(browser, host.roomId());
                if (key == GLFW_KEY_ENTER) {
                    input.tapEnter(browser::update);
                    break;
                }
                assertEquals(GLFW_KEY_DOWN, key);
                input.tapDown(browser::update);
            }
            assertEquals(visit, joined.size());
            assertEquals(host.roomId(), joined.getLast());
            visible.remove(other);
        }
    }

    private static ControlMessage.RoomSummary room(String id) {
        return new ControlMessage.RoomSummary(id, "Time Attack", "s1", 0, 0, "OPEN", 1, 8, "RELAY", true);
    }
}
