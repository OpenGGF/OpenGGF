package com.openggf.game;

import com.openggf.i18n.UiMessages;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;

/** One curated roster for the flight and the accessible, untimed reader. */
final class HubCredits {
    private HubCredits() { }

    record Entry(String id, String name, String sectionKey, String roleKey) {
        String role() { return UiMessages.text(roleKey); }
    }

    static final List<Entry> ROSTER = load();

    private static List<Entry> load() {
        try (var in = HubCredits.class.getResourceAsStream("/titlescreen/credits.tsv")) {
            if (in == null) throw new IllegalStateException("Missing hub credits");
            var entries = new ArrayList<Entry>();
            for (String line : new String(in.readAllBytes(), StandardCharsets.UTF_8).split("\\R")) {
                if (line.isBlank() || line.startsWith("#")) continue;
                String[] fields = line.split("\\t");
                if (fields.length != 4) throw new IllegalStateException("Invalid credit " + line);
                entries.add(new Entry(fields[0], fields[1], "credits.section." + fields[2], "credits.role." + fields[3]));
            }
            return List.copyOf(entries);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static MenuDetailsScreen.Content content() {
        var groups = new LinkedHashMap<String, List<MenuDetailsScreen.Row>>();
        for (Entry entry : ROSTER) {
            groups.computeIfAbsent(entry.sectionKey(), key -> new ArrayList<>())
                    .add(new MenuDetailsScreen.Row(entry.name(), entry.role()));
        }
        var sections = new ArrayList<MenuDetailsScreen.Section>();
        groups.forEach((key, rows) -> sections.add(new MenuDetailsScreen.Section(UiMessages.text(key), rows, false)));
        return new MenuDetailsScreen.Content(UiMessages.text("credits.title"), "", "",
                MenuDetailsScreen.Tone.INFO, sections, "", List.of(), "");
    }
}
