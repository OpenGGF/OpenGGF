package openggf.timeattack.mp;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

/** The portable java.base transport against an in-process literal-loopback server only. */
class TestRecordingUploaderTransport {
    private HttpServer server;
    private final CountDownLatch releaseStalled = new CountDownLatch(1);

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.setExecutor(java.util.concurrent.Executors.newCachedThreadPool(r -> {
            Thread thread = new Thread(r, "test-upload-server");
            thread.setDaemon(true);
            return thread;
        }));
        server.start();
    }

    @AfterEach
    void stopServer() {
        releaseStalled.countDown();
        server.stop(0);
    }

    private URI endpoint(String path) {
        return URI.create("http://127.0.0.1:" + server.getAddress().getPort() + path);
    }

    private static RecordingUploader.UploadRequest request(URI uri, Duration timeout) {
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("Authorization", "Bearer tok123");
        headers.put("Content-Type", "application/octet-stream");
        return new RecordingUploader.UploadRequest(uri, headers, timeout);
    }

    @Test
    void putsTheExactBodyWithBearerTokenAndFixedLength() throws Exception {
        AtomicReference<String> method = new AtomicReference<>(), auth = new AtomicReference<>(),
                type = new AtomicReference<>(), length = new AtomicReference<>();
        AtomicReference<byte[]> received = new AtomicReference<>();
        server.createContext("/recordings/a", exchange -> {
            method.set(exchange.getRequestMethod());
            auth.set(exchange.getRequestHeaders().getFirst("Authorization"));
            type.set(exchange.getRequestHeaders().getFirst("Content-Type"));
            length.set(exchange.getRequestHeaders().getFirst("Content-Length"));
            received.set(exchange.getRequestBody().readAllBytes());
            exchange.sendResponseHeaders(204, -1);
            exchange.close();
        });
        var transport = new RecordingUploader.UrlConnectionTransport(null, Duration.ofSeconds(5));
        try {
            assertEquals(204, transport.send(request(endpoint("/recordings/a"), Duration.ofSeconds(5)),
                    new byte[]{1, 2, 3}));
        } finally { transport.abort(); }
        assertEquals("PUT", method.get());
        assertEquals("Bearer tok123", auth.get());
        assertEquals("application/octet-stream", type.get());
        assertEquals("3", length.get());
        assertArrayEquals(new byte[]{1, 2, 3}, received.get());
    }

    @Test
    void redirectsAreNeverFollowed() throws Exception {
        var followed = new AtomicInteger();
        server.createContext("/recordings/moved", exchange -> {
            exchange.getRequestBody().readAllBytes();
            exchange.getResponseHeaders().add("Location", endpoint("/recordings/target").toString());
            exchange.sendResponseHeaders(307, -1);
            exchange.close();
        });
        server.createContext("/recordings/target", exchange -> {
            followed.incrementAndGet();
            exchange.sendResponseHeaders(204, -1);
            exchange.close();
        });
        var transport = new RecordingUploader.UrlConnectionTransport(null, Duration.ofSeconds(5));
        try {
            assertEquals(307, transport.send(request(endpoint("/recordings/moved"), Duration.ofSeconds(5)),
                    new byte[]{1}));
        } finally { transport.abort(); }
        assertEquals(0, followed.get(), "a redirect must surface as a failed status, never a second PUT");
    }

    @Test
    void wholeRequestDeadlineFailsAServerThatTricklesBelowTheReadTimeout() throws Exception {
        // Each byte arrives well inside the per-read timeout, so only the whole-request deadline can end this.
        try (var listener = new java.net.ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            Thread trickler = new Thread(() -> {
                try (var socket = listener.accept(); var out = socket.getOutputStream()) {
                    out.write("HTTP/1.1 204 No Content\r\n".getBytes(java.nio.charset.StandardCharsets.US_ASCII));
                    for (int i = 0; i < 200 && !releaseStalled.await(50, TimeUnit.MILLISECONDS); i++) {
                        out.write("X-Slow: 1\r\n".getBytes(java.nio.charset.StandardCharsets.US_ASCII));
                        out.flush();
                    }
                } catch (Exception ignored) { }
            });
            trickler.setDaemon(true);
            trickler.start();
            URI uri = URI.create("http://127.0.0.1:" + listener.getLocalPort() + "/recordings/slow");
            var transport = new RecordingUploader.UrlConnectionTransport(null, Duration.ofSeconds(5));
            long start = System.nanoTime();
            try {
                assertThrows(java.net.SocketTimeoutException.class, () -> transport.send(
                        new RecordingUploader.UploadRequest(uri, Map.of("Authorization", "Bearer t"),
                                Duration.ofMillis(800)), new byte[]{1}));
            } finally { transport.abort(); }
            assertTrue(System.nanoTime() - start < TimeUnit.SECONDS.toNanos(4));
        }
    }

    @Test
    void abortDisconnectsInFlightWorkAndRefusesLaterSends() throws Exception {
        CountDownLatch arrived = new CountDownLatch(1);
        server.createContext("/recordings/hold", exchange -> {
            exchange.getRequestBody().readAllBytes();
            arrived.countDown();
            try { releaseStalled.await(30, TimeUnit.SECONDS); } catch (InterruptedException ignored) { }
            exchange.close();
        });
        var transport = new RecordingUploader.UrlConnectionTransport(null, Duration.ofSeconds(5));
        AtomicReference<Throwable> failure = new AtomicReference<>();
        Thread worker = new Thread(() -> {
            try {
                transport.send(request(endpoint("/recordings/hold"), Duration.ofSeconds(20)), new byte[]{1});
            } catch (Throwable t) { failure.set(t); }
        });
        worker.start();
        assertTrue(arrived.await(5, TimeUnit.SECONDS));
        long start = System.nanoTime();
        transport.abort();
        worker.join(5_000);
        assertFalse(worker.isAlive(), "abort must unblock the in-flight request");
        assertTrue(System.nanoTime() - start < TimeUnit.SECONDS.toNanos(5));
        assertInstanceOf(IOException.class, failure.get());
        assertThrows(IOException.class, () -> transport.send(
                request(endpoint("/recordings/hold"), Duration.ofSeconds(1)), new byte[]{1}));
    }

    @Test
    void uploaderReportsSuccessOnlyFor2xxOverTheRealTransport() throws Exception {
        var puts = new AtomicInteger();
        server.createContext("/recordings/", exchange -> {
            exchange.getRequestBody().readAllBytes();
            puts.incrementAndGet();
            exchange.sendResponseHeaders(exchange.getRequestURI().getPath().endsWith("ok") ? 204 : 302, -1);
            exchange.close();
        });
        try (var uploader = new RecordingUploader("tok", true)) {
            CountDownLatch ok = new CountDownLatch(1);
            AtomicReference<Boolean> result = new AtomicReference<>();
            assertEquals(RecordingUploader.Admission.ACCEPTED, uploader.upload(
                    endpoint("/recordings/ok").toString(), new byte[]{1}, success -> { result.set(success); ok.countDown(); }));
            assertTrue(ok.await(10, TimeUnit.SECONDS));
            assertEquals(Boolean.TRUE, result.get());
        }
        assertEquals(1, puts.get());
    }

    @Test
    void headerInjectionIsRejectedBeforeAnyConnection() {
        assertThrows(IllegalArgumentException.class, () -> new RecordingUploader.UploadRequest(
                endpoint("/recordings/a"), Map.of("Authorization", "Bearer a\r\nX: y"), Duration.ofSeconds(1)));
        assertThrows(IllegalArgumentException.class, () -> new RecordingUploader.UploadRequest(
                endpoint("/recordings/a"), Map.of("Bad Name", "v"), Duration.ofSeconds(1)));
    }
}
