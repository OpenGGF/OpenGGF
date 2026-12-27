package com.openggf.mods.catalogue;

import org.junit.jupiter.api.Test;

import javax.net.ssl.HttpsURLConnection;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.security.cert.Certificate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class TestCatalogueRedirects {
    private static final String NAME = "packages/" + "a".repeat(64) + ".jar", START = "https://mods.example/feed/" + NAME;
    private final Map<String, String> redirects = new HashMap<>();
    private final List<String> visited = new ArrayList<>();

    private final class Reply extends HttpsURLConnection {
        Reply(URI address) throws IOException { super(address.toURL()); }
        @Override public int getResponseCode() { return redirects.containsKey(url.toString()) ? 302 : 200; }
        @Override public String getHeaderField(String name) {
            return name.equals("Location") ? redirects.get(url.toString()) : null;
        }
        @Override public long getContentLengthLong() { return 1; }
        @Override public InputStream getInputStream() { return new ByteArrayInputStream(new byte[] {7}); }
        @Override public String getCipherSuite() { return ""; }
        @Override public Certificate[] getLocalCertificates() { return null; }
        @Override public Certificate[] getServerCertificates() { return null; }
        @Override public void connect() { }
        @Override public void disconnect() { }
        @Override public boolean usingProxy() { return false; }
    }

    private byte[] fetch(Set<String> hosts) throws IOException {
        visited.clear();
        return CatalogueSource.https("https://mods.example/feed", hosts, address -> {
            visited.add(address.toString());
            return new Reply(address);
        }).read(NAME, 1);
    }

    @Test void followsRedirectsOnlyOverHttpsToApprovedHosts() throws IOException {
        var hosts = Set.of("files.example");
        redirects.put(START, "https://files.example/one?signature=x");
        redirects.put("https://files.example/one?signature=x", "two");
        assertEquals(7, fetch(hosts)[0]);
        assertEquals("https://files.example/two", visited.getLast());
        for (String bad : List.of("http://files.example/x", "https://evil.example/x", "https://files.example.evil/x",
                "https://files.example:8443/x", "https://me@files.example/x", "//evil.example/x", "file:///etc/passwd", "::")) {
            redirects.put(START, bad);
            assertThrows(IOException.class, () -> fetch(hosts), bad);
            assertEquals(List.of(START), visited);
        }
    }

    @Test void refusesLoopsAndEveryRedirectByDefault() {
        redirects.put(START, "https://files.example/loop");
        redirects.put("https://files.example/loop", "https://files.example/loop");
        assertThrows(IOException.class, () -> fetch(Set.of("files.example")));
        assertEquals(4, visited.size());
        assertThrows(IOException.class, () -> fetch(Set.of()));
        assertEquals(List.of(START), visited);
    }
}
