package openggf.racing.server.master;

import com.openggf.net.hub.RoomRoundAccess.Activity;
import com.openggf.net.protocol.ControlMessage;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.BiConsumer;
import java.util.function.LongSupplier;

import static openggf.racing.server.master.RacingStats.Metric.*;

/**
 * Per-master support counters. The broker and independent relay loops make short in-memory
 * updates under one lock. Snapshots leave that lock before any formatting or file access.
 * Only the master can see room admission and race outcomes for the relays it hosts.
 */
final class RacingStats {
    static final int DAYS = 7;

    enum Metric {
        MASTER_ADMISSIONS, DIRECT_ROUTES, RELAY_ROUTES,
        JOINS, LEFT_WITHOUT_START, ROUNDS, ROUNDS_WITH_STARTS, ROUNDS_WITH_OVERLAP, ROUNDS_WITH_TWO_FINISHERS,
        ENTRIES, ATTEMPTS, RESETS, FINISHED, LEFT_UNFINISHED, NO_FINISH, INTERRUPTED,
        HANDSHAKE_REJECTED, HANDSHAKE_TIMEOUT, CREATE_REJECTED, INVITE_REJECTED, ROUTE_UNAVAILABLE,
        BUILD_OR_ROM_MISMATCH, CAPACITY_REFUSED, JOIN_RATE_LIMITED, JOIN_REJECTED, ROOM_ADMISSION_REJECTED,
        START_REFUSED, FINISH_REJECTED, INVALID_ATTEMPT, INVALID_GHOST, REMOVALS,
        IDLE_TIMEOUT, WRITE_STALL, OUTBOUND_OVERLOAD, TRANSPORT_ERROR
    }

    record Live(int players, int racing, int occupiedRooms) { }
    record Day(String dateUtc, int estimatedPlayers, int estimatedRacers, int estimatedFinishers,
               int estimatedPlayersWithRaceIssues, int peakPlayers, int peakRacing, Map<Metric, Long> totals,
               Map<String, Map<Metric, Long>> byGroup) { }
    record Report(String asOfUtc, String startedUtc, String persistence, Live now, List<Day> days) { }

    // Only today's occupancy bitmaps are needed across restarts. Earlier days retain counts.
    record Checkpoint(int version, List<Day> days, byte[] players, byte[] racers, byte[] finishers,
                      byte[] playersWithRaceIssues) { }

    private final LongSupplier clock;
    private final String startedUtc;
    private final Map<String, Integer> connected = new HashMap<>();
    private final Map<String, Integer> racing = new HashMap<>();
    private int occupiedRooms;
    private boolean stopping;
    private long day;
    private final List<Day> previous = new ArrayList<>();
    private final EnumMap<Metric, Long> totals = new EnumMap<>(Metric.class);
    private final Map<String, Map<Metric, Long>> groups = new TreeMap<>();
    private int peakPlayers, peakRacing;
    private final BitSet players = new BitSet(), racers = new BitSet(), finishers = new BitSet();
    private final BitSet playersWithRaceIssues = new BitSet();

    RacingStats(LongSupplier clock) {
        this.clock = clock;
        long now = clock.getAsLong();
        startedUtc = Instant.ofEpochMilli(now).toString();
        day = utcDay(now);
    }

    private static long utcDay(long millis) {
        return Math.floorDiv(millis, 86_400_000L);
    }

    /** Only master replies that describe admission or routing. A route is not a room join. */
    void brokerReply(ControlMessage message) {
        Metric event = switch (message) {
            case ControlMessage.JoinAccepted ignored -> MASTER_ADMISSIONS;
            case ControlMessage.JoinRejected rejection -> RoomBroker.HANDSHAKE_TIMEOUT_REASON.equals(rejection.reason())
                    ? HANDSHAKE_TIMEOUT : HANDSHAKE_REJECTED;
            case ControlMessage.RoomJoinResult route -> "DIRECT".equals(route.routing())
                    ? DIRECT_ROUTES : RELAY_ROUTES;
            case ControlMessage.RoomRouteUnavailable ignored -> ROUTE_UNAVAILABLE;
            case ControlMessage.RoomJoinRejected rejection -> switch (rejection.reason()) {
                case RoomBroker.FINGERPRINT_MISMATCH -> BUILD_OR_ROM_MISMATCH;
                case RoomBroker.ROOM_UNDER_PRESSURE -> CAPACITY_REFUSED;
                case RoomBroker.JOIN_RATE_LIMITED -> JOIN_RATE_LIMITED;
                default -> JOIN_REJECTED;
            };
            case ControlMessage.RoomCreateRejected ignored -> CREATE_REJECTED;
            case ControlMessage.RoomInviteRejected ignored -> INVITE_REJECTED;
            default -> null;
        };
        if (event != null) count(event);
    }

    synchronized void count(Metric metric) {
        advance(clock.getAsLong());
        totals.merge(metric, 1L, Long::sum);
    }

    synchronized void stopping() {
        stopping = true;
    }

    BiConsumer<Activity, String> observe(OfficialRoomConfig official) {
        // Group every player-created relay together, including private ones. No player-supplied
        // room names, IDs, tracks or free-form reasons are used as labels.
        return new Room(official == null ? "playerRelays" : "official/" + official.game());
    }

    private static final class Member {
        boolean everStarted;
        boolean entered;
        boolean active;
        boolean finished;
    }

    /** One observer per relay lifetime. A new connection gets a new entry, even in a reused slot. */
    private final class Room implements BiConsumer<Activity, String> {
        private final String group;
        private final Map<String, Member> members = new HashMap<>();
        private int active;
        private boolean raced, overlapped, twoFinishers;
        private String firstFinisher;

        Room(String group) {
            this.group = group;
        }

        private void add(Metric metric) {
            totals.merge(metric, 1L, Long::sum);
            groups.computeIfAbsent(group, ignored -> new EnumMap<>(Metric.class))
                    .merge(metric, 1L, Long::sum);
        }

        @Override public void accept(Activity event, String identity) {
            synchronized (RacingStats.this) {
                advance(clock.getAsLong());
                switch (event) {
                    case JOINED -> {
                        if (members.isEmpty()) occupiedRooms++;
                        members.put(identity, new Member());
                        connected.merge(identity, 1, Integer::sum);
                        peakPlayers = Math.max(peakPlayers, connected.size());
                        players.set(bucket(identity));
                        add(JOINS);
                    }
                    case LEFT, REMOVED -> {
                        Member member = members.remove(identity);
                        if (member == null) return;
                        if (event == Activity.REMOVED) add(REMOVALS);
                        if (!stopping && !member.everStarted) add(LEFT_WITHOUT_START);
                        leave(identity, member, stopping ? INTERRUPTED : LEFT_UNFINISHED);
                        if (members.isEmpty()) occupiedRooms--;
                    }
                    case CLOSED -> {
                        if (!members.isEmpty()) occupiedRooms--;
                        members.forEach((id, member) -> leave(id, member, INTERRUPTED));
                        members.clear();
                        firstFinisher = null;
                    }
                    case ROUND_STARTED -> add(ROUNDS);
                    case ROUND_ENDED -> {
                        members.forEach((id, member) -> resolve(id, member, NO_FINISH));
                        raced = overlapped = twoFinishers = false;
                        firstFinisher = null;
                    }
                    case ATTEMPT_STARTED -> start(identity, members.get(identity));
                    case ATTEMPT_RESET, FINISHED, FINISH_REJECTED -> {
                        Member member = members.get(identity);
                        stopAttempt(identity, member);
                        if (event == Activity.FINISHED) finish(identity, member);
                        else if (event == Activity.ATTEMPT_RESET) add(RESETS);
                        else raceIssue(FINISH_REJECTED, identity);
                    }
                    case FULL -> add(CAPACITY_REFUSED);
                    case ADMISSION_REJECTED -> add(ROOM_ADMISSION_REJECTED);
                    case ADMISSION_RATE_LIMITED -> add(JOIN_RATE_LIMITED);
                    case ADMISSION_TIMEOUT -> add(HANDSHAKE_TIMEOUT);
                    case START_REFUSED -> raceIssue(START_REFUSED, identity);
                    case INVALID_ATTEMPT -> raceIssue(INVALID_ATTEMPT, identity);
                    case INVALID_GHOST -> raceIssue(INVALID_GHOST, identity);
                }
            }
        }

        private void raceIssue(Metric metric, String identity) {
            add(metric);
            playersWithRaceIssues.set(bucket(identity));
        }

        private void start(String identity, Member member) {
            if (!raced) {
                raced = true;
                add(ROUNDS_WITH_STARTS);
            }
            if (!member.entered) {
                member.everStarted = true;
                member.entered = true;
                add(ENTRIES);
            }
            member.active = true;
            active++;
            if (active == 2 && !overlapped) {
                overlapped = true;
                add(ROUNDS_WITH_OVERLAP);
            }
            racing.merge(identity, 1, Integer::sum);
            peakRacing = Math.max(peakRacing, racing.size());
            int bucket = bucket(identity);
            players.set(bucket);
            racers.set(bucket);
            add(ATTEMPTS);
        }

        private void finish(String identity, Member member) {
            int bucket = bucket(identity);
            players.set(bucket);
            racers.set(bucket);
            finishers.set(bucket);
            if (member.finished) return;
            member.finished = true;
            add(FINISHED);
            if (firstFinisher == null) firstFinisher = identity;
            else if (!twoFinishers && !firstFinisher.equals(identity)) {
                twoFinishers = true;
                add(ROUNDS_WITH_TWO_FINISHERS);
            }
        }

        private void stopAttempt(String identity, Member member) {
            if (!member.active) return;
            member.active = false;
            active--;
            release(racing, identity);
        }

        private void resolve(String identity, Member member, Metric unfinished) {
            stopAttempt(identity, member);
            if (member.entered && !member.finished) add(unfinished);
            member.entered = member.finished = false;
        }

        private void leave(String identity, Member member, Metric unfinished) {
            resolve(identity, member, unfinished);
            release(connected, identity);
        }
    }

    private static void release(Map<String, Integer> counts, String identity) {
        counts.computeIfPresent(identity, (key, n) -> n == 1 ? null : n - 1);
    }

    // Linear counting uses four fixed 32 KiB bitmaps, even under heavy identity churn.
    // Mix in the UTC day so the same identity does not occupy a stable bucket across days.
    private static final int BUCKETS = 1 << 18;

    private int bucket(String identity) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256")
                    .digest((day + "/" + identity).getBytes(StandardCharsets.US_ASCII));
            return ByteBuffer.wrap(hash).getInt() & (BUCKETS - 1);
        } catch (NoSuchAlgorithmException unavailable) {
            throw new IllegalStateException(unavailable);
        }
    }

    private static int estimate(BitSet bits) {
        int occupied = bits.cardinality();
        // At saturation keep the largest representable estimate instead of reporting a drop.
        return (int) Math.round(-BUCKETS * Math.log1p(-(double) Math.min(occupied, BUCKETS - 1) / BUCKETS));
    }

    private Day today() {
        Map<String, Map<Metric, Long>> breakdown = new TreeMap<>();
        groups.forEach((group, counts) -> breakdown.put(group, new EnumMap<>(counts)));
        EnumMap<Metric, Long> counts = new EnumMap<>(totals);
        for (Metric metric : Metric.values()) counts.putIfAbsent(metric, 0L);
        return new Day(LocalDate.ofEpochDay(day).toString(), estimate(players), estimate(racers),
                estimate(finishers), estimate(playersWithRaceIssues), peakPlayers, peakRacing, counts, breakdown);
    }

    private void advance(long now) {
        long next = utcDay(now);
        if (next <= day) return;
        previous.addFirst(today());
        previous.removeIf(past -> LocalDate.parse(past.dateUtc()).toEpochDay() <= next - DAYS);
        day = next;
        totals.clear();
        groups.clear();
        players.clear();
        racers.clear();
        finishers.clear();
        playersWithRaceIssues.clear();
        peakPlayers = connected.size();
        peakRacing = racing.size();
        connected.keySet().forEach(id -> players.set(bucket(id)));
        racing.keySet().forEach(id -> racers.set(bucket(id)));
    }

    private List<Day> days() {
        List<Day> result = new ArrayList<>(DAYS);
        result.add(today());
        result.addAll(previous);
        return List.copyOf(result);
    }

    synchronized Report report(String persistence) {
        long now = clock.getAsLong();
        advance(now);
        return new Report(Instant.ofEpochMilli(now).toString(), startedUtc, persistence,
                new Live(connected.size(), racing.size(), occupiedRooms), days());
    }

    synchronized Checkpoint checkpoint() {
        advance(clock.getAsLong());
        return new Checkpoint(1, days(), players.toByteArray(), racers.toByteArray(), finishers.toByteArray(),
                playersWithRaceIssues.toByteArray());
    }

    /** Called only on a new, unpublished collector. Never restore live gauges or memberships. */
    void restore(Checkpoint saved) {
        if (saved.version() != 1 || saved.days().isEmpty() || saved.days().size() > DAYS
                || saved.players().length > BUCKETS / 8 || saved.racers().length > BUCKETS / 8
                || saved.finishers().length > BUCKETS / 8 || saved.playersWithRaceIssues().length > BUCKETS / 8)
            throw new IllegalArgumentException("bad stats");
        long newer = day + 1;
        for (Day item : saved.days()) {
            long date = LocalDate.parse(item.dateUtc()).toEpochDay();
            if (date >= newer || item.totals().size() != Metric.values().length
                    || !validCounts(item.totals()) || item.peakRacing() < 0 || item.peakPlayers() < item.peakRacing()
                    || item.estimatedPlayers() < 0 || item.estimatedRacers() < 0 || item.estimatedFinishers() < 0
                    || item.estimatedPlayersWithRaceIssues() < 0)
                throw new IllegalArgumentException("bad stats day");
            item.byGroup().forEach((group, counts) -> {
                if (!("playerRelays".equals(group) || group.matches("official/[a-z0-9]{1,8}"))
                        || !validCounts(counts)) throw new IllegalArgumentException("bad stats group");
            });
            newer = date;
            if (date <= day - DAYS) continue;
            if (date < day) {
                previous.add(item);
                continue;
            }
            totals.putAll(item.totals());
            item.byGroup().forEach((group, counts) -> groups.put(group, new EnumMap<>(counts)));
            peakPlayers = item.peakPlayers();
            peakRacing = item.peakRacing();
            players.or(BitSet.valueOf(saved.players()));
            racers.or(BitSet.valueOf(saved.racers()));
            finishers.or(BitSet.valueOf(saved.finishers()));
            playersWithRaceIssues.or(BitSet.valueOf(saved.playersWithRaceIssues()));
            if (item.estimatedPlayers() != estimate(players) || item.estimatedRacers() != estimate(racers)
                    || item.estimatedFinishers() != estimate(finishers)
                    || item.estimatedPlayersWithRaceIssues() != estimate(playersWithRaceIssues))
                throw new IllegalArgumentException("inconsistent stats estimates");
        }
    }

    private static boolean validCounts(Map<Metric, Long> counts) {
        return !counts.isEmpty() && counts.values().stream().allMatch(n -> n != null && n >= 0);
    }
}
