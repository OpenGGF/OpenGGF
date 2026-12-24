package com.openggf.tools.modsdk;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/** What {@code import-air} did with every part of a mod, for the console and for IMPORT.md. */
final class AirImportReport {
    enum Fate {
        CARRIED("Carried over"),
        /** The author has to replace it, or describe the mod without it. */
        MISSING("Missing"),
        /** Nothing is lost in OpenGGF by leaving it behind. */
        LEFT_OUT("Left out");

        final String title;
        Fate(String title) { this.title = title; }
    }

    /** {@code kind} is a singular noun; {@code detail} says which parts, or why. */
    private record Part(Fate fate, int count, String kind, String detail) { }

    private final List<Part> parts = new ArrayList<>();
    private final List<String> checks = new ArrayList<>();

    void add(Fate fate, int count, String kind, String detail) {
        if (count > 0) parts.add(new Part(fate, count, kind, detail));
    }

    /** Something the author has to look at before sharing the result. */
    void check(String advice) { checks.add(advice); }

    List<String> checks() { return checks; }

    boolean any(Fate fate) { return parts.stream().anyMatch(part -> part.fate == fate); }

    /** For example {@code 12 music tracks, 1 SEGA chant}. */
    String summary(Fate fate) {
        return byKind(fate).entrySet().stream()
                .map(kind -> counted(kind.getValue().stream().mapToInt(Part::count).sum(), kind.getKey()))
                .collect(Collectors.joining(", "));
    }

    static String counted(int count, String kind) { return count + " " + kind + (count == 1 ? "" : "s"); }

    /** Names in code style, cut short when there are many. */
    static String names(List<String> names) {
        int shown = names.size() <= 12 ? names.size() : 10;
        return names.stream().limit(shown).map(name -> "`" + name + "`").collect(Collectors.joining(", "))
                + (shown < names.size() ? " and " + (names.size() - shown) + " more" : "");
    }

    /** Every part that shares this fate, as a Markdown list. */
    String list(Fate fate) {
        var text = new StringBuilder();
        byKind(fate).forEach((kind, members) -> {
            text.append("- ").append(counted(members.stream().mapToInt(Part::count).sum(), kind));
            if (members.size() == 1) text.append(": ").append(sentence(members.getFirst().detail)).append('\n');
            else {
                text.append('\n');
                members.forEach(part -> text.append("  - ").append(sentence(part.detail)).append('\n'));
            }
        });
        return text.toString();
    }

    String markdown() {
        var text = new StringBuilder();
        for (Fate fate : Fate.values()) if (any(fate)) text.append("\n## ").append(fate.title).append("\n\n").append(list(fate));
        return text.toString();
    }

    private static String sentence(String detail) { return detail.endsWith(".") ? detail : detail + "."; }

    private Map<String, List<Part>> byKind(Fate fate) {
        return parts.stream().filter(part -> part.fate == fate)
                .collect(Collectors.groupingBy(Part::kind, LinkedHashMap::new, Collectors.toList()));
    }
}
