package openggf.racing.server.tools;

import com.openggf.control.MenuInput;
import com.openggf.game.GameMode;
import com.openggf.game.GameServices;
import com.openggf.debug.playback.Bk2FrameInput;
import com.openggf.debug.playback.Bk2Movie;
import com.openggf.debug.playback.Bk2MovieLoader;
import com.openggf.debug.playback.RecordedInputSnapshots;
import com.openggf.tools.TimeAttackVideoCaptureTool;

import java.io.BufferedWriter;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

import static org.lwjgl.glfw.GLFW.*;

/**
 * Launch rehearsal: one real engine client per JVM drives the shipped Time Attack menus against a
 * real master. Two processes (host and guest) coordinate through marker files in a shared signal
 * directory and record PNG stills, {@code events.jsonl} and {@code result.txt}.
 *
 * <p>Scenarios: {@code relay} (a NEW guest's create is refused; the host creates a public RELAY
 * room; the guest discovers and joins it; both ready, race S1 GHZ1 from the maintained controller
 * movie to a natural finish and see both standings; the guest leaves and rejoins), {@code private}
 * (password room joined by code: a wrong password is refused, the right one admitted),
 * {@code official} (one NEW guest: the master's configured official room lists first and is
 * joined, readied, started with nobody hosting, raced, left and rejoined),
 * {@code down} (browsing a master that is not running shows an error), {@code lan} (master Off,
 * Host LAN and Join LAN by invite) and {@code solo} (master Off, a solo run to the finish).
 *
 * <p>Inputs: OUTPUT_DIR (also the process working directory: identity/ and ghosts/ live there),
 * ROM_ROOT, ROLE (host, guest or solo), SCENARIO, SIGNAL_DIR and, except for lan/solo, MASTER
 * ({@code wss://host:port/master} or a bare name). Display-free (surfaceless EGL). Paced at 60 Hz
 * wall clock because room presence and countdowns are wall-clock. Never prepares trust: after its
 * first browse the host writes its fingerprint to {@code host.identity} and waits for the
 * operator to grant a host admission (or confirm one) and create {@code operator.admitted}.
 * Origin: 0.8 production master rehearsal, 2026-12-18 (racing/deploy/README.md).
 */
public final class MultiplayerRehearsalTool implements AutoCloseable {
    private static final String PASSWORD = "rehearsal-password-0042";
    private static final String WRONG_PASSWORD = "not-the-password-0042";
    private static final int SECOND = 60;

    private final Path out;
    private final Path signals;
    private final String role;
    private final TimeAttackVideoCaptureTool capture;
    private final BufferedWriter events;
    private final Bk2Movie movie;
    private Object scene;
    private Object session;
    private Object menu;
    private boolean driving;
    private boolean finished;
    private int movieFrame;
    private Bk2FrameInput previous;
    private long started;
    private String stage = "boot";

    private MultiplayerRehearsalTool(Path out, Path romRoot, String role, String scenario, Path signals,
                                     String master) throws Exception {
        this.out = out.toAbsolutePath();
        this.signals = signals.toAbsolutePath();
        this.role = role;
        Files.createDirectories(this.out);
        Files.createDirectories(this.signals);
        int lanPort;
        try (ServerSocket socket = new ServerSocket(0)) {
            lanPort = socket.getLocalPort();
        }
        boolean masterOff = scenario.equals("lan") || scenario.equals("solo");
        Path settings = this.out.resolve("profile/saves/mods/time-attack/settings.txt");
        Files.createDirectories(settings.getParent());
        Files.writeString(settings, "displayName=Rehearsal " + role.substring(0, 1).toUpperCase(Locale.ROOT)
                + role.substring(1) + "\nhostPort=" + lanPort + "\nminimap=true\n"
                + (masterOff ? "masterMode=off\n" : "masterMode=custom\nmasterCustom=" + master + "\n"));
        events = Files.newBufferedWriter(this.out.resolve("events.jsonl"), StandardCharsets.UTF_8,
                StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        movie = new Bk2MovieLoader().load(romRoot.resolve(TimeAttackRouteTool.DEFAULT_MOVIE));
        capture = new TimeAttackVideoCaptureTool(this.out, romRoot, 320, 224);
        capture.beforeFrame(ignored -> before());
        capture.afterFrame(ignored -> pace());
    }

    // ---- frame hooks -------------------------------------------------------------------------

    /** Drives the controller movie only while the race run is live and the room allows play. */
    private void before() {
        try {
            if (!driving || finished || capture.engine().getCurrentGameMode() != GameMode.LEVEL) return;
            Object coordinator = session == null ? null : call(session, "coordinator");
            if (coordinator != null && (boolean) call(coordinator, "holdGameplay")) return;
            Bk2FrameInput current = movieFrame + TimeAttackRouteTool.MOVIE_START < movie.getFrameCount()
                    ? movie.getFrame(movieFrame + TimeAttackRouteTool.MOVIE_START)
                    : new Bk2FrameInput(0, 0, 0, false, 0, 0, false, "neutral");
            capture.input().setLogicalOverride(RecordedInputSnapshots.fromBk2(current, previous));
            previous = current;
            movieFrame++;
        } catch (Exception failure) {
            throw new RuntimeException(failure);
        }
    }

    private void pace() {
        try {
            if (driving && !finished && session != null) {
                Object runtime = field(session, "runtime");
                if (runtime == null && scene != null) runtime = fieldOrNull(scene, "runtime");
                var camera = GameServices.cameraOrNull();
                var player = camera == null ? null : camera.getFocusedSprite();
                if (player != null && player.getDead()) throw new IllegalStateException("player died at input " + movieFrame);
                if (runtime != null && (boolean) call(runtime, "isAttemptFinished")) {
                    finished = true;
                    capture.input().clearLogicalOverride();
                    event("natural-finish", "movieFrames=" + movieFrame);
                }
            }
            long frame = capture.frameNumber();
            if (started == 0) started = System.nanoTime() - frame * 1_000_000_000L / SECOND;
            long remaining = started + frame * 1_000_000_000L / SECOND - System.nanoTime();
            if (remaining > 0) TimeUnit.NANOSECONDS.sleep(remaining);
        } catch (Exception failure) {
            throw new RuntimeException(failure);
        }
    }

    // ---- helpers -----------------------------------------------------------------------------

    private void event(String name, String detail) throws Exception {
        String line = "{\"frame\":" + capture.frameNumber() + ",\"role\":\"" + role + "\",\"stage\":\"" + stage
                + "\",\"event\":\"" + name + "\",\"detail\":\"" + escape(detail) + "\",\"utc\":\""
                + java.time.Instant.now() + "\"}";
        events.write(line + "\n");
        events.flush();
        System.out.println(line);
    }

    private static String escape(String text) {
        return text == null ? "" : text.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", " | ");
    }

    private void chapter(String name) throws Exception {
        stage = name;
        event("stage", name);
    }

    private void still(String name) throws Exception {
        capture.png(role + "-" + name + ".png");
    }

    private void await(BooleanSupplier ready, int frames, String what) throws Exception {
        for (int i = 0; !ready.getAsBoolean() && i < frames; i++) capture.frame();
        if (!ready.getAsBoolean()) {
            still("timeout-" + what.replaceAll("[^a-z0-9]+", "-"));
            throw new IllegalStateException("timed out: " + what + " at " + stage + " (state " + state()
                    + ", notice " + visibleStatus() + ")");
        }
    }

    private void signal(String name, String content) throws Exception {
        Path temp = signals.resolve("." + name + ".tmp");
        Files.writeString(temp, content == null ? "" : content);
        Files.move(temp, signals.resolve(name), java.nio.file.StandardCopyOption.ATOMIC_MOVE);
        event("signal", name);
    }

    /** Runs frames (keeping the network pumped) until the peer's marker exists; returns its text. */
    private String awaitSignal(String name, int seconds) throws Exception {
        Path file = signals.resolve(name);
        await(() -> Files.exists(file), seconds * SECOND, "signal " + name);
        return Files.readString(file);
    }

    private String state() {
        try { return session == null ? "none" : call(session, "state").toString(); }
        catch (Exception failure) { throw new RuntimeException(failure); }
    }

    /** Refusals go to the browser or back to the menu. Match the notice, in any language. */
    private boolean showsNotice(String id) {
        try {
            Object browser = field(scene, "browser");
            Object message = browser == null ? field(scene, "statusMessage") : field(browser, "status");
            return id.equals(call(message, "id"));
        } catch (Exception failure) {
            throw new IllegalStateException("cannot read the multiplayer notice", failure);
        }
    }

    /** The browser message and current scene and session status, for the rehearsal log. */
    private String visibleStatus() {
        try {
            StringBuilder text = new StringBuilder();
            Object browser = field(scene, "browser");
            if (browser != null) text.append("browser=").append(field(browser, "status")).append(' ');
            Object status = call(scene, "currentStatus");
            if (status != null && !status.toString().isEmpty()) text.append("scene=").append(status).append(' ');
            Object sessionStatus = call(session, "status");
            if (sessionStatus != null && !sessionStatus.toString().isEmpty()) text.append("session=").append(sessionStatus);
            return text.toString().strip();
        } catch (Exception failure) {
            return "unreadable: " + failure;
        }
    }

    private void type(String text) throws Exception {
        for (int i = 0; i < text.length(); ) {
            int codepoint = text.codePointAt(i);
            MenuInput.handleCharEvent(capture.input(), codepoint);
            capture.frame();
            i += Character.charCount(codepoint);
        }
    }

    private Object coordinator() throws Exception { return call(session, "coordinator"); }

    private Object raceSession() throws Exception {
        Object coordinator = coordinator();
        return coordinator == null ? null : field(coordinator, "session");
    }

    private int rosterSize() {
        try {
            Object race = raceSession();
            return race == null ? 0 : ((List<?>) call(race, "players")).size();
        } catch (Exception failure) { throw new RuntimeException(failure); }
    }

    private List<?> standings() {
        try {
            Object race = raceSession();
            return race == null ? List.of() : (List<?>) call(race, "standings");
        } catch (Exception failure) { throw new RuntimeException(failure); }
    }

    // ---- menu navigation ---------------------------------------------------------------------

    private void openMenu() throws Exception {
        capture.openTimeAttack();
        scene = capture.openScene();
        session = field(scene, "session");
        menu = field(scene, "state");
        chapter("Time Attack menu");
        capture.frames(SECOND);
        for (int i = 0; i < 8 && !"s1".equals(call(menu, "currentGameId")); i++) capture.tap(GLFW_KEY_RIGHT);
        if (!"s1".equals(call(menu, "currentGameId"))) throw new IllegalStateException("Sonic 1 unavailable");
    }

    /** Selects a MODE value (SOLO, HOST_LAN, JOIN_LAN or BROWSE; the row wraps), then presses GO. */
    private void chooseModeAndGo(String target, String invite) throws Exception {
        int mode = rows().indexOf("MODE");
        if (mode < 0) throw new IllegalStateException("Time Attack mode row missing");
        focusRow(mode);
        for (int i = 0; i < 4 && !target.equals(call(menu, "mode").toString()); i++) capture.tap(GLFW_KEY_RIGHT);
        if (!target.equals(call(menu, "mode").toString())) throw new IllegalStateException("mode " + target + " unavailable");
        int window = rows().indexOf("WINDOW");          // hosts: the shortest round, so the room returns to its lobby
        if (role.equals("host") && window >= 0) {
            focusRow(window);
            for (int i = 0; i < 4 && (int) call(menu, "windowSeconds") != 60; i++) capture.tap(GLFW_KEY_LEFT);
        }
        int count = rows().size();                     // the mode can change which rows show
        if (invite != null) {
            focusRow(count);                           // LAN INVITE sits after the setting rows
            capture.tap(GLFW_KEY_ENTER);
            type(invite);
            capture.tap(GLFW_KEY_ENTER);
        }
        focusRow(count + (invite != null ? 1 : 0));   // START RUN / GO
        still("menu-before-go");
        capture.tap(GLFW_KEY_ENTER);
    }

    /** Moves the menu cursor (setting rows, then the invite row when joining, GO and Settings). */
    private void focusRow(int index) throws Exception {
        for (int i = 0; i < 24 && (int) field(scene, "focus") != index; i++) {
            capture.tap((int) field(scene, "focus") < index ? GLFW_KEY_DOWN : GLFW_KEY_UP);
        }
        if ((int) field(scene, "focus") != index) throw new IllegalStateException("menu focus " + index + " unreachable");
    }

    private List<String> rows() throws Exception {
        return ((List<?>) call(menu, "visibleRows")).stream().map(Object::toString).toList();
    }

    private void browse() throws Exception {
        chooseModeAndGo("BROWSE", null);
        await(() -> state().equals("BROWSING"), 30 * SECOND, "server browser");
        capture.frames(SECOND);
        chapter("Browsing");
    }

    /**
     * The real first-host procedure: the client made its identity when it first connected, so
     * publish its fingerprint (SHA-256 of identity/player-identity.pub) as {@code host.identity}
     * and wait for the operator's {@code operator.admitted} marker after a host-admission grant.
     */
    private void awaitAdmission() throws Exception {
        Path pub = out.resolve("identity/player-identity.pub");
        await(() -> Files.exists(pub), 10 * SECOND, "player identity");
        String fingerprint = java.util.HexFormat.of().formatHex(
                java.security.MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(pub)));
        event("identity", fingerprint);
        signal("host.identity", fingerprint);
        awaitSignal("operator.admitted", 900);
    }

    private String lobbyRoomId() throws Exception {
        String id = (String) field(session, "masterRoomId");
        if (id == null || id.isBlank()) throw new IllegalStateException("lobby has no master room ID");
        return id;
    }

    private void checkJoinedRoom(String expected) throws Exception {
        if (!expected.equals(lobbyRoomId())) throw new IllegalStateException("joined a different room from the host");
        event("joined-room", expected);
    }

    private static int roomIndex(List<?> rooms, String roomId) throws Exception {
        for (int i = 0; i < rooms.size(); i++) {
            if (roomId.equals(call(rooms.get(i), "roomId"))) return i;
        }
        return -1;
    }

    /** A refresh can reorder the rows between key presses. Only confirm the host's own room. */
    static int hostedRoomKey(Object browser, String roomId) throws Exception {
        int target = roomIndex((List<?>) field(browser, "rooms"), roomId);
        if (target < 0) return GLFW_KEY_UNKNOWN;
        if (!field(browser, "focus").toString().equals("ROOMS")) return GLFW_KEY_DOWN;
        int selected = (int) field(browser, "selected");
        if (selected == target) return GLFW_KEY_ENTER;
        return selected < target ? GLFW_KEY_DOWN : GLFW_KEY_UP;
    }

    private void awaitListedRoom(String what) throws Exception {
        awaitListedRoom(what, null);
    }

    /** Refresh until the desired room is selected. Only the official scenario expects row zero. */
    private void awaitListedRoom(String what, String hostedId) throws Exception {
        await(() -> {
            try {
                Object browser = field(scene, "browser");
                if (browser == null) return false;
                if (hostedId != null) {
                    int key = hostedRoomKey(browser, hostedId);
                    if (key == GLFW_KEY_ENTER) return true;
                    if (key != GLFW_KEY_UNKNOWN) {
                        capture.tap(key);
                        return false;
                    }
                } else if (!((List<?>) field(browser, "rooms")).isEmpty()) {
                    return true;
                }
                if (capture.frameNumber() % (2 * SECOND) == 0 && !(boolean) field(browser, "refreshInFlight")) {
                    capture.tap(GLFW_KEY_R);
                }
                return false;
            } catch (Exception failure) { throw new RuntimeException(failure); }
        }, 60 * SECOND, what);
        event("discovered", String.valueOf(field(field(scene, "browser"), "rooms")));
    }

    /** The browser's rows wrap (rooms, then Create, Code, Refresh, Page): move by its own focus. */
    private void selectFirstRoom() throws Exception {
        Object browser = field(scene, "browser");
        for (int i = 0; i < 12 && !(field(browser, "focus").toString().equals("ROOMS")
                && (int) field(browser, "selected") == 0); i++) {
            capture.tap(field(browser, "focus").toString().equals("ROOMS") ? GLFW_KEY_UP : GLFW_KEY_DOWN);
        }
        if (!field(browser, "focus").toString().equals("ROOMS")) throw new IllegalStateException("room list unreachable");
    }

    /** From the browser: C creates a room on the chosen route, then the access form. */
    private void createRoom(boolean privateRoom) throws Exception {
        capture.tap(GLFW_KEY_C);
        await(() -> fieldOrNull(scene, "accessView") != null, 5 * SECOND, "room access form");
        if (privateRoom) {
            capture.tap(GLFW_KEY_RIGHT);               // ACCESS: Private
            capture.tap(GLFW_KEY_DOWN);                // PASSWORD
            capture.tap(GLFW_KEY_ENTER);
            type(PASSWORD);
            capture.tap(GLFW_KEY_ENTER);
        }
        capture.tap(GLFW_KEY_DOWN);
        capture.tap(GLFW_KEY_DOWN);
        still(privateRoom ? "private-access-form" : "public-access-form");
        capture.tap(GLFW_KEY_ENTER);                   // CREATE
    }

    private Object fieldOrNull(Object target, String name) {
        try { return field(target, name); } catch (Exception failure) { return null; }
    }

    /** Escape backs out of any results or details page first; the lobby's own Escape leaves. */
    private void leaveRoom() throws Exception {
        for (int i = 0; i < 6 && (state().equals("LOBBY") || state().equals("RACING")); i++) {
            capture.tap(GLFW_KEY_ESCAPE);
            capture.frames(SECOND / 2);
            event("escape", "state=" + state());
        }
        await(() -> !state().equals("LOBBY") && !state().equals("RACING"), 10 * SECOND, "leaving the room");
        event("left-room", "state=" + state());
    }

    private void readyUp() throws Exception {
        capture.tap(GLFW_KEY_ENTER);                   // focus starts on READY
        // A lone player's ready can start an official room's round at once, and a round start
        // clears every ready flag: a started round is the proof that the ready landed.
        await(() -> {
            try {
                Object coordinator = coordinator();
                Object race = field(coordinator, "session");
                String phase = String.valueOf(call(race, "phase"));
                return phase.equals("COUNTDOWN") || phase.equals("RUNNING")
                        || (boolean) race.getClass().getMethod("isReady", int.class)
                        .invoke(race, (int) call(race, "localSlot"));
            } catch (Exception failure) { throw new RuntimeException(failure); }
        }, 10 * SECOND, "local ready");
        event("ready", "roster=" + rosterSize());
    }

    private void raceToFinish() throws Exception {
        await(() -> state().equals("RACING"), 60 * SECOND, "race launch");
        driving = true;
        finished = false;
        movieFrame = 0;
        previous = null;
        await(() -> capture.engine().getCurrentGameMode() == GameMode.LEVEL, 30 * SECOND, "race level");
        chapter("Racing GHZ1");
        capture.frames(10 * SECOND);
        still("race-midway");
        await(() -> finished, 120 * SECOND, "natural finish");
        still("race-finished");
        driving = false;
    }

    // ---- scenarios ---------------------------------------------------------------------------

    private void relayHost() throws Exception {
        openMenu();
        awaitSignal("guest.create-refused", 180);
        browse();
        still("browser-empty");
        awaitAdmission();
        createRoom(false);
        await(() -> state().equals("LOBBY"), 30 * SECOND, "own relay lobby");
        chapter("Hosting public RELAY room");
        still("lobby-created");
        signal("host.room-created", lobbyRoomId());
        await(() -> rosterSize() >= 2, 120 * SECOND, "guest joins");
        event("roster", "players=" + rosterSize());
        readyUp();
        awaitSignal("guest.ready", 60);
        capture.frames(SECOND);
        still("lobby-all-ready");
        capture.tap(GLFW_KEY_DOWN);                    // START ROUND
        capture.tap(GLFW_KEY_SPACE);
        chapter("Round start");
        raceToFinish();
        await(() -> standings().size() >= 2, 60 * SECOND, "both standings");
        event("standings", String.valueOf(standings()));
        signal("host.finished", String.valueOf(standings()));
        await(() -> state().equals("LOBBY"), 150 * SECOND, "lobby after round");
        event("round-closed", "state=" + state());
        awaitSignal("guest.left", 120);
        await(() -> rosterSize() == 1, 30 * SECOND, "guest departure seen");
        event("roster", "after guest left: " + rosterSize());
        awaitSignal("guest.rejoined", 120);
        await(() -> rosterSize() == 2, 30 * SECOND, "guest reconnect seen");
        event("roster", "after guest rejoined: " + rosterSize());
        capture.frames(SECOND);
        still("lobby-guest-back");
        awaitSignal("guest.done", 60);
        leaveRoom();
        signal("host.done", "");
    }

    private void relayGuest() throws Exception {
        openMenu();
        browse();
        // A NEW identity on this master may join but not host.
        createRoom(false);
        await(() -> state().equals("LOBBY") || showsNotice("session.notice.new_player_host"),
                30 * SECOND, "create refusal");
        capture.frames(2 * SECOND);
        still("new-identity-create-refused");
        event("create-refused", visibleStatus());
        if (state().equals("LOBBY")) throw new IllegalStateException("a NEW identity created a room");
        signal("guest.create-refused", visibleStatus());
        String roomId = awaitSignal("host.room-created", 300).strip();
        if (!state().equals("BROWSING")) browse();
        awaitListedRoom("room discovered", roomId);
        still("browser-room-listed");
        capture.tap(GLFW_KEY_ENTER);
        await(() -> state().equals("LOBBY"), 30 * SECOND, "joined lobby");
        checkJoinedRoom(roomId);
        chapter("Joined public RELAY room");
        await(() -> rosterSize() >= 2, 10 * SECOND, "roster with host");
        still("lobby-joined");
        readyUp();
        signal("guest.ready", "");
        raceToFinish();
        await(() -> standings().size() >= 2, 60 * SECOND, "both standings");
        event("standings", String.valueOf(standings()));
        awaitSignal("host.finished", 120);
        await(() -> state().equals("LOBBY"), 150 * SECOND, "lobby after round");
        event("round-closed", "state=" + state());
        capture.frames(2 * SECOND);
        still("after-round");
        leaveRoom();
        signal("guest.left", "");
        capture.frames(2 * SECOND);
        // Reconnect: browse again and rejoin the same room with the same identity.
        if (!state().equals("BROWSING")) browse();
        awaitListedRoom("room listed again", roomId);
        capture.tap(GLFW_KEY_ENTER);
        await(() -> state().equals("LOBBY"), 30 * SECOND, "rejoined lobby");
        checkJoinedRoom(roomId);
        await(() -> rosterSize() >= 2, 10 * SECOND, "roster after rejoin");
        chapter("Rejoined");
        still("lobby-rejoined");
        signal("guest.rejoined", "");
        capture.frames(2 * SECOND);
        signal("guest.done", "");
        awaitSignal("host.done", 60);
        leaveRoom();
    }

    /**
     * One NEW guest and an official room the master was configured with (S1 GHZ1 first, the
     * player build's fingerprint): it is listed first, joined, started by readying with nobody
     * hosting, raced to a natural finish, and still listed to rejoin after the player leaves.
     */
    private void officialGuest() throws Exception {
        openMenu();
        browse();
        awaitListedRoom("official room listed");
        Object first = ((List<?>) field(field(scene, "browser"), "rooms")).getFirst();
        String roomId = (String) first.getClass().getMethod("roomId").invoke(first);
        if (!openggf.timeattack.mp.OfficialRooms.isOfficial(roomId)) {
            throw new IllegalStateException("the first listed room is not an official room: " + roomId);
        }
        event("official-listed", roomId);
        still("browser-official-listed");
        selectFirstRoom();
        capture.tap(GLFW_KEY_ENTER);
        await(() -> state().equals("LOBBY"), 30 * SECOND, "joined official lobby");
        chapter("Joined official room");
        still("official-lobby");
        readyUp();
        chapter("Round starts with nobody hosting");
        raceToFinish();
        await(() -> !standings().isEmpty(), 60 * SECOND, "own standing");
        event("standings", String.valueOf(standings()));
        // The round runs to the room's configured window (at most ten minutes), then its results.
        await(() -> state().equals("LOBBY"), 12 * 60 * SECOND, "lobby after round");
        event("round-closed", "state=" + state());
        still("official-after-round");
        leaveRoom();
        capture.frames(2 * SECOND);
        if (!state().equals("BROWSING")) browse();
        awaitListedRoom("official room listed after leaving");
        selectFirstRoom();
        capture.tap(GLFW_KEY_ENTER);
        await(() -> state().equals("LOBBY"), 30 * SECOND, "rejoined official lobby");
        chapter("Rejoined official room");
        still("official-rejoined");
        leaveRoom();
    }

    private void privateHost() throws Exception {
        openMenu();
        browse();
        awaitAdmission();
        createRoom(true);
        await(() -> state().equals("LOBBY"), 30 * SECOND, "private lobby");
        chapter("Hosting private RELAY room");
        capture.frames(SECOND);
        Object lobby = field(scene, "lobby");          // the lobby's Room invite fetches and shows the code
        // The lobby takes menu input once its level has loaded behind it; keep pressing until it moves.
        for (int i = 0; i < 40 && !field(field(scene, "lobby"), "focus").toString().equals("INVITE"); i++) {
            capture.tap(GLFW_KEY_DOWN);
            capture.frames(10);
        }
        event("lobby-focus", String.valueOf(field(field(scene, "lobby"), "focus")));
        lobby = field(scene, "lobby");
        if (!field(lobby, "focus").toString().equals("INVITE")) throw new IllegalStateException("no Room invite action");
        capture.tap(GLFW_KEY_ENTER);                   // ROOM INVITE opens on SHOW
        capture.frames(SECOND / 2);
        capture.tap(GLFW_KEY_ENTER);                   // SHOW fetches the code from the master
        await(() -> {
            try { return call(raceSession(), "invite") != null; }
            catch (Exception failure) { throw new RuntimeException(failure); }
        }, 15 * SECOND, "room invite code");
        Object invite = call(raceSession(), "invite");
        String code = (String) invite.getClass().getMethod("code").invoke(invite);
        String display = (String) call(com.openggf.net.protocol.RoomInviteCode.parse(code), "display");
        event("invite-code-fetched", "length=" + display.length());
        capture.frames(SECOND / 2);
        still("private-invite-shown");
        capture.tap(GLFW_KEY_ESCAPE);                  // close the invite page, staying in the room
        capture.frames(SECOND / 2);
        if (!state().equals("LOBBY")) throw new IllegalStateException("closing the invite page left the room");
        still("private-lobby");
        signal("host.private-id", lobbyRoomId());
        signal("host.private-code", display);
        awaitSignal("guest.private-joined", 180);
        await(() -> rosterSize() >= 2, 30 * SECOND, "guest in private room");
        event("roster", "players=" + rosterSize());
        still("private-lobby-joined");
        awaitSignal("guest.done", 60);
        leaveRoom();
        signal("host.done", "");
    }

    private void privateGuest() throws Exception {
        openMenu();
        browse();
        String code = awaitSignal("host.private-code", 300).strip();
        capture.frames(2 * SECOND);
        capture.tap(GLFW_KEY_R);
        capture.frames(2 * SECOND);
        String roomId = awaitSignal("host.private-id", 10).strip();
        List<?> rooms = (List<?>) field(field(scene, "browser"), "rooms");
        if (roomIndex(rooms, roomId) >= 0) throw new IllegalStateException("private room listed publicly");
        event("private-room-listed", "rooms=" + rooms.size());
        still("browser-private-unlisted");
        for (String attempt : List.of(WRONG_PASSWORD, PASSWORD)) {
            if (!state().equals("BROWSING")) browse();
            capture.tap(GLFW_KEY_J);
            await(() -> fieldOrNull(scene, "codeEditor") != null, 5 * SECOND, "code editor");
            type(code);
            capture.tap(GLFW_KEY_ENTER);
            await(() -> fieldOrNull(scene, "passwordEditor") != null, 20 * SECOND, "password prompt");
            still(attempt.equals(PASSWORD) ? "password-prompt-correct" : "password-prompt-wrong");
            type(attempt);
            capture.tap(GLFW_KEY_ENTER);
            if (attempt.equals(WRONG_PASSWORD)) {
                await(() -> state().equals("LOBBY") || showsNotice("session.notice.room_access_unavailable"),
                        30 * SECOND, "wrong password refused");
                capture.frames(SECOND);
                if (state().equals("LOBBY")) throw new IllegalStateException("wrong password admitted");
                event("wrong-password-refused", visibleStatus());
                still("wrong-password-refused");
            } else {
                await(() -> state().equals("LOBBY"), 30 * SECOND, "correct password admitted");
                checkJoinedRoom(roomId);
                await(() -> rosterSize() >= 2, 10 * SECOND, "roster in private room");
                event("private-joined", "roster=" + rosterSize());
                still("private-joined");
            }
        }
        signal("guest.private-joined", "");
        capture.frames(2 * SECOND);
        signal("guest.done", "");
        awaitSignal("host.done", 60);
        leaveRoom();
    }

    private void serviceDown() throws Exception {
        openMenu();
        chooseModeAndGo("BROWSE", null);
        capture.frames(2 * SECOND);
        await(() -> state().equals("IDLE") && showsNotice("session.notice.master_unreachable"),
                60 * SECOND, "browse failure");
        capture.frames(SECOND);
        if (state().equals("BROWSING")) throw new IllegalStateException("browsing a master that should be down");
        event("service-down", visibleStatus());
        still("service-down");
    }

    private void lanHost() throws Exception {
        openMenu();
        chooseModeAndGo("HOST_LAN", null);                      // HOST LAN (master Off: LAN only)
        await(() -> fieldOrNull(scene, "accessView") != null, 10 * SECOND, "LAN access form");
        capture.tap(GLFW_KEY_DOWN);
        capture.tap(GLFW_KEY_DOWN);
        capture.tap(GLFW_KEY_ENTER);
        await(() -> state().equals("LOBBY"), 30 * SECOND, "LAN lobby");
        chapter("Hosting manual LAN room");
        String invite = (String) call(session, "lanInvite");
        event("lan-invite", "length=" + invite.length());
        still("lan-lobby");
        signal("host.lan-invite", invite);
        await(() -> rosterSize() >= 2, 120 * SECOND, "LAN guest joins");
        event("roster", "players=" + rosterSize());
        still("lan-lobby-joined");
        awaitSignal("guest.done", 60);
        leaveRoom();
        signal("host.done", "");
    }

    private void lanGuest() throws Exception {
        openMenu();
        String invite = awaitSignal("host.lan-invite", 300).strip().replace("HOST_IP", "127.0.0.1");
        chooseModeAndGo("JOIN_LAN", invite);                    // JOIN LAN with the typed invite
        await(() -> state().equals("LOBBY"), 30 * SECOND, "LAN lobby joined");
        await(() -> rosterSize() >= 2, 10 * SECOND, "LAN roster");
        chapter("Joined manual LAN room");
        event("lan-joined", "roster=" + rosterSize());
        still("lan-joined");
        signal("guest.done", "");
        awaitSignal("host.done", 60);
        leaveRoom();
    }

    private void solo() throws Exception {
        openMenu();
        chooseModeAndGo("SOLO", null);                      // SOLO
        driving = true;
        await(() -> capture.engine().getCurrentGameMode() == GameMode.LEVEL, 30 * SECOND, "solo level");
        chapter("Offline solo GHZ1");
        capture.frames(10 * SECOND);
        still("solo-midway");
        await(() -> finished, 120 * SECOND, "solo finish");
        driving = false;
        event("solo-finished", "movieFrames=" + movieFrame);
        capture.frames(3 * SECOND);
        still("solo-finished");
    }

    private void run(String scenario) throws Exception {
        switch (scenario + ":" + role) {
            case "relay:host" -> relayHost();
            case "relay:guest" -> relayGuest();
            case "official:guest" -> officialGuest();
            case "private:host" -> privateHost();
            case "private:guest" -> privateGuest();
            case "down:guest" -> serviceDown();
            case "lan:host" -> lanHost();
            case "lan:guest" -> lanGuest();
            case "solo:solo" -> solo();
            default -> throw new IllegalArgumentException("no scenario " + scenario + " for role " + role);
        }
        Files.writeString(out.resolve("result.txt"), "success=true\nscenario=" + scenario + "\nrole=" + role
                + "\nframes=" + capture.frameNumber() + "\n");
        event("success", scenario);
    }

    private static Object field(Object target, String name) throws Exception {
        for (Class<?> type = target.getClass(); type != null; type = type.getSuperclass()) {
            try {
                Field field = type.getDeclaredField(name);
                field.setAccessible(true);
                return field.get(target);
            } catch (NoSuchFieldException ignored) {
                // Try the superclass.
            }
        }
        throw new NoSuchFieldException(name);
    }

    private static Object call(Object target, String name) throws Exception {
        for (Class<?> type = target.getClass(); type != null; type = type.getSuperclass()) {
            try {
                Method method = type.getDeclaredMethod(name);
                method.setAccessible(true);
                return method.invoke(target);
            } catch (NoSuchMethodException ignored) {
                // Try the superclass.
            }
        }
        throw new NoSuchMethodException(name);
    }

    @Override
    public void close() throws Exception {
        capture.beforeFrame(ignored -> { });
        capture.afterFrame(ignored -> { });
        try {
            if (session != null && session.getClass().getName().endsWith("RaceSession")) call(session, "leave");
        } finally {
            events.close();
            capture.close();
        }
    }

    public static void main(String[] args) throws Exception {
        if (args.length < 5 || args.length > 6) {
            throw new IllegalArgumentException("OUTPUT_DIR ROM_ROOT host|guest|solo relay|private|down|lan|solo SIGNAL_DIR [MASTER]");
        }
        String scenario = args[3];
        boolean needsMaster = !scenario.equals("lan") && !scenario.equals("solo");
        if (needsMaster && args.length != 6) throw new IllegalArgumentException(scenario + " needs MASTER");
        try (MultiplayerRehearsalTool tool = new MultiplayerRehearsalTool(Path.of(args[0]), Path.of(args[1]),
                args[2], scenario, Path.of(args[4]), needsMaster ? args[5] : "")) {
            try {
                tool.run(scenario);
            } catch (Exception failure) {
                tool.event("failure", failure.toString());
                try { tool.still("failure"); } catch (Exception ignored) { /* best effort */ }
                throw failure;
            }
        }
    }
}
