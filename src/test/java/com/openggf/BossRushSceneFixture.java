package com.openggf;

import com.openggf.mods.run.RunHandle;

import com.openggf.audio.AudioManager;
import com.openggf.audio.NullAudioBackend;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.control.GamepadStateSource;
import com.openggf.control.InputHandler;
import com.openggf.game.mutators.MonitorContent;

import static com.openggf.sprites.playable.AbstractPlayableSprite.INPUT_JUMP;
import static com.openggf.sprites.playable.AbstractPlayableSprite.INPUT_LEFT;
import static com.openggf.sprites.playable.AbstractPlayableSprite.INPUT_RIGHT;
import com.openggf.data.RomManager;
import com.openggf.debug.DebugOverlayManager;
import com.openggf.debug.PerformanceProfiler;
import com.openggf.debug.playback.PlaybackDebugManager;
import com.openggf.game.CrossGameFeatureProvider;
import com.openggf.game.GameServices;
import com.openggf.game.RomDetectionService;
import com.openggf.game.save.SavePaths;
import com.openggf.game.session.EngineContext;
import com.openggf.game.session.EngineServices;
import com.openggf.game.session.SessionManager;
import com.openggf.game.sonic2.objects.bosses.Sonic2ARZBossInstance;
import com.openggf.game.sonic2.objects.bosses.Sonic2CNZBossInstance;
import com.openggf.graphics.GraphicsManager;
import com.openggf.graphics.GraphicsSceneInternalAccess;
import com.openggf.graphics.SpriteSatInternalAccess;
import com.openggf.graphics.RgbaImage;
import com.openggf.graphics.ScreenshotCapture;
import com.openggf.level.LevelManager;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.boss.AbstractBossInstance;
import com.openggf.mods.ModRuntimeFindingStore;
import com.openggf.mods.ModStateSaveResult;
import com.openggf.mods.code.ModContextTestAccess;
import com.openggf.mods.code.ModFaultBoundary;
import com.openggf.mods.code.OwnedTitleEntry;
import com.openggf.mods.scene.ModScene;
import com.openggf.mods.scene.host.SceneSurface;
import com.openggf.mods.ui.MenuTheme;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.TestSessionOutputPaths;
import openggf.bossrush.BossRushTestDriver;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;

import static com.openggf.platform.gl.GL.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.glfw.GLFW.GLFW_GAMEPAD_BUTTON_X;
import static org.lwjgl.glfw.GLFW.GLFW_PRESS;
import static org.lwjgl.glfw.GLFW.GLFW_RELEASE;

/** Runs the bundled Boss Rush through the actual scene, controller and cartridge event owners. */
abstract class BossRushSceneFixture {
    static final String[] IDS = {"EHZ", "CPZ", "ARZ", "CNZ", "HTZ", "MCZ", "OOZ", "MTZ"};
    static final int[] ARENA_MIN = {0x28F0, 0x2A20, 0x2A40, 0x2860, 0x2EE0, 0x20F0, 0x2880, 0x2AB0};
    static final int[] ARENA_MAX = {0x2940, 0x2A20, 0x2A40, 0x28E0, 0x2F5E, 0x20F0, 0x28C0, 0x2AB0};
    static final int WIDTH = 320;
    static final int HEIGHT = 224;
    static final List<GamepadStateSource.DeviceState> NEUTRAL_PAD = connectedPad(-1);

    @TempDir Path temp;
    GameLoop loop;
    Engine engine;
    InputHandler input;
    int right;
    int jump;
    BossRushTestDriver driver;
    List<GamepadStateSource.DeviceState> pads = NEUTRAL_PAD;
    String sceneOwner = SceneRunLauncher.BOSS_RUSH_MOD_ID;
    int screenWidth = WIDTH;
    int screenHeight = HEIGHT;
    private String previousSaveRoot;
    private final com.openggf.level.BossArenaSurvey arenaSurvey = Boolean.getBoolean("openggf.test.trackArenas")
            ? new com.openggf.level.BossArenaSurvey() : null;

    @BeforeEach
    void isolateSaveRoot() {
        previousSaveRoot = System.getProperty(SavePaths.ROOT_PROPERTY);
        System.setProperty(SavePaths.ROOT_PROPERTY, temp.resolve("saves").toString());
    }

    @AfterEach
    void restoreSaveRoot() {
        if (previousSaveRoot == null) System.clearProperty(SavePaths.ROOT_PROPERTY);
        else System.setProperty(SavePaths.ROOT_PROPERTY, previousSaveRoot);
    }

    @AfterEach
    void close() throws InterruptedException {
        if (arenaSurvey != null) arenaSurvey.report();
        if (loop != null) {
            // A stop can submit the destination on its last tested tick. Its
            // worker still borrows the live session's ROM until assembly ends.
            com.openggf.level.PreparedLevelWorkerTestSync.awaitSubmittedWork();
            loop.modSceneHost.cleanup();
            loop.closePresence();
            loop = null;
        }
        SessionManager.clear();
        Engine.clearGlobalInstance();
        AudioManager.getInstance().destroy();
        EngineServices.configure(EngineContext.fromLegacySingletonsForBootstrap());
    }

    RgbaImage drawGameplay() {
        return drawGameplay(LevelManager.LevelRenderOptions.gameplay());
    }

    RgbaImage captureViewport() {
        return ScreenshotCapture.captureFramebuffer(screenWidth, screenHeight);
    }

    RgbaImage drawGameplay(LevelManager.LevelRenderOptions options) {
        renderGameplay(options);
        return captureViewport();
    }

    void renderGameplay(LevelManager.LevelRenderOptions options) {
        var graphics = GameServices.graphics();
        GameServices.level().setClearColor();
        glClear(GL_COLOR_BUFFER_BIT | GL_DEPTH_BUFFER_BIT);
        GameServices.level().drawWithRenderOptions(GameServices.sprites(), options);
        GraphicsSceneInternalAccess.flushHostScene(graphics);
        assertEquals(GL_NO_ERROR, glGetError(), "headless gameplay draw");
    }

    RgbaImage drawMenu() {
        glClear(GL_COLOR_BUFFER_BIT);
        // Use the gameplay projection. The 16:9 preset draws a 400-wide
        // logical canvas into the full physical output, including at 426.
        var graphics = GraphicsManager.getInstance();
        ModSceneLauncher.draw(loop, graphics, graphics.getProjectionMatrixBuffer());
        var frame = captureViewport();
        assertEquals(MenuTheme.HEAD, frame.argb(screenWidth - 1, 12),
                "setup and results fill the viewport");
        return frame;
    }

    void captureTally() throws Exception {
        if (!Boolean.getBoolean("openggf.test.trackFrames")) return;
        var result = driver.result();
        int index = driver.splitFrames().size() - (result.cleared() ? 1 : 0);
        String name = driver.encounterGame(index) + (result.cleared() ? "-clear" : "-loss");
        var frame = drawMenu();
        assertEquals(GL_NO_ERROR, glGetError(), name);
        // Sample the native title's own rectangle. The mode caption and
        // header rule also draw ink but must never pass for the ROM heading.
        var draws = loop.modSceneHost.recordedFrame();
        var title = draws.stream().filter(op -> op.image() != null && op.y0() >= 0
                && op.y1() <= MenuTheme.HEADER_H && op.y1() - op.y0() == 16 && op.x1() - op.x0() >= 128)
                .findFirst().orElseThrow(() -> new AssertionError(name + " ROM heading"));
        boolean visible = false;
        for (int y = (int) title.y0(); y < title.y1(); y++) {
            for (int x = (int) title.x0(); x < title.x1(); x++) visible |= frame.argb(x, y) != MenuTheme.HEAD;
        }
        assertTrue(visible, name + " heading reached the framebuffer");
        assertTrue(draws.stream().anyMatch(op -> op.image() != null && op.y0() >= MenuTheme.BODY_TOP
                && op.x1() - op.x0() == 8 && op.y1() - op.y0() == 16), name + " ROM time");
        var directory = TestSessionOutputPaths.diagnostics(Path.of("target"), "boss-rush-results-" + screenWidth);
        java.nio.file.Files.createDirectories(directory);
        ScreenshotCapture.savePNG(frame, directory.resolve(name + ".png"));
    }

    void pressPad(int button) throws Exception {
        pad(button);
        tick();
        if (button == GLFW_GAMEPAD_BUTTON_X) {
            assertTrue(driver.input.menuAccept(), "the pad's mapped A supplies logical accept to the live scene");
        }
        pads = NEUTRAL_PAD;
        tick();
    }

    void pad(int button) {
        pads = connectedPad(button);
    }

    static List<GamepadStateSource.DeviceState> connectedPad(int... pressed) {
        boolean[] buttons = new boolean[15];
        for (int button : pressed) if (button >= 0) buttons[button] = true;
        return List.of(GamepadStateSource.DeviceState.connected(0, "Xbox Wireless Controller", buttons, 0, 0));
    }

    void boot() throws Exception {
        boot(false);
    }

    void boot(boolean render) throws Exception {
        boot(render, List.of("s2"));
    }

    private List<String> games;

    void boot(boolean render, List<String> games) throws Exception {
        this.games = List.copyOf(games);
        // The cold title launch opens its ROM through this standalone configuration.
        var roms = RomManager.getInstance();
        SessionManager.clear();
        var config = SonicConfigurationService.createStandalone(temp);
        for (var code : games) {
            if (code.equals("scd")) {
                var disc = com.openggf.game.soniccd.CdTestMedia.usaCue();
                config.setConfigValue(SonicConfiguration.SONIC_CD_DISC, disc.toString());
                continue;
            }
            var rom = switch (code) {
                case "s1" -> RomTestUtils.ensureSonic1RomAvailable();
                case "s2" -> RomTestUtils.ensureSonic2RomAvailable();
                case "s3k" -> RomTestUtils.ensureSonic3kRomAvailable();
                default -> throw new IllegalArgumentException(code);
            };
            org.junit.jupiter.api.Assumptions.assumeTrue(rom != null, "Missing cartridge " + code);
            var id = com.openggf.game.GameId.fromCode(code);
            config.setConfigValue(id.romGame().configurationKey(), rom.getAbsolutePath());
        }
        config.setConfigValue(SonicConfiguration.AUDIO_ENABLED, false);
        config.setConfigValue(SonicConfiguration.DISCORD_RICH_PRESENCE_ENABLED, false);
        var preset = java.util.Arrays.stream(com.openggf.configuration.WidescreenAspect.values())
                .filter(aspect -> aspect.pixelWidth() == screenWidth).findFirst()
                .orElse(com.openggf.configuration.WidescreenAspect.WIDE_16_9);
        config.setConfigValue(SonicConfiguration.DISPLAY_ASPECT, preset.name());
        config.setConfigValue(SonicConfiguration.CONTROLLER_ENABLED, true);
        // Exercise a face button independent of the menu binding.
        config.setConfigValue(SonicConfiguration.P1_B, "B");
        config.resolveDisplayAspect();
        // Use exact logical widths for aligned views such as 496. A 426x224
        // framebuffer still scales the standard 400-wide picture. A custom
        // capture height (e.g. 426x240) continues to use exact coordinates.
        if (screenHeight != HEIGHT || screenWidth % 16 == 0 && screenWidth != preset.pixelWidth()) {
            config.setSessionOverride(SonicConfiguration.SCREEN_WIDTH_PIXELS, screenWidth);
            config.setSessionOverride(SonicConfiguration.SCREEN_HEIGHT_PIXELS, screenHeight);
        }
        var graphics = GraphicsManager.getInstance();
        if (!render) graphics.initHeadless();
        var audio = AudioManager.getInstance();
        audio.setBackend(new NullAudioBackend());
        var context = new EngineContext(config, graphics, audio, roms,
                PerformanceProfiler.getInstance(), DebugOverlayManager.getInstance(),
                PlaybackDebugManager.getInstance(), RomDetectionService.getInstance(), CrossGameFeatureProvider.getInstance());
        EngineServices.configure(context);
        if (render) {
            graphics.setHeadlessMode(false);
            graphics.init(Engine.RESOURCES_SHADERS_PIXEL_SHADER_GLSL);
            SpriteSatInternalAccess.allowDefaultStencilReuse(graphics);
            graphics.setProjectionMatrixBuffer(SceneSurface.projection(config.getInt(SonicConfiguration.SCREEN_WIDTH_PIXELS), screenHeight));
            graphics.setViewport(0, 0, screenWidth, screenHeight);
            glViewport(0, 0, screenWidth, screenHeight);
        }
        engine = new Engine(context);
        loop = engine.getGameLoop();
        input = new InputHandler(InputBindingFactory.supplier(config), () -> pads);
        loop.setInputHandler(input);
        right = config.getInt(SonicConfiguration.RIGHT);
        jump = config.getInt(SonicConfiguration.P1_B);
    }

    void open(BossRushTestDriver scene) throws Exception {
        if (driver != null) loop.modSceneHost.cleanup();
        driver = scene;
        launch(scene, () -> scene.loads == 1);
    }

    void launch(ModScene scene, BooleanSupplier ready) throws Exception {
        var boundary = new ModFaultBoundary(Map.of(), new ModRuntimeFindingStore(),
                ignored -> new ModStateSaveResult.Saved(), ignored -> { });
        var owned = ModContextTestAccess.ownedScene(sceneOwner, () -> scene, boundary);
        engine.openTitleEntryScene(new OwnedTitleEntry(sceneOwner, "Boss Rush", owned), games);
        advanceUntil(ready, 150, "cold hosted launch");
    }

    static void hitDuringObjectPass(AbstractBossInstance boss, boolean finalHit) {
        // Admit a native hit callback during the object pass. The boss itself confirms
        // defeat (including delayed confirmation in its own routine where applicable).
        duringObjectPass(() -> {
            if (finalHit) boss.collapseToFinalHit();
            boss.onPlayerAttack(player(), null);
        });
    }

    static void duringObjectPass(Runnable action) {
        GameServices.level().getObjectManager().addDynamicObject(new AbstractObjectInstance(
                new ObjectSpawn(player().getCentreX(), player().getCentreY(), 0, 0, 0, false, 0), "Boss hit") {
            @Override public void appendRenderCommands(List<com.openggf.graphics.GLCommand> commands) { }

            @Override public void update(int frameCounter, com.openggf.game.PlayableEntity actor) {
                action.run();
                setDestroyed(true);
            }
        });
    }

    static AbstractBossInstance vulnerableBoss() {
        return GameServices.level().getObjectManager().getActiveObjects().stream()
                .filter(AbstractBossInstance.class::isInstance).map(AbstractBossInstance.class::cast)
                .filter(BossRushSceneFixture::hasAttackableBody)
                .findFirst().orElse(null);
    }

    static boolean hasAttackableBody(AbstractBossInstance boss) {
        int flags = boss.getCollisionFlags();
        if (flags == 0 || boss.getState().hitCount <= 0 || boss.getState().defeated) return false;
        if (boss instanceof com.openggf.game.sonic2.objects.bosses.Sonic2WFZBossInstance
                || boss instanceof com.openggf.game.sonic2.objects.bosses.Sonic2DeathEggRobotInstance
                || boss instanceof com.openggf.game.sonic2.objects.bosses.Sonic2MechaSonicInstance) {
            return (flags & 0x80) == 0;
        }
        if (boss instanceof Sonic2CNZBossInstance) {
            // Obj51's raw collision byte describes the body. The electric field is a separate region.
            return true;
        }
        if (boss instanceof Sonic2ARZBossInstance) {
            // Obj89 confirms a final hit in its own hover routine after descending between the pillars.
            return boss.getState().routine == 2;
        }
        return (flags & 0xC0) == 0xC0;
    }

    void approach(int min, int max, int elapsed) throws Exception {
        tick();
        assertFalse(driver.step != null && driver.step.bossArenaActive(), "one idle step before the trigger");
        assertEquals(elapsed, loop.hostedRuns.hudTimeFrames());
        input.handleKeyEvent(right, GLFW_PRESS);
        int jumpFrom = switch (GameServices.level().getCurrentZone()) {
            case 4 -> 0x2EF0; // Hill Top lava trench
            case 6 -> 0x28EE; // Oil Ocean ledge
            default -> -1;
        };
        if (jumpFrom >= 0) {
            advanceUntil(() -> player().getCentreX() >= jumpFrom, 140, "reach the approach ledge");
            input.handleKeyEvent(jump, GLFW_PRESS);
        }
        boolean braking = GameServices.level().getCurrentZone() == 4;
        BooleanSupplier triggered = () -> driver.step != null && driver.step.bossArenaActive();
        int brake = GameServices.configuration().getInt(SonicConfiguration.LEFT);
        if (braking) {
            // LevEvents_HTZ2_Routine7 (s2.asm:21254-21267) watches camera X.
            // In a wide view that lock comes later in the jump. Start
            // braking over the island's left bank, before passing its
            // right edge at $3000. Keep the trigger check independent.
            advanceUntil(() -> player().getCentreX() >= 0x2F80 || triggered.getAsBoolean(), 260, "reach the middle island");
            input.handleKeyEvent(right, GLFW_RELEASE);
            input.handleKeyEvent(brake, GLFW_PRESS);
            advanceUntil(() -> player().getXSpeed() <= 0 || triggered.getAsBoolean(), 75, "brake or see the trigger");
            if (player().getXSpeed() <= 0) input.handleKeyEvent(brake, GLFW_RELEASE);
        }
        advanceUntil(triggered, 260, "native arena flag rises");
        assertEquals(elapsed, loop.hostedRuns.hudTimeFrames(), "the trigger is the clock's zero point");
        if (braking && player().getXSpeed() > 0) {
            advanceUntil(() -> player().getXSpeed() <= 0, 75, "brake onto Hill Top's middle island");
            input.handleKeyEvent(brake, GLFW_RELEASE);
        }
        advanceUntil(() -> GameServices.camera().getMinX() == min && GameServices.camera().getMaxX() == max,
                260, "native camera locks");
        if (!braking && jumpFrom >= 0) {
            for (int i = 0; i < 26; i++) tick();
        }
        if (jumpFrom >= 0) {
            input.handleKeyEvent(jump, GLFW_RELEASE);
        }
        input.handleKeyEvent(right, GLFW_RELEASE);
        if (GameServices.level().getCurrentZone() == 1 && player().getXSpeed() > 0) {
            int left = GameServices.configuration().getInt(SonicConfiguration.LEFT);
            input.handleKeyEvent(left, GLFW_PRESS);
            advanceUntil(() -> player().getXSpeed() <= 0, 48, "brake on the entry platform");
            // In widescreen the camera locks farther into the room. Walk back
            // onto the permanent middle bank before waiting for the ship.
            // CPZ_2.bin has right-hand Obj0B panels from $2B10, each with
            // $10 half-width. Obj0B_Init (s2.asm:45879-45898).
            if (player().getCentreX() >= 0x2B00) {
                advanceUntil(() -> player().getCentreX() < 0x2AF0, 60, "leave the rotating panel");
                input.handleKeyEvent(left, GLFW_RELEASE);
                input.handleKeyEvent(right, GLFW_PRESS);
                advanceUntil(() -> player().getXSpeed() >= 0, 24, "stay on the middle bank");
                input.handleKeyEvent(right, GLFW_RELEASE);
            }
            input.handleKeyEvent(left, GLFW_RELEASE);
        }
        for (int i = 0; i < 4; i++) tick();
        assertEquals(min, GameServices.camera().getMinX());
        assertEquals(max, GameServices.camera().getMaxX());
        assertFalse(player().getDead());
    }

    /** Use the actual playfield walls, never a projected camera target. */
    void assertArenaFramed(String fight) {
        var camera = GameServices.camera();
        int width = camera.getWidth();
        if (width <= WIDTH) return;
        int left = camera.getMinX() - camera.getX();
        int right = camera.getX() + width - (camera.getMaxX() + WIDTH);
        if (left + right >= 0) {
            assertEquals(left, right, 1, fight + " equal margins");
        } else {
            assertTrue(left <= 0 && right <= 0, fight + " should fill the view, margins " + left + "/" + right);
        }
    }

    int defeat(int elapsed) throws Exception {
        advanceUntil(() -> vulnerableBoss() != null, 700, "boss spawns and opens a hit window");
        assertArenaFramed(IDS[GameServices.level().getCurrentZone()]);
        var boss = vulnerableBoss();
        assertEquals("Sonic2" + IDS[GameServices.level().getCurrentZone()] + "BossInstance",
                boss.getClass().getSimpleName(), "native boss class for this encounter");
        if (boss instanceof Sonic2CNZBossInstance && boss.getState().invulnerabilityTimer != 0) {
            // Obj51's shipped first-hit path starts its inherited timer before normal defeat handling.
            int startingHealth = boss.getState().hitCount;
            hitDuringObjectPass(boss, false);
            advanceUntil(() -> boss.getState().hitCount == startingHealth - 1
                            && boss.getState().invulnerabilityTimer == 0 && hasAttackableBody(boss),
                    150, "Casino Night's native first hit and recovery");
        }
        assertFalse(driver.step.bossDefeated());
        hitDuringObjectPass(boss, true);
        advanceUntil(() -> driver.step.bossDefeated(), 12, "the production final-hit path confirms defeat");
        assertFalse(driver.step.actComplete(), "the split is earlier than the prison");
        int split = Math.toIntExact(driver.step.ordinal() - driver.arenaStep);
        assertTrue(split > 0);
        assertEquals(split, driver.splitFrames().getLast());
        assertEquals(elapsed + split, loop.hostedRuns.hudTimeFrames());
        return split;
    }

    void awaitVictoriousExit(String message) throws Exception {
        int hitTime = loop.hostedRuns.hudTimeFrames();
        var splits = java.util.List.copyOf(driver.splitFrames());
        for (int i = 0; i < 1_200 && driver.ended == null; i++) {
            if (driver.handle.bossDefeatPlaying()) {
                assertFalse(loop.resolveFadeManager().isActive(), message + " premature fade");
                assertEquals(hitTime, loop.hostedRuns.hudTimeFrames());
                assertEquals(splits, driver.splitFrames());
            }
            tick();
        }
        assertEquals(com.openggf.mods.run.RunEndReason.LEFT, driver.ended, message);
        assertEquals(hitTime, driver.result().totalFrames(), message);
    }

    void killPlayer() throws Exception {
        driver.handle.setPlayerLoadout(0, null);
        assertTrue(player().applyHurtOrDeathIgnoringIFrames(player().getCentreX(), false, false));
        advanceUntil(() -> driver.step.playerDead(), 10, "native zero-ring damage becomes death");
    }

    static AbstractPlayableSprite player() {
        return (AbstractPlayableSprite) GameServices.camera().getFocusedSprite();
    }

    void steerStop(int mask) {
        input.handleKeyEvent(right, (mask & INPUT_RIGHT) != 0 ? GLFW_PRESS : GLFW_RELEASE);
        input.handleKeyEvent(GameServices.configuration().getInt(SonicConfiguration.LEFT),
                (mask & INPUT_LEFT) != 0 ? GLFW_PRESS : GLFW_RELEASE);
        input.handleKeyEvent(jump, (mask & INPUT_JUMP) != 0 ? GLFW_PRESS : GLFW_RELEASE);
    }

    void assertLinkedEntrance() {
        var view = driver.stopView();
        assertTrue(view.left() >= screenWidth && view.runnerX() < 0,
                () -> "the supply room starts beyond the right edge " + view);
        assertNearHeldRunner(view);
    }

    void assertNearHeldRunner(com.openggf.mods.run.RunHandle.StopView view) {
        int heldX = player().getCentreX() - com.openggf.camera.CameraPresentationAccess.leftWithShake(GameServices.camera());
        assertTrue(Math.abs(view.left() + view.runnerX() - heldX) <= 12,
                () -> "within a stride of the held player at " + heldX + " " + view);
    }

    /** Four renders of one simulation step. Keep rings and all other passes
     * identical so the control without either sprite still uses the gameplay pass. */
    int verifyRunnerInFront(String id, int top) {
        var view = driver.stopView();
        int width = com.openggf.camera.CameraPresentationAccess.width(GameServices.camera());
        int centre = view.left() + RunHandle.StopView.LEFT_PLATFORM;
        var base = drawGameplay(new LevelManager.LevelRenderOptions(false, false, true, true, true, true, true));
        var runner = drawGameplay(new LevelManager.LevelRenderOptions(true, false, true, true, true, true, true));
        var supplies = drawGameplay(new LevelManager.LevelRenderOptions(false, true, true, true, true, true, true));
        var full = drawGameplay();
        int overlap = 0, runnerInk = 0;
        for (int y = Math.max(0, top - 48); y < Math.min(screenHeight, top + 16); y++) {
            for (int x = Math.max(0, (centre - 56) * screenWidth / width);
                 x < Math.min(screenWidth, (centre + 56) * screenWidth / width); x++) {
                int background = base.argb(x, y) & 0xffffff;
                int body = runner.argb(x, y) & 0xffffff;
                int object = supplies.argb(x, y) & 0xffffff;
                if (body == background || body == object) continue;
                runnerInk++;
                if (object != background) overlap++;
                int visible = full.argb(x, y) & 0xffffff;
                if (visible != body) fail("%s runner covered at %d,%d: runner %06x supply %06x full %06x %s"
                        .formatted(id, x, y, body, object, visible, view));
            }
        }
        if (view.grounded()) assertTrue(runnerInk > 100, "the standing runner is visible");
        return overlap;
    }

    /** During both entry and exit the RINGS row ends at X 88, Y 56 in the stock HUD. */
    void verifyMovingSupplies(String id) {
        int width = com.openggf.camera.CameraPresentationAccess.width(GameServices.camera());
        int anchor = com.openggf.level.objects.HudProfileAccess.nativeOriginX(GameServices.graphics(), width);
        int left = driver.stopView().left() - anchor;
        var room = com.openggf.level.LevelFrameRuntimeAccess.runwayStop(GameServices.level());
        for (int box : driver.monitors().keySet()) {
            int x = left + box;
            if (x + 16 <= 16 || x - 16 >= 88) continue;
            int top = room.monitorY(box) - 16;
            assertTrue(top >= 56, () -> id + " monitor at " + x + "," + top + " crosses RINGS");
        }
    }

    /** Separate the caption overlay from the native sprites and the terrain beneath them. */
    RgbaImage verifyStopPicture(String id, boolean linked) {
        var view = driver.stopView();
        int width = com.openggf.camera.CameraPresentationAccess.width(GameServices.camera());
        var full = drawGameplay();
        loop.renderHostedRunOverlay();
        var sign = captureViewport();
        int hudEnd = com.openggf.level.objects.HudProfileAccess.nativeOriginX(GameServices.graphics(), width) + 164;
        int rightEdge = view.left() + 312;
        var room = com.openggf.level.LevelFrameRuntimeAccess.runwayStop(GameServices.level());
        int highestBox = driver.monitors().keySet().stream().mapToInt(room::monitorY)
                .min().orElse(view.floorY() - 88) - 16;
        assertTrue(highestBox >= 56, () -> id + " monitor overlaps the native HUD at " + highestBox);
        int painted = 0, destination = 0, split = 0;
        for (int y = 0; y < screenHeight; y++) {
            for (int x = 0; x < screenWidth; x++) {
                if (((full.argb(x, y) ^ sign.argb(x, y)) & 0xFFFFFF) == 0) continue;
                // Test the centre of the framebuffer pixel. The 426-wide target scales a 400-wide picture.
                int logicalX = (2 * x + 1) * width / (2 * screenWidth);
                if (logicalX < hudEnd || logicalX >= rightEdge || y < 4 || y < view.floorY() - 156
                        || y >= highestBox - 4) {
                    fail(id + " stray stop chrome at " + x + "," + y + " in " + view);
                }
                int ink = sign.argb(x, y) & 0xFFFFFF;
                if (ink == (MenuTheme.GOLD & 0xFFFFFF)) destination++;
                if (ink == (MenuTheme.TEXT & 0xFFFFFF)) split++;
                painted++;
            }
        }
        assertTrue(painted > 600 && rightEdge <= width && destination >= 40 && split >= 40,
                id + " roadside label in " + view + " next=" + destination + " last=" + split);
        var terrain = drawGameplay(new LevelManager.LevelRenderOptions(true, false, true, true, true, true, true));
        for (var box : driver.monitors().entrySet()) {
            int x = view.left() + box.getKey();
            int y = room.monitorY(box.getKey());
            assertTrue(x >= 16 && x + 16 <= width && y >= 16 && y + 16 <= screenHeight,
                    () -> id + " " + box + " in view " + view);
            assertDrawn(id + " " + box, full, terrain, x, y, width);
            // A moving priority plane can change many pixels even when the
            // entire offer is hidden. Require a bright casing and a real
            // support immediately underneath, in the very same picture.
            // The white border alone can survive a priority tree trunk
            // crossing the centre of the monitor (Green Hill).
            int hidden = 0;
            for (int px = (x - 8) * full.width() / width; px < (x + 8) * full.width() / width; px++) {
                boolean visible = false;
                for (int py = y - 10; py < y + 10; py++) {
                    if (full.argb(px, py) != terrain.argb(px, py)) {
                        visible = true;
                        break;
                    }
                }
                hidden = visible ? 0 : hidden + 1;
                assertTrue(hidden < 4, id + " " + box + " scenery covers the monitor at " + px);
            }
            int casing = 0, support = 0, columns = 0;
            for (int px = (x - 12) * full.width() / width; px < (x + 12) * full.width() / width; px++) {
                boolean grounded = false;
                for (int py = y - 16; py < y + 26; py++) {
                    int colour = full.argb(px, py);
                    if (colour == terrain.argb(px, py)) continue;
                    if (py >= y + 16) {
                        support++;
                        grounded = true;
                    }
                    else if ((colour >> 16 & 255) > 203 && (colour >> 8 & 255) > 203 && (colour & 255) > 203) casing++;
                }
                if (grounded) columns++;
            }
            assertTrue(casing >= 12 && support >= 40 && columns >= 12,
                    id + " " + box + " casing " + casing + " ledge " + support + " across " + columns);
        }
        if (linked) {
            com.openggf.level.RunwayGroundCheck.verifyStopDeck(id,
                    drawGameplay(LevelManager.LevelRenderOptions.tilesOnly()));
            var scenery = drawGameplay(new LevelManager.LevelRenderOptions(false, true, true, true, true, true, true));
            assertDrawn(id + " local runner", full, scenery, view.left() + view.runnerX(),
                    room.runnerScreenY(), width);
        }
        return full;
    }

    private static void assertDrawn(String id, RgbaImage full, RgbaImage control, int x, int y, int width) {
        int changed = 0;
        for (int py = Math.max(0, y - 16); py < Math.min(full.height(), y + 16); py++) {
            for (int px = Math.max(0, (x - 16) * full.width() / width);
                 px < Math.min(full.width(), (x + 16) * full.width() / width); px++) {
                if (full.argb(px, py) != control.argb(px, py)) changed++;
            }
        }
        assertTrue(changed >= 64, id + " visible pixels at " + x + "," + y + " = " + changed);
    }

    void takeMonitor(MonitorContent content) throws Exception {
        takeMonitor(content, 0);
    }

    BossRushStopInput takeMonitor(MonitorContent content, int side) throws Exception {
        int x = driver.monitorX(content);
        var steering = new BossRushStopInput(side);
        var room = driver.stopView();
        boolean arrivingInAir = side == 0 && !room.grounded();
        for (int t = 0; t < 420; t++) {
            assertNotNull(room, "left before taking " + content);
            steerStop(steering.seek(room, x));
            tick();
            room = driver.stopView();
            if (room != null && room.hit() != null) {
                assertEquals(content, room.hit());
                int centre = x < 144 ? RunHandle.StopView.LEFT_PLATFORM : RunHandle.StopView.RIGHT_PLATFORM;
                if (side != 0) assertTrue((steering.launchX - centre) * side >= 46, "jump from the requested side");
                if (x == centre && !arrivingInAir) {
                    assertTrue(steering.climbed, "land on the platform before taking " + content);
                } else {
                    assertFalse(room.grounded(), "break the box in the air");
                }
                if (content == MonitorContent.BASIC_SHIELD
                        && com.openggf.level.LevelFrameRuntimeAccess.onRunwayStrip(GameServices.level())) {
                    assertTrue(player().getRolling() && player().getAir() && player().getYSpeed() < 0,
                            "the descending roll rebounded from the box");
                }
                steerStop(0);
                advanceUntil(() -> driver.stopView().grounded() && !driver.handle.runwayRewardPending(),
                        150, "land and receive " + content);
                return steering;
            }
        }
        return fail("No contact with " + content + " at " + x + " from " + room);
    }

    void leaveStop() throws Exception {
        steerStop(INPUT_RIGHT);
        advanceUntil(() -> !driver.restStopVisible(), 400, "cross the right edge of the stop");
    }

    void advanceUntil(BooleanSupplier done, int limit, String phase) throws Exception {
        for (int i = 0; i < limit && !done.getAsBoolean(); i++) tick();
        assertTrue(done.getAsBoolean(), () -> phase + " after " + limit + " frames"
                + (driver == null || driver.step == null ? "" : ", last step " + driver.step)
                + (GameServices.cameraOrNull() == null ? "" : ", camera %04X/%04X".formatted(
                        (int) GameServices.camera().getX(), (int) GameServices.camera().getY())));
    }

    void tick() throws Exception {
        if (!loop.ownsGameplayFadeLifecycle()) loop.resolveFadeManager().update();
        loop.step();
        if (arenaSurvey != null && driver != null) arenaSurvey.sample(driver.activeArena());
        if (driver != null && driver.handle != null) assertNoGoalCapsule();
    }

    // The last act is still on screen after the result is recorded.
    // Check every step of the return fade as well as each escape.
    private static void assertNoGoalCapsule() {
        var level = GameServices.levelOrNull();
        var objects = level == null ? null : level.getObjectManager();
        if (objects == null) return;
        for (var object : objects.getActiveObjects()) {
            assertFalse(object instanceof com.openggf.game.internal.HostedEncounterEntry.GoalCapsule
                            && !object.isDestroyed(),
                    () -> object.getClass().getSimpleName() + " in zone " + level.getCurrentZone()
                            + " act " + level.getCurrentAct() + " at camera $" + Integer.toHexString(GameServices.camera().getX()));
        }
    }
}
