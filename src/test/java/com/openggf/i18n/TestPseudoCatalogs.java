package com.openggf.i18n;

import com.fasterxml.jackson.databind.JsonNode;

import java.io.IOException;
import java.io.InputStream;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Test helper building a German {@link LocaleView} pseudo-catalogue where every bundled message
 * (including newly added {@code share.*} source entries) carries a distinct German marker prefix.
 */
public final class TestPseudoCatalogs {
    private TestPseudoCatalogs() { }

    /**
     * Returns a German {@link LocaleView} built from the real bundled English source catalog with
     * every message prefixed by {@code prefix}, proving no UI copy bypasses the catalogue.
     */
    public static LocaleView germanPrefixed(String prefix) throws IOException {
        Map<String, CatalogPattern> patterns = new LinkedHashMap<>();
        Locale locale = Locale.GERMAN;
        // Include all bundled German messages first, then override/add share.* & editor.* source keys with prefix.
        try (InputStream listStream = TestPseudoCatalogs.class.getClassLoader()
                .getResourceAsStream("i18n/catalogs.list")) {
            if (listStream == null) throw new IOException("Missing i18n/catalogs.list");
            String listText = new String(listStream.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
            for (String line : listText.split("\\R")) {
                String trimmed = line.trim();
                if (!trimmed.startsWith("source/") || !trimmed.endsWith(".arb")) continue;
                try (InputStream arbStream = TestPseudoCatalogs.class.getClassLoader()
                        .getResourceAsStream("i18n/" + trimmed)) {
                    if (arbStream == null) continue;
                    JsonNode root = CatalogRepository.JSON.readTree(arbStream);
                    var fields = root.fields();
                    while (fields.hasNext()) {
                        var entry = fields.next();
                        String key = entry.getKey();
                        if (key.startsWith("@") || !entry.getValue().isTextual()) continue;
                        String raw = entry.getValue().textValue();
                        JsonNode meta = root.has("@" + key) ? root.get("@" + key) : CatalogRepository.JSON.createObjectNode();
                        patterns.put(key, new CatalogPattern(prefix + raw, meta,
                                com.ibm.icu.util.ULocale.GERMAN, null));
                    }
                }
            }
        }
        return new LocaleView(locale, 999L, patterns);
    }
}
