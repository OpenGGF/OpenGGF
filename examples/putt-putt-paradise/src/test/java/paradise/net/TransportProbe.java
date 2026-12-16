package paradise.net;

import java.io.*;
import java.net.*;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BooleanSupplier;
import static paradise.net.GolfPacket.*;
import static paradise.net.ProtocolProbe.*;

/** Real localhost sockets and deterministic bounded-queue probes. */
public final class TransportProbe {
    public static void inboundViewsAreByteBoundedAndCoalesced() throws Exception {
        try (var listener = GolfListener.listen(0); var raw = new Socket("127.0.0.1", listener.boundPort())) {
            var accepted = new ArrayList<GolfConnection>();
            await(() -> { accepted.addAll(listener.drain()); return !accepted.isEmpty(); }, 3000, "accept flood");
            var peer = accepted.getFirst();
            for (int i = 0; i < 8; i++) GolfCodec.write(raw.getOutputStream(),
                    new ViewFrame(id(0, 0), i, i, new byte[GolfCodec.MAX_VIEW_BYTES]));
            GolfCodec.write(raw.getOutputStream(), new Resume(MATCH, 123));
            var queueField = GolfConnection.class.getDeclaredField("incoming"); queueField.setAccessible(true);
            @SuppressWarnings("unchecked") var queue = (ArrayDeque<GolfConnection.Received>)queueField.get(peer);
            await(() -> { synchronized (queue) { return queue.stream().anyMatch(r -> r.packet() instanceof Resume); } },
                    3000, "inbound flood decoded through ordered sentinel");
            check(peer.stats().incomingBytes() <= GolfCodec.MAX_FRAME_BYTES + 128, "only one max-size scene retained");
            // The ordered sentinel proves the reader consumed all preceding scenes.
            var received = new ArrayList<GolfConnection.Event>();
            await(() -> { received.addAll(peer.drain()); return received.stream().anyMatch(e ->
                    e instanceof GolfConnection.Received r && r.packet() instanceof Resume); }, 3000, "sentinel");
            var views = received.stream().filter(e -> e instanceof GolfConnection.Received r
                    && r.packet() instanceof ViewFrame).toList();
            check(views.size() == 1, "pending views must coalesce before presentation drain");
            check(((ViewFrame)((GolfConnection.Received)views.getFirst()).packet()).revision() == 7, "newest view survives");
            check(peer.stats().incomingBytes() == 0, "drain releases byte charge");
        }
    }

    public static void inboundBytesBoundViewsSeparatedByOrderedPackets() throws Exception {
        try (var listener = GolfListener.listen(0); var raw = new Socket("127.0.0.1", listener.boundPort())) {
            var accepted = new ArrayList<GolfConnection>();
            await(() -> { accepted.addAll(listener.drain()); return !accepted.isEmpty(); }, 3000, "accept ordered flood");
            var peer = accepted.getFirst();
            var field = GolfConnection.class.getDeclaredField("outbound"); field.setAccessible(true);
            synchronized (field.get(peer)) {
                for (int i = 0; i < 3; i++) {
                    GolfCodec.write(raw.getOutputStream(), new ViewFrame(id(0, 0), i, i, new byte[GolfCodec.MAX_VIEW_BYTES]));
                    GolfCodec.write(raw.getOutputStream(), new Resume(MATCH, i));
                }
                await(peer::isClosed, 3000, "byte overflow closes before hundreds of MiB can accumulate");
                check(peer.stats().incomingBytes() <= GolfConnection.MAX_INCOMING_BYTES, "retained bytes capped");
                var received = peer.drain();
                check(received.stream().filter(e -> e instanceof GolfConnection.Received r && r.packet() instanceof ViewFrame).count() == 2,
                        "ordered barriers preserve both admitted views");
                check(received.stream().filter(e -> e instanceof GolfConnection.Received r && r.packet() instanceof Resume).count() == 2,
                        "ordered commands cannot coalesce");
                check(peer.stats().incomingBytes() == 0, "poll releases all charges");
            }
            disconnectEvents(peer, "incoming queue overflow");
            check(peer.stats().incomingBytes() == 0, "disconnect releases all charges");
        }
    }

    public static void lanInviteRejectsWrongAndReplayedProofBeforePublishingPeer() throws Exception {
        try (var listener = GolfListener.listenLan(0)) {
            check(listener.inviteCode().matches("[0-9a-f]{32}"), "128-bit session invite surfaced");
            byte[] oldNonce, captured;
            try (var raw = new Socket("127.0.0.1", listener.boundPort())) {
                raw.setSoTimeout(3000); var in = new DataInputStream(raw.getInputStream());
                check(in.readInt() == 0x50474931 && in.readUnsignedByte() == GolfCodec.SCHEMA, "bounded challenge domain/version");
                oldNonce = in.readNBytes(32);
                var mac = javax.crypto.Mac.getInstance("HmacSHA256");
                mac.init(new javax.crypto.spec.SecretKeySpec(java.util.HexFormat.of().parseHex(listener.inviteCode()), "HmacSHA256"));
                mac.update("OpenGGF/Putt/guest/admission/v1".getBytes(java.nio.charset.StandardCharsets.US_ASCII));
                mac.update((byte)GolfCodec.SCHEMA); captured = mac.doFinal(oldNonce);
                check(listener.drain().isEmpty(), "a challenge cannot claim the room seat");
                raw.getOutputStream().write(new byte[32]);
                check(in.read() == -1, "wrong proof closes without publishing a peer");
            }
            try (var replay = new Socket("127.0.0.1", listener.boundPort())) {
                replay.setSoTimeout(3000); var in = new DataInputStream(replay.getInputStream());
                in.readInt(); in.readByte(); byte[] fresh = in.readNBytes(32);
                check(!Arrays.equals(oldNonce, fresh), "each socket gets a fresh nonce");
                replay.getOutputStream().write(captured);
                check(in.read() == -1 && listener.drain().isEmpty(), "captured proof cannot authenticate another socket");
            }
            try (var guest = GolfConnection.connect("127.0.0.1#" + listener.inviteCode(), listener.boundPort())) {
                var accepted = new ArrayList<GolfConnection>();
                await(() -> { accepted.addAll(listener.drain()); return !accepted.isEmpty(); }, 3000, "invited guest obtains first seat");
                guest.send(new Resume(MATCH, 9));
                check(events(accepted.getFirst(), 1).getFirst() instanceof GolfConnection.Received r
                        && r.packet() instanceof Resume, "authenticated guest exchanges ordinary protocol");
            }
        }
    }

    public static void idleInviteExpiresAndListenerCloseOwnsPendingSockets() throws Exception {
        var listener = GolfListener.listenLan(0);
        try (listener; var raw = new Socket("127.0.0.1", listener.boundPort())) {
            raw.setSoTimeout(3500); check(raw.getInputStream().readNBytes(37).length == 37, "fresh invite challenge");
            check(raw.getInputStream().read() == -1, "idle proof expires");
            check(listener.drain().isEmpty(), "expired challenge never becomes room candidate");
            try (var pending = new Socket("127.0.0.1", listener.boundPort());
                 var second = new Socket("127.0.0.1", listener.boundPort())) {
                pending.setSoTimeout(3000); check(pending.getInputStream().readNBytes(37).length == 37, "second challenge");
                second.setSoTimeout(3000); check(second.getInputStream().readNBytes(37).length == 37, "bounded second pending challenge");
                try (var excess = new Socket("127.0.0.1", listener.boundPort())) {
                    excess.setSoTimeout(3000); check(excess.getInputStream().read() == -1, "excess unauthenticated socket is refused");
                }
                listener.close();
                check(pending.getInputStream().read() == -1, "listener teardown closes authenticating sockets");
                check(second.getInputStream().read() == -1, "listener teardown closes every pending socket");
            }
            await(() -> listener.activeWorkers() == 0, 3000, "invite workers retire");
        }
    }

    public static void defaultListenerBindsLiteralLoopback() throws Exception {
        try (var listener = GolfListener.listen(0)) {
            var field = GolfListener.class.getDeclaredField("server"); field.setAccessible(true);
            check(((ServerSocket)field.get(listener)).getInetAddress().isLoopbackAddress(), "default host must bind loopback");
        }
    }
    static void await(BooleanSupplier condition, long millis, String message) throws Exception {
        long end = System.nanoTime() + Duration.ofMillis(millis).toNanos();
        while (!condition.getAsBoolean() && System.nanoTime() < end) Thread.sleep(5);
        check(condition.getAsBoolean(), message);
    }
    static List<GolfConnection.Event> events(GolfConnection peer, int count) throws Exception {
        var all = new ArrayList<GolfConnection.Event>();
        await(() -> { all.addAll(peer.drain()); return all.size() >= count; }, 3000, "messages received");
        return all;
    }
    static List<GolfConnection.Event> disconnectEvents(GolfConnection peer, String reason) throws Exception {
        var all = disconnectEvents(peer);
        check(all.stream().anyMatch(e -> e instanceof GolfConnection.Disconnected d
                && d.reason().equals(reason)), "terminal disconnect reason: " + reason);
        return all;
    }
    static List<GolfConnection.Event> disconnectEvents(GolfConnection peer) throws Exception {
        var all = new ArrayList<GolfConnection.Event>();
        // closed is published before the terminal event: its atomic read cannot
        // establish happens-before for the later write under the incoming lock.
        await(() -> {
            all.addAll(peer.drain());
            return all.stream().anyMatch(e -> e instanceof GolfConnection.Disconnected);
        }, 3000, "terminal disconnect event received");
        check(all.stream().filter(e -> e instanceof GolfConnection.Disconnected).count() == 1,
                "exactly one terminal disconnect event");
        return all;
    }

    public static void incomingOverflowPublishesEventAfterClosed() throws Exception {
        var connections = new ArrayList<GolfConnection>();
        GolfListener listener;
        try (var host = GolfListener.listen(0); var raw = new Socket("localhost", host.boundPort())) {
            listener = host;
            await(() -> { connections.addAll(host.drain()); return !connections.isEmpty(); },
                    3000, "controlled overflow accept");
            try (var peer = connections.getFirst()) {
                var field = GolfConnection.class.getDeclaredField("outbound");
                field.setAccessible(true);
                // Freeze disconnect between its closed publication and terminal
                // event publication without changing production synchronization.
                // Release this monitor before try-with-resources can close peer:
                // disconnect owns the peer monitor while waiting for outbound.
                synchronized (field.get(peer)) {
                    for (int i = 0; i < 257; i++) GolfCodec.write(raw.getOutputStream(), new Resume(MATCH, i));
                    await(peer::isClosed, 3000, "controlled overflow closes");
                    var beforePublication = peer.drain();
                    check(beforePublication.size() == GolfConnection.MAX_INCOMING_COMMANDS,
                            "overflow retains exactly the bounded commands before terminal publication");
                    check(beforePublication.stream().noneMatch(e -> e instanceof GolfConnection.Disconnected),
                            "closed alone does not publish the terminal event");
                }
                disconnectEvents(peer, "incoming queue overflow");
                check(peer.stats().incomingCommands() == 0, "overflow clears incoming queue");
                await(() -> peer.activeWorkers() == 0, 3000, "controlled overflow workers retire");
                check(peer.drain().isEmpty(), "terminal event is delivered only once");
            }
        }
        await(() -> listener.activeWorkers() == 0
                && connections.stream().allMatch(c -> c.activeWorkers() == 0),
                3000, "controlled overflow listener and workers retire");
    }

    public static void undrainedAcceptedWorkersRemainOwned() throws Exception {
        int port;
        try (var listener = GolfListener.listen(0); var raw = new Socket("localhost", listener.boundPort())) {
            port = listener.boundPort();
            // No drain: all three accepted-socket workers still belong to the listener.
            await(() -> listener.activeWorkers() == 4, 3000, "undrained socket workers must be visible alongside accept worker");
            long started = System.nanoTime(); listener.finish(new Leave(MATCH, 0, "host left"));
            check(System.nanoTime() - started < Duration.ofSeconds(1).toNanos(), "early listener finish remains nonblocking");
            raw.setSoTimeout(3000);
            check(GolfCodec.read(raw.getInputStream()) instanceof Leave, "undrained peer receives terminal host leave");
            await(() -> listener.activeWorkers() == 0, 3000, "undrained socket workers retire before zero is reported");
        }
        try (var reused = GolfListener.listen(port)) { check(reused.boundPort() == port, "early exit releases listening port"); }
    }
    public static void terminalFlushRetainsWorkers() throws Exception {
        try (var listener = GolfListener.listen(0); var raw = new Socket()) {
            raw.setReceiveBufferSize(1024); raw.connect(new InetSocketAddress("localhost", listener.boundPort()));
            var accepted = new ArrayList<GolfConnection>();
            await(() -> { accepted.addAll(listener.drain()); return !accepted.isEmpty(); }, 3000, "terminal flush accepts slow reader");
            var connection = accepted.getFirst();
            try {
                connection.send(new ViewFrame(id(0, 0), 0, 0, new byte[GolfCodec.MAX_VIEW_BYTES]));
                await(() -> connection.stats().inFlightFrames() == 1, 3000, "terminal flush starts blocked full scene write");
                long started = System.nanoTime(); listener.finish(new Leave(MATCH, 0, "host left"));
                check(System.nanoTime() - started < Duration.ofSeconds(1).toNanos(), "slow terminal flush cannot block caller");
                await(() -> listener.activeWorkers() >= connection.activeWorkers() && connection.activeWorkers() >= 2,
                        1000, "listener retains every finishing socket worker");
                await(() -> listener.activeWorkers() == 0 && connection.activeWorkers() == 0, 8000, "terminal writer deadline retires tracked workers");
                check(connection.isClosed(), "deadline closes owned socket");
            } finally { connection.close(); }
        }
    }
    public static void creatorLoaderCanCloseImmediately() throws Exception {
        runInCreatorLoader("creatorLoaderCanCloseImmediately");
    }

    public static void bufferedPacketsRemainReadableAfterLoaderClose() throws Exception {
        runInCreatorLoader("bufferedPacketsRemainReadableAfterLoaderClose");
    }

    private static void runInCreatorLoader(String method) throws Exception {
        // Portable Jupiter runs on the application loader. Give each close
        // probe fresh test and production classes, sharing only the JDK.
        URL[] paths = {TransportProbe.class.getProtectionDomain().getCodeSource().getLocation(),
                GolfListener.class.getProtectionDomain().getCodeSource().getLocation()};
        try (var loader = new URLClassLoader(paths, ClassLoader.getPlatformClassLoader())) {
            var probe = loader.loadClass(TransportProbe.class.getName());
            probe.getMethod(method, URLClassLoader.class).invoke(null, loader);
        }
    }

    public static void creatorLoaderCanCloseImmediately(URLClassLoader loader) throws Exception {
        var failures = new CopyOnWriteArrayList<Throwable>();
        Thread.UncaughtExceptionHandler previous = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((worker, failure) -> {
            if (worker.getName().startsWith("paradise-tcp-")) failures.add(failure);
            else if (previous != null) previous.uncaughtException(worker, failure);
        });
        try (var listener = GolfListener.listen(0); var raw = new Socket()) {
            raw.setReceiveBufferSize(1024); raw.connect(new InetSocketAddress("localhost", listener.boundPort()));
            var accepted = new ArrayList<GolfConnection>();
            await(() -> { accepted.addAll(listener.drain()); return !accepted.isEmpty(); }, 3000, "loader close accepts slow reader");
            var connection = accepted.getFirst();
            byte[] lateIncoming = GolfCodec.encode(new Resume(MATCH, 1));
            try {
                connection.send(new ViewFrame(id(0, 0), 0, 0, new byte[GolfCodec.MAX_VIEW_BYTES]));
                await(() -> connection.stats().inFlightFrames() == 1, 3000, "loader close begins blocked write");
                listener.finish(new Leave(MATCH, 0, "host left"));
                loader.close();
                raw.getOutputStream().write(lateIncoming); // First Received helper is needed after the loader has closed.
                await(() -> !failures.isEmpty() || connection.isClosed() && connection.activeWorkers() == 0,
                        8000, "closed creator loader permits worker retirement");
                check(failures.isEmpty(), "creator loader close caused worker failure: " + failures);
                check(listener.activeWorkers() == 0, "closed loader leaves no listener workers");
            } finally { raw.close(); connection.close(); }
        } finally { Thread.setDefaultUncaughtExceptionHandler(previous); }
    }
    public static void bufferedPacketsRemainReadableAfterLoaderClose(URLClassLoader loader) throws Exception {
        // Deliberately use raw wire bytes: neither creator packet constructors nor Codec's
        // pattern-switch encoder may warm record/enum classes before this fresh loader closes.
        byte[] buffered = rawPackets();
        try (var listener = GolfListener.listen(0); var raw = new Socket("localhost", listener.boundPort())) {
            await(() -> listener.activeWorkers() == 4, 3000, "fresh loader launches socket workers");
            listener.close();
            loader.close();
            var input = new ByteArrayInputStream(buffered);
            for (int type = 1; type <= 15; type++) check(GolfCodec.read(input) != null, "buffered packet remains decodable: " + type);
            check(GolfCodec.read(input) == null, "buffered packet boundary EOF after loader close");
            try {
                GolfCodec.read(new ByteArrayInputStream(new byte[]{0, 0, 0, 2, 99, 1}));
                throw new AssertionError("invalid schema accepted after loader close");
            } catch (IOException expected) { }
            await(() -> listener.activeWorkers() == 0, 3000, "fresh loader close releases socket workers");
        }
    }
    private static byte[] rawPackets() throws IOException {
        var frames = new ByteArrayOutputStream(); var framed = new DataOutputStream(frames);
        for (int type = 1; type <= 15; type++) {
            var payload = new ByteArrayOutputStream(); var out = new DataOutputStream(payload);
            out.writeByte(GolfCodec.SCHEMA); out.writeByte(type);
            switch (type) {
                case 1 -> { rawFingerprints(out); rawText(out, "tails"); }
                case 2 -> { rawUuid(out); out.writeByte(1); rawUuid(out); rawFingerprints(out); rawText(out, "sonic"); }
                case 3 -> { rawId(out); out.writeInt(100); out.writeInt(200); out.writeByte(224); out.writeByte(5); rawScore(out); rawScore(out); out.writeByte(1); }
                case 4 -> { rawId(out); out.writeByte(1); out.writeByte(25); out.writeShort(500); out.writeShort(-100); }
                case 5 -> { rawId(out); out.writeLong(10); out.writeShort(500); }
                case 6 -> { rawId(out); out.writeLong(1); out.writeLong(10); out.writeInt(0); }
                case 7 -> { rawId(out); out.writeByte(0); out.writeInt(100); out.writeInt(200); rawScore(out); rawScore(out); out.writeByte(0); }
                case 8 -> { rawUuid(out); rawText(out, "paused"); }
                case 9 -> { rawUuid(out); out.writeLong(10); }
                case 10 -> { rawUuid(out); out.writeByte(0); rawText(out, "left"); }
                case 11 -> { rawUuid(out); out.writeByte(1); rawUuid(out); out.writeLong(0); out.writeLong(0); }
                case 12 -> { rawId(out); out.writeLong(1); out.writeLong(0); rawText(out, "charge"); }
                case 13 -> { rawId(out); rawText(out, "wrong turn"); }
                case 14 -> { rawId(out); out.writeByte(0); }
                case 15 -> { rawId(out); out.writeByte(3); out.writeByte(3); out.writeByte(1); out.writeByte(12); }
            }
            framed.writeInt(payload.size()); payload.writeTo(framed);
        }
        return frames.toByteArray();
    }
    private static void rawUuid(DataOutputStream out) throws IOException { out.writeLong(1); out.writeLong(2); }
    private static void rawId(DataOutputStream out) throws IOException { rawUuid(out); out.writeByte(1); out.writeLong(1); out.writeLong(1); out.writeByte(1); }
    private static void rawScore(DataOutputStream out) throws IOException { out.writeInt(0); out.writeInt(0); out.writeByte(0); }
    private static void rawText(DataOutputStream out, String text) throws IOException {
        byte[] bytes = text.getBytes(java.nio.charset.StandardCharsets.US_ASCII); out.writeByte(bytes.length); out.write(bytes);
    }
    private static void rawFingerprints(DataOutputStream out) throws IOException {
        out.writeByte(GolfCodec.SCHEMA);
        for (String text : new String[]{"0.7.0", "engine", "mod", "rules", "8BCA5DCEF1AF3E00098666FD892DC1C2A76333F9", "competition"}) rawText(out, text);
        out.writeShort(320); out.writeShort(224);
    }
    public static void run() throws Exception {
        var connections = new ArrayList<GolfConnection>();
        var listeners = new ArrayList<GolfListener>();
        int port;
        try (var host = GolfListener.listen(0)) {
            listeners.add(host);
            port = host.boundPort();
            try { GolfListener.listen(port); throw new AssertionError("open listener port was reusable"); }
            catch (BindException expected) { }
            try (var client = GolfConnection.connect("localhost", port)) {
                connections.add(client);
                var accepted = new ArrayList<GolfConnection>();
                await(() -> { accepted.addAll(host.drain()); return !accepted.isEmpty(); }, 3000, "host accept");
                try (var server = accepted.getFirst()) {
                    connections.add(server);
                    var a = new Pause(MATCH, "one"); var b = new Resume(MATCH, 2);
                    check(client.send(a) && client.send(b), "nonblocking send accepted");
                    var incoming = events(server, 2);
                    check(incoming.get(0) instanceof GolfConnection.Received r && r.packet().equals(a), "ordered first command");
                    check(incoming.get(1) instanceof GolfConnection.Received r && r.packet().equals(b), "ordered second command");
                    check(server.send(new SoundCue(id(0, 0), 1, 0, "charge")), "reliable sound publish");
                    byte[] scene = new byte[100_000];
                    for (int i = 1; i <= 300; i++) check(server.send(new ViewFrame(id(0, 0), i, i, scene)), "frame publish");
                    var received = new ArrayList<GolfConnection.Event>();
                    await(() -> {
                        received.addAll(client.drain());
                        return received.stream().anyMatch(e -> e instanceof GolfConnection.Received r
                                && r.packet() instanceof ViewFrame f && f.revision() == 300);
                    }, 5000, "newest coalesced scene arrives");
                    check(received.stream().anyMatch(e -> e instanceof GolfConnection.Received r && r.packet() instanceof SoundCue),
                            "coalescing cannot discard sound cues");
                    check(server.stats().coalescedFrames() > 0, "real writer coalesced pending frames");
                }
            }
        }
        await(() -> connections.stream().allMatch(c -> c.activeWorkers() == 0)
                && listeners.stream().allMatch(l -> l.activeWorkers() == 0), 3000, "initial workers exited before port rebind");
        // Rebind using the same SO_REUSEADDR policy: accepted sockets can remain in TCP TIME_WAIT.
        try (var reuse = GolfListener.listen(port)) { listeners.add(reuse); check(reuse.boundPort() == port, "port released"); }

        var queue = new OutboundPackets();
        for (int i = 0; i < 64; i++) check(queue.offer(new Resume(MATCH, i)), "reliable message within count bound");
        check(!queue.offer(new Resume(MATCH, 64)), "reliable count overflow");
        check(queue.stats().reliableMessages() == 64, "reliable bound exact");
        queue.clear();
        for (int i = 0; i < 1000; i++) check(queue.offer(new ViewFrame(id(0, 0), i, i, new byte[0])), "coalesced queue bounded");
        check(queue.stats().pendingFrames() == 1 && queue.stats().coalescedFrames() == 999, "one pending full frame");
        check(((ViewFrame)GolfCodec.read(new ByteArrayInputStream(queue.take()))).revision() == 999, "pending frame is newest");
        queue.close();

        // A reconnect retries the same accepted request over a new socket, without a second acceptance.
        try (var host = GolfListener.listen(0)) {
            listeners.add(host);
            var receipts = new ShotReceipts(); var shot = request(id(0, 1)); receipts.openTurn(shot.id());
            var sessions = new ReconnectSessions(); UUID token = sessions.register(MATCH, 1);
            int acceptances = 0;
            GolfPacket.ShotAccepted originalAck;
            GolfConnection firstServer;
            try (var firstClient = GolfConnection.connect("localhost", host.boundPort())) {
                connections.add(firstClient);
                var accepted = new ArrayList<GolfConnection>();
                await(() -> { accepted.addAll(host.drain()); return !accepted.isEmpty(); }, 3000, "first room socket");
                firstServer = accepted.getFirst(); connections.add(firstServer);
                firstClient.send(shot);
                var command = (ShotRequest)((GolfConnection.Received)events(firstServer, 1).getFirst()).packet();
                var result = receipts.accept(command, 1, 50);
                if (result.newlyAccepted()) acceptances++;
                originalAck = result.receipt().accepted(); firstServer.send(originalAck);
                check(((GolfConnection.Received)events(firstClient, 1).getFirst()).packet().equals(originalAck), "first acknowledgment delivered");
            }
            await(firstServer::isClosed, 3000, "disconnect holds room after acceptance");
            disconnectEvents(firstServer); // Preserve acceptance of any remote-disconnect reason.
            sessions.disconnected(1, 100);
            try (var nextClient = GolfConnection.connect("localhost", host.boundPort())) {
                connections.add(nextClient);
                var accepted = new ArrayList<GolfConnection>();
                await(() -> { accepted.addAll(host.drain()); return !accepted.isEmpty(); }, 3000, "reconnected room socket");
                try (var nextServer = accepted.getFirst()) {
                    connections.add(nextServer);
                    nextClient.send(new Reconnect(MATCH, 1, token, 0, 0)); nextClient.send(shot);
                    var commands = events(nextServer, 2);
                    check(sessions.reconnect((Reconnect)((GolfConnection.Received)commands.get(0)).packet(), 129), "room token accepted");
                    var result = receipts.accept((ShotRequest)((GolfConnection.Received)commands.get(1)).packet(), 1, 51);
                    if (result.newlyAccepted()) acceptances++;
                    check(result.status() == ShotReceipts.Status.DUPLICATE, "retried command uses cached receipt");
                    check(result.receipt().accepted().equals(originalAck), "original acceptance tick retained");
                    nextServer.send(result.receipt().accepted());
                    check(((GolfConnection.Received)events(nextClient, 1).getFirst()).packet().equals(originalAck), "cached receipt delivered on new socket");
                }
            }
            check(acceptances == 1, "one accepted shot across reconnect");
        }

        try (var host = GolfListener.listen(0); var raw = new Socket()) {
            listeners.add(host); raw.setReceiveBufferSize(1024);
            raw.connect(new InetSocketAddress("localhost", host.boundPort()));
            var accepted = new ArrayList<GolfConnection>();
            await(() -> { accepted.addAll(host.drain()); return !accepted.isEmpty(); }, 3000, "outbound overflow accept");
            try (var peer = accepted.getFirst()) {
                connections.add(peer);
                for (int i = 0; i < 1_000_000 && peer.send(new Resume(MATCH, i)); i++) { }
                check(peer.isClosed(), "reliable overflow closes without waiting for slow reader");
                check(peer.drain().stream().anyMatch(e -> e instanceof GolfConnection.Disconnected d
                        && d.reason().equals("outbound queue overflow")), "reliable overflow reported for room HOLD");
                check(peer.stats().reliableMessages() == 0 && peer.stats().pendingFrames() == 0, "fault discards queued payloads");
            }
        }

        try (var host = GolfListener.listen(0); var raw = new Socket("localhost", host.boundPort())) {
            listeners.add(host);
            var accepted = new ArrayList<GolfConnection>();
            await(() -> { accepted.addAll(host.drain()); return !accepted.isEmpty(); }, 3000, "overflow accept");
            try (var peer = accepted.getFirst()) {
                connections.add(peer);
                for (int i = 0; i < 257; i++) GolfCodec.write(raw.getOutputStream(), new Resume(MATCH, i));
                await(peer::isClosed, 3000, "incoming overflow disconnects");
                disconnectEvents(peer, "incoming queue overflow");
                check(peer.stats().incomingCommands() == 0, "overflow clears incoming queue");
                check(peer.drain().isEmpty(), "overflow hold event delivered only once");
            }
        }
        // The remote endpoint never reads; a blocked write must close within its own deadline.
        try (var host = GolfListener.listen(0); var raw = new Socket()) {
            listeners.add(host);
            raw.setReceiveBufferSize(1024); raw.connect(new InetSocketAddress("localhost", host.boundPort()));
            var accepted = new ArrayList<GolfConnection>();
            await(() -> { accepted.addAll(host.drain()); return !accepted.isEmpty(); }, 3000, "slow-reader accept");
            try (var peer = accepted.getFirst()) {
                connections.add(peer);
                byte[] large = new byte[GolfCodec.MAX_VIEW_BYTES];
                long end = System.nanoTime() + Duration.ofSeconds(8).toNanos();
                for (long revision = 0; !peer.isClosed() && System.nanoTime() < end; revision++) {
                    peer.send(new ViewFrame(id(0, 0), revision, revision, large));
                    check(peer.stats().pendingFrames() <= 1, "slow reader pending bound");
                    check(peer.stats().reliableBytes() <= 4 * 1024 * 1024, "slow reader byte bound");
                    Thread.sleep(10);
                }
                check(peer.isClosed(), "slow-reader write deadline reached");
                disconnectEvents(peer, "write deadline exceeded");
            }
        }
        await(() -> connections.stream().allMatch(c -> c.activeWorkers() == 0)
                && listeners.stream().allMatch(l -> l.activeWorkers() == 0), 3000, "owned virtual socket workers released");
    }
}
