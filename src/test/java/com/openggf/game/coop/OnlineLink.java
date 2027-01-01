package com.openggf.game.coop;

import com.openggf.game.GameServices;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Comparator;
import java.util.PriorityQueue;
import java.util.SplittableRandom;

import static org.junit.jupiter.api.Assertions.*;

/** #1750. Run real gameplay on both sides. Only packet arrival and display deadlines use virtual time. */
final class OnlineLink {
    static final int TICKS = 1800;
    private static final int WINDOW = 8;
    private static final int COPIES = 4;
    private enum Policy { WAIT, WAIT_JITTER, PREDICT, BUFFER_TWO }
    private record Packet(int due, int tick, int slot, ByteBuffer rows) { }

    private final OnlineAct act;
    private final OnlineCoopProbe.Peer peer;
    private final int seats;
    private final int[][] received = new int[4][TICKS];
    private final CoopInputFrame[] used = new CoopInputFrame[TICKS];
    private final int[] lag = new int[TICKS];
    private final byte[][] states = new byte[TICKS][];
    private final OnlineAct.Point[] history = new OnlineAct.Point[WINDOW];
    private final PriorityQueue<Packet> queue = new PriorityQueue<>(Comparator.comparingInt(Packet::due));
    private final SplittableRandom[] random = new SplittableRandom[4];
    private final int[] orderedUntil = new int[4];
    private int next, contiguous, lost, stalls, consecutive, longest, catchups, corrections, replayed, maxDepth;
    private int maxJump, maxCamera, moved, bigJumps, crossings;

    private OnlineLink(OnlineAct act, OnlineCoopProbe.Peer peer) {
        this.act = act;
        this.peer = peer;
        seats = act.roster.members().size();
        for (int slot = 0; slot < seats; slot++) {
            random[slot] = new SplittableRandom(1750 + peer.slot + (slot >= 2 ? 2 * slot : 0));
            Arrays.fill(received[slot], -1);
        }
    }

    static void run(OnlineAct act, OnlineCoopProbe.Peer peer) throws Exception {
        // Keep network history behind a settled level boundary. The remote seat never reads P1's tape.
        for (int i = 0; i < 60; i++) act.step(CoopInputFrame.NEUTRAL);
        var floor = act.capture();
        peer.check(60, act.state());
        var control = new OnlineLink(act, peer);
        control.play(0, Policy.WAIT, false);
        for (int tick = 0; tick < TICKS; tick++) peer.check(tick + 61, act.digest(control.states[tick]));
        if (control.seats == 2) control.verifyRepair(floor);
        for (int rtt : new int[]{30, 50, 80, 100, 150}) {
            if (control.seats == 4 && (rtt == 30 || rtt == 80)) continue;
            for (boolean ordered : new boolean[]{false, true}) {
                for (var policy : Policy.values()) {
                    if ((control.seats == 4 || rtt == 50 || rtt == 100)
                            && policy != Policy.WAIT_JITTER && policy != Policy.BUFFER_TWO) continue;
                    act.restore(floor);
                    var trial = new OnlineLink(act, peer);
                    trial.play(rtt, policy, ordered);
                    trial.report(rtt, policy, ordered, control);
                }
            }
        }
    }

    private void verifyRepair(OnlineAct.Point floor) throws IOException {
        // Check that the guest actually affects gameplay, independently of the pad bytes in the hash.
        act.restore(floor);
        for (int i = 0; i < 32; i++) act.step(used[i]);
        int[] withGuest = partnerPosition();
        act.restore(floor);
        for (int i = 0; i < 32; i++) act.step(new CoopInputFrame(used[i].p1(), 0, 0, 0));
        int[] withoutGuest = partnerPosition();
        assertFalse(Arrays.equals(withGuest, withoutGuest), "No physical P2 effect");

        // A real one-sided world error with identical inputs. Recover from local state and the input log.
        act.restore(floor);
        for (int i = 0; i < WINDOW; i++) {
            act.step(used[i]);
            if (i == 3 && peer.slot == 1) GameServices.rng().nextRaw();
            if (i < 3) peer.check(i + 61, act.state());
            if (i == 3) assertFalse(peer.equal(act.state()), "Missed an extra RNG draw");
        }
        act.restore(floor);
        for (int i = 0; i < WINDOW; i++) {
            act.step(used[i]);
            var state = act.state();
            assertArrayEquals(act.digest(states[i]), state, "Failed local repair at input " + (i + 1));
            peer.check(i + 61, state);
        }
        System.out.println("FAULT injected=64 detected=64 restored=60 matchedThrough=68 p2="
                + Arrays.toString(withGuest) + " muted=" + Arrays.toString(withoutGuest));
    }

    private int[] partnerPosition() {
        var p2 = act.roster.members().get(1);
        return new int[]{p2.getCentreX(), p2.getCentreY()};
    }

    private static int primary(int tick) {
        return 8 | (tick % 61 < 16 ? 16 : 0);
    }

    // A second pad with short direction changes and jumps independent of the first pad.
    static int partner(int tick) {
        int direction = tick % 143 < 118 ? 8 : tick % 143 < 129 ? 4 : 0;
        return direction | (tick % 59 < 9 ? 0x10 : 0) | (tick % 97 == 41 ? 0x20 : 0);
    }

    private void play(int rtt, Policy policy, boolean ordered) throws IOException {
        int delay = switch (policy) {
            case WAIT -> (int) Math.ceil(rtt * 60.0 / 2000);
            case WAIT_JITTER -> (int) Math.ceil((rtt / 2.0 + 12) * 60 / 1000);
            case PREDICT -> 0;
            case BUFFER_TWO -> 2;
        };
        int maxPrediction = policy == Policy.WAIT || policy == Policy.WAIT_JITTER ? 0 : WINDOW;
        // Even a peer that confirms early must send its redundant final packets to the other.
        int packets = TICKS + (ordered ? 0 : COPIES - 1);
        for (int now = 0; now < TICKS + 60; now++) {
            if (now < packets) send(now, rtt, ordered);
            int firstMissing = contiguous;
            while (!queue.isEmpty() && queue.peek().due <= now) {
                var packet = queue.remove();
                for (int i = 0; i < (ordered ? 1 : COPIES); i++) {
                    int tick = packet.tick - i;
                    if (tick >= 0 && tick < TICKS) received[packet.slot][tick] = packet.rows.getShort(4 + 2 * i);
                }
            }
            complete: while (contiguous < TICKS) {
                for (int slot = 0; slot < seats; slot++) if (received[slot][contiguous] < 0) break complete;
                contiguous++;
            }
            for (int i = firstMissing; i < next; i++) {
                if (wrongPrediction(i)) {
                    correct(i);
                    break;
                }
            }
            // Never spend more than two ordinary ticks in a picture catching up after a stall.
            int target = Math.min(TICKS, now + 1 - delay);
            int stop = Math.min(Math.min(target, contiguous + maxPrediction), next + 2);
            if (next < target && next == stop) {
                stalls++;
                longest = Math.max(longest, ++consecutive);
            } else consecutive = 0;
            if (stop - next == 2) catchups++;
            while (next < stop) {
                lag[next] = now - next;
                step(next++);
            }
            if (next == TICKS && contiguous == TICKS && now >= packets - 1) return;
        }
        fail("Unconfirmed input " + contiguous + " after bounded drain");
    }

    private void send(int now, int rtt, boolean ordered) throws IOException {
        if (now < TICKS) received[peer.slot][now] = script(peer.slot, now);
        // Two JVMs run the world. Each supplies one or two scripts. Every observer has one
        // instant local pad and one or three independently impaired streams, even if co-located.
        for (int source = peer.slot; source < seats; source += 2) {
            int count = ordered ? 1 : COPIES;
            var packet = ByteBuffer.allocate(4 + 2 * count).putInt(now);
            for (int i = 0; i < count; i++) {
                int tick = now - i;
                packet.putShort((short) (tick < 0 || tick >= TICKS ? 0 : script(source, tick)));
            }
            if (source >= 2) schedule(source, now, rtt, ordered, ByteBuffer.wrap(packet.array().clone()));
            schedule(source ^ 1, now, rtt, ordered, peer.exchange(packet));
        }
    }

    static int script(int slot, int tick) {
        return switch (slot) {
            case 0 -> primary(tick);
            case 1 -> partner(tick);
            case 2 -> tick % 107 < 80 ? 8 : 0x28;
            case 3 -> partner(tick + 31);
            default -> throw new IllegalArgumentException();
        };
    }

    private void schedule(int slot, int now, int rtt, boolean ordered, ByteBuffer rows) {
        // Same loss and jitter draws for each policy. Ordered delivery models one RTT for repair
        // and holds following packets. Unordered delivery uses this and the last three pad rows.
        double ms = rtt == 0 ? 0 : rtt / 2.0 + random[slot].nextDouble(-12, 12);
        if (rtt != 0 && random[slot].nextDouble() < 0.01) {
            lost++;
            if (!ordered) return;
            ms += rtt;
        }
        int due = now + (int) Math.ceil(ms * 60 / 1000);
        if (ordered) due = orderedUntil[slot] = Math.max(orderedUntil[slot], due);
        queue.add(new Packet(due, now, slot, rows));
    }

    private boolean wrongPrediction(int tick) {
        for (int slot = 0; slot < seats; slot++) {
            int actual = received[slot][tick];
            if (actual >= 0 && actual != used[tick].held(slot)) return true;
        }
        return false;
    }

    private int pad(int slot, int tick) {
        if (received[slot][tick] >= 0) return received[slot][tick];
        return tick == 0 ? 0 : used[tick - 1].held(slot);
    }

    private void step(int tick) throws IOException {
        if (tick >= contiguous) history[tick % WINDOW] = act.capture();
        used[tick] = new CoopInputFrame(pad(0, tick), pad(1, tick), pad(2, tick), pad(3, tick));
        act.step(used[tick]);
        states[tick] = act.observation();
    }

    private void correct(int tick) throws IOException {
        int depth = next - tick;
        assertTrue(depth <= WINDOW);
        corrections++;
        replayed += depth;
        maxDepth = Math.max(maxDepth, depth);
        var before = pose();
        act.restore(history[tick % WINDOW]);
        for (int i = tick; i < next; i++) step(i);
        var after = pose();
        // Count on-screen centre changes separately from appearing, disappearing or waiting
        // off-screen. A parked follower's sentinel coordinates must not become a huge visible snap.
        if (inside(before) != inside(after)) crossings++;
        if (inside(before) && inside(after)) {
            int delta = Math.max(Math.abs(before[0] - after[0]), Math.abs(before[1] - after[1]));
            if (delta > 0) moved++;
            if (delta >= 8) bigJumps++;
            maxJump = Math.max(maxJump, delta);
        }
        maxCamera = Math.max(maxCamera, Math.max(Math.abs(before[2] - after[2]), Math.abs(before[3] - after[3])));
    }

    private boolean inside(int[] pose) {
        var camera = GameServices.camera();
        return pose[0] >= 0 && pose[0] < camera.getWidth() && pose[1] >= 0 && pose[1] < camera.getHeight();
    }

    private int[] pose() {
        var remote = act.roster.members().get(1 - peer.slot);
        var camera = GameServices.camera();
        return new int[]{remote.getCentreX() - camera.getX(), remote.getCentreY() - camera.getY(),
                camera.getX(), camera.getY()};
    }

    private void report(int rtt, Policy policy, boolean ordered, OnlineLink control) {
        Arrays.sort(lag);
        int first = 0, different = 0;
        for (int i = 0; i < TICKS; i++) {
            assertEquals(control.used[i], used[i], "Incorrect input reconstruction at tick " + (i + 61));
            if (Arrays.equals(control.states[i], states[i])) continue;
            if (++different == 1) {
                first = i + 1;
                int pos = Arrays.mismatch(control.states[i], states[i]);
                System.out.printf("DIFF p%d %s seats=%d rtt=%d ordered=%s input=%d expected=%s replay=%s%n",
                        peer.slot + 1, policy, seats, rtt, ordered, first,
                        excerpt(control.states[i], pos), excerpt(states[i], pos));
            }
        }
        System.out.printf("NET p%d seats=%d rtt=%d ordered=%s %s n=%d loss=%d lag50/95/max=%d/%d/%d "
                        + "stalls=%d longest=%d catchups=%d corrections=%d replayed=%d maxDepth=%d "
                        + "moved=%d crossings=%d jumps8px=%d maxJump=%d maxCamera=%d firstDiff=%d different=%d%n",
                peer.slot + 1, seats, rtt, ordered, policy, TICKS, lost, lag[TICKS / 2 - 1], lag[TICKS * 95 / 100 - 1],
                lag[TICKS - 1], stalls, longest, catchups, corrections, replayed, maxDepth, moved, crossings, bigJumps, maxJump, maxCamera, first, different);
        // Whether speculation converges is a measurement. Waiting must always be exact.
        if (policy == Policy.WAIT || policy == Policy.WAIT_JITTER) assertEquals(0, different);
    }

    private static String excerpt(byte[] bytes, int pos) {
        int start = Math.max(0, pos - 55);
        return new String(bytes, start, Math.min(bytes.length, pos + 115) - start, StandardCharsets.UTF_8);
    }
}
