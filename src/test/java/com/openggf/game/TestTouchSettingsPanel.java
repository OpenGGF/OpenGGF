package com.openggf.game;

import com.openggf.control.GamepadStateSource;
import com.openggf.control.InputHandler;
import com.openggf.control.MenuInput;
import com.openggf.control.TouchControlContext;
import com.openggf.control.TouchControls;
import com.openggf.control.TouchLayout.Screen;
import com.openggf.platform.HostWindow.DisplayEdges;
import com.openggf.platform.HostWindow.Insets;
import com.openggf.platform.HostWindow.TouchAction;
import com.openggf.platform.PlatformHost;
import com.openggf.platform.TouchPreferences;
import com.openggf.platform.TouchProfile;
import com.openggf.platform.TouchProfile.Button;
import com.openggf.platform.TouchProfile.Placement;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;

import java.util.Set;

import static com.openggf.control.TouchControlContext.*;
import static com.openggf.game.TouchSettingsPanel.Action.*;
import static com.openggf.platform.TouchPreferences.DEFAULT;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TestTouchSettingsPanel {
    private static final Screen PHONE = new Screen(2400, 1080, 236, 1928, 1080,
            new Insets(92, 0, 44, 48), 420 / 25.4);

    @Test
    void upgradesBothKindsOfHandednessAndRoundTripsIndividualSettings() {
        assertEquals(new TouchPreferences(125, 60, true, false),
                TouchPreferences.restore(125, 60, false, true, null, null));
        var allLeft = TouchPreferences.restore(75, 80, false, true, Set.of(), Set.of("X,bad,0,50"));
        assertTrue(allLeft.rightControls().isEmpty());
        assertEquals(Set.of(TouchPreferences.Control.values()), allLeft.swapSides().rightControls());
        var profile = TouchProfile.preset(TouchProfile.Preset.MOBILE)
                .place(Button.Z, new Placement(1532, 3378, 180));
        assertEquals(allLeft.withProfile(profile), TouchPreferences.restore(75, 80, false, false, Set.of(), profile.encode()));
    }

    @ParameterizedTest
    @CsvSource({"2400,1080,420", "1600,720,270", "1340,800,170", "1840,2208,372"})
    void customSizesGrowPastTheGutterAndAnchorsSurviveSurfaceChanges(int w, int h, int dpi) {
        var screen = new Screen(w, h, 0, w, Math.min(h, w * 224 / 320), new Insets(60, 25, 48, 52), dpi / 25.4);
        var original = screen.fit(GAMEPLAY, true, DEFAULT);
        var large = screen.fit(GAMEPLAY, true, DEFAULT.preset(TouchProfile.Preset.LARGE));
        assertTrue(large.pad().radius() > original.pad().radius());
        assertTrue(large.jump().radius() > original.jump().radius());
        for (Button button : Button.values()) {
            var context = button == Button.JUMP ? GAMEPLAY : SIX_BUTTON_GAMEPLAY;
            for (int size : new int[]{1, 300}) {
                var settings = DEFAULT.withProfile(TouchProfile.AUTO.place(button, new Placement(10000, 0, size)));
                var disc = screen.fit(context, true, settings).button(button);
                assertEquals(screen.right(), disc.x() + disc.radius());
                assertEquals(screen.top(), disc.y() - disc.radius());
                assertTrue(disc.x() - disc.radius() >= screen.left());
                assertTrue(disc.y() + disc.radius() <= screen.bottom());
                assertTrue(disc.radius() >= screen.mm() * 4);
            }
        }
    }

    @ParameterizedTest
    @CsvSource({"1600,720,320,96", "2400,1080,420,44", "1340,800,170,0"})
    void movingJumpDoesNotResizeTheAutomaticControlsInOtherLayouts(int width, int height, int dpi, int inset) {
        var screen = new Screen(width, height, 0, width, height, new Insets(0, 0, inset, 0), dpi / 25.4);
        var change = DEFAULT.withProfile(TouchProfile.AUTO.place(Button.JUMP, new Placement(6700, 5600, 100)));
        assertNotEquals(screen.fit(GAMEPLAY, true, DEFAULT).jump(), screen.fit(GAMEPLAY, true, change).jump());
        for (var mode : new TouchControlContext[]{SIX_BUTTON_GAMEPLAY, DEBUG_GAMEPLAY}) {
            var original = screen.fit(mode, true, DEFAULT);
            assertFalse(original.overlaps());
            assertEquals(original, screen.fit(mode, true, change), () -> mode + " should keep its own controls");
            // The pad, unlike Jump, is shared. Editing it still leaves the letter buttons and Start alone.
            var movedPad = change.withProfile(change.profile().place(Button.MOVEMENT, new Placement(200, 8800, 100)));
            var moved = screen.fit(mode, true, movedPad);
            assertNotEquals(original.pad(), moved.pad());
            assertEquals(original.scene(), moved.scene());
            assertEquals(original.pause(), moved.pause());
            assertEquals(original.rewind(), moved.rewind());
        }
    }

    @Test
    void draggingToTheBottomCornersUsesGlassBoundsOnlyForCustomPositions() {
        var safe = new Insets(212, 90, 112, 120, new DisplayEdges(100, 0, 0, 0));
        var screen = new Screen(3200, 1440, 314, 2571, 1440, safe, 600 / 25.4);
        var automatic = screen.fit(GAMEPLAY, true, DEFAULT);
        assertEquals(new Screen(3200, 1440, 314, 2571, 1440,
                new Insets(212, 90, 112, 120), 600 / 25.4).fit(GAMEPLAY, true, DEFAULT), automatic);
        var host = mock(PlatformHost.class);
        when(host.touchPreferences()).thenReturn(DEFAULT);
        var panel = new TouchSettingsPanel(host);
        panel.surface(screen);
        for (var button : new Button[]{Button.MOVEMENT, Button.JUMP}) {
            var disc = automatic.button(button);
            panel.touch(0, TouchAction.DOWN, disc.x(), disc.y());
            panel.touch(0, TouchAction.UP, button == Button.MOVEMENT ? 0 : automatic.width(), automatic.height());
        }
        panel.activate(DONE);
        var saved = ArgumentCaptor.forClass(TouchPreferences.class);
        verify(host).saveTouchPreferences(saved.capture());
        var layout = screen.fit(GAMEPLAY, true, saved.getValue());
        assertEquals(screen.left(), layout.pad().x() - layout.pad().radius());
        assertEquals(screen.right(), layout.jump().x() + layout.jump().radius());
        assertEquals(screen.bottom(), layout.pad().y() + layout.pad().radius());
        assertEquals(screen.bottom(), layout.jump().y() + layout.jump().radius());
        assertTrue(screen.left() * screen.scale() > 100 && screen.left() * screen.scale() < 212);
        assertTrue(screen.right() * screen.scale() > 3200 - 112);
        assertTrue(screen.bottom() * screen.scale() > 1440 - 120);
        assertFalse(screen.fit(SIX_BUTTON_GAMEPLAY, true, saved.getValue()).overlaps());
        assertEquals(automatic.pause(), layout.pause());
    }

    @Test
    void layoutPresetsKeepTheChosenLookAndOpacity() {
        var outlined = DEFAULT.preset(TouchProfile.Preset.MOBILE).nextOpacity();
        for (var preset : new TouchProfile.Preset[]{TouchProfile.Preset.LARGE, TouchProfile.Preset.MIRROR}) {
            var result = outlined.preset(preset);
            assertEquals(40, result.opacity());
            assertEquals(TouchProfile.Look.OUTLINE, result.profile().look());
            assertTrue(result.profile().fixed());
            assertEquals(TouchProfile.Look.CLASSIC, DEFAULT.preset(preset).profile().look());
        }
    }

    @Test
    void tabletCanGrabEveryControlFromTheEdgeNearestTheTools() {
        var tablet = new Screen(1340, 800, 41, 1257, 800, new Insets(0, 0, 0, 20), 170 / 25.4);
        var host = mock(PlatformHost.class);
        when(host.touchPreferences()).thenReturn(DEFAULT);
        for (var mode : new TouchControlContext[]{GAMEPLAY, SIX_BUTTON_GAMEPLAY, DEBUG_GAMEPLAY}) {
            var layout = tablet.fit(mode, true, DEFAULT);
            for (var button : Button.values()) {
                var disc = layout.button(button);
                if (disc == null || disc.radius() == 0) continue;
                var panel = new TouchSettingsPanel(host);
                panel.surface(tablet);
                panel.activate(BUTTONS);
                panel.activate(mode == GAMEPLAY ? SINGLE : mode == SIX_BUTTON_GAMEPLAY ? SIX : DEBUG);
                int x = disc.x() + (disc.x() < layout.width() / 2 ? 1 : -1) * (disc.radius() - 1);
                panel.touch(0, TouchAction.DOWN, x, disc.y());
                panel.touch(0, TouchAction.UP, x, 100);
                panel.activate(DONE);
                verify(host).saveTouchPreferences(argThat(saved ->
                        saved.profile().positions().keySet().equals(Set.of(button))
                                && tablet.fit(mode, true, saved).button(button).y() == 100));
                clearInvocations(host);
            }
        }
    }

    @Test
    void fixedPadKeepsWideDownAndOwnsTheDragUntilRelease() {
        var touch = new TouchControls(GamepadStateSource.noop());
        touch.context(GAMEPLAY);
        var layout = PHONE.fit(GAMEPLAY, true, DEFAULT.preset(TouchProfile.Preset.MOBILE));
        var p = layout.pad();
        touch.touch(1, TouchAction.DOWN, layout, p.x() + p.radius() * .38, p.y() + p.radius() * .7, true);
        assertTrue(touch.appearance(layout).down());
        assertFalse(touch.appearance(layout).right());
        assertNull(touch.appearance(layout).thumb());
        touch.touch(1, TouchAction.MOVE, layout, layout.jump().x(), layout.jump().y(), true);
        assertTrue(touch.appearance(layout).right());
        assertFalse(touch.appearance(layout).jump());
        touch.touch(2, TouchAction.DOWN, layout, layout.jump().x(), layout.jump().y(), true);
        assertTrue(touch.appearance(layout).jump());
        touch.cancel();
        assertFalse(touch.appearance(layout).jump());
        assertFalse(touch.appearance(layout).steering());
    }

    @Test
    void draggingIsOneUndoAndChangesOnlyTheSelectedControl() {
        var host = mock(PlatformHost.class);
        when(host.touchPreferences()).thenReturn(DEFAULT);
        when(host.saveTouchPreferences(any())).thenReturn(true);
        var panel = new TouchSettingsPanel(host);
        panel.surface(PHONE);
        var original = PHONE.fit(GAMEPLAY, true, DEFAULT);
        var pad = original.pad();
        panel.touch(0, TouchAction.DOWN, pad.x(), pad.y());
        panel.touch(0, TouchAction.MOVE, 190, 130);
        panel.touch(0, TouchAction.UP, 210, 120);
        panel.activate(BIGGER);
        panel.activate(UNDO);
        panel.activate(TRY);
        panel.touch(1, TouchAction.DOWN, 210, 120);
        panel.activate(TRY);
        verify(host, never()).saveTouchPreferences(any());
        panel.activate(DONE);
        var saved = ArgumentCaptor.forClass(TouchPreferences.class);
        verify(host).saveTouchPreferences(saved.capture());
        var actual = PHONE.fit(GAMEPLAY, true, saved.getValue());
        assertEquals(new TouchControls.Disc(210, 120, pad.radius()), actual.pad());
        assertEquals(original.jump(), actual.jump());
        assertEquals(original.pause(), actual.pause());
    }

    @Test
    void cancelledDragRollsBackAndPauseKeepsItsTargetEvenAfterAnOverlap() {
        var host = mock(PlatformHost.class);
        when(host.touchPreferences()).thenReturn(DEFAULT);
        var panel = new TouchSettingsPanel(host);
        panel.surface(PHONE);
        var original = PHONE.fit(GAMEPLAY, true, DEFAULT);
        var jump = original.jump();
        var pause = original.pause();
        panel.touch(0, TouchAction.DOWN, jump.x(), jump.y());
        panel.touch(0, TouchAction.MOVE, 222, 140);
        panel.surface(new Screen(1340, 800, 42, 1256, 800, Insets.NONE, 6.7));
        panel.touch(0, TouchAction.UP, 222, 140);
        panel.surface(PHONE);
        panel.activate(DONE);
        verify(host).saveTouchPreferences(DEFAULT);

        panel.touch(0, TouchAction.DOWN, jump.x(), jump.y());
        panel.touch(0, TouchAction.UP, pause.x(), pause.y());
        var saved = ArgumentCaptor.forClass(TouchPreferences.class);
        panel.activate(DONE);
        verify(host, times(2)).saveTouchPreferences(saved.capture());
        var moved = PHONE.fit(GAMEPLAY, true, saved.getValue());
        assertTrue(moved.overlaps());
        assertTrue(moved.secondaryAt(pause.x(), pause.y()));
        assertEquals(pause, moved.pause());
        assertNotEquals(jump, moved.jump());
        assertFalse(moved.inPadZone(pause.x(), pause.y()));
    }

    @Test
    void editedExtraButtonsSendDistinctActionsAndDoNotReplaceMenuButtons() {
        var profile = TouchProfile.AUTO
                .place(Button.X, new Placement(3000, 4000, 135))
                .place(Button.Y, new Placement(5000, 4000, 125))
                .place(Button.Z, new Placement(7000, 4000, 110));
        var settings = DEFAULT.withProfile(profile);
        var layout = PHONE.fit(SIX_BUTTON_GAMEPLAY, true, settings);
        var touch = new TouchControls(GamepadStateSource.noop());
        touch.context(SIX_BUTTON_GAMEPLAY);
        for (var b : new Button[]{Button.X, Button.Y, Button.Z}) {
            var target = layout.button(b);
            touch.touch(b.ordinal(), TouchAction.DOWN, layout, target.x(), target.y(), true);
        }
        var pressed = touch.appearance(layout);
        assertTrue(pressed.x() && pressed.y() && pressed.z());
        touch.context(SOUND_TEST);
        var menu = PHONE.fit(SOUND_TEST, false, settings);
        assertEquals(PHONE.fit(SOUND_TEST, false, DEFAULT), menu);
        assertEquals(0, menu.scene().x().radius());
        var released = touch.appearance(menu);
        assertFalse(released.x() || released.y() || released.z());
    }

    @Test
    void cancelDiscardsEditsAndFailureKeepsTheEditorOpen() {
        var host = mock(PlatformHost.class);
        when(host.touchPreferences()).thenReturn(DEFAULT);
        var panel = new TouchSettingsPanel(host);
        panel.surface(PHONE);
        panel.activate(MIRROR);
        panel.activate(OPACITY);
        panel.activate(VIBRATION);
        verify(host, never()).saveTouchPreferences(any());
        panel.activate(DONE);
        verify(host).saveTouchPreferences(new TouchPreferences(100, 40, true, false));
        var input = new InputHandler();
        assertFalse(panel.update(input, MenuInput.Pointer.none()));
        panel.activate(CANCEL);
        assertTrue(panel.update(input, MenuInput.Pointer.none()));
        verify(host, times(1)).saveTouchPreferences(any());
    }
}
