package com.openggf.game.sonic2.kis2;

import com.openggf.audio.AudioRequestObserver;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.control.InputHandler;
import com.openggf.control.LogicalInputSnapshot;
import com.openggf.control.PlayerInputState;
import com.openggf.debug.playback.Bk2FrameInput;
import com.openggf.game.GameMode;
import com.openggf.game.GameServices;
import com.openggf.game.LevelDebugPlacement;
import com.openggf.game.sonic1.Sonic1RomProfile;
import com.openggf.game.sonic1.titlescreen.Sonic1TitleScreenManager;
import com.openggf.game.TitleScreenProvider;
import com.openggf.game.nativemenu.NativeTitleModeProvider;
import com.openggf.game.sonic2.levelselect.LevelSelectManager;
import com.openggf.game.sonic3k.Sonic3kCheatFlags;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.TestEnvironment;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.tools.GameplayCaptureSession;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import static com.openggf.control.InputActionMasks.*;
import static com.openggf.sprites.playable.AbstractPlayableSprite.*;
import static org.junit.jupiter.api.Assertions.*;

public class TestRetailMenuCheats {
    @Test
    @RequiresRom(SonicGame.SONIC_1)
    void sonic1TitleRequiresTheDirectionalSequenceAndAHeldAtStart() throws Exception {
        try (var session = boot("sonic1.rom.path", false)) {
            var title = session.loop().getTitleScreenProvider();
            var input = new InputHandler();
            press(input, title::update, INPUT_UP, 0, false);
            press(input, title::update, INPUT_DOWN, 0, false);
            press(input, title::update, INPUT_LEFT, 0, false);
            press(input, title::update, INPUT_UP, 0, false);
            press(input, title::update, 0, ACTION_A, true);
            assertEquals(TitleScreenProvider.TitleScreenAction.ONE_PLAYER, title.consumeExitAction());
        }
        try (var session = boot("sonic1.rom.path", false)) {
            var title = session.loop().getTitleScreenProvider();
            var input = new InputHandler();
            for (int direction : new int[] {INPUT_UP, INPUT_DOWN, INPUT_LEFT, INPUT_RIGHT}) {
                press(input, title::update, direction, 0, false);
            }
            press(input, title::update, 0, ACTION_A, true);
            assertEquals(TitleScreenProvider.TitleScreenAction.LEVEL_SELECT, title.consumeExitAction());
        }
    }

    @Test
    @RequiresRom(SonicGame.SONIC_1)
    void overseasSonic1CCountUnlocksSlowMotionAndDebugWithoutStartingTheGame() throws Exception {
        try (var session = boot("sonic1.rom.path", false)) {
            var title = (Sonic1TitleScreenManager) session.loop().getTitleScreenProvider();
            var input = new InputHandler();
            for (int i = 0; i < 2; i++) {
                press(input, title::update, 0, ACTION_C, false);
                title.update(input);
            }
            assertFalse(title.isExiting());
            for (int direction : new int[] {INPUT_UP, INPUT_DOWN, INPUT_LEFT, INPUT_RIGHT, 0}) {
                press(input, title::update, direction, 0, false);
            }
            assertTrue(title.isSlowMotionUnlocked());
            assertTrue(LevelDebugPlacement.of(GameServices.gameState()).isCheatUnlocked());
            press(input, title::update, 0, ACTION_A, true);
            assertEquals(TitleScreenProvider.TitleScreenAction.ONE_PLAYER, title.consumeExitAction());
        }
    }

    @Test
    @RequiresRom(SonicGame.SONIC_1)
    void domesticRev01RequiresThreeDownPressesAndCanSetSlowMotionOnly() throws Exception {
        try (var session = boot("sonic1.rom.path", false)) {
            var title = openDomesticTitle();
            var input = new InputHandler();
            for (int press = 0; press < 2; press++) {
                press(input, title::update, 0, ACTION_C, false);
                title.update(input);
            }
            for (int direction : new int[] {INPUT_UP, INPUT_DOWN, INPUT_LEFT, INPUT_RIGHT, 0}) {
                press(input, title::update, direction, 0, false);
            }
            assertFalse(title.isSlowMotionUnlocked());
            for (int direction : new int[] {INPUT_UP, INPUT_DOWN, 0, INPUT_DOWN, 0, INPUT_DOWN,
                    INPUT_LEFT, INPUT_RIGHT, 0}) {
                press(input, title::update, direction, 0, false);
            }
            assertTrue(title.isSlowMotionUnlocked());
            assertFalse(LevelDebugPlacement.of(GameServices.gameState()).isCheatUnlocked());
        }
    }

    @Test
    @RequiresRom(SonicGame.SONIC_1)
    void domesticRev00UsesOneDownPressAndCanSetDebugOnly() throws Exception {
        String rom = System.getProperty("sonic1.rev00.rom.path");
        org.junit.jupiter.api.Assumptions.assumeTrue(rom != null, "REV00 ROM required");
        try (var session = boot("sonic1.rev00.rom.path", false)) {
            var title = openDomesticTitle();
            var input = new InputHandler();
            for (int press = 0; press < 4; press++) {
                press(input, title::update, 0, ACTION_C, false);
                title.update(input);
            }
            for (int direction : new int[] {INPUT_UP, INPUT_DOWN, INPUT_LEFT, INPUT_RIGHT, 0}) {
                press(input, title::update, direction, 0, false);
            }
            assertTrue(LevelDebugPlacement.of(GameServices.gameState()).isCheatUnlocked());
            assertFalse(title.isSlowMotionUnlocked());
        }
    }

    private static Sonic1TitleScreenManager openDomesticTitle() throws Exception {
        boolean rev00 = Sonic1RomProfile.isRev00(GameServices.rom().getRom());
        var title = new Sonic1TitleScreenManager(false, () -> rev00);
        title.initializeDirectTitle();
        var input = new InputHandler();
        for (int frame = 0; frame < 1200 && title.getState() != TitleScreenProvider.State.ACTIVE; frame++) {
            title.update(input);
        }
        assertEquals(TitleScreenProvider.State.ACTIVE, title.getState());
        return title;
    }

    @Test
    @RequiresRom(SonicGame.SONIC_2)
    void sonic2OptionsAwardsContinuesAndUnlocksTitleLevelSelect() throws Exception {
        try (var session = boot("sonic2.rom.path", false)) {
            var provider = GameServices.module().getGameService(NativeTitleModeProvider.class);
            var screen = provider.optionsScreen();
            var input = new InputHandler();
            screen.initialize();
            for (int frame = 0; frame < 22; frame++) screen.update(input);
            press(input, screen::update, INPUT_UP, 0, false);
            var sounds = new SoundTest(input, screen::update);
            sounds.play(1, 1, 2, 3);
            assertEquals(0, GameServices.gameState().getContinues());
            var state = GameServices.gameState();
            for (int n = 0; n < 19; n++) state.addContinue();
            var requests = new ArrayList<Integer>();
            try {
                GameServices.audio().setRequestObserver((type, id) -> requests.add(id));
                sounds.play(1, 1, 2, 4);
                assertEquals(15, state.getContinues());
                assertTrue(requests.contains(com.openggf.game.sonic2.audio.Sonic2Music.OIL_OCEAN.nativeId));
                assertTrue(requests.contains(0x3F), "retail CheckCheats masks the continue-jingle request");
                sounds.play(0x19, 0x65, 9, 0x17);
            } finally {
                GameServices.audio().setRequestObserver(AudioRequestObserver.NONE);
            }
            var title = session.loop().getTitleScreenProvider();
            press(input, title::update, 0, ACTION_A, true);
            assertEquals(TitleScreenProvider.TitleScreenAction.LEVEL_SELECT, title.consumeExitAction());
        }
    }

    @Test
    @RequiresRom(SonicGame.SONIC_2)
    void sonic2EmeraldCodeAwardsTheEmeraldsWhenTheLastSoundPlays() throws Exception {
        assertEmeraldCode(false, new int[] {1, 6, 7, 7, 7, 2, 1, 6}, new int[] {4, 1, 2, 6});
    }

    static void assertEmeraldCode(boolean kis2, int[] wrong, int[] correct) throws Exception {
        try (var session = boot("sonic2.rom.path", kis2)) {
            var menu = (LevelSelectManager) GameServices.module().getLevelSelectProvider();
            var input = new InputHandler();
            menu.initialize();
            for (int frame = 0; frame < 16; frame++) menu.update(input);
            press(input, menu::update, INPUT_UP, 0, false);
            assertTrue(menu.isSoundTestSelected());
            var sounds = new SoundTest(input, menu::update);
            sounds.play(wrong);
            assertEquals(0, GameServices.gameState().getEmeraldCount());
            sounds.play(correct);
            var state = GameServices.gameState();
            assertEquals(7, state.getEmeraldCount());
            assertTrue(state.getCollectedChaosEmeraldIndices().isEmpty(), "CheckCheats writes only the count");
            var awarded = state.capture();
            state.restoreSaveProgress(3, 0, List.of(), List.of());
            state.restore(awarded);
            assertEquals(7, state.getEmeraldCount(), "rewind restore keeps the native count byte");
        }
    }

    @Test
    @RequiresRom(SonicGame.SONIC_3K)
    void lockedOnTitleRevealsLevelSelectOnlyAfterTheVineFlag() throws Exception {
        try (var session = boot("s3k.rom.path", false)) {
            var input = new InputHandler();
            var title = session.loop().getTitleScreenProvider();
            press(input, title::update, INPUT_UP, 0, false);
            assertEquals(TitleScreenProvider.TitleScreenAction.TWO_PLAYER, title.consumeExitAction());
            press(input, title::update, INPUT_DOWN, 0, false);
            assertEquals(TitleScreenProvider.TitleScreenAction.ONE_PLAYER, title.consumeExitAction());
            press(input, title::update, INPUT_DOWN, 0, false);
            var flags = GameServices.module().getGameService(Sonic3kCheatFlags.class);
            flags.enableLevelSelectAndSlowMotion();
            press(input, title::update, INPUT_DOWN, 0, false);
            press(input, title::update, 0, 0, true);
            assertTrue(title.isExiting());
            assertEquals(TitleScreenProvider.TitleScreenAction.LEVEL_SELECT, title.consumeExitAction());
        }
    }

    private static GameplayCaptureSession boot(String property, boolean kis2) throws Exception {
        TestEnvironment.resetAll();
        if (kis2) {
            Kis2TestRoms.configureExplicitCatalogue(SonicConfigurationService.getInstance());
            org.junit.jupiter.api.Assumptions.assumeTrue(Kis2TestRoms.lockOnDumpOrNull() != null,
                    "KiS2 lock-on dump required");
        }
        var settings = new GameplayCaptureSession.Settings(320, kis2 ? "knuckles" : "sonic", "",
                "off", null, null, null, null, true, false);
        var session = new GameplayCaptureSession(settings);
        try {
            session.startAtTitle();
            File rom = switch (property) {
                case "sonic1.rom.path" -> RomTestUtils.ensureSonic1RomAvailable();
                case "sonic1.rev00.rom.path" -> new File(System.getProperty(property));
                case "sonic2.rom.path" -> RomTestUtils.ensureSonic2RomAvailable();
                case "s3k.rom.path" -> RomTestUtils.ensureSonic3kRomAvailable();
                default -> throw new IllegalArgumentException(property);
            };
            assertNotNull(rom);
            session.boot(rom.toPath(), 0, 0, settings);
            assertEquals(kis2, GameServices.module() instanceof Kis2GameModule);
            for (int i = 0; i < 1200; i++) {
                assertEquals(GameMode.TITLE_SCREEN, session.loop().getCurrentGameMode());
                if (session.loop().getTitleScreenProvider().getState() == TitleScreenProvider.State.ACTIVE) {
                    // Give S2's title intro a Start edge to settle before the actual menu launch.
                    if (!kis2 && property.equals("sonic2.rom.path")) {
                        session.step(new Bk2FrameInput(i, 0, 0, true, "Start"));
                        session.step(null);
                    }
                    return session;
                }
                session.step(null);
            }
            throw new AssertionError("Native title never became active");
        } catch (Exception | Error failure) {
            session.close();
            throw failure;
        }
    }

    public static void press(InputHandler input, Consumer<InputHandler> update, int direction,
                              int action, boolean start) {
        input.setLogicalOverride(LogicalInputSnapshot.ofPlayers(
                PlayerInputState.of(direction, direction, action, action, start, start), null));
        update.accept(input);
        input.setLogicalOverride(LogicalInputSnapshot.neutral());
    }

    public static final class SoundTest {
        private final InputHandler input;
        private final Consumer<InputHandler> update;
        private int value;

        public SoundTest(InputHandler input, Consumer<InputHandler> update) {
            this.input = input;
            this.update = update;
        }

        public void play(int... sounds) {
            for (int sound : sounds) {
                while (value != sound) {
                    int direction = ((sound - value) & 0x7F) <= 0x40 ? INPUT_RIGHT : INPUT_LEFT;
                    press(input, update, direction, 0, false);
                    update.accept(input);
                    value = (value + (direction == INPUT_RIGHT ? 1 : -1)) & 0x7F;
                }
                press(input, update, 0, ACTION_C, false);
                update.accept(input);
            }
        }
    }
}
