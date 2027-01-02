package openggf.racing.server.master;

import com.openggf.net.protocol.ControlMessage;
import com.openggf.net.hub.HubConnection;
import com.openggf.net.protocol.RoomAccessPolicy;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.SequencedMap;
import java.util.Set;
import java.util.HashSet;
import java.util.function.LongSupplier;

/** Broker-loop-confined directory of live authenticated rooms. */
public final class SessionRegistry {
    public record RegistrationLease(HubConnection source, long generation) {
        public RegistrationLease {
            java.util.Objects.requireNonNull(source);
            if (generation < 1) throw new IllegalArgumentException("invalid registration generation");
        }

        @Override public boolean equals(Object other) {
            return other instanceof RegistrationLease lease
                    && source == lease.source && generation == lease.generation;
        }

        @Override public int hashCode() {
            return 31 * System.identityHashCode(source) + Long.hashCode(generation);
        }
    }

    public static final class RoomCreateException extends Exception {
        public RoomCreateException(String reason) {
            super(reason);
        }
    }

    public record RoomEntry(String roomId, ControlMessage.RoomDescriptor descriptor,
                            String routing, String hostFingerprint, String hostAddress,
                            int directPort, String determinismFingerprint, int playerCount,
                            long lastHeartbeatMillis, List<String> voteTrackKeys,
                            String certificateSha256, RegistrationLease lease,
                            String instanceId, long accessEpoch, long inviteEpoch) {
        public RoomEntry {
            voteTrackKeys = List.copyOf(voteTrackKeys == null ? List.of() : voteTrackKeys);
        }
    }

    private final LongSupplier clock;
    private final MasterConfig config;
    private final int capacity;
    private final SequencedMap<String, RoomEntry> rooms = new LinkedHashMap<>();
    private final Map<String, RoomEntry> pending = new LinkedHashMap<>();
    private final Set<String> activeDirect = new HashSet<>();
    private long counter;
    // Official rooms by configured position: they list first, in configuration order.
    private final Map<String, Integer> officialRank = new HashMap<>();
    /** The host address official rooms carry: the master itself, not a player's address. */
    static final String OFFICIAL_HOST = "master";

    public SessionRegistry(LongSupplier clock, MasterConfig config) {
        this(clock, config, 10_000);
    }

    SessionRegistry(LongSupplier clock, MasterConfig config, int capacity) {
        this.clock = clock;
        this.config = config;
        if (capacity < 1) throw new IllegalArgumentException("invalid room capacity");
        this.capacity = capacity;
    }

    public RoomEntry create(ControlMessage.RoomDescriptor descriptor, String routing,
                            String hostFingerprint, String hostAddress, int directPort,
                            String determinismFingerprint) throws RoomCreateException {
        return create(descriptor, routing, hostFingerprint, hostAddress, directPort,
                determinismFingerprint, List.of(), null);
    }

    public RoomEntry create(ControlMessage.RoomDescriptor descriptor, String routing,
                            String hostFingerprint, String hostAddress, int directPort,
                            String determinismFingerprint, List<String> voteTrackKeys)
            throws RoomCreateException {
        return create(descriptor, routing, hostFingerprint, hostAddress, directPort,
                determinismFingerprint, voteTrackKeys, null);
    }

    public RoomEntry create(ControlMessage.RoomDescriptor descriptor, String routing,
                            String hostFingerprint, String hostAddress, int directPort,
                            String determinismFingerprint, List<String> voteTrackKeys,
                            String certificateSha256) throws RoomCreateException {
        return create(descriptor, routing, hostFingerprint, hostAddress, directPort,
                determinismFingerprint, voteTrackKeys, certificateSha256, null);
    }

    public RoomEntry create(ControlMessage.RoomDescriptor descriptor, String routing,
                            String hostFingerprint, String hostAddress, int directPort,
                            String determinismFingerprint, List<String> voteTrackKeys,
                            String certificateSha256, RegistrationLease lease)
            throws RoomCreateException {
        RoomEntry entry = reserve(descriptor, routing, hostFingerprint, hostAddress,
                directPort, determinismFingerprint, voteTrackKeys, certificateSha256,
                lease, java.util.UUID.randomUUID().toString(), 0);
        if ("DIRECT".equals(routing)) {
            publishPendingDirect(entry);
            activateDirect(entry);
        } else {
            publish(entry);
        }
        return entry;
    }

    public RoomEntry reserve(ControlMessage.RoomDescriptor descriptor, String routing,
                             String hostFingerprint, String hostAddress, int directPort,
                             String determinismFingerprint, List<String> voteTrackKeys,
                             String certificateSha256, RegistrationLease lease,
                             String instanceId, long accessEpoch) throws RoomCreateException {
        if (descriptor == null || com.openggf.net.protocol.ChatMode.parse(descriptor.chatMode()) == null) {
            throw new RoomCreateException("invalid room chat mode");
        }
        if ("RELAY".equals(routing)) {
            descriptor = withChatMode(descriptor, config.relayChatMode(descriptor.chatMode()));
        }
        if (rooms.size() + pending.size() >= capacity) {
            throw new RoomCreateException("room directory full");
        }
        List<RoomEntry> allocated = new ArrayList<>(rooms.values());
        allocated.addAll(pending.values());
        long byIdentity = allocated.stream().filter(room ->
                room.hostFingerprint().equals(hostFingerprint)).count();
        if (byIdentity >= config.maxRoomsPerIdentity()) {
            throw new RoomCreateException("room cap per identity reached");
        }
        long byIp = allocated.stream().filter(room ->
                room.hostAddress().equals(hostAddress)).count();
        if (byIp >= config.maxRoomsPerIp()) {
            throw new RoomCreateException("room cap per address reached");
        }
        RoomEntry entry = new RoomEntry("r-" + ++counter, descriptor, routing,
                hostFingerprint, hostAddress, directPort, determinismFingerprint, 0,
                clock.getAsLong(), voteTrackKeys, certificateSha256, lease,
                instanceId, accessEpoch, 0);
        pending.put(entry.roomId(), entry);
        return entry;
    }

    /**
     * Reserves an official room: a relay room the master runs itself, under the master's own
     * fingerprint and a configured ID, with no registration lease. Per-identity and per-address
     * caps govern players' rooms and do not apply; the directory's capacity still does.
     */
    public RoomEntry reserveOfficial(String roomId, int rank, ControlMessage.RoomDescriptor descriptor,
                                     String masterFingerprint, String determinismFingerprint,
                                     List<String> voteTrackKeys, String instanceId)
            throws RoomCreateException {
        if (!openggf.timeattack.mp.OfficialRooms.isOfficial(roomId)) {
            throw new RoomCreateException("invalid official room id");
        }
        if (rooms.containsKey(roomId) || pending.containsKey(roomId)) {
            throw new RoomCreateException("official room already open");
        }
        if (descriptor == null || com.openggf.net.protocol.ChatMode.parse(descriptor.chatMode()) == null) {
            throw new RoomCreateException("invalid room chat mode");
        }
        if (rooms.size() + pending.size() >= capacity) {
            throw new RoomCreateException("room directory full");
        }
        RoomEntry entry = new RoomEntry(roomId, withChatMode(descriptor,
                config.relayChatMode(descriptor.chatMode())), "RELAY", masterFingerprint, OFFICIAL_HOST,
                0, determinismFingerprint, 0, clock.getAsLong(), voteTrackKeys, null, null,
                instanceId, 0, 0);
        officialRank.put(roomId, rank);
        pending.put(roomId, entry);
        return entry;
    }

    /** Whether {@code entry} is an official room the master runs. */
    public boolean isOfficial(RoomEntry entry) {
        return entry != null && officialRank.containsKey(entry.roomId());
    }

    public boolean publish(RoomEntry entry) {
        if (!"RELAY".equals(entry.routing())) return false;
        if (!pending.remove(entry.roomId(), entry)) return false;
        rooms.put(entry.roomId(), entry);
        return true;
    }

    public boolean publishPendingDirect(RoomEntry entry) {
        if (!"DIRECT".equals(entry.routing()) || !pending.remove(entry.roomId(), entry)) return false;
        rooms.put(entry.roomId(), entry);
        return true;
    }

    public boolean activateDirect(RoomEntry entry) {
        RoomEntry current = rooms.get(entry.roomId());
        if (current == null || !"DIRECT".equals(current.routing())
                || !java.util.Objects.equals(current.lease(), entry.lease())
                || !current.instanceId().equals(entry.instanceId())) return false;
        activeDirect.add(entry.roomId());
        return true;
    }

    public boolean isJoinable(RoomEntry entry) {
        return entry != null && ("RELAY".equals(entry.routing())
                || activeDirect.contains(entry.roomId()));
    }

    public void heartbeat(String roomId, int playerCount) {
        RoomEntry entry = rooms.get(roomId);
        if (entry != null) {
            rooms.put(roomId, new RoomEntry(entry.roomId(), entry.descriptor(),
                    entry.routing(), entry.hostFingerprint(), entry.hostAddress(),
                    entry.directPort(), entry.determinismFingerprint(),
                    Math.max(0, Math.min(playerCount, entry.descriptor().maxPlayers())),
                    clock.getAsLong(), entry.voteTrackKeys(), entry.certificateSha256(),
                    entry.lease(), entry.instanceId(), entry.accessEpoch(), entry.inviteEpoch()));
        }
    }

    public boolean updateTrack(String roomId, String hostFingerprint, int zone, int act) {
        RoomEntry room = rooms.get(roomId);
        return updateTrack(roomId, hostFingerprint, zone, act, room == null ? "ACT" : room.descriptor().trackKind());
    }

    public boolean updateTrack(String roomId, String hostFingerprint, int zone, int act, String kind) {
        RoomEntry room = rooms.get(roomId);
        return updateTrack(roomId, hostFingerprint, zone, act, kind, room == null ? "TIME_ATTACK" : room.descriptor().mode());
    }

    public boolean updateTrack(String roomId, String hostFingerprint, int zone, int act, String kind, String mode) {
        RoomEntry entry = rooms.get(roomId);
        if (entry == null || !entry.hostFingerprint().equals(hostFingerprint)) {
            return false;
        }
        ControlMessage.RoomDescriptor old = entry.descriptor();
        ControlMessage.RoomDescriptor updated = new ControlMessage.RoomDescriptor(
                old.name(), old.gameId(), zone, act, old.characterPolicy(),
                old.lockedCharacter(), old.maxPlayers(), old.verified(), old.accessPolicy(), old.chatMode(), kind, mode);
        rooms.put(roomId, new RoomEntry(entry.roomId(), updated, entry.routing(),
                entry.hostFingerprint(), entry.hostAddress(), entry.directPort(),
                entry.determinismFingerprint(), entry.playerCount(),
                entry.lastHeartbeatMillis(), entry.voteTrackKeys(),
                entry.certificateSha256(), entry.lease(), entry.instanceId(),
                entry.accessEpoch(), entry.inviteEpoch()));
        return true;
    }

    public boolean updateAccess(String roomId, RegistrationLease lease,
                                RoomAccessPolicy policy, long accessEpoch, long inviteEpoch) {
        RoomEntry entry = rooms.get(roomId);
        if (entry == null || !java.util.Objects.equals(entry.lease(), lease)) return false;
        ControlMessage.RoomDescriptor old = entry.descriptor();
        ControlMessage.RoomDescriptor updated = new ControlMessage.RoomDescriptor(
                old.name(), old.gameId(), old.zone(), old.act(), old.characterPolicy(),
                old.lockedCharacter(), old.maxPlayers(), old.verified(), policy, old.chatMode(), old.trackKind(), old.mode());
        rooms.put(roomId, new RoomEntry(entry.roomId(), updated, entry.routing(),
                entry.hostFingerprint(), entry.hostAddress(), entry.directPort(),
                entry.determinismFingerprint(), entry.playerCount(), entry.lastHeartbeatMillis(),
                entry.voteTrackKeys(), entry.certificateSha256(), entry.lease(),
                entry.instanceId(), accessEpoch, inviteEpoch));
        return true;
    }

    /** Updates discovery metadata from the room's authoritative host, never from a guest. */
    public boolean updateChatMode(String roomId, String hostFingerprint, String mode) {
        RoomEntry entry = rooms.get(roomId);
        if (entry == null || !entry.hostFingerprint().equals(hostFingerprint)
                || com.openggf.net.protocol.ChatMode.parse(mode) == null) {
            return false;
        }
        String effective = "RELAY".equals(entry.routing()) ? config.relayChatMode(mode) : mode;
        rooms.put(roomId, new RoomEntry(entry.roomId(), withChatMode(entry.descriptor(), effective),
                entry.routing(), entry.hostFingerprint(), entry.hostAddress(), entry.directPort(),
                entry.determinismFingerprint(), entry.playerCount(), entry.lastHeartbeatMillis(),
                entry.voteTrackKeys(), entry.certificateSha256(), entry.lease(), entry.instanceId(),
                entry.accessEpoch(), entry.inviteEpoch()));
        return true;
    }

    private static ControlMessage.RoomDescriptor withChatMode(ControlMessage.RoomDescriptor room,
                                                               String mode) {
        return new ControlMessage.RoomDescriptor(room.name(), room.gameId(), room.zone(), room.act(),
                room.characterPolicy(), room.lockedCharacter(), room.maxPlayers(), room.verified(),
                room.accessPolicy(), mode, room.trackKind(), room.mode());
    }

    public int expireStale() {
        return expireStaleRooms().size();
    }

    /** Remove the whole batch before the broker unregisters hosts, newest publication first. */
    List<RoomEntry> expireStaleRooms() {
        long cutoff = clock.getAsLong() - config.roomHeartbeatTimeoutSeconds() * 1000;
        List<RoomEntry> expired = new ArrayList<>();
        for (var it = rooms.sequencedValues().reversed().iterator(); it.hasNext();) {
            RoomEntry room = it.next();
            if ("DIRECT".equals(room.routing()) && room.lastHeartbeatMillis() < cutoff) {
                it.remove();
                activeDirect.remove(room.roomId());
                expired.add(room);
            }
        }
        return expired;
    }

    public void remove(String roomId) {
        rooms.remove(roomId);
        pending.remove(roomId);
        activeDirect.remove(roomId);
        officialRank.remove(roomId);
    }

    public List<RoomEntry> removeByHostFingerprint(String hostFingerprint) {
        List<RoomEntry> removed = new ArrayList<>();
        rooms.values().removeIf(room -> {
            if (room.hostFingerprint().equals(hostFingerprint)) {
                removed.add(room);
                return true;
            }
            return false;
        });
        activeDirect.removeIf(roomId -> !rooms.containsKey(roomId));
        return List.copyOf(removed);
    }

    public List<RoomEntry> removeByLease(RegistrationLease lease) {
        pending.values().removeIf(room -> lease.equals(room.lease()));
        List<RoomEntry> removed = new ArrayList<>();
        rooms.values().removeIf(room -> {
            if (lease.equals(room.lease())) {
                removed.add(room);
                return true;
            }
            return false;
        });
        activeDirect.removeIf(roomId -> !rooms.containsKey(roomId));
        return List.copyOf(removed);
    }

    public Optional<RoomEntry> find(String roomId) {
        return Optional.ofNullable(rooms.get(roomId));
    }

    public List<RoomEntry> list(String gameFilterOrNull) {
        return select(gameFilterOrNull, false, 0, Integer.MAX_VALUE).rooms();
    }

    public List<RoomEntry> listed(String gameFilterOrNull) {
        return select(gameFilterOrNull, true, 0, Integer.MAX_VALUE).rooms();
    }

    public int totalPages(String gameFilterOrNull) {
        int count = 0;
        for (RoomEntry room : rooms.values()) {
            if (matches(room, gameFilterOrNull, true)) count++;
        }
        return totalPagesForCount(count);
    }

    record RoomPage(List<RoomEntry> rooms, int totalPages) { }

    RoomPage listedPage(String gameFilterOrNull, int page) {
        if (page < 0) throw new IllegalArgumentException("negative room page");
        int size = config.browserPageSize();
        return select(gameFilterOrNull, true, (long) page * size, size);
    }

    private RoomPage select(String gameFilter, boolean listedOnly, long offset, int limit) {
        // Some official rooms may be pending or filtered out. Until we know how many
        // precede the players' rooms, skip only those guaranteed to fall before the page.
        long skip = Math.max(0L, offset - officialRank.size());
        long end = offset + limit;
        List<RoomEntry> officials = new ArrayList<>();
        List<RoomEntry> candidates = new ArrayList<>();
        int playerRooms = 0;
        for (RoomEntry room : rooms.sequencedValues().reversed()) {
            if (!matches(room, gameFilter, listedOnly)) continue;
            if (rank(room) != Integer.MAX_VALUE) {
                officials.add(room);
            } else {
                if (playerRooms >= skip && playerRooms < end) candidates.add(room);
                playerRooms++;
            }
        }
        if (!officials.isEmpty()) {
            // A stable sort keeps equal ranks in reverse publication order.
            officials.sort(Comparator.comparingInt(this::rank));
            candidates.addAll(0, officials);
        }
        int from = (int) Math.min(candidates.size(), offset - skip);
        int to = (int) Math.min(candidates.size(), end - skip);
        return new RoomPage(List.copyOf(candidates.subList(from, to)),
                totalPagesForCount(playerRooms + officials.size()));
    }

    private int rank(RoomEntry room) {
        Integer rank = officialRank.get(room.roomId());
        return rank == null ? Integer.MAX_VALUE : rank;
    }

    private boolean matches(RoomEntry room, String gameFilter, boolean listedOnly) {
        return (gameFilter == null || room.descriptor().gameId().equals(gameFilter))
                && (!listedOnly || isJoinable(room) && !room.descriptor().accessPolicy().passwordRequired());
    }

    int totalPagesForCount(int count) {
        if (count < 0) throw new IllegalArgumentException("negative room count");
        return Math.ceilDiv(count, config.browserPageSize());
    }
}
