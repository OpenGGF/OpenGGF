package com.openggf.stageplay;

import com.openggf.control.LogicalInputSnapshot;
import com.openggf.game.GameServiceBundle;
import com.openggf.game.GameServices;
import com.openggf.game.ModApi;
import com.openggf.game.mode.*;
import com.openggf.game.rewind.RewindSnapshottable;
import com.openggf.level.resources.LoadOp;
import com.openggf.level.resources.ResourceLoader;
import com.openggf.level.resources.AuthoredLevelResources;
import com.openggf.mods.code.ModContext;
import com.openggf.mods.scene.host.SceneRomLibrary;
import com.openggf.mods.scene.host.SceneSurface;
import com.openggf.stageplay.runtime.*;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.*;

/**
 * Reusable staged cutscene controller. Native world clocks are held while its independent
 * performance runs. The default cast is detached; the optional binding explicitly borrows
 * the main player and camera. The engine can suspend one non-exclusive gameplay controller during playback.
 */
@ModApi
public final class StageplayPlayback implements GameplayFrameController, RewindSnapshottable<StageplayPlayback.State>, StageplayControl {
    private final StageplayDocument document;
    private final StageplayNativeBinding binding;
    private final StageplayNativeBinding.FinishMode finishMode;
    private final HostFactory hostFactory;
    private Host host;
    private StageplayResources.Opening opening;
    private Status status = Status.IDLE;
    private int frame = -1;
    private boolean skip, cancel;
    private long visit = -1;
    private RuntimeException deferredFailure;
    private boolean closed;

    public StageplayPlayback(StageplayDocument document) {
        this(document, "", StageplayNativeBinding.FinishMode.RESTORE_ENTRY);
    }
    public StageplayPlayback(StageplayDocument document, String boundActor,
                             StageplayNativeBinding.FinishMode finishMode) {
        this(document, boundActor, finishMode, Map.of(), Map.of(), StageplayStaging.EMPTY);
        if (StageplayStore.leftStagingBehind(document))
            LOGGER.warning("Stageplay scene '" + document.name() + "' has picture props or holds, which a "
                    + "StageplayDocument alone does not carry; they will not appear. Register the scene by its "
                    + "asset path (StageplayPlayback.register or StageplayCutscene.load) to play them.");
    }
    private StageplayPlayback(StageplayDocument document, String boundActor,
                              StageplayNativeBinding.FinishMode finishMode, Map<String, byte[]> assets,
                              Map<StageplayDocument.SetSource, com.openggf.level.Level> sets, StageplayStaging staging) {
        this(document, boundActor, finishMode, () -> new LiveHost(new StageplayScene(document, staging), assets, sets));
    }
    private static final java.util.logging.Logger LOGGER =
            java.util.logging.Logger.getLogger(StageplayPlayback.class.getName());
    StageplayPlayback(StageplayDocument document, String boundActor, StageplayNativeBinding.FinishMode finishMode,
                      HostFactory hostFactory) {
        this.document = Objects.requireNonNull(document); this.finishMode = Objects.requireNonNull(finishMode);
        this.hostFactory = Objects.requireNonNull(hostFactory);
        Objects.requireNonNull(boundActor);
        binding = boundActor.isEmpty() ? null : new StageplayNativeBinding(boundActor);
        validateNativeDocument(document, boundActor);
    }

    private static void validateNativeDocument(StageplayDocument document, String boundActor) {
        Objects.requireNonNull(boundActor, "boundActor");
        if (boundActor.isEmpty()) return;
        // The isolated world supplies value poses only. The held interactive player is
        // still borrowed exclusively through CourseControl's visit-bound lease, so
        // object clearing never changes the native handover contract.
        var actor = document.actors().stream().filter(value -> value.id().equals(boundActor)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Bound actor is missing"));
        if (!document.set().levelProject().isEmpty()
                || document.sceneChanges().stream().anyMatch(change -> !change.set().equals(document.set())))
            throw new IllegalArgumentException("Native player binding must stay in its native set; authored or different sets require detached actors");
        if (!actor.gameId().equals(document.set().gameId()) || actor.keys().stream().anyMatch(key -> key.scale() != 1))
            throw new IllegalArgumentException("Native player binding requires the set's matching game and unit actor scale");
        for (var key : actor.keys()) { requireNativeCoordinate(key.x()); requireNativeCoordinate(key.y()); }
        for (var key : document.camera()) { requireNativeCoordinate(key.x()); requireNativeCoordinate(key.y()); }
    }

    private static void requireNativeCoordinate(double value) {
        if (value < Short.MIN_VALUE || value > 0xffff)
            throw new IllegalArgumentException("Bound actor/camera coordinate is outside native 16-bit space");
    }

    private void validateNativeCourse(CourseControl course) {
        if (binding == null) return;
        var services = course.objectServices();
        var source = document.set();
        var actor = document.actors().stream().filter(value -> value.id().equals(binding.capture().actorId())).findFirst().orElseThrow();
        if (services.levelManager().getCurrentZone() != source.zone()
                || services.levelManager().getCurrentAct() != source.act()
                || !source.gameId().equals(services.gameModule().getGameCode())
                || !actor.character().equals(course.playerState().character()))
            throw new IllegalArgumentException("Native player binding requires the current native game, zone, act and character");
    }

    /** Loads the immutable document and owned media assets during the registration transaction. */
    public static void register(ModContext context, String localKey, String sceneAsset) throws IOException {
        register(context, localKey, sceneAsset, "", StageplayNativeBinding.FinishMode.RESTORE_ENTRY);
    }
    public static void register(ModContext context, String localKey, String sceneAsset, String boundActor,
                                StageplayNativeBinding.FinishMode finishMode) throws IOException {
        register(context, localKey, sceneAsset, boundActor, finishMode, false);
    }
    /** Loads the same document and begins at the first ready gameplay frame of each session. */
    public static void registerOnEntry(ModContext context, String localKey, String sceneAsset) throws IOException {
        register(context, localKey, sceneAsset, "", StageplayNativeBinding.FinishMode.RESTORE_ENTRY, true);
    }
    public static void registerOnEntry(ModContext context, String localKey, String sceneAsset, String boundActor,
                                       StageplayNativeBinding.FinishMode finishMode) throws IOException {
        register(context, localKey, sceneAsset, boundActor, finishMode, true);
    }
    /** Owner-loaded document plus every asset/terrain byte it needs; nothing is reopened after registration. */
    record Prepared(StageplayDocument document, Map<String, byte[]> assets,
                    Map<StageplayDocument.SetSource, com.openggf.level.Level> sets, StageplayStaging staging) {
        Prepared(StageplayDocument document, Map<String, byte[]> assets,
                 Map<StageplayDocument.SetSource, com.openggf.level.Level> sets) {
            this(document, assets, sets, StageplayStaging.EMPTY);
        }
        StageplayScene scene() { return new StageplayScene(document, staging); }
    }

    /** Reads and validates a scene through the owner's bounded asset root during its registration transaction. */
    static Prepared prepare(ModContext context, String sceneAsset, String boundActor) throws IOException {
        var root = context.modAssets();
        var loader = ResourceLoader.forModAssetsOnly();
        var scene = StageplayStore.decodeScene(loader.loadSingle(LoadOp.modAssetBase(root, sceneAsset)));
        var document = scene.document();
        validateNativeDocument(document, boundActor);
        String prefix = sceneAsset.contains("/") ? sceneAsset.substring(0, sceneAsset.lastIndexOf('/') + 1) : "";
        var sources = new LinkedHashSet<StageplayDocument.SetSource>();
        sources.add(document.set());
        document.sceneChanges().forEach(change -> sources.add(change.set()));
        var projects = new HashMap<String, com.openggf.level.resources.AuthoredLevelDecoder.Decoded>();
        var projectBytes = new HashMap<String, byte[]>();
        var sets = new HashMap<StageplayDocument.SetSource, com.openggf.level.Level>();
        long bytes = 0;
        for (var source : sources) if (!source.levelProject().isEmpty()) {
            var project = projects.get(source.levelProject());
            if (project == null) {
                byte[] encoded = loader.loadSingle(LoadOp.modAssetBase(root, prefix + source.levelProject()));
                bytes += encoded.length;
                if (bytes > 64L * 1024 * 1024) throw new IOException("Stageplay assets exceed the 64 MiB registration budget");
                project = AuthoredLevelResources.decode("ogfproject", encoded);
                projects.put(source.levelProject(), project);
                projectBytes.put(source.levelProject(), encoded);
            }
            if (!project.gameId().equals(source.gameId()))
                throw new IOException("Authored level and scene set use different games: " + source.levelProject());
            sets.put(source, project.level());
        }
        final var preparedSets = Map.copyOf(sets);
        var assets = new HashMap<String, byte[]>();
        var paths = new LinkedHashSet<String>();
        for (var cue : document.audio()) if (cue.kind() == StageplayDocument.AudioKind.VOICE) paths.add(cue.asset());
        paths.addAll(StageplayAssets.imagePaths(document));
        if (paths.size() > StageplayAssets.MAX_ASSETS) throw new IOException("Stageplay assets exceed registration count budget");
        for (String path : paths) {
            byte[] encoded = projectBytes.get(path);
            if (encoded == null) {
                encoded = loader.loadSingle(LoadOp.modAssetBase(root, prefix + path));
                bytes += encoded.length;
            }
            if (encoded.length > StageplayAssets.MAX_ENCODED_BYTES || bytes > StageplayAssets.MAX_TOTAL_BYTES)
                throw new IOException("Stageplay assets exceed registration byte budget");
            assets.put(path, encoded);
        }
        // Prop pictures load and decode in the same transaction (size, frames, the 15-colour line); a
        // failure names the prop, because a creator's scene can carry several pictures.
        for (var prop : scene.staging().props()) {
            String path = prop.picture();
            byte[] encoded = assets.get(path);
            try {
                if (encoded == null) {
                    if (assets.size() >= StageplayAssets.MAX_ASSETS)
                        throw new IOException("Stageplay assets exceed registration count budget");
                    encoded = loader.loadSingle(LoadOp.modAssetBase(root, prefix + path));
                    bytes += encoded.length;
                    if (encoded.length > StageplayAssets.MAX_ENCODED_BYTES || bytes > StageplayAssets.MAX_TOTAL_BYTES)
                        throw new IOException("Stageplay assets exceed registration byte budget");
                    assets.put(path, encoded);
                }
                com.openggf.stageplay.runtime.StageplayPropArt.decode(prop, encoded);
            } catch (IOException failure) {
                throw new IOException("Stageplay prop '" + prop.id() + "' picture " + path + ": " + failure.getMessage(), failure);
            }
        }
        // The isolated native worker decodes the same transaction-loaded authored
        // terrain bytes. It must never reopen mod paths against a process cwd.
        assets.putAll(projectBytes);
        var prepared = Map.copyOf(assets);
        // Validate decoration dimensions, slicing and layout before publishing any service.
        // This pass needs neither the native world nor a loaded ROM.
        try (var presentation = new StageplayResources(game -> null, List.of())) {
            presentation.setAssetReader(path -> preparedAsset(prepared, path));
            presentation.prepareDialogue(document);
        } catch (UncheckedIOException failure) { throw failure.getCause(); }
        return new Prepared(document, prepared, preparedSets, scene.staging());
    }

    private static void register(ModContext context, String localKey, String sceneAsset, String boundActor,
                                 StageplayNativeBinding.FinishMode finishMode, boolean onEntry) throws IOException {
        var loaded = prepare(context, sceneAsset, boundActor);
        var document = loaded.document(); var prepared = loaded.assets(); var preparedSets = loaded.sets();
        var staging = loaded.staging();
        context.registerServiceBundle(localKey, () -> {
            var player = new StageplayPlayback(document, boundActor, finishMode, prepared, preparedSets, staging);
            // Bound actors need the actual course and character before admission.
            if (onEntry) player.playOnEntry(player.binding == null
                    ? new StageplayResources.Opening(loaded.scene(), path -> preparedAsset(prepared, path)) : null);
            return GameServiceBundle.builder().frameController("playback", player).service(StageplayControl.class, player).build();
        });
    }

    void playOnEntry(StageplayResources.Opening opening) {
        play();
        this.opening = opening;
    }

    private static byte[] preparedAsset(Map<String, byte[]> assets, String path) throws IOException {
        byte[] bytes = assets.get(path);
        if (bytes == null) throw new IOException("Asset was not loaded in the mod registration transaction: " + path);
        return bytes;
    }

    @Override public void play() {
        requireOpen();
        if (status == Status.REQUESTED || status == Status.PLAYING) return;
        status = Status.REQUESTED; frame = -1; skip = false; cancel = false;
    }
    private void discardOpening() {
        if (opening != null) opening.close();
        opening = null;
    }
    @Override public void skip() { requireOpen(); discardOpening(); if (active()) skip = true; }
    @Override public void cancel() { requireOpen(); discardOpening(); if (active()) cancel = true; }
    @Override public Status status() { return status; }
    @Override public int frame() { return frame; }
    private boolean active() { return status == Status.REQUESTED || status == Status.PLAYING; }
    private void requireOpen() { if (closed) throw new IllegalStateException("Stageplay playback is closed"); }

    @Override public boolean requiresExclusiveControl() { return true; }
    @Override public boolean beforeTick(CourseControl course, LogicalInputSnapshot input) {
        return beforeFrame(course, input) != GameplayFrameDisposition.HOLD;
    }
    @Override public GameplayFrameDisposition beforeFrame(CourseControl course, LogicalInputSnapshot input) {
        requireOpen();
        try {
            long currentVisit = course.objectServices().levelManager().getCompletedProductionLoadGeneration();
            if (visit >= 0 && visit != currentVisit) {
                discardOpening();
                if (binding != null) binding.abandon();
                if (host != null) { host.abandon(); host = null; }
                status = active() ? Status.CANCELLED : status; frame = -1; skip = false; cancel = false;
            }
            boolean continuingVisit = visit == currentVisit;
            visit = currentVisit;
            if (deferredFailure != null) { var failure = deferredFailure; deferredFailure = null; throw failure; }
            if (!active()) return GameplayFrameDisposition.ADVANCE_NATIVE_INPUT;
            if (cancel) { finish(course, Status.CANCELLED); return GameplayFrameDisposition.HOLD; }
            if (status == Status.REQUESTED) {
                if (!course.presentationReady()) {
                    // Leave the first native frame alone. Starting the child during loading
                    // competed with the first draw, especially on two logical processors.
                    if (opening != null && continuingVisit && currentVisit == 1) opening.start();
                    return GameplayFrameDisposition.ADVANCE_NATIVE_INPUT;
                }
                validateNativeCourse(course);
                if (host == null) host = hostFactory.create();
                host.prepare(); host.seek(-1);
                if (opening != null && host instanceof LiveHost live) live.resources.adoptOpening(opening);
                discardOpening();
                if (binding != null) binding.captureEntry(course);
                status = Status.PLAYING; frame = -1;
            }
            if (skip) {
                frame = document.durationFrames() - 1;
                // Only a borrowed player needs the final pose. A detached skip shows no picture.
                if (binding != null) applyBinding(course, host.resolveFrame(StageplayTimeline.sample(document, frame)));
                finish(course, Status.SKIPPED); return GameplayFrameDisposition.HOLD;
            }
            if (frame + 1 == document.durationFrames()) {
                finish(course, Status.COMPLETED); return GameplayFrameDisposition.HOLD;
            }
            frame++;
            applyBinding(course, host.resolveFrame(StageplayTimeline.sample(document, frame)));
            host.playFrame(frame);
            return GameplayFrameDisposition.HOLD;
        } catch (RuntimeException failure) {
            try { finish(course, Status.CANCELLED); } catch (RuntimeException cleanup) { failure.addSuppressed(cleanup); }
            throw failure;
        }
    }

    private void applyBinding(CourseControl course, StageplayTimeline.Frame sampled) {
        if (binding == null) return;
        String actorId = binding.capture().actorId();
        var actor = sampled.actors().stream().filter(value -> value.actorId().equals(actorId)).findFirst().orElseThrow();
        binding.apply(course, actor, sampled.baseCamera(), host.mappingFrame(actor));
    }
    private void finish(CourseControl course, Status result) {
        discardOpening();
        if (binding != null && binding.capture().entry() != null) {
            if (binding.current(course)) {
                if (result == Status.CANCELLED) binding.cancel(course); else binding.finish(course, finishMode);
            } else binding.abandon();
        }
        status = result; skip = false; cancel = false;
        if (host != null) host.stop();
    }
    @Override public void afterTick(CourseControl course, boolean advanced) { }
    @Override public boolean drawScene() {
        if (status != Status.PLAYING || frame < 0 || host == null) return false;
        try { host.draw(frame); }
        catch (RuntimeException failure) { deferredFailure = failure; }
        return true;
    }
    @Override public String key() { return "stageplay"; }
    @ModApi public record State(Status status, int frame, boolean skip, boolean cancel, long visit,
                               StageplayNativeBinding.State binding, com.openggf.audio.rewind.AudioLogicalSnapshot entryAudio) { }
    @Override public State capture() { return new State(status, frame, skip, cancel, visit, binding == null ? null : binding.capture(), host == null ? null : host.captureEntryAudio()); }
    @Override public void restore(State state) {
        Objects.requireNonNull(state);
        if (state.frame() < -1 || state.frame() >= document.durationFrames() || state.status() == null
                || (binding == null) != (state.binding() == null)) throw new IllegalArgumentException("Invalid Stageplay rewind state");
        discardOpening();
        status = state.status(); frame = state.frame(); skip = state.skip(); cancel = state.cancel(); visit = state.visit();
        deferredFailure = null;
        if (binding != null) binding.restore(state.binding());
        if (host != null) {
            // Terminal snapshots keep their last frame number, but have no picture to resolve.
            host.seek(status == Status.PLAYING ? frame : -1);
            host.restoreEntryAudio(state.entryAudio());
        }
    }
    @Override public void resetForMissingSnapshot() {
        discardOpening();
        status = Status.IDLE; frame = -1; skip = false; cancel = false; visit = -1; deferredFailure = null;
        if (binding != null) binding.abandon();
        if (host != null) { host.seek(-1); host.restoreEntryAudio(null); }
    }
    @Override public void close() {
        if (closed) return;
        closed = true;
        discardOpening();
        if (binding != null) binding.abandon();
        if (host != null) { var owned = host; host = null; owned.close(); }
    }

    interface HostFactory { Host create(); }
    interface Host {
        void prepare(); void seek(int frame); void playFrame(int frame); void draw(int frame); void stop(); void abandon();
        int mappingFrame(StageplayTimeline.ActorPose actor);
        default StageplayTimeline.Frame resolveFrame(StageplayTimeline.Frame authored) {
            if (!authored.puppets().isEmpty()) throw new IllegalStateException("Host has no physics puppet simulation");
            return authored;
        }
        default boolean current() { return true; }
        default void close() { try { if (current()) stop(); } finally { abandon(); } }
        default com.openggf.audio.rewind.AudioLogicalSnapshot captureEntryAudio() { return null; }
        default void restoreEntryAudio(com.openggf.audio.rewind.AudioLogicalSnapshot entry) { }
    }
    /** A detached cutscene driven by a mod scene host: the scene's own ROM library and audio, no level visit. */
    static StageplayCutsceneRun.Stage sceneStage(Prepared prepared, SceneRomLibrary library,
                                                 com.openggf.audio.AudioManager audioManager) {
        var document = prepared.document();
        var host = new LiveHost(prepared.scene(), prepared.assets(), prepared.sets(), library, false, audioManager, () -> true);
        return new StageplayCutsceneRun.Stage() {
            @Override public void prepare() { host.prepare(); host.seek(-1); }
            @Override public void frame(int frame) {
                host.resolveFrame(StageplayTimeline.sample(document, frame));
                host.playFrame(frame);
            }
            @Override public void draw(int frame, float[] projection, int[] viewport) { host.draw(frame, projection, viewport); }
            @Override public void stop() { host.stop(); }
            @Override public void close() { host.close(); }
        };
    }

    static final class LiveHost implements Host {
        private final StageplayDocument document;
        private final StageplayScene scene;
        private final java.util.function.BooleanSupplier current;
        private final SceneRomLibrary library;
        private final boolean ownsLibrary;
        private final StageplayResources resources;
        private final StageplayRenderer renderer;
        private final StageplayAudio audio;
        private StageplayTimeline.Frame resolved;
        private final SceneSurface surface = new SceneSurface();
        private LiveHost(StageplayScene scene, Map<String, byte[]> assets,
                         Map<StageplayDocument.SetSource, com.openggf.level.Level> sets) {
            this(scene, assets, sets,
                    new SceneRomLibrary(GameServices.module(), com.openggf.game.session.SessionManager.getCurrentWorldSession().getDataSource(), GameServices.rom()),
                    true, GameServices.audio(), levelVisit());
        }
        LiveHost(StageplayScene scene, Map<String, byte[]> assets,
                 Map<StageplayDocument.SetSource, com.openggf.level.Level> sets, SceneRomLibrary library,
                 boolean ownsLibrary, com.openggf.audio.AudioManager audioManager,
                 java.util.function.BooleanSupplier current) {
            this.scene = scene;
            this.document = scene.document();
            this.current = current;
            this.library = library;
            this.ownsLibrary = ownsLibrary;
            resources = new StageplayResources(library, false);
            resources.setAssetReader(path -> preparedAsset(assets, path));
            sets.forEach((source, level) -> resources.registerSet(source, level));
            renderer = new StageplayRenderer(resources);
            audio = new StageplayAudio(audioManager, library, path -> preparedAsset(assets, path));
        }
        /** The gameplay visit this level-bound host was created in. */
        private static java.util.function.BooleanSupplier levelVisit() {
            var world = GameServices.worldSession();
            var gameplay = com.openggf.game.session.SessionManager.getCurrentGameplayMode();
            long visit = GameServices.level().getCompletedProductionLoadGeneration();
            return () -> world == com.openggf.game.session.SessionManager.getCurrentWorldSession()
                    && gameplay == com.openggf.game.session.SessionManager.getCurrentGameplayMode()
                    && GameServices.levelOrNull() != null
                    && visit == GameServices.levelOrNull().getCompletedProductionLoadGeneration();
        }
        public boolean current() { return current.getAsBoolean(); }
        public void prepare() { resources.validate(document); try { audio.prepare(document); } catch (IOException failure) { throw new UncheckedIOException(failure); } }
        public void seek(int frame) {
            audio.seek(frame);
            if (frame < 0) clearPicture();
            else resolveFrame(StageplayTimeline.sample(document, frame));
        }
        public StageplayTimeline.Frame resolveFrame(StageplayTimeline.Frame authored) {
            return resolved = resources.resolveFrame(scene, authored);
        }
        public void playFrame(int frame) {
            audio.playFrame(document, frame);
            audio.playNativeFrame(frame, resources.previewSound(frame));
        }
        public void stop() {
            try { audio.stop(); }
            finally { clearPicture(); }
        }
        private void clearPicture() {
            resources.resetWorld();
            resolved = null;
            surface.clear();
        }
        public com.openggf.audio.rewind.AudioLogicalSnapshot captureEntryAudio() { return audio.captureEntry(); }
        public void restoreEntryAudio(com.openggf.audio.rewind.AudioLogicalSnapshot entry) { audio.restoreEntry(entry); }
        public int mappingFrame(StageplayTimeline.ActorPose actor) { return renderer.mappingFrame(actor); }
        public void draw(int frame) {
            var graphics = GameServices.graphics();
            draw(frame, graphics.isGlInitialized() ? SceneSurface.projection(document.width(), document.height()) : null,
                    new int[] {graphics.getViewportX(), graphics.getViewportY(), graphics.getViewportWidth(), graphics.getViewportHeight()});
        }
        /** Records the evaluated frame and, given a projection, renders it into {@code viewport}. */
        void draw(int frame, float[] projection, int[] viewport) {
            if (resolved == null || resolved.frame() != frame)
                throw new IllegalStateException("Stageplay frame was not evaluated before drawing");
            surface.record(document.width(), document.height(), canvas -> renderer.draw(document, resolved, canvas));
            if (projection != null) surface.render(projection, viewport);
        }
        public void abandon() {
            try { audio.abandon(); } finally { try { surface.close(); } finally { resources.close(); if (ownsLibrary) library.close(); } }
        }
    }
}
