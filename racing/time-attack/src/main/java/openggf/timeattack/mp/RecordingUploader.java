package openggf.timeattack.mp;

import openggf.timeattack.AttemptInputRecording;

import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocketFactory;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509TrustManager;
import java.io.IOException;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.net.URLConnection;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.security.cert.X509Certificate;
import java.time.Duration;
import java.util.Objects;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.function.Consumer;

/** Asynchronous out-of-band uploader for input-only attempt recordings. */
public final class RecordingUploader implements AutoCloseable {
    private final Logger LOGGER = Logger.getLogger(RecordingUploader.class.getName());
    private final Duration requestTimeout = Duration.ofSeconds(10);
    private static final long RETRY_DELAY_MILLIS = 2_000;
    static final int MAX_PENDING = 8;
    static final int MAX_PENDING_BYTES = MAX_PENDING * AttemptInputRecording.MAX_ENCODED_BYTES;
    private static final int MAX_COMPLETED = 16;

    /** Only ACCEPTED owns a completion callback; duplicates share existing transport work. */
    public enum Admission { ACCEPTED, DUPLICATE, FULL, TOO_LARGE, CONFLICT, CLOSED, INVALID_URL }

    private final String sessionToken;
    private final ThreadPoolExecutor executor;
    private final UploadTransport transport;
    private final boolean loopbackOnly;
    private final Map<String, Job> pending = new LinkedHashMap<>();
    private final Map<String, byte[]> completed = new LinkedHashMap<>();
    private int pendingBytes;
    private boolean closed;

    @FunctionalInterface
    interface UploadTransport {
        int send(UploadRequest request, byte[] body) throws Exception;

        /** Aborts in-flight work and refuses later sends; called once when the uploader closes. */
        default void abort() { }
    }

    /**
     * One authenticated PUT. Header values are validated here (no CR/LF or other control
     * characters), so a malformed token fails the send instead of reaching the wire.
     */
    record UploadRequest(URI uri, Map<String, String> headers, Duration timeout) {
        UploadRequest {
            Objects.requireNonNull(uri, "uri");
            Objects.requireNonNull(timeout, "timeout");
            headers = Collections.unmodifiableMap(new LinkedHashMap<>(headers));
            headers.forEach(UploadRequest::requireValidHeader);
        }

        String header(String name) { return headers.get(name); }

        private static void requireValidHeader(String name, String value) {
            if (name.isEmpty()) throw new IllegalArgumentException("empty header name");
            for (int i = 0; i < name.length(); i++) {
                char c = name.charAt(i);
                if (c <= 0x20 || c >= 0x7F || c == ':') throw new IllegalArgumentException("invalid header name");
            }
            for (int i = 0; i < value.length(); i++) {
                char c = value.charAt(i);
                if ((c < 0x20 && c != '\t') || c == 0x7F || c > 0xFF)
                    throw new IllegalArgumentException("invalid header value");
            }
        }
    }

    public RecordingUploader(String sessionToken, boolean trustInsecure) {
        this(sessionToken, httpTransport(trustInsecure), trustInsecure);
    }

    /**
     * Uses only java.base HttpURLConnection (present on desktop JDKs and Android alike). The
     * insecure context only replaces certificate-chain trust, and only for an uploader whose
     * admission is restricted to literal loopback; hostname verification stays the platform default.
     */
    private static UploadTransport httpTransport(boolean trustInsecure) {
        return new UrlConnectionTransport(trustInsecure ? insecureSslContext().getSocketFactory() : null,
                Duration.ofSeconds(10));
    }

    /**
     * Matches the former java.net.http client: PUT with a fixed Content-Length, redirects never
     * followed (3xx is a failed upload), connect timeout, a whole-request deadline that also bounds
     * the body write, response body discarded, and close aborting in-flight sends.
     */
    static final class UrlConnectionTransport implements UploadTransport {
        private final SSLSocketFactory socketFactory;
        private final Duration connectTimeout;
        private final ScheduledThreadPoolExecutor deadlines;
        private final Set<HttpURLConnection> active = Collections.newSetFromMap(new IdentityHashMap<>());
        private boolean aborted;

        UrlConnectionTransport(SSLSocketFactory socketFactory, Duration connectTimeout) {
            this.socketFactory = socketFactory;
            this.connectTimeout = Objects.requireNonNull(connectTimeout, "connectTimeout");
            deadlines = new ScheduledThreadPoolExecutor(1, runnable -> {
                Thread thread = new Thread(runnable, "recording-uploader-deadline");
                thread.setDaemon(true);
                return thread;
            });
            deadlines.setRemoveOnCancelPolicy(true);
        }

        @Override public int send(UploadRequest request, byte[] body) throws IOException {
            URLConnection opened = request.uri().toURL().openConnection();
            if (!(opened instanceof HttpURLConnection connection))
                throw new IOException("upload endpoint is not HTTP(S)");
            if (socketFactory != null && connection instanceof HttpsURLConnection https)
                https.setSSLSocketFactory(socketFactory);
            connection.setConnectTimeout(timeoutMillis(connectTimeout));
            connection.setReadTimeout(timeoutMillis(request.timeout()));
            connection.setInstanceFollowRedirects(false);
            connection.setUseCaches(false);
            connection.setDoOutput(true);
            connection.setRequestMethod("PUT");
            connection.setFixedLengthStreamingMode(body.length);
            request.headers().forEach(connection::setRequestProperty);

            AtomicBoolean expired = new AtomicBoolean();
            ScheduledFuture<?> deadline;
            synchronized (this) {
                if (aborted) throw new IOException("upload transport closed");
                active.add(connection);
                deadline = deadlines.schedule(() -> { expired.set(true); connection.disconnect(); },
                        request.timeout().toNanos(), TimeUnit.NANOSECONDS);
            }
            try {
                try (OutputStream out = connection.getOutputStream()) { out.write(body); }
                int status = connection.getResponseCode();
                if (expired.get()) throw new SocketTimeoutException("upload request timed out");
                return status;
            } catch (IOException failure) {
                if (expired.get()) throw new SocketTimeoutException("upload request timed out");
                throw failure;
            } finally {
                deadline.cancel(false);
                synchronized (this) { active.remove(connection); }
                connection.disconnect(); // discard the response body; never reuse a token-bearing socket.
            }
        }

        @Override public void abort() {
            ArrayList<HttpURLConnection> inFlight;
            synchronized (this) {
                if (aborted) return;
                aborted = true;
                inFlight = new ArrayList<>(active);
                deadlines.shutdownNow();
            }
            for (HttpURLConnection connection : inFlight) connection.disconnect();
        }

        private static int timeoutMillis(Duration timeout) {
            long millis = timeout.toMillis();
            if (millis <= 0 || millis > Integer.MAX_VALUE) throw new IllegalArgumentException("invalid timeout");
            return (int) millis;
        }
    }

    RecordingUploader(String sessionToken, UploadTransport transport) {
        this(sessionToken, transport, false);
    }

    /** A fake transport must explicitly select insecure admission when testing it. */
    RecordingUploader(String sessionToken, UploadTransport transport, boolean trustInsecure) {
        this.sessionToken = Objects.requireNonNull(sessionToken, "sessionToken");
        this.transport = Objects.requireNonNull(transport, "transport");
        this.loopbackOnly = trustInsecure;
        executor = new ThreadPoolExecutor(1, 1, 0, TimeUnit.MILLISECONDS,
                new ArrayBlockingQueue<>(MAX_PENDING), runnable -> {
                    Thread thread = new Thread(runnable, "recording-uploader");
                    thread.setDaemon(true);
                    return thread;
                });
    }

    /** Bounded admission precedes the body copy. Each instance retains its original session token. */
    public synchronized Admission upload(String uploadUrl, byte[] recording, Consumer<Boolean> onDone) {
        Objects.requireNonNull(recording, "recording");
        Objects.requireNonNull(onDone, "onDone");
        if (closed) return Admission.CLOSED;
        if (recording.length > AttemptInputRecording.MAX_ENCODED_BYTES) return Admission.TOO_LARGE;
        if (uploadUrl == null || uploadUrl.length() > 2048) return Admission.INVALID_URL;
        try {
            URI endpoint = NetworkEndpoints.upload(URI.create(uploadUrl));
            if (loopbackOnly && !NetworkEndpoints.literalLoopback(endpoint.getHost())) return Admission.INVALID_URL;
        }
        catch (IllegalArgumentException invalid) { return Admission.INVALID_URL; }
        Job existing = pending.get(uploadUrl);
        byte[] prior = existing == null ? completed.get(uploadUrl) : existing.digest;
        if (prior == null && (pending.size() >= MAX_PENDING || recording.length > MAX_PENDING_BYTES - pendingBytes)) {
            return Admission.FULL;
        }
        if (prior != null) return Arrays.equals(prior, digest(recording)) ? Admission.DUPLICATE : Admission.CONFLICT;
        byte[] body = recording.clone();
        Job job = new Job(uploadUrl, body, digest(body), onDone);
        pending.put(uploadUrl, job);
        pendingBytes += recording.length;
        executor.execute(job); // close and admission share this monitor: shutdown cannot race admission.
        return Admission.ACCEPTED;
    }

    private static byte[] digest(byte[] bytes) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(bytes);
        } catch (NoSuchAlgorithmException impossible) {
            throw new AssertionError(impossible);
        }
    }

    private synchronized boolean isClosed() {
        return closed;
    }

    synchronized int pendingCount() { return pending.size(); }
    synchronized int pendingBytes() { return pendingBytes; }

    private final class Job implements Runnable {
        private final String url;
        private final byte[] body;
        private final byte[] digest;
        private final Consumer<Boolean> callback;
        private final AtomicBoolean resolved = new AtomicBoolean();

        private Job(String url, byte[] body, byte[] digest, Consumer<Boolean> callback) {
            this.url = url;
            this.body = body;
            this.digest = digest;
            this.callback = callback;
        }

        @Override public void run() {
            boolean result = !isClosed() && send(url, body);
            if (!result && !isClosed() && !Thread.currentThread().isInterrupted()) {
                try {
                    Thread.sleep(RETRY_DELAY_MILLIS);
                    result = !isClosed() && send(url, body);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                }
            }
            finish(result);
        }

        private void finish(boolean success) {
            boolean result;
            synchronized (RecordingUploader.this) {
                if (!resolved.compareAndSet(false, true)) return;
                result = success && !closed;
                pending.remove(url);
                pendingBytes -= body.length;
                if (result) {
                    completed.put(url, digest);
                    if (completed.size() > MAX_COMPLETED) completed.remove(completed.keySet().iterator().next());
                }
            }
            try {
                callback.accept(result);
            } catch (RuntimeException failure) {
                LOGGER.log(Level.WARNING, "Recording completion callback failed", failure);
            }
        }
    }

    /**
     * Resolves a master-requested upload against the endpoint the master connection was actually
     * admitted on ({@code MasterClient.endpoint()}, including a port found through DNS), never the
     * settings text. Absolute URLs must share that origin; a portless HTTPS URL means port 443 and
     * is cross-origin for a master on any other port.
     */
    public static String resolveUploadUrl(String uploadUrlOrPath, URI admittedMaster) {
        URI masterOrigin = httpOrigin(admittedMaster);
        URI requested = URI.create(Objects.requireNonNull(uploadUrlOrPath,
                "uploadUrlOrPath"));
        if (requested.getRawUserInfo() != null || requested.getRawFragment() != null
                || (!requested.isAbsolute() && requested.getRawAuthority() != null))
            throw new IllegalArgumentException("invalid upload authority");
        if (requested.getPath() == null
                || !requested.getPath().startsWith("/recordings/")) {
            throw new IllegalArgumentException("upload URL must target /recordings/");
        }
        if (requested.isAbsolute()) {
            NetworkEndpoints.upload(requested);
            if (!sameOrigin(requested, masterOrigin)) {
                throw new IllegalArgumentException(
                        "upload URL must match the admitted master origin");
            }
            return requested.toString();
        }
        try {
            return new URI(masterOrigin.getScheme(), null, masterOrigin.getHost(),
                    masterOrigin.getPort(), requested.getPath(), requested.getQuery(), null)
                    .toString();
        } catch (java.net.URISyntaxException impossible) {
            throw new IllegalArgumentException("invalid upload URL", impossible);
        }
    }

    private static URI httpOrigin(URI admittedMaster) {
        if (admittedMaster == null) {
            throw new IllegalArgumentException("an admitted master endpoint is required");
        }
        URI master = NetworkEndpoints.webSocket(admittedMaster);
        String scheme = switch (String.valueOf(master.getScheme()).toLowerCase(java.util.Locale.ROOT)) {
            case "ws" -> "http";
            case "wss" -> "https";
            default -> throw new IllegalArgumentException(
                    "admitted master endpoint must use WS(S)");
        };
        if (master.getHost() == null || master.getHost().isBlank()) {
            throw new IllegalArgumentException("admitted master endpoint must include a host");
        }
        try {
            return new URI(scheme, null, master.getHost(), master.getPort(),
                    null, null, null);
        } catch (java.net.URISyntaxException impossible) {
            throw new IllegalArgumentException("invalid master endpoint", impossible);
        }
    }

    private static boolean sameOrigin(URI requested, URI master) {
        return requested.getScheme().equalsIgnoreCase(master.getScheme())
                && requested.getHost() != null
                && requested.getHost().equalsIgnoreCase(master.getHost())
                && effectivePort(requested) == effectivePort(master);
    }

    private static int effectivePort(URI uri) {
        if (uri.getPort() >= 0) return uri.getPort();
        return "https".equalsIgnoreCase(uri.getScheme()) ? 443 : 80;
    }

    @Override
    public void close() {
        ArrayList<Job> accepted;
        synchronized (this) {
            if (closed) return;
            closed = true;
            accepted = new ArrayList<>(pending.values());
            completed.clear();
            executor.shutdownNow();
        }
        // Includes work removed from the executor queue; a late worker result cannot resolve twice.
        for (Job job : accepted) job.finish(false);
        transport.abort();
    }

    private boolean send(String uploadUrl, byte[] recording) {
        if (isClosed() || Thread.currentThread().isInterrupted()) return false;
        try {
            Map<String, String> headers = new LinkedHashMap<>();
            headers.put("Authorization", "Bearer " + sessionToken);
            headers.put("Content-Type", "application/octet-stream");
            UploadRequest request = new UploadRequest(URI.create(uploadUrl), headers, requestTimeout);
            if (isClosed() || Thread.currentThread().isInterrupted()) return false;
            int status = transport.send(request, recording);
            return status / 100 == 2;
        } catch (Exception failure) {
            if (failure instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            return false;
        }
    }

    private static SSLContext insecureSslContext() {
        try {
            TrustManager[] trustAll = {new X509TrustManager() {
                @Override public void checkClientTrusted(X509Certificate[] chain,
                                                          String authType) { }
                @Override public void checkServerTrusted(X509Certificate[] chain,
                                                          String authType) { }
                @Override public X509Certificate[] getAcceptedIssuers() {
                    return new X509Certificate[0];
                }
            }};
            SSLContext context = SSLContext.getInstance("TLS");
            context.init(null, trustAll, new SecureRandom());
            return context;
        } catch (Exception failure) {
            throw new IllegalStateException("unable to create insecure TLS context", failure);
        }
    }
}
