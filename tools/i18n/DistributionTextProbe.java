package com.openggf.i18n;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Compare host and mod formatting across release JARs, from the 2026-12-22
 * catalog size investigation. Each process loads one engine JAR. Arguments
 * are mod i18n directories in the same order for both runs. Run outside the
 * distribution to access the internal message contracts without shipping a probe.
 */
public final class DistributionTextProbe {
    private static final List<Number> COUNTS = List.of(0, 1, 2, 3, 5, 11, 21, 100, 1005, -1, 1234.25);
    private static final List<String> REGIONS = List.of("es-AR", "es-419", "en-US", "fr-FR",
            "pt-BR", "zh-CN", "zh-TW", "zh-HK", "de-AT", "ja-JP", "ar-EG", "ru-RU");

    private final MessageDigest digest;
    private long renders;

    private DistributionTextProbe() throws NoSuchAlgorithmException {
        digest = MessageDigest.getInstance("SHA-256");
    }

    public static void main(String[] args) throws Exception {
        new DistributionTextProbe().report("host", CatalogRepository.bundled());
        for (String path : args) {
            new DistributionTextProbe().report(path, CatalogRepository.directory(Path.of(path)));
        }
    }

    private void report(String name, CatalogRepository catalog) {
        var requests = new LinkedHashSet<String>();
        for (UiLanguage language : catalog.languages()) {
            add(language.toString());
            requests.add(language.tag());
        }
        requests.addAll(REGIONS);
        var ids = catalog.ids().stream().sorted().toList();
        for (String id : ids) {
            add(id);
            add(catalog.sourceHash(id));
        }
        for (String tag : requests) {
            LocaleView view = catalog.view(tag, 0);
            add(tag);
            add(view.locale().toLanguageTag());
            for (String id : ids) {
                var contract = catalog.contract(id);
                if (contract.isEmpty()) {
                    add(view.text(id));
                    renders++;
                    continue;
                }
                int samples = contract.containsValue(CatalogPattern.Kind.NUMBER) ? COUNTS.size() : 2;
                for (int i = 0; i < samples; i++) {
                    Map<String, Object> values = new TreeMap<>();
                    for (var entry : contract.entrySet()) {
                        values.put(entry.getKey(), entry.getValue() == CatalogPattern.Kind.NUMBER
                                ? COUNTS.get(i) : i % 2 == 0 ? "Sonic" : "سلام world");
                    }
                    add(view.text(id, values));
                    renders++;
                }
            }
        }
        System.out.printf("%s %d ids %d locale requests %d renders %s%n",
                name, ids.size(), requests.size(), renders, HexFormat.of().formatHex(digest.digest()));
    }

    // Prefix each string with its byte length so adjacent messages cannot run together.
    private void add(String value) {
        byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
        digest.update(ByteBuffer.allocate(Integer.BYTES).putInt(bytes.length).array());
        digest.update(bytes);
    }
}
