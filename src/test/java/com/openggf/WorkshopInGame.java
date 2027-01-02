package com.openggf;

import com.openggf.game.GameMode;
import com.openggf.game.GameId;
import com.openggf.game.GameServices;
import com.openggf.game.MasterTitleScreen;
import com.openggf.game.WorkshopVisits;
import com.openggf.game.coop.CoopRoster;
import com.openggf.game.workshop.CharacterLibrary;
import com.openggf.game.workshop.CharacterRecipe;
import com.openggf.game.workshop.WorkshopLaunch;
import com.openggf.platform.StorageLocations;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;

import java.nio.file.Path;
import java.util.List;

import static com.openggf.configuration.SonicConfiguration.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.glfw.GLFW.*;

/** Opt-in whole-engine check. Use -Dtest=WorkshopInGame with the configured offscreen backend. */
@Isolated
@RequiresRom(SonicGame.SONIC_2)
class WorkshopInGame {
    private final com.openggf.graphics.GraphicsManager graphics = com.openggf.graphics.GraphicsManager.getInstance();
    private boolean previousHeadless;
    private String previousCoop;

    @org.junit.jupiter.api.BeforeEach void enableLiveDrawing() {
        // A previous physics fixture may have disabled GL initialization in this JVM.
        // A live return to the hub needs it to rebuild the game catalogue.
        previousCoop = System.setProperty("openggf.sharedScreen", "true");
        previousHeadless = graphics.isHeadlessMode();
        graphics.setHeadlessMode(false);
    }

    @org.junit.jupiter.api.AfterEach void restoreDrawingMode() {
        graphics.setHeadlessMode(previousHeadless);
        if (previousCoop == null) System.clearProperty("openggf.sharedScreen");
        else System.setProperty("openggf.sharedScreen", previousCoop);
    }

    @Test void theSameEngineCanLaunchTwoDesignsThenOneThenAnEditThenAnOrdinaryGame(@TempDir Path home)
            throws Exception {
        String flag = "openggf.characterWorkshop";
        var library = new CharacterLibrary(StorageLocations.rootedAt(home));
        var sky = library.save(CharacterRecipe.create("Sky", CharacterRecipe.Moves.SONIC).painted(3, 62));
        var rose = library.save(CharacterRecipe.create("Rose", CharacterRecipe.Moves.SONIC).painted(3, 467));
        String original = System.setProperty(flag, "true");
        try {
            LiveEngineScript.play(home, 640, 448, config -> {
                config.setConfigValue(SONIC_2_ROM, RomTestUtils.ensureSonic2RomAvailable().getAbsolutePath());
                config.setConfigValue(SHOW_LEGAL_DISCLAIMER_ON_STARTUP, false);
                config.setConfigValue(MASTER_TITLE_SCREEN_ON_STARTUP, true);
                config.setConfigValue(SETUP_GUIDE, "done");
                config.setConfigValue(TITLE_SCREEN_ON_STARTUP, false);
                config.setConfigValue(LEVEL_SELECT_ON_STARTUP, false);
                config.setConfigValue(MAIN_CHARACTER_CODE, "sonic");
                config.setConfigValue(SIDEKICK_CHARACTER_CODE, "");
                config.setConfigValue(AUDIO_MUSIC_VOLUME, 0);
                config.setConfigValue(AUDIO_SFX_VOLUME, 0);
            }, live -> {
                title(live);
                var engine = live.engine();
                WorkshopVisits.join(live, GameId.S2);
                live.tap(GLFW_KEY_SPACE);
                live.tap(GLFW_KEY_RIGHT_SHIFT);
                live.tap(GLFW_KEY_LEFT); // Sky, the last saved choice
                live.tap(GLFW_KEY_L);    // Rose, after the two native choices
                live.tap(GLFW_KEY_SPACE);
                live.tap(GLFW_KEY_RIGHT_SHIFT);
                live.tap(GLFW_KEY_ENTER);
                verifyPlay(live, List.of(sky.design(), rose.design()));
                returnToHub(live);

                WorkshopVisits.openExtras(live);
                up(live, 3);
                choose(live, 3);
                play(live, List.of(sky.design()));
                returnToHub(live);

                WorkshopVisits.openExtras(live);
                up(live, 3);
                choose(live, 3);
                for (int i = 0; i < 3; i++) live.tap(GLFW_KEY_RIGHT); // individual fur swatch
                down(live, 1);
                live.tap(GLFW_KEY_RIGHT);
                down(live, 4);
                live.tap(GLFW_KEY_ENTER);
                var edited = sky.design().painted(3, 126);
                assertTrue(library.list().entries().contains(new CharacterLibrary.Entry(sky.id(), edited)));
                play(live, List.of(edited));
                returnToHub(live);

                live.inEngine(() -> engine.getGameLoop().launchGameByEntry(MasterTitleScreen.GameEntry.SONIC_2, () -> {}));
                level(live);
                assertSame(engine, live.engine());
                var world = GameServices.level().getWorldSession();
                assertNull(world.resolvedGameModule().getGameService(WorkshopLaunch.class));
                assertNull(CoopRoster.from(world));
                assertTrue(GameServices.sprites().getRegisteredSidekicks().isEmpty());
            });
        } finally {
            if (original == null) System.clearProperty(flag);
            else System.setProperty(flag, original);
        }
    }

    @Test @RequiresRom(SonicGame.SONIC_3K)
    void ordinaryCoopReleasesTheTitleArtQueueOnDirectHubLaunch(@TempDir Path home) {
        String previous = System.setProperty("openggf.coop", "sonic,sonic,sonic,knuckles");
        try {
            LiveEngineScript.play(home, 640, 448, config -> {
                config.setConfigValue(SONIC_3K_ROM, RomTestUtils.ensureSonic3kRomAvailable().getAbsolutePath());
                config.setConfigValue(SHOW_LEGAL_DISCLAIMER_ON_STARTUP, false);
                config.setConfigValue(MASTER_TITLE_SCREEN_ON_STARTUP, true);
                config.setConfigValue(SETUP_GUIDE, "done");
                config.setConfigValue(AUDIO_MUSIC_VOLUME, 0);
                config.setConfigValue(AUDIO_SFX_VOLUME, 0);
            }, live -> {
                title(live);
                live.inEngine(() -> live.engine().getGameLoop().launchGameByEntry(
                        MasterTitleScreen.GameEntry.SONIC_3K, () -> {}));
                level(live);
                var world = GameServices.level().getWorldSession();
                assertNull(world.resolvedGameModule().getGameService(WorkshopLaunch.class));
                assertEquals(4, CoopRoster.from(world).members().size());
                assertTrue(GameServices.level().getFrameCounter() > 0);
            });
        } finally {
            if (previous == null) System.clearProperty("openggf.coop");
            else System.setProperty("openggf.coop", previous);
        }
    }

    @Test void fourSeatsThroughTheHubOnEachAvailableHost(@TempDir Path home) throws Exception {
        withParty(home, false, (live, saved) -> {
            for (var game : List.of(GameId.S3K, GameId.S1, GameId.S2, GameId.SCD)) {
                WorkshopVisits.join(live, game);
                pads(live, -1, -1);
                pads(live, GLFW_GAMEPAD_BUTTON_A, -1); // join in pad order
                int stock = com.openggf.game.coop.CoopLobby.stockChoices(game.code()).size();
                for (int i = 0; i < stock; i++) pads(live, GLFW_GAMEPAD_BUTTON_DPAD_RIGHT, -1);
                if (game == GameId.S3K) pads(live, GLFW_GAMEPAD_BUTTON_DPAD_RIGHT, 3);
                pads(live, GLFW_GAMEPAD_BUTTON_A, -1);
                String pictures = System.getProperty("openggf.workshop.worlds");
                if (pictures != null) WorkshopVisits.captureJoin(live, Path.of(pictures, "lobby-" + game.code() + ".png"));
                pads(live, GLFW_GAMEPAD_BUTTON_START, 0);
                level(live);
                var world = GameServices.level().getWorldSession();
                var launch = world.resolvedGameModule().getGameService(WorkshopLaunch.class);
                assertNotNull(launch, game.code());
                assertEquals(game, launch.game());
                var party = CoopRoster.from(world);
                assertEquals(4, party.members().size());
                for (int i = 0; i < 4; i++) {
                    var expected = saved.get(i == 3 && game == GameId.S3K ? 4 : i).design();
                    assertEquals(expected, launch.looks().get(i).orElseThrow());
                    assertEquals(expected.moves().character(), party.members().get(i).characterKey());
                }
                returnToHub(live);
                assertEquals("s2", GameServices.configuration().getString(DEFAULT_ROM));
            }
        });
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.EnumSource(value = GameId.class, names = {"S1", "S2", "S3K", "SCD"})
    void projects(GameId game, @TempDir Path home) throws Exception {
        withParty(home, game == GameId.S3K, (live, saved) -> {
            WorkshopVisits.join(live, game);
            EditorPartyTrips.visit(live, game, home, saved);
        });
    }

    @Test void savedProjectWithWorkshopOff(@TempDir Path home) throws Exception {
        withParty(home, false, (live, saved) -> {
            System.clearProperty("openggf.characterWorkshop");
            EditorPartyTrips.playStockProject(live, home);
        });
    }

    private interface PartyScript {
        void play(LiveEngineScript live, List<CharacterLibrary.Entry> designs) throws Exception;
    }

    private void withParty(Path home, boolean wide, PartyScript script) throws Exception {
        String flag = "openggf.characterWorkshop";
        var library = new CharacterLibrary(StorageLocations.rootedAt(home));
        var design = CharacterRecipe.create("Sky", CharacterRecipe.Moves.SONIC)
                .wearing(CharacterRecipe.Slot.HEAD, "lynx")
                .wearing(CharacterRecipe.Slot.BODY, "jacket")
                .wearing(CharacterRecipe.Slot.NECK, "scarf")
                .wearing(CharacterRecipe.Slot.SHOES, "comet");
        var saved = new java.util.ArrayList<CharacterLibrary.Entry>();
        int[][] ramps = {{10,37,118,247}, {264,451,469,502}, {272,432,498,508}, {16,42,183,311}};
        for (int i = 0; i < 4; i++) {
            var player = design.renamed(List.of("Aqua", "Berry", "Gold", "Jade").get(i))
                    .wearing(CharacterRecipe.Slot.HEAD, i % 2 == 0 ? "lynx" : "rook");
            for (int ink = 0; ink < 4; ink++) player = player.painted(2 + ink, ramps[i][ink]);
            saved.add(library.save(player));
        }
        saved.add(library.save(design.renamed("Kite").movingLike(CharacterRecipe.Moves.KNUCKLES).painted(3, 42)));
        String original = System.setProperty(flag, "true");
        try {
            var disc = com.openggf.game.soniccd.CdTestMedia.usaCue();
            LiveEngineScript.play(home, wide ? 800 : 640, 448, config -> {
                config.setConfigValue(DISPLAY_ASPECT, wide ? "WIDE_16_9" : "NATIVE_4_3");
                config.setConfigValue(CONTROLLER_ENABLED, true);
                config.setConfigValue(DEFAULT_ROM, "s2");
                config.setConfigValue(SONIC_1_ROM, RomTestUtils.ensureSonic1RomAvailable().getAbsolutePath());
                config.setConfigValue(SONIC_2_ROM, RomTestUtils.ensureSonic2RomAvailable().getAbsolutePath());
                config.setConfigValue(SONIC_3K_ROM, RomTestUtils.ensureSonic3kRomAvailable().getAbsolutePath());
                config.setConfigValue(SONIC_CD_DISC, disc.toString());
                config.setConfigValue(SHOW_LEGAL_DISCLAIMER_ON_STARTUP, false);
                config.setConfigValue(MASTER_TITLE_SCREEN_ON_STARTUP, true);
                config.setConfigValue(SETUP_GUIDE, "done");
                config.setConfigValue(TITLE_SCREEN_ON_STARTUP, false);
                config.setConfigValue(LEVEL_SELECT_ON_STARTUP, false);
                config.setConfigValue(AUDIO_MUSIC_VOLUME, 0);
                config.setConfigValue(AUDIO_SFX_VOLUME, 0);
            }, live -> {
                title(live);
                script.play(live, saved);
            });
            assertEquals(saved, library.list().entries());
        } finally {
            if (original == null) System.clearProperty(flag);
            else System.setProperty(flag, original);
        }
    }

    static void pads(LiveEngineScript live, int button, int selected) {
        live.gamepads(java.util.stream.IntStream.range(0, 4).mapToObj(index -> {
            boolean[] buttons = new boolean[15];
            if (button >= 0 && (selected < 0 || index == selected)) buttons[button] = true;
            return new com.openggf.platform.HostGamepads.Sample(index, "Xbox", buttons, new float[6]);
        }).toList());
        live.frames(2);
        if (button >= 0) pads(live, -1, -1);
    }

    private static void title(LiveEngineScript live) {
        live.until("title", 600, () -> live.engine().getCurrentGameMode() == GameMode.MASTER_TITLE_SCREEN);
        live.frames(48);
        assertTrue(GameServices.graphics().isGlInitialized(), "The live hub needs a drawing context");
    }

    static void returnToHub(LiveEngineScript live) {
        live.inEngine(live.engine().getGameLoop()::returnToMasterTitle);
        title(live);
    }

    private static void choose(LiveEngineScript live, int row) {
        live.tap(GLFW_KEY_ENTER);
        down(live, row);
        live.tap(GLFW_KEY_ENTER);
        live.tap(GLFW_KEY_ENTER);
    }

    private static void play(LiveEngineScript live, List<CharacterRecipe> expected) {
        down(live, 6);
        live.tap(GLFW_KEY_ENTER);
        verifyPlay(live, expected);
    }

    private static void verifyPlay(LiveEngineScript live, List<CharacterRecipe> expected) {
        level(live);
        var world = GameServices.level().getWorldSession();
        assertEquals(expected.stream().map(java.util.Optional::of).toList(),
                world.resolvedGameModule().getGameService(WorkshopLaunch.class).looks());
        var roster = CoopRoster.from(world);
        if (expected.size() == 1) assertNull(roster);
        else assertEquals(2, roster.members().size());
        assertEquals(expected.size() - 1, GameServices.sprites().getRegisteredSidekicks().size());
    }

    static void level(LiveEngineScript live) {
        live.until("gameplay", 900, () -> live.engine().getCurrentGameMode() == GameMode.LEVEL
                && GameServices.levelOrNull() != null && GameServices.level().getCurrentLevel() != null);
        live.frames(10);
    }

    private static void up(LiveEngineScript live, int count) {
        for (int i = 0; i < count; i++) live.tap(GLFW_KEY_UP);
    }

    private static void down(LiveEngineScript live, int count) {
        for (int i = 0; i < count; i++) live.tap(GLFW_KEY_DOWN);
    }
}
