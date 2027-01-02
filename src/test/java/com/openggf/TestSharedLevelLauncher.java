package com.openggf;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.editor.persistence.FullLevelExporter;
import com.openggf.editor.project.EditorProjectDocument;
import com.openggf.editor.project.EditorProjectMetadata;
import com.openggf.editor.project.EditorProjectRuntimeModule;
import com.openggf.editor.share.ShareUserMessages;
import com.openggf.editor.sprite.SpriteStudioWorkspace;
import com.openggf.game.CharacterKey;
import com.openggf.game.GameDataSource;
import com.openggf.game.GameId;
import com.openggf.game.GameModule;
import com.openggf.game.GameModuleRegistry;
import com.openggf.game.GameplayLaunchTeam;
import com.openggf.game.PlayableCharacterRegistry;
import com.openggf.game.ZoneKey;
import com.openggf.game.ZoneRegistry;
import com.openggf.game.patch.DelegatingGameModule;
import com.openggf.game.modzone.ModZoneRegistrationException;
import com.openggf.game.session.GameplayModeContext;
import com.openggf.game.session.GameplayTeamBootstrap;
import com.openggf.io.DirectoryAccess;
import com.openggf.io.ModAssetRoot;
import com.openggf.io.ModInputLimits;
import com.openggf.level.AbstractLevel;
import com.openggf.level.Block;
import com.openggf.level.Chunk;
import com.openggf.level.Palette;
import com.openggf.level.Pattern;
import com.openggf.level.SolidTile;
import com.openggf.level.objects.creation.CreationBehaviour;
import com.openggf.level.objects.creation.CreationDefinition;
import com.openggf.level.objects.creation.CreationLibrary;
import com.openggf.level.objects.creation.PoseReference;
import com.openggf.mods.ModState;
import com.openggf.mods.ModStateStore;
import com.openggf.mods.code.BakedLevelRef;
import com.openggf.mods.code.ModLevelDefinitionParser;
import com.openggf.mods.code.ModLevelExportStagingValidator;
import com.openggf.mods.code.ModZoneLoader;
import com.openggf.mods.code.ModZoneRegistry;
import com.openggf.mods.code.PreparedModZone;
import com.openggf.mods.run.RunEndReason;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.*;

class TestSharedLevelLauncher {

    @TempDir Path tempDir;

    @Test
    void titleLaunchDelegatesThroughUnifiedInitializeGameAndRecoversOnReloadFailure() {
        var config = SonicConfigurationService.createStandalone();
        List<String> events = new ArrayList<>();
        AtomicReference<String> receivedTarget = new AtomicReference<>();
        AtomicReference<String> errorGame = new AtomicReference<>();
        AtomicReference<String> errorMod = new AtomicReference<>();

        SharedLevelLauncher.launchFromTitle(new SharedLevelLauncher.TitleHost() {
            @Override public SonicConfigurationService config() { return config; }
            @Override public void applyLaunchProfile(String gameCode) { events.add("setup " + gameCode); }
            @Override public void reloadExternalContent() { events.add("reload"); }
            @Override public void refreshLaunchConfig() { events.add("refresh"); }
            @Override public void applyDisplayDimensions() { events.add("display"); }
            @Override public void retireMasterTitle() { events.add("retire"); }
            @Override public void initializeGame(String levelMod) {
                events.add("init");
                receivedTarget.set(levelMod);
            }
            @Override public void showSharedLevelLaunchError(String gameCode, String modId) {
                events.add("error");
                errorGame.set(gameCode);
                errorMod.set(modId);
            }
        }, "level-sam-1234", GameId.S2);

        assertEquals(List.of("setup s2", "reload", "refresh", "display", "retire", "init"), events);
        assertEquals("s2", config.getString(SonicConfiguration.DEFAULT_ROM));
        assertEquals("level-sam-1234", receivedTarget.get());
        assertNull(errorGame.get());

        // Reload failure (including ModZoneRegistrationException) lands on title error offering switch-off.
        events.clear();
        SharedLevelLauncher.launchFromTitle(new SharedLevelLauncher.TitleHost() {
            @Override public SonicConfigurationService config() { return config; }
            @Override public void applyLaunchProfile(String gameCode) { }
            @Override public void reloadExternalContent() {
                throw new ModZoneRegistrationException("level-broken", "Zone registration failed");
            }
            @Override public void refreshLaunchConfig() { events.add("refresh"); }
            @Override public void applyDisplayDimensions() { events.add("display"); }
            @Override public void retireMasterTitle() { events.add("retire"); }
            @Override public void initializeGame(String levelMod) { events.add("init"); }
            @Override public void showSharedLevelLaunchError(String gameCode, String modId) {
                events.add("error");
                errorGame.set(gameCode);
                errorMod.set(modId);
            }
        }, "level-broken", GameId.S3K);

        assertEquals(List.of("error"), events);
        assertEquals("s3k", errorGame.get());
        assertEquals("level-broken", errorMod.get());
    }

    @Test
    void disableModInStateSwitchesOffOnlyTheFailingSharedLevel() throws IOException {
        Path modsDir = tempDir.resolve("mods");
        var store = new ModStateStore(modsDir);
        store.save(new ModState(ModState.CURRENT_FORMAT_VERSION, List.of(
                new ModState.Entry("other-mod", true, 0, false, null),
                new ModState.Entry("level-broken-1234", true, 1, false, null))));

        // Desktop storage supplies a relative path. The state store only accepts absolute, normalized roots.
        Path workingDir = Path.of("").toAbsolutePath();
        Path supplied = workingDir.getRoot().equals(modsDir.getRoot()) ? workingDir.relativize(modsDir) : modsDir;
        SharedLevelLauncher.disableModInState(supplied.resolve("."), "level-broken-1234");

        var after = store.load().state().entries();
        assertEquals(2, after.size());
        assertTrue(after.stream().anyMatch(e -> e.id().equals("other-mod") && e.enabled() && e.order() == 0));
        assertTrue(after.stream().anyMatch(e -> e.id().equals("level-broken-1234") && !e.enabled() && e.order() == 1));
    }

    @Test
    void playFromEditorRestoresEditorCompleteWithClearMessageOnMissingZoneRegistrationAndTeamErrors() {
        var s2 = GameModuleRegistry.createStockModule(GameId.S2);
        var doc = minimalDoc();
        GameDataSource dummySource = new GameDataSource() {
            @Override public java.util.Optional<com.openggf.data.Rom> rom() { return java.util.Optional.empty(); }
            @Override public java.io.InputStream openAsset(String normalizedPath) throws IOException {
                throw new IOException("No asset: " + normalizedPath);
            }
            @Override public String identity() { return "dummy"; }
        };

        // 1. Missing/unregistered zone -> must restore editor and throw localized UserFacingIOException.
        AtomicBoolean restored = new AtomicBoolean(false);
        AtomicBoolean stopped = new AtomicBoolean(false);
        var missingEx = assertThrows(ShareUserMessages.UserFacingIOException.class, () ->
                SharedLevelLauncher.playFromEditor(stubEditorHost(s2, restored, stopped, null),
                        doc, s2, dummySource, "level-missing", "missing-zone"));
        assertTrue(restored.get(), "Editor must be restored when zone is missing");
        assertTrue(stopped.get(), "Hosted run must be stopped on failure");
        assertFalse(missingEx.getMessage().isBlank());

        // 2. ModZoneRegistrationException during resolveLaunchModule -> restores editor with clear message.
        restored.set(false);
        stopped.set(false);
        var regEx = assertThrows(ShareUserMessages.UserFacingIOException.class, () ->
                SharedLevelLauncher.playFromEditor(stubEditorHost(s2, restored, stopped,
                                () -> { throw new ModZoneRegistrationException("level-bad-reg", "HUD palette reserved"); }),
                        doc, s2, dummySource, "level-bad-reg", "bad-reg"));
        assertTrue(restored.get(), "Editor must be restored on ModZoneRegistrationException");
        assertEquals(com.openggf.i18n.UiMessages.text("share.play_as_friend.zone_registration_failed"),
                regEx.getMessage());

        // 3. Unavailable team (Engine.TeamUnavailable) -> restores editor with clear team message.
        restored.set(false);
        stopped.set(false);
        var teamEx = assertThrows(ShareUserMessages.UserFacingIOException.class, () ->
                SharedLevelLauncher.playFromEditor(stubEditorHost(s2, restored, stopped,
                                () -> { throw new Engine.TeamUnavailable(new IOException("Missing donor")); }),
                        doc, s2, dummySource, "level-team", "team-zone"));
        assertTrue(restored.get(), "Editor must be restored on TeamUnavailable");
        assertTrue(teamEx.getMessage().toLowerCase(java.util.Locale.ROOT).contains("team")
                || teamEx.getMessage().toLowerCase(java.util.Locale.ROOT).contains("character"), teamEx.getMessage());

        // 4. GameplayTeamBootstrap.UnavailableRequiredCharacter -> restores editor with clear team message.
        restored.set(false);
        stopped.set(false);
        var charEx = assertThrows(ShareUserMessages.UserFacingIOException.class, () ->
                SharedLevelLauncher.playFromEditor(stubEditorHost(s2, restored, stopped,
                                () -> GameplayTeamBootstrap.requireExactTeam(PlayableCharacterRegistry.empty(),
                                        new GameplayLaunchTeam(CharacterKey.mod("other", "hero"), List.of()))),
                        doc, s2, dummySource, "level-char", "char-zone"));
        assertTrue(restored.get(), "Editor must be restored on UnavailableRequiredCharacter");
        assertTrue(charEx.getMessage().toLowerCase(java.util.Locale.ROOT).contains("team")
                || charEx.getMessage().toLowerCase(java.util.Locale.ROOT).contains("character"), charEx.getMessage());
    }

    @Test
    void incompatibleSecondActIsRefusedBeforePlayingAndOtherCampaignsAreUnaffected() throws Exception {
        var host = GameModuleRegistry.createStockModule(GameId.S2);
        var project = minimalDoc();
        var clean = campaignAct(host, project, "good", 0);
        var first = campaignAct(host, project, "mixed", 0);
        var blank = CreationDefinition.blank("mark", "Mark", 8, 8, 2, new CreationBehaviour.Hazard());
        var link = new PoseReference("s1", "signals", 0, "0".repeat(64), List.of());
        project.setCreations(CreationLibrary.EMPTY.with(new CreationDefinition(
                blank.id(), blank.name(), 8, 8, 2, List.of(CreationDefinition.Frame.linked(link, 64)),
                blank.animations(), blank.hitbox(), blank.behaviour())));
        var second = campaignAct(host, project, "mixed", 1);
        var zones = ModZoneRegistry.decorate(host.getZoneRegistry(), List.of(clean, first, second));
        var module = new DelegatingGameModule(host, "test") {
            @Override public ZoneRegistry getZoneRegistry() { return zones; }
        };
        var media = new com.openggf.game.RomDataSource(new com.openggf.data.Rom(), "test");
        assertDoesNotThrow(() -> SharedLevelLauncher.checkGamePoses(module, media, "good"));
        var restored = new AtomicBoolean();
        var failure = assertThrows(ShareUserMessages.UserFacingIOException.class, () ->
                SharedLevelLauncher.playFromEditor(stubEditorHost(module, restored, new AtomicBoolean(), null),
                        project, host, media, "mixed", "studio"));
        assertTrue(restored.get());
        assertTrue(failure.getMessage().contains("Sonic 1"), failure::getMessage);
    }

    private PreparedModZone campaignAct(GameModule host, EditorProjectDocument project, String id, int act)
            throws IOException {
        var path = tempDir.resolve(id + "-" + act);
        var request = EditorProjectRuntimeModule.request(project, path, 48, 48);
        new FullLevelExporter(new ModLevelExportStagingValidator(host)).export(project.level(), request);
        try (var assets = ModAssetRoot.directory(tempDir, path, ModInputLimits.production(), DirectoryAccess.TEST)) {
            var definition = ModLevelDefinitionParser.read(assets, new BakedLevelRef("level.json"));
            var data = ModZoneLoader.prepareHostData(definition);
            return new PreparedModZone(id, "studio", null, definition, null, "Studio", 0, 0, 48, 48,
                    host.getModZoneAdapter().runtimeProfile(id, data), data, false, act, null, true);
        }
    }

    @Test
    void unregisteredSharedZoneReturnsEmptyAndErrorVisibilityHelperIsSafe() {
        var s2 = GameModuleRegistry.createStockModule(GameId.S2);
        assertTrue(SharedLevelLauncher.resolveTargetZone(s2, ZoneKey.mod("missing-mod", "missing-zone")).isEmpty());
        assertTrue(SharedLevelLauncher.resolveTargetZone(s2, null).isEmpty());
        assertDoesNotThrow(() -> SharedLevelLauncher.ensureTitleVisibleAfterError(null));
    }

    @Test
    void openSpriteImportInStudioActivatesStudioAndQueuesFileAndRequiresProject() throws Exception {
        var doc = minimalDoc();
        var studio = new SpriteStudioWorkspace(new SpriteStudioWorkspace.Host() {
            @Override public EditorProjectDocument document() { return doc; }
            @Override public void finishPendingEdits() { }
            @Override public void selectBrush(String creationId) { }
            @Override public void status(String message) { }
            @Override public void execute(com.openggf.editor.EditorCommand command) { command.apply(); }
        });
        Path pngFile = tempDir.resolve("hero.png");
        Path spriteFile = tempDir.resolve("hero.ogfsprite");
        java.nio.file.Files.write(pngFile, new byte[]{1, 2, 3});
        java.nio.file.Files.write(spriteFile, new byte[]{1, 2, 3});

        // No open project -> localized needs_project error, studio stays inactive.
        var noProj = assertThrows(ShareUserMessages.UserFacingException.class,
                () -> SharedLevelLauncher.openSpriteImportInStudio(null, studio, pngFile));
        assertEquals(com.openggf.i18n.UiMessages.text("share.import.needs_project"), noProj.getMessage());
        assertFalse(studio.active());

        // With an open project -> activates Sprite Studio and queues PNG / .ogfsprite for Page.IMPORT.
        SharedLevelLauncher.openSpriteImportInStudio(doc, studio, pngFile);
        assertTrue(studio.active());
        assertEquals(pngFile, studio.takeDropped());

        SharedLevelLauncher.openSpriteImportInStudio(doc, studio, spriteFile);
        assertTrue(studio.active());
        assertEquals(spriteFile, studio.takeDropped());
    }

    private static SharedLevelLauncher.EditorHost stubEditorHost(
            GameModule module, AtomicBoolean restored, AtomicBoolean stopped, Runnable onResolve) {
        return new SharedLevelLauncher.EditorHost() {
            @Override public void finishPendingEdits() { }
            @Override public void rememberEditorView() { }
            @Override public void reloadExternalContent() { }
            @Override public GameModule resolveLaunchModule(GameModule rootModule) {
                if (onResolve != null) onResolve.run();
                return module;
            }
            @Override public int audioOutputSampleRate() { return 44_100; }
            @Override public void initializeGameplayRuntime(GameplayModeContext gameplay) { }
            @Override public void clearEditorSaveManager() { }
            @Override public void loadEditorHostedPlaytest(GameplayModeContext gameplay, int zone, int act,
                                                           Consumer<RunEndReason> onFinished) { }
            @Override public void stopEditorHostedRun() { stopped.set(true); }
            @Override public void showEditorProject(EditorProjectDocument document) { restored.set(true); }
            @Override public void reportEditorStatus(RunEndReason reason) { }
            @Override public void reportEditorFailure(Exception failure) { }
        };
    }

    private static EditorProjectDocument minimalDoc() {
        var source = new AbstractLevel(0x40) {
            {
                patterns = new Pattern[]{new Pattern(), new Pattern()};
                patternCount = 2;
                chunks = new Chunk[]{new Chunk(), new Chunk()};
                chunkCount = 2;
                blocks = new Block[]{new Block(8)};
                blockCount = 1;
                solidTiles = new SolidTile[]{new SolidTile(0, new byte[16], new byte[16], (byte) 0)};
                solidTileCount = 1;
                palettes = new Palette[]{new Palette(), new Palette(), new Palette(), new Palette()};
                map = new com.openggf.level.Map(2, 4, 2);
                objects = List.of();
                rings = List.of();
                minX = 0; minY = 0; maxX = 511; maxY = 255;
            }
            @Override public int getChunksPerBlockSide() { return 8; }
            @Override public int getBlockPixelSize() { return 128; }
        };
        var meta = new EditorProjectMetadata(GameId.S2, "Launcher Test", 0, 0, "fixture", 48, 48,
                0, 511, 0, 255, new FullLevelExporter.ExportMusic.Stock(0x81), null);
        return EditorProjectDocument.create(meta, source);
    }
}
