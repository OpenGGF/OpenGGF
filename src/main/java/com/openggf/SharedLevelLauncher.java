package com.openggf;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.data.RomImageCatalogue;
import com.openggf.editor.project.EditorProjectDocument;
import com.openggf.editor.share.ShareUserMessages;
import com.openggf.editor.sprite.SpriteStudioWorkspace;
import com.openggf.game.GameDataSource;
import com.openggf.game.GameId;
import com.openggf.game.GameModule;
import com.openggf.game.GameModuleRegistry;
import com.openggf.game.GamePoses;
import com.openggf.game.ZoneKey;
import com.openggf.game.launch.HostedMediaLaunch;
import com.openggf.game.modzone.ModZoneCreations;
import com.openggf.game.modzone.ModZoneRegistrationException;
import com.openggf.game.session.GameplayModeContext;
import com.openggf.game.session.GameplayTeamBootstrap;
import com.openggf.game.session.SessionManager;
import com.openggf.graphics.FadeManager;
import com.openggf.graphics.GraphicsManager;
import com.openggf.i18n.UiMessages;
import com.openggf.level.TeamArtCapacityRejection;
import com.openggf.mods.ModState;
import com.openggf.mods.ModStateSaveResult;
import com.openggf.mods.ModStateStore;
import com.openggf.mods.code.ModRegistrationException;
import com.openggf.mods.run.RunEndReason;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.OptionalInt;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.stream.IntStream;

/**
 * Package-private orchestration helper for launching data-only shared editor levels from the
 * title screen ("Play now") and from the editor ("Play it as a friend would"), keeping launch
 * and error-recovery policy out of {@link Engine}.
 */
final class SharedLevelLauncher {
    private static final Logger LOGGER = Logger.getLogger(SharedLevelLauncher.class.getName());

    private SharedLevelLauncher() { }

    interface TitleHost {
        SonicConfigurationService config();
        /** Applies the Game Setup of the game, as starting it from its card does. */
        void applyLaunchProfile(String gameCode);
        void reloadExternalContent();
        void refreshLaunchConfig();
        void applyDisplayDimensions();
        void retireMasterTitle();
        void initializeGame(String levelMod);
        void showSharedLevelLaunchError(String gameCode, String modId);
    }

    interface EditorHost {
        void finishPendingEdits();
        void rememberEditorView();
        void reloadExternalContent();
        GameModule resolveLaunchModule(GameModule rootModule);
        int audioOutputSampleRate();
        void initializeGameplayRuntime(GameplayModeContext gameplay);
        void clearEditorSaveManager();
        void loadEditorHostedPlaytest(GameplayModeContext gameplay, int zone, int act,
                                      Consumer<RunEndReason> onFinished) throws IOException;
        void stopEditorHostedRun();
        void showEditorProject(EditorProjectDocument document) throws IOException;
        void reportEditorStatus(RunEndReason reason);
        void reportEditorFailure(Exception failure);
    }

    /** Returns true when the required ROM or hosted disc for {@code game} is currently available. */
    static boolean isGameMediaConfigured(GameId game, SonicConfigurationService configService) {
        if (game == null || game == GameId.STANDALONE) return true;
        if (HostedMediaLaunch.hostedGame(game.code()).isPresent()) {
            return GameModuleRegistry.hostedMedia(game).probe(configService).available();
        }
        return RomImageCatalogue.forCurrentWorkingDirectory(configService)
                .isAvailable(game.romGame().identity());
    }

    /** The first zone that the mod {@code modId} brings to {@code module}, or empty when it brings none. */
    static OptionalInt firstZone(GameModule module, String modId) {
        var zones = module.getZoneRegistry();
        return IntStream.range(0, zones.getZoneCount())
                .filter(zone -> zones.zoneKey(zone) instanceof ZoneKey.Mod key && key.ownerModId().equals(modId))
                .findFirst();
    }

    /**
     * Reject an incompatible campaign while we can still return to the hub or editor. Checking
     * only the first act would allow a broken second act to interrupt a run in progress.
     * Nothing is installed here. Each level binds its own immutable library when it loads.
     */
    static void checkGamePoses(GameModule module, GameDataSource media, String modId) {
        var zones = module.getZoneRegistry();
        GamePoses source = null;
        for (int zone = 0; zone < zones.getZoneCount(); zone++) {
            if (!(zones.zoneKey(zone) instanceof ZoneKey.Mod key) || !key.ownerModId().equals(modId)) continue;
            for (var act : zones.getLevelDataForZone(zone)) {
                var contribution = zones.modZoneRuntimeContribution(act.levelIndex());
                if (contribution == null) continue;
                var library = ModZoneCreations.library(contribution.levelData());
                if (!GamePoses.needed(library)) continue;
                if (source == null) source = GamePoses.open(module, media);
                try {
                    source.bind(library);
                } catch (GamePoses.Unavailable missing) {
                    throw new UncheckedIOException(missing);
                }
            }
        }
    }

    /** Resolves a target mod zone key on {@code module}, or empty when absent/unregistered. */
    static OptionalInt resolveTargetZone(GameModule module, ZoneKey startTarget) {
        if (module == null || startTarget == null) return OptionalInt.empty();
        return module.getZoneRegistry().resolveZoneKey(startTarget);
    }

    /**
     * Ensures a failure landing back on the master title screen leaves no open mod audio session
     * and never remains stuck behind a black fade.
     */
    static void ensureTitleVisibleAfterError(GraphicsManager graphicsManager) {
        ModSubsystem.current().returnToTitle();
        if (graphicsManager != null) {
            FadeManager fade = graphicsManager.getFadeManager();
            if (fade != null) {
                fade.startFadeFromBlack(null);
            }
        }
    }

    /**
     * Opens Sprite Studio's own import page with a dropped or chosen PNG / {@code .ogfsprite} file
     * loaded. Requires an open project, matching the existing drop message when none is open.
     */
    static void openSpriteImportInStudio(EditorProjectDocument openProject,
                                         SpriteStudioWorkspace spriteStudio, Path source) {
        if (openProject == null || spriteStudio == null || source == null) {
            throw new ShareUserMessages.UserFacingException(UiMessages.text("share.import.needs_project"));
        }
        if (!spriteStudio.active() || spriteStudio.painting()) {
            spriteStudio.activate();
        }
        if (!spriteStudio.drop(List.of(source))) {
            throw new ShareUserMessages.UserFacingException(UiMessages.text("share.import.needs_project"));
        }
    }

    /** Disables {@code modId} in {@code modstate.json} while preserving every other entry and order. */
    static void disableModInState(Path modsDirectory, String modId) throws IOException {
        Objects.requireNonNull(modsDirectory, "modsDirectory");
        Objects.requireNonNull(modId, "modId");
        ModStateStore stateStore = new ModStateStore(modsDirectory.toAbsolutePath().normalize());
        ModState current = stateStore.load().state();
        List<ModState.Entry> entries = new ArrayList<>(current.entries().size());
        boolean found = false;
        int maxOrder = -1;
        for (ModState.Entry entry : current.entries()) {
            maxOrder = Math.max(maxOrder, entry.order());
            if (entry.id().equals(modId)) {
                entries.add(new ModState.Entry(modId, false, entry.order(), entry.trusted(), entry.trustedJarSha256()));
                found = true;
            } else {
                entries.add(entry);
            }
        }
        if (!found) {
            entries.add(new ModState.Entry(modId, false, maxOrder + 1, false, null));
        }
        ModStateSaveResult saved = stateStore.save(new ModState(ModState.CURRENT_FORMAT_VERSION, entries));
        if (saved instanceof ModStateSaveResult.Failed failed) {
            throw new IOException("Could not switch off " + modId + ": " + failed.message());
        }
    }

    /** Reloads mods, targets {@code game} with its own Game Setup and starts the levels of {@code modId}. */
    static void launchFromTitle(TitleHost host, String modId, GameId game) {
        Objects.requireNonNull(host, "host");
        String gameCode = game == null
                ? host.config().getString(SonicConfiguration.DEFAULT_ROM)
                : game.code();
        host.applyLaunchProfile(gameCode);
        try {
            host.reloadExternalContent();
        } catch (IllegalStateException | IllegalArgumentException | UncheckedIOException
                 | ModZoneRegistrationException | ModRegistrationException failure) {
            LOGGER.log(Level.WARNING, "Failed to reload mods before shared level launch", failure);
            host.showSharedLevelLaunchError(gameCode, modId);
            return;
        }
        host.refreshLaunchConfig();
        host.applyDisplayDimensions();
        host.config().setConfigValue(SonicConfiguration.DEFAULT_ROM, gameCode);
        host.retireMasterTitle();
        host.initializeGame(modId);
    }

    /**
     * Installs/reloads the freshly shared mod JAR through the real mod-loader pipeline, starts its
     * zone in an editor-hosted run, and returns to the open editor project with its unsaved state
     * intact when the run ends or the player leaves. Any typed launch failure restores the editor
     * completely and throws a localized {@link ShareUserMessages.UserFacingIOException}.
     */
    static void playFromEditor(EditorHost host, EditorProjectDocument document,
                               GameModule rootModule, GameDataSource dataSource,
                               String modId, String localKey) throws IOException {
        Objects.requireNonNull(host, "host");
        if (document == null || rootModule == null || dataSource == null) {
            throw new ShareUserMessages.UserFacingIOException(UiMessages.text("share.play_as_friend.failed"));
        }
        host.finishPendingEdits();
        host.rememberEditorView();
        try {
            host.reloadExternalContent();
            GameModule module = host.resolveLaunchModule(rootModule);
            if (module == null) {
                throw new ShareUserMessages.UserFacingIOException(UiMessages.text("share.play_as_friend.failed"));
            }
            int zone = resolveTargetZone(module, ZoneKey.mod(modId, localKey))
                    .orElseThrow(() -> new ShareUserMessages.UserFacingIOException(
                            UiMessages.text("share.play_as_friend.zone_missing")));
            checkGamePoses(module, dataSource, modId);
            ModSubsystem subsystem = ModSubsystem.current();
            if (subsystem.policy().mayUseInSession()) {
                subsystem.beginNormalSession(host.audioOutputSampleRate(), module.getGameCode());
            }
            var gameplay = SessionManager.openGameplaySession(rootModule, module, dataSource, null);
            host.initializeGameplayRuntime(gameplay);
            host.clearEditorSaveManager();
            host.loadEditorHostedPlaytest(gameplay, zone, 0, reason -> {
                ModSubsystem.current().returnToTitle();
                try {
                    host.showEditorProject(document);
                    host.reportEditorStatus(reason);
                } catch (IOException | UncheckedIOException | IllegalStateException | IllegalArgumentException
                         | ModZoneRegistrationException | ModRegistrationException failure) {
                    host.reportEditorFailure(failure);
                }
            });
        } catch (Engine.TeamUnavailable | GameplayTeamBootstrap.UnavailableRequiredCharacter
                 | TeamArtCapacityRejection failure) {
            LOGGER.log(Level.WARNING, "Play as a friend failed because team is unavailable", failure);
            restoreEditorAfterFailure(host, document, failure);
            throw new ShareUserMessages.UserFacingIOException(
                    UiMessages.text("share.play_as_friend.team_unavailable"), failure);
        } catch (ModZoneRegistrationException failure) {
            LOGGER.log(Level.WARNING, "Play as a friend failed during zone registration", failure);
            restoreEditorAfterFailure(host, document, failure);
            throw new ShareUserMessages.UserFacingIOException(
                    UiMessages.text("share.play_as_friend.zone_registration_failed"), failure);
        } catch (ShareUserMessages.UserFacingIOException failure) {
            LOGGER.log(Level.WARNING, "Play as a friend failed: " + failure.getMessage(), failure);
            restoreEditorAfterFailure(host, document, failure);
            throw failure;
        } catch (IOException | UncheckedIOException | IllegalStateException | IllegalArgumentException
                 | ModRegistrationException failure) {
            LOGGER.log(Level.WARNING, "Play as a friend failed", failure);
            restoreEditorAfterFailure(host, document, failure);
            throw new ShareUserMessages.UserFacingIOException(
                    ShareUserMessages.poseMessage(failure, UiMessages.text("share.play_as_friend.failed")), failure);
        }
    }

    private static void restoreEditorAfterFailure(EditorHost host, EditorProjectDocument document, Throwable failure) {
        ModSubsystem.current().returnToTitle();
        host.stopEditorHostedRun();
        try {
            host.showEditorProject(document);
        } catch (IOException restoreFailure) {
            failure.addSuppressed(restoreFailure);
        }
    }
}
