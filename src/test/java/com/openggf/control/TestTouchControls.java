package com.openggf.control;

import com.openggf.game.TouchControlsRenderer;
import com.openggf.graphics.MenuPixelFont;
import com.openggf.graphics.OrthoMatrix;
import com.openggf.graphics.ScreenshotCapture;
import com.openggf.graphics.TexturedQuadRenderer;
import com.openggf.graphics.PixelFontTextRenderer;
import com.openggf.platform.HostWindow;
import com.openggf.platform.TouchPreferences;
import com.openggf.platform.TouchPreferences.Control;
import com.openggf.tools.PresentationOffscreenTestContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.nio.ByteBuffer;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

import static com.openggf.platform.HostWindow.TouchAction.*;
import static com.openggf.platform.gl.GL.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.glfw.GLFW.*;

class TestTouchControls {
    @ParameterizedTest
    @CsvSource({
            "2400,1080,400,420,78,63,78,84",
            "1920,1080,400,420,52,36,36,56",
            "2560,1920,320,264,48,48,48,74",
            "2208,1840,352,372,112,64,48,84"
    })
    void physicalGeometryRespectsSafeArea(int width, int height, int nativeWidth, double dpi,
                                          int left, int top, int right, int bottom) {
        int viewWidth = Math.min(width, height * nativeWidth / 224);
        int viewHeight = Math.min(height, width * 224 / nativeWidth);
        double pixelsPerMm = dpi / 25.4;
        var layout = TouchControls.Layout.fit(width, height, (width - viewWidth) / 2, viewWidth, viewHeight,
                new HostWindow.Insets(left, top, right, bottom), pixelsPerMm, true);
        assertNotNull(layout);
        for (var disc : List.of(layout.pad(), layout.jump(), layout.pause(), layout.rewind())) {
            assertTrue(disc.radius() > 0);
            assertTrue((disc.x() - disc.radius()) * layout.scale() >= left);
            assertTrue((disc.x() + disc.radius()) * layout.scale() <= width - right);
            assertTrue((disc.y() - disc.radius()) * layout.scale() >= top);
            assertTrue((disc.y() + disc.radius()) * layout.scale() <= height - bottom);
        }
        assertEquals(19, layout.jump().radius() * 2 * layout.scale() / pixelsPerMm, 1);
        if (width == 2400) {
            var edge = layout.floatingPad(layout.padRight(), layout.bottom());
            assertTrue((edge.x() + edge.radius()) * layout.scale() <= width / 2.0 - 160 * layout.scale());
            assertTrue((layout.jump().x() - layout.jump().radius()) * layout.scale() >= width / 2.0 + 160 * layout.scale());
            assertTrue((layout.rewind().x() + layout.rewind().radius()) * layout.scale() <= width / 2.0 - 160 * layout.scale());
            assertTrue((layout.pause().x() - layout.pause().radius()) * layout.scale() >= width / 2.0 + 160 * layout.scale());
        } else {
            assertEquals(27, layout.pad().radius() * 2 * layout.scale() / pixelsPerMm, 1);
            var mirrored = TouchControls.Layout.fit(width, height, (width - viewWidth) / 2, viewWidth, viewHeight,
                    new HostWindow.Insets(left, top, right, bottom), pixelsPerMm,
                    TouchControlContext.GAMEPLAY, true, TouchPreferences.DEFAULT.swapSides());
            double livesTop = (layout.height() - 224) / 2 + 196;
            assertTrue(layout.pad().y() + layout.pad().radius() <= livesTop);
            assertTrue(mirrored.jump().y() + mirrored.jump().radius() <= livesTop);
        }
        assertTrue(layout.pause().y() + layout.pause().radius() + layout.hitPadding()
                < layout.jump().y() - layout.jump().radius() - layout.hitPadding());
    }

    @Test
    void eachControlCanShareEitherSideWithoutLosingItsHitTarget() {
        for (int mask = 0; mask < 16; mask++) {
            var right = EnumSet.noneOf(Control.class);
            for (Control control : Control.values()) {
                if ((mask & (1 << control.ordinal())) != 0) right.add(control);
            }
            var preferences = new TouchPreferences(125, 100, right, true);
            var phone = TouchControls.Layout.fit(2400, 1080, 235, 1930, 1080,
                    new HostWindow.Insets(78, 63, 24, 84), 420 / 25.4,
                    TouchControlContext.GAMEPLAY, true, preferences);
            var tablet = TouchControls.Layout.fit(1920, 1440, 0, 1920, 1075,
                    HostWindow.Insets.NONE, 320 / 25.4, TouchControlContext.GAMEPLAY, true, preferences);
            for (var layout : List.of(phone, tablet)) {
                assertEquals(right.contains(Control.MOVEMENT), layout.pad().x() > layout.width() / 2);
                assertEquals(right.contains(Control.JUMP), layout.jump().x() > layout.width() / 2);
                assertEquals(right.contains(Control.PAUSE), layout.pause().x() > layout.width() / 2);
                assertEquals(right.contains(Control.REWIND), layout.rewind().x() > layout.width() / 2);
                var discs = List.of(layout.pad(), layout.jump(), layout.pause(), layout.rewind());
                for (var disc : discs) {
                    assertTrue(disc.radius() > 0);
                    assertEquals(disc == layout.pad(), layout.inPadZone(disc.x(), disc.y()));
                    for (var other : discs) {
                        if (disc == other) continue;
                        assertTrue(Math.hypot(disc.x() - other.x(), disc.y() - other.y())
                                > disc.radius() + other.radius() + 2 * layout.hitPadding(), right.toString());
                    }
                }
            }
        }
    }

    @Test
    void floatingPadFitsBelowThePauseAndRewindButtonsWithTightVerticalInsets() {
        var preferences = new TouchPreferences(125, 100, Set.of(Control.JUMP), true);
        var layout = TouchControls.Layout.fit(400, 420, 40, 320, 224,
                new HostWindow.Insets(0, 124, 0, 220), 4,
                TouchControlContext.GAMEPLAY, true, preferences);
        assertFloatingPadFits(layout);
    }

    @ParameterizedTest
    @CsvSource({
            "420,300,224,200,0",
            "360,700,224,342,20",
            "840,720,448,430,0"
    })
    void floatingPadFitsInTheShorterMovementSide(int width, int height, int viewportHeight,
                                                int top, int bottom) {
        var preferences = new TouchPreferences(125, 100, Set.of(Control.JUMP), true);
        var layout = TouchControls.Layout.fit(width, height, 0, width, viewportHeight,
                new HostWindow.Insets(0, top, 0, bottom), 6,
                TouchControlContext.GAMEPLAY, true, preferences);
        assertFloatingPadFits(layout);
    }

    private static void assertFloatingPadFits(TouchControls.Layout layout) {
        int radius = layout.pad().radius();
        assertTrue(radius > 0);
        assertEquals(layout.padTop() + radius, layout.floatingPad(0, 0).y());
        assertEquals(layout.padBottom() - radius, layout.floatingPad(layout.width(), layout.height()).y());
        assertTrue(layout.padTop() + radius <= layout.padBottom() - radius);
    }

    @Test
    void horizontalSafeInsetsCanCollapseTheMovementSideWithoutAPadOrOutOfBoundsInset() {
        var layout = TouchControls.Layout.fit(320, 224, 0, 320, 224,
                new HostWindow.Insets(170, 0, 0, 0), 4, true);
        assertEquals(0, layout.pad().radius());
        assertEquals(layout.left(), layout.pad().x());
        assertEquals((layout.left() + layout.padRight()) / 2, layout.floatingPad(0, 100).x());
    }

    @Test
    void floatingPadFallsBackToTheMiddleOfAnInvertedVerticalRange() {
        var layout = TouchControls.Layout.fit(420, 300, 0, 420, 224,
                new HostWindow.Insets(0, 237, 0, 0), 4, true);
        assertEquals(0, layout.pad().radius());
        assertTrue(layout.padTop() > layout.padBottom());
        assertEquals((layout.padTop() + layout.padBottom()) / 2, layout.floatingPad(30, 260).y());
    }

    @Test
    void sameSideJumpCanBeHeldWhileSteeringAndUsesTheSameSideForMenuConfirm() {
        var preferences = new TouchPreferences(100, 100, Set.of(Control.JUMP, Control.MOVEMENT), true);
        var layout = TouchControls.Layout.fit(1920, 1440, 0, 1920, 1075,
                HostWindow.Insets.NONE, 320 / 25.4, TouchControlContext.GAMEPLAY, true, preferences);
        var controls = enabledControls();
        var jump = layout.jump();
        var pad = layout.pad();
        assertTrue(controls.touch(1, DOWN, layout, jump.x(), jump.y() + jump.radius() + 1, true));
        controls.touch(2, DOWN, layout, pad.x(), pad.y(), true);
        controls.touch(2, MOVE, layout, pad.x() - pad.radius(), pad.y(), true);
        controls.acknowledge();
        assertTrue(sample(controls).buttonDown(GLFW_GAMEPAD_BUTTON_X));
        assertTrue(sample(controls).buttonDown(GLFW_GAMEPAD_BUTTON_DPAD_LEFT));

        controls.context(TouchControlContext.MENU);
        var menu = TouchControls.Layout.fit(1920, 1440, 0, 1920, 1075,
                HostWindow.Insets.NONE, 320 / 25.4, TouchControlContext.MENU, false, preferences);
        assertTrue(menu.jump().x() > menu.width() / 2);
        assertTrue(menu.pause().x() < menu.width() / 2);
        assertTrue(menu.secondaryAt(menu.pause().x(), menu.pause().y()));
        controls.touch(3, DOWN, menu, menu.jump().x(), menu.jump().y(), false);
        assertTrue(sample(controls).buttonDown(GLFW_GAMEPAD_BUTTON_START));
    }

    @Test
    void modControlsLeaveTheStandardSceneFooterReadableInLetterboxAndFullscreen() {
        // The 960×640 emulator letterboxes a widescreen shelf. Check the native canvas too.
        for (int viewportHeight : List.of(500, 640)) {
            for (var preferences : List.of(TouchPreferences.DEFAULT, TouchPreferences.DEFAULT.swapSides())) {
                var layout = TouchControls.Layout.fit(960, 640, 0, 960, viewportHeight,
                        HostWindow.Insets.NONE, 240 / 25.4, TouchControlContext.SCENE, true, preferences);
                double footer = (layout.height() - 224) / 2 + com.openggf.mods.ui.MenuTheme.FOOTER_Y;
                for (var disc : List.of(layout.pad(), layout.jump(), layout.scene().b(), layout.scene().c())) {
                    assertTrue(disc.radius() > 0);
                    assertTrue(disc.y() + disc.radius() + layout.hitPadding() <= footer, disc.toString());
                }
            }
        }
    }

    @Test
    void sceneStickKeepsItsNaturalHeightOnWidescreenAndAtTabletSizes() {
        var phone = TouchControls.Layout.fit(1280, 720, 0, 1280, 720, HostWindow.Insets.NONE,
                294 / 25.4, TouchControlContext.SCENE, false, TouchPreferences.DEFAULT);
        assertEquals(145, phone.pad().y());
        for (int size : TouchPreferences.SIZES) {
            var layout = TouchControls.Layout.fit(2048, 1536, 0, 2048, 1434, HostWindow.Insets.NONE,
                    264 / 25.4, TouchControlContext.SCENE, false, new TouchPreferences(size, 100, false, true));
            assertEquals(layout.bottom() - 5, layout.pad().y() + layout.pad().radius());
        }
    }

    @ParameterizedTest
    @CsvSource({"1280,720,720,294", "960,720,538,280", "720,720,504,294", "720,720,404,280",
            "1280,720,720,320", "720,720,504,400"})
    void sceneSizesRemainDistinctAndUsable(int width, int height, int viewportHeight, int dpi) {
        for (boolean swapped : List.of(false, true)) {
            int pad = 0, action = 0;
            for (int size : TouchPreferences.SIZES) {
                var layout = TouchControls.Layout.fit(width, height, 0, width, viewportHeight,
                        HostWindow.Insets.NONE, dpi / 25.4, TouchControlContext.SCENE, false,
                        new TouchPreferences(size, 100, swapped, true));
                assertTrue(layout.pad().radius() > pad, layout::toString);
                for (var disc : List.of(layout.jump(), layout.scene().b(), layout.scene().c())) {
                    assertTrue(disc.radius() > action, layout::toString);
                    if (size == 100) assertTrue(2 * disc.radius() * layout.scale() >= 8 * dpi / 25.4, layout::toString);
                }
                pad = layout.pad().radius();
                action = layout.jump().radius();
            }
        }
    }

    @Test
    void modScenePadSendsDistinctActionsAndStartWithoutTakingOverThePicture() {
        var controls = enabledControls();
        controls.context(TouchControlContext.SCENE);
        for (var preferences : List.of(TouchPreferences.DEFAULT,
                new TouchPreferences(125, 100, Set.of(Control.JUMP, Control.MOVEMENT), true))) {
            var layout = TouchControls.Layout.fit(1520, 720, 117, 1286, 720,
                    HostWindow.Insets.NONE, 300 / 25.4, TouchControlContext.SCENE, false, preferences);
            assertFalse(layout.contains(layout.width() / 2, layout.height() / 2, false));
            var discs = List.of(layout.jump(), layout.scene().b(), layout.scene().c(), layout.scene().start());
            int[] actions = {GamepadInputManager.ACTION_A_BUTTON, GamepadInputManager.ACTION_B_BUTTON,
                    GamepadInputManager.ACTION_C_BUTTON, GamepadInputManager.START_BUTTON};
            var pad = layout.pad();
            controls.touch(1, DOWN, layout, pad.x() + pad.radius() / 2, pad.y(), false);
            for (int i = 0; i < actions.length; i++) {
                var disc = discs.get(i);
                assertTrue(layout.contains(disc.x(), disc.y(), false));
                assertFalse(layout.secondaryAt(disc.x(), disc.y()));
                controls.touch(2, DOWN, layout, disc.x(), disc.y(), false);
                controls.touch(2, UP, layout, disc.x(), disc.y(), false);
                var state = sample(controls);
                assertTrue(state.buttonDown(GLFW_GAMEPAD_BUTTON_DPAD_RIGHT));
                for (int j = 0; j < actions.length; j++) assertEquals(i == j, state.buttonDown(actions[j]));
                controls.acknowledge();
            }
            controls.cancel();
        }
    }

    @Test
    void modGameplayAddsAStartDiscOutsideThePadAndStockGameplayHasNone() {
        assertEquals(TouchControlContext.GAMEPLAY,
                com.openggf.game.TouchControlContexts.withModStart(TouchControlContext.GAMEPLAY, false));
        assertEquals(TouchControlContext.MOD_GAMEPLAY,
                com.openggf.game.TouchControlContexts.withModStart(TouchControlContext.GAMEPLAY, true));
        assertEquals(TouchControlContext.MENU,
                com.openggf.game.TouchControlContexts.withModStart(TouchControlContext.MENU, true));
        for (var preferences : List.of(TouchPreferences.DEFAULT,
                new TouchPreferences(125, 100, Set.of(Control.PAUSE, Control.REWIND), true))) {
            var stock = TouchControls.Layout.fit(2400, 1080, 235, 1930, 1080,
                    HostWindow.Insets.NONE, 16.5, TouchControlContext.GAMEPLAY, true, preferences);
            assertNull(stock.scene());
            var layout = TouchControls.Layout.fit(2400, 1080, 235, 1930, 1080,
                    HostWindow.Insets.NONE, 16.5, TouchControlContext.MOD_GAMEPLAY, true, preferences);
            assertEquals(stock.pad(), layout.pad());
            assertEquals(stock.jump(), layout.jump());
            assertEquals(stock.pause(), layout.pause());
            assertEquals(stock.rewind(), layout.rewind());
            var start = layout.scene().start();
            assertTrue(start.radius() > 0);
            for (var other : List.of(layout.pause(), layout.rewind(), layout.jump())) {
                assertTrue(Math.hypot(start.x() - other.x(), start.y() - other.y()) >= start.radius() + other.radius(),
                        () -> start + " overlaps " + other + " in " + layout);
            }
            assertFalse(layout.inPadZone(start.x(), start.y()));
            var controls = enabledControls();
            controls.context(TouchControlContext.MOD_GAMEPLAY);
            controls.touch(1, DOWN, layout, start.x(), start.y(), true);
            controls.touch(1, UP, layout, start.x(), start.y(), true);
            var state = sample(controls);
            assertTrue(state.buttonDown(GLFW_GAMEPAD_BUTTON_START));
            assertFalse(state.buttonDown(GamepadInputManager.ACTION_A_BUTTON));
        }
    }

    @Test
    void modLevelsCanUseBAndCSeparatelyFromJump() {
        record Screen(int width, int height, double dpi, HostWindow.Insets insets) {}
        for (var screen : List.of(new Screen(960, 720, 280, HostWindow.Insets.NONE),
                new Screen(1280, 720, 280, HostWindow.Insets.NONE),
                new Screen(1600, 720, 280, HostWindow.Insets.NONE),
                new Screen(2400, 1080, 420, new HostWindow.Insets(96, 0, 0, 0)))) {
            for (int size : TouchPreferences.SIZES) {
                for (int mask = 0; mask < 16; mask++) {
                    var right = EnumSet.noneOf(Control.class);
                    for (var control : Control.values()) if ((mask & (1 << control.ordinal())) != 0) right.add(control);
                    var preferences = new TouchPreferences(size, 100, right, true);
                    var layout = TouchControls.Layout.fit(screen.width(), screen.height(), 0, screen.width(),
                            screen.height(), screen.insets(), screen.dpi() / 25.4,
                            TouchControlContext.MOD_GAMEPLAY, true, preferences);
                    var controls = enabledControls();
                    controls.context(TouchControlContext.MOD_GAMEPLAY);
                    for (var disc : List.of(layout.scene().b(), layout.scene().c())) {
                        assertTrue(disc.radius() > 0, layout::toString);
                        for (var other : List.of(layout.jump(), layout.scene().start(), layout.pad(), layout.rewind(),
                                layout.pause(), layout.scene().b(), layout.scene().c())) {
                            if (disc == other) continue;
                            assertTrue(Math.hypot(disc.x() - other.x(), disc.y() - other.y())
                                    > disc.radius() + other.radius() + 2 * layout.hitPadding(), layout::toString);
                        }
                        assertFalse(layout.inPadZone(disc.x(), disc.y()));
                        controls.touch(1, DOWN, layout, disc.x(), disc.y(), true);
                        controls.touch(1, UP, layout, disc.x(), disc.y(), true);
                        var state = sample(controls);
                        assertEquals(disc == layout.scene().b(), state.buttonDown(GamepadInputManager.ACTION_B_BUTTON));
                        assertEquals(disc == layout.scene().c(), state.buttonDown(GamepadInputManager.ACTION_C_BUTTON));
                        assertFalse(state.buttonDown(GamepadInputManager.ACTION_A_BUTTON));
                        controls.acknowledge();
                    }
                }
            }
        }
    }

    @Test
    void floatingPadHasNeutralCentreEightDirectionsAndAWiderDownSector() {
        var controls = enabledControls();
        var layout = geometry(true);
        int x = layout.pad().x(), y = layout.pad().y() - 14;
        controls.touch(2, DOWN, layout, x, y, true);
        assertFalse(sample(controls).buttonDown(GLFW_GAMEPAD_BUTTON_DPAD_DOWN));
        int[] buttons = {GLFW_GAMEPAD_BUTTON_DPAD_RIGHT, GLFW_GAMEPAD_BUTTON_DPAD_DOWN,
                GLFW_GAMEPAD_BUTTON_DPAD_LEFT, GLFW_GAMEPAD_BUTTON_DPAD_UP};
        double travel = layout.pad().radius() * .35;
        for (int sector = 0; sector < 8; sector++) {
            double angle = sector * Math.PI / 4;
            controls.touch(2, MOVE, layout, x + travel * Math.cos(angle), y + travel * Math.sin(angle), true);
            var state = sample(controls);
            for (int index = 0; index < buttons.length; index++) {
                int distance = Math.floorMod(sector - 2 * index + 4, 8) - 4;
                assertEquals(Math.abs(distance) <= 1, state.buttonDown(buttons[index]), "sector " + sector);
            }
            controls.acknowledge();
        }
        controls.touch(2, MOVE, layout, x + travel * .55, y + travel, true);
        assertTrue(sample(controls).buttonDown(GLFW_GAMEPAD_BUTTON_DPAD_DOWN));
        assertFalse(sample(controls).buttonDown(GLFW_GAMEPAD_BUTTON_DPAD_RIGHT));
    }

    @Test
    void clampedStickShowsContactBeforeMotionAndStopsTeachingAfterSteering() {
        var controls = enabledControls();
        var layout = geometry(true);
        int x = layout.left() + 1, y = layout.pad().y();
        assertTrue(controls.appearance(layout).showSlideHint());
        controls.touch(1, DOWN, layout, x, y, true);
        var pressed = controls.appearance(layout);
        assertTrue(pressed.pad().x() > x);
        assertEquals(pressed.pad().x(), pressed.thumb().x());
        assertFalse(pressed.steering());
        controls.touch(1, MOVE, layout, x + 2, y, true);
        assertTrue(controls.appearance(layout).thumb().x() > pressed.pad().x());
        assertFalse(controls.appearance(layout).steering());
        controls.touch(1, MOVE, layout, x + 20, y, true);
        var moved = controls.appearance(layout);
        assertTrue(moved.right());
        assertFalse(moved.showSlideHint());
        controls.touch(1, CANCEL, layout, x, y, true);
        assertNull(controls.appearance(layout).thumb());
        assertFalse(controls.appearance(layout).steering());
        assertFalse(controls.appearance(layout).showSlideHint());
    }

    @Test
    void steeringAcrossActionButtonsKeepsItsOwnerAndNeverFiresTheAction() {
        var controls = enabledControls();
        var layout = geometry(true);
        var pad = layout.pad();
        var rewind = layout.rewind();
        var jump = layout.jump();
        assertTrue(layout.inPadZone(pad.x() + pad.radius(), pad.y()));
        controls.touch(1, DOWN, layout, pad.x(), pad.y(), true);
        controls.touch(1, MOVE, layout, rewind.x(), rewind.y(), true);
        assertTrue(sample(controls).buttonDown(GLFW_GAMEPAD_BUTTON_DPAD_UP));
        assertFalse(sample(controls).buttonDown(GLFW_GAMEPAD_BUTTON_LEFT_BUMPER));
        controls.touch(1, MOVE, layout, jump.x(), jump.y(), true);
        assertTrue(sample(controls).buttonDown(GLFW_GAMEPAD_BUTTON_DPAD_RIGHT));
        assertFalse(sample(controls).buttonDown(GLFW_GAMEPAD_BUTTON_X));
        controls.touch(2, DOWN, layout, jump.x(), jump.y(), true);
        assertTrue(sample(controls).buttonDown(GLFW_GAMEPAD_BUTTON_X));
        assertTrue(sample(controls).buttonDown(GLFW_GAMEPAD_BUTTON_DPAD_RIGHT));
        controls.touch(1, UP, layout, jump.x(), jump.y(), true);
        controls.touch(2, MOVE, layout, pad.x(), pad.y(), true);
        assertNull(controls.appearance(layout).thumb(), "A jump finger cannot take over steering mid-gesture");
    }

    @Test
    void jumpHaloSurvivesReleaseWhileDownIsHeldAndContactCanSlide() {
        var controls = enabledControls();
        var layout = geometry(true);
        int x = layout.pad().x(), y = layout.pad().y();
        controls.touch(1, DOWN, layout, x, y, true);
        controls.touch(1, MOVE, layout, x, y + layout.pad().radius() * .35, true);
        var jump = layout.jump();
        controls.touch(2, DOWN, layout, jump.x(), jump.y() - jump.radius() - 1, true);
        controls.touch(2, UP, layout, jump.x(), jump.y(), true);
        for (int i = 0; i < 3; i++) {
            assertTrue(sample(controls).buttonDown(GLFW_GAMEPAD_BUTTON_X));
            assertTrue(sample(controls).buttonDown(GLFW_GAMEPAD_BUTTON_DPAD_DOWN));
        }
        controls.acknowledge();
        assertFalse(sample(controls).buttonDown(GLFW_GAMEPAD_BUTTON_X));
        controls.touch(2, DOWN, layout, jump.x(), jump.y(), true);
        controls.acknowledge();
        controls.touch(2, MOVE, layout, jump.x(), jump.y() - jump.radius() - layout.hitPadding() - 1, true);
        assertFalse(sample(controls).buttonDown(GLFW_GAMEPAD_BUTTON_X));
        controls.touch(2, MOVE, layout, jump.x(), jump.y(), true);
        assertTrue(sample(controls).buttonDown(GLFW_GAMEPAD_BUTTON_X));
    }

    @Test
    void rewindIsHeldOnlyAndStopsWhenPermissionIsWithdrawn() {
        var controls = enabledControls();
        var layout = geometry(true);
        var rewind = layout.rewind();
        controls.touch(1, DOWN, layout, rewind.x(), rewind.y(), true);
        assertTrue(sample(controls).buttonDown(GLFW_GAMEPAD_BUTTON_LEFT_BUMPER));
        controls.touch(1, UP, layout, rewind.x(), rewind.y(), true);
        assertFalse(sample(controls).buttonDown(GLFW_GAMEPAD_BUTTON_LEFT_BUMPER));
        controls.touch(1, DOWN, layout, rewind.x(), rewind.y(), true);
        controls.rewindAllowed(false);
        assertFalse(sample(controls).buttonDown(GLFW_GAMEPAD_BUTTON_LEFT_BUMPER));
        assertEquals(0, geometry(false).rewind().radius());
    }

    @Test
    void controllerActivityHidesTouchAndNextTouchRestoresIt() {
        boolean[] buttons = new boolean[15];
        var controller = new AtomicReference<>(GamepadStateSource.DeviceState.connected(5, "Pad", buttons, 0, 0));
        var controls = new TouchControls(() -> List.of(controller.get()));
        controls.enabled(true);
        assertTrue(controls.visible());
        assertNotEquals(5, sample(controls).joystickId());

        buttons[0] = true;
        controller.set(GamepadStateSource.DeviceState.connected(5, "Pad", buttons, 0, 0));
        assertEquals(5, sample(controls).joystickId());
        assertFalse(controls.visible());

        var jump = geometry(false).jump();
        controls.touch(1, DOWN, geometry(false), jump.x(), jump.y(), true);
        assertTrue(sample(controls).buttonDown(GLFW_GAMEPAD_BUTTON_X));
        assertTrue(controls.visible());
    }

    @Test
    void menuTapLatchesThroughReleaseAndDragScrollsWithoutClick() {
        var pointer = new TouchMenuPointer();
        var input = new InputHandler();
        pointer.touch(input, 1, DOWN, 10, 10, 1);
        pointer.touch(input, 1, UP, 10, 10, 1);
        assertTrue(input.isMouseButtonPressed(GLFW_MOUSE_BUTTON_LEFT));
        input.update();
        assertFalse(input.isMouseButtonPressed(GLFW_MOUSE_BUTTON_LEFT));
        pointer.touch(input, 1, DOWN, 40, 60, 1);
        pointer.touch(input, 1, MOVE, 40, 15, 1);
        pointer.touch(input, 1, UP, 40, 15, 1);
        assertFalse(input.isMouseButtonPressed(GLFW_MOUSE_BUTTON_LEFT));
        assertTrue(MouseWheel.of(input).notches() < 0);
    }

    @Test
    void overlayDrawsRoundDiscsAndGoldPressesInPillarboxPixels() {
        var layout = geometry(false);
        var pad = layout.pad();
        var jump = layout.jump();
        var controls = enabledControls();
        controls.touch(1, DOWN, layout, jump.x(), jump.y(), true);
        try (var context = PresentationOffscreenTestContext.openConfigured(480, 240,
                PresentationOffscreenTestContext.LegacyProfile.ENGINE_CORE)) {
            var renderer = PixelFontTextRenderer.menu();
            try {
                glViewport(0, 0, 480, 240);
                glClearColor(0, 0, 0, 1);
                glClear(GL_COLOR_BUFFER_BIT);
                float[] callerProjection = OrthoMatrix.ortho2D(0, 320, 0, 224);
                renderer.setProjectionMatrix(callerProjection);
                new TouchControlsRenderer().draw(layout, controls.appearance(layout), renderer,
                        TouchControlContext.GAMEPLAY, TouchStageControls.Directions.ALL, 1f);
                assertSame(callerProjection, renderer.swapProjectionMatrix(callerProjection));
                assertTrue(channelAt(pad.x(), pad.y(), 2) > 0);
                assertEquals(0, channelAt(pad.x() - pad.radius(), pad.y() - pad.radius(), 2));
                assertEquals(0, channelAt(240, pad.y(), 2));
                assertTrue(channelAt(jump.x(), jump.y(), 0) > 200);
            } finally {
                renderer.cleanup();
            }
        }
    }

    @Test
    void unchangedControlsReuseResidentVerticesAndRebuildAfterOtherDraws() {
        class CountingQuads extends TexturedQuadRenderer {
            int uploads;
            @Override public void drawColoredTextureBatch(int texture, float[] data, int count) {
                uploads++;
                super.drawColoredTextureBatch(texture, data, count);
            }
        }
        try (var context = PresentationOffscreenTestContext.openConfigured(480, 240,
                PresentationOffscreenTestContext.LegacyProfile.ENGINE_CORE)) {
            var quads = new CountingQuads();
            var renderer = new PixelFontTextRenderer(new MenuPixelFont()) {
                @Override protected TexturedQuadRenderer createRenderer() { return quads; }
            };
            try {
                glViewport(0, 0, 480, 240);
                glClearColor(0, 0, 0, 1);
                renderer.setProjectionMatrix(OrthoMatrix.ortho2D(0, 320, 0, 224));
                var controls = enabledControls();
                var layout = geometry(true);
                var overlay = new TouchControlsRenderer();
                java.util.function.Function<Float, int[]> picture = opacity -> {
                    glClear(GL_COLOR_BUFFER_BIT);
                    overlay.draw(layout, controls.appearance(layout), renderer,
                            TouchControlContext.GAMEPLAY, TouchStageControls.Directions.ALL, opacity);
                    return ScreenshotCapture.captureFramebuffer(480, 240).pixels();
                };
                int[] first = picture.apply(1f);
                int initial = quads.uploads;
                assertTrue(initial > 0);
                assertArrayEquals(first, picture.apply(1f));
                assertEquals(initial, quads.uploads);
                var font = (MenuPixelFont) renderer.font();
                font.fillRect(0, 0, 4, 4, 1, 1, 1, 1);
                assertArrayEquals(first, picture.apply(1f));
                assertTrue(quads.uploads > initial + 1);
                var jump = layout.jump();
                controls.touch(1, DOWN, layout, jump.x(), jump.y(), true);
                int[] pressed = picture.apply(1f);
                assertFalse(java.util.Arrays.equals(first, pressed));
                assertArrayEquals(pressed, picture.apply(1f));
                glEnable(GL_BLEND);
                glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA);
                assertFalse(java.util.Arrays.equals(picture.apply(1f), picture.apply(.4f)));
            } finally {
                renderer.cleanup();
            }
        }
    }

    private static TouchControls enabledControls() {
        var controls = new TouchControls(GamepadStateSource.noop());
        controls.enabled(true);
        return controls;
    }

    private static GamepadStateSource.DeviceState sample(TouchControls controls) {
        return controls.pollDevices().getFirst();
    }

    private static TouchControls.Layout geometry(boolean rewind) {
        return TouchControls.Layout.fit(480, 240, 40, 400, 224, HostWindow.Insets.NONE, 6.3, rewind);
    }

    private static int channelAt(int x, int topY, int channel) {
        ByteBuffer pixel = ByteBuffer.allocateDirect(4);
        glReadPixels(x, 239 - topY, 1, 1, GL_RGBA, GL_UNSIGNED_BYTE, pixel);
        return Byte.toUnsignedInt(pixel.get(channel));
    }
}
