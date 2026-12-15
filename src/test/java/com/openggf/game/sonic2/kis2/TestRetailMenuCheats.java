package com.openggf.game.sonic2.kis2;

import com.openggf.audio.AudioRequestObserver;
import com.openggf.audio.GameSound;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.control.InputHandler;
import com.openggf.control.LogicalInputSnapshot;
import com.openggf.control.PlayerInputState;
import com.openggf.debug.playback.Bk2FrameInput;
import com.openggf.game.GameMode;
import com.openggf.game.GameServices;
import com.openggf.game.LevelDebugPlacement;
import com.openggf.game.sonic1.Sonic1RomProfile;
import com.openggf.game.sonic1.audio.Sonic1Sfx;
import com.openggf.game.sonic1.titlescreen.Sonic1TitleScreenManager;
import com.openggf.game.TitleScreenProvider;
import com.openggf.game.sonic2.audio.Sonic2Music;
import com.openggf.game.sonic2.audio.Sonic2Sfx;
import com.openggf.game.sonic2.audio.Sonic2SoundRequestService;
import com.openggf.game.sonic2.levelselect.LevelSelectManager;
import com.openggf.game.sonic2.options.Sonic2NativeModeProvider;
import com.openggf.game.sonic3k.Sonic3kCheatFlags;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.TestEnvironment;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.tools.GameplayCaptureSession;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.IntSupplier;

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
            assertRing(session, true);
        }
    }

    @Test
    @RequiresRom(SonicGame.SONIC_1)
    void sonic1Rev01AcceptsJapaneseLevelSelectOnTheNormalTitle() throws Exception {
        try (var session = boot("sonic1.rom.path", false)) {
            var requests = new ArrayList<Integer>();
            var audio = GameServices.audio();
            audio.setRequestObserver((type, id) -> requests.add(id));
            try {
                // Two Downs match neither code. Holding one Down cannot supply the third edge.
                for (int direction : new int[] {INPUT_UP, INPUT_DOWN, INPUT_DOWN, INPUT_LEFT, INPUT_RIGHT}) {
                    session.step(new Bk2FrameInput(0, direction, 0, false, ""));
                    session.step(new Bk2FrameInput(0, direction, 0, false, ""));
                    session.step(null);
                }
                for (int direction : new int[] {INPUT_UP, INPUT_DOWN, INPUT_DOWN, INPUT_DOWN, INPUT_LEFT}) {
                    session.step(new Bk2FrameInput(0, direction, 0, false, ""));
                    session.step(null);
                }
                session.step(new Bk2FrameInput(0, INPUT_RIGHT, 0, false, ""));
                assertTrue(requests.isEmpty(), "Tit_EnterCheat still needs the zero entry");
                session.step(null);
                session.step(null);
                assertEquals(List.of(Sonic1Sfx.RING.id), requests);
                assertRing(session, true);
            } finally {
                audio.setRequestObserver(AudioRequestObserver.NONE);
            }
            session.step(new Bk2FrameInput(0, 0, ACTION_A, true, "A+Start"));
            assertEquals(GameMode.LEVEL_SELECT, session.loop().getCurrentGameMode());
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
            for (int direction : new int[] {INPUT_UP, INPUT_DOWN, INPUT_DOWN, INPUT_DOWN, INPUT_LEFT, INPUT_RIGHT, 0}) {
                press(input, title::update, direction, 0, false);
            }
            assertFalse(title.isSlowMotionUnlocked());
            assertFalse(LevelDebugPlacement.of(GameServices.gameState()).isCheatUnlocked());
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
            var standard = session.loop().getTitleScreenProvider();
            var input = new InputHandler();
            for (int direction : new int[] {INPUT_UP, INPUT_DOWN, INPUT_DOWN, INPUT_DOWN, INPUT_LEFT, INPUT_RIGHT, 0}) {
                press(input, standard::update, direction, 0, false);
            }
            press(input, standard::update, 0, ACTION_A, true);
            assertEquals(TitleScreenProvider.TitleScreenAction.ONE_PLAYER, standard.consumeExitAction());

            var title = openDomesticTitle();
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

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    @RequiresRom(SonicGame.SONIC_2)
    void sonic2OptionsLevelSelectRingsUnlessTheContinueCodeLockedTheDriver(boolean enterContinues) throws Exception {
        try (var session = boot("sonic2.rom.path", false)) {
            press(session, INPUT_DOWN, 0, false);
            press(session, INPUT_DOWN, 0, false);
            press(session, 0, 0, true);
            assertEquals(GameMode.OPTIONS, session.loop().getCurrentGameMode());
            idle(session, 22);
            press(session, INPUT_UP, 0, false);
            var options = GameServices.module().getGameService(Sonic2NativeModeProvider.class).optionsState();
            var sounds = new SoundTest(session, options::soundTestValue);
            var requests = new ArrayList<Integer>();
            try {
                GameServices.audio().setRequestObserver((type, id) -> requests.add(id));
                if (enterContinues) {
                    var state = GameServices.gameState();
                    sounds.play(1, 1, 2, 3);
                    assertEquals(0, state.getContinues());
                    for (int n = 0; n < 19; n++) state.addContinue();
                    sounds.play(1, 1, 2, 4);
                    assertEquals(15, state.getContinues());
                    assertTrue(requests.contains(Sonic2Music.OIL_OCEAN.nativeId));
                    assertTrue(requests.contains(0x3F), "retail CheckCheats masks the continue-jingle request");
                    requests.clear();
                }
                sounds.play(0x19, 0x65, 8, 0x17);
                assertRing(session, false);
                sounds.play(0x19, 0x65, 9);
                assertFalse(options.isLevelSelectUnlocked());
                assertFalse(requests.contains(Sonic2Sfx.RING_RIGHT.id));
                requests.clear();
                sounds.play(0x17);
                assertTrue(options.isLevelSelectUnlocked());
                assertEquals(List.of(Sonic2Music.INVINCIBILITY.nativeId, Sonic2Sfx.RING_RIGHT.id), requests);
                assertRing(session, !enterContinues);
            } finally {
                GameServices.audio().setRequestObserver(AudioRequestObserver.NONE);
            }
            session.enableAudio(); // Restore music after the isolated ring check.
            press(session, 0, 0, true);
            awaitTitle(session, true);
            press(session, 0, ACTION_A, true);
            assertEquals(GameMode.LEVEL_SELECT, session.loop().getCurrentGameMode());
            idle(session, 180); // Past the title fade, including the last volume step.
            assertAudioOutput(session, true);
            var audio = GameServices.audio().captureLogicalSnapshot();
            assertEquals(enterContinues ? Sonic2Music.OIL_OCEAN.id : Sonic2Music.OPTIONS.id,
                    audio.presentation().activeMusic().musicId());
            if (enterContinues) {
                var service = assertInstanceOf(Sonic2SoundRequestService.Snapshot.class,
                        audio.forwardServiceSnapshot());
                assertEquals(0x3F, service.pipeline().queueToPlay().requestByte());
                assertEquals(Sonic2Sfx.RING_RIGHT.id, service.pipeline().queue0().requestByte());
                assertEquals(0xF9, service.pipeline().sfx0().requestByte(), "Title fade waits behind the ring");
            }
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    @RequiresRom(SonicGame.SONIC_2)
    void levelSelectConfirmsEmeraldsAndDebugOnTheLastSound(boolean kis2) throws Exception {
        int[] sonicEmeralds = {4, 1, 2, 6};
        int[] knucklesEmeralds = {1, 6, 7, 7, 7, 2, 1, 6};
        try (var session = boot("sonic2.rom.path", kis2)) {
            session.loop().initializeLevelSelectMode();
            var menu = (LevelSelectManager) session.loop().getLevelSelectProvider();
            idle(session, 16);
            press(session, INPUT_UP, 0, false);
            assertTrue(menu.isSoundTestSelected());
            var sounds = new SoundTest(session, menu::getSoundTestValue);
            sounds.play(kis2 ? sonicEmeralds : knucklesEmeralds);
            assertEquals(0, GameServices.gameState().getEmeraldCount());
            sounds.play(kis2 ? knucklesEmeralds : sonicEmeralds);
            var state = GameServices.gameState();
            assertEquals(7, state.getEmeraldCount());
            assertEquals(Sonic2Music.GOT_EMERALD.id, GameServices.audio().captureLogicalSnapshot()
                    .presentation().activeMusic().musicId(), "The jingle must follow Sound Test 06");
            assertTrue(state.getCollectedChaosEmeraldIndices().isEmpty(), "CheckCheats writes only the count");
            var awarded = state.capture();
            state.restoreSaveProgress(3, 0, List.of(), List.of());
            state.restore(awarded);
            assertEquals(7, state.getEmeraldCount(), "rewind restore keeps the native count byte");

            assertFalse(LevelDebugPlacement.of(state).isCheatUnlocked());
            sounds.play(kis2 ? new int[] {1, 9, 9, 4, 1, 0, 1, 8} : new int[] {1, 9, 9, 2, 1, 1, 2, 4});
            assertTrue(LevelDebugPlacement.of(state).isCheatUnlocked());
            assertRing(session, true);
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
            session.enableAudio();
            session.silenceMusic();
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
            awaitTitle(session, !kis2 && property.equals("sonic2.rom.path"));
            return session;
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

    private static void awaitTitle(GameplayCaptureSession session, boolean skipIntro) {
        for (int i = 0; i < 1200; i++) {
            assertEquals(GameMode.TITLE_SCREEN, session.loop().getCurrentGameMode());
            if (session.loop().getTitleScreenProvider().getState() == TitleScreenProvider.State.ACTIVE) {
                if (skipIntro) press(session, 0, 0, true);
                return;
            }
            idle(session, 1);
        }
        fail("Native title never became active");
    }

    private static void press(GameplayCaptureSession session, int direction, int action, boolean start) {
        session.step(new Bk2FrameInput(0, direction, action, start, ""));
        session.loop().presentOuterFrame(false, false);
        idle(session, 1);
    }

    private static void idle(GameplayCaptureSession session, int frames) {
        for (int i = 0; i < frames; i++) {
            session.step(null);
            session.loop().presentOuterFrame(false, false);
        }
    }

    private record SoundTest(GameplayCaptureSession session, IntSupplier value) {
        void play(int... sounds) {
            for (int sound : sounds) {
                for (int i = 0; i < 64 && value.getAsInt() != sound; i++) {
                    int direction = ((sound - value.getAsInt()) & 0x7F) <= 0x40 ? INPUT_RIGHT : INPUT_LEFT;
                    press(session, direction, 0, false);
                }
                assertEquals(sound, value.getAsInt());
                press(session, 0, ACTION_C, false);
                idle(session, 14); // Give the queued confirmation time to start.
            }
        }
    }

    private static void assertRing(GameplayCaptureSession session, boolean expected) {
        // With music muted, playing the same final number without the code must be silent.
        assertAudioOutput(session, expected);
        var audio = GameServices.audio();
        var map = audio.getAudioProfile().getSoundMap();
        boolean playing = audio.captureLogicalSnapshot().presentation().smpsLogical().sequencers()
                .stream().anyMatch(entry -> entry.sfx() && (entry.source().id() == map.get(GameSound.RING_LEFT)
                        || entry.source().id() == map.get(GameSound.RING_RIGHT)));
        assertEquals(expected, playing, "Ring voice");
    }

    private static void assertAudioOutput(GameplayCaptureSession session, boolean expected) {
        var audio = GameServices.audio();
        try (var capture = audio.beginLiveCaptureAudio(audio.presentationFrameRate())) {
            short[] packet = new short[capture.maxStereoFramesPerPacket() * 2];
            session.loop().presentOuterFrame(false, false);
            int samples = capture.drainPresentationFrame(packet) * 2;
            assertTrue(samples > 2);
            boolean varying = false;
            for (int i = 2; i < samples; i++) varying |= packet[i] != packet[i - 2];
            assertEquals(expected, varying, "Audible output in " + session.loop().getCurrentGameMode());
        }
    }
}
