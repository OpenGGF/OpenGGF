package com.openggf.desktop.update;

import com.openggf.platform.HexBytes;
import com.openggf.version.BuildIdentity;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.net.ssl.HttpsURLConnection;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.cert.Certificate;
import java.util.ArrayList;
import java.util.List;

import static com.openggf.desktop.update.DesktopPackage.*;
import static org.junit.jupiter.api.Assertions.*;

class TestReleaseFeed {
    private static final ReleaseVersion CURRENT = ReleaseVersion.parse("0.9.20270102.2");
    private static final byte[] CONTENT = {7, 8, 9};
    private static final String CDN = "https://release-assets.githubusercontent.com/asset?sig=abc";

    static String release(String version, DesktopPackage kind, byte[] data) {
        var digest = HexBytes.format(UpdateFiles.sha256().digest(data));
        return """
                {"tag_name":"v%s","draft":false,"prerelease":false,"assets":[
                    {"state":"uploaded","name":"%s","digest":"sha256:%s","size":%d,
                     "browser_download_url":"https://github.com/OpenGGF/OpenGGF/releases/download/v%s/%s"}]}
                """.formatted(version, kind.asset, digest, data.length, version, kind.asset);
    }

    static byte[] index(String... releases) {
        return ("[" + String.join(",", releases) + "]").getBytes(StandardCharsets.UTF_8);
    }

    @Test void datedGameOnlyWithNumericOrderingAndSameDayRevisions() throws IOException {
        var latest = release("0.9.20270102.10", LINUX, CONTENT);
        var later = release("0.10.20270102", LINUX, CONTENT);
        var list = index(release("0.8.20271231", LINUX, CONTENT), latest,
                release("0.9.20270102.3", LINUX, CONTENT), release("0.9.20270231", LINUX, CONTENT),
                release("0.9.prerelease", LINUX, CONTENT), release("0.9.20270104", WINDOWS, CONTENT),
                later.replace("\"draft\":false", "\"draft\":true"),
                later.replace("\"prerelease\":false", "\"prerelease\":true"),
                later.replace("v0.10.20270102", "multi-next-latest"));
        assertEquals("0.9.20270102.10", ReleaseFeed.select(list, CURRENT, LINUX).version().toString());
        assertEquals("0.10.20270102", ReleaseFeed.select(index(later, latest), CURRENT, LINUX).version().toString());
        assertNull(ReleaseFeed.select(index(release(CURRENT.toString(), LINUX, CONTENT)), CURRENT, LINUX));
        assertNull(ReleaseFeed.select(index(release("0.9.20270104", JAR, CONTENT)), CURRENT, ARM));
        assertThrows(IOException.class, () -> ReleaseFeed.select(index(), CURRENT, LINUX));
    }

    @Test void offerOnlyShowsBoundedHighlightsForTheSelectedReleaseAndPackage() throws IOException {
        var older = release("0.9.20270103", JAR, CONTENT);
        var latest = release("0.9.20270104", JAR, CONTENT);
        var other = release("0.9.20270105", LINUX, CONTENT);
        var body = "## What’s new\\r\\n<!-- openggf-highlights 0.9.20270104 -->\\r\\n"
                + "Faster saves.\\r\\n\\r\\n- Keep your settings.\\r\\n<!-- /openggf-highlights -->\\n"
                + "## What’s Changed\\nGenerated pull request list";
        var offered = ReleaseFeed.select(index(withBody(older, "Old"), withBody(latest, body),
                withBody(other, "Linux only")), CURRENT, JAR);
        assertEquals("Faster saves.\n\n- Keep your settings.", offered.highlights().text());
        assertFalse(offered.highlights().hasCounts());
        var countLine = "<!-- openggf-counts fixes=12 performance=1 features=5 -->\\r\\n";
        var classified = body.replace("Faster", countLine + "Faster");
        var details = ReleaseFeed.select(index(withBody(latest, classified)), CURRENT, JAR).highlights();
        assertEquals(offered.highlights().text(), details.text());
        assertEquals(12, details.bugsFixed());
        assertEquals(1, details.performanceFixes());
        assertEquals(5, details.newFeatures());
        for (String invalid : List.of("-9", "10000", "x", "1.5")) {
            var bad = classified.replace("fixes=12", "fixes=" + invalid);
            assertEquals(offered.highlights(), ReleaseFeed.select(index(withBody(latest, bad)), CURRENT, JAR).highlights());
        }
        for (String invalid : List.of("", "Unmarked text", body.replace("0104", "0103"),
                body.replace("/openggf-highlights", "missing"), body.replace("Faster", "x".repeat(5001)),
                body.replace("Faster", "x".repeat(801)), body.replace("Faster", "one\\n".repeat(7)),
                body.replace("Faster", "<script>"), body.replace("Faster", "\\u202e"))) {
            var safe = ReleaseFeed.select(index(withBody(latest, invalid)), CURRENT, JAR);
            assertEquals(offered.url(), safe.url());
            assertEquals("", safe.highlights().text());
        }
        assertEquals("", ReleaseFeed.select(index(latest), CURRENT, JAR).highlights().text());
    }

    private static String withBody(String release, String body) {
        return release.replace("\"assets\":", "\"body\":\"" + body + "\",\"assets\":");
    }

    @Test void neverPatchesDevelopmentVersionsOrAnArbitraryJavaCommand(@TempDir Path root) {
        for (String name : List.of("dev", "0.9.prerelease", "0.9.20270102-market-test", "0.9.20270102-abc",
                "0.9.20270229", "0.9.20270102.01"))
            assertNull(ReleaseVersion.installed(new BuildIdentity(name, "abcdef123", false)));
        assertNull(ReleaseVersion.installed(new BuildIdentity(CURRENT.toString(), "abcdef123", true)));
        assertNull(ReleaseVersion.installed(new BuildIdentity(CURRENT.toString(), "", false)));
        assertEquals(CURRENT, ReleaseVersion.installed(new BuildIdentity(CURRENT.toString(), "abcdef123", false)));
        for (var kind : DesktopPackage.values()) {
            String os = switch (kind) { case WINDOWS -> "Windows 11"; case MAC -> "Mac OS X"; default -> "Linux"; };
            String arch = kind == MAC || kind == ARM ? "aarch64" : "amd64";
            assertEquals(new Installation(kind, root), locate(root.resolve(kind.program), kind != JAR, os, arch));
        }
        assertNull(locate(root.resolve("bin/java"), false, "Linux", "amd64"));
        assertNull(locate(root.resolve("OpenGGF"), true, "Linux", "i386"));
        assertNull(locate(root.resolve("game.jar"), false, "Mac OS X", "aarch64"));
    }

    @Test void rejectsAbsentOrAmbiguousDigestAndLocationBeforeReadingAnyPayload() {
        String row = release("0.9.20270103", JAR, CONTENT);
        for (String bad : List.of(row.replace("sha256:", "sha1:"), row.replace("github.com", "mirror.invalid"),
                row.replace("\"size\":3", "\"size\":0"), row.replace("\"size\":3", "\"size\":999999999"),
                row.replace("\"size\":3", "\"size\":2.5"), row.replace("uploaded", "pending"),
                row.replace("\"name\":", "\"name\":\"fake\",\"name\":"), row + "," + row))
            assertThrows(IOException.class, () -> ReleaseFeed.select(index(bad), CURRENT, JAR));
        for (String url : List.of("http://release-assets.githubusercontent.com/x", CDN.replace("https://", "https://x@"),
                "https://github.com.example.com/x", "file:///etc/hosts", "//objects.githubusercontent.com/x",
                "https://objects.githubusercontent.com:8080/x", "/relative", "https://not a url"))
            assertThrows(IOException.class, () -> ReleaseFeed.redirect(url));
    }

    @Test void acceptsOnlyTheExactAdvertisedBytesAcrossBoundedRedirects() throws IOException {
        var requests = new ArrayList<URI>();
        var feed = new ReleaseFeed(uri -> {
            requests.add(uri);
            if (uri.equals(ReleaseFeed.INDEX)) return reply(uri, index(release("0.9.20270103", JAR, CONTENT)));
            if (uri.equals(URI.create(CDN))) return reply(uri, CONTENT);
            return new Response(uri, 302, CDN, new byte[0]);
        });
        var offer = feed.check(CURRENT, JAR);
        var dest = new ByteArrayOutputStream();
        List<Integer> progress = new ArrayList<>();
        feed.download(offer, dest, progress::add);
        assertArrayEquals(CONTENT, dest.toByteArray());
        assertEquals(100, progress.getLast());
        assertEquals(List.of(ReleaseFeed.INDEX, offer.url(), URI.create(CDN)), requests);
        for (byte[] bad : List.of(new byte[2], new byte[3], new byte[4])) {
            var corrupted = new ReleaseFeed(uri -> reply(uri, bad));
            assertThrows(ReleaseFeed.InvalidPackage.class, () -> corrupted.download(offer, dest, p -> { }));
        }
        var loop = new ReleaseFeed(uri -> new Response(uri, 302, CDN, new byte[0]));
        assertThrows(IOException.class, () -> loop.check(CURRENT, JAR));
        assertThrows(IOException.class, () -> loop.download(offer, dest, p -> { }));
    }

    static Response reply(URI uri, byte[] data) throws IOException {
        return new Response(uri, 200, null, data);
    }

    static class Response extends HttpsURLConnection {
        final byte[] data;
        final String location;

        Response(URI uri, int response, String location, byte[] data) throws IOException {
            super(uri.toURL());
            this.data = data;
            this.location = location;
            this.responseCode = response;
        }

        @Override public int getResponseCode() {
            assertFalse(getInstanceFollowRedirects());
            assertTrue(getConnectTimeout() > 0 && getReadTimeout() > 0);
            return responseCode;
        }
        @Override public String getHeaderField(String name) { return "Location".equals(name) ? location : null; }
        @Override public long getContentLengthLong() { return -1; }
        @Override public ByteArrayInputStream getInputStream() { return new ByteArrayInputStream(data); }
        @Override public String getCipherSuite() { return null; }
        @Override public Certificate[] getLocalCertificates() { return new Certificate[0]; }
        @Override public Certificate[] getServerCertificates() { return new Certificate[0]; }
        @Override public void connect() { }
        @Override public boolean usingProxy() { return false; }
        @Override public void disconnect() { }
    }
}
