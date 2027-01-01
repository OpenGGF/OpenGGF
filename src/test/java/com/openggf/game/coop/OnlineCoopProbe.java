package com.openggf.game.coop;

import com.openggf.net.hub.TrackRules;
import com.openggf.net.protocol.TrackKey;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

/**
 * #1750. Two independent gameplay sessions with local media and real loopback I/O.
 * Run explicitly through maven_queue.py with -Dtest=OnlineCoopProbe. No discovery or external endpoint.
 */
class OnlineCoopProbe {
    private static final InetAddress LOCAL = InetAddress.getLoopbackAddress();
    private static final int TIMEOUT_MS = 120_000;
    @TempDir Path temp;

    @ParameterizedTest
    @EnumSource(OnlineAct.Route.class)
    void wholeAct(OnlineAct.Route route) throws Exception {
        pair(route, 0);
    }

    @Test
    void relayCatalogue() {
        var track = new TrackKey("s2", "ACT", 0, 0);
        assertTrue(TrackRules.legal(track, "TIME_ATTACK"));
        assertFalse(TrackRules.legal(track, "COOP"));
    }

    @ParameterizedTest
    @ValueSource(ints = {2, 4})
    void lateInputs(int seats) throws Exception {
        pair(OnlineAct.Route.EHZ, seats);
    }

    private void pair(OnlineAct.Route route, int seats) throws Exception {
        var log = temp.resolve("peer.log");
        try (var server = new ServerSocket(0, 1, LOCAL)) {
            server.setSoTimeout(TIMEOUT_MS);
            var child = start(log, route, OnlineCoopProbe.class, List.of("-Xmx768m", "-XX:ActiveProcessorCount=2"),
                    Integer.toString(server.getLocalPort()), Integer.toString(seats));
            try {
                try (var socket = server.accept()) {
                    play(new Peer(socket, 0), route, seats);
                }
                assertTrue(child.waitFor(60, TimeUnit.SECONDS), "Peer did not finish");
                assertEquals(0, child.exitValue(), "Peer failed");
            } finally {
                if (child.isAlive()) child.destroyForcibly().waitFor();
                try (var lines = Files.lines(log)) {
                    lines.filter(line -> child.exitValue() != 0 || line.startsWith("NET ") || line.startsWith("DIFF "))
                            .forEach(System.out::println);
                }
            }
        }
    }

    static Process start(Path log, OnlineAct.Route route, Class<?> main, List<String> options,
                         String... args) throws IOException {
        var command = new ArrayList<>(List.of(Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                "--enable-native-access=ALL-UNNAMED", "-Djava.io.tmpdir=" + log.getParent(),
                "-Dopenggf.headless.gl=surfaceless-egl", "-D" + route.media + "=" + System.getProperty(route.media)));
        command.addAll(options);
        command.addAll(List.of("-cp", System.getProperty("surefire.test.class.path", System.getProperty("java.class.path")),
                main.getName(), route.name()));
        command.addAll(List.of(args));
        return new ProcessBuilder(command).redirectErrorStream(true).redirectOutput(log.toFile()).start();
    }

    public static void main(String[] args) throws Exception {
        try (var socket = new Socket(LOCAL, Integer.parseInt(args[1]))) {
            play(new Peer(socket, 1), OnlineAct.Route.valueOf(args[0]), Integer.parseInt(args[2]));
        }
    }

    private static void play(Peer peer, OnlineAct.Route route, int seats) throws Exception {
        try (var act = new OnlineAct(route, route == OnlineAct.Route.GHZ ? 2 : seats)) {
            assertTrue(peer.equal(act.launch()), "Launch mismatch");
            peer.check(0, act.state());
            if (seats > 0) {
                OnlineLink.run(act, peer);
                return;
            }
            for (int tick = 1; tick <= 16_000; tick++) {
                int local = peer.slot == 0 ? act.nextPad() : act.roster != null ? OnlineLink.partner(tick - 1) : 0;
                int remote = peer.exchange(ByteBuffer.allocate(6).putInt(tick).putShort((short) local)).getShort(4);
                act.step(peer.slot == 0 ? new CoopInputFrame(local, remote, 0, 0) : new CoopInputFrame(remote, local, 0, 0));
                var state = act.state();
                peer.check(tick, state);
                if (act.finished()) {
                    System.out.println("ACT " + act.here() + " SHA256=" + HexFormat.of().formatHex(state));
                    return;
                }
                assertFalse(act.game.player().getDead(), act::here);
            }
            fail("No finish " + act.here());
        }
    }

    static final class Peer {
        final int slot;
        private final DataInputStream in;
        private final DataOutputStream out;

        Peer(Socket socket, int slot) throws IOException {
            this.slot = slot;
            socket.setSoTimeout(TIMEOUT_MS);
            socket.setTcpNoDelay(true);
            in = new DataInputStream(socket.getInputStream());
            out = new DataOutputStream(socket.getOutputStream());
        }

        ByteBuffer exchange(ByteBuffer packet) throws IOException {
            out.write(packet.array());
            int tick = packet.getInt(0);
            in.readFully(packet.array());
            assertEquals(tick, packet.getInt(0), "Input exchange out of order");
            return packet.rewind();
        }

        boolean equal(byte[] state) throws IOException {
            out.write(state);
            byte[] other = new byte[state.length];
            in.readFully(other);
            return Arrays.equals(state, other);
        }

        void check(int tick, byte[] state) throws IOException {
            if (!equal(state)) fail("First state difference at tick " + tick + " local=" + HexFormat.of().formatHex(state));
        }
    }
}
