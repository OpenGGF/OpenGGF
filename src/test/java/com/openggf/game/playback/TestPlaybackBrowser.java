package com.openggf.game.playback;

import com.openggf.control.InputActionMasks;
import com.openggf.control.InputHandler;
import com.openggf.control.LogicalInputSnapshot;
import com.openggf.control.PlayerInputState;
import com.openggf.game.recording.*;
import com.openggf.game.save.SelectedTeam;
import com.openggf.graphics.PixelFont;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.testmode.TraceLaunchStatus;
import com.openggf.testmode.TraceRunFailureStatus;
import com.openggf.trace.TraceFixtures;
import com.openggf.trace.catalog.TraceEntry;
import com.openggf.version.BuildIdentity;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.glfw.GLFW.*;
import static org.mockito.Mockito.mock;

class TestPlaybackBrowser {
    @BeforeEach @AfterEach
    void clearFailures() {
        TraceLaunchStatus.clear();
        TraceRunFailureStatus.clear();
    }

    @Test
    void nativeRecordingAndTraceUseOneListAndSelectionSurvivesDetails() {
        var recording = recording("s1");
        var trace = trace("s1", "trace");
        var browser = browser(List.of(recording, trace), "s1", false, null, new AtomicInteger());
        assertSame(recording, browser.selectedEntry());
        press(browser, GLFW_KEY_DOWN);
        assertSame(trace, browser.selectedEntry());
        press(browser, GLFW_KEY_F1);
        press(browser, GLFW_KEY_ESCAPE);
        assertSame(trace, browser.selectedEntry());
        assertEquals(PlaybackBrowser.Result.NONE, browser.consumeResult());
    }

    @Test
    void gameAndKindFiltersCanBeChangedWithControllerDirections() {
        var s1 = recording("s1");
        var s2 = trace("s2", "trace");
        var browser = browser(List.of(s1, s2), "s1", false, null, new AtomicInteger());
        controller(browser, AbstractPlayableSprite.INPUT_UP, 0);
        controller(browser, AbstractPlayableSprite.INPUT_UP, 0);
        controller(browser, AbstractPlayableSprite.INPUT_RIGHT, 0);
        controller(browser, AbstractPlayableSprite.INPUT_DOWN, 0);
        controller(browser, AbstractPlayableSprite.INPUT_DOWN, 0);
        assertSame(s2, browser.selectedEntry());
        controller(browser, AbstractPlayableSprite.INPUT_UP, 0);
        controller(browser, AbstractPlayableSprite.INPUT_RIGHT, 0);
        assertNull(browser.selectedEntry(), "The selected game has no engine recordings");
        controller(browser, AbstractPlayableSprite.INPUT_RIGHT, 0);
        assertSame(s2, browser.selectedEntry());
    }

    @Test
    void automaticTestModeCannotChangeIntoNativeOrBareMovieLaunches() {
        var trace = trace("s1", "trace");
        var browser = browser(List.of(recording("s1"), trace, new PlaybackEntry.Movie(Path.of("raw.bk2"), 10, null)),
                "", true, null, new AtomicInteger());
        assertSame(trace, browser.selectedEntry());
        press(browser, GLFW_KEY_UP);
        for (int i = 0; i < 6; i++) press(browser, GLFW_KEY_RIGHT);
        browser.selectEntry(recording("s1"));
        assertSame(trace, browser.selectedEntry());
    }

    @Test
    void successfulNativeLaunchReportsLaunchedRatherThanBack() {
        var calls = new AtomicInteger();
        var browser = browser(List.of(recording("s1")), "", false, null, calls);
        press(browser, GLFW_KEY_ENTER);
        assertEquals(0, calls.get());
        press(browser, GLFW_KEY_ENTER);
        assertEquals(1, calls.get());
        assertEquals(PlaybackBrowser.Result.LAUNCHED, browser.consumeResult());
        assertEquals(PlaybackBrowser.Result.NONE, browser.consumeResult());
    }

    @Test
    void traceLaunchWaitsForLoadingDrawAndFailureAcknowledgmentAllowsExplicitRetry() {
        var trace = trace("s1", "trace");
        var calls = new AtomicInteger();
        var launcher = new PlaybackLauncher((e, o) -> fail(), entry -> {
            calls.incrementAndGet();
            TraceLaunchStatus.record(entry, "Unreadable trace payload");
            return false;
        }, () -> false, () -> false);
        var browser = new PlaybackBrowser(new PlaybackLibrary(List.of(trace), List.of()), "",
                PlaybackBrowser.Filter.ALL, false, mock(PixelFont.class), launcher);
        press(browser, GLFW_KEY_ENTER);
        assertEquals(0, calls.get());
        browser.render();
        browser.update(new InputHandler());
        assertEquals(1, calls.get());
        assertTrue(TraceLaunchStatus.current().isPresent());
        press(browser, GLFW_KEY_ENTER);
        assertTrue(TraceLaunchStatus.current().isEmpty());
        assertEquals(1, calls.get());
        assertSame(trace, browser.selectedEntry());
        press(browser, GLFW_KEY_ENTER);
        browser.render();
        browser.update(new InputHandler());
        assertEquals(2, calls.get());
    }

    @Test
    void dismissingAFailedTraceWithEitherKeyReturnsToTheSameRow() {
        var first = trace("s1", "first");
        var second = trace("s1", "second");
        var launcher = new PlaybackLauncher((e, o) -> fail(), entry -> {
            TraceLaunchStatus.record(entry, "Unreadable trace payload");
            return false;
        }, () -> false, () -> false);
        var browser = new PlaybackBrowser(new PlaybackLibrary(List.of(first, second), List.of()), "",
                PlaybackBrowser.Filter.ALL, false, mock(PixelFont.class), launcher);
        press(browser, GLFW_KEY_DOWN);
        assertSame(second, browser.selectedEntry());
        for (int key : new int[] {GLFW_KEY_ENTER, GLFW_KEY_ESCAPE}) {
            press(browser, GLFW_KEY_ENTER);
            browser.render();
            browser.update(new InputHandler());
            assertTrue(TraceLaunchStatus.current().isPresent(), "the failure page is held");
            // The failure footer reads "Back to list": either key clears it and keeps the row.
            press(browser, key);
            assertTrue(TraceLaunchStatus.current().isEmpty());
            assertSame(second, browser.selectedEntry(), "focus returns to the row that failed");
            assertEquals(PlaybackBrowser.Result.NONE, browser.consumeResult(), "still in the browser");
        }
    }

    @Test
    void bareMovieExplainsMissingSetupAndCannotSubmitAPlaybackRequest() {
        var calls = new AtomicInteger();
        var text = new ArrayList<String>();
        var movie = new PlaybackEntry.Movie(Path.of("raw.bk2"), 12, null);
        var browser = browser(List.of(movie), "", false, font(text), calls);
        press(browser, GLFW_KEY_ENTER);
        browser.render();
        assertEquals(0, calls.get());
        assertTrue(String.join("", text).toLowerCase().contains("setup"));
        press(browser, GLFW_KEY_ESCAPE);
        assertEquals(PlaybackBrowser.Result.NONE, browser.consumeResult());
        press(browser, GLFW_KEY_ESCAPE);
        assertEquals(PlaybackBrowser.Result.BACK, browser.consumeResult());
    }

    @Test
    void aReturnedRunFailureIsPresentedBeforeTheLibraryAndDoesNotLaunch() {
        TraceRunFailureStatus.recordReason(2, "wrong destination", 123, 456);
        var text = new ArrayList<String>();
        var calls = new AtomicInteger();
        var browser = browser(List.of(recording("s1")), "", false, font(text), calls);
        browser.markFailureFeedbackAnnounced();
        browser.render();
        assertTrue(String.join("", text).contains("wrong destination"));
        press(browser, GLFW_KEY_ENTER);
        assertTrue(TraceRunFailureStatus.current().isEmpty());
        assertEquals(0, calls.get());
        assertEquals(PlaybackBrowser.Result.NONE, browser.consumeResult());
    }

    @Test
    void restoreSelectionMatchesNormalizedPathAndKindWithoutEscapingFilters() {
        var first = trace("s1", "first");
        var second = trace("s1", "second");
        var movie = new PlaybackEntry.Movie(second.path(), 12, null);
        var browser = browser(List.of(first, movie, second), "", false, null, new AtomicInteger());
        browser.selectEntry(trace("s1", "./second"));
        assertSame(second, browser.selectedEntry());
        mouse(browser, 250, 54, false, false, false, 1); // All -> Movies
        browser.selectEntry(second);
        assertSame(movie, browser.selectedEntry());
        mouse(browser, 250, 54, false, false, false, -1);
        assertSame(movie, browser.selectedEntry(), "the movie moves back to its original row");
    }

    @Test
    void filteredPagesKeepLibraryOrderAndAnEmptyResultDoesNotEraseSelectionMemory() {
        var recording = recording("s2");
        List<PlaybackEntry> entries = new ArrayList<>(List.of(recording));
        for (int i = 9; i >= 0; i--) {
            entries.add(trace("s2", "other-" + i));
            entries.add(trace("s1", "level-" + i));
        }
        var browser = browser(entries, "s1", false, null, new AtomicInteger());
        mouse(browser, 250, 54, false, false, false, -2); // All -> Recordings -> Traces
        press(browser, GLFW_KEY_DOWN);
        press(browser, GLFW_KEY_PAGE_DOWN);
        var selected = entries.get(14); // Seventh s1 trace in the original order.
        assertSame(selected, browser.selectedEntry());
        var memory = new PlaybackBrowser.SelectionMemory();
        memory.remember(browser);

        mouse(browser, 250, 54, false, false, false, 1);
        assertNull(browser.selectedEntry(), "s1 has no recordings");
        memory.remember(browser);
        mouse(browser, 250, 40, false, false, false, 1); // All games
        memory.restore(browser);
        assertSame(recording, browser.selectedEntry(), "the remembered trace is still hidden");
        mouse(browser, 250, 54, false, false, false, -1);
        assertSame(entries.get(1), browser.selectedEntry(), "fall back to the first trace");
        memory.restore(browser);
        assertSame(selected, browser.selectedEntry());
        mouse(browser, 250, 40, false, false, false, -1); // Back to s1
        assertSame(selected, browser.selectedEntry(), "keep the trace at its new index");
        press(browser, GLFW_KEY_DOWN);
        press(browser, GLFW_KEY_DOWN);
        press(browser, GLFW_KEY_PAGE_UP);
        assertSame(entries.get(2), browser.selectedEntry());
        press(browser, GLFW_KEY_END);
        assertSame(entries.getLast(), browser.selectedEntry());
    }

    @Test
    void largeLibraryEmptyFiltersSourceIssuesAndDetailsStayWithinNativeBounds() {
        List<PlaybackEntry> entries = new ArrayList<>();
        for (int i = 0; i < 30; i++) entries.add(trace("s1", "trace-" + i + "-" + "long-name".repeat(8)));
        List<String> text = new ArrayList<>();
        var browser = new PlaybackBrowser(new PlaybackLibrary(entries, List.of("Trace directory could not be read")),
                "", PlaybackBrowser.Filter.ALL, false, font(text), launcher(new AtomicInteger()));
        for (int i = 0; i < 30; i++) {
            browser.render();
            press(browser, GLFW_KEY_DOWN);
        }
        press(browser, GLFW_KEY_F1);
        for (int i = 0; i < 20; i++) { browser.render(); press(browser, GLFW_KEY_DOWN); }
        assertFalse(text.isEmpty());
    }

    @Test
    void rowsNameTracesByIdentityWithLengthAndDetailsWrapWholeWords() {
        List<String> text = new ArrayList<>();
        var movie = new PlaybackEntry.Movie(Path.of("downloaded-movie-without-launch-metadata.bk2"), 8700, null);
        var browser = browser(List.of(trace("s1", "ghz1_fullrun"), movie), "", false, font(text), new AtomicInteger());
        browser.render();
        assertTrue(text.contains("ghz1_fullrun"), text.toString());
        assertTrue(text.contains("0:01"), "Rows show length as minutes and seconds: " + text);
        assertTrue(text.stream().noneMatch(line -> line.contains("Zone: ")), "Zone index text stays out of rows");
        assertTrue(text.contains("SETUP"));
        text.clear();
        press(browser, GLFW_KEY_DOWN);
        press(browser, GLFW_KEY_F1);
        browser.render();
        List<String> status = text.subList(text.indexOf("Status") + 1, text.indexOf("Length"));
        assertEquals(movie.availability().reason(), String.join("", status), "The complete reason is drawn");
        assertTrue(status.size() > 1, "The long reason wraps at native width");
        status.subList(0, status.size() - 1).forEach(line -> assertTrue(line.endsWith(" "),
                "Wraps fall between words, not at a fixed character count: " + status));
    }

    @Test
    void emptyScopesNameTheMissingKindAndWhereToAddIt() {
        List<String> text = new ArrayList<>();
        var browser = new PlaybackBrowser(new PlaybackLibrary(List.of(recording("s2")), List.of()), "s1",
                PlaybackBrowser.Filter.TRACES, false, font(text), launcher(new AtomicInteger()));
        browser.render();
        assertTrue(text.contains("No Sonic 1 ROM traces"), text.toString());
        // The help sentence wraps by measured width, so it names the place on whichever line it lands.
        assertTrue(text.stream().anyMatch(line -> line.contains("Advanced settings.")), text.toString());
        assertTrue(text.stream().noneMatch(line -> line.equals("OPEN")), "Nothing to open in an empty list");
        assertTrue(text.stream().anyMatch(line -> line.equals("DETAILS")), "Full empty-state guidance has a reader");
        text.clear(); press(browser, GLFW_KEY_F1); browser.render();
        assertTrue(text.stream().anyMatch(line -> line.contains("Advanced settings.")), text.toString());
    }

    @Test void selectedTraceReaderReachesItsCompleteExternalMoviePathWithoutLaunching() {
        var entry = new TraceEntry(Path.of("traces/short-name"), "s1", 0, 0, 100, 0, 0,
                new SelectedTeam("sonic", List.of()), Path.of("_movies/"+"long-folder/".repeat(40)+"MOVIE_TAIL.bk2"),
                TraceFixtures.metadata("s1", 0, 0));
        var calls = new AtomicInteger(); var text = new ArrayList<String>();
        var browser = browser(List.of(new PlaybackEntry.Trace(entry)), "", false, font(text), calls);
        press(browser, GLFW_KEY_F1);
        for(int row=0;row<100;row++) { browser.render(); press(browser, GLFW_KEY_DOWN); }
        assertTrue(text.stream().anyMatch(line -> line.contains("MOVIE_TAIL.bk2")), text.toString());
        assertEquals(0,calls.get());
    }

    @Test
    void mouseUsesTheScrolledRowsAndStationaryPointerDoesNotUndoKeyboardFocus() {
        var calls = new AtomicInteger();
        List<PlaybackEntry> entries = new ArrayList<>();
        for (int i = 0; i < 10; i++) entries.add(trace("s1", "trace-" + i));
        var text = new ArrayList<String>();
        var browser = browser(entries, "s1", false, font(text), calls);
        mouse(browser, 80, 100, false, false, false, -5);
        assertSame(entries.get(5), browser.selectedEntry());
        mouse(browser, 80, 70, true, false, false, 0);
        assertSame(entries.get(3), browser.selectedEntry(), "the top drawn row after scrolling is row three");
        browser.render();
        mouse(browser, 81, 70, true, false, false, 0);
        assertSame(entries.get(3), browser.selectedEntry(), "hovering must not scroll the row out from under the pointer");
        press(browser, GLFW_KEY_DOWN);
        mouse(browser, 80, 70, false, false, false, 0);
        assertSame(entries.get(4), browser.selectedEntry(), "a still pointer does not steal keyboard focus");
        mouse(browser, 80, 70, false, true, false, 0);
        assertSame(entries.get(2), browser.selectedEntry(), "the click uses the newly drawn viewport");
        browser.render();
        assertTrue(text.contains("LOADING TRACE"), text.toString());
        mouse(browser, 80, 70, false, false, true, 0);
        assertEquals(0, calls.get(), "mouse Back cancels before the loading card can launch");
        assertSame(entries.get(2), browser.selectedEntry());
        assertEquals(PlaybackBrowser.Result.NONE, browser.consumeResult());
        mouse(browser, 80, 70, false, false, true, 0);
        assertEquals(PlaybackBrowser.Result.BACK, browser.consumeResult());
    }

    @Test
    void mouseChangesFiltersButCannotUnlockTheTraceOnlyScopeOrUsePageGutters() {
        var s1 = recording("s1");
        var s2 = trace("s2", "trace");
        var browser = browser(List.of(s1, s2), "s1", false, null, new AtomicInteger());
        mouse(browser, 250, 40, true, true, false, 0);
        assertSame(s2, browser.selectedEntry());
        mouse(browser, 250, 54, true, true, false, 0);
        assertNull(browser.selectedEntry(), "Show recordings has no entry for Sonic 2");
        mouse(browser, 250, 54, false, true, false, 0);
        assertSame(s2, browser.selectedEntry());
        var locked = browser(List.of(s1, s2), "", true, null, new AtomicInteger());
        mouse(locked, 250, 54, true, true, false, 0);
        mouse(locked, 250, 54, false, false, false, -2);
        assertSame(s2, locked.selectedEntry(), "the locked filter stays traces");
        mouse(locked, -20, 80, true, true, true, -8);
        assertEquals(PlaybackBrowser.Result.NONE, locked.consumeResult(), "centred-page gutters own no controls");
    }

    @Test
    void mouseWheelReadsCompleteDetailsAndFooterBackReturnsOneLevel() {
        var entry = new TraceEntry(Path.of("traces/short-name"), "s1", 0, 0, 100, 0, 0,
                new SelectedTeam("sonic", List.of()), Path.of("_movies/" + "long-folder/".repeat(40) + "MOVIE_TAIL.bk2"),
                TraceFixtures.metadata("s1", 0, 0));
        var text = new ArrayList<String>();
        var calls = new AtomicInteger();
        var browser = browser(List.of(new PlaybackEntry.Trace(entry)), "", false, font(text), calls);
        press(browser, GLFW_KEY_F1);
        mouse(browser, 80, 100, false, false, false, -1000);
        browser.render();
        assertTrue(text.stream().anyMatch(line -> line.contains("MOVIE_TAIL.bk2")), text.toString());
        mouse(browser, 305, 215, false, true, false, 0); // the rendered Back hint ends at x312
        assertEquals(PlaybackBrowser.Result.NONE, browser.consumeResult(), "Back closes details, not the browser");
        assertEquals(0, calls.get());
        browser.render();
        mouse(browser, 305, 215, false, true, false, 0);
        assertEquals(PlaybackBrowser.Result.BACK, browser.consumeResult());
    }

    @Test
    void anEmptyLibraryHasClickableDetailsAndBackWithoutAdvertisingAnOpenAction() {
        record Draw(String text, int x, int y) { }
        var draws = new ArrayList<Draw>();
        PixelFont font = new PixelFont() {
            @Override public void beginMegaBatch() { }
            @Override public void endMegaBatch() { }
            @Override public void drawText(String text, int x, int y, float scale, float r, float g, float b, float a) {
                draws.add(new Draw(text, x, y));
            }
        };
        var calls = new AtomicInteger();
        var browser = new PlaybackBrowser(new PlaybackLibrary(List.of(), List.of("A source could not be read")), "",
                PlaybackBrowser.Filter.ALL, false, font, launcher(calls));
        browser.render();
        assertFalse(draws.stream().anyMatch(d -> d.y() >= 205 && d.text().equalsIgnoreCase("Open")));
        Draw details = draws.stream().filter(d -> d.y() >= 205 && d.text().equalsIgnoreCase("Details")).findFirst().orElseThrow();
        mouse(browser, details.x() + 1, details.y() + 1, false, true, false, 0);
        mouse(browser, 40, 100, false, false, true, 0);
        assertEquals(PlaybackBrowser.Result.NONE, browser.consumeResult(), "Details was opened before Back");
        mouse(browser, 40, 100, false, false, true, 0);
        assertEquals(PlaybackBrowser.Result.BACK, browser.consumeResult());
        assertEquals(0, calls.get());
    }

    private static void mouse(PlaybackBrowser browser, int x, int y, boolean moved, boolean click, boolean back, int wheel) {
        browser.update(new InputHandler(), new com.openggf.game.MasterTitlePointer(x, y, moved, click, back, wheel));
    }

    private static PlaybackBrowser browser(List<PlaybackEntry> entries, String game, boolean traceOnly,
                                           PixelFont font, AtomicInteger calls) {
        return new PlaybackBrowser(new PlaybackLibrary(entries, List.of()), game,
                PlaybackBrowser.Filter.ALL, traceOnly, font, launcher(calls));
    }

    private static PlaybackLauncher launcher(AtomicInteger calls) {
        return new PlaybackLauncher((e, o) -> calls.incrementAndGet(), e -> { calls.incrementAndGet(); return true; },
                () -> false, () -> false);
    }

    private static void press(PlaybackBrowser browser, int key) {
        var input = new InputHandler();
        input.handleKeyEvent(key, GLFW_PRESS);
        browser.update(input);
        input.handleKeyEvent(key, GLFW_RELEASE);
        input.update();
        browser.update(input);
    }

    private static void controller(PlaybackBrowser browser, int direction, int action) {
        var input = new InputHandler();
        input.setLogicalOverride(LogicalInputSnapshot.ofPlayers(
                PlayerInputState.of(direction, direction, action, action, false, false), PlayerInputState.neutral()));
        browser.update(input);
    }

    private static PixelFont font(List<String> text) {
        return new PixelFont() {
            @Override public void beginMegaBatch() { }
            @Override public void endMegaBatch() { }
            @Override public void drawText(String value, int x, int y, float scale, float r, float g, float b, float a) {
                text.add(value);
                assertTrue(x >= 0 && x + com.openggf.graphics.MenuPixelFont.textWidth(value, scale) <= 320, value);
                assertTrue(y >= 0 && y + (scale < 1 ? 8 : 10) <= 224, value);
            }
        };
    }

    private static PlaybackEntry.Recording recording(String game) {
        var at = Instant.parse("2026-06-29T14:30:22Z");
        var manifest = new UserRecordingManifest(1, "Engine recording", new BuildIdentity("0.7.prerelease", "abc", false),
                new RecordingLaunchContext(game, 0, 0, "sonic", List.of(), false, "current-act-fresh-start"),
                UserRecordingSidecarMetadata.everyFrame(), new RecordingDeterminismMetadata(0, null), "A", 120,
                UserRecordingStopReason.USER_STOPPED, at);
        return new PlaybackEntry.Recording(game,
                new UserRecordingEntry(Path.of(game + ".bk2"), "Engine recording", manifest, 120, at,
                        RecordingVersionWarning.NONE, null));
    }

    private static PlaybackEntry.Trace trace(String game, String name) {
        return new PlaybackEntry.Trace(new TraceEntry(Path.of(name), game, 0, 0, 100, 0, 0,
                new SelectedTeam("sonic", List.of()), Path.of(name + ".bk2"), TraceFixtures.metadata(game, 0, 0)));
    }
}
