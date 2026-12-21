package com.openggf.game.session;

import com.openggf.architecture.CompositionRoot;
import com.openggf.game.GameModule;
import com.openggf.game.GameDataSource;
import com.openggf.game.StockGameDataSources;
import com.openggf.game.save.SaveSessionContext;
import com.openggf.game.timing.HardwareReadinessAdmissionPolicy;

import java.io.Closeable;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.Objects;

@CompositionRoot
public final class SessionManager {
    // Constructors in a prepared stock entry resolve its own team and module.
    // The binding is lexical and private to the level worker. It never changes
    // the running world's globally published session or its clock.
    private static final ScopedValue<PreparedGameplay> PREPARING = ScopedValue.newInstance();
    private static volatile WorldSession currentWorldSession;
    private static Closeable currentOwnedMedia;
    private static volatile GameplayModeContext currentGameplayMode;
    private static volatile EditorModeContext currentEditorMode;
    private static HardwareReadinessAdmissionPolicy nextGameplayAdmissionPolicy =
            HardwareReadinessAdmissionPolicy.LIVE;
    private static final EditorSessionFactory EDITOR_SESSION_FACTORY = new EditorSessionFactory();

    private SessionManager() {
    }

    public static synchronized GameplayModeContext openGameplaySession(GameModule module) {
        return openGameplaySession(
                module, null, consumeNextGameplayAdmissionPolicy());
    }

    public static synchronized GameplayModeContext openGameplaySession(
            GameModule module,
            HardwareReadinessAdmissionPolicy admissionPolicy) {
        return openGameplaySession(module, null, admissionPolicy);
    }

    public static synchronized GameplayModeContext openGameplaySession(GameModule module,
                                                                       SaveSessionContext saveSessionContext) {
        return openGameplaySession(module, module, saveSessionContext);
    }

    public static synchronized GameplayModeContext openGameplaySession(
            GameModule module,
            SaveSessionContext saveSessionContext,
            HardwareReadinessAdmissionPolicy admissionPolicy) {
        return openGameplaySession(module, module, saveSessionContext, admissionPolicy);
    }

    public static synchronized GameplayModeContext openGameplaySession(GameModule rootModule,
            GameModule resolvedModule, SaveSessionContext saveSessionContext) {
        return openGameplaySession(rootModule, resolvedModule, saveSessionContext,
                consumeNextGameplayAdmissionPolicy());
    }

    public static synchronized GameplayModeContext openGameplaySession(GameModule rootModule,
            GameModule resolvedModule, SaveSessionContext saveSessionContext,
            HardwareReadinessAdmissionPolicy admissionPolicy) {
        Objects.requireNonNull(rootModule, "rootModule");
        Objects.requireNonNull(resolvedModule, "resolvedModule");
        Objects.requireNonNull(admissionPolicy, "admissionPolicy");
        saveSessionContext = admitSaveContext(resolvedModule, saveSessionContext);
        try {
            if (EngineServices.current().roms().isRomAvailable()) {
                return openAdmittedGameplaySession(rootModule, resolvedModule,
                        StockGameDataSources.pinned(
                                EngineServices.current().roms().getRom(), rootModule),
                        saveSessionContext, admissionPolicy, null);
            }
        } catch (java.io.IOException sourceFailure) {
            throw new IllegalStateException("Failed to pin active ROM data source", sourceFailure);
        }
        return openAdmittedGameplaySession(rootModule, resolvedModule, null, saveSessionContext, admissionPolicy, null);
    }

    public static synchronized GameplayModeContext openGameplaySession(GameModule rootModule,
            GameModule resolvedModule, GameDataSource dataSource,
            SaveSessionContext saveSessionContext) {
        return openGameplaySession(rootModule, resolvedModule, dataSource, saveSessionContext,
                consumeNextGameplayAdmissionPolicy());
    }

    public static synchronized GameplayModeContext openGameplaySession(GameModule rootModule,
            GameModule resolvedModule, GameDataSource dataSource,
            SaveSessionContext saveSessionContext,
            HardwareReadinessAdmissionPolicy admissionPolicy) {
        return openGameplaySession(rootModule, resolvedModule, dataSource, saveSessionContext, admissionPolicy, null);
    }

    public static synchronized GameplayModeContext openScopedGameplaySession(GameModule rootModule,
            GameModule resolvedModule, GameDataSource dataSource,
            SaveSessionContext saveSessionContext, Path saveRoot) {
        return openGameplaySession(rootModule, resolvedModule, dataSource, saveSessionContext,
                consumeNextGameplayAdmissionPolicy(), saveRoot);
    }

    static synchronized GameplayModeContext openGameplaySession(GameModule rootModule,
            GameModule resolvedModule, GameDataSource dataSource,
            SaveSessionContext saveSessionContext, HardwareReadinessAdmissionPolicy admissionPolicy, Path saveRoot) {
        Objects.requireNonNull(rootModule, "rootModule");
        Objects.requireNonNull(resolvedModule, "resolvedModule");
        Objects.requireNonNull(dataSource, "dataSource");
        Objects.requireNonNull(admissionPolicy, "admissionPolicy");
        return openAdmittedGameplaySession(rootModule, resolvedModule, dataSource,
                admitSaveContext(resolvedModule, saveSessionContext), admissionPolicy, saveRoot);
    }

    private static GameplayModeContext openAdmittedGameplaySession(GameModule rootModule,
            GameModule resolvedModule, GameDataSource dataSource,
            SaveSessionContext saveSessionContext, HardwareReadinessAdmissionPolicy admissionPolicy, Path saveRoot) {
        nextGameplayAdmissionPolicy = HardwareReadinessAdmissionPolicy.LIVE;
        destroyCurrentMode();
        retireCurrentWorld();
        currentWorldSession = dataSource == null
                ? new WorldSession(rootModule, resolvedModule, saveSessionContext)
                : new WorldSession(rootModule, resolvedModule, dataSource, saveSessionContext, saveRoot);
        currentGameplayMode = new GameplayModeContext(currentWorldSession, admissionPolicy);
        return currentGameplayMode;
    }

    /**
     * Unpublished stock world, team and coordinators. Global bindings, media
     * leases and gameplay callbacks stay with the live world until publication.
     */
    public static final class PreparedGameplay implements AutoCloseable {
        private GameplayModeContext ready;
        private final com.openggf.data.RomManager roms;

        public PreparedGameplay(GameModule root, GameModule module, GameDataSource source, SaveSessionContext save,
                                com.openggf.game.timing.LoadTimeSimulationMode timing) {
            save = admitSaveContext(module, save);
            roms = EngineServices.current().roms().forPreparedLoad(source.rom().orElseThrow());
            ready = new GameplayModeContext(new WorldSession(root, module, source, save, timing));
        }

        @FunctionalInterface
        public interface Assembly<T> {
            T assemble(GameplayModeContext mode) throws Exception;
        }

        /** Resolve constructors against the private roster. Failure discards this world only. */
        public <T> T assemble(GameplayRunPolicy policy, Assembly<T> assembly) throws Exception {
            try {
                return ScopedValue.where(PREPARING, this).call(() -> {
                    var services = EngineServices.current();
                    var world = ready.getWorldSession();
                    var save = world.getSaveSessionContext();
                    ready.beginGameplayRun(policy, save.startZone(), save.startAct());
                    GameplaySessionFactory.attachManagers(ready, services);
                    var team = GameplayTeamBootstrap.registerActiveTeam(world.getGameModule(),
                            ready.getSpriteManager(), services.configuration());
                    ready.getCamera().setFocusedSprite(team.mainSprite());
                    return assembly.assemble(ready);
                });
            } catch (Exception | Error failure) {
                close();
                throw failure;
            }
        }

        /** Render-thread preparation still resolves against the unpublished team and world. */
        public void preparePresentation(java.util.function.Consumer<GameplayModeContext> prepare) {
            if (ready == null) throw new IllegalStateException("Retired gameplay reservation");
            ScopedValue.where(PREPARING, this).run(() -> prepare.accept(ready));
        }

        /** Only the host that still owns the outgoing level may consume this reservation. */
        public GameplayModeContext install(WorldSession outgoing) {
            synchronized (SessionManager.class) {
                if (ready == null || outgoing == null || outgoing != currentWorldSession || currentGameplayMode == null) {
                    throw new IllegalStateException("Stale gameplay reservation");
                }
                var next = ready;
                roms.close(); // Drop the scoped view. The engine retains its cartridge reader.
                ready = null;
                destroyCurrentMode();
                retireCurrentWorld();
                currentWorldSession = next.getWorldSession();
                currentGameplayMode = next;
                next.bindObjectClock();
                return next;
            }
        }

        @Override public void close() {
            // Never destroy an unbound mode. Manager teardown unwires live frame owners.
            synchronized (SessionManager.class) {
                if (ready != null) {
                    roms.close();
                    WorldSessionPolicyAccess.retire(ready.getWorldSession());
                    ready = null;
                }
            }
        }
    }

    /** Transfers an opened source to the world on success. The caller closes it if opening fails. */
    public static synchronized <T extends GameDataSource & Closeable> GameplayModeContext openOwnedGameplaySession(
            GameModule rootModule, GameModule resolvedModule, T source) {
        var gameplay = openGameplaySession(rootModule, resolvedModule, source, null);
        currentOwnedMedia = source;
        return gameplay;
    }

    public static synchronized void armNextGameplayAdmissionPolicy(
            HardwareReadinessAdmissionPolicy admissionPolicy) {
        nextGameplayAdmissionPolicy =
                Objects.requireNonNull(admissionPolicy, "admissionPolicy");
    }

    /** Validate launch isolation while the existing world is still intact. */
    private static SaveSessionContext admitSaveContext(GameModule module, SaveSessionContext supplied) {
        if (!module.requiresNoSaveSession()) return supplied;
        if (supplied != null) {
            if (supplied.activeSlot().isPresent()) {
                throw new IllegalArgumentException("This gameplay module requires a no-save session");
            }
            return supplied;
        }
        var config = EngineServices.current().configuration();
        String main = config.getString(com.openggf.configuration.SonicConfiguration.MAIN_CHARACTER_CODE);
        if (main == null || main.isBlank()) main = "sonic";
        // Read the new launch's preferences directly: ActiveGameplayTeamResolver still
        // describes the previous world until this admission succeeds.
        var sidekicks = ActiveGameplayTeamResolver.parseConfiguredSidekicks(
                config.getString(com.openggf.configuration.SonicConfiguration.SIDEKICK_CHARACTER_CODE));
        return SaveSessionContext.noSave(module.getGameCode(),
                new com.openggf.game.save.SelectedTeam(main, sidekicks), 0, 0);
    }

    public static synchronized void clearNextGameplayAdmissionPolicy() {
        nextGameplayAdmissionPolicy = HardwareReadinessAdmissionPolicy.LIVE;
    }

    public static synchronized GameplayModeContext reopenGameplaySession(
            HardwareReadinessAdmissionPolicy admissionPolicy) {
        Objects.requireNonNull(admissionPolicy, "admissionPolicy");
        if (currentWorldSession == null) {
            throw new IllegalStateException(
                    "Cannot reopen gameplay without an active world session");
        }
        destroyCurrentMode();
        currentGameplayMode =
                new GameplayModeContext(currentWorldSession, admissionPolicy);
        return currentGameplayMode;
    }

    public static synchronized EditorModeContext enterEditorMode(EditorCursorState cursor) {
        return enterEditorMode(cursor, null);
    }

    public static synchronized EditorModeContext enterEditorMode(EditorCursorState cursor,
                                                                 EditorPlaytestStash playtestStash) {
        Objects.requireNonNull(cursor, "cursor");
        if (currentWorldSession == null) {
            throw new IllegalStateException("Cannot enter editor mode without an active world session.");
        }
        destroyCurrentMode();
        currentEditorMode = EDITOR_SESSION_FACTORY.create(
                currentWorldSession, EngineServices.current(), cursor, playtestStash);
        return currentEditorMode;
    }

    public static synchronized GameplayModeContext exitEditorMode() {
        return resumeGameplayFromEditor();
    }

    public static synchronized GameplayModeContext resumeGameplayFromEditor() {
        if (currentEditorMode == null) {
            throw new IllegalStateException("Cannot exit editor mode without an active editor mode.");
        }
        EditorCursorState cursor = currentEditorMode.getCursor();
        EditorPlaytestStash playtestStash = currentEditorMode.getPlaytestStash();
        WorldSession worldSession = currentEditorMode.getWorldSession();
        destroyCurrentMode();
        currentGameplayMode = new GameplayModeContext(worldSession, cursor.x(), cursor.y(), playtestStash);
        return currentGameplayMode;
    }

    public static synchronized GameplayModeContext restartGameplayFromBeginning() {
        if (currentEditorMode == null) {
            throw new IllegalStateException("Cannot restart gameplay without an active editor mode.");
        }
        WorldSession worldSession = currentEditorMode.getWorldSession();
        destroyCurrentMode();
        currentGameplayMode = new GameplayModeContext(worldSession);
        return currentGameplayMode;
    }

    public static synchronized void clear() {
        Throwable failure = null;
        try {
            destroyCurrentMode();
        } catch (RuntimeException | Error teardownFailure) {
            failure = teardownFailure;
        }
        retireCurrentWorld(failure);
    }

    public static synchronized void closeGameplaySession() {
        clear();
    }

    public static synchronized GameModule requireCurrentGameModule() {
        if (getCurrentWorldSession() == null) {
            throw new IllegalStateException("No active WorldSession");
        }
        return getCurrentWorldSession().getGameModule();
    }

    private static void destroyCurrentMode() {
        boolean hadRuntimeMode = currentGameplayMode != null || currentEditorMode != null;
        Throwable failure = null;
        try {
            if (currentGameplayMode != null) {
                currentGameplayMode.destroy();
            }
        } catch (RuntimeException | Error teardownFailure) {
            failure = teardownFailure;
        } finally {
            currentGameplayMode = null;
        }
        try {
            if (currentEditorMode != null) {
                currentEditorMode.destroy();
            }
        } catch (RuntimeException | Error teardownFailure) {
            failure = retainTeardownFailure(failure, teardownFailure);
        } finally {
            currentEditorMode = null;
        }
        try {
            if (hadRuntimeMode) {
                EngineServices.current().graphics().clearRuntimeManagedReferences();
            }
        } catch (RuntimeException | Error teardownFailure) {
            failure = retainTeardownFailure(failure, teardownFailure);
        }
        if (failure != null) {
            retireCurrentWorld(failure);
        }
    }

    private static void retireCurrentWorld() {
        retireCurrentWorld(null);
    }

    private static void retireCurrentWorld(Throwable failure) {
        WorldSession retiring = currentWorldSession;
        currentWorldSession = null;
        Closeable media = currentOwnedMedia;
        currentOwnedMedia = null;
        clearNextGameplayAdmissionPolicy();
        try {
            WorldSessionPolicyAccess.retire(retiring);
        } catch (RuntimeException | Error retirementFailure) {
            failure = retainTeardownFailure(failure, retirementFailure);
        }
        try (media) {
            throwIfFailed(failure);
        } catch (IOException mediaFailure) {
            throw new UncheckedIOException(mediaFailure);
        }
    }

    private static void throwIfFailed(Throwable failure) {
        if (failure instanceof RuntimeException runtimeFailure) {
            throw runtimeFailure;
        }
        if (failure instanceof Error error) {
            throw error;
        }
    }

    private static Throwable retainTeardownFailure(Throwable first, Throwable next) {
        if (first == null) {
            return next;
        }
        if (first != next) {
            first.addSuppressed(next);
        }
        return first;
    }

    static boolean preparing(GameplayModeContext context) {
        return PREPARING.isBound() && PREPARING.get().ready == context;
    }

    public static com.openggf.data.RomManager currentRoms() {
        return PREPARING.isBound() ? PREPARING.get().roms : EngineServices.current().roms();
    }

    public static WorldSession getCurrentWorldSession() {
        return PREPARING.isBound() ? PREPARING.get().ready.getWorldSession() : currentWorldSession;
    }

    public static GameplayModeContext getCurrentGameplayMode() {
        return PREPARING.isBound() ? PREPARING.get().ready : currentGameplayMode;
    }

    public static EditorModeContext getCurrentEditorMode() {
        return currentEditorMode;
    }

    private static HardwareReadinessAdmissionPolicy
    consumeNextGameplayAdmissionPolicy() {
        HardwareReadinessAdmissionPolicy policy =
                nextGameplayAdmissionPolicy;
        nextGameplayAdmissionPolicy = HardwareReadinessAdmissionPolicy.LIVE;
        return policy;
    }

}
