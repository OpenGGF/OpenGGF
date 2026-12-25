package com.openggf.editor.welcome;

import com.openggf.Engine;
import com.openggf.audio.AudioManager;
import com.openggf.audio.NullAudioBackend;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.control.InputHandler;
import com.openggf.data.Rom;
import com.openggf.data.RomManager;
import com.openggf.editor.persistence.EditorSaveManager;
import com.openggf.editor.project.EditorLevelCheck;
import com.openggf.editor.project.EditorProjectDocument;
import com.openggf.editor.project.EditorProjectWorkspace;
import com.openggf.game.GameId;
import com.openggf.game.GameMode;
import com.openggf.game.GameModule;
import com.openggf.game.GameModuleRegistry;
import com.openggf.game.GameServices;
import com.openggf.game.LevelLoadMode;
import com.openggf.game.StockGameDataSources;
import com.openggf.game.session.EngineServices;
import com.openggf.game.session.GameplayModeContext;
import com.openggf.game.session.GameplaySessionFactory;
import com.openggf.game.session.GameplayTeamBootstrap;
import com.openggf.game.session.SessionManager;
import com.openggf.graphics.GraphicsManager;
import com.openggf.level.Level;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.TestEnvironment;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.io.File;
import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static com.openggf.platform.Keys.*;
import static org.lwjgl.glfw.GLFW.GLFW_PRESS;
import static org.lwjgl.glfw.GLFW.GLFW_RELEASE;

/**
 * Verifies every playable starter template in S1, S2 and S3K against the real ROM libraries,
 * Level Check, real Engine playtest + native goal completion, and Playtest Trail recording.
 */
@Isolated
class TestStarterTemplateCompletability {
    @TempDir Path temp;
    private Rom rom;
    private Engine engine;

    @AfterEach
    void cleanup() throws Exception {
        if (engine != null) {
            engine.setInputHandler(null);
            engine.getEditorProjectWorkspace().close();
            engine = null;
        }
        SessionManager.clear();
        if (rom != null) { rom.close(); rom = null; }
        RomManager.getInstance().setRom(null);
        Engine.clearGlobalInstance();
        TestEnvironment.resetAll();
        SonicConfigurationService.getInstance().resetToDefaults();
        GameModuleRegistry.reset();
    }

    @ParameterizedTest(name = "{0}: playable templates pass Level Check and Sonic completes start-to-goal")
    @EnumSource(value = GameId.class, names = {"S1", "S2", "S3K"})
    void everyPlayableTemplateIsCompletableInHost(GameId game) throws Exception {
        File romFile = switch (game) {
            case S1 -> RomTestUtils.ensureSonic1RomAvailable();
            case S2 -> RomTestUtils.ensureSonic2RomAvailable();
            case S3K -> RomTestUtils.ensureSonic3kRomAvailable();
            default -> null;
        };
        assumeTrue(romFile != null, "Template completability requires the configured " + game.code() + " ROM");

        // S1 omits LOOP_RUN because S1 loops depend on native collision remaps rejected on flat authored levels.
        List<EditorStarterTemplates.Template> available = EditorStarterTemplates.availableFor(game);
        assertEquals(game != GameId.S1, available.contains(EditorStarterTemplates.Template.LOOP_RUN));

        rom = new Rom();
        assertTrue(rom.open(romFile.getAbsolutePath()));
        TestEnvironment.configureRomFixture(rom);
        var config = SonicConfigurationService.getInstance();
        config.setConfigValue(SonicConfiguration.AUDIO_ENABLED, false);
        config.setConfigValue(SonicConfiguration.EDITOR_ENABLED, true);
        config.setConfigValue(SonicConfiguration.MAIN_CHARACTER_CODE, "sonic");
        config.setConfigValue(SonicConfiguration.DEFAULT_ROM, game.code());
        config.setConfigValue(switch (game) {
            case S1 -> SonicConfiguration.SONIC_1_ROM;
            case S2 -> SonicConfiguration.SONIC_2_ROM;
            case S3K -> SonicConfiguration.SONIC_3K_ROM;
            default -> throw new IllegalArgumentException();
        }, romFile.getAbsolutePath());
        AudioManager.getInstance().setBackend(new NullAudioBackend());
        GraphicsManager.getInstance().initHeadless();
        GameModule baseModule = GameModuleRegistry.getCurrent();
        assertEquals(game, baseModule.getGameId());

        GameplayModeContext libSession = SessionManager.openGameplaySession(
                baseModule, baseModule, StockGameDataSources.pinned(rom, baseModule), null);
        GameplaySessionFactory.attachManagers(libSession, EngineServices.current());
        var libPlayer = GameplayTeamBootstrap.registerActiveTeam(baseModule, libSession.getSpriteManager(), config).mainSprite();
        libSession.getCamera().setFocusedSprite(libPlayer);
        libSession.getLevelManager().loadZoneAndAct(0, 0, LevelLoadMode.PREVIEW_CAPTURE);
        Level rawLibrary = libSession.getLevelManager().getCurrentLevel();

        engine = new Engine();
        Field saves = Engine.class.getDeclaredField("editorSaveManager");
        saves.setAccessible(true);
        saves.set(engine, new EditorSaveManager(temp.resolve("legacy-sidecars")));
        InputHandler input = new InputHandler();
        engine.setInputHandler(input);
        engine.getGameLoop().setGameMode(GameMode.LEVEL);

        // Empty template must fail Level Check cleanly with missing ground & missing goal.
        EditorProjectDocument emptyDoc = EditorStarterTemplates.build(
                baseModule, rawLibrary, 0, 0, "rom-test", EditorStarterTemplates.Template.EMPTY, "Empty Check");
        var emptyReport = EditorLevelCheck.check(emptyDoc, baseModule);
        assertFalse(emptyReport.readyToShare());
        assertTrue(emptyReport.findings().stream().anyMatch(f -> f.code() == EditorLevelCheck.Code.NO_GROUND_UNDER_START));
        assertTrue(emptyReport.findings().stream().anyMatch(f -> f.code() == EditorLevelCheck.Code.NO_GOAL));

        var workspace = engine.getEditorProjectWorkspace();
        for (var template : available) {
            if (template == EditorStarterTemplates.Template.EMPTY
                    || template == EditorStarterTemplates.Template.STOCK_COPY) continue;
            EditorProjectDocument doc = EditorStarterTemplates.build(
                    baseModule, rawLibrary, 0, 0, "rom-test", template, game.code() + " " + template.name());
            EditorLevelCheck.Report check = EditorLevelCheck.check(doc, baseModule);
            assertTrue(check.readyToShare(),
                    () -> game + " " + template + " failed Level Check: " + check.findings());

            // Open in the real editor and playtest from start to native goal completion!
            workspace.openProject(doc);
            assertSame(doc, workspace.document());
            workspace.playtest(false);
            assertEquals(GameMode.LEVEL, engine.getCurrentGameMode(),
                    () -> game + " " + template + " failed to launch playtest: " + engine.getLevelEditorController().statusText());

            driveToGoal(game, template, input);
            assertFalse(workspace.playtestTrail().isEmpty(),
                    () -> game + " " + template + " playtest must record a trail");
            // Close cleanly through the workspace's discard action before opening the next template.
            workspace.requestClose();
            if (workspace.menu().isOpen()) workspace.menu().runAction(2);
            workspace.safety().clearRecovery();
        }
    }

    private void driveToGoal(GameId game, EditorStarterTemplates.Template template, InputHandler input) {
        input.handleKeyEvent(GLFW_KEY_RIGHT, GLFW_PRESS);
        boolean jumpDown = false;
        int jumpCooldown = 0;
        int maxXSeen = 0, before = 0, still = 0;
        int frames = 0;
        try {
            while (engine.getCurrentGameMode() != GameMode.EDITOR && frames++ < 2600) {
                int stepFrame = frames;
                AbstractPlayableSprite player = (AbstractPlayableSprite) GameServices.sprites().getSprite("sonic");
                if (player != null) {
                    // Not "no further than before": the top of a loop is run to the left.
                    still = player.getCentreX() == before ? still + 1 : 0;
                    before = player.getCentreX();
                    maxXSeen = Math.max(maxXSeen, player.getCentreX());
                    assertFalse(player.getDead(),
                            () -> game + " " + template + " killed Sonic at frame=" + stepFrame
                                    + " pos=" + player.getCentreX() + "," + player.getCentreY());
                    boolean wantJump = false;
                    if (template == EditorStarterTemplates.Template.SKY_PLATFORMS && !player.getAir() && jumpCooldown <= 0) {
                        int probeX = player.getCentreX() + 26;
                        int footY = player.getCentreY() + player.getYRadius() + 8;
                        boolean groundAhead = hasSolidNear(GameServices.level().getCurrentLevel(), probeX, footY);
                        boolean stepUpAhead = hasSolidNear(GameServices.level().getCurrentLevel(), probeX + 18, player.getCentreY() - 8);
                        if (!groundAhead || stepUpAhead) {
                            wantJump = true;
                            jumpCooldown = 14;
                        }
                    }
                    // A step of the ground stops a run; a player hops up.
                    if (still > 12 && !player.getAir() && jumpCooldown <= 0) {
                        wantJump = true;
                        jumpCooldown = 14;
                    }
                    if (jumpCooldown > 0) jumpCooldown--;
                    boolean holdJump = wantJump || (player.getAir() && player.getYSpeed() < -0x200);
                    if (holdJump != jumpDown) {
                        input.handleKeyEvent(GLFW_KEY_SPACE, holdJump ? GLFW_PRESS : GLFW_RELEASE);
                        jumpDown = holdJump;
                    }
                }
                engine.getGameLoop().step();
            }
        } finally {
            if (jumpDown) input.handleKeyEvent(GLFW_KEY_SPACE, GLFW_RELEASE);
            input.handleKeyEvent(GLFW_KEY_RIGHT, GLFW_RELEASE);
            input.update();
        }
        int finalMaxX = maxXSeen;
        assertEquals(GameMode.EDITOR, engine.getCurrentGameMode(),
                () -> game + " " + template + " did not finish the act and return to editor (maxX=" + finalMaxX + ")");
    }

    private static boolean hasSolidNear(Level level, int x, int y) {
        if (level == null) return false;
        int size = level.getBlockPixelSize();
        var map = level.getMap();
        for (int dy = 0; dy <= 16; dy += 8) {
            int py = y + dy;
            if (x < 0 || py < 0 || x / size >= map.getWidth() || py / size >= map.getHeight()) continue;
            int block = Byte.toUnsignedInt(map.getValue(0, x / size, py / size));
            if (block >= level.getBlockCount()) continue;
            var desc = level.getBlock(block).getChunkDesc((x % size) / 16, (py % size) / 16);
            if (desc.hasPrimarySolidity()) return true;
        }
        return false;
    }
}
