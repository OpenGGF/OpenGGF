package openggf.timeattack.mp;

import com.openggf.control.LogicalInputSnapshot;
import com.openggf.mods.run.RunEndReason;
import com.openggf.mods.run.RunHandle;
import com.openggf.mods.run.RunHost;
import com.openggf.mods.run.RunInput;
import com.openggf.mods.run.RunLevelStart;
import com.openggf.mods.run.RunSpec;
import com.openggf.game.session.GameplayRunPolicy;
import com.openggf.net.client.MasterClient;
import com.openggf.net.client.RaceClient;
import com.openggf.net.client.RaceConnection;
import com.openggf.net.host.jdk.JdkRaceHostServer;
import com.openggf.net.hub.GhostHub;
import com.openggf.net.hub.TrackValidationProfile;
import com.openggf.net.identity.PlayerIdentity;
import com.openggf.net.protocol.ControlMessage;
import com.openggf.net.protocol.RoomAccessPolicy;
import com.openggf.net.protocol.RoomPassword;
import openggf.racing.server.master.MasterServer;
import openggf.racing.server.master.ControlledMasterServer;
import openggf.racing.server.master.TestMasterServer;
import openggf.timeattack.GhostStore;
import openggf.timeattack.MemoryModStorage;
import openggf.timeattack.TimeAttackRuntime;
import openggf.timeattack.TimeAttackSettings;
import openggf.timeattack.ui.CatalogMessages;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.lang.reflect.Field;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.URI;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

/**
 * The mod-side multiplayer session over real loopback sockets: the in-process JDK room host,
 * LAN invites, the master server, round launch through the scene's run launcher, and cleanup.
 */
@Timeout(120)
class TestRaceSession {
    @ParameterizedTest
    @ValueSource(strings = {"ws://example.com/master", "ws://localhost/master", "wss://user@example.com/master"})
    void browserRejectsUnsafeEndpointBeforeLaunchingAConnectWorker(String url) {
        var settings = settings(27900);
        settings.setMasterSelection(new openggf.timeattack.MasterSelection.Custom(url));
        var session = session("unsafe", settings, new MemoryModStorage(), new Launches());
        session.browse(SETUP, FP);
        assertEquals(RaceSession.State.IDLE, session.state());
        assertEquals(0, session.connectWorkersRunning());
        assertTrue(session.consumeNotice().startsWith("Invalid master server address"));
    }
    @Test
    void anOffMasterNeverStartsAConnectWorker() {
        var settings = settings(27900);
        settings.setBuildDefaultMaster("multi-dev.openggf.com");
        settings.setMasterSelection(new openggf.timeattack.MasterSelection.Off());
        var session = session("off", settings, new MemoryModStorage(), new Launches());
        session.browse(SETUP, FP);
        assertEquals(RaceSession.State.IDLE, session.state());
        assertEquals(0, session.connectWorkersRunning(), "Off performs no DNS and opens no socket");
        assertEquals("The master server is off in Settings (LAN only)", session.consumeNotice());
    }

    @Test
    void trustAllTlsIsDecidedFromALiteralLoopbackUrlNeverFromDns() {
        RaceSession.checkMasterAddress("ws://127.0.0.1:9000/master", true);
        RaceSession.checkMasterAddress("wss://[::1]:9000/master", true);
        RaceSession.checkMasterAddress("multi-dev.openggf.com", false);
        // Broken cases: a host name (whatever it resolves to) and localhost never earn trust-all.
        assertThrows(IllegalArgumentException.class,
                () -> RaceSession.checkMasterAddress("multi-dev.openggf.com", true));
        assertThrows(IllegalArgumentException.class,
                () -> RaceSession.checkMasterAddress("wss://localhost:9000/master", true));
        assertThrows(IllegalArgumentException.class,
                () -> RaceSession.checkMasterAddress("ws://example.com/master", false));
    }

    private static final String FP = "0.8:cafe1234";
    private static final RaceSession.RoundSetup SETUP =
            new RaceSession.RoundSetup("s2", 0, 0, "sonic", "OPEN", null, 60);

    @TempDir
    Path dir;

    private final List<RaceSession> sessions = new ArrayList<>();
    private MasterServer masterServer;

    @AfterEach
    void closeEverything() {
        sessions.forEach(RaceSession::close);
        if (masterServer != null) {
            masterServer.close();
        }
    }

    /** Records launches like the scene's {@code ctx.gameplay().launch}. */
    static final class Launches implements RaceSession.RunLauncher {
        final List<RunSpec> specs = new ArrayList<>();
        final List<RunHost> hosts = new ArrayList<>();
        final AtomicInteger leaves = new AtomicInteger();
        final AtomicBoolean active = new AtomicBoolean();
        RuntimeException failure;

        @Override
        public RunHandle launch(RunSpec spec, RunHost host) {
            if (failure != null) {
                throw failure;
            }
            specs.add(spec);
            hosts.add(host);
            active.set(true);
            return new RunHandle() {
                @Override public void retry() { }
                @Override public void leave() { leaves.incrementAndGet(); active.set(false); }
                @Override public void spectate(boolean on, int dx, int dy) { }
                @Override public boolean isActive() { return active.get(); }
            };
        }
    }

    private RaceSession session(String name, TimeAttackSettings settings, MemoryModStorage storage,
                                Launches launches) {
        return session(name, settings, storage, launches, System::currentTimeMillis);
    }

    private RaceSession session(String name, TimeAttackSettings settings, MemoryModStorage storage,
                                Launches launches, java.util.function.LongSupplier clock) {
        Path identity = dir.resolve(name + "-identity");
        GhostStore ghosts = new GhostStore(dir.resolve(name + "-ghosts"));
        RaceSession session = new RaceSession(identity, ghosts, settings, storage, launches,
                () -> new TimeAttackRuntime(ghosts, identity, () -> false), clock);
        sessions.add(session);
        return session;
    }

    private static TimeAttackSettings settings(int port) {
        TimeAttackSettings settings = new TimeAttackSettings();
        settings.setHostPort(port);
        return settings;
    }

    private static int freePort() throws IOException {
        try (ServerSocket socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        }
    }

    private static boolean portIsFree(int port) {
        try (ServerSocket socket = new ServerSocket()) {
            socket.setReuseAddress(true);
            socket.bind(new InetSocketAddress(port));
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    private static void pollUntil(String what, BooleanSupplier condition, RaceSession... polled)
            throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
        while (System.nanoTime() < deadline) {
            for (RaceSession session : polled) {
                session.poll();
            }
            if (condition.getAsBoolean()) {
                return;
            }
            Thread.sleep(10);
        }
        fail("timed out waiting for " + what + "; process retained items="
                + com.openggf.net.flow.WorkBudget.PROCESS.retainedItems()
                + " bytes=" + com.openggf.net.flow.WorkBudget.PROCESS.retainedBytes() + "; sessions="
                + java.util.Arrays.stream(polled).map(session -> session.state()
                + " status=" + session.status() + " notice=" + session.consumeNotice()).toList());
    }

    private static boolean roomThreadAlive(int port) {
        return Thread.getAllStackTraces().keySet().stream()
                .anyMatch(thread -> thread.getName().equals("race-room-host-" + port) && thread.isAlive());
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void hostingNeverWritesAnInviteEvenWhenStorageWouldFail(boolean throwing) throws Exception {
        MemoryModStorage storage = new MemoryModStorage();
        storage.failures = 1;
        storage.throwWrites = throwing;
        RaceSession host = session("private-export-" + throwing, settings(freePort()), storage, new Launches());
        host.hostLan(SETUP, FP);
        pollUntil("host lobby", () -> host.state() == RaceSession.State.LOBBY, host);
        assertNotNull(host.lanInvite());
        for (int i = 0; i < 120; i++) host.poll();
        host.close();
        assertTrue(storage.read(RaceSession.INVITE_FILE).isEmpty());
        assertEquals(0, storage.writes);
    }

    @Test
    void existingUserInviteExportsAreLeftUntouched() throws Exception {
        MemoryModStorage storage = new MemoryModStorage();
        storage.write(RaceSession.INVITE_FILE, "user-authored export");
        storage.writes = 0;
        RaceSession host = session("preserved-export", settings(freePort()), storage, new Launches());
        host.hostLan(SETUP, FP);
        pollUntil("host lobby", () -> host.state() == RaceSession.State.LOBBY, host);
        host.close();
        assertEquals("user-authored export", storage.read(RaceSession.INVITE_FILE).orElseThrow());
        assertEquals(0, storage.writes);
    }

    @Test
    void joiningNeverPersistsTheInvite() throws Exception {
        int port = freePort();
        RaceSession host = session("volatile-host", settings(port), new MemoryModStorage(), new Launches());
        host.hostLan(SETUP, FP);
        pollUntil("host lobby", () -> host.state() == RaceSession.State.LOBBY, host);
        String invite = host.lanInvite().replace("HOST_IP", "127.0.0.1");
        MemoryModStorage storage = new MemoryModStorage();
        RaceSession guest = session("volatile-guest", settings(port), storage, new Launches());
        guest.joinLan(invite, "tails", FP);
        pollUntil("guest lobby", () -> guest.state() == RaceSession.State.LOBBY, guest);
        for (int tick = 0; tick < 120; tick++) guest.poll();
        guest.close();
        assertFalse(storage.read(TimeAttackSettings.FILE_NAME).orElse("").contains(invite));
        assertEquals(0, storage.writes);
    }

    @Test
    void hostAndJoinOverLanLaunchTheRoundAndLeaveClosesEverything() throws Exception {
        int port = freePort();
        MemoryModStorage hostStorage = new MemoryModStorage();
        Launches hostLaunches = new Launches();
        RaceSession host = session("host", settings(port), hostStorage, hostLaunches);
        host.hostLan(SETUP, FP);
        assertEquals(RaceSession.State.CONNECTING, host.state());
        pollUntil("the host lobby", () -> host.state() == RaceSession.State.LOBBY, host);
        assertTrue(host.isHosting());
        assertEquals(com.openggf.net.protocol.ChatMode.FULL_CHAT, host.coordinator().session().chatMode());
        String invite = host.lanInvite();
        assertTrue(invite.startsWith("HOST_IP:" + port + "#"), invite);
        assertTrue(hostStorage.read(RaceSession.INVITE_FILE).isEmpty());
        assertNotNull(host.hostServer());

        TimeAttackSettings guestSettings = settings(port);
        MemoryModStorage guestStorage = new MemoryModStorage();
        Launches guestLaunches = new Launches();
        RaceSession guest = session("guest", guestSettings, guestStorage, guestLaunches);
        String guestInvite = invite.replace("HOST_IP", "127.0.0.1");
        guest.joinLan(guestInvite, "tails", FP);
        pollUntil("both players in the lobby", () -> guest.state() == RaceSession.State.LOBBY
                && host.coordinator().session().players().size() == 2, host, guest);
        assertFalse(guest.isHosting());
        assertNull(guest.lanInvite());
        assertFalse(guestSettings.encode().contains(guestInvite));
        assertFalse(guestStorage.read(TimeAttackSettings.FILE_NAME).orElse("").contains(guestInvite));

        // Two players under the default rule: the owner's start waits for both to be ready.
        assertTrue(host.coordinator().session().readyRequired());
        host.coordinator().sendRoundConfigure(host.roundConfig());
        for (int i = 0; i < 20; i++) {
            host.poll();
            guest.poll();
            Thread.sleep(5);
        }
        assertEquals(RaceSession.State.LOBBY, host.state(), "the start waits for readiness");
        host.coordinator().setReady(true);
        guest.coordinator().setReady(true);
        pollUntil("both players ready", () -> host.coordinator().session().playersNotReady().isEmpty()
                && guest.coordinator().session().isLocalReady(), host, guest);
        host.coordinator().sendRoundConfigure(host.roundConfig());
        pollUntil("both players racing", () -> host.state() == RaceSession.State.RACING
                && guest.state() == RaceSession.State.RACING, host, guest);
        assertEquals(1, hostLaunches.specs.size());
        assertEquals(1, guestLaunches.specs.size());
        RunSpec hostSpec = hostLaunches.specs.get(0);
        assertEquals(new RunSpec("s2", 0, 0, "sonic", GameplayRunPolicy.isolatedAct().withFastRestarts().withoutZoneIntros()), hostSpec);
        assertEquals("tails", guestLaunches.specs.get(0).character());
        TimeAttackRuntime hostRun = assertInstanceOf(TimeAttackRuntime.class, hostLaunches.hosts.get(0));
        assertSame(hostRun, host.activeRuntime());
        assertTrue(host.coordinator().isRuntimeAttached());

        // The host room validates against the act the host actually loaded.
        hostRun.onLevelReady(new RunLevelStart(hostSpec, FP, false, 4096, 1024, false));
        JdkRaceHostServer server = host.hostServer();
        CompletableFuture<Object> applied = new CompletableFuture<>();
        server.execute(() -> applied.complete(currentProfile(server.room().hub())));
        assertEquals(new TrackValidationProfile(4096, 1024,
                TrackValidationProfile.GLOBAL_SPEED_CEILING_PX_PER_FRAME, TrackValidationProfile.FRAME_RATE_CAP),
                applied.get(5, TimeUnit.SECONDS));

        host.runEnded();
        guest.runEnded();
        assertEquals(RaceSession.State.LOBBY, host.state());
        assertFalse(host.coordinator().isRuntimeAttached());
        for (int i = 0; i < 20; i++) {
            host.poll();
            guest.poll();
            Thread.sleep(5);
        }
        assertEquals(1, hostLaunches.specs.size(), "a round launches once");

        guest.leave();
        assertEquals(RaceSession.State.IDLE, guest.state());
        assertNull(guest.coordinator());
        pollUntil("the host to see the guest leave",
                () -> host.coordinator().session().players().size() == 1, host);

        host.leave();
        assertEquals(RaceSession.State.IDLE, host.state());
        assertNull(host.hostServer());
        assertNull(host.coordinator());
        assertTrue(portIsFree(port), "the room port is released");
        pollUntil("the room thread to stop", () -> !roomThreadAlive(port));
    }

    @Test
    void wrongDeterminismFingerprintIsRejectedWithItsReason() throws Exception {
        int port = freePort();
        RaceSession host = session("host", settings(port), new MemoryModStorage(), new Launches());
        host.hostLan(SETUP, FP);
        pollUntil("the host lobby", () -> host.state() == RaceSession.State.LOBBY, host);
        RaceSession guest = session("guest", settings(port), new MemoryModStorage(), new Launches());
        guest.joinLan(host.lanInvite().replace("HOST_IP", "127.0.0.1"), "sonic", "0.8:deadbeef");
        pollUntil("the join to fail", () -> guest.state() == RaceSession.State.IDLE, guest);
        String notice = guest.consumeNotice();
        assertTrue(notice.contains("Room access unavailable"), notice);
        assertNull(guest.coordinator());
        assertNull(guest.consumeNotice(), "a notice is shown once");
    }

    @Test
    void leavingWhileConnectingClosesTheHalfBuiltRoom() throws Exception {
        int port = freePort();
        RaceSession host = session("host", settings(port), new MemoryModStorage(), new Launches());
        host.hostLan(SETUP, FP);
        host.leave();
        assertEquals(RaceSession.State.IDLE, host.state());
        pollUntil("the abandoned room to release its port", () -> host.connectWorkersRunning() == 0
                && portIsFree(port) && !roomThreadAlive(port), host);
        for (int i = 0; i < 50; i++) {
            host.poll();
            Thread.sleep(10);
        }
        assertEquals(RaceSession.State.IDLE, host.state());
        assertNull(host.coordinator());
        assertNull(host.hostServer());
        assertTrue(portIsFree(port));
    }

    @Test
    void cancellingAConnectReturnsToIdle() throws Exception {
        int port = freePort();
        RaceSession host = session("host", settings(port), new MemoryModStorage(), new Launches());
        host.hostLan(SETUP, FP);
        host.cancel();
        assertEquals(RaceSession.State.IDLE, host.state());
        pollUntil("the cancelled room to release its port", () -> host.connectWorkersRunning() == 0
                && portIsFree(port) && !roomThreadAlive(port), host);
        assertEquals(RaceSession.State.IDLE, host.state());
        assertNull(host.hostServer());
    }

    @Test
    void invalidInviteAndMissingMasterUrlFailWithoutConnecting() {
        RaceSession session = session("solo", settings(27888), new MemoryModStorage(), new Launches());
        session.joinLan("192.168.1.5:27888", "sonic", FP);
        assertEquals(RaceSession.State.IDLE, session.state());
        assertTrue(session.consumeNotice().startsWith("Invalid LAN invite"));
        session.browse(SETUP, FP);
        assertEquals(RaceSession.State.IDLE, session.state());
        assertTrue(session.consumeNotice().contains("master server"));
    }

    @Test
    void anIneligibleVotePoolIsRefusedBeforeAnyRoomStarts() {
        RaceSession session = session("host", settings(27888), new MemoryModStorage(), new Launches());
        session.hostLan(new RaceSession.RoundSetup("s2", 0, 0, "sonic", "OPEN", null, 60,
                List.of("s2:0:1", "s2:7:2", "s2:9:0")), FP);
        assertEquals(RaceSession.State.IDLE, session.state());
        assertNull(session.hostServer(), "no room is started for a refused pool");
        assertEquals("Cannot host: WING FORTRESS races solo only",
                session.consumeNotice());
    }

    @Test
    void hostIssuedCharacterStartsTheVotedActWithoutLocalSubstitution() {
        AtomicLong clock = new AtomicLong();
        Launches launches = new Launches();
        RaceSession session = session("guest", settings(27888), new MemoryModStorage(), launches, clock::get);
        FakeConnection connection = new FakeConnection();
        ControlMessage.RoundConfig skySanctuary = new ControlMessage.RoundConfig("s3k", 10, 0, 60, "OPEN", null);
        session.enterLobbyForTest(connection, false, skySanctuary, "knuckles");
        connection.control(new ControlMessage.RoomState(List.of(
                new ControlMessage.PlayerInfo(1, "fingerprint", "Guest", "sonic"))));
        ControlMessage.RaceLaunch launch = new ControlMessage.RaceLaunch(1, 2,
                skySanctuary, "participant", 1, "fingerprint", "sonic", 1_000, 100_000);
        connection.control(new ControlMessage.RoundStart(skySanctuary, 1_000, 100_000, launch));
        session.poll();
        assertEquals(List.of("sonic"), launches.specs.stream().map(RunSpec::character).toList(),
                "the host's frozen character is the only launch authority");
        assertNull(session.consumeNotice());
    }

    @Test
    void occupiedHostPortFailsWithTheReason() throws Exception {
        try (ServerSocket occupied = new ServerSocket(0)) {
            RaceSession host = session("host", settings(occupied.getLocalPort()), new MemoryModStorage(),
                    new Launches());
            host.hostLan(SETUP, FP);
            pollUntil("hosting to fail", () -> host.state() == RaceSession.State.IDLE, host);
            assertTrue(host.consumeNotice().startsWith("Connection unavailable"));
            assertNull(host.hostServer());
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"DIRECT", "RELAY"})
    void masterBrowseCreateAndJoinThenLeave(String routing) throws Exception {
        masterServer = MasterServer.start(TestMasterServer.testConfig(), dir.resolve("master"));
        String url = "ws://127.0.0.1:" + masterServer.port() + "/master";
        String hostFingerprint = PlayerIdentity.loadOrCreate(dir.resolve("host-identity")).fingerprint();
        CountDownLatch established = new CountDownLatch(1);
        masterServer.execute(() -> {
            masterServer.establishForTest(hostFingerprint);
            established.countDown();
        });
        assertTrue(established.await(5, TimeUnit.SECONDS));

        TimeAttackSettings hostSettings = settings(freePort());
        hostSettings.setMasterSelection(new openggf.timeattack.MasterSelection.Custom(url));
        hostSettings.setChatMode(com.openggf.net.protocol.ChatMode.QUICK_CHAT);
        RaceSession host = session("host", hostSettings, new MemoryModStorage(), new Launches());
        host.browse(SETUP, FP);
        pollUntil("the host browser", () -> host.state() == RaceSession.State.BROWSING, host);
        assertEquals("s2", host.browseGameId());
        assertNotNull(host.roomDirectory());
        host.createMasterRoom(routing);
        assertTrue(host.connectingFromBrowser());
        pollUntil("the host lobby", () -> host.state() == RaceSession.State.LOBBY, host);
        assertTrue(host.isHosting());
        assertEquals("DIRECT".equals(routing), host.hostServer() != null);
        assertTrue(host.masterLinkRunning());

        TimeAttackSettings guestSettings = settings(freePort());
        guestSettings.setMasterSelection(new openggf.timeattack.MasterSelection.Custom(url));
        RaceSession guest = session("guest", guestSettings, new MemoryModStorage(), new Launches());
        guest.browse(SETUP, FP);
        pollUntil("the guest browser", () -> guest.state() == RaceSession.State.BROWSING, guest);
        List<ControlMessage.RoomSummary> rooms = guest.roomDirectory().listRooms("s2", 0)
                .get(10, TimeUnit.SECONDS).rooms();
        assertEquals(1, rooms.size());
        assertEquals(routing, rooms.get(0).routing());
        assertEquals("QUICK_CHAT", rooms.get(0).chatMode());
        assertEquals(com.openggf.net.protocol.ChatMode.QUICK_CHAT, host.coordinator().session().chatMode());
        if ("DIRECT".equals(routing)) {
            host.coordinator().setChatMode(com.openggf.net.protocol.ChatMode.OFF);
            pollUntil("the owner's mode update", () -> host.coordinator().session().chatMode()
                    == com.openggf.net.protocol.ChatMode.OFF, host);
            long modeDeadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
            while (true) {
                // Browser enumeration is limited to one request every two seconds.
                Thread.sleep(2100);
                ControlMessage.RoomSummary current = guest.roomDirectory().listRooms("s2", 0)
                        .get(10, TimeUnit.SECONDS).rooms().getFirst();
                if ("OFF".equals(current.chatMode())) {
                    assertEquals(SETUP.zone(), current.zone(), "mode publication does not require a track change");
                    assertEquals(SETUP.act(), current.act());
                    break;
                }
                assertTrue(System.nanoTime() < modeDeadline, "the master still lists the previous direct-room mode");
            }
        }
        guest.joinMasterRoom(rooms.get(0));
        pollUntil("both players in the lobby", () -> guest.state() == RaceSession.State.LOBBY
                && host.coordinator().session().players().size() == 2, host, guest);
        assertEquals("DIRECT".equals(routing) ? com.openggf.net.protocol.ChatMode.OFF
                : com.openggf.net.protocol.ChatMode.QUICK_CHAT, guest.coordinator().session().chatMode(),
                "join uses the live host mode, even when the selected browser row was older");
        assertTrue(guest.masterLinkRunning());

        guest.leave();
        assertNull(guest.masterClient());
        host.leave();
        assertNull(host.masterClient());
        assertNull(host.hostServer());
        assertFalse(host.masterLinkRunning());
        MasterClient observer = MasterClient.connect(url,
                PlayerIdentity.loadOrCreate(dir.resolve("observer")), "OBS", FP, null).get(15, TimeUnit.SECONDS);
        try {
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
            while (!observer.listRooms("s2", 0).get(10, TimeUnit.SECONDS).rooms().isEmpty()) {
                assertTrue(System.nanoTime() < deadline, "the master still lists the left room");
                Thread.sleep(100);
            }
        } finally {
            observer.close();
        }
    }

    @Test
    void aFullRoomDataMailboxDoesNotStopTheMasterHeartbeatKeeper() throws Exception {
        String url = startPrivateMaster("heartbeat-owner");
        TimeAttackSettings settings = settings(freePort());
        settings.setMasterSelection(new openggf.timeattack.MasterSelection.Custom(url));
        RaceSession owner = session("heartbeat-owner", settings, new MemoryModStorage(), new Launches());
        owner.hostLan(SETUP, FP);
        pollUntil("registered owner lobby", () -> owner.state() == RaceSession.State.LOBBY, owner);
        assertTrue(owner.masterLinkRunning());
        JdkRaceHostServer server = owner.hostServer();
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        server.execute(() -> {
            entered.countDown();
            try { release.await(); }
            catch (InterruptedException interrupted) { Thread.currentThread().interrupt(); }
        });
        try {
            assertTrue(entered.await(5, TimeUnit.SECONDS));
            boolean full = false;
            for (int i = 0; i < 520; i++) {
                try { server.execute(() -> { }); }
                catch (IllegalStateException unavailable) { full = true; break; }
            }
            assertTrue(full, "the room data mailbox must be full for this regression");
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(7);
            while (owner.masterLinkRunning() && System.nanoTime() < deadline) {
                TimeUnit.MILLISECONDS.sleep(20);
            }
            assertTrue(owner.masterLinkRunning(), "data congestion must not end the master link");
        } finally {
            release.countDown();
        }
    }

    @Test
    void failedBrowserJoinReturnsToTheBrowserWithTheReason() throws Exception {
        masterServer = MasterServer.start(TestMasterServer.testConfig(), dir.resolve("master"));
        TimeAttackSettings settings = settings(freePort());
        settings.setMasterSelection(new openggf.timeattack.MasterSelection.Custom("ws://127.0.0.1:" + masterServer.port() + "/master"));
        RaceSession guest = session("guest", settings, new MemoryModStorage(), new Launches());
        guest.browse(SETUP, FP);
        pollUntil("the browser", () -> guest.state() == RaceSession.State.BROWSING, guest);
        guest.joinMasterRoom(new ControlMessage.RoomSummary("missing", "Missing", "s2", 0, 0, "OPEN", 1, 8,
                "RELAY", false));
        pollUntil("the join to fail", () -> guest.state() == RaceSession.State.BROWSING, guest);
        assertTrue(guest.consumeNotice().startsWith("Room access unavailable"));
        assertNotNull(guest.masterClient());
        assertTrue(guest.masterClient().isOpen());
    }

    @ParameterizedTest
    @ValueSource(strings = {"RELAY", "DIRECT"})
    void aNewIdentitysRefusedCreateSaysNewPlayersCanJoinButNotHost(String routing) throws Exception {
        // A fresh trust store leaves this identity NEW; the real broker refuses its create.
        masterServer = MasterServer.start(TestMasterServer.testConfig(), dir.resolve("master"));
        TimeAttackSettings settings = settings(freePort());
        settings.setMasterSelection(new openggf.timeattack.MasterSelection.Custom(
                "ws://127.0.0.1:" + masterServer.port() + "/master"));
        RaceSession newcomer = session("newcomer", settings, new MemoryModStorage(), new Launches());
        newcomer.browse(SETUP, FP);
        pollUntil("the browser", () -> newcomer.state() == RaceSession.State.BROWSING, newcomer);
        newcomer.createMasterRoom(routing);
        assertTrue(newcomer.connectingFromBrowser());
        pollUntil("the create to be refused", () -> newcomer.state() == RaceSession.State.BROWSING, newcomer);
        assertEquals(RaceSession.NEW_PLAYER_CANNOT_HOST, newcomer.consumeNotice());
        assertTrue(newcomer.masterClient().isOpen(), "the refused player keeps browsing to join a room");
        assertNull(newcomer.hostServer());
    }

    @Test
    void anUnreachableMasterKeepsAConnectionMessage() throws Exception {
        int closed = freePort();
        TimeAttackSettings settings = settings(freePort());
        settings.setMasterSelection(new openggf.timeattack.MasterSelection.Custom(
                "ws://127.0.0.1:" + closed + "/master"));
        RaceSession player = session("unreachable", settings, new MemoryModStorage(), new Launches());
        player.browse(SETUP, FP);
        pollUntil("the browse to fail", () -> player.state() == RaceSession.State.IDLE, player);
        assertEquals(RaceSession.MASTER_UNREACHABLE, player.consumeNotice());
    }

    // ── Fake-transport lobby behaviour ───────────────────────────────────

    /** A room connection whose inbound events the test feeds. */
    static class FakeConnection implements RaceConnection {
        final ConcurrentLinkedQueue<RaceClient.InboundEvent> inbound = new ConcurrentLinkedQueue<>();
        final List<ControlMessage> sent = new ArrayList<>();
        boolean open = true;

        void control(ControlMessage message) {
            inbound.add(new RaceClient.Control(message));
        }

        @Override public List<RaceClient.InboundEvent> drainInbound() {
            List<RaceClient.InboundEvent> events = new ArrayList<>();
            RaceClient.InboundEvent event;
            while ((event = inbound.poll()) != null) events.add(event);
            return events;
        }
        @Override public void sendControl(ControlMessage message) { sent.add(message); }
        @Override public void sendBinary(byte[] data) { }
        @Override public int playerSlot() { return 1; }
        @Override public String sessionToken() { return "token"; }
        @Override public ControlMessage.JoinAccepted joinAccepted() {
            return new ControlMessage.JoinAccepted("token", 1, new ControlMessage.RoomDescriptor("Room", "s2", 0, 0,
                    "OPEN", null, 8, false), null);
        }
        @Override public boolean isOpen() { return open; }
        @Override public void close() { open = false; }
    }

    private static final ControlMessage.RoundConfig ROUND =
            new ControlMessage.RoundConfig("s2", 0, 0, 60, "OPEN", null);

    private static ControlMessage.RoundStart start(ControlMessage.RoundConfig config,
                                                   long roundId, String chosen,
                                                   long countdown, long deadline) {
        return new ControlMessage.RoundStart(config, countdown, deadline,
                new ControlMessage.RaceLaunch(roundId, roundId, config,
                        "participant", 1, "fingerprint", chosen, countdown, deadline));
    }

    @Test
    void roundsLaunchOncePerRoundStartAndUseTheLockedCharacter() {
        AtomicLong clock = new AtomicLong();
        Launches launches = new Launches();
        RaceSession session = session("guest", settings(27888), new MemoryModStorage(), launches, clock::get);
        FakeConnection connection = new FakeConnection();
        session.enterLobbyForTest(connection, false, ROUND, "tails");
        assertTrue(connection.sent.contains(new ControlMessage.SelectCharacter("tails")));
        session.poll();
        assertTrue(launches.specs.isEmpty());

        connection.control(start(ROUND, 1, "tails", 1_000, 100_000));
        session.poll();
        assertEquals(RaceSession.State.RACING, session.state());
        assertEquals(List.of("tails"), launches.specs.stream().map(RunSpec::character).toList());

        session.runEnded();
        clock.set(2_000); // RUNNING
        session.poll();
        assertEquals(RaceSession.State.LOBBY, session.state());
        assertEquals(1, launches.specs.size(), "returning early does not relaunch the same round");

        connection.control(new ControlMessage.RoundEnd(List.of()));
        session.poll();
        connection.control(start(new ControlMessage.RoundConfig("s2", 1, 0, 60,
                "LOCKED", "sonic"), 2, "sonic", 3_000, 100_000));
        session.poll();
        assertEquals(2, launches.specs.size());
        assertEquals(new RunSpec("s2", 1, 0, "sonic", GameplayRunPolicy.isolatedAct().withFastRestarts().withoutZoneIntros()), launches.specs.get(1));
    }

    @Test
    void aRoundAlreadyRunningOnJoinLaunchesOnce() {
        Launches launches = new Launches();
        RaceSession session = session("guest", settings(27888), new MemoryModStorage(), launches, () -> 5_000);
        FakeConnection connection = new FakeConnection() {
            @Override public ControlMessage.JoinAccepted joinAccepted() {
                return new ControlMessage.JoinAccepted("token", 1, new ControlMessage.RoomDescriptor("Room", "s2",
                        0, 0, "OPEN", null, 8, false),
                        new ControlMessage.RoundSnapshot("RUNNING", ROUND, 1_000, 100_000,
                                List.of(), start(ROUND, 1, "sonic", 1_000, 100_000).launch()));
            }
        };
        session.enterLobbyForTest(connection, false, ROUND, "sonic");
        session.poll();
        session.runEnded();
        session.poll();
        assertEquals(1, launches.specs.size());
    }

    @Test
    void malformedLaunchInsideJoinIsRetiredWhenTheEngineAdoptsTheConnection()
            throws Exception {
        RaceSession session = session("bad-join", settings(27888),
                new MemoryModStorage(), new Launches());
        FakeConnection connection = new FakeConnection() {
            @Override public ControlMessage.JoinAccepted joinAccepted() {
                ControlMessage.RaceLaunch wrongSlot = new ControlMessage.RaceLaunch(
                        1, 1, ROUND, "participant", 2, "fingerprint", "sonic", 1000, 100_000);
                return new ControlMessage.JoinAccepted("token", 1, super.joinAccepted().room(),
                        new ControlMessage.RoundSnapshot("RUNNING", ROUND, 1000, 100_000,
                                List.of(), wrongSlot));
            }
        };
        Field completions = RaceSession.class.getDeclaredField("completions");
        completions.setAccessible(true);
        ConcurrentLinkedQueue.class.getMethod("add", Object.class).invoke(completions.get(session),
                (Runnable) () -> session.enterLobbyForTest(connection, false, ROUND, "sonic"));

        assertDoesNotThrow(session::poll);
        assertFalse(connection.isOpen());
        assertNull(session.coordinator());
        assertEquals(RaceSession.State.IDLE, session.state());
        assertEquals("Invalid room launch", session.consumeNotice());
    }

    @Test
    void aGuestNeverLaunchesASoloOnlyExitAct() {
        Launches launches = new Launches();
        RaceSession session = session("guest", settings(27888), new MemoryModStorage(), launches, () -> 0);
        FakeConnection connection = new FakeConnection();
        session.enterLobbyForTest(connection, false, ROUND, "sonic");
        // A direct host sends a Doomsday round: no room mode races it, so the guest stays put.
        connection.control(start(new ControlMessage.RoundConfig("s3k", 12, 0, 60, "OPEN", null), 1, "sonic",
                1_000, 100_000));
        session.poll();
        assertTrue(launches.specs.isEmpty());
        assertEquals("This round could not be started here", session.consumeNotice());
    }

    @Test
    void aFailedLaunchStaysInTheLobbyWithTheReason() {
        Launches launches = new Launches();
        launches.failure = new IllegalStateException("a run is already active");
        RaceSession session = session("guest", settings(27888), new MemoryModStorage(), launches, () -> 0);
        FakeConnection connection = new FakeConnection();
        session.enterLobbyForTest(connection, false, ROUND, "sonic");
        connection.control(start(ROUND, 1, "sonic", 1_000, 100_000));
        session.poll();
        assertEquals(RaceSession.State.LOBBY, session.state());
        assertFalse(session.coordinator().isRuntimeAttached());
        assertEquals("Unable to start the round: a run is already active", session.consumeNotice());
    }

    @Test
    void lostOrKickedConnectionsLeaveWithANoticeAndCloseTheTransport() {
        RaceSession session = session("guest", settings(27888), new MemoryModStorage(), new Launches(), () -> 0);
        FakeConnection lost = new FakeConnection();
        session.enterLobbyForTest(lost, false, ROUND, "sonic");
        lost.inbound.add(new RaceClient.Disconnected("reset"));
        session.poll();
        assertEquals(RaceSession.State.IDLE, session.state());
        assertFalse(lost.open);
        assertEquals("Connection to the room was lost", session.consumeNotice());

        FakeConnection kicked = new FakeConnection();
        session.enterLobbyForTest(kicked, false, ROUND, "sonic");
        kicked.control(new ControlMessage.Kick("spam"));
        session.poll();
        assertEquals(RaceSession.State.IDLE, session.state());
        assertFalse(kicked.open);
        assertEquals("Kicked from the room: spam", session.consumeNotice());
    }

    @Test
    void aKickStopsTheLobbyAndPreventsAPendingRoundFromLaunching() throws IOException {
        Launches lobby = new Launches();
        Launches races = new Launches();
        RaceSession session = session("guest", settings(27888), new MemoryModStorage(), races, () -> 0);
        session.setLobbyLauncher(lobby);
        FakeConnection connection = new FakeConnection();
        session.enterLobbyForTest(connection, false, ROUND, "sonic");
        session.poll();
        assertTrue(lobby.active.get());

        connection.control(start(ROUND, 1, "sonic", 1_000, 100_000));
        connection.control(new ControlMessage.Kick("spam"));
        connection.inbound.add(new RaceClient.Disconnected(RoomCloseNotice.RELAY_HOST_LEFT_REASON));
        session.poll();
        assertEquals(RaceSession.State.IDLE, session.state());
        assertFalse(connection.open);
        assertEquals(1, lobby.leaves.get());
        assertTrue(session.lobbyRunEnded(RunEndReason.LEFT));
        session.poll();
        assertTrue(races.specs.isEmpty());

        // The menu may change language between receiving the kick and showing its notice.
        try {
            var messages = CatalogMessages.in("de");
            session.setMessages(messages);
            assertEquals(messages.text("session.notice.kicked", java.util.Map.of("reason", "spam")),
                    session.consumeNotice());
            assertNull(session.consumeNotice());
        } finally {
            CatalogMessages.restore();
        }
    }

    @Test
    void aRoomThatClosesOnPurposeSaysWhyInWordsThatFitTheBrowser() {
        RaceSession session = session("guest", settings(27888), new MemoryModStorage(), new Launches(), () -> 0);
        // The reasons relay rooms close with: an operator's close and the host leaving. Anything
        // else (a raw or local reason) still reads as a lost connection.
        String[][] cases = {
                {RoomCloseNotice.OPERATOR_CLOSED_REASON, "The server closed this room", "ROOM CLOSED"},
                {RoomCloseNotice.RELAY_HOST_LEFT_REASON, "The host left and the room closed", "ROOM CLOSED"},
                {null, "Connection to the room was lost", "CONNECTION LOST"},
                {"connection closed", "Connection to the room was lost", "CONNECTION LOST"},
                {"official room restarting", "Connection to the room was lost", "CONNECTION LOST"}};
        for (String[] closing : cases) {
            FakeConnection connection = new FakeConnection();
            session.enterLobbyForTest(connection, false, ROUND, "sonic");
            connection.inbound.add(new RaceClient.Disconnected(closing[0]));
            session.coordinator().pump();
            String plate = MultiplayerHudRenderer.layout(320, 224, session.coordinator().hudState(), 160, false)
                    .lines().getFirst().text();
            assertEquals(closing[2], plate, closing[0]);
            session.poll();
            assertEquals(RaceSession.State.IDLE, session.state());
            assertFalse(connection.open);
            String notice = session.consumeNotice();
            assertEquals(closing[1], notice, closing[0]);
            assertNull(session.consumeNotice());
            // The browser's one-line status at 320 px (the menu's wrapped paragraph is wider).
            int browserLine = 320 - 2 * openggf.timeattack.ui.MenuPage.MARGIN - 18;
            assertTrue(com.openggf.mods.ui.NameFont.width(notice) <= browserLine, notice);
        }
    }

    @Test
    void closingWhileRacingEndsTheRunAndRefusesNewWork() {
        Launches launches = new Launches();
        RaceSession session = session("guest", settings(27888), new MemoryModStorage(), launches, () -> 0);
        FakeConnection connection = new FakeConnection();
        session.enterLobbyForTest(connection, false, ROUND, "sonic");
        connection.control(start(ROUND, 1, "sonic", 1_000, 100_000));
        session.poll();
        assertEquals(RaceSession.State.RACING, session.state());
        session.close();
        assertEquals(1, launches.leaves.get());
        assertFalse(connection.open);
        assertEquals(RaceSession.State.IDLE, session.state());
        session.hostLan(SETUP, FP);
        assertEquals(RaceSession.State.IDLE, session.state(), "a closed session starts nothing");
    }

    @Test
    void anUnfinishedRunLeavesAtRoundEndAndReturnsToTheLobbyStillConnected() {
        AtomicLong clock = new AtomicLong();
        Launches launches = new Launches();
        RaceSession session = session("guest", settings(27888), new MemoryModStorage(), launches, clock::get);
        FakeConnection connection = new FakeConnection();
        session.enterLobbyForTest(connection, false, ROUND, "sonic");
        connection.control(start(ROUND, 1, "sonic", 1_000, 100_000));
        session.poll();
        assertEquals(RaceSession.State.RACING, session.state());
        TimeAttackRuntime run = assertInstanceOf(TimeAttackRuntime.class, launches.hosts.get(0));
        run.onLevelReady(new RunLevelStart(launches.specs.get(0), FP, false, 4096, 1024, false));
        clock.set(2_000); // RUNNING
        run.admitStep(NO_KEYS);
        assertEquals(0, launches.leaves.get());

        connection.control(new ControlMessage.RoundEnd(List.of()));
        run.admitStep(NO_KEYS);
        assertEquals(1, launches.leaves.get(), "the run leaves its ended round");
        run.onRunEnded(RunEndReason.LEFT); // the engine ends the run, then resumes the scene
        session.runEnded();
        assertEquals(RaceSession.State.LOBBY, session.state());
        assertTrue(connection.open, "leaving the run keeps the room");
        session.poll();
        assertEquals(1, launches.specs.size(), "the ended round is not relaunched");
    }

    private static final RunInput NO_KEYS = new RunInput() {
        @Override public LogicalInputSnapshot input() { return LogicalInputSnapshot.neutral(); }
        @Override public boolean keyDown(int key) { return false; }
        @Override public boolean keyPressed(int key) { return false; }
    };

    private static Object currentProfile(GhostHub hub) {
        try {
            Field field = GhostHub.class.getDeclaredField("currentProfile");
            field.setAccessible(true);
            return field.get(hub);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    @org.junit.jupiter.api.Test
    void roomNamesStayInsideTheDescriptorLimitWithoutSplittingCharacters() {
        String longName = "疾風".repeat(10); // 60 UTF-8 bytes
        String room = RaceSession.roomName(longName);
        org.junit.jupiter.api.Assertions.assertTrue(room.endsWith("'s room"));
        org.junit.jupiter.api.Assertions.assertTrue(
                room.getBytes(java.nio.charset.StandardCharsets.UTF_8).length <= 64, room);
        org.junit.jupiter.api.Assertions.assertEquals(room, new String(
                room.getBytes(java.nio.charset.StandardCharsets.UTF_8), java.nio.charset.StandardCharsets.UTF_8));
        org.junit.jupiter.api.Assertions.assertEquals("Ana's room", RaceSession.roomName("Ana"));
    }
    private static final String PRIVATE_PASSWORD = "  exact room password密碼🙂  ";
    private static final RoomAccessPolicy PRIVATE = new RoomAccessPolicy(RoomAccessPolicy.Mode.PRIVATE, true);

    private void hostPrivate(RaceSession host) throws Exception {
        try (RoomPassword password = RoomPassword.of(PRIVATE_PASSWORD)) {
            host.hostLan(SETUP, FP, PRIVATE, password);
        }
        pollUntil("private owner admission", () -> host.state() == RaceSession.State.LOBBY, host);
    }

    @Test
    void privateLanSelfJoinAndClosedProbeRequireTheExactPasswordWithoutPersistence() throws Exception {
        int port = freePort();
        TimeAttackSettings ownerSettings = settings(port);
        ownerSettings.setChatMode(com.openggf.net.protocol.ChatMode.OFF);
        RaceSession owner = session("private-owner", ownerSettings, new MemoryModStorage(), new Launches());
        hostPrivate(owner);
        assertTrue(owner.coordinator().session().accessPolicy().passwordRequired());
        assertEquals(com.openggf.net.protocol.ChatMode.OFF, owner.coordinator().session().chatMode());
        assertEquals(1, owner.coordinator().session().players().size());
        MemoryModStorage storage = new MemoryModStorage();
        RaceSession guest = session("private-guest", settings(port), storage, new Launches());
        String invite = owner.lanInvite().replace("HOST_IP", "127.0.0.1");
        guest.joinLan(invite, "tails", FP);
        pollUntil("local password prompt", () -> guest.state() == RaceSession.State.PASSWORD_REQUIRED, owner, guest);
        assertEquals(0, guest.connectWorkersRunning(), "human input owns no pending connect worker");
        assertNotNull(guest.passwordPrompt());
        assertNull(guest.coordinator());
        assertEquals(1, owner.coordinator().session().players().size(), "a probe never publishes a member");
        try (RoomPassword password = RoomPassword.of(PRIVATE_PASSWORD)) { guest.submitPassword(password); }
        pollUntil("private guest admission", () -> guest.state() == RaceSession.State.LOBBY
                && owner.coordinator().session().players().size() == 2, owner, guest);
        assertTrue(guest.coordinator().session().accessPolicy().passwordRequired());
        assertEquals(com.openggf.net.protocol.ChatMode.OFF, guest.coordinator().session().chatMode());
        guest.close();
        assertEquals(0, storage.writes);
        assertFalse(storage.read(TimeAttackSettings.FILE_NAME).orElse("").contains(invite));
        assertFalse(storage.read(TimeAttackSettings.FILE_NAME).orElse("").contains(PRIVATE_PASSWORD));
    }

    @Test
    void cancellingPrivatePromptDiscardsTheAttemptAndWrongPasswordDoesNotAdmit() throws Exception {
        int port = freePort();
        RaceSession owner = session("private-owner", settings(port), new MemoryModStorage(), new Launches());
        hostPrivate(owner);
        RaceSession guest = session("private-guest", settings(port), new MemoryModStorage(), new Launches());
        String invite = owner.lanInvite().replace("HOST_IP", "127.0.0.1");
        guest.joinLan(invite, "sonic", FP);
        pollUntil("password prompt", () -> guest.state() == RaceSession.State.PASSWORD_REQUIRED, owner, guest);
        guest.cancel();
        assertEquals(RaceSession.State.IDLE, guest.state());
        assertNull(guest.passwordPrompt());
        guest.joinLan(invite, "sonic", FP);
        pollUntil("second password prompt", () -> guest.state() == RaceSession.State.PASSWORD_REQUIRED, owner, guest);
        try (RoomPassword password = RoomPassword.of("a wrong but long password")) { guest.submitPassword(password); }
        pollUntil("wrong password rejection", () -> guest.state() == RaceSession.State.IDLE, owner, guest);
        assertNull(guest.coordinator());
        assertTrue(guest.consumeNotice().contains("Room access unavailable"));
        assertEquals(1, owner.coordinator().session().players().size());
    }

    @Test
    void aChangedAccessEpochDuringTheManualPromptCannotReceiveTheRetainedPassword() throws Exception {
        int port = freePort();
        RaceSession owner = session("epoch-owner", settings(port), new MemoryModStorage(), new Launches());
        hostPrivate(owner);
        RaceSession guest = session("epoch-guest", settings(port), new MemoryModStorage(), new Launches());
        guest.joinLan(owner.lanInvite().replace("HOST_IP", "127.0.0.1"), "sonic", FP);
        pollUntil("password prompt", () -> guest.state() == RaceSession.State.PASSWORD_REQUIRED, owner, guest);
        long epoch = owner.coordinator().session().accessEpoch();
        try (RoomPassword changed = RoomPassword.of("a replacement room password")) { owner.coordinator().changePassword(changed); }
        pollUntil("new access epoch", () -> owner.coordinator().session().accessEpoch() > epoch, owner);
        try (RoomPassword password = RoomPassword.of(PRIVATE_PASSWORD)) { guest.submitPassword(password); }
        pollUntil("stale prompt rejection", () -> guest.state() == RaceSession.State.IDLE, owner, guest);
        assertEquals(1, owner.coordinator().session().players().size());
        assertNull(guest.coordinator());
    }

    @Test
    void rejectedLanRegistrationKeepsPrivateAdmissionAndOffersOnlyExplicitManualSharing() throws Exception {
        TimeAttackSettings settings = settings(freePort());
        settings.setMasterSelection(new openggf.timeattack.MasterSelection.Custom("ws://127.0.0.1:" + freePort() + "/master"));
        RaceSession owner = session("fallback-owner", settings, new MemoryModStorage(), new Launches());
        hostPrivate(owner);
        assertTrue(owner.coordinator().session().accessPolicy().passwordRequired());
        assertNotNull(owner.manualInviteFallback());
        assertNull(owner.masterClient());
        assertTrue(owner.consumeNotice().contains("No short code"));
    }

    @Test
    void registeredLanHostDoesNotOfferAnUnusableManualInviteAfterMasterLoss()
            throws Exception {
        String url = startPrivateMaster("registered-owner");
        TimeAttackSettings configured = settings(freePort());
        configured.setMasterSelection(new openggf.timeattack.MasterSelection.Custom(url));
        RaceSession owner = session("registered-owner", configured,
                new MemoryModStorage(), new Launches());
        hostPrivate(owner);
        assertNotNull(owner.lanInvite());
        assertNull(owner.manualInviteFallback());

        owner.masterClient().close();
        assertFalse(owner.masterClient().isOpen());
        assertNull(owner.manualInviteFallback(),
                "a broker-registered listener cannot accept manual guests after broker loss");
    }

    private String startPrivateMaster(String identityName) throws Exception {
        return startPrivateMaster(identityName, null);
    }

    private String startPrivateMaster(String identityName, ControlledMasterServer controlled) throws Exception {
        masterServer = controlled == null
                ? MasterServer.start(TestMasterServer.testConfig(), dir.resolve("private-master"))
                : controlled.start(TestMasterServer.testConfig(), dir.resolve("private-master"));
        String fingerprint = PlayerIdentity.loadOrCreate(dir.resolve(identityName + "-identity")).fingerprint();
        CountDownLatch established = new CountDownLatch(1);
        masterServer.execute(() -> { masterServer.establishForTest(fingerprint); established.countDown(); });
        assertTrue(established.await(5, TimeUnit.SECONDS));
        return "ws://127.0.0.1:" + masterServer.port() + "/master";
    }

    @ParameterizedTest
    @ValueSource(strings = {"DIRECT", "RELAY", "LAN"})
    void privateCodeJoinsUseTheSelectedMasterAndNeverAppearInBrowserListings(String routing) throws Exception {
        ControlledMasterServer controlled = routing.equals("RELAY") ? new ControlledMasterServer() : null;
        String url = startPrivateMaster("code-owner", controlled);
        TimeAttackSettings ownerSettings = settings(freePort());
        ownerSettings.setMasterSelection(new openggf.timeattack.MasterSelection.Custom(url));
        ownerSettings.setChatMode(com.openggf.net.protocol.ChatMode.QUICK_CHAT);
        RaceSession owner = session("code-owner", ownerSettings, new MemoryModStorage(), new Launches());
        if (routing.equals("LAN")) hostPrivate(owner);
        else {
            owner.browse(SETUP, FP);
            pollUntil("owner browser", () -> owner.state() == RaceSession.State.BROWSING, owner);
            try (RoomPassword password = RoomPassword.of(PRIVATE_PASSWORD)) { owner.createMasterRoom(routing, PRIVATE, password); }
            pollUntil("owner admission", () -> owner.state() == RaceSession.State.LOBBY, owner);
        }
        assertTrue(owner.coordinator().session().accessPolicy().passwordRequired());
        assertEquals(com.openggf.net.protocol.ChatMode.QUICK_CHAT, owner.coordinator().session().chatMode());
        assertTrue(owner.masterLinkRunning());
        assertNull(owner.manualInviteFallback(), "a registered LAN host has short codes");
        owner.coordinator().requestInvite();
        pollUntil("owner invite disclosure", () -> owner.coordinator().session().invite() != null, owner);
        String code = owner.coordinator().session().invite().code();
        TimeAttackSettings guestSettings = settings(freePort());
        guestSettings.setMasterSelection(new openggf.timeattack.MasterSelection.Custom(url));
        RaceSession guest = session("code-guest", guestSettings, new MemoryModStorage(), new Launches());
        guest.browse(SETUP, FP);
        pollUntil("guest browser", () -> guest.state() == RaceSession.State.BROWSING, owner, guest);
        assertTrue(guest.roomDirectory().listRooms("s2", 0).get(5, TimeUnit.SECONDS).rooms().isEmpty());
        guest.joinCode(code);
        pollUntil("code password prompt", () -> guest.state() == RaceSession.State.PASSWORD_REQUIRED, owner, guest);
        assertTrue(guest.connectingFromBrowser());
        assertNull(guest.coordinator());
        assertEquals(0, guest.connectWorkersRunning());
        guest.cancel();
        assertEquals(RaceSession.State.BROWSING, guest.state());
        assertNull(guest.passwordPrompt());
        guest.joinCode(code);
        pollUntil("fresh code prompt after cancellation", () -> guest.state() == RaceSession.State.PASSWORD_REQUIRED, owner, guest);
        if (routing.equals("RELAY")) {
            Field roomIdField = RaceSession.class.getDeclaredField("masterRoomId");
            roomIdField.setAccessible(true);
            String roomId = (String) roomIdField.get(owner);
            assertNotNull(roomId, "the admitted owner retains the real master room identity");
            // Expire the original grant through the master's actual injected clock;
            // fresh code resolution and relay admission still use the real socket path.
            controlled.advanceRaceTime(roomId, 31_000);
        }
        try (RoomPassword password = RoomPassword.of(PRIVATE_PASSWORD)) { guest.submitPassword(password); }
        pollUntil("code admission", () -> guest.state() == RaceSession.State.LOBBY
                && owner.coordinator().session().players().size() == 2, owner, guest);
        assertTrue(guest.coordinator().session().accessPolicy().passwordRequired());
        assertEquals(com.openggf.net.protocol.ChatMode.QUICK_CHAT, guest.coordinator().session().chatMode());
        guest.coordinator().requestInvite();
        pollUntil("admitted member sharing", () -> guest.coordinator().session().invite() != null, owner, guest);
        assertEquals(code, guest.coordinator().session().invite().code());
        owner.coordinator().setMemberInvites(false);
        pollUntil("authoritative host-only policy", () -> !guest.coordinator().session().accessPolicy().membersCanInvite(), owner, guest);
        assertNull(guest.coordinator().session().invite());
        assertEquals(RaceSession.State.LOBBY, guest.state());
        owner.leave();
        assertFalse(owner.masterLinkRunning());
        assertNull(owner.hostServer());
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void wrongPasswordOrRotatedCodeReturnsToTheBrowserWithoutAdmitting(boolean rotate) throws Exception {
        String url = startPrivateMaster("code-owner");
        TimeAttackSettings ownerSettings = settings(freePort());
        ownerSettings.setMasterSelection(new openggf.timeattack.MasterSelection.Custom(url));
        RaceSession owner = session("code-owner", ownerSettings, new MemoryModStorage(), new Launches());
        owner.browse(SETUP, FP);
        pollUntil("owner browser", () -> owner.state() == RaceSession.State.BROWSING, owner);
        try (RoomPassword password = RoomPassword.of(PRIVATE_PASSWORD)) {
            owner.createMasterRoom(rotate ? "RELAY" : "DIRECT", PRIVATE, password);
        }
        pollUntil("private owner", () -> owner.state() == RaceSession.State.LOBBY, owner);
        owner.coordinator().requestInvite();
        pollUntil("owner code", () -> owner.coordinator().session().invite() != null, owner);
        String code = owner.coordinator().session().invite().code();
        TimeAttackSettings guestSettings = settings(freePort());
        guestSettings.setMasterSelection(new openggf.timeattack.MasterSelection.Custom(url));
        RaceSession guest = session("code-guest", guestSettings, new MemoryModStorage(), new Launches());
        guest.browse(SETUP, FP);
        pollUntil("guest browser", () -> guest.state() == RaceSession.State.BROWSING, owner, guest);
        guest.joinCode(code);
        pollUntil("password prompt", () -> guest.state() == RaceSession.State.PASSWORD_REQUIRED, owner, guest);
        if (rotate) {
            long epoch = owner.coordinator().session().inviteEpoch();
            owner.coordinator().rotateInvite();
            pollUntil("rotated invite", () -> owner.coordinator().session().inviteEpoch() > epoch, owner);
        }
        try (RoomPassword password = RoomPassword.of(rotate ? PRIVATE_PASSWORD : "a wrong private password")) {
            guest.submitPassword(password);
        }
        pollUntil("denial returns to browser", () -> guest.state() == RaceSession.State.BROWSING, owner, guest);
        assertNull(guest.coordinator());
        assertEquals(1, owner.coordinator().session().players().size());
        assertTrue(guest.masterClient().isOpen());
        String notice = guest.consumeNotice();
        assertFalse(notice.contains(code));
        assertFalse(notice.contains(PRIVATE_PASSWORD));
    }

    @Test
    void engineChatPreferencesApplyOnJoinLiveAndAfterRoundResume() {
        AtomicBoolean disabled = new AtomicBoolean(true);
        RaceSession session = session("preferences", settings(27888), new MemoryModStorage(), new Launches(), () -> 0);
        session.setChatPreferenceSource(() -> false, disabled::get);
        FakeConnection connection = new FakeConnection();
        session.enterLobbyForTest(connection, false, ROUND, "tails");
        assertTrue(session.coordinator().session().chatDisabled());
        connection.control(new ControlMessage.ChatBroadcast(0, "Player", "hidden"));
        session.poll();
        assertTrue(session.coordinator().session().chatLines().isEmpty());
        disabled.set(false);
        connection.control(new ControlMessage.QuickChatBroadcast(0, "Player", "THIS_IS_ZONE", "s2", 0, 0));
        session.poll();
        assertTrue(session.coordinator().session().chatLines().getFirst().contains("Emerald Hill"));
        connection.control(start(ROUND, 1, "sonic", 1000, 100_000));
        session.poll();
        assertEquals(RaceSession.State.RACING, session.state());
        disabled.set(true);
        session.coordinator().pump(); // the race owns this pump while the scene is suspended
        assertTrue(session.coordinator().session().chatDisabled());
        assertTrue(session.coordinator().hudState().chatLines().isEmpty());
        session.runEnded();
        session.poll();
        assertTrue(session.coordinator().session().chatDisabled());
        assertTrue(session.coordinator().session().chatLines().isEmpty());
    }

}
