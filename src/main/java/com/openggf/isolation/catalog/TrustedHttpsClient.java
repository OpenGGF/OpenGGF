package com.openggf.isolation.catalog;

import javax.net.ssl.HttpsURLConnection;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URLConnection;
import java.time.Duration;
import java.util.Objects;
import java.util.function.LongSupplier;

/**
 * Minimal trusted HTTPS transport over standard {@link HttpsURLConnection} (JDK 25 and Android
 * API 29 compatible). Enforces strict fixed origins, constrained redirects within the operator
 * allowlist, bounded reads and deadlines. Supplies no credentials. The host must leave process-wide
 * authenticators and cookie handlers unset because connections can inherit those defaults.
 */
final class TrustedHttpsClient {
    private static final String USER_AGENT = "OpenGGF-IsolatedCatalog/1";
    private static final int STREAM_BUFFER_BYTES = 8192;

    @FunctionalInterface
    interface HopClient {
        HopResponse executeGet(URI uri, int connectTimeoutMs, int readTimeoutMs) throws IOException;
    }

    static final class HopResponse implements AutoCloseable {
        private final int statusCode;
        private final String locationHeader;
        private final long contentLength;
        private final InputStream body;
        private final Runnable closer;
        private boolean closed;

        HopResponse(
                int statusCode,
                String locationHeader,
                long contentLength,
                InputStream body,
                Runnable closer) {
            this.statusCode = statusCode;
            this.locationHeader = locationHeader;
            this.contentLength = contentLength;
            this.body = body;
            this.closer = closer;
        }

        int statusCode() {
            return statusCode;
        }

        String locationHeader() {
            return locationHeader;
        }

        long contentLength() {
            return contentLength;
        }

        InputStream body() {
            return body;
        }

        @Override
        public void close() {
            if (closed) {
                return;
            }
            closed = true;
            if (body != null) {
                try {
                    body.close();
                } catch (IOException ignored) {
                    // Best-effort cleanup of response stream.
                }
            }
            if (closer != null) {
                closer.run();
            }
        }
    }

    private final CatalogOriginPolicy originPolicy;
    private final HopClient hopClient;
    private final int connectTimeoutMillis;
    private final int readTimeoutMillis;
    private final int maxRedirects;
    private final LongSupplier nanoClock;

    TrustedHttpsClient(CatalogDistributionConfig config) {
        this(config, defaultHttpsHopClient(), System::nanoTime);
    }

    TrustedHttpsClient(
            CatalogDistributionConfig config,
            HopClient hopClient,
            LongSupplier nanoClock) {
        Objects.requireNonNull(config, "config");
        this.originPolicy = config.originPolicy();
        this.hopClient = Objects.requireNonNull(hopClient, "hopClient");
        this.connectTimeoutMillis = config.connectTimeoutMillis();
        this.readTimeoutMillis = config.readTimeoutMillis();
        this.maxRedirects = config.maxRedirects();
        this.nanoClock = Objects.requireNonNull(nanoClock, "nanoClock");
    }

    static HopClient defaultHttpsHopClient() {
        return (uri, connectTimeoutMs, readTimeoutMs) -> {
            if (!"https".equalsIgnoreCase(uri.getScheme())) {
                throw new IOException("Refusing non-HTTPS URL: " + uri.getScheme());
            }
            URLConnection raw = uri.toURL().openConnection();
            if (!(raw instanceof HttpsURLConnection conn)) {
                if (raw instanceof HttpURLConnection http) {
                    http.disconnect();
                }
                throw new IOException("Connection did not use HTTPS");
            }
            conn.setInstanceFollowRedirects(false);
            conn.setRequestMethod("GET");
            conn.setUseCaches(false);
            conn.setAllowUserInteraction(false);
            conn.setDoOutput(false);
            conn.setConnectTimeout(connectTimeoutMs);
            conn.setReadTimeout(readTimeoutMs);
            conn.setRequestProperty("Accept-Encoding", "identity");
            conn.setRequestProperty("User-Agent", USER_AGENT);
            // Explicitly never attach Authorization, Proxy-Authorization, or Cookie headers.
            try {
                int status = conn.getResponseCode();
                String location = conn.getHeaderField("Location");
                long contentLength = conn.getContentLengthLong();
                InputStream body = status >= 200 && status < 300
                        ? conn.getInputStream()
                        : conn.getErrorStream();
                return new HopResponse(status, location, contentLength, body, conn::disconnect);
            } catch (IOException ex) {
                conn.disconnect();
                throw ex;
            }
        };
    }

    byte[] fetchBytes(URI url, int maxBytes, Duration totalBudget) throws IOException {
        if (maxBytes <= 0) {
            throw new IllegalArgumentException("maxBytes must be positive");
        }
        try (InputStream stream = openStreamInternal(url, -1L, maxBytes, totalBudget)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[STREAM_BUFFER_BYTES];
            int total = 0;
            int read;
            while ((read = stream.read(buffer)) != -1) {
                total += read;
                if (total > maxBytes) {
                    throw new IOException("Catalog response exceeded maximum byte limit (" + maxBytes + ")");
                }
                out.write(buffer, 0, read);
            }
            return out.toByteArray();
        }
    }

    InputStream openBoundedStream(URI url, long expectedBytes, long maxBytes, Duration totalBudget)
            throws IOException {
        if (expectedBytes <= 0 || maxBytes <= 0 || expectedBytes > maxBytes) {
            throw new IOException("Artifact size " + expectedBytes + " exceeds allowed limit " + maxBytes);
        }
        return openStreamInternal(url, expectedBytes, expectedBytes, totalBudget);
    }

    private InputStream openStreamInternal(URI initialUrl, long exactExpectedBytes, long maxBytes, Duration totalBudget)
            throws IOException {
        Objects.requireNonNull(initialUrl, "initialUrl");
        Objects.requireNonNull(totalBudget, "totalBudget");
        long budgetNanos = totalBudget.toNanos();
        if (budgetNanos <= 0L) {
            throw new IOException("Catalog request timeout budget must be positive");
        }
        long deadlineNanos = nanoClock.getAsLong() + budgetNanos;
        URI currentUrl = originPolicy.validateUrl(initialUrl);

        for (int redirectCount = 0; ; redirectCount++) {
            int remainingMs = requireRemainingMillis(deadlineNanos);
            int hopConnectMs = Math.min(connectTimeoutMillis, remainingMs);
            int hopReadMs = Math.min(readTimeoutMillis, remainingMs);
            HopResponse response = hopClient.executeGet(currentUrl, hopConnectMs, hopReadMs);
            boolean transferOwnership = false;
            try {
                requireRemainingMillis(deadlineNanos);
                int status = response.statusCode();
                if (isRedirect(status)) {
                    if (redirectCount >= maxRedirects) {
                        throw new IOException("Too many HTTP redirects (limit " + maxRedirects + ")");
                    }
                    String location = response.locationHeader();
                    if (location == null || location.trim().isEmpty()) {
                        throw new IOException("Redirect response " + status + " missing Location header");
                    }
                    currentUrl = originPolicy.resolveRedirect(currentUrl, location.trim());
                    continue;
                }
                if (status != HttpURLConnection.HTTP_OK) {
                    throw new IOException("Unexpected HTTP status " + status + " from "
                            + CatalogOriginPolicy.originOf(currentUrl));
                }
                long contentLength = response.contentLength();
                if (contentLength >= 0) {
                    if (contentLength > maxBytes) {
                        throw new IOException("Response Content-Length (" + contentLength
                                + ") exceeds maximum byte limit (" + maxBytes + ")");
                    }
                    if (exactExpectedBytes > 0 && contentLength != exactExpectedBytes) {
                        throw new IOException("Response Content-Length (" + contentLength
                                + ") does not match expected artifact size (" + exactExpectedBytes + ")");
                    }
                }
                InputStream body = response.body();
                if (body == null) {
                    throw new IOException("Empty response body stream from "
                            + CatalogOriginPolicy.originOf(currentUrl));
                }
                InputStream wrapped = new BoundedDeadlineInputStream(
                        body, response, maxBytes, deadlineNanos, nanoClock);
                transferOwnership = true;
                return wrapped;
            } finally {
                if (!transferOwnership) {
                    response.close();
                }
            }
        }
    }

    private int requireRemainingMillis(long deadlineNanos) throws IOException {
        long remainingNanos = deadlineNanos - nanoClock.getAsLong();
        if (remainingNanos <= 0L) {
            throw new IOException("Catalog download exceeded time budget");
        }
        long millis = Math.max(1L, (remainingNanos + 999_999L) / 1_000_000L);
        return (int) Math.min(Integer.MAX_VALUE, millis);
    }

    private static boolean isRedirect(int status) {
        return status == 301 || status == 302 || status == 303 || status == 307 || status == 308;
    }

    private static final class BoundedDeadlineInputStream extends InputStream {
        private final InputStream delegate;
        private final HopResponse owner;
        private final long maxBytes;
        private final long deadlineNanos;
        private final LongSupplier nanoClock;
        private long bytesRead;
        private boolean closed;

        BoundedDeadlineInputStream(
                InputStream delegate,
                HopResponse owner,
                long maxBytes,
                long deadlineNanos,
                LongSupplier nanoClock) {
            this.delegate = delegate;
            this.owner = owner;
            this.maxBytes = maxBytes;
            this.deadlineNanos = deadlineNanos;
            this.nanoClock = nanoClock;
        }

        @Override
        public int read() throws IOException {
            byte[] single = new byte[1];
            int count = read(single, 0, 1);
            return count == -1 ? -1 : (single[0] & 0xFF);
        }

        @Override
        public int read(byte[] b, int off, int len) throws IOException {
            Objects.requireNonNull(b, "b");
            if (off < 0 || len < 0 || len > b.length - off) {
                throw new IndexOutOfBoundsException();
            }
            if (closed) {
                throw new IOException("Stream closed");
            }
            if (len == 0) {
                return 0;
            }
            checkDeadline();
            long remaining = maxBytes - bytesRead;
            if (remaining == 0L) {
                // Probe at most 1 byte to detect an oversized body without buffering extra data.
                int probe = delegate.read();
                checkDeadline();
                if (probe != -1) {
                    throw new IOException("Response body exceeded maximum byte limit (" + maxBytes + ")");
                }
                return -1;
            }
            int toRead = (int) Math.min(len, remaining);
            int read = delegate.read(b, off, toRead);
            checkDeadline();
            if (read > 0) {
                bytesRead += read;
            }
            return read;
        }

        private void checkDeadline() throws IOException {
            if (deadlineNanos - nanoClock.getAsLong() <= 0L) {
                throw new IOException("Catalog download exceeded time budget");
            }
        }

        @Override
        public void close() {
            if (!closed) {
                closed = true;
                owner.close();
            }
        }
    }
}
