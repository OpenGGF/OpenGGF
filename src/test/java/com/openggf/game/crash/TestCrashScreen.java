package com.openggf.game.crash;

import com.openggf.InputBindingFactory;
import com.openggf.control.GamepadStateSource;
import com.openggf.control.InputHandler;
import com.openggf.control.MenuInput;
import com.openggf.game.MenuChrome;
import com.openggf.graphics.PixelFont;
import com.openggf.i18n.UiMessages;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.glfw.GLFW.*;

class TestCrashScreen {
    private static final class Host implements CrashScreen.Host {
        boolean browser = true;
        boolean clipboard = true;
        final List<String> opened = new ArrayList<>();
        final List<String> copied = new ArrayList<>();
        int returns;

        public boolean openIssue(String query) { opened.add(query); return browser; }
        public boolean copy(String text) { copied.add(text); return clipboard; }
        public void returnToGames() { returns++; }
    }

    private static CrashScreen screen(Host host, Optional<Path> file) {
        var failure = new IllegalStateException("no keyframe");
        failure.setStackTrace(new StackTraceElement[] {
                new StackTraceElement("com.openggf.game.rewind.RewindController", "seekTo", "RewindController.java", 410)});
        var report = new CrashReport(FaultKind.classify(failure), failure, Instant.EPOCH,
                List.of(new CrashReport.Field("Version", "test")), List.of(new CrashReport.Field("Game", "s3k")), "");
        return new CrashScreen(report, file, host);
    }

    @Test
    void reportOpensTheFilledFormAndNamesTheSavedFile() {
        var host = new Host();
        var screen = screen(host, Optional.of(Path.of("/games/crash-reports/crash-1.txt")));
        assertEquals(CrashScreen.Choice.REPORT, screen.selected());
        screen.run(CrashScreen.Choice.REPORT);
        assertEquals(1, host.opened.size());
        assertTrue(host.opened.getFirst().contains("template=crash.yml"));
        assertTrue(host.opened.getFirst().contains("report-file=crash-1.txt"));
        assertEquals(UiMessages.text("crash.status.opened"), screen.status());
    }

    @Test
    void withoutABrowserTheFormLinkGoesOnTheClipboard() {
        var host = new Host();
        host.browser = false;
        var screen = screen(host, Optional.empty());
        screen.run(CrashScreen.Choice.REPORT);
        assertTrue(host.copied.getFirst().startsWith("https://" + CrashIssueLink.FORM + "?template=crash.yml"));
        assertEquals(UiMessages.text("crash.status.link_copied"), screen.status());
        host.clipboard = false;
        screen.run(CrashScreen.Choice.REPORT);
        assertEquals(UiMessages.text("crash.status.unavailable"), screen.status());
    }

    @Test
    void copyPutsTheWholeReportOnTheClipboard() {
        var host = new Host();
        var screen = screen(host, Optional.empty());
        screen.run(CrashScreen.Choice.COPY);
        assertEquals(screen.report().fullText(), host.copied.getFirst());
        assertEquals(UiMessages.text("crash.status.copied"), screen.status());
        host.clipboard = false;
        screen.run(CrashScreen.Choice.COPY);
        assertEquals(UiMessages.text("crash.status.copy_failed"), screen.status());
    }

    @Test
    void detailsListEveryFactAndTheFullTrace() {
        var screen = screen(new Host(), Optional.empty());
        var content = screen.detailsContent();
        assertEquals(UiMessages.text("crash.headline.rewind"), content.result());
        assertEquals(UiMessages.text("crash.meaning_unsaved"), content.meaning());
        var labels = content.sections().stream().flatMap(s -> s.rows().stream()).map(r -> r.label()).toList();
        assertTrue(labels.containsAll(List.of("Game", "Version", UiMessages.text("crash.field.error"))), labels.toString());
        assertTrue(content.more().contains("RewindController.seekTo(RewindController.java:410)"));
        screen.run(CrashScreen.Choice.DETAILS);
        assertTrue(screen.detailsOpen());
    }

    @Test
    void returnToGamesHandsBackToTheHost() {
        var host = new Host();
        screen(host, Optional.empty()).run(CrashScreen.Choice.RETURN);
        assertEquals(1, host.returns);
    }

    @Test
    void everyActionDrawsInFullInEveryLanguage() {
        String before = UiMessages.locale().toLanguageTag();
        try {
            for (var language : UiMessages.languages()) {
                UiMessages.selectLanguage(language.tag());
                var screen = screen(new Host(), Optional.of(Path.of("crash-reports", "crash-1.txt")));
                for (int width : new int[]{320, 352, 400, 640}) {
                    var font = new TextCapture();
                    screen.render(font, width);
                    assertTrue(font.drawn.contains(UiMessages.text("crash.field.error")), language.tag() + " at " + width);
                    var buttons = screen.buttons();
                    assertEquals(4, buttons.size());
                    for (var button : buttons) {
                        String label = UiMessages.text("crash.action."
                                + button.choice().name().toLowerCase(java.util.Locale.ROOT));
                        String context = language.tag() + " at " + width + ": " + label;
                        assertTrue(font.drawn.contains(label), context);
                        assertTrue(button.width() >= MenuChrome.compactWidth(label) + 8, context);
                        assertTrue(button.x() >= 8 && button.x() + button.width() <= width - 8, context);
                        assertTrue(button.y() >= screen.artBox().y() + screen.artBox().height() + 4, context);
                        assertTrue(button.y() + MenuChrome.compactLineHeight() + 4 < MenuChrome.FOOTER_Y, context);
                    }
                    for (int i : new int[]{0, 2}) {
                        var first = buttons.get(i);
                        var second = buttons.get(i + 1);
                        assertEquals(first.y(), second.y());
                        assertTrue(first.x() + first.width() + 4 <= second.x());
                    }
                }
                assertTrue(screen.qrCode().scale(screen.artBox().width()) >= CrashQrCode.MIN_SCALE, language.tag());
            }
        } finally {
            UiMessages.selectLanguage(before);
        }
    }

    @Test
    void aShortPathStillAppearsOnThePage() {
        var font = new TextCapture();
        screen(new Host(), Optional.of(Path.of("reports", "crash.txt"))).render(font, 400);
        assertTrue(font.drawn.contains(Path.of("reports", "crash.txt").toString()));
    }

    @Test
    void aReportNameCanWrapOverTwoLinesAtMinimumWidth() {
        var font = new TextCapture();
        var file = Path.of("crash-reports", "crash-20261227-123056-450.txt");
        screen(new Host(), Optional.of(file)).render(font, 320);
        assertTrue(String.join("", font.drawn).replace('\\', '/').contains(CrashScreen.shortLocation(file)));
    }

    private static final class TextCapture extends PixelFont {
        private final List<String> drawn = new ArrayList<>();

        @Override public void drawText(String text, float x, float y, float scale, float r, float g, float b, float a) {
            drawn.add(text);
        }
    }

    @Test
    void keyboardPadAndTapUseTheDrawnRows() {
        Host host = new Host();
        var screen = screen(host, Optional.empty());
        var pad = new boolean[GLFW_GAMEPAD_BUTTON_LAST + 1];
        var input = new InputHandler(InputBindingFactory.standaloneSupplier(),
                () -> List.of(GamepadStateSource.DeviceState.connected(1, "pad", pad, 0f, 0f)));
        screen.render(new TextCapture(), 400);
        input.handleKeyEvent(GLFW_KEY_RIGHT, GLFW_PRESS);
        input.refreshLogicalSnapshot();
        screen.update(input);
        input.update();
        assertEquals(CrashScreen.Choice.COPY, screen.selected());
        input.handleKeyEvent(GLFW_KEY_RIGHT, GLFW_RELEASE);
        pad[GLFW_GAMEPAD_BUTTON_DPAD_DOWN] = true;
        input.refreshLogicalSnapshot();
        screen.update(input);
        input.update();
        assertEquals(CrashScreen.Choice.RETURN, screen.selected());
        pad[GLFW_GAMEPAD_BUTTON_DPAD_DOWN] = false;
        input.refreshLogicalSnapshot();
        var details = screen.buttons().get(2);
        screen.update(input, new MenuInput.Pointer(details.x() + 2, details.y() + 5, true, true, false, 0));
        assertTrue(screen.detailsOpen());
        assertEquals(0, host.returns);
    }

    @Test
    void thePictureIsReachableFromEitherEdgeAndTurnsIntoTheFormsQrCode() {
        var screen = screen(new Host(), Optional.empty());
        screen.across(-1);
        assertTrue(screen.pictureFocused());
        screen.across(1);
        assertFalse(screen.pictureFocused());
        assertEquals(CrashScreen.Choice.REPORT, screen.selected());
        screen.across(1);
        assertEquals(CrashScreen.Choice.COPY, screen.selected());
        screen.across(1);
        assertTrue(screen.pictureFocused(), "across wraps from the right column to the picture");
        screen.across(-1);
        assertEquals(CrashScreen.Choice.COPY, screen.selected());

        assertFalse(screen.showingQr());
        screen.toggleQr();
        assertTrue(screen.showingQr());
        CrashQrCode code = screen.qrCode();
        assertTrue(code.address().startsWith("https://" + CrashIssueLink.FORM + "?template=crash.yml&title="),
                code.address());
        assertTrue(code.address().contains("RewindController.seekTo"), code.address());
        assertTrue(code.scale(CrashScreen.ART_SIZE) >= CrashQrCode.MIN_SCALE);
        screen.toggleQr();
        assertFalse(screen.showingQr());
    }

    @Test
    void aTitleTooLongForTheBoxFallsBackToTheBareForm() {
        var failure = new IllegalStateException("x");
        String longName = "com.openggf.game.rewind." + "VeryLongClassName".repeat(12);
        failure.setStackTrace(new StackTraceElement[] {new StackTraceElement(longName, "seekTo", "A.java", 1)});
        var report = new CrashReport(FaultKind.classify(failure), failure, Instant.EPOCH,
                List.of(new CrashReport.Field("Version", "test")), List.of(), "");
        CrashQrCode code = CrashQrCode.of(report, CrashScreen.ART_SIZE);
        assertEquals("https://" + CrashIssueLink.FORM + "?template=crash.yml", code.address());
        assertTrue(code.scale(CrashScreen.ART_SIZE) >= CrashQrCode.MIN_SCALE);
    }
}
