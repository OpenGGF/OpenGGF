package com.openggf.editor.project;

import com.openggf.Engine;
import com.openggf.LiveEngineScript;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.data.RomIdentity;
import com.openggf.desktop.DesktopWorker;
import com.openggf.editor.share.LevelShareService;
import com.openggf.game.*;
import com.openggf.game.modzone.ModLevelSettings;
import com.openggf.isolation.SessionClient;
import com.openggf.isolation.SessionInput;
import com.openggf.isolation.SessionPlan;
import com.openggf.isolation.SessionTransport;
import com.openggf.isolation.SessionWorker;
import com.openggf.level.LevelManager;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.authored.AuthoredObjectProperties.Creation;
import com.openggf.level.objects.creation.*;
import com.openggf.level.objects.creation.CreationBehaviour.*;
import com.openggf.mods.code.ModExecutionHost;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.tests.RomTestUtils;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.io.File;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.PipedInputStream;
import java.io.PipedOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.lwjgl.glfw.GLFW.*;

/**
 * Plays a bundle of two shared levels the way a friend does, in the live engine with the real games:
 * from its row in the mod manager, through a lost life and a rewind, to its end and back at the title,
 * where New Game is still the stock game. Run by name with {@code -Dtest=SharedLevelInGame}.
 */
@Isolated
class SharedLevelInGame {
    @TempDir Path data;
    private LiveEngineScript live;
    private String owner = "my-bundle";

    @ParameterizedTest @EnumSource(value = GameId.class, names = {"S1", "S2", "S3K"})
    void aBundleIsPlayedFromTheModsScreenAndLeavesTheGameAlone(GameId id) throws Exception {
        File rom = rom(id);
        installSwitchedOff(id);
        LiveEngineScript.play(data, 1280, 720, config -> configure(config, id, rom), engine -> { live = engine; script(id); });
    }

    private static void configure(SonicConfigurationService config, GameId id, File rom) {
        config.setConfigValue(switch (id) {
            case S1 -> SonicConfiguration.SONIC_1_ROM;
            case S2 -> SonicConfiguration.SONIC_2_ROM;
            default -> SonicConfiguration.SONIC_3K_ROM;
        }, rom.getAbsolutePath());
        config.setConfigValue(SonicConfiguration.SHOW_LEGAL_DISCLAIMER_ON_STARTUP, false);
        config.setConfigValue(SonicConfiguration.MASTER_TITLE_SCREEN_ON_STARTUP, true);
        config.setConfigValue(SonicConfiguration.SETUP_GUIDE, "done");
        config.setConfigValue(SonicConfiguration.TITLE_SCREEN_ON_STARTUP, false);
        config.setConfigValue(SonicConfiguration.LEVEL_SELECT_ON_STARTUP, false);
        config.setConfigValue(SonicConfiguration.S3K_SKIP_INTROS, true);
        config.setConfigValue(SonicConfiguration.LIVE_REWIND_ENABLED, true);
        config.setConfigValue(SonicConfiguration.LIVE_REWIND_KEY, GLFW_KEY_R);
        config.setConfigValue(SonicConfiguration.AUDIO_MUSIC_VOLUME, 0);
    }

    /** The ordinary download plays a dropped file and the editor's finished file itself, and keeps both as mods. */
    @ParameterizedTest @EnumSource(value = GameId.class, names = {"S1", "S2", "S3K"})
    void theDownloadPlaysAFriendsFileItself(GameId id) throws Exception {
        File rom = rom(id);
        var module = GameModuleRegistry.createStockModule(id);
        Path drop = Files.createDirectories(data.resolve("drop"));
        var bundle = bundle(drop, id, module);
        var document = act(id);
        var finished = new LevelShareService().shareLevel(document, new LevelShareService.ShareRequest("My level", "Me", "One level", true,
                drop.resolve("level.jar")), module);
        LiveEngineScript.play(data, 1280, 720, config -> configure(config, id, rom),
                engine -> { live = engine; downloadScript(id, bundle, document, finished); });
    }

    private void downloadScript(GameId id, LevelShareService.ShareResult bundle, EditorProjectDocument document,
                                LevelShareService.ShareResult finished) throws Exception {
        assertEquals(ModExecutionHost.Role.STANDARD, ModExecutionHost.ordinaryRole(), "Else the other process plays it, as the test below");
        var page = live.importPage();
        reach("the title", 600, () -> mode() == GameMode.MASTER_TITLE_SCREEN);
        live.frames(120);
        live.drop(bundle.outputJar());
        reach("the page of the file", 3000, () -> page.isOpen() && !page.busy());
        picture(id, "download-dropped");
        assertNull(page.error());
        owner = bundle.info().modId();
        live.tap(GLFW_KEY_ENTER);
        level(0);
        picture(id, "download-level");
        assertNull(page.session(), "no second process");
        finish();
        level(1);
        finish();
        reach("the title after the last level", 1200, () -> mode() == GameMode.MASTER_TITLE_SCREEN);
        live.frames(90);
        picture(id, "download-title-again");

        var workspace = live.engine().getEditorProjectWorkspace();
        live.inEngine(() -> workspace.openProject(document));
        reach("the editor", 600, () -> mode() == GameMode.EDITOR);
        live.inEngine(() -> workspace.shareFlow().showShareResult(finished, false));
        live.frames(5);
        picture(id, "download-shared");
        owner = finished.info().modId();
        live.tap(GLFW_KEY_ENTER);
        level(0);
        picture(id, "download-as-a-friend");
        live.hold(GLFW_KEY_RIGHT);
        reach("the editor after the goal", 1800, () -> mode() == GameMode.EDITOR);
        live.release(GLFW_KEY_RIGHT);
        live.frames(5);
        picture(id, "download-editor-again");
        assertSame(document, workspace.document());
        try (var mods = Files.list(data.resolve("mods"))) {
            assertEquals(2, mods.filter(file -> file.toString().endsWith(".jar")).count(), "both files are mods now");
        }
    }

    private static LevelShareService.ShareResult bundle(Path folder, GameId id, GameModule module) throws Exception {
        var files = List.of(folder.resolve("one.ogfproject"), folder.resolve("two.ogfproject"));
        for (Path file : files) new EditorProjectStore().save(file, act(id));
        return new LevelShareService().shareBundle(files, new LevelShareService.ShareRequest("My bundle", "A friend",
                "Two short levels", true, folder.resolve("bundle.jar")), module);
    }

    /**
     * A player's build that isolates mods never opens a file from somebody else. There the levels run in a second process,
     * and they do here: a dropped file, the library and the editor's finished file. Only the sandbox of the
     * operating system around that process is missing.
     */
    @ParameterizedTest @EnumSource(value = GameId.class, names = {"S1", "S2", "S3K"})
    void anIsolatingBuildPlaysAFriendsFileInAnotherProcess(GameId id) throws Exception {
        File rom = rom(id);
        var module = GameModuleRegistry.createStockModule(id);
        Path drop = Files.createDirectories(data.resolve("drop")), bundle = bundle(drop, id, module).outputJar();
        var document = act(id);
        var finished = new LevelShareService().shareLevel(document, new LevelShareService.ShareRequest("My level", "Me", "One level", true,
                drop.resolve("level.jar")), module);
        LiveEngineScript.play(data, 1280, 720, () -> new WorkerProcess(data.resolve("worker.log")), config -> configure(config, id, rom),
                engine -> { live = engine; playerScript(id, bundle, document, finished); });
    }

    private void playerScript(GameId id, Path bundle, EditorProjectDocument document, LevelShareService.ShareResult finished) throws Exception {
        var page = live.importPage();
        reach("the title", 600, () -> mode() == GameMode.MASTER_TITLE_SCREEN);
        live.frames(120);
        var title = live.engine().getMasterTitleScreen();
        String chosen = title.getSelectedGameId();
        live.drop(bundle);
        reach("the page of the file", 3000, () -> page.isOpen() && !page.busy());
        picture(id, "player-dropped");
        assertNull(page.error());
        live.tap(GLFW_KEY_ENTER);
        reach("the first level", 3000, () -> page.session() != null && page.session().playing());
        live.frames(200);
        picture(id, "player-level");
        live.hold(GLFW_KEY_RIGHT);
        reach("the end of the bundle", 3600, () -> !page.isOpen());
        live.frames(60);
        live.release(GLFW_KEY_RIGHT);
        assertEquals(GameMode.MASTER_TITLE_SCREEN, mode());
        live.frames(30);
        assertEquals(chosen, title.getSelectedGameId(), "running to the goal does not choose another game");
        picture(id, "player-title-again");

        String kept;
        try (var library = Files.list(data.resolve("isolated-imports"))) {
            kept = library.map(file -> file.getFileName().toString()).filter(name -> name.endsWith(".jar")).findFirst().orElseThrow();
        }
        live.inEngine(() -> TitleContentImportAccess.showInMods(title, kept));
        live.frames(60);
        picture(id, "player-mods");
        live.tap(GLFW_KEY_ENTER);
        picture(id, "player-mods-level");
        live.tap(GLFW_KEY_ENTER);
        reach("the level from the library", 3000, title::playingIsolatedSession);
        live.frames(60);
        live.tap(GLFW_KEY_ESCAPE);
        picture(id, "player-paused");
        assertFalse(title.playingIsolatedSession());
        live.tap(GLFW_KEY_DOWN);
        live.tap(GLFW_KEY_ENTER);
        live.frames(30);
        picture(id, "player-left");
        assertEquals(GameMode.MASTER_TITLE_SCREEN, mode());

        var workspace = live.engine().getEditorProjectWorkspace();
        live.inEngine(() -> workspace.openProject(document));
        reach("the editor", 600, () -> mode() == GameMode.EDITOR);
        live.tap(GLFW_KEY_TAB, GLFW_KEY_LEFT_SHIFT);
        reach("the test play", 900, () -> mode() == GameMode.LEVEL && player() != null && !player().getAir() && !player().isControlLocked());
        picture(id, "player-test-play");
        live.hold(GLFW_KEY_RIGHT);
        reach("the editor after the goal", 1800, () -> mode() == GameMode.EDITOR);
        live.release(GLFW_KEY_RIGHT);
        live.frames(5);
        assertSame(document, workspace.document());

        live.inEngine(() -> workspace.shareFlow().showShareResult(finished, false));
        live.frames(5);
        picture(id, "player-shared");
        live.tap(GLFW_KEY_ENTER);
        reach("the finished file", 3000, () -> page.session() != null && page.session().playing());
        live.frames(60);
        picture(id, "player-as-a-friend");
        live.hold(GLFW_KEY_RIGHT);
        reach("the end of the finished file", 3600, () -> !page.isOpen());
        live.release(GLFW_KEY_RIGHT);
        live.frames(30);
        picture(id, "player-editor-again");
        assertEquals(GameMode.EDITOR, mode());
        assertSame(document, workspace.document());
        assertTrue(workspace.menu().isOpen(), "the page of the finished file waits");
        try (var library = Files.list(data.resolve("isolated-imports"))) {
            assertEquals(2, library.count(), "a try does not add the level to the mods");
        }
    }

    /** The packaged game's worker without its sandbox. */
    private static final class WorkerProcess implements SessionTransport {
        private final Process process;

        private WorkerProcess(Path log) throws java.io.IOException {
            process = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin", "java").toString(), "-Xmx800m",
                    "-cp", System.getProperty("java.class.path"), WorkerProcess.class.getName())
                    .redirectError(ProcessBuilder.Redirect.appendTo(log.toFile())).start();
        }

        public static void main(String[] none) throws java.io.IOException {
            var frames = new java.io.FileOutputStream(java.io.FileDescriptor.out);
            System.setOut(System.err);
            SessionWorker.run(new DesktopWorker(), System.in, frames);
        }

        @Override public InputStream input() { return process.getInputStream(); }
        @Override public OutputStream output() { return process.getOutputStream(); }
        @Override public void close() { process.destroyForcibly(); }
    }

    /**
     * A build that isolates mods plays them in a process of their own. This is that process's own entry, wire and
     * window, driven by the real player end; only the process boundary is missing.
     */
    @ParameterizedTest @EnumSource(value = GameId.class, names = {"S1", "S2", "S3K"})
    void startGameInASessionStartsTheSharedLevels(GameId id) throws Exception {
        File rom = rom(id);
        installSwitchedOff(id);
        var plan = new SessionPlan(List.of(SessionPlan.Artifact.local(data.resolve("mods/my-bundle.jar"))),
                List.of(new SessionPlan.Cartridge(switch (id) { case S1 -> RomIdentity.S1; case S2 -> RomIdentity.S2; default -> RomIdentity.S3K; },
                        new com.openggf.data.RomByteReader(Files.readAllBytes(rom.toPath())))), false);
        var toWorker = new PipedInputStream(1 << 16);
        var requests = new PipedOutputStream(toWorker);
        var toPlayer = new PipedInputStream(1 << 16);
        var answers = new PipedOutputStream(toPlayer);
        var problem = new java.util.concurrent.atomic.AtomicReference<Throwable>();
        com.openggf.data.RomManager.getInstance().setRom(null);
        // The engine belongs to the thread that first ran it, so the worker keeps this one.
        var player = new Thread(() -> {
            try (var client = new SessionClient(() -> new SessionTransport() {
                @Override public InputStream input() { return toPlayer; }
                @Override public OutputStream output() { return requests; }
                @Override public void close() {
                    try { requests.close(); answers.close(); } catch (java.io.IOException ignored) { }
                }
            }, plan, null, null)) {
                playSession(client);
            } catch (Throwable failure) { problem.set(failure); }
        }, "session player");
        player.start();
        try { SessionWorker.run(new DesktopWorker(), toWorker, answers); }
        catch (java.io.IOException | java.io.UncheckedIOException closed) { toWorker.close(); } // The player hung up.
        finally {
            answers.close();
            player.join(20_000);
        }
        if (problem.get() != null) throw new AssertionError(problem.get());
    }

    private void playSession(SessionClient client) throws InterruptedException {
        session = client;
        SessionInput none = SessionInput.NONE, right = new SessionInput(8, 0, false, false, -1, -1, false, 0);
        during(none, "the first level, with no title or menu before it", () -> client.acceptedFrames() > 0 && standing(0));
        during(right, "the second level", () -> standing(1));
        for (long end = System.nanoTime() + 30_000_000_000L; client.state() == SessionClient.State.PLAYING; Thread.sleep(8)) {
            assertTrue(System.nanoTime() < end, "The last level has no end");
            client.update(right);
        }
        assertEquals(SessionClient.State.CANCELLED, client.state(), "the session ends with the last level, and keeps nothing");
    }

    private SessionClient session;

    private void during(SessionInput input, String what, java.util.function.BooleanSupplier ready) throws InterruptedException {
        long end = System.nanoTime() + 30_000_000_000L;
        while (!ready.getAsBoolean()) {
            if (System.nanoTime() > end || session.state() != SessionClient.State.STARTING && session.state() != SessionClient.State.PLAYING) {
                sessionPicture("stuck");
                fail("Waited for " + what + ": " + session.state());
            }
            session.update(input);
            Thread.sleep(8);
        }
    }

    private void sessionPicture(String name) {
        var pixels = java.nio.ByteBuffer.allocateDirect(320 * 224 * 4);
        if (!session.copyLatest(pixels)) return;
        var image = com.openggf.platform.image.PixelImage.blank(320, 224);
        for (int i = 0; i < 320 * 224; i++) {
            int rgba = pixels.getInt(i * 4);
            image.setRGB(i % 320, 223 - i / 320, 0xff000000 | rgba >>> 8);
        }
        try { com.openggf.platform.image.PngCodec.write(Files.createDirectories(Path.of("target/shared-level-in-game")).resolve("session-" + name + ".png"), image); }
        catch (java.io.IOException unwritten) { throw new java.io.UncheckedIOException(unwritten); }
    }

    private boolean standing(int act) {
        return Engine.getInstance() != null && Engine.getInstance().getCurrentGameMode() == GameMode.LEVEL && GameServices.levelOrNull() != null
                && manager().getCurrentAct() == act && zone() instanceof ZoneKey.Mod key && key.ownerModId().equals(owner)
                && player() != null && !player().getDead() && !player().isControlLocked() && !player().getAir() && player().getCentreX() < 100;
    }

    private void script(GameId id) throws Exception {
        reach("the title", 600, () -> mode() == GameMode.MASTER_TITLE_SCREEN);
        live.frames(120);
        play(id);
        picture(id, "level");
        int lives = GameServices.gameState().getLives();
        assertTrue(Files.readString(data.resolve("mods/modstate.json")).contains("true"), "Play switched the levels on");

        live.hold(GLFW_KEY_RIGHT);
        reach("Sonic under way", 300, () -> player().getCentreX() > 160);
        live.release(GLFW_KEY_RIGHT);
        int there = player().getCentreX();
        live.hold(GLFW_KEY_R);
        reach("Sonic back at the start by rewind", 600, () -> player().getCentreX() < there - 60);
        live.release(GLFW_KEY_R);
        live.frames(30);
        assertEquals(GameMode.LEVEL, mode());

        live.inEngine(() -> player().applyPitDeath());
        reach("the lost life", 600, () -> GameServices.gameState().getLives() == lives - 1);
        level(0);

        live.inEngine(() -> {
            while (GameServices.gameState().getLives() > 1) GameServices.gameState().loseLife();
            GameServices.gameState().addContinue();
            player().applyPitDeath();
        });
        reach("the continue screen", 1500, () -> mode() == GameMode.CONTINUE_SCREEN);
        live.frames(240); // Sonic 1 takes Start only once Sonic has landed.
        live.tap(GLFW_KEY_ENTER);
        level(0);
        assertEquals(3, GameServices.gameState().getLives(), "a continue");

        finish();
        level(1);
        assertEquals(3, GameServices.gameState().getLives(), "the bundle is one run");
        finish();
        reach("the title after the last level", 1200, () -> mode() == GameMode.MASTER_TITLE_SCREEN);
        live.frames(90);
        picture(id, "title-again");
        try (var saves = Files.exists(data.resolve("saves")) ? Files.walk(data.resolve("saves")) : java.util.stream.Stream.<Path>empty()) {
            assertEquals(List.of(), saves.filter(Files::isRegularFile).filter(file -> file.getFileName().toString().startsWith("slot")).toList());
        }

        play(id);
        live.inEngine(() -> {
            while (GameServices.gameState().getLives() > 1) GameServices.gameState().loseLife();
            player().applyPitDeath();
        });
        reach("the title after the last life", 1500, () -> mode() == GameMode.MASTER_TITLE_SCREEN);
        live.frames(90);

        live.inEngine(() -> live.engine().exitMasterTitleScreen(id.code()));
        reach("the stock game", 600, () -> GameServices.levelOrNull() != null && manager().getCurrentLevel() != null);
        assertFalse(zone() instanceof ZoneKey.Mod, "New Game is the stock game");
        assertInstanceOf(ZoneKey.Mod.class, manager().getGameModule().getZoneRegistry().zoneKey(
                manager().getGameModule().getZoneRegistry().getZoneCount() - 1), "while the levels are switched on");
        assertFalse(manager().getGameModule().getZoneRegistry().zoneKey(
                manager().getGameModule().getDataSelectHostProfile().newGameDestination().zone()) instanceof ZoneKey.Mod);
    }

    /** Presses Play on the bundle's row in the mod manager. */
    private void play(GameId id) throws Exception {
        live.inEngine(() -> TitleContentImportAccess.reopenMods(live.engine().getMasterTitleScreen(), "my-bundle"));
        live.frames(5);
        picture(id, "mods");
        live.tap(GLFW_KEY_RIGHT);
        live.tap(GLFW_KEY_ENTER);
        level(0);
    }

    private static File rom(GameId id) {
        File rom = switch (id) {
            case S1 -> RomTestUtils.ensureSonic1RomAvailable();
            case S2 -> RomTestUtils.ensureSonic2RomAvailable();
            default -> RomTestUtils.ensureSonic3kRomAvailable();
        };
        assumeTrue(rom != null, "Needs the " + id + " ROM");
        return rom;
    }

    /** Waits until the player can move in an act of the bundle. */
    private void level(int act) {
        for (int look = 0; look < 2; look++) { // The first may fall between the load and the title card.
            reach("act " + (act + 1) + " of the bundle", 900, () -> standing(act));
            live.frames(10);
        }
    }

    private void reach(String what, int most, java.util.function.BooleanSupplier ready) {
        try { live.until(what, most, ready); }
        catch (AssertionError late) {
            live.picture(Path.of("target/shared-level-in-game/stuck.png"));
            throw new AssertionError(late.getMessage() + " in " + mode(), late);
        }
    }

    private void finish() {
        live.hold(GLFW_KEY_RIGHT);
        int act = manager().getCurrentAct();
        reach("the goal", 900, () -> mode() != GameMode.LEVEL || GameServices.levelOrNull() == null || manager().getCurrentAct() != act);
        live.release(GLFW_KEY_RIGHT);
    }

    private void picture(GameId id, String name) { live.picture(Path.of("target/shared-level-in-game", id.code() + "-" + name + ".png")); }
    private GameMode mode() { return live.engine().getCurrentGameMode(); }
    private static LevelManager manager() { return GameServices.level(); }
    private static ZoneKey zone() { return manager().getGameModule().getZoneRegistry().zoneKey(manager().getCurrentZone()); }
    private static AbstractPlayableSprite player() { return GameServices.sprites().getMainPlayable(); }

    /** Two short levels with a floor and a goal, installed as a friend's bundle that is not switched on. */
    private void installSwitchedOff(GameId game) throws Exception {
        Path mods = Files.createDirectories(data.resolve("mods"));
        var files = List.of(data.resolve("one.ogfproject"), data.resolve("two.ogfproject"));
        for (Path file : files) new EditorProjectStore().save(file, act(game));
        new EditorCampaignExportService().export(files, new EditorCampaignExportService.Request(mods.resolve("my-bundle.jar"),
                "my-bundle", "My bundle", "1.0.0", "Test", "bundle"), GameModuleRegistry.createStockModule(game));
    }

    private static EditorProjectDocument act(GameId game) {
        var source = new TestEditorProjects.Fixture(game);
        source.getPalette(1).getColor(8).fromSegaFormat(0xc00); // Exports take native colours only.
        if (game == GameId.S1) source.getChunk(1).restoreState(new int[]{0, 0, 0, 0, 0, 0}); // One collision path.
        var document = EditorProjectDocument.blank(TestEditorProjects.metadata(game, source).withStart(40, 150)
                .withSettings(ModLevelSettings.DEFAULT), source, 6, 4);
        byte[] brick = new byte[128 * 16];
        for (int i = 0; i < brick.length; i++) brick[i] = (byte) (i < 256 ? 3 : 6);
        var floor = CreationDefinition.blank("floor", "Floor", 128, 16, 0, new Solid(false));
        document.setCreations(new CreationLibrary(List.of(), List.of(
                new CreationDefinition("floor", "Floor", 128, 16, 0, List.of(new CreationDefinition.Frame(brick)),
                        floor.animations(), floor.hitbox(), floor.behaviour()),
                CreationDefinition.blank("goal", "Goal", 32, 48, 0,
                        new Pickup(Reward.RINGS, 1).withActions(Actions.NONE.set(Option.EFFECT, 8))))));
        for (int x = 64; x < 768; x += 128) place(document, "floor", x, 184);
        place(document, "goal", 400, 152);
        return document;
    }

    private static void place(EditorProjectDocument document, String id, int x, int y) {
        var sprite = document.creations().find(id);
        document.level().addObjectSpawn(new ObjectSpawn(x, y, 0, 0, 0, false, y, document.level().getObjects().size(),
                "openggf", "openggf:creation", new Creation(sprite.width(), sprite.height(), id)));
    }
}
