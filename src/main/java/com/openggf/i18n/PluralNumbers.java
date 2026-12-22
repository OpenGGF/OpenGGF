package com.openggf.i18n;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.ibm.icu.text.MessagePattern;
import com.ibm.icu.text.MessagePattern.ArgType;
import com.ibm.icu.text.MessagePattern.Part;
import com.ibm.icu.text.PluralRules;
import com.ibm.icu.util.ULocale;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Authoring check for translated plurals that would tell the player the wrong number. */
final class PluralNumbers {
    private PluralNumbers() { }

    /** {@link #hidden(String, String)} for every translation under {@code root}. */
    static List<String> hidden(Path root) throws IOException {
        List<String> problems = new ArrayList<>();
        Path locales = root.resolve("locales");
        if (!Files.isDirectory(locales)) return problems;
        List<Path> catalogs;
        try (var files = Files.list(locales)) {
            catalogs = files.filter(p -> p.toString().endsWith(".arb")).sorted().toList();
        }
        for (Path path : catalogs) {
            var document = new ObjectMapper().readTree(path.toFile());
            String tag = document.path("@@locale").asText();
            document.fields().forEachRemaining(entry -> {
                if (entry.getKey().startsWith("@")) return;
                for (String problem : hidden(tag, entry.getValue().asText()))
                    problems.add(path + ": " + entry.getKey() + ": " + problem);
            });
        }
        return problems;
    }

    /**
     * Plural branches that serve several numbers without saying which. "one" is not only the number 1: it
     * also takes 0 in French, Brazilian Portuguese, Hindi and Bengali, and 21, 31, 101 in Russian, so
     * {@code one {a ring}} tells a player with no rings that they have one. Print {@code #} there, or give
     * the exact number its own {@code =1} branch. Messages whose "other" form prints no number are exempt.
     */
    static List<String> hidden(String tag, String pattern) {
        MessagePattern parsed = new MessagePattern(pattern);
        List<String> problems = new ArrayList<>();
        for (int i = 0; i < parsed.countParts(); i++) {
            if (parsed.getPart(i).getType() != Part.Type.ARG_START || parsed.getPart(i).getArgType() != ArgType.PLURAL) continue;
            String name = parsed.getSubstring(parsed.getPart(i + 1));
            Map<String, Boolean> printed = new LinkedHashMap<>();
            Set<Double> exact = new HashSet<>();
            String branch = null;
            for (int j = i + 2, end = parsed.getLimitPartIndex(i); j < end; j++) {
                Part part = parsed.getPart(j);
                if (part.getType() == Part.Type.ARG_SELECTOR) branch = parsed.getSubstring(part);
                else if (part.getType().hasNumericValue() && branch != null) exact.add(parsed.getNumericValue(part));
                else if (part.getType() == Part.Type.MSG_START) {
                    printed.put(branch, prints(parsed, j, name));
                    j = parsed.getLimitPartIndex(j);
                }
            }
            if (!printed.getOrDefault("other", false)) continue;
            PluralRules rules = PluralRules.forLocale(ULocale.forLanguageTag(tag));
            for (var choice : printed.entrySet()) {
                if (choice.getValue() || choice.getKey().startsWith("=")) continue;
                List<Integer> served = new ArrayList<>();
                for (int number = 0; number <= 200 && served.size() < 4; number++)
                    if (!exact.contains((double) number) && rules.select(number).equals(choice.getKey())) served.add(number);
                if (served.size() > 1) problems.add("\"" + choice.getKey() + "\" of " + name
                        + " serves " + served + " but prints no number");
            }
        }
        return problems;
    }

    /** Whether the branch message starting at part {@code start} prints {@code name}, as {@code #} or by name. */
    private static boolean prints(MessagePattern parsed, int start, String name) {
        int inner = start; // "#" inside a nested plural prints that plural's own number
        for (int i = start + 1, end = parsed.getLimitPartIndex(start); i < end; i++) {
            Part part = parsed.getPart(i);
            if (part.getType() == Part.Type.REPLACE_NUMBER && i > inner) return true;
            if (part.getType() == Part.Type.ARG_NAME && parsed.getSubstring(part).equals(name)) return true;
            if (part.getType() == Part.Type.ARG_START && part.getArgType().hasPluralStyle())
                inner = Math.max(inner, parsed.getLimitPartIndex(i));
        }
        return false;
    }
}
