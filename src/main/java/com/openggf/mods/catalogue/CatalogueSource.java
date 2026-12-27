package com.openggf.mods.catalogue;

import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.net.URI;
import java.net.SocketTimeoutException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;
import javax.net.ssl.HttpsURLConnection;

/** Requests are fixed names or content hashes, never paths or links supplied by a listing. */
@FunctionalInterface
interface CatalogueSource {
    Pattern OBJECT = Pattern.compile("catalogue\\.(json|sig)|packages/[a-f0-9]{64}\\.jar|previews/[a-f0-9]{64}\\.png");

    InputStream open(String name, long limit) throws IOException;

    default byte[] read(String name, int limit) throws IOException {
        try (var in = open(name, limit)) {
            byte[] bytes = in.readNBytes(limit + 1);
            if (bytes.length > limit) throw new IOException("Oversized catalogue object");
            return bytes;
        }
    }

    private static void requireName(String name) throws IOException {
        if (!OBJECT.matcher(name).matches()) throw new IOException("Unexpected catalogue path");
    }

    static CatalogueSource directory(Path path) {
        Path root = path.toAbsolutePath().normalize();
        return (name, limit) -> {
            requireName(name);
            Path file = root.resolve(name);
            if (!Files.isDirectory(root, LinkOption.NOFOLLOW_LINKS)
                    || !Files.isDirectory(file.getParent(), LinkOption.NOFOLLOW_LINKS)
                    || !Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS) || Files.size(file) > limit)
                throw new IOException("Missing or oversized local catalogue object");
            return Files.newInputStream(file, LinkOption.NOFOLLOW_LINKS);
        };
    }

    /** Builds check the same two patterns in tools/modding/marketplace/settings.py, so that both agree on whether the store is on. */
    Pattern STORE = Pattern.compile("https://([a-z0-9]([a-z0-9-]*[a-z0-9])?\\.)*[a-z]([a-z0-9-]*[a-z0-9])?(:([1-9][0-9]{0,4}))?/"
            + "([A-Za-z0-9_-][A-Za-z0-9._-]*/)*");
    Pattern STORE_HOST = Pattern.compile("([a-z0-9]([a-z0-9-]*[a-z0-9])?\\.)+[a-z]([a-z0-9-]*[a-z0-9])?");

    /** The source for our own signed mods. {@code redirectHosts} are separated by commas. */
    static CatalogueSource store(String url, String redirectHosts) {
        var address = STORE.matcher(url);
        var hosts = redirectHosts.isEmpty() ? new String[0] : redirectHosts.split(",", -1);
        if (!address.matches() || address.group(5) != null && Integer.parseInt(address.group(5)) > 65535
                || !java.util.Arrays.stream(hosts).allMatch(host -> STORE_HOST.matcher(host).matches()))
            throw new IllegalArgumentException("Invalid store address or redirect host");
        return https(url, Set.of(hosts));
    }

    static CatalogueSource https(String url) { return https(url, Set.of()); }

    /** @param redirectHosts exact host names which package and list requests may be redirected to */
    static CatalogueSource https(String url, Set<String> redirectHosts) {
        return https(url, redirectHosts, address -> (HttpsURLConnection) address.toURL().openConnection());
    }

    @FunctionalInterface interface Connector { HttpsURLConnection open(URI address) throws IOException; }

    static CatalogueSource https(String url, Set<String> redirectHosts, Connector connector) {
        URI directory = URI.create(url.endsWith("/") ? url : url + "/");
        if (!"https".equalsIgnoreCase(directory.getScheme()) || directory.getHost() == null
                || directory.getUserInfo() != null || directory.getQuery() != null || directory.getFragment() != null)
            throw new IllegalArgumentException("Expected an HTTPS catalogue directory");
        return (name, limit) -> {
            requireName(name);
            long start = System.nanoTime();
            // The read timeout ends a stalled transfer. Only a package may take minutes on a slow connection.
            long allowed = TimeUnit.SECONDS.toNanos(name.startsWith("packages/") ? 600 : 60);
            var connection = connect(directory.resolve(name), redirectHosts, connector);
            boolean opened = false;
            try {
                if (connection.getResponseCode() != 200 || connection.getContentLengthLong() > limit
                        || (connection.getContentEncoding() != null && !"identity".equalsIgnoreCase(connection.getContentEncoding())))
                    throw new IOException("Catalogue request rejected");
                InputStream body = connection.getInputStream();
                opened = true;
                return new FilterInputStream(body) {
                    private void check() throws IOException {
                        if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException("Cancelled");
                        if (System.nanoTime() - start > allowed)
                            throw new SocketTimeoutException("Catalogue request timed out");
                    }
                    @Override public int read() throws IOException { check(); return super.read(); }
                    @Override public int read(byte[] b, int off, int len) throws IOException {
                        check();
                        return super.read(b, off, len);
                    }
                    @Override public void close() throws IOException {
                        try { super.close(); } finally { connection.disconnect(); }
                    }
                };
            } finally {
                if (!opened) connection.disconnect();
            }
        };
    }

    private static HttpsURLConnection connect(URI address, Set<String> redirectHosts, Connector connector)
            throws IOException {
        for (int hop = 0; ; hop++) {
            var connection = connector.open(address);
            boolean done = false;
            try {
                connection.setUseCaches(false);
                connection.setInstanceFollowRedirects(false);
                connection.setConnectTimeout(6_000);
                connection.setReadTimeout(10_000);
                connection.setRequestProperty("Accept-Encoding", "identity");
                int status = connection.getResponseCode();
                if (redirectHosts.isEmpty() || !Set.of(301, 302, 303, 307, 308).contains(status)) {
                    done = true;
                    return connection;
                }
                String target = connection.getHeaderField("Location");
                if (hop == 3 || target == null) throw new IOException("Catalogue redirect rejected");
                URI next = address.resolve(target);
                if (!"https".equalsIgnoreCase(next.getScheme()) || next.getUserInfo() != null
                        || next.getPort() != -1 && next.getPort() != 443 || next.getHost() == null
                        || !redirectHosts.contains(next.getHost().toLowerCase(Locale.ROOT)))
                    throw new IOException("Catalogue redirect rejected");
                address = next;
            } catch (IllegalArgumentException invalid) {
                throw new IOException("Catalogue redirect rejected", invalid);
            } finally {
                if (!done) connection.disconnect();
            }
        }
    }
}
