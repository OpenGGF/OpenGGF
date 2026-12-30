package com.openggf.control;

import com.openggf.game.GameMode;
import com.openggf.platform.HostWindow;
import com.openggf.platform.TouchPreferences;
import com.openggf.platform.TouchPreferences.Control;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.concurrent.atomic.AtomicLong;

import static com.openggf.control.TouchControlContext.*;
import static com.openggf.game.TouchControlContexts.resolve;
import static org.junit.jupiter.api.Assertions.*;

class TestTouchControlContext {
    @ParameterizedTest
    @CsvSource({
            "LEVEL,GAMEPLAY", "TITLE_CARD,TRANSITION", "SPECIAL_STAGE,SPECIAL", "SPECIAL_STAGE_RESULTS,TRANSITION",
            "TITLE_SCREEN,TITLE", "CONTINUE_SCREEN,CONFIRM", "DATA_SELECT,MENU", "LEVEL_SELECT,MENU",
            "EDITOR,ENGINE", "CREDITS_TEXT,SKIP", "CREDITS_DEMO,SKIP", "MASTER_TITLE_SCREEN,ENGINE",
            "LEGAL_DISCLAIMER,ENGINE", "NATIVE_MOD_NOTICE,ENGINE", "TRY_AGAIN_END,SKIP", "ENDING_CUTSCENE,SKIP",
            "BONUS_STAGE,BONUS", "MOD_SCENE,SCENE", "OPTIONS,MENU", "COMPETITION_MENU,MENU",
            "COMPETITION,COMPETITION", "COMPETITION_RESULTS,CONFIRM", "BLUE_SPHERES,MENU"
    })
    void modeResolvesToItsControls(GameMode mode, TouchControlContext context) {
        assertEquals(context, resolve(mode, false, null, false));
        assertEquals(ENGINE, resolve(mode, true, null, false));
    }

    @Test
    void interactiveTitleAndAttractPlaybackHaveTheirOwnControls() {
        assertEquals(MENU, resolve(GameMode.TITLE_SCREEN, false, new NativeTouchMenu() {}, false));
        assertEquals(SKIP, resolve(GameMode.LEVEL, false, null, true));
        assertEquals(Action.OK, MENU.primary);
        assertEquals(Action.BACK, MENU.secondary);
        assertFalse(MENU.rewind);
        assertFalse(TITLE.visible());
    }

    @Test
    void sizeAndHandednessUseSameHitGeometryAndIdleOpacityRestoresImmediately() {
        var small = TouchControls.Layout.fit(2400, 1080, 235, 1930, 1080,
                HostWindow.Insets.NONE, 16.5, MENU, true, new TouchPreferences(75, 100, false, true));
        var large = TouchControls.Layout.fit(2400, 1080, 235, 1930, 1080,
                HostWindow.Insets.NONE, 16.5, MENU, true, new TouchPreferences(125, 100, true, true));
        assertTrue(large.jump().radius() > small.jump().radius());
        assertTrue(large.pad().x() > large.jump().x());
        assertTrue(large.contains(large.jump().x(), large.jump().y(), false));
        assertEquals(0, large.rewind().radius());

        var clock = new AtomicLong();
        var controls = new TouchControls(GamepadStateSource.noop(), clock::get);
        assertEquals(.8f, controls.opacity(.8f));
        clock.set(4_000_000_000L);
        assertEquals(.36f, controls.opacity(.8f), .001);
        controls.noteTouch();
        assertEquals(.8f, controls.opacity(.8f));
    }

    @Test
    void nativeMenuControlsStayVisibleAfterIdle() {
        var clock = new AtomicLong();
        var controls = new TouchControls(GamepadStateSource.noop(), clock::get);
        controls.context(MENU);
        clock.set(6_000_000_000L);
        assertEquals(.8f, controls.opacity(.8f));
    }

    @Test
    void directConfirmationRequiresTappingTheSelectedRowAgain() {
        var tap = new NativeTouchMenu.RowTap();
        assertFalse(tap.confirms(0, 0));
        assertFalse(tap.confirms(1, 0));
        assertTrue(tap.confirms(1, 1));
        assertFalse(tap.confirms(1, 1));
        tap.clear();
        assertFalse(tap.confirms(1, 1));
    }

    @Test
    void touchPreferencesValidateValuesAndPreserveIndependentChoices() {
        var options = new TouchPreferences(23, -10, true, false);
        assertEquals(new TouchPreferences(100, 100, true, false), options);
        assertEquals(new TouchPreferences(125, 40, true, false), options.nextSize().nextOpacity());
        assertTrue(options.onRight(Control.MOVEMENT));
        assertTrue(options.onRight(Control.REWIND));
        assertFalse(options.onRight(Control.JUMP));
        assertFalse(options.onRight(Control.PAUSE));
        assertEquals(TouchPreferences.DEFAULT, options.swapSides().toggleVibration());
    }
}
