package com.openggf.isolation.catalog;

import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;

/**
 * Strict HTTPS origin allowlist governing catalog fetches, package downloads, and redirects.
 * Only exact {@code https://host[:port]} origins declared by the operator are accepted;
 * protocol downgrades, embedded credentials, wildcards, and off-allowlist redirects are rejected.
 */
final class CatalogOriginPolicy {
    private static final int DEFAULT_HTTPS_PORT = 443;
    private static final int MAX_URI_LENGTH = 2048;

    record Origin(String host, int port) {
        Origin {
            Objects.requireNonNull(host, "host");
            if (host.isEmpty() || port < 1 || port > 65535) {
                throw new IllegalArgumentException("Invalid origin: " + host + ":" + port);
            }
        }

        @Override
        public String toString() {
            return port == DEFAULT_HTTPS_PORT ? "https://" + host : "https://" + host + ":" + port;
        }
    }

    private final Set<Origin> allowedOrigins;

    CatalogOriginPolicy(Collection<Origin> origins) {
        Objects.requireNonNull(origins, "origins");
        Set<Origin> copy = new LinkedHashSet<>();
        for (Origin origin : origins) {
            copy.add(Objects.requireNonNull(origin, "origin"));
        }
        if (copy.isEmpty()) {
            throw new IllegalArgumentException("At least one allowed HTTPS origin is required");
        }
        this.allowedOrigins = Collections.unmodifiableSet(copy);
    }

    Set<Origin> allowedOrigins() {
        return allowedOrigins;
    }

    static Origin parseOrigin(String raw) throws IOException {
        URI uri = parseSafeUri(raw, "origin");
        requireHttpsAuthority(uri, "origin");
        if (uri.getRawQuery() != null || uri.getRawFragment() != null) {
            throw new IOException("Allowed origin must not include query or fragment: " + raw);
        }
        String path = uri.getRawPath();
        if (path != null && !path.isEmpty() && !"/".equals(path)) {
            throw new IOException("Allowed origin must not include a path: " + raw);
        }
        return extractOrigin(uri);
    }

    static Origin originOf(URI uri) throws IOException {
        Objects.requireNonNull(uri, "uri");
        requireHttpsAuthority(uri, "URL");
        return extractOrigin(uri);
    }

    static URI parseHttpsUrl(String raw, String label) throws IOException {
        URI uri = parseSafeUri(raw, label);
        requireHttpsAuthority(uri, label);
        if (uri.getRawFragment() != null) {
            throw new IOException(label + " must not contain a fragment");
        }
        String path = uri.getRawPath();
        if (path == null || path.isEmpty()) {
            throw new IOException(label + " must include a path");
        }
        rejectDotPathSegments(path, label);
        if (uri.getPath() != null) {
            rejectDotPathSegments(uri.getPath(), label);
        }
        return uri;
    }

    URI validateUrl(URI uri) throws IOException {
        Objects.requireNonNull(uri, "uri");
        String raw = uri.toString();
        rejectUnsafeUriChars(raw, "URL");
        requireHttpsAuthority(uri, "URL");
        if (uri.getRawFragment() != null) {
            throw new IOException("URL must not contain a fragment");
        }
        if (uri.getRawPath() != null) {
            rejectDotPathSegments(uri.getRawPath(), "URL");
        }
        if (uri.getPath() != null) {
            rejectDotPathSegments(uri.getPath(), "URL");
        }
        Origin origin = extractOrigin(uri);
        if (!allowedOrigins.contains(origin)) {
            throw new IOException("Origin is not in operator allowlist: " + origin);
        }
        return uri;
    }

    URI resolveRedirect(URI currentUrl, String locationHeader) throws IOException {
        Objects.requireNonNull(currentUrl, "currentUrl");
        URI location = parseSafeUri(locationHeader, "redirect Location");
        if (location.getRawFragment() != null) {
            throw new IOException("Redirect Location must not contain a fragment");
        }
        if (location.getRawUserInfo() != null) {
            throw new IOException("Redirect Location must not contain userinfo");
        }
        if (location.isAbsolute() && !"https".equalsIgnoreCase(location.getScheme())) {
            throw new IOException("Redirect to non-HTTPS scheme rejected: " + location.getScheme());
        }
        URI resolved = currentUrl.resolve(location);
        return validateUrl(resolved);
    }

    private static URI parseSafeUri(String raw, String label) throws IOException {
        if (raw == null || raw.isEmpty()) {
            throw new IOException(label + " must not be empty");
        }
        rejectUnsafeUriChars(raw, label);
        try {
            return new URI(raw);
        } catch (URISyntaxException ex) {
            throw new IOException("Malformed " + label + ": " + ex.getMessage(), ex);
        }
    }

    private static void rejectUnsafeUriChars(String raw, String label) throws IOException {
        if (raw.length() > MAX_URI_LENGTH) {
            throw new IOException(label + " exceeds maximum length (" + MAX_URI_LENGTH + ")");
        }
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (c <= 0x20 || c == 0x7F || c == '\\' || Character.isWhitespace(c)) {
                throw new IOException(label + " contains disallowed character");
            }
        }
    }

    private static void requireHttpsAuthority(URI uri, String label) throws IOException {
        if (!uri.isAbsolute() || !"https".equalsIgnoreCase(uri.getScheme())) {
            throw new IOException(label + " must use the https scheme");
        }
        String authority = uri.getRawAuthority();
        if (authority == null || authority.isEmpty() || authority.indexOf('@') >= 0 || uri.getRawUserInfo() != null) {
            throw new IOException(label + " must not contain userinfo");
        }
        String host = uri.getHost();
        if (host == null || host.isEmpty() || host.indexOf('*') >= 0) {
            throw new IOException(label + " must specify an exact host without wildcards");
        }
        int port = uri.getPort();
        if (port != -1 && (port < 1 || port > 65535)) {
            throw new IOException(label + " port out of range: " + port);
        }
    }

    private static Origin extractOrigin(URI uri) {
        String host = uri.getHost().toLowerCase(Locale.ROOT);
        int port = uri.getPort() == -1 ? DEFAULT_HTTPS_PORT : uri.getPort();
        return new Origin(host, port);
    }

    static void rejectDotPathSegments(String rawPath, String label) throws IOException {
        String[] segments = rawPath.split("/", -1);
        for (String segment : segments) {
            if (".".equals(segment) || "..".equals(segment)) {
                throw new IOException(label + " must not contain dot path segments");
            }
        }
    }
}
