package openggf.timeattack;

import com.openggf.i18n.UiLanguage;
import com.openggf.i18n.UiMessages;
import com.openggf.io.ModInputLimits;
import com.openggf.mods.ModMessageCatalog;
import com.openggf.mods.ModMessages;
import com.openggf.mods.run.TrackKind;
import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneKeys;
import com.openggf.mods.scene.SceneMouse;
import com.openggf.net.client.ClientRaceSession;
import com.openggf.net.client.RaceClient;
import com.openggf.net.protocol.ChatMode;
import com.openggf.net.protocol.ControlMessage;
import com.openggf.net.protocol.RoomAccessPolicy;
import openggf.timeattack.CompetitionHudState.MassStartPhase;
import openggf.timeattack.CompetitionHudState.SwapNotice;
import openggf.timeattack.mp.HudTextLayout;
import openggf.timeattack.mp.InviteCodeView;
import openggf.timeattack.mp.MultiplayerHudRenderer;
import openggf.timeattack.mp.MultiplayerHudState;
import openggf.timeattack.mp.MultiplayerRaceCoordinator;
import openggf.timeattack.mp.QuickChatChooser;
import openggf.timeattack.mp.RaceLobbyScreen;
import openggf.timeattack.mp.RaceLobbyView;
import openggf.timeattack.mp.RaceTransport;
import openggf.timeattack.mp.RoomAccessView;
import openggf.timeattack.mp.RoomDirectory;
import openggf.timeattack.mp.ServerBrowserView;
import openggf.timeattack.ui.CompetitionSamples;
import openggf.timeattack.ui.FakeViewInput;
import openggf.timeattack.ui.InkCanvas;
import openggf.timeattack.ui.MenuPage;
import openggf.timeattack.ui.ViewInput;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Every page but the menu ({@link TestTimeAttackScene}) in every language OpenGGF ships, at the narrowest
 * and the usual width: the text stays on the screen, and no line runs into another or slips under a
 * panel. A new translation that is too long for its place, or a layout with too little height for
 * Arabic or Thai, fails here.
 */
class TestTranslatedPages {
    private static final Path CATALOG = Path.of("racing/time-attack/src/main/resources/i18n");
    private static Map<String, String> documents;

    private final FakeViewInput input = new FakeViewInput();
    private final List<String> faults = new ArrayList<>();

    static Stream<String> languages() {
        return UiMessages.languages().stream().map(UiLanguage::tag);
    }

    /** Time Attack's messages in {@code language}, which becomes the interface language: restore English after. */
    static ModMessages messages(String language) throws IOException {
        if (documents == null) {
            Map<String, String> read = new TreeMap<>();
            try (Stream<Path> files = Files.walk(CATALOG)) {
                for (Path file : files.filter(path -> path.toString().endsWith(".arb")).toList()) {
                    read.put(CATALOG.relativize(file).toString().replace('\\', '/'), Files.readString(file));
                }
            }
            documents = read;
        }
        UiMessages.selectLanguage(language);
        return ModMessageCatalog.fromDocuments("time-attack", documents, ModInputLimits.production());
    }

    @AfterEach
    void restoreEnglish() {
        UiMessages.selectLanguage("en");
    }

    private void check(String page, Consumer<SceneCanvas> draw) {
        for (int width : new int[] {320, 400}) {
            InkCanvas canvas = new InkCanvas(width);
            draw.accept(canvas);
            for (String fault : canvas.faults()) faults.add(page + " at " + width + ": " + fault);
        }
    }

    /** Checks a page as it opens and after each of {@code moves} presses of Down, which keep the chosen row in view. */
    private void checkRows(String page, int moves, Consumer<ViewInput> update, Consumer<SceneCanvas> draw) {
        for (int row = 0; row <= moves; row++) {
            if (row > 0) input.tapDown(update);
            check(page + " row " + row, draw);
            InkCanvas canvas = new InkCanvas(320);
            draw.accept(canvas);
            if (!canvas.showsBox(MenuPage.FOCUS_FILL)) faults.add(page + " row " + row + " is out of view");
        }
    }

    private void assertNoFaults() {
        assertEquals("", String.join("\n", faults));
    }

    @ParameterizedTest
    @MethodSource("languages")
    void menuPagesKeepTheirTextApart(String language) throws IOException {
        ModMessages messages = messages(language);
        TimeAttackSettings settings = new TimeAttackSettings();
        settings.setDisplayName("Kit");
        SettingsView pages = new SettingsView(settings, () -> { }, cue -> { }, "s3k", "sonic", null, messages);
        checkRows("settings", 8, pages::update, pages::draw);
        ProfileView profile = new ProfileView(settings, "s3k", "sonic", null, () -> { }, cue -> { }, messages);
        checkRows("profile", 8, profile::update, profile::draw);
        VotePoolEditorView pools = new VotePoolEditorView(settings, "s3k", CompetitionRoomSettings.Mode.COMPETITION,
                () -> { }, cue -> { }, messages);
        checkRows("vote pools", 3, pools::update, pools::draw);
        assertNoFaults();
    }

    @ParameterizedTest
    @MethodSource("languages")
    void roomPagesKeepTheirTextApart(String language) throws IOException {
        ModMessages messages = messages(language);
        List<ControlMessage.RoomSummary> rooms = List.of(
                new ControlMessage.RoomSummary("a", "Arena night", "s3k", 2, 0, "OPEN", 12, 64, "RELAY", false,
                        "FULL_CHAT", "ARENA", "COMPETITION"),
                new ControlMessage.RoomSummary("b", "Gemütliche Ägypter", "s3k", 1, 0, "OPEN", 3, 8, "DIRECT", true,
                        "QUICK_CHAT"));
        for (List<ControlMessage.RoomSummary> listed : List.of(rooms, List.<ControlMessage.RoomSummary>of())) {
            ServerBrowserView.Actions actions = new ServerBrowserView.Actions() {
                @Override public void join(ControlMessage.RoomSummary room) { }
                @Override public void create(String routing) { }
                @Override public void back() { }
            };
            ServerBrowserView browser = new ServerBrowserView(directory(listed), "s3k", actions, cue -> { }, () -> 0L,
                    ChatMode.FULL_CHAT, messages);
            input.idle(browser::update);
            checkRows("room list of " + listed.size(), 3, browser::update, browser::draw);
        }
        for (RoomAccessView.Route route : RoomAccessView.Route.values()) {
            RoomAccessView access = new RoomAccessView(route, new RoomAccessView.Actions() {
                @Override public void create(boolean isPrivate, boolean membersInvite, String password) { }
                @Override public void cancelled() { }
            }, cue -> { }, messages);
            checkRows("new room " + route, 2, access::update, access::draw);
            input.tapRight(access::update);
            check("new room " + route + " changed", access::draw);
            input.tapKey(access::update, SceneKeys.F1);
            check("new room " + route + " details", access::draw);
        }
        for (String code : new String[] {null, "GREEN-HILL-RINGS-42", "HOST_IP:27900#" + "aB1_".repeat(21) + "YZ"}) {
            boolean manual = code != null && code.startsWith("HOST");
            InviteCodeView invite = new InviteCodeView(() -> new InviteCodeView.Snapshot(code, 3_599_000L, 1, true,
                    true, true, manual ? messages.text("access.sharing") : "", manual, true), action -> { }, cue -> { },
                    () -> 0L, messages);
            Consumer<ViewInput> update = frame -> invite.update(frame, SceneMouse.none());
            input.idle(update);
            check("invite " + code, invite::draw);
            input.tapEnter(update);
            checkRows("invite shown " + code, 2, update, invite::draw);
        }
        assertNoFaults();
    }

    @ParameterizedTest
    @MethodSource("languages")
    void lobbyPagesKeepTheirTextApart(String language) throws IOException {
        ModMessages messages = messages(language);
        ClientRaceSession room = session("ACT", "TIME_ATTACK");
        RaceLobbyView hosting = new RaceLobbyView(new MultiplayerRaceCoordinator(transport(), room), true,
                round("ACT", "TIME_ATTACK"), "CODE", () -> { }, chat -> { }, null, messages);
        hosting.setInviteAction(() -> { });
        check("host's lobby", hosting::draw);
        for (int row = 1; row <= 9; row++) {
            input.tapDown(hosting::update);
            check("host's lobby row " + row, hosting::draw);
        }
        input.tapKey(hosting::update, SceneKeys.F1);
        check("lobby details", hosting::draw);

        RaceLobbyView racing = new RaceLobbyView(new MultiplayerRaceCoordinator(transport(),
                session("ARENA", "COMPETITION")), false, round("ARENA", "COMPETITION"), null, () -> { }, chat -> { },
                null, messages);
        racing.setCompetitionSource(() -> CompetitionSamples.start(TrackKind.ARENA, MassStartPhase.LOADING));
        check("mass start", racing::draw);
        racing.setCompetitionSource(CompetitionSamples::lateJoin);
        check("late join", racing::draw);
        racing.setCompetitionSource(() -> CompetitionSamples.results(true));
        check("results", racing::draw);
        input.tapDown(racing::update);
        input.tapEnter(racing::update);
        check("results table", racing::draw);
        input.tapEnter(racing::update);
        check("lap times", racing::draw);
        assertNoFaults();
    }

    @ParameterizedTest
    @MethodSource("languages")
    void theRaceDisplayKeepsItsTextApart(String language) throws IOException {
        ModMessages messages = messages(language);
        for (MassStartPhase phase : List.of(MassStartPhase.LOADING, MassStartPhase.HELD)) {
            display("start " + phase, "COUNTDOWN", CompetitionSamples.start(TrackKind.ARENA, phase), false, messages);
        }
        display("cutoff", "RUNNING", CompetitionSamples.arena(true, SwapNotice.none(), true), false, messages);
        for (SwapNotice swap : List.of(SwapNotice.applied("Knuckles Fan"), SwapNotice.fallback())) {
            display("swap " + swap, "RUNNING", CompetitionSamples.arena(true, swap, false), false, messages);
        }
        display("act", "RUNNING", CompetitionSamples.act(true), false, messages);
        display("finish", "RUNNING", CompetitionSamples.results(true), true, messages);

        RaceLobbyScreen.RaceMenu menu = new RaceLobbyScreen.RaceMenu(false, messages);
        check("race menu", menu::draw);
        QuickChatChooser chat = new QuickChatChooser();
        chat.open();
        check("quick chat in a lobby", canvas -> chat.draw(canvas, "Green Hill 1", "ESC", messages));
        check("quick chat in a race", canvas -> chat.drawRace(canvas, "Green Hill 1", "T", messages));
        assertNoFaults();
    }

    private void display(String page, String phase, CompetitionHudState competition, boolean finished,
                         ModMessages messages) {
        MultiplayerHudState room = CompetitionSamples.room(phase, competition);
        TimeAttackHudState clock = new TimeAttackHudState(true, 6000, -1, Integer.MIN_VALUE, finished, false, "",
                competition);
        check(page, canvas -> {
            MultiplayerHudRenderer.render(canvas, room, 4096, 100, true, finished, messages);
            HudTextLayout.Panel panel = TimeAttackHud.layout(canvas.width(), canvas.height(), clock, 0, messages);
            if (panel != null) HudTextLayout.drawPanel(canvas, panel);
        });
    }

    private static ControlMessage.RoundConfig round(String track, String mode) {
        return new ControlMessage.RoundConfig("s3k", 2, 0, 300, "OPEN", null, track, mode,
                mode.equals("COMPETITION") ? "COMPETITION_ITEMS" : "ALL", 60);
    }

    private static ClientRaceSession session(String track, String mode) {
        ClientRaceSession session = new ClientRaceSession(() -> 0);
        session.applyJoin(new ControlMessage.JoinAccepted("t", 0, new ControlMessage.RoomDescriptor("Arena night",
                "s3k", 2, 0, "OPEN", null, 64, false, RoomAccessPolicy.PUBLIC, "FULL_CHAT", track, mode),
                new ControlMessage.RoundSnapshot("LOBBY", null, 0, 0, List.of())));
        session.onControl(new ControlMessage.RoomState(List.of(
                new ControlMessage.PlayerInfo(0, "abcdef", "Kit", "sonic"),
                new ControlMessage.PlayerInfo(1, "bbcdef", "Tails", "tails"),
                new ControlMessage.PlayerInfo(2, "cbcdef", "Knuckles Fan", "knuckles", true))));
        session.onControl(new ControlMessage.PlayerReady(1, true));
        session.onControl(new ControlMessage.ChatBroadcast(1, "Tails", "Hi all!"));
        return session;
    }

    private static RoomDirectory directory(List<ControlMessage.RoomSummary> rooms) {
        return new RoomDirectory() {
            @Override public boolean isOpen() { return true; }
            @Override public CompletableFuture<ControlMessage.RoomListResult> listRooms(String gameId, int page) {
                return CompletableFuture.completedFuture(new ControlMessage.RoomListResult(rooms, 0, 1));
            }
        };
    }

    private static RaceTransport transport() {
        return new RaceTransport() {
            @Override public List<RaceClient.InboundEvent> drainInbound() { return List.of(); }
            @Override public void sendControl(ControlMessage message) { }
            @Override public void sendBinary(byte[] bytes) { }
            @Override public int playerSlot() { return 0; }
            @Override public boolean isOpen() { return true; }
            @Override public void close() { }
        };
    }
}
