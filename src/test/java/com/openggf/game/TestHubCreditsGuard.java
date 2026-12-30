package com.openggf.game;

import com.openggf.i18n.UiMessages;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

/** Review a new contributor or a new kind of table when CREDITS.md changes. */
@Isolated
class TestHubCreditsGuard {
    private static final Pattern BOLD = Pattern.compile("\\*\\*([^*]+)\\*\\*");
    private static final Map<String, List<String>> SHARED_OR_ALIASED = Map.of(
            "Jarek Burczynski, Tatsuyuki Satoh (MAME)", List.of("Jarek Burczynski", "Tatsuyuki Satoh"),
            "Nemesis, Sauraen", List.of("Nemesis", "Sauraen"),
            "Silicon Pr0n (digshadow); Matthew Gambrell, Olli Niemitalo",
                    List.of("Silicon Pr0n (digshadow)", "Matthew Gambrell", "Olli Niemitalo"),
            "Simon Howard and the Chocolate Doom contributors", List.of("Simon Howard", "Chocolate Doom contributors"),
            "Devon (DevonArtmeier)", List.of("DevonArtmeier"),
            "MAME (Olivier Galibert, Aaron Giles; David Haywood)",
                    List.of("Olivier Galibert", "Aaron Giles", "David Haywood"));

    @Test void oneTargetPerContributorWithExplicitNonContributorTables() throws Exception {
        var names = new ArrayList<String>();
        var excluded = new TreeMap<String, List<String>>();
        String table = null;
        for (String line : Files.readAllLines(Path.of("CREDITS.md"))) {
            if (!line.startsWith("|")) {
                table = null;
                if (line.startsWith("Created by ") || line.startsWith("- **")) {
                    BOLD.matcher(line).results().forEach(match -> names.add(match.group(1)));
                } else if (line.startsWith("Special thanks to ")) {
                    // Only the linked person's name, not the following bold usage figures.
                    names.add(line.substring(line.indexOf('[') + 1, line.indexOf(']')));
                }
                continue;
            }
            String cell = line.split("\\|", 3)[1].strip();
            if (table == null) { table = cell; continue; }
            if (cell.matches("[-:]+")) continue;
            if (table.equals("Contributor")) {
                String name = cell.replace("**", "");
                names.addAll(SHARED_OR_ALIASED.getOrDefault(name, List.of(name)));
            } else {
                var bold = BOLD.matcher(cell);
                excluded.computeIfAbsent(table, ignored -> new ArrayList<>())
                        .add(bold.find() ? bold.group(1) : cell.replace("`", ""));
            }
        }
        // libvgm and MAME Team are credited contributors in the audio table.
        // Dependency inventories, tool listings, class provenance and usage totals are not targets.
        assertEquals(Map.of(
                "Library", List.of("LWJGL 3", "FreeType", "HarfBuzz", "ICU4J", "QR Code generator library",
                        "Jackson", "Apache Commons Lang", "JUnit 5 (Jupiter)", "Mockito", "ArchUnit", "SLF4J"),
                "Project", List.of("BizHawk", "TASVideos", "Genesis Plus GX"),
                "Engine class", List.of("Ym2612Chip", "nuked.NukedOpn2", "FastYm2612Chip / fast.FastYm2612Dsp",
                        "PsgChip", "BlipDeltaBuffer", "BlipResampler"),
                "Usage category", List.of("Cached input", "Uncached input", "Output (including reasoning)", "Total processed")
        ), excluded);
        var roster = HubCredits.ROSTER;
        var rosterNames = roster.stream().map(HubCredits.Entry::name).toList();
        assertFalse(roster.isEmpty());
        assertEquals(new HashSet<>(names), new HashSet<>(rosterNames));
        assertEquals(roster.size(), new HashSet<>(rosterNames).size(), "each person flies exactly once");
        assertEquals(roster.size(), roster.stream().map(HubCredits.Entry::id).distinct().count());
        assertTrue(roster.stream().allMatch(entry -> entry.id().matches("[a-z0-9-]+")));
        assertEquals(rosterNames, HubCredits.content().sections().stream().flatMap(section -> section.rows().stream())
                .map(MenuDetailsScreen.Row::label).toList(), "the full reader follows the same roster");
        assertEquals(Set.of("jamesj999", "flamewing", "clownacy", "MainMemory", "MarkeyJester", "Linncaki",
                "Xenowhirl", "Nemesis", "DevonArtmeier", "Sonic Retro"), names.stream()
                .collect(Collectors.groupingBy(name -> name, Collectors.counting())).entrySet().stream()
                .filter(entry -> entry.getValue() > 1).map(Map.Entry::getKey).collect(Collectors.toSet()));
    }

    @Test void theReaderAndShowcaseResolveAllDynamicMessagesAtNativeWidth() {
        String before = UiMessages.locale().toLanguageTag();
        var overflow = new ArrayList<String>();
        try {
            for (var language : UiMessages.languages()) {
                UiMessages.selectLanguage(language.tag());
                var hints = CreditsFlightRenderer.hints(null, 320, false);
                for (int tick : new int[]{0, 120, 240}) {
                    var layout = MenuChrome.footerLayout(320, null, hints, tick);
                    assertTrue(layout.targets().stream().anyMatch(target -> target.hint().key().equals("F1")),
                            language.tag() + " must keep Read credits visible at every footer page");
                }
                for (var entry : HubCredits.ROSTER) {
                    assertFalse(UiMessages.text(entry.sectionKey()).isBlank(), entry.sectionKey());
                    assertFalse(entry.role().isBlank(), entry.roleKey());
                    assertTrue(MenuChrome.labelWidth(entry.name()) <= 304, entry.name());
                    int width = MenuChrome.compactWidth(entry.role());
                    if (width > 304) overflow.add(language.tag() + " " + entry.roleKey() + " " + width);
                }
            }
        } finally {
            UiMessages.selectLanguage(before);
        }
        assertEquals(List.of(), overflow, "roles need to fit with an eight-pixel margin");
    }
}
