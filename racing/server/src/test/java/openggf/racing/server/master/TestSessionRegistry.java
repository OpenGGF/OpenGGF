package openggf.racing.server.master;

import com.openggf.net.protocol.ControlMessage;
import com.openggf.net.protocol.RoomAccessPolicy;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TestSessionRegistry {
    @Test
    void relayLimitPreservesDirectChoiceAndSurvivesTrackUpdates() throws Exception {
        var full = new ControlMessage.RoomDescriptor("Chat", "s3k", 0, 0,
                "OPEN", null, 8, false, "FULL_CHAT");
        var relay = registry.create(full, "RELAY", "relay-owner", "relay-address", 0, "f");
        var direct = registry.create(full, "DIRECT", "direct-owner", "direct-address", 1, "f");
        assertEquals("QUICK_CHAT", relay.descriptor().chatMode());
        assertEquals("FULL_CHAT", direct.descriptor().chatMode());
        assertTrue(registry.updateTrack(relay.roomId(), "relay-owner", 1, 0));
        assertEquals("QUICK_CHAT", registry.find(relay.roomId()).orElseThrow().descriptor().chatMode());
        assertTrue(registry.updateChatMode(direct.roomId(), "direct-owner", "OFF"));
        assertTrue(!registry.updateChatMode(direct.roomId(), "intruder", "FULL_CHAT"));
        assertTrue(!registry.updateChatMode(direct.roomId(), "direct-owner", "unknown"));
        registry.heartbeat(direct.roomId(), 3);
        assertEquals("OFF", registry.find(direct.roomId()).orElseThrow().descriptor().chatMode());
        assertTrue(registry.updateChatMode(relay.roomId(), "relay-owner", "FULL_CHAT"));
        assertEquals("QUICK_CHAT", registry.find(relay.roomId()).orElseThrow().descriptor().chatMode());
    }

    private long now = 1_000_000;
    private SessionRegistry registry;

    @BeforeEach
    void setUp() {
        registry = new SessionRegistry(() -> now, MasterConfig.defaults());
    }

    private static ControlMessage.RoomDescriptor desc(String name) {
        return new ControlMessage.RoomDescriptor(name, "s3k", 0, 0,
                "OPEN", null, 8, false);
    }

    @Test
    void createListFindAndFilter() throws Exception {
        SessionRegistry.RoomEntry room = registry.create(desc("A"), "DIRECT", "fp-a",
                "1.1.1.1", 27888, "0.6:cafe");
        registry.create(new ControlMessage.RoomDescriptor("B", "s2", 0, 0,
                        "OPEN", null, 8, false), "RELAY", "fp-b", "2.2.2.2",
                0, "0.6:cafe");
        assertTrue(room.roomId().startsWith("r-"));
        assertEquals(2, registry.list(null).size());
        assertEquals(1, registry.list("s3k").size());
        assertEquals(1, registry.totalPages(null));
        assertTrue(registry.find(room.roomId()).isPresent());
    }

    @Test
    void browserPagesSplitTiedOfficialRanksAndCountOnlyVisibleRooms() throws Exception {
        MasterConfig twoPerPage = new MasterConfig(null, null, null, false, null, null,
                null, 0, 0, 0, 0, 0, 0, false, 0, 0, 0, 2, 0, 0, 0);
        registry = new SessionRegistry(() -> now, twoPerPage);
        var late = registry.reserveOfficial("official-late", 1, desc("Late"), "m", "f", List.of(), "a");
        var early = registry.reserveOfficial("official-early", 1, desc("Early"), "m", "f", List.of(), "b");
        var first = registry.reserveOfficial("official-first", 0, desc("First"), "m", "f", List.of(), "c");
        registry.reserveOfficial("official-pending", 0, desc("Pending"), "m", "f", List.of(), "d");
        assertTrue(registry.publish(first));
        assertTrue(registry.publish(early));
        var oldest = registry.create(desc("Oldest"), "DIRECT", "old", "old", 1, "f");
        assertTrue(registry.publish(late));
        var newest = registry.create(desc("Newest"), "RELAY", "new", "new", 0, "f");
        var other = registry.create(new ControlMessage.RoomDescriptor("Other", "s2", 0, 0,
                "OPEN", null, 8, false), "RELAY", "other", "other", 0, "f");
        registry.create(new ControlMessage.RoomDescriptor("Private", "s3k", 0, 0,
                "OPEN", null, 8, false, new RoomAccessPolicy(RoomAccessPolicy.Mode.PRIVATE, false)),
                "DIRECT", "hidden", "hidden", 1, "f");
        var pending = registry.reserve(desc("Installing"), "DIRECT", "host", "ip", 1, "f",
                List.of(), null, null, "instance", 0);
        assertTrue(registry.publishPendingDirect(pending));

        assertEquals(List.of(first, late), registry.listedPage("s3k", 0).rooms());
        assertEquals(List.of(early, newest), registry.listedPage("s3k", 1).rooms());
        assertEquals(List.of(oldest), registry.listedPage("s3k", 2).rooms());
        assertThrows(IllegalArgumentException.class, () -> registry.listedPage(null, -1));
        assertEquals(new SessionRegistry.RoomPage(List.of(), 3), registry.listedPage("s3k", Integer.MAX_VALUE));
        assertEquals(new SessionRegistry.RoomPage(List.of(), 0), registry.listedPage("s1", 0));
        assertEquals(List.of(first, late, early, other, newest, oldest), registry.listed(null));

        assertTrue(registry.activateDirect(pending));
        registry.heartbeat(oldest.roomId(), 4);
        assertEquals(List.of(early, pending), registry.listedPage(null, 1).rooms());
        assertEquals(4, registry.totalPages(null));
        assertEquals(4, registry.listedPage(null, 3).rooms().getFirst().playerCount());
    }

    @Test
    void perIdentityAndPerIpCapsReject() throws Exception {
        registry.create(desc("1"), "DIRECT", "fp", "1.1.1.1", 1, "f");
        registry.create(desc("2"), "DIRECT", "fp", "1.1.1.1", 2, "f");
        assertThrows(SessionRegistry.RoomCreateException.class,
                () -> registry.create(desc("3"), "DIRECT", "fp", "1.1.1.1", 3, "f"));

        registry.create(desc("4"), "DIRECT", "fp2", "9.9.9.9", 4, "f");
        registry.create(desc("5"), "DIRECT", "fp3", "9.9.9.9", 5, "f");
        registry.create(desc("6"), "DIRECT", "fp4", "9.9.9.9", 6, "f");
        registry.create(desc("7"), "DIRECT", "fp5", "9.9.9.9", 7, "f");
        assertThrows(SessionRegistry.RoomCreateException.class,
                () -> registry.create(desc("8"), "DIRECT", "fp6", "9.9.9.9", 8, "f"));
    }

    @Test
    void staleRoomsExpireHeartbeatKeepsAlive() throws Exception {
        SessionRegistry.RoomEntry room = registry.create(desc("A"), "DIRECT", "fp",
                "1.1.1.1", 1, "f");
        now += MasterConfig.defaults().roomHeartbeatTimeoutSeconds() * 1000 - 1;
        registry.heartbeat(room.roomId(), 3);
        assertEquals(0, registry.expireStale());
        assertEquals(3, registry.find(room.roomId()).orElseThrow().playerCount());

        now += MasterConfig.defaults().roomHeartbeatTimeoutSeconds() * 1000 + 1;
        assertEquals(1, registry.expireStale());
        assertTrue(registry.find(room.roomId()).isEmpty());
    }

    @Test
    void hostDisconnectRemovesAllTheirRooms() throws Exception {
        registry.create(desc("A"), "DIRECT", "fp", "1.1.1.1", 1, "f");
        registry.create(desc("B"), "DIRECT", "fp", "1.1.1.1", 2, "f");
        assertEquals(2, registry.removeByHostFingerprint("fp").size());
        assertTrue(registry.list(null).isEmpty());
    }

    @Test
    void relayRoomsAreExemptFromHeartbeatExpiry() throws Exception {
        SessionRegistry.RoomEntry relay = registry.create(desc("R"), "RELAY", "fp-r",
                "3.3.3.3", 0, "f");
        now += MasterConfig.defaults().roomHeartbeatTimeoutSeconds() * 1000 + 1;
        assertEquals(0, registry.expireStale());
        assertTrue(registry.find(relay.roomId()).isPresent());
    }

    @Test
    void updateTrackReplacesDescriptorForOwnerOnly() throws Exception {
        SessionRegistry.RoomEntry room = registry.create(desc("A"), "DIRECT", "fp",
                "1.1.1.1", 1, "f", java.util.List.of("s3k:0:1"));
        assertTrue(registry.updateTrack(room.roomId(), "fp", 1, 1));
        assertEquals(1, registry.find(room.roomId()).orElseThrow().descriptor().zone());
        assertEquals(java.util.List.of("s3k:0:1"),
                registry.find(room.roomId()).orElseThrow().voteTrackKeys());
        assertTrue(!registry.updateTrack(room.roomId(), "not-owner", 2, 0));
        assertEquals(1, registry.find(room.roomId()).orElseThrow().descriptor().zone());
    }

    @Test
    void disconnectRemovesOnlyTheExactConnectionAndGeneration() throws Exception {
        com.openggf.net.hub.HubConnection source = new TestRoomBroker.FakeConnection();
        SessionRegistry.RegistrationLease old = new SessionRegistry.RegistrationLease(source, 1);
        SessionRegistry.RegistrationLease current = new SessionRegistry.RegistrationLease(source, 2);
        SessionRegistry.RoomEntry first = registry.create(desc("A"), "DIRECT", "fp", "ip", 1,
                "build", java.util.List.of(), null, old);
        SessionRegistry.RoomEntry second = registry.create(desc("B"), "DIRECT", "fp", "ip", 1,
                "build", java.util.List.of(), null, current);
        assertEquals(java.util.List.of(first), registry.removeByLease(old));
        assertEquals(second, registry.find(second.roomId()).orElseThrow());
        assertTrue(registry.removeByLease(new SessionRegistry.RegistrationLease(
                new TestRoomBroker.FakeConnection(), 2)).isEmpty());
    }

    @Test
    void unpublishedReservationsCountTowardCapsAndCanceledReservationsCannotPublish() throws Exception {
        SessionRegistry.RegistrationLease lease = new SessionRegistry.RegistrationLease(
                new TestRoomBroker.FakeConnection(), 1);
        SessionRegistry.RoomEntry first = registry.reserve(desc("A"), "RELAY", "fp", "ip", 0,
                "build", java.util.List.of(), null, lease, "instance-a", 0);
        registry.reserve(desc("B"), "RELAY", "fp", "ip", 0,
                "build", java.util.List.of(), null, lease, "instance-b", 0);
        assertTrue(registry.list(null).isEmpty());
        assertTrue(registry.find(first.roomId()).isEmpty());
        assertThrows(SessionRegistry.RoomCreateException.class, () -> registry.create(
                desc("C"), "RELAY", "fp", "ip", 0, "build"));
        registry.remove(first.roomId());
        assertTrue(!registry.publish(first));
        assertTrue(registry.list(null).isEmpty());
        assertTrue(registry.create(desc("C"), "RELAY", "fp", "ip", 0, "build") != null);
    }

    @Test
    void trackUpdatesPreservePrivatePolicyInstanceAndEpochs() throws Exception {
        SessionRegistry.RegistrationLease lease = new SessionRegistry.RegistrationLease(
                new TestRoomBroker.FakeConnection(), 1);
        SessionRegistry.RoomEntry room = registry.create(desc("A"), "DIRECT", "fp", "ip", 1,
                "build", java.util.List.of(), null, lease);
        com.openggf.net.protocol.RoomAccessPolicy privatePolicy = new com.openggf.net.protocol.RoomAccessPolicy(
                com.openggf.net.protocol.RoomAccessPolicy.Mode.PRIVATE, false);
        assertTrue(registry.updateAccess(room.roomId(), lease, privatePolicy, 4, 7));
        assertTrue(registry.updateChatMode(room.roomId(), "fp", "OFF"));
        assertTrue(registry.updateTrack(room.roomId(), "fp", 1, 1));
        SessionRegistry.RoomEntry updated = registry.find(room.roomId()).orElseThrow();
        assertEquals(privatePolicy, updated.descriptor().accessPolicy());
        assertEquals("OFF", updated.descriptor().chatMode());
        assertEquals(lease, updated.lease());
        assertEquals(room.instanceId(), updated.instanceId());
        assertEquals(4, updated.accessEpoch());
        assertEquals(7, updated.inviteEpoch());
        assertTrue(registry.listed(null).isEmpty());
        assertEquals(1, registry.list(null).size());
        assertTrue(registry.updateAccess(room.roomId(), lease, privatePolicy, 5, 8));
        assertEquals("OFF", registry.find(room.roomId()).orElseThrow().descriptor().chatMode());
    }

    @Test
    void globalCapacityIncludesPendingRegistrationsAndIsReleasedByCancellation() throws Exception {
        SessionRegistry bounded = new SessionRegistry(() -> now, MasterConfig.defaults(), 1);
        SessionRegistry.RoomEntry pending = bounded.reserve(desc("Pending"), "RELAY", "owner", "ip", 0,
                "build", java.util.List.of(), null, null, "instance", 0);
        assertThrows(SessionRegistry.RoomCreateException.class, () -> bounded.create(
                desc("Other"), "DIRECT", "another-owner", "another-ip", 1, "build"));
        bounded.remove(pending.roomId());
        assertTrue(bounded.create(desc("Other"), "DIRECT", "another-owner", "another-ip", 1, "build") != null);
    }

    @Test
    void configLoadsFromYamlWithDefaults(@org.junit.jupiter.api.io.TempDir java.nio.file.Path dir)
            throws Exception {
        java.nio.file.Path yaml = dir.resolve("master.yaml");
        java.nio.file.Files.writeString(yaml, """
                port: 12345
                attackMode: true
                identityPowBits: 8
                """);
        MasterConfig config = MasterConfig.load(yaml);
        assertEquals(12345, config.port());
        assertTrue(config.attackMode());
        assertEquals(8, config.identityPowBits());
        assertEquals(20, MasterConfig.defaults().identityPowBits());
        assertEquals(2, config.maxRoomsPerIdentity());
        assertEquals(48, config.establishedAgeHours());
        assertEquals(27900, MasterConfig.defaults().port());
        assertEquals(0, new MasterConfig(0, null, null, true, null, 0, "t",
                0, 0, 0, 0, 0, 0, false, 0, 0, 0, 0, 0, 0, 0).port());
    }
}
