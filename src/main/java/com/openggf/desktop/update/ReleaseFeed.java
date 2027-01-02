package com.openggf.desktop.update;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.openggf.platform.AppUpdates.Highlights;

import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.io.OutputStream;
import java.net.URI;
import java.time.Duration;
import java.util.Set;
import java.util.function.IntConsumer;
import java.util.regex.Pattern;
import javax.net.ssl.HttpsURLConnection;

/** The release account over HTTPS is the trust root. No mirror, credentials, or app-configurable URL. */
final class ReleaseFeed {
    static final URI INDEX = URI.create("https://api.github.com/repos/OpenGGF/OpenGGF/releases?per_page=20");
    private static final String DOWNLOAD = "https://github.com/OpenGGF/OpenGGF/releases/download/v";
    private static final Set<String> CDN = Set.of("release-assets.githubusercontent.com", "objects.githubusercontent.com");
    private static final int INDEX_LIMIT = 4 << 20;
    private static final long DOWNLOAD_LIMIT = 512L << 20;
    private static final ObjectMapper JSON = new ObjectMapper().enable(JsonParser.Feature.STRICT_DUPLICATE_DETECTION)
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);

    private static final Pattern COUNTS = Pattern.compile(
            "<!-- openggf-counts fixes=([0-9]{1,4}) performance=([0-9]{1,4}) features=([0-9]{1,4}) -->");

    record Offer(ReleaseVersion version, DesktopPackage kind, long size, String sha256, Highlights highlights) {
        URI url() { return URI.create(DOWNLOAD + version + "/" + kind.asset); }
    }

    static final class InvalidPackage extends IOException {
        InvalidPackage(String detail) { super(detail); }
    }

    @FunctionalInterface
    interface Connect { HttpsURLConnection open(URI address) throws IOException; }
    private final Connect connections;

    ReleaseFeed() { this(address -> (HttpsURLConnection) address.toURL().openConnection()); }
    ReleaseFeed(Connect connections) { this.connections = connections; }

    Offer check(ReleaseVersion current, DesktopPackage kind) throws IOException {
        var output = new java.io.ByteArrayOutputStream();
        read(INDEX, output, INDEX_LIMIT, Duration.ofSeconds(30), ignored -> { });
        return select(output.toByteArray(), current, kind);
    }

    /** Never fall back to another architecture or a different build when a package is absent. */
    static Offer select(byte[] metadata, ReleaseVersion current, DesktopPackage kind) throws IOException {
        JsonNode releases = JSON.readTree(metadata);
        if (releases == null || !releases.isArray()) throw new IOException("Invalid release list");
        ReleaseVersion latest = null;
        JsonNode selected = null;
        Highlights highlights = Highlights.NONE;
        boolean foundGame = false;
        for (var release : releases) {
            String tag = release.path("tag_name").asText("");
            if (!tag.startsWith("v") || !release.path("draft").isBoolean() || release.path("draft").booleanValue()
                    || !release.path("prerelease").isBoolean() || release.path("prerelease").booleanValue()) continue;
            var version = ReleaseVersion.parse(tag.substring(1));
            if (version == null || !release.path("assets").isArray()) continue;
            for (var asset : release.path("assets")) {
                String name = asset.path("name").asText();
                if (DesktopPackage.JAR.asset.equals(name)) foundGame = true;
                if (!kind.asset.equals(name)) continue;
                foundGame = true;
                if (version.compareTo(current) <= 0 || latest != null && version.compareTo(latest) < 0) continue;
                if (version.equals(latest)) throw new InvalidPackage("Ambiguous release asset");
                selected = asset;
                latest = version;
                highlights = highlights(release.path("body").asText(""), version);
            }
        }
        if (!foundGame) throw new IOException("No public game release found");
        if (selected == null) return null;
        JsonNode length = selected.path("size");
        long size = length.longValue();
        String digest = selected.path("digest").asText("");
        if (!selected.path("state").asText().equals("uploaded")
                || !length.isIntegralNumber() || !length.canConvertToLong() || size <= 0 || size > DOWNLOAD_LIMIT
                || !digest.matches("sha256:[0-9a-f]{64}")) throw new InvalidPackage("Missing release size or digest");
        var offer = new Offer(latest, kind, size, digest.substring(7), highlights);
        if (!offer.url().toString().equals(selected.path("browser_download_url").asText()))
            throw new InvalidPackage("Unexpected release location");
        return offer;
    }

    /** The same check supplies the player changelog. Never follow links or show the generated PR list. */
    private static Highlights highlights(String body, ReleaseVersion version) {
        String start = "<!-- openggf-highlights " + version + " -->";
        int first = body.indexOf(start);
        if (first < 0) return Highlights.NONE;
        first += start.length();
        int end = body.indexOf("<!-- /openggf-highlights -->", first);
        if (end <= first || end - first > 5_000) return Highlights.NONE;
        String text = body.substring(first, end).replace("\r\n", "\n").strip();
        int fixes = 0, performance = 0, features = 0;
        if (text.startsWith("<!-- openggf-counts ")) {
            int lineEnd = text.indexOf('\n');
            var counts = COUNTS.matcher(lineEnd < 0 ? text : text.substring(0, lineEnd));
            if (counts.matches()) {
                fixes = Integer.parseInt(counts.group(1));
                performance = Integer.parseInt(counts.group(2));
                features = Integer.parseInt(counts.group(3));
            }
            text = lineEnd < 0 ? "" : text.substring(lineEnd + 1).strip();
        }
        if (text.indexOf('<') >= 0 || text.lines().anyMatch(line -> line.length() > 800)
                || text.lines().filter(line -> !line.isBlank()).count() > 6 || text.codePoints().anyMatch(c ->
                c != '\n' && (Character.isISOControl(c) || Character.getType(c) == Character.FORMAT))) return Highlights.NONE;
        return new Highlights(text, fixes, performance, features);
    }

    void download(Offer offer, OutputStream destination, IntConsumer progress) throws IOException {
        var digest = UpdateFiles.sha256();
        var sink = new java.security.DigestOutputStream(destination, digest);
        long count = read(offer.url(), sink, offer.size(), Duration.ofMinutes(20),
                bytes -> progress.accept((int) (100L * bytes / offer.size())));
        if (count != offer.size() || !UpdateFiles.hex(digest).equals(offer.sha256()))
            throw new InvalidPackage("Release length or digest mismatch");
    }

    private long read(URI origin, OutputStream sink, long limit, Duration timeout, IntConsumer progress)
            throws IOException {
        long start = System.nanoTime();
        URI address = origin;
        for (int hop = 0; hop <= 3; hop++) {
            if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException("Update cancelled");
            var connection = connections.open(address);
            try {
                connection.setInstanceFollowRedirects(false);
                connection.setUseCaches(false);
                connection.setConnectTimeout(8_000);
                connection.setReadTimeout(15_000);
                connection.setRequestProperty("User-Agent", "OpenGGF-Updates");
                connection.setRequestProperty("Accept-Encoding", "identity");
                connection.setRequestProperty("Accept", origin.equals(INDEX)
                        ? "application/vnd.github+json" : "application/octet-stream");
                int status = connection.getResponseCode();
                if (status == 302 || status == 301 || status == 307 || status == 308) {
                    if (origin.equals(INDEX)) throw new IOException("Release index moved");
                    address = redirect(connection.getHeaderField("Location"));
                    continue;
                }
                if (status != 200) throw new IOException("Release request failed with HTTP " + status);
                String encoding = connection.getContentEncoding();
                if (encoding != null && !encoding.equalsIgnoreCase("identity"))
                    throw new InvalidPackage("Unexpected content encoding");
                long length = connection.getContentLengthLong();
                if (length > limit || !origin.equals(INDEX) && length >= 0 && length != limit)
                    throw new InvalidPackage("Unexpected response length");
                try (InputStream input = connection.getInputStream()) {
                    byte[] buffer = new byte[65536];
                    int total = 0;
                    for (int n; (n = input.read(buffer)) >= 0; ) {
                        if (Thread.currentThread().isInterrupted() || System.nanoTime() - start > timeout.toNanos())
                            throw new InterruptedIOException("Update interrupted");
                        total += n;
                        if (total > limit) throw new InvalidPackage("Oversize response");
                        sink.write(buffer, 0, n);
                        progress.accept(total);
                    }
                    return total;
                }
            } finally {
                connection.disconnect();
            }
        }
        throw new IOException("Too many release redirects");
    }

    static URI redirect(String location) throws IOException {
        try {
            URI address = URI.create(location == null ? "" : location);
            if ("https".equals(address.getScheme()) && address.getHost() != null && CDN.contains(address.getHost())
                    && address.getRawUserInfo() == null && address.getPort() == -1 && address.getFragment() == null)
                return address;
        } catch (IllegalArgumentException invalid) {
            throw new InvalidPackage("Malformed asset redirect");
        }
        throw new InvalidPackage("Unexpected asset redirect");
    }
}
