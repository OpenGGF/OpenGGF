package com.openggf;

import com.openggf.audio.AudioRequestObserver;
import com.openggf.control.GamepadStateSource;
import com.openggf.control.InputHandler;
import com.openggf.control.TouchControlContext;
import com.openggf.control.TouchControls;
import com.openggf.game.CharacterKey;
import com.openggf.game.GameMode;
import com.openggf.game.GameServices;
import com.openggf.game.LevelDebugPlacement;
import com.openggf.game.LevelSelectProvider;
import com.openggf.game.session.GameplayRunPolicy;
import com.openggf.game.sonic1.titlescreen.Sonic1TitleScreenManager;
import com.openggf.game.sonic2.levelselect.Sonic2LevelSelect;
import com.openggf.game.sonic3k.Sonic3kCheatFlags;
import com.openggf.game.sonic3k.audio.Sonic3kSmpsConstants;
import com.openggf.game.sonic3k.levelselect.Sonic3kLevelSelectManager;
import com.openggf.game.soniccd.CdDiscDataSource;
import com.openggf.game.soniccd.CdTestMedia;
import com.openggf.game.soniccd.SonicCdGameModule;
import com.openggf.game.soniccd.title.CdTitleScreen;
import com.openggf.mods.run.RunEndReason;
import com.openggf.mods.run.RunHost;
import com.openggf.mods.run.RunSpec;
import com.openggf.platform.HostWindow;
import com.openggf.platform.TouchPreferences;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.TestEnvironment;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.tools.GameplayCaptureSession;
import org.junit.jupiter.api.Test;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static com.openggf.control.TouchControlContext.*;
import static com.openggf.platform.HostWindow.TouchAction.*;
import static org.junit.jupiter.api.Assertions.*;

/** Real virtual pad, input edges and native menus. No logical override or injected unlocks for the codes. */
class TestTouchTitleCodes {
    private final GameplayCaptureSession.Settings settings = new GameplayCaptureSession.Settings(
            320, "sonic", "", "off", null, null, null, null, true, false);
    private final TouchControls controls = new TouchControls(GamepadStateSource.noop());
    private GameLoop loop;
    private TouchControls.Layout layout;

    @Test
    @RequiresRom(SonicGame.SONIC_1)
    void rollThroughDiagonalsThenHoldAWhileTappingThePicture() throws Exception {
        TestEnvironment.resetAll();
        try (var session = new GameplayCaptureSession(settings)) {
            session.startAtTitle();
            session.boot(RomTestUtils.ensureSonic1RomAvailable().toPath(), 0, 0, settings);
            connect(session, TITLE_PAD);
            var pad = layout.pad();
            finger(1, DOWN, pad, 0, -1);
            finger(1, MOVE, pad, 0, 0);
            finger(1, MOVE, pad, 0, 1);
            finger(1, MOVE, pad, -1, 1);
            finger(1, MOVE, pad, -1, 0);
            finger(1, MOVE, pad, 0, 0);
            finger(1, MOVE, pad, 1, 0);
            finger(1, UP, pad, 1, 0);
            finger(2, DOWN, layout.jump(), 0, 0);
            controls.tapStart();
            step();
            assertEquals(GameMode.LEVEL_SELECT, loop.getCurrentGameMode());
        }
    }

    @Test
    @RequiresRom(SonicGame.SONIC_1)
    void cPressesCountWithoutStarting() throws Exception {
        TestEnvironment.resetAll();
        try (var session = new GameplayCaptureSession(settings)) {
            session.startAtTitle();
            session.boot(RomTestUtils.ensureSonic1RomAvailable().toPath(), 0, 0, settings);
            connect(session, TITLE_PAD);
            tap("CCUDLR");
            assertTrue(((Sonic1TitleScreenManager) loop.getTitleScreenProvider()).isSlowMotionUnlocked());
            assertTrue(LevelDebugPlacement.of(GameServices.gameState()).isCheatUnlocked());
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    @RequiresRom(SonicGame.SONIC_1)
    void heldTitleFingerArmsPlacementAndLevelButtonsOperateIt(boolean viaSelect) throws Exception {
        TestEnvironment.resetAll();
        try (var session = new GameplayCaptureSession(settings)) {
            session.startAtTitle();
            session.boot(RomTestUtils.ensureSonic1RomAvailable().toPath(), 0, 0, settings);
            connect(session, TITLE_PAD);
            if (viaSelect) tap("UDLRU"); // Unlock level select, then reset the direction sequence.
            tap("CCUDLR");
            var a = layout.jump();
            finger(2, DOWN, a, 0, 0);
            tap("S");
            if (viaSelect) {
                awaitMode(GameMode.LEVEL_SELECT);
                for (int i = 0; i < 60; i++) step();
                controls.touch(2, MOVE, layout, a.x(), a.y(), false);
                step();
                assertEquals(GameMode.LEVEL_SELECT, loop.getCurrentGameMode(), "held A must not confirm");
                tap("S");
            }
            awaitMode(GameMode.TITLE_CARD);
            assertTrue(controls.visible() && layout.jump().radius() > 0, "show the carried A");
            controls.touch(2, MOVE, layout, a.x(), a.y(), false);
            awaitMode(GameMode.LEVEL);
            finger(2, UP, layout.jump(), 0, 0);
            for (int i = 0; i < 120; i++) step();
            var placement = LevelDebugPlacement.of(GameServices.gameState());
            assertTrue(placement.capture().cheatEnabled());
            finger(1, DOWN, layout.jump(), 0, 0);
            finger(1, MOVE, layout.scene().b(), 0, 0);
            finger(1, UP, layout.scene().b(), 0, 0);
            assertFalse(placement.isActive(), "sliding off A must not press B");
            tap("B");
            assertTrue(placement.isActive());
            var player = GameServices.sprites().getMainPlayable();
            int x = player.getCentreX();
            var pad = layout.pad();
            finger(1, DOWN, pad, 1, 0);
            controls.touch(1, MOVE, layout, pad.x() + pad.radius() * 1.5, pad.y(), false);
            step();
            assertTrue(controls.appearance(layout).right(), "keep steering past the pad edge");
            finger(1, UP, pad, 1, 0);
            assertTrue(player.getCentreX() > x);
            tap("A");
            assertEquals(1, placement.capture().selected());
            var objects = GameServices.level().getObjectManager();
            int count = objects.getActiveObjectSlotCount();
            tap("C");
            assertTrue(objects.getActiveObjectSlotCount() > count);
            tap("B");
            assertFalse(placement.isActive());
            assertTrue(placement.capture().cheatEnabled());
            loop.hostedRuns.begin(new RunSpec("s1", 0, 0, "sonic", GameplayRunPolicy.competition()), new RunHost() {});
            try {
                assertEquals(GAMEPLAY, loop.touchMenus.touchControlContext(false));
            } finally {
                loop.hostedRuns.end(RunEndReason.LEFT);
            }
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    @RequiresRom(SonicGame.SONIC_2)
    void levelSelectOffersAAfterTheDebugSoundSequence(boolean carryThroughSoundTest) throws Exception {
        TestEnvironment.resetAll();
        try (var session = new GameplayCaptureSession(settings)) {
            session.startAtTitle();
            session.boot(RomTestUtils.ensureSonic2RomAvailable().toPath(), 0, 0, settings);
            connect(session, TITLE_CHOICES);
            loop.initializeLevelSelectMode();
            await(MENU);
            for (int i = 0; i < 60; i++) step();
            tap("U");
            await(SOUND_TEST);
            tap("RCRRRRRRRRCC"); // 01, 09, 09
            tap("LLLLLLLCLCCRCRRC"); // 02, 01, 01, 02, 04
            if (carryThroughSoundTest) {
                var sound = (Sonic2LevelSelect) loop.getLevelSelectProvider();
                finger(2, DOWN, layout.jump(), 0, 0);
                int value = sound.getSoundTestValue();
                tap("D");
                await(DEBUG_SELECT);
                assertTrue(controls.appearance(layout).jump(), "A stays held without confirming the level");
                tap("U");
                await(SOUND_TEST);
                finger(2, MOVE, layout.scene().b(), 0, 0);
                assertTrue(controls.appearance(layout).jump());
                assertFalse(controls.appearance(layout).b());
                assertEquals(value, sound.getSoundTestValue(), "held A must not advance the number again");
                tap("D");
                await(DEBUG_SELECT);
                assertTrue(controls.appearance(layout).jump());
                tap("S");
            } else {
                tap("D");
                await(DEBUG_SELECT);
                finger(2, DOWN, layout.jump(), 0, 0); // A alone confirms the highlighted level.
            }
            awaitMode(GameMode.LEVEL);
            assertTrue(LevelDebugPlacement.of(GameServices.gameState()).capture().cheatEnabled());
        }
    }

    private void awaitMode(GameMode mode) {
        for (int i = 0; i < 1500 && loop.getCurrentGameMode() != mode; i++) step();
        assertEquals(mode, loop.getCurrentGameMode());
        await(loop.touchMenus.touchControlContext(false));
    }

    @Test
    @RequiresRom(SonicGame.SONIC_2)
    void playOptionsSoundsReturnAndHoldAWithStartOnOnePlayer() throws Exception {
        TestEnvironment.resetAll();
        try (var session = new GameplayCaptureSession(settings)) {
            session.startAtTitle();
            session.boot(RomTestUtils.ensureSonic2RomAvailable().toPath(), 0, 0, settings);
            connect(session, TITLE_CHOICES);
            tap("US"); // Up wraps to Options.
            await(MENU);
            for (int i = 0; i < 30; i++) step();
            tap("U");
            await(SOUND_TEST);
            tap("ARRRRRRRRRC"); // 19
            tap("AAAAALLLLB"); // 65
            tap("AARRRRRRRRRC"); // overflow to 00, then 09
            tap("ALLC"); // 17
            tap("S");
            await(TITLE_CHOICES);
            finger(2, DOWN, layout.jump(), 0, 0);
            tap("S");
            assertEquals(GameMode.LEVEL_SELECT, loop.getCurrentGameMode());
        }
    }

    @Test
    @RequiresRom(SonicGame.SONIC_3K)
    void lockedOnTitleOffersLevelSelectAfterTheVineUnlock() throws Exception {
        TestEnvironment.resetAll();
        try (var session = new GameplayCaptureSession(settings)) {
            session.startAtTitle();
            session.boot(RomTestUtils.ensureSonic3kRomAvailable().toPath(), 0, 0, settings);
            connect(session, TITLE_SELECT);
            GameServices.module().getGameService(Sonic3kCheatFlags.class).enableLevelSelectAndSlowMotion();
            tap("US");
            assertEquals(GameMode.LEVEL_SELECT, loop.getCurrentGameMode());
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    @RequiresRom(SonicGame.SONIC_3K)
    void lockedOnLevelSelectOffersCharacterAndSoundButtonsWithOrWithoutDebug(boolean debug) throws Exception {
        TestEnvironment.resetAll();
        try (var session = new GameplayCaptureSession(settings)) {
            if (!debug) session.startAtTitle();
            session.boot(RomTestUtils.ensureSonic3kRomAvailable().toPath(), 0, 0, settings);
            if (debug) GameServices.module().getGameService(Sonic3kCheatFlags.class).enableDebugCheat();
            session.loop().initializeLevelSelectMode();
            connect(session, session.loop().touchMenus.touchControlContext(false));
            var menu = (Sonic3kLevelSelectManager) loop.getLevelSelectProvider();
            for (int i = 0; i < 90 && menu.getState() != LevelSelectProvider.State.ACTIVE; i++) step();
            assertEquals(LevelSelectProvider.State.ACTIVE, menu.getState());
            assertTrue(layout.scene() != null && layout.scene().c().radius() > 0, "C changes the character");
            tap("CC");
            assertEquals(CharacterKey.TAILS, menu.nativeLaunch().team().main());
            loop.touchMenus.tapNativeChoice(15 * 8, 3 * 8);
            assertEquals(CharacterKey.KNUCKLES, menu.nativeLaunch().team().main());
            tap("C");
            assertEquals(CharacterKey.SONIC, menu.nativeLaunch().team().main());

            tap("U");
            assertTrue(menu.isSoundTestSelected());
            var request = new AtomicInteger();
            GameServices.audio().setRequestObserver((type, id) -> request.set(id));
            try {
                tap("A");
                assertEquals(0x10, menu.getSoundTestValue());
                tap("C");
                assertEquals(0x10, request.get());
                tap("B");
                assertEquals(Sonic3kSmpsConstants.CMD_PSG_SILENCE, request.get());
            } finally {
                GameServices.audio().setRequestObserver(AudioRequestObserver.NONE);
            }
            tap("D");
            if (debug) finger(2, DOWN, layout.jump(), 0, 0);
            tap("S");
            awaitMode(GameMode.TITLE_CARD);
            assertEquals(debug, LevelDebugPlacement.of(GameServices.gameState()).isCheatEnabled());
            assertEquals(debug, controls.visible() && controls.appearance(layout).jump());
        }
    }

    @ParameterizedTest
    @CsvSource({"DDDLRA,7", "UDDLRB,8", "RRUUDC,9"})
    void cdPressStartCodes(String code, int exit) throws Exception {
        TestEnvironment.resetAll();
        try (var disc = CdDiscDataSource.open(CdTestMedia.usaCue());
             var session = new GameplayCaptureSession(settings)) {
            session.startAtTitle();
            session.boot(disc, new SonicCdGameModule(), 0, 0, settings);
            connect(session, TITLE_PAD);
            var title = (CdTitleScreen) loop.getTitleScreenProvider();
            if (exit == 7) {
                var rings = new AtomicInteger();
                GameServices.audio().setRequestObserver((type, id) -> rings.incrementAndGet());
                try {
                    finger(2, DOWN, layout.jump(), 0, 0);
                    tap("UDDDDU");
                    finger(2, UP, layout.jump(), 0, 0);
                    assertEquals(1, rings.get(), "cloud control confirmation");
                } finally {
                    GameServices.audio().setRequestObserver(AudioRequestObserver.NONE);
                }
            }
            tap(code);
            assertEquals(exit, title.program().exitFlag());
        }
    }

    private void connect(GameplayCaptureSession session, TouchControlContext target) {
        loop = session.loop();
        loop.setInputHandler(new InputHandler(InputBindingFactory.supplier(GameServices.configuration()), controls));
        await(target);
    }

    private void await(TouchControlContext target) {
        for (int i = 0; i < 3000 && loop.touchMenus.touchControlContext(false) != target; i++) step();
        assertEquals(target, loop.touchMenus.touchControlContext(false), loop.getCurrentGameMode().name());
        controls.context(target);
        layout = TouchControls.Layout.fit(2400, 1080, 235, 1930, 1080, HostWindow.Insets.NONE,
                16.5, target, false, TouchPreferences.DEFAULT);
    }

    private void tap(String sequence) {
        for (char key : sequence.toCharArray()) {
            var disc = switch (key) {
                case 'A' -> layout.jump();
                case 'B' -> layout.scene().b();
                case 'C' -> layout.scene().c();
                case 'S' -> layout.scene() == null ? layout.jump() : layout.scene().start();
                default -> layout.pad();
            };
            int dx = key == 'L' ? -1 : key == 'R' ? 1 : 0;
            int dy = key == 'U' ? -1 : key == 'D' ? 1 : 0;
            finger(1, DOWN, disc, dx, dy);
            finger(1, UP, disc, dx, dy);
        }
    }

    private void finger(int id, HostWindow.TouchAction action, TouchControls.Disc disc, int dx, int dy) {
        int offset = disc.radius() * 3 / 5;
        int x = disc.x() + dx * offset, y = disc.y() + dy * offset;
        assertTrue(layout.contains(x, y, false));
        controls.touch(id, action, layout, x, y, false);
        step();
    }

    private void step() {
        controls.context(loop.touchMenus.touchControlContext(false));
        loop.step();
        loop.presentOuterFrame(false, false);
        controls.acknowledge();
    }
}
