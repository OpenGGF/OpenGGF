package openggf.racing.server.master;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.LongSupplier;
import java.util.logging.Logger;

/**
 * Keeps the master's configured official rooms open. Confined to the broker loop: it opens every
 * room at start-up, reopens one whose relay room has gone (after a short, growing delay), and
 * lets an operator close and reopen a room through the admin endpoint. An admin close lasts
 * until a reopen or a master restart; nothing else retires an official room, so an empty room
 * stays listed.
 */
final class OfficialRoomDirector {
    private static final Logger LOGGER = Logger.getLogger(OfficialRoomDirector.class.getName());
    static final long REOPEN_DELAY_MILLIS = 5_000;
    static final long MAX_REOPEN_DELAY_MILLIS = 60_000;

    /** What an operator sees for one official room. */
    record Status(String id, String roomId, String name, String game, boolean open,
                  boolean closedByAdmin, int playerCount, String lastProblem) { }

    private static final class Slot {
        final OfficialRoomConfig config;
        final int rank;
        boolean opening;
        boolean closedByAdmin;
        int failures;
        long nextAttemptAt;
        String lastProblem;

        Slot(OfficialRoomConfig config, int rank) {
            this.config = config;
            this.rank = rank;
        }
    }

    private final Map<String, Slot> slots = new LinkedHashMap<>();
    private final SessionRegistry registry;
    private final RelayRoomManager relays;
    private final String masterFingerprint;
    private final String chatMode;
    private final Executor brokerLoop;
    private final LongSupplier clock;
    private boolean closed;

    OfficialRoomDirector(List<OfficialRoomConfig> rooms, SessionRegistry registry,
                         RelayRoomManager relays, String masterFingerprint, String chatMode,
                         Executor brokerLoop, LongSupplier clock) {
        int rank = 0;
        for (OfficialRoomConfig room : rooms) slots.put(room.id(), new Slot(room, rank++));
        this.registry = registry;
        this.relays = relays;
        this.masterFingerprint = masterFingerprint;
        this.chatMode = chatMode;
        this.brokerLoop = brokerLoop;
        this.clock = clock;
    }

    /** Opens every configured room; the rest of the work completes on later broker turns. */
    void openAll() {
        for (Slot slot : slots.values()) open(slot);
    }

    /** Whether every room not closed by an operator is listed. */
    boolean allOpen() {
        return slots.values().stream().allMatch(slot -> slot.closedByAdmin || live(slot));
    }

    /** Reopens rooms that have gone, once their delay has passed. */
    void tick() {
        long now = clock.getAsLong();
        for (Slot slot : slots.values()) {
            if (closed || slot.closedByAdmin || slot.opening || live(slot)) continue;
            String roomId = slot.config.roomId();
            if (registry.find(roomId).isPresent() || relays.find(roomId).isPresent()) {
                // Half a room: drop what is left, then open it afresh.
                relays.retire(roomId, "official room restarting");
                registry.remove(roomId);
                failed(slot, "official room stopped", now);
                LOGGER.warning("official room " + slot.config.id() + " stopped; reopening");
                continue;
            }
            if (now >= slot.nextAttemptAt) open(slot);
        }
    }

    /** Closes a room until {@link #reopen}; false for an unknown ID. */
    boolean close(String id, String reason) {
        Slot slot = slots.get(id);
        if (slot == null) return false;
        slot.closedByAdmin = true;
        String roomId = slot.config.roomId();
        relays.retire(roomId, reason);
        registry.remove(roomId);
        return true;
    }

    /** Lifts an operator's close; the room opens on the next tick. False for an unknown ID. */
    boolean reopen(String id) {
        Slot slot = slots.get(id);
        if (slot == null) return false;
        slot.closedByAdmin = false;
        slot.failures = 0;
        slot.nextAttemptAt = 0;
        slot.lastProblem = null;
        return true;
    }

    List<Status> status() {
        List<Status> result = new ArrayList<>();
        for (Slot slot : slots.values()) {
            Optional<SessionRegistry.RoomEntry> entry = registry.find(slot.config.roomId());
            result.add(new Status(slot.config.id(), slot.config.roomId(), slot.config.name(),
                    slot.config.game(), live(slot), slot.closedByAdmin,
                    entry.map(SessionRegistry.RoomEntry::playerCount).orElse(0), slot.lastProblem));
        }
        return List.copyOf(result);
    }

    void close() {
        closed = true;
    }

    private boolean live(Slot slot) {
        String roomId = slot.config.roomId();
        return registry.find(roomId).isPresent() && relays.find(roomId).isPresent();
    }

    private void open(Slot slot) {
        if (closed) return;
        OfficialRoomConfig config = slot.config;
        SessionRegistry.RoomEntry entry;
        try {
            entry = registry.reserveOfficial(config.roomId(), slot.rank, config.descriptor(chatMode),
                    masterFingerprint, config.determinismFingerprint(), config.voteTrackKeys(),
                    UUID.randomUUID().toString());
        } catch (SessionRegistry.RoomCreateException refused) {
            failed(slot, refused.getMessage(), clock.getAsLong());
            return;
        }
        slot.opening = true;
        relays.prepareOfficialRoom(entry, config).whenComplete((prepared, error) -> {
            try {
                brokerLoop.execute(() -> complete(slot, entry, prepared, error));
            } catch (RejectedExecutionException stopped) {
                // The master is shutting down: nothing will publish the room.
                if (prepared != null) prepared.close();
            }
        });
    }

    private void complete(Slot slot, SessionRegistry.RoomEntry entry,
                          RoomBroker.RelayRoomDirectory.PreparedRoom prepared, Throwable error) {
        slot.opening = false;
        long now = clock.getAsLong();
        if (error != null || prepared == null) {
            registry.remove(entry.roomId());
            if (prepared != null) prepared.close();
            failed(slot, "official room preparation failed", now);
            LOGGER.warning("official room " + slot.config.id() + " could not open");
            return;
        }
        if (closed || slot.closedByAdmin) {
            prepared.close();
            registry.remove(entry.roomId());
            return;
        }
        try {
            prepared.publish(null);
        } catch (IllegalStateException unavailable) {
            registry.remove(entry.roomId());
            failed(slot, "official room preparation failed", now);
            return;
        }
        if (!registry.publish(entry)) {
            relays.retire(entry.roomId(), "official room registration canceled");
            failed(slot, "official room registration canceled", now);
            return;
        }
        slot.failures = 0;
        slot.lastProblem = null;
        LOGGER.info("official room " + slot.config.id() + " open as " + entry.roomId());
    }

    private static void failed(Slot slot, String problem, long now) {
        slot.failures++;
        slot.lastProblem = problem;
        long delay = Math.min(MAX_REOPEN_DELAY_MILLIS,
                REOPEN_DELAY_MILLIS << Math.min(4, slot.failures - 1));
        slot.nextAttemptAt = now + delay;
    }
}
