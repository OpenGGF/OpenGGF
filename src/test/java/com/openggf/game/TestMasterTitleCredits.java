package com.openggf.game;

import com.openggf.InputBindingFactory;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.control.GamepadStateSource;
import com.openggf.control.InputHandler;
import com.openggf.control.InputHandlerInternalAccess;
import com.openggf.control.MouseWheel;
import com.openggf.control.TouchControlContext;
import com.openggf.control.TouchControls;
import com.openggf.game.launch.LaunchProfileStore;
import com.openggf.platform.HostWindow;
import com.openggf.platform.TouchPreferences;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static com.openggf.configuration.SonicConfiguration.*;
import static com.openggf.game.MasterTitleScreen.AudioCue.*;
import static com.openggf.platform.HostWindow.TouchAction.DOWN;
import static com.openggf.platform.HostWindow.TouchAction.MOVE;
import static com.openggf.platform.HostWindow.TouchAction.UP;
import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.glfw.GLFW.*;

class TestMasterTitleCredits {
    @TempDir Path directory;
    private final List<MasterTitleScreen.AudioCue> cues = new ArrayList<>();
    private List<GamepadStateSource.DeviceState> pads = List.of();
    private SonicConfigurationService config;
    private MasterTitleScreen hub;
    private InputHandler input;
    private long now;

    @BeforeEach void setup() {
        config = SonicConfigurationService.createStandalone(directory);
        config.setConfigValue(TEST_MODE_ENABLED, false);
        config.setConfigValue(P1_A, GLFW_KEY_Z);
        config.setConfigValue(P1_B, GLFW_KEY_X);
        config.setConfigValue(P1_C, GLFW_KEY_C);
        hub = new MasterTitleScreen(config, new LaunchProfileStore(config), cues::add);
        hub.setStateForTest(MasterTitleScreen.State.ACTIVE);
        hub.setPointerMapperForTest((x, y) -> new int[]{x.intValue(), y.intValue(), 1});
        input = new InputHandler(InputBindingFactory.supplier(config), () -> pads, () -> now);
        tick(0);
    }

    private void tick(long elapsed) {
        now += elapsed;
        input.refreshLogicalSnapshot();
        hub.update(input);
        input.update();
    }

    private void press(int key) {
        input.handleKeyEvent(key, GLFW_PRESS);
        tick(0);
        input.handleKeyEvent(key, GLFW_RELEASE);
        tick(0);
    }

    private void extras() {
        press(GLFW_KEY_UP);
        press(GLFW_KEY_RIGHT);
        press(GLFW_KEY_RIGHT);
        assertEquals(TitleHubNavigation.Tab.EXTRAS, hub.focusedTabForTest());
        press(GLFW_KEY_ENTER);
    }

    private void open() {
        extras();
        press(GLFW_KEY_ENTER);
        assertNotNull(hub.credits());
        cues.clear();
    }

    @Test void anEmptyHubOffersFlightAndTheFullReaderWithNoLicenceIndexOrIdleSaver() {
        config.setConfigValue(DISPLAY_HUB_SCREENSAVER, false);
        hub.openStartupChildForTest();
        assertTrue(hub.onboardingOpenForTest());
        press(GLFW_KEY_ESCAPE);
        assertEquals(List.of(), hub.availableStockGames());
        assertFalse(OpenSourceLicences.available());
        open();
        assertTrue(hub.blocksGlobalShortcuts());
        assertFalse(hub.acceptsContentDrop());
        assertEquals(TouchControlContext.CREDITS, TouchControlContexts.hub(hub));
        config.setConfigValue(DISPLAY_HUB_SCREENSAVER, true);
        tick(90_000_000_000L);
        assertFalse(hub.showingScreensaver());
        assertTrue(hub.credits().flight().tick() > 0);
        long before = hub.credits().flight().tick();
        press(GLFW_KEY_F1);
        assertTrue(hub.credits().reading());
        assertFalse(hub.acceptsContentDrop());
        assertEquals(TouchControlContext.ENGINE, TouchControlContexts.hub(hub));
        tick(90_000_000_000L);
        assertEquals(before, hub.credits().flight().tick());
        press(GLFW_KEY_ESCAPE);
        assertFalse(hub.credits().reading());
        tick(17_000_000);
        assertEquals(before + 1, hub.credits().flight().tick(), "no reader-time catch-up");
        press(GLFW_KEY_ESCAPE);
        assertNull(hub.credits());
        assertFalse(hub.isGameSelected());
        assertFalse(hub.isQuitPromptOpenForTest());
        press(GLFW_KEY_ENTER);
        assertNotNull(hub.credits(), "returned to the same Credits row");
        hub.cleanup();
        assertNull(hub.credits());
    }

    @Test void wheelReachesCreditsBeyondTheFirstPageWithoutEndingASuspendedGame() {
        var card = new MasterTitleEntry.Suspended(new MasterTitleEntry.Stock(MasterTitleScreen.GameEntry.SONIC_2),
                "Paused", true);
        hub.setSuspendedGame(card, 0, 0, null);
        var opened = new AtomicInteger(-1);
        hub.setTitleEntries(List.of("Credits", "Two", "Three", "Four", "Five", "Six"),
                (games, index) -> opened.set(index));
        extras();
        input.handleMouseMove(160, 80);
        MouseWheel.of(input).scroll(-6);
        tick(0);
        // The fourth visible row now holds Credits. A stationary pointer must not steal selection.
        input.handleMouseMove(160, 164);
        input.handleMouseButton(GLFW_MOUSE_BUTTON_LEFT, GLFW_PRESS);
        tick(0);
        input.handleMouseButton(GLFW_MOUSE_BUTTON_LEFT, GLFW_RELEASE);
        tick(0);
        assertNotNull(hub.credits());
        assertFalse(hub.isEndPromptOpenForTest());
        assertTrue(hub.hasSuspendedGame());
        assertSame(card, hub.entriesForTest().getFirst());
        press(GLFW_KEY_ESCAPE);
        press(GLFW_KEY_ENTER);
        assertNotNull(hub.credits());
        press(GLFW_KEY_ESCAPE);
        MouseWheel.of(input).scroll(6);
        tick(0);
        press(GLFW_KEY_ENTER);
        assertTrue(hub.isEndPromptOpenForTest(), "the external entry with the identical label still asks");
        assertEquals(-1, opened.get());
    }

    @Test void theSuspendedCardsHubMusicKeepsPlayingUnduckedThroughFlightAndReader() throws Exception {
        hub.setSuspendedGame(new MasterTitleEntry.Suspended(new MasterTitleEntry.Stock(
                MasterTitleScreen.GameEntry.SONIC_2), "Paused", true), 0, 0, null);
        config.setConfigValue(AUDIO_ENABLED, true);
        config.setConfigValue(AUDIO_HUB_MUSIC_ENABLED, true);
        var volumes = new ArrayList<Boolean>();
        var sessions = new ArrayList<String>();
        var music = new HubMusicController(config, (game, ignored) -> {
            sessions.add(game);
            return new HubMusicController.Session() {
                @Override public void volume(int percent, boolean ducked) { volumes.add(ducked); }
                @Override public void frame() { }
                @Override public void close() { sessions.add("closed"); }
            };
        }, Runnable::run);
        var field = MasterTitleScreen.class.getDeclaredField("hubMusic");
        field.setAccessible(true);
        field.set(hub, music);
        open();
        volumes.clear();
        tick(17_000_000);
        press(GLFW_KEY_F1);
        tick(17_000_000);
        press(GLFW_KEY_ESCAPE);
        press(GLFW_KEY_ESCAPE);
        assertEquals(List.of("s2"), sessions);
        assertEquals(java.util.Collections.nCopies(8, false), volumes);
        hub.cleanup();
        assertEquals(List.of("s2", "closed"), sessions);
    }

    @Test void scrollingTheExtrasChooserPreservesTheRegisteredEntryIndex() {
        var opened = new AtomicInteger(-1);
        hub.setTitleEntries(List.of("A", "B", "C", "D", "E", "F"), (games, index) -> opened.set(index));
        hub.setSetupGuideSession(new SetupGuideSession(false), -1);
        extras();
        input.handleMouseMove(160, 80);
        MouseWheel.of(input).scroll(-5);
        tick(0);
        press(GLFW_KEY_ENTER);
        assertEquals(5, opened.get());
        assertNull(hub.credits());
    }

    @Test void oneWheelNotchMovesTheWindowAndHoverDoesNotScrollItBack() {
        var opened = new AtomicInteger(-1);
        hub.setTitleEntries(List.of("A", "B", "C", "D", "E", "F"), (games, index) -> opened.set(index));
        extras();
        input.handleMouseMove(160, 164);
        MouseWheel.of(input).scroll(-1);
        tick(0);
        input.handleMouseMove(160, 80);
        tick(0);
        input.handleMouseButton(GLFW_MOUSE_BUTTON_LEFT, GLFW_PRESS);
        tick(0);
        assertEquals(1, opened.get(), "the first visible row is B");
    }

    @Test void theOpeningAndClosingChordsBelongToFlightUntilEveryControlIsReleased() {
        hub.setTitleEntries(List.of("Other"), (games, index) -> fail("a held direction changed the row"));
        extras();
        press(GLFW_KEY_DOWN);
        input.handleKeyEvent(GLFW_KEY_ENTER, GLFW_PRESS);
        tick(0);
        input.handleKeyEvent(GLFW_KEY_RIGHT, GLFW_PRESS);
        for (int i = 0; i < 32; i++) tick(17_000_000);
        assertEquals(80, hub.credits().flight().pilot().x());
        assertFalse(cues.contains(DASH));
        input.handleKeyEvent(GLFW_KEY_ENTER, GLFW_RELEASE);
        input.handleKeyEvent(GLFW_KEY_RIGHT, GLFW_RELEASE);
        tick(0);
        input.handleKeyEvent(GLFW_KEY_UP, GLFW_PRESS);
        input.handleKeyEvent(GLFW_KEY_X, GLFW_PRESS);
        input.handleKeyEvent(GLFW_KEY_C, GLFW_PRESS);
        tick(17_000_000);
        assertNull(hub.credits(), "logical C wins even while holding a fixed arrow and B");
        assertFalse(cues.contains(DASH));
        input.handleKeyEvent(GLFW_KEY_C, GLFW_RELEASE);
        input.handleKeyEvent(GLFW_KEY_X, GLFW_RELEASE);
        for (int i = 0; i < 48; i++) tick(17_000_000);
        input.handleKeyEvent(GLFW_KEY_UP, GLFW_RELEASE);
        tick(0);
        press(GLFW_KEY_ENTER);
        assertNotNull(hub.credits());
    }

    @ParameterizedTest @ValueSource(ints = {50, 60, 120})
    void oneDashEdgeAndOneSecondOfHeldMovementUseTheSameFixedClock(int hostHz) {
        open();
        press(GLFW_KEY_Z); // A tap in a pass that owes no simulation tick.
        for (int i = 1; i <= hostHz; i++) tick(i * 1_000_000_000L / hostHz - now);
        var flight = hub.credits().flight();
        assertEquals(60, flight.tick());
        assertEquals(155, flight.pilot().x());
        assertEquals(List.of(DASH), cues);
        input.handleKeyEvent(GLFW_KEY_DOWN, GLFW_PRESS);
        for (int i = 0; i < 10; i++) tick(16_666_667);
        assertEquals(CreditsFlight.UPPER + 30, flight.pilot().y(), "every step sees the held direction");
        input.handleKeyEvent(GLFW_KEY_DOWN, GLFW_RELEASE);
        input.handleKeyEvent(GLFW_KEY_X, GLFW_PRESS);
        for (int i = 0; i < 30; i++) tick(16_666_667);
        assertEquals(List.of(DASH, DASH), cues, "holding B never repeats the impulse");
    }

    @Test void fixedArrowsAndEnterKeepTheirMeaningAlongsideRemappedControls() {
        config.setConfigValue(com.openggf.configuration.SonicConfiguration.LEFT, GLFW_KEY_RIGHT);
        config.setConfigValue(com.openggf.configuration.SonicConfiguration.RIGHT, GLFW_KEY_D);
        config.setConfigValue(P1_C, GLFW_KEY_ENTER);
        input = new InputHandler(InputBindingFactory.supplier(config), () -> pads, () -> now);
        tick(0);
        open();
        input.handleKeyEvent(GLFW_KEY_RIGHT, GLFW_PRESS);
        tick(17_000_000);
        tick(17_000_000);
        assertEquals(86, hub.credits().flight().pilot().x());
        input.handleKeyEvent(GLFW_KEY_RIGHT, GLFW_RELEASE);
        input.handleKeyEvent(GLFW_KEY_D, GLFW_PRESS);
        press(GLFW_KEY_ENTER);
        tick(17_000_000);
        assertEquals(95, hub.credits().flight().pilot().x());
        assertEquals(List.of(DASH), cues);
    }

    @Test void padDetailsPausesAndPadBackNeverDashes() {
        pad();
        open();
        pad(GLFW_GAMEPAD_BUTTON_Y);
        assertTrue(hub.credits().reading());
        pad();
        pad(GLFW_GAMEPAD_BUTTON_B);
        pad();
        assertFalse(hub.credits().reading());
        pad(GLFW_GAMEPAD_BUTTON_A, GLFW_GAMEPAD_BUTTON_DPAD_RIGHT);
        assertEquals(89, hub.credits().flight().pilot().x());
        pad();
        pad(GLFW_GAMEPAD_BUTTON_B);
        assertNull(hub.credits());
        assertEquals(1, cues.stream().filter(cue -> cue == DASH).count());
    }

    @ParameterizedTest @ValueSource(ints = {320, 528, 800})
    void everyMeasuredNameCanBeCleavedAndStashedOnOneTripThroughTheRoster(int width) {
        hub.setViewportWidth(width);
        open();
        var flight = hub.credits().flight();
        int home = flight.pilot().x();
        for (int i = 0; i < flight.total(); i++) {
            for (int t = 0; t < 300 && (flight.names().isEmpty()
                    || flight.names().getFirst().x() > flight.pilot().x() + 14); t++) tick(16_666_667);
            var name = flight.names().getFirst();
            assertEquals(i, name.index, "no retries");
            input.handleKeyEvent(GLFW_KEY_RIGHT, GLFW_PRESS);
            press(GLFW_KEY_ENTER);
            for (int t = 0; t < 90 && flight.names().contains(name); t++) tick(16_666_667);
            assertEquals(name.width, name.litWidth(), HubCredits.ROSTER.get(i).name());
            input.handleKeyEvent(GLFW_KEY_RIGHT, GLFW_RELEASE);
            // Fly back to the starting column, then switch lanes for the next name.
            input.handleKeyEvent(GLFW_KEY_LEFT, GLFW_PRESS);
            for (int t = 0; t < 90 && flight.pilot().x() > home + 2; t++) tick(16_666_667);
            input.handleKeyEvent(GLFW_KEY_LEFT, GLFW_RELEASE);
            int direction = name.y == CreditsFlight.UPPER ? GLFW_KEY_DOWN : GLFW_KEY_UP;
            input.handleKeyEvent(direction, GLFW_PRESS);
            for (int t = 0; t < 19; t++) tick(16_666_667);
            input.handleKeyEvent(direction, GLFW_RELEASE);
        }
        for (int t = 0; t < 600 && !flight.hyper(); t++) tick(16_666_667);
        assertTrue(flight.hyper());
        assertEquals(flight.total(), flight.stashed());
        assertEquals(flight.total(), cues.stream().filter(cue -> cue == DASH).count());
        assertEquals(flight.total(), cues.stream().filter(cue -> cue == STASH).count());
        assertEquals(2 * flight.total(), cues.size(), "no per-letter feedback");
    }

    private void pad(int... held) {
        var buttons = new boolean[GLFW_GAMEPAD_BUTTON_LAST + 1];
        for (int button : held) buttons[button] = true;
        pads = List.of(GamepadStateSource.DeviceState.connected(0, "Xbox pad", buttons, 0, 0));
        tick(17_000_000);
    }

    @ParameterizedTest @ValueSource(ints = {320, 528})
    void touchDiscsStayDistinctWhenMirroredOrOnOneSide(int width) {
        var prefs = TouchPreferences.DEFAULT;
        var sameSide = prefs.withSide(TouchPreferences.Control.JUMP, false);
        for (var side : List.of(prefs, prefs.swapSides(), sameSide, sameSide.swapSides())) {
            for (var size : List.of(side, side.nextSize(), side.stepSize(-1))) {
                var layout = TouchControls.Layout.fit(width * 5, 1120, 0, width * 5, 1120,
                        HostWindow.Insets.NONE, 16, TouchControlContext.CREDITS, true, size);
                var pad = layout.pad();
                var dash = layout.jump();
                for (var disc : List.of(pad, dash)) {
                    assertTrue(disc.y() - disc.radius() > CreditsFlight.UPPER + 7);
                    assertTrue(disc.y() + disc.radius() < CreditsFlight.LOWER - 7);
                    assertFalse(layout.secondaryAt(disc.x(), disc.y()));
                }
                assertTrue(layout.inPadZone(pad.x(), pad.y()));
                assertFalse(layout.inPadZone(dash.x(), dash.y()));
                assertTrue(Math.abs(pad.x() - dash.x()) > pad.radius() + dash.radius() + 2 * layout.hitPadding());
            }
        }
    }

    @Test void floatingTouchSteersWhileAnotherFingerDashesAndHubBackClosesOnlyCredits() {
        open();
        var context = TouchControlContexts.hub(hub);
        assertTrue(context.floating());
        assertFalse(context.rewind);
        assertEquals(TouchControlContext.Action.HUB_BACK, context.secondary);
        var controls = new TouchControls(GamepadStateSource.noop());
        controls.context(context);
        input = new InputHandler(InputBindingFactory.supplier(config), controls, () -> now);
        var layout = TouchControls.Layout.fit(1600, 1120, 0, 1600, 1120, HostWindow.Insets.NONE,
                16, context, true, TouchPreferences.DEFAULT);
        assertNotNull(layout);
        assertFalse(layout.contains(300, 216, true), "the reader footer is clear");
        assertTrue(layout.secondaryAt(layout.pause().x(), layout.pause().y()));
        tick(0);
        controls.touch(1, DOWN, layout, layout.pad().x(), layout.pad().y(), true);
        controls.touch(1, MOVE, layout, layout.pad().x() + 30, layout.pad().y(), true);
        assertTrue(controls.touch(2, DOWN, layout, layout.jump().x(), layout.jump().y(), true));
        tick(17_000_000);
        assertEquals(89, hub.credits().flight().pilot().x());
        controls.acknowledge();
        controls.touch(1, UP, layout, 0, 0, true);
        controls.touch(2, UP, layout, 0, 0, true);
        tick(0);
        InputHandlerInternalAccess.backPointerPress(input);
        tick(17_000_000);
        assertNull(hub.credits());
        assertFalse(hub.isQuitPromptOpenForTest());
        assertEquals(List.of(DASH, CANCEL), cues);
    }
}
