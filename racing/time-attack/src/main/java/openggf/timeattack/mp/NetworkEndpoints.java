package openggf.timeattack.mp;

import java.net.URI;

/** Time Attack's network admission, before connecting or retaining upload work. */
final class NetworkEndpoints {
    private NetworkEndpoints() { }
    static URI webSocket(URI uri) { return require(uri, "wss", "ws"); }
    static URI upload(URI uri) { return require(uri, "https", "http"); }
    private static URI require(URI uri, String tls, String plain) {
        if (uri == null || uri.isOpaque() || uri.getHost() == null || uri.getRawUserInfo() != null
                || uri.getRawFragment() != null || uri.getPort() == 0 || uri.getPort() > 65535)
            throw new IllegalArgumentException("invalid network endpoint");
        if (tls.equalsIgnoreCase(uri.getScheme())) return uri;
        if (plain.equalsIgnoreCase(uri.getScheme()) && literalLoopback(uri.getHost())) return uri;
        throw new IllegalArgumentException("remote endpoints require " + tls + "; plaintext is literal-loopback only");
    }
    static boolean literalLoopback(String host) {
        if (host == null) return false;
        if (host.startsWith("[") && host.endsWith("]")) host = host.substring(1, host.length() - 1);
        // ART has no InetAddress.ofLiteral. Never fall back to a DNS lookup for this decision.
        if (host.startsWith("127.")) {
            if (!host.matches("127(?:\\.(?:0|[1-9][0-9]{0,2})){3}")) return false;
            for (String octet : host.split("\\.")) if (Integer.parseInt(octet) > 255) return false;
            return true;
        }
        if (host.length() > 39 || !host.contains(":")) return false;
        String[] sides = host.split("::", -1);
        if (sides.length > 2) return false;
        String[] left = groups(sides[0]);
        String[] right = sides.length == 2 ? groups(sides[1]) : new String[0];
        if (sides.length == 1 ? left.length != 8 : left.length + right.length >= 8) return false;
        int[] value = new int[8];
        for (int i = 0; i < 8; i++) {
            String group = i < left.length ? left[i] : i < 8 - right.length ? "0" : right[i - (8 - right.length)];
            if (!group.matches("[0-9a-fA-F]{1,4}")) return false;
            value[i] = Integer.parseInt(group, 16);
        }
        // ::1, or an IPv4-mapped literal in 127/8. Refuse zone IDs and abbreviated IPv4.
        for (int i = 0; i < 5; i++) if (value[i] != 0) return false;
        return value[5] == 0 && value[6] == 0 && value[7] == 1
                || value[5] == 0xffff && (value[6] >>> 8) == 127;
    }

    private static String[] groups(String side) {
        return side.isEmpty() ? new String[0] : side.split(":", -1);
    }
}
