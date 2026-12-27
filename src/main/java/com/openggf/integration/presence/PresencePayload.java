package com.openggf.integration.presence;

public record PresencePayload(String details, String state) {
    public PresencePayload {
        details = field(details);
        state = field(state);
    }

    // Discord RPC bounds each field to 128 UTF-8 bytes, including any localised prefix.
    private static String field(String text) {
        if (text == null) return null;
        var result = new StringBuilder();
        int bytes = 0;
        for (int i = 0; i < text.length();) {
            int cp = text.codePointAt(i);
            i += Character.charCount(cp);
            if (Character.isISOControl(cp) || Character.getType(cp) == Character.SURROGATE) continue;
            bytes += cp < 0x80 ? 1 : cp < 0x800 ? 2 : cp < 0x10000 ? 3 : 4;
            if (bytes > 128) break;
            result.appendCodePoint(cp);
        }
        return result.toString().strip();
    }
}
