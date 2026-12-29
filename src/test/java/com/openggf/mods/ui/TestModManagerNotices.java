package com.openggf.mods.ui;

import com.openggf.graphics.text.HostTextContext;
import com.openggf.i18n.UiMessages;
import com.openggf.mods.EffectiveModCatalog;
import com.openggf.mods.ModCatalog;
import com.openggf.mods.ModCompatibilityDiagnostic;
import com.openggf.mods.ModFinding;
import com.openggf.mods.ModFindingSeverity;
import com.openggf.mods.ModRuntimeFindingStore;
import com.openggf.mods.ModState;
import com.openggf.mods.ModStateStore;
import com.openggf.mods.PendingModStateEditor;
import com.openggf.mods.ui.ModManagerScreen.Hint;
import com.openggf.mods.ui.ModManagerScreen.MenuInput;
import com.openggf.mods.ui.ModManagerScreen.ReadingStyle;
import com.openggf.mods.ui.ModManagerScreen.Tone;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.*;

class TestModManagerNotices {
    @TempDir Path temp;
    private final ModCatalog catalog = new ModCatalog(List.of(
            TestModManagerScreen.descriptor("pack-one", "One", List.of(), List.of())), EffectiveModCatalog.EMPTY);
    private final ModRuntimeFindingStore findings = new ModRuntimeFindingStore();
    private final Page page = new Page();

    @Test
    void scrollingSharesTheLayoutAndReopeningStartsFreshEvenOnAFixedLaunch() {
        var editor = PendingModStateEditor.readOnly(ModState.EMPTY, catalog.scanned());
        findings.replaceOwner("missing", List.of(new ModFinding(ModFindingSeverity.ERROR, "LOST",
                "e\u0301".repeat(610) + " TAIL", null)));
        var screen = open(editor);
        assertTrue(page.text().contains("Mods are fixed for this launch"));
        assertTrue(page.measures > 0);
        int measured = page.measures;
        var first = List.copyOf(page.rows);
        screen.update(MenuInput.NEUTRAL);
        screen.render();
        assertEquals(first, page.rows);
        press(screen, new MenuInput() { @Override public int wheel() { return -1; } });
        screen.render();
        assertEquals(1, page.offset);
        for (int i = 0; i < 3; i++) {
            press(screen, RIGHT);
            screen.render();
            assertFalse(page.rows.stream().anyMatch(row -> row.value().startsWith("\u0301")));
        }
        assertEquals(page.total - page.rows.size(), page.offset);
        assertTrue(page.text().endsWith("TAIL"));
        assertEquals(measured, page.measures, "neither scrolling nor drawing remeasures unchanged notices");
        press(screen, ACCEPT);
        assertFalse(screen.consumeActivationRequested());
        assertFalse(editor.dirty());
        press(screen, new MenuInput() { @Override public boolean pointerClick() { return true; } });
        press(screen, ACCEPT);
        screen.render();
        assertEquals(first, page.rows);
        assertEquals(0, page.offset);
        assertTrue(page.measures > measured, "the old layout must leave with its reader");
    }

    @Test
    void ownerReplacementsAndReorderingChangeThePageEvenAtTheSameCount() {
        var first = new ModFinding(ModFindingSeverity.INFO, "NOTE", "First", null);
        var other = new ModFinding(ModFindingSeverity.WARNING, "NOTE", "Other", null);
        findings.replaceOwner("pack-one", List.of(first));
        findings.replaceOwner("lost", List.of(first));
        findings.replaceOwner("gone", List.of(other));
        var screen = open(editable());
        assertEquals(2, page.rows.size());
        assertEquals(Tone.INFO, page.rows.getFirst().tone());
        var changed = new ModFinding(ModFindingSeverity.ERROR, "NOTE", "Changed", null);
        findings.upsertOwnerFinding("lost", changed);
        screen.render();
        assertEquals(Tone.ERROR, page.rows.getFirst().tone());
        assertTrue(page.rows.getFirst().value().endsWith("Changed"));
        findings.replaceOwner("lost", List.of());
        findings.replaceOwner("lost", List.of(changed));
        screen.render();
        assertEquals(Tone.WARNING, page.rows.getFirst().tone());
        assertTrue(page.rows.getFirst().value().endsWith("Other"));
    }

    @Test
    void anUpsertRefreshesEvidenceButUnchangedVisibleReportsKeepTheirLayout() {
        findings.upsertCompatibility("scanner", report("original"));
        var screen = open(editable());
        assertTrue(page.text().contains("original"));
        int measured = page.measures;
        findings.upsertOwnerFinding("pack-one", new ModFinding(ModFindingSeverity.INFO, "NOTE", "Local", null));
        findings.upsertCompatibility("scanner", report("original"));
        screen.render();
        assertEquals(measured, page.measures, "only the installed mod's own details changed");

        findings.upsertCompatibility("scanner", report("revised"));
        screen.render();
        assertTrue(page.text().contains("revised"));
        assertFalse(page.text().contains("original"));
    }

    @Test
    void evidenceContextAndDraftRemainLiveAcrossDuplicateReportsAndWithdrawal() {
        var editor = editable();
        findings.beginCompatibilityContext("old-context");
        findings.replaceCompatibility("first", List.of(report("shared")));
        findings.replaceCompatibility("second", List.of(report("previous")));
        var screen = open(editor);
        assertEquals(1, page.rows.stream().filter(row -> row.style() == ReadingStyle.FINDING).count());
        assertTrue(page.text().contains("previous"));
        findings.replaceCompatibility("second", List.of(report("replacement")));
        screen.render();
        assertTrue(page.text().contains("shared") && page.text().contains("replacement"));
        assertFalse(page.text().contains("previous"));
        findings.beginCompatibilityContext("new-context");
        findings.replaceCompatibility("first", List.of(report("shared")));
        findings.replaceCompatibility("second", List.of(report("replacement")));
        screen.render();
        assertTrue(page.text().contains("new-context"));
        editor.enable("pack-one");
        screen.render();
        assertTrue(page.text().contains("Changes await Apply"));
        editor.resetToStartup();
        findings.replaceCompatibility("first", List.of(report("long evidence ".repeat(100))));
        press(screen, RIGHT);
        int measured = page.measures;
        screen.render();
        assertTrue(page.offset > 0, "scrolling sees the longer report before the next draw");
        assertEquals(measured, page.measures);
        findings.beginCompatibilityContext("empty");
        screen.render();
        assertEquals(0, page.offset);
        assertEquals("No notices. Apply reloads mods at title.", page.text());
    }

    @Test
    void retryUpdatesTheStatusFailureAndFooterWithoutLeavingNotices() throws Exception {
        var root = Files.writeString(temp.resolve("mods"), "occupied");
        var screen = open(editable());
        screen.activationFailed("broken jar");
        screen.render();
        assertTrue(page.text().contains("Reload failed: broken jar"));
        assertTrue(page.hints.stream().anyMatch(hint -> hint.label().equals("RETRY APPLY")));
        press(screen, ACCEPT);
        screen.render();
        assertTrue(page.text().contains("Save failed:"));
        assertFalse(screen.consumeActivationRequested());
        Files.delete(root);
        press(screen, ACCEPT);
        screen.render();
        assertTrue(screen.consumeActivationRequested());
        assertEquals("Saved. Reloading mods", page.text());
        assertFalse(page.hints.stream().anyMatch(hint -> hint.label().equals("RETRY APPLY")));
    }

    @Test
    void fontMetricsAndTranslationsCanChangeIndependently() {
        var language = UiMessages.locale().toLanguageTag();
        var host = HostTextContext.current();
        try {
            UiMessages.selectLanguage("en");
            findings.replaceCompatibility("first", List.of(report("full evidence ".repeat(10))));
            var screen = open(editable());
            int measured = page.measures;
            HostTextContext.activate(Locale.FRENCH);
            screen.render();
            assertTrue(page.measures > measured);
            assertTrue(page.text().contains("Verified blocker"));
            UiMessages.selectLanguage("fr");
            screen.render();
            assertTrue(page.text().contains(UiMessages.text("menu.mods.ui.verified_blocker")));
            assertEquals(Tone.ERROR, page.rows.getFirst().tone());
            int original = page.total;
            page.cell = 12;
            screen.render();
            assertTrue(page.total > original);
        } finally {
            UiMessages.selectLanguage(language);
            HostTextContext.activate(host);
        }
    }

    private static ModCompatibilityDiagnostic report(String evidence) {
        return new ModCompatibilityDiagnostic(ModCompatibilityDiagnostic.Level.VERIFIED_BLOCKER,
                "BLOCKED", "target", List.of("pack-one"), "Unavailable", List.of(evidence));
    }

    private PendingModStateEditor editable() {
        return new PendingModStateEditor(ModState.EMPTY, catalog.scanned(), new ModStateStore(temp.resolve("mods")));
    }

    private static final MenuInput RIGHT = new MenuInput() { @Override public boolean menuRight() { return true; } };
    private static final MenuInput ACCEPT = new MenuInput() { @Override public boolean menuAccept() { return true; } };

    private ModManagerScreen open(PendingModStateEditor editor) {
        var screen = new ModManagerScreen(catalog, editor, findings, page);
        press(screen, RIGHT); // Actions
        if (editor.editable()) press(screen, RIGHT); // Order
        press(screen, RIGHT); // Notices
        press(screen, ACCEPT);
        screen.render();
        return screen;
    }

    private static void press(ModManagerScreen screen, MenuInput action) {
        screen.update(action);
        screen.update(MenuInput.NEUTRAL);
    }

    private record Row(String value, ReadingStyle style, Tone tone) { }

    private static final class Page implements ModManagerScreen.TextSink {
        final List<Row> rows = new ArrayList<>();
        List<Hint> hints;
        int measures, offset, total, cell = 6;

        String text() { return String.join(" ", rows.stream().map(Row::value).toList()); }
        @Override public void begin() { rows.clear(); }
        @Override public void end() { }
        @Override public void draw(String text, int x, int y, float scale, float r, float g, float b, float a) { }
        @Override public long widthRevision() { return cell; }
        @Override public int width(String value, float scale) { measures++; return value.length() * cell; }
        @Override public void readingLine(String value, int x, int y, ReadingStyle style, Tone tone) {
            rows.add(new Row(value, style, tone));
        }
        @Override public void scrollbar(int x, int top, int height, int first, int visible, int total) {
            offset = first;
            this.total = total;
        }
        @Override public void footer(List<Hint> hints, boolean controller) { this.hints = hints; }
    }
}
