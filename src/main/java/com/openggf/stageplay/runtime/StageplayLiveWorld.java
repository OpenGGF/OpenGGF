package com.openggf.stageplay.runtime;

import com.openggf.stageplay.StageplayDocument.Facing;

import com.openggf.LevelFrameContext;
import com.openggf.LevelFrameStep;
import com.openggf.audio.NullAudioBackend;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.control.InputActionMasks;
import com.openggf.control.PlayerInputState;
import com.openggf.game.*;
import com.openggf.game.resources.PlcLifecyclePhase;
import com.openggf.game.rewind.CompositeSnapshot;
import com.openggf.game.session.*;
import com.openggf.level.Level;
import com.openggf.level.objects.ObjectInstance;
import com.openggf.level.objects.ObjectDirectionAccess;
import com.openggf.level.objects.StageplayActivationPolicy;
import com.openggf.mods.scene.host.SceneRomLibrary;
import com.openggf.physics.Direction;
import com.openggf.sprites.NativePositionOps;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.stageplay.StageplayDocument;
import com.openggf.stageplay.StageplayGestures;
import com.openggf.stageplay.StageplayTimeline;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.*;

import static com.openggf.stageplay.StageplayDocument.*;
import static com.openggf.stageplay.StageplayTimeline.*;

/**
 * One production world owned by an OFFLINE Stageplay process. Never opens a second world
 * over an interactive session. LevelFrameStep owns all native update ordering; directing
 * only publishes per-performer controller bytes and observes the resulting state.
 * Origin: Stageplay live-world plan, 2026-10-21.
 */
public final class StageplayLiveWorld implements AutoCloseable {
    private final SceneRomLibrary library;
    private GameplayModeContext owned;
    private StageplayDocument document;
    private com.openggf.stageplay.StageplayStaging staging = com.openggf.stageplay.StageplayStaging.EMPTY;
    private StageplayAssets.Reader assetReader;
    private SetSource source;
    private int start = -1, cursor = -1;
    private List<Performer> cast = List.of();
    private final TreeMap<Integer, Saved> checkpoints = new TreeMap<>();
    private CameraPose director;
    private Frame last;
    private final List<LiveEvent> events = new ArrayList<>();
    private boolean closed;
    private java.util.function.Function<SetSource, com.openggf.level.Level> terrainResolver;
    private final StageplayWorldPresentation presentation = new StageplayWorldPresentation();
    private StageplayObjectCast objectCast;
    private List<com.openggf.level.objects.ObjectSpawn> originalObjects = List.of();

    /** Logic-only host: fail before touching services if a gameplay/editor session is active. */
    public static StageplayLiveWorld openOffline(SceneRomLibrary library) {
        requireUnoccupied();
        var services = EngineServices.current();
        services.graphics().initHeadless();
        services.audio().setBackend(new NullAudioBackend());
        return new StageplayLiveWorld(library, null);
    }

    /** A capture host explicitly transfers its own disposable session, never the user's session. */
    public static StageplayLiveWorld adoptOffline(SceneRomLibrary library, GameplayModeContext owned) {
        if (owned == null || SessionManager.getCurrentGameplayMode() != owned)
            throw new IllegalArgumentException("The offline host must transfer its exact current session");
        return new StageplayLiveWorld(library, owned);
    }

    private static void requireUnoccupied() {
        if (SessionManager.getCurrentWorldSession() != null)
            throw new IllegalStateException("LIVE Stageplay requires an isolated offline process; an active world must not be replaced");
    }
    private StageplayLiveWorld(SceneRomLibrary library, GameplayModeContext owned) {
        this.library = Objects.requireNonNull(library); this.owned = owned;
    }

    void setTerrainResolver(java.util.function.Function<SetSource, com.openggf.level.Level> resolver) {
        terrainResolver = Objects.requireNonNull(resolver);
    }

    /** Scene-relative asset reads (prop pictures) through the host's bounded asset boundary. */
    void setAssetReader(StageplayAssets.Reader reader) {
        assetReader = Objects.requireNonNull(reader);
    }

    StageplayDocument document() {
        if (document == null) throw new IllegalStateException("Resolve the native world first");
        return document;
    }

    public Frame resolve(StageplayDocument document, Frame authored) {
        return resolve(document, authored, () -> {}, () -> {});
    }

    public Frame resolve(com.openggf.stageplay.StageplayScene scene, Frame authored) {
        return resolve(scene, authored, () -> {}, () -> {});
    }

    Frame resolve(StageplayDocument document, Frame authored, Runnable check, Runnable beforeTick) {
        // A document-only request for the scene already running keeps that scene's props.
        return resolve(new com.openggf.stageplay.StageplayScene(document, document.equals(this.document) ? staging
                : com.openggf.stageplay.StageplayStaging.EMPTY), authored, check, beforeTick);
    }

    Frame resolve(com.openggf.stageplay.StageplayScene scene, Frame authored, Runnable check, Runnable beforeTick) {
        var document = scene.document();
        check.run();
        if (closed) throw new IllegalStateException("Live world is closed");
        int first = 0; SetSource set = document.set();
        for (var change : document.sceneChanges()) if (change.frame() <= authored.frame()) {
            first = change.frame(); set = change.set();
        }
        if (this.document != document && !document.equals(this.document) || !scene.staging().equals(staging)
                || start != first) {
            staging = scene.staging();
            begin(document, set, first, check);
        }
        if (authored.frame() == cursor) return last;
        boolean replay = authored.frame() < cursor || authored.frame() > cursor + 1;
        var checkpoint = checkpoints.floorEntry(authored.frame());
        if (authored.frame() < cursor) {
            restore(checkpoint.getValue()); cursor = checkpoint.getKey();
            last = cursor < start ? null : sample(StageplayTimeline.sample(document, cursor));
        }
        try (var silence = replay ? EngineServices.current().audio().beginRewindReplay(cursor, authored.frame(),
                com.openggf.audio.rewind.AudioReplayReason.SEEK) : null) {
        while (cursor < authored.frame()) {
            beforeTick.run();
            int frame = ++cursor;
            tick(frame);
            last = sample(StageplayTimeline.sample(document, frame));
            if ((frame - start + 1) % 120 == 0) {
                checkpoints.put(frame, capture());
                while (checkpoints.size() > 16) checkpoints.remove(checkpoints.higherKey(start - 1));
            }
        }
        }
        return last;
    }

    com.openggf.level.LevelManager groundLevel() {
        if (owned == null) throw new IllegalStateException("Prepare a scene frame first");
        return owned.getLevelManager();
    }
    com.openggf.stageplay.StageplayGround.Reason groundUnsupported(com.openggf.stageplay.StageplayGround.Query query,
            com.openggf.sprites.playable.PlayablePlacementProfile profile) {
        if (owned.getGameStateManager().isReverseGravityActive()) return com.openggf.stageplay.StageplayGround.Reason.REVERSE_GRAVITY;
        if (query.cast().isEmpty()) return null;
        for (var p : cast) {
            if (!p.actor.id().equals(query.cast())) continue;
            if (p.sprite.getTopSolidBit() != profile.topSolidBit() || p.sprite.getLrbSolidBit() != profile.lrbSolidBit()
                    || p.sprite.getXRadius() != profile.xRadius() || p.sprite.getYRadius() != profile.yRadius())
                return com.openggf.stageplay.StageplayGround.Reason.NON_STOCK_STATE;
            if (p.sprite.isLoopLowPlane()) return com.openggf.stageplay.StageplayGround.Reason.LOOP_PLANE;
            if (p.sprite.getRolling() || p.sprite.isSuperSonic()) return com.openggf.stageplay.StageplayGround.Reason.NON_STOCK_STATE;
        }
        return null;
    }

    private void begin(StageplayDocument document, SetSource set, int first, Runnable check) {
        check.run();
        if (owned != null && SessionManager.getCurrentGameplayMode() != owned)
            throw new IllegalStateException("Offline Stageplay lost its session ownership");
        if (owned == null) requireUnoccupied();
        int end = document.sceneChanges().stream().filter(c -> c.frame() > first)
                .mapToInt(SceneChange::frame).min().orElse(document.durationFrames());
        var performers = new ArrayList<Performer>();
        for (var track : document.puppets()) {
            check.run();
            var actor = document.actors().stream().filter(a -> a.id().equals(track.actorId())).findFirst().orElseThrow();
            if (actor.keys().stream().noneMatch(k -> k.frame() >= first && k.frame() < end && k.visible())) continue;
            var anchor = actor.keys().stream().filter(k -> k.frame() == first).findFirst().orElseThrow();
            performers.add(new Performer(actor, track, anchor));
        }
        var dataSource = library.source(set.gameId());
        var rom = dataSource.rom().orElse(null);
        if (!set.romSha1().isEmpty() && !set.romSha1().equalsIgnoreCase(library.stageArt(set.gameId(), set.zone(), set.act()).romSha1()))
            throw new IllegalArgumentException("Live world ROM identity mismatch");
        closeOwned();
        this.document = null; source = null; start = -1; cursor = -1; last = null;
        checkpoints.clear(); cast = List.of();
        var authoredTerrain = set.levelProject().isEmpty() ? null : Objects.requireNonNull(terrainResolver,
                "Authored native worlds require their bounded terrain resolver").apply(set);
        List<com.openggf.level.objects.ObjectSpawn> preparationPlacements = null;
        var suppressedPlacements = new HashSet<com.openggf.level.objects.StageplayObjectDirection.PlacementIdentity>();
        var objectTemplates = new LinkedHashMap<String, com.openggf.level.objects.StageplayObjectDirection.VisualTemplate>();
        var objectInitialFlags = new LinkedHashMap<String, Integer>();
        for (var actor : document.objectActors()) {
            check.run();
            var anchor = actor.keys().stream().filter(key -> key.frame() == first).findFirst().orElseThrow();
            if (actor.layoutIndex() >= 0 && actor.gameId().equals(set.gameId()) && actor.zone() == set.zone() && actor.act() == set.act()
                    && (!anchor.visible() || anchor.mode() != ObjectMode.FREE))
                suppressedPlacements.add(new com.openggf.level.objects.StageplayObjectDirection.PlacementIdentity(
                        set.gameId(), set.zone(), set.act(), actor.layoutIndex(), actor.objectId(), actor.subtype()));
            var firstVisible = actor.keys().stream().filter(key -> key.frame() >= first && key.frame() < end && key.visible())
                    .findFirst().orElse(null);
            if (firstVisible == null) continue;
            for (var key : actor.keys()) if (key.frame() >= first && key.frame() < end && key.visible() && key.mode() == ObjectMode.FREE)
                StageplayObjectCast.requireNativeContext(actor, set);
            boolean picture = firstVisible.mode() != ObjectMode.FREE;
            boolean freeFacing = actor.layoutIndex() < 0 && actor.keys().stream().anyMatch(key ->
                    key.frame() >= first && key.frame() < end && key.visible() && key.mode() == ObjectMode.FREE);
            if (picture || freeFacing) {
                com.openggf.level.objects.ObjectSpawn originalPlacement = null;
                if (actor.layoutIndex() >= 0) {
                    if (preparationPlacements == null) preparationPlacements = List.copyOf((authoredTerrain == null
                            ? library.level(set.gameId(), set.zone(), set.act()) : authoredTerrain).getObjects());
                    originalPlacement = preparationPlacements.stream().filter(spawn -> spawn.layoutIndex() == actor.layoutIndex()
                            && spawn.objectId() == actor.objectId() && spawn.subtype() == actor.subtype()).findFirst()
                            .orElseThrow(() -> new IllegalArgumentException("Unknown portable placed object for " + actor.id()));
                }
                var prepared = StageplayObjectTemplateBake.prepareSource(library, actor, anchor, originalPlacement, picture, freeFacing);
                if (picture) objectTemplates.put(actor.id(), prepared.picture());
                if (freeFacing) objectInitialFlags.put(actor.id(), prepared.initialPlacementFlags());
            }
        }
        var services = EngineServices.current();
        var config = services.configuration();
        config.setSessionOverride(SonicConfiguration.MAIN_CHARACTER_CODE, "sonic");
        config.setSessionOverride(SonicConfiguration.SIDEKICK_CHARACTER_CODE,
                "");
        config.setSessionOverride(SonicConfiguration.S3K_SKIP_INTROS, true);
        config.setSessionOverride(SonicConfiguration.CROSS_GAME_FEATURES_ENABLED, false);
        config.setSessionOverride(SonicConfiguration.LIVE_REWIND_ENABLED, false);
        config.setSessionOverride(SonicConfiguration.DEBUG_VIEW_ENABLED, false);
        // A directed scene supplies a fixed picture even when the player's own sessions follow the window.
        config.setSessionOverride(SonicConfiguration.DISPLAY_ASPECT, "NATIVE_4_3");
        config.setSessionOverride(SonicConfiguration.SCREEN_WIDTH_PIXELS, Math.max(320, document.width()));
        // A camera key is the top-left of the authored picture, so the simulation window is
        // the whole picture. A player's NATIVE widescreen preference would keep a 320-pixel
        // simulation camera and inset its sprites, but not the directed terrain raster.
        config.setSessionOverride(SonicConfiguration.WIDESCREEN_DRAW_MODE, "EDGE");
        config.setSessionOverride(SonicConfiguration.SCREEN_HEIGHT_PIXELS, 224);
        // Match the production game-entry boundary: sidekick/donor palette banks and CRAM
        // belong to the retired world. Keep the initialized GL atlas/tile renderers alive.
        com.openggf.graphics.RenderContext.reset();
        services.graphics().clearPaletteTextures();
        try {
            if (rom != null) services.roms().setRom(rom);
            GameModule module = GameModuleRegistry.createStockModule(GameId.fromCode(set.gameId()));
            module = new StageplayWorldModule(module, authoredTerrain, suppressedPlacements);
            owned = SessionManager.openGameplaySession(module, module, dataSource, null);
            GameplaySessionFactory.attachManagers(owned, services);
            services.graphics().bindRuntimeManagedReferences(owned.getCamera(), owned.getFadeManager());
            var team = GameplayTeamBootstrap.registerActiveTeam(module, owned.getSpriteManager(), config);
            var nativeCast = new ArrayList<AbstractPlayableSprite>(); nativeCast.add(team.mainSprite()); nativeCast.addAll(team.sidekicks());
            // A soundtrack is authored for the whole scene. Native load presentation can
            // queue fades before StageplayAudio starts, and dispatch them after its entry cue.
            // Hold the shared entry policy before submission; all game-specific housekeeping
            // and ordinary native effects still execute, and no frame or game is singled out.
            boolean soundtrack = document.audio().stream().anyMatch(cue ->
                    cue.kind() == AudioKind.ROM_MUSIC || cue.kind() == AudioKind.MUSIC_STOP);
            try (var music = soundtrack ? com.openggf.audio.LevelMusicAccess.suppressAutomaticEntry(services.audio()) : null) {
                owned.getLevelManager().loadZoneAndAct(set.zone(), set.act());
            }
            originalObjects = module instanceof StageplayWorldModule stageplay ? stageplay.originalObjects()
                    : List.copyOf(owned.getLevelManager().getCurrentLevel().getObjects());
            owned.getLevelManager().skipPendingInitialTitleCardPresentation();
            // Each authored shot is a fresh world, independent of the host's prior seek order.
            owned.getLevelManager().getObjectManager().initVblaCounter(0);
            // Some native entries hold the controller in fixed objects, outside a
            // title-screen provider. Let their actual production lifetime finish before
            // directing or CLEAR_OBJECTS can retire the owner of that lock.
            var entry = module.getGameService(com.openggf.game.internal.SceneEntryPreparation.class);
            for (int preparation = 0; entry != null && entry.pending(owned); preparation++) {
                check.run();
                if (preparation >= 600) throw new IllegalStateException("Native scene entry did not become ready");
                var neutral = Map.of(owned.getSpriteManager().getMainPlayable().getCode(), PlayerInputState.neutral());
                EngineTiming.vIntRunCounter().serviceRepresentedVBlank();
                owned.getSpriteManager().withScriptedInputs(neutral, handler ->
                    owned.plcFrameLifecycle().runLogicalIteration(owned.getFadeManager()::update, token -> {
                        var context = LevelFrameContext.from(owned);
                        LevelFrameStep.updateTimers(context);
                        return LevelFrameStep.execute(context, token, PlcLifecyclePhase.ORDINARY_LEVEL,
                            owned.getLevelManager(), owned.getCamera(), () -> owned.getSpriteManager().update(handler),
                            LevelFrameStep.DIRECT_WRAPPER);
                    }));
            }
            // Retire the one native assembly scan before authoring initial positions. It is not a story tick.
            LevelFrameStep.admit(LevelFrameContext.from(owned), owned.getLevelManager(), false);
                if (performers.isEmpty()) {
                    var driver = nativeCast.getFirst();
                    driver.setHidden(true);
                    driver.setDebugMode(true);
                    driver.setObjectControlled(true);
                    var view = StageplayTimeline.sample(document, first).baseCamera();
                    var level = owned.getLevelManager().getCurrentLevel();
                    // This invisible, noninteractive driver supplies the native focus owner
                    // for an empty cast. Extreme camera keys remain valid presentation data.
                    double x = Math.clamp(view.x() + document.width() / 2.0 / view.zoom(),
                            Math.max(0, level.getMinX()), Math.min(Short.MAX_VALUE, level.getMaxX() + 320));
                    double y = Math.clamp(view.y() + document.height() / 2.0 / view.zoom(),
                            Math.max(Short.MIN_VALUE, level.getMinY()), Math.min(Short.MAX_VALUE, level.getMaxY() + 224));
                    NativePositionOps.writeXPosResetSubpixel(driver, nativePixel(x, true));
                    NativePositionOps.writeYPosResetSubpixel(driver, nativePixel(y, false));
                } else {
                    nativeCast = new ArrayList<>(StageplayNativeCast.replaceLoadedTeam(library, owned,
                            performers.stream().map(p -> p.actor).toList()));
                    config.setSessionOverride(SonicConfiguration.MAIN_CHARACTER_CODE, nativeCast.getFirst().getCode());
                }
            for (int i = 0; i < performers.size(); i++) {
                var performer = performers.get(i); var sprite = nativeCast.get(i); performer.sprite = sprite;
                sprite.setCpuController(null); // each participant has its own scripted controller, never follow AI
                NativePositionOps.writeXPosResetSubpixel(sprite, nativePixel(performer.anchor.x(), true));
                NativePositionOps.writeYPosResetSubpixel(sprite, nativePixel(performer.anchor.y(), false));
                sprite.setDirection((performer.anchor.facing() == Facing.LEFT) ? Direction.LEFT : Direction.RIGHT);
                sprite.setTopSolidBit((byte) (performer.track.collisionPath() == 0 ? 0x0C : 0x0E));
                sprite.setLrbSolidBit((byte) (performer.track.collisionPath() == 0 ? 0x0D : 0x0F));
                sprite.setAir(true);
                if (performer.track.snapToFloor()) owned.getCollisionSystem().placeOnTerrain(sprite, 14);
                while (performer.index < performer.track.commands().size()
                        && performer.track.commands().get(performer.index).frame() < first) performer.index++;
                performer.lastProgress = first;
                if (performer.track.modeAt(first) == PlayerMode.POSED) hold(performer);
            }
            owned.getCamera().setFocusedSprite(nativeCast.getFirst());
            com.openggf.level.LevelCameraInitialization.recenterPositionedEntry(owned.getLevelManager());
            this.document = document; source = set; start = first; cursor = first - 1;
            cast = List.copyOf(performers); checkpoints.clear(); last = null;
            director = boundedCamera(StageplayTimeline.sample(document, first).baseCamera());
            validateTargets();
            if (!document.objectActors().isEmpty() || !document.worldCommands().isEmpty() || !staging.isEmpty())
                objectCast = new StageplayObjectCast(owned, document, staging, propPictures(end), set, first, end,
                        originalObjects, objectTemplates, objectInitialFlags);
            checkpoints.put(cursor, capture());
        } catch (IOException error) { closeOwned(); throw new UncheckedIOException("Cannot load live Stageplay world", error); }
        catch (RuntimeException | Error failure) { closeOwned(); throw failure; }
    }

    /** Decodes the pictures of props visible in this shot through the bounded asset reader. */
    private Map<String, StageplayPropArt.Picture> propPictures(int end) throws IOException {
        var pictures = new LinkedHashMap<String, StageplayPropArt.Picture>();
        for (var prop : staging.props()) {
            if (prop.keys().stream().noneMatch(k -> k.frame() < end && k.visible())) continue;
            if (assetReader == null) throw new IOException("Prop pictures need the scene's asset folder: " + prop.picture());
            byte[] encoded = assetReader.read(prop.picture());
            if (encoded == null || encoded.length == 0 || encoded.length > StageplayAssets.MAX_ENCODED_BYTES)
                throw new IOException("Invalid prop picture size: " + prop.picture());
            pictures.put(prop.id(), StageplayPropArt.decode(prop, encoded));
        }
        return pictures;
    }

    /** Where each Live or Posed player is this frame, for holds. */
    private StageplayObjectCast.HolderPose holderPose(String actorId, Frame authored) {
        for (var p : cast) {
            if (!p.actor.id().equals(actorId) || p.posed) continue;
            var sprite = p.sprite;
            return new StageplayObjectCast.HolderPose(sprite.getCentreX(), sprite.getCentreY(),
                    sprite.getDirection() == Direction.LEFT ? Facing.LEFT : Facing.RIGHT,
                    sprite.getPriorityBucket(), sprite.isHighPriority(), !sprite.isHidden());
        }
        // Posed players (with or without a puppet track) are drawn from their authored pose.
        var pose = authored.actors().stream().filter(a -> a.actorId().equals(actorId)).findFirst().orElse(null);
        if (pose == null) return null;
        return new StageplayObjectCast.HolderPose(pose.x(), pose.y(), pose.flipX() ? Facing.LEFT : Facing.RIGHT,
                com.openggf.graphics.RenderPriority.PLAYER_DEFAULT, false, pose.visible());
    }

    private static int nativePixel(double value, boolean horizontal) {
        long rounded = Math.round(value);
        if (rounded < (horizontal ? 0 : Short.MIN_VALUE) || rounded > Short.MAX_VALUE)
            throw new IllegalArgumentException("Live spawn exceeds native coordinates");
        return (int) rounded;
    }

    private void validateTargets() {
        int end = document.sceneChanges().stream().filter(c -> c.frame() > start)
                .mapToInt(SceneChange::frame).min().orElse(document.durationFrames());
        for (var p : cast) for (var command : p.track.commands()) {
            if (command.frame() < start || command.frame() >= end) continue;
            var target = command.target(); if (target.layoutIndex() == -1) continue;
            boolean found = originalObjects.stream().anyMatch(o ->
                    o.layoutIndex() == target.layoutIndex() && o.objectId() == target.objectId() && o.subtype() == target.subtype());
            if (!found) throw new IllegalArgumentException("Unknown placed object for " + command.id() + ": " + target);
        }
    }

    private void tick(int frame) {
        events.clear();
        var audio = EngineServices.current().audio();
        audio.beginGameplayAudioFrame(audio.commandTimeline().currentFrame() + 1);
        var authored = StageplayTimeline.sample(document, frame);
        for (var p : cast) direct(p, frame, authored);
        if (objectCast != null) objectCast.beforeTick(frame);
        refreshActivationWindows();
        var inputs = new LinkedHashMap<String, PlayerInputState>();
        for (var p : cast) inputs.put(p.sprite.getCode(), input(p, frame));
        if (cast.isEmpty()) inputs.put(owned.getSpriteManager().getMainPlayable().getCode(), PlayerInputState.neutral());
        var context = LevelFrameContext.from(owned);
        EngineTiming.vIntRunCounter().serviceRepresentedVBlank();
        owned.getSpriteManager().withScriptedInputs(inputs, handler ->
                owned.plcFrameLifecycle().runLogicalIteration(owned.getFadeManager()::update, token -> {
                    LevelFrameStep.updateTimers(context);
                    return LevelFrameStep.execute(context, token, PlcLifecyclePhase.ORDINARY_LEVEL,
                            owned.getLevelManager(), owned.getCamera(), () -> owned.getSpriteManager().update(handler),
                            LevelFrameStep.DIRECT_WRAPPER);
                }));
        if (objectCast != null) objectCast.afterTick();
        for (var p : cast) if (!p.posed) observe(p, frame);
        if (objectCast != null) objectCast.stage(frame, id -> holderPose(id, authored));
        follow(authored);
    }

    /**
     * Applies the Live/Posed mode in force at {@code frame} before the shared world tick. A Posed
     * player is held out of the world like the empty-cast driver (hidden, noninteractive, no
     * physics) while its keys own the picture; its held native body follows the posed position
     * so camera follow and object activation still track it.
     */
    private void direct(Performer p, int frame, Frame authored) {
        boolean posed = p.track.modeAt(frame) == PlayerMode.POSED;
        if (posed) {
            if (!p.posed) { hold(p); event(p, frame, "POSED", "hand-keyed"); }
            var pose = authored.actors().stream().filter(a -> a.actorId().equals(p.actor.id())).findFirst().orElseThrow();
            NativePositionOps.writeXPosResetSubpixel(p.sprite, nativePixel(pose.x(), true));
            NativePositionOps.writeYPosResetSubpixel(p.sprite, nativePixel(pose.y(), false));
        } else if (p.posed) {
            var key = p.actor.keys().stream().filter(k -> k.frame() == frame).findFirst().orElseThrow();
            handBack(p, key, frame);
            event(p, frame, "LIVE", "handed back to native physics");
        }
    }

    /** Stops simulating this player: pending directions end and its native body is set aside. */
    private void hold(Performer p) {
        p.posed = true;
        p.goal = null; p.wait = null; p.jumpEnd = 0; p.previousHeld = 0; p.restoreFacing = 0;
        if (p.gesture >= 0) { p.sprite.setForcedAnimationId(-1); p.gesture = -1; }
        p.status = PuppetStatus.POSED;
        p.sprite.setHidden(true);
        p.sprite.setDebugMode(true);
        p.sprite.setObjectControlled(true);
    }

    /**
     * Hands a Posed player back to native physics at its Live key, with zero speed and in the air:
     * the host game's own debug-placement exit resets the player (for example S2 Debug_ExitDebugMode
     * and S3K loc_92C0C), and the next native tick's ground or air checks decide whether it lands
     * or falls. Directions queued before the Posed interval never resume after it.
     */
    private void handBack(Performer p, ActorKey key, int frame) {
        var sprite = p.sprite;
        sprite.setDebugMode(false);
        sprite.setObjectControlled(false);
        sprite.setHidden(false);
        var placement = com.openggf.game.LevelDebugPlacement.provider(owned.getLevelManager());
        if (placement != null) placement.resetPlayer(sprite);
        NativePositionOps.writeXPosResetSubpixel(sprite, nativePixel(key.x(), true));
        NativePositionOps.writeYPosResetSubpixel(sprite, nativePixel(key.y(), false));
        sprite.setXSpeed((short) 0); sprite.setYSpeed((short) 0); sprite.setGSpeed((short) 0);
        sprite.setAir(true);
        sprite.setDirection(key.facing() == Facing.LEFT ? Direction.LEFT : Direction.RIGHT);
        p.posed = false;
        while (p.index < p.track.commands().size() && p.track.commands().get(p.index).frame() < frame) p.index++;
        p.goal = null; p.wait = null; p.jumpEnd = 0; p.previousHeld = 0; p.command = null;
        p.best = Double.POSITIVE_INFINITY; p.lastProgress = frame; p.status = PuppetStatus.IDLE;
    }

    private void refreshActivationWindows() {
        int width = owned.getCamera().getWidth(), height = owned.getCamera().getHeight();
        var windows = new ArrayList<StageplayActivationPolicy.Window>();
        for (var performer : cast) windows.add(new StageplayActivationPolicy.Window(
                performer.sprite.getCentreX() - width / 2, performer.sprite.getCentreY() - height / 2,
                width, height));
        if (objectCast != null) windows.addAll(objectCast.activationWindows(width, height));
        // Only the visible native viewport covers all on-screen lifetime tests.
        // Loading overscan is wider: dropping a cast window there can still let a
        // live object self-retire from its retained render flag before direction.
        int cameraX = owned.getCamera().getX(), cameraY = owned.getCamera().getY();
        windows.removeIf(w -> {
            int x = w.left() + w.width() / 2, y = w.top() + w.height() / 2;
            return x >= cameraX && x < cameraX + width
                    && y >= cameraY && y < cameraY + height;
        });
        ObjectDirectionAccess.activationWindows(owned.getLevelManager().getObjectManager(), windows);
    }

    /** Production route button adapter, also used by isolated native-input replays. */
    public static com.openggf.stageplay.route.StageplayRouteSteering.Buttons routeInput(
            PuppetCommand command, int elapsed, com.openggf.sprites.playable.PlayablePuppet.Observation actor,
            boolean jump, boolean returning, int approach, double targetX) {
        var facts = new com.openggf.stageplay.route.StageplayRouteSteering.Motion(actor.x(), actor.xSpeed(),
                actor.groundSpeed(), actor.runAccel(), actor.runDecel(), actor.friction(), actor.maxSpeed(),
                actor.slopeImpulse(), actor.airborne(), actor.crouching(), actor.spindash());
        return com.openggf.stageplay.route.StageplayRouteSteering.input(command, elapsed, facts,
                jump, returning, approach, targetX);
    }

    /**
     * Rows of a frozen input track drive a bound performer for every frame the track covers:
     * the row's lane becomes this frame's held input, with presses from the previous row (the
     * performer's own held state before the track's first row), through the same lossless
     * conversion route replay uses. Commands never act inside the interval.
     */
    private PlayerInputState frozenInput(Performer p, int frame) {
        for (var track : document.inputTracks()) {
            if (frame < track.startFrame() || frame >= track.endFrame()) continue;
            for (var binding : track.lanes()) {
                if (!binding.actorId().equals(p.actor.id())) continue;
                var tape = frozenTapes.computeIfAbsent(track.id(), id -> com.openggf.stageplay.route.StageplayRoutes.tape(track));
                int row = frame - track.startFrame();
                var current = tape.row(row);
                var previous = row > 0 ? tape.row(row - 1) : heldRow(p.previousHeld, binding.lane());
                var snapshot = com.openggf.debug.playback.RecordedInputSnapshots.fromBk2(current.toEngine(row),
                        previous.toEngine(row - 1));
                var state = binding.lane() == ControllerLane.P1 ? snapshot.player1() : snapshot.player2();
                if (row == 0) { p.goal = null; p.wait = null; }
                p.previousHeld = state.heldMask();
                return state;
            }
        }
        return null;
    }

    /** The physical row a command-driven held mask represents; the live controller's jump button is C. */
    private static com.openggf.route.PadRow heldRow(int held, ControllerLane lane) {
        int buttons = 0;
        if ((held & AbstractPlayableSprite.INPUT_UP) != 0) buttons |= com.openggf.route.PhysicalButton.UP.bit();
        if ((held & AbstractPlayableSprite.INPUT_DOWN) != 0) buttons |= com.openggf.route.PhysicalButton.DOWN.bit();
        if ((held & AbstractPlayableSprite.INPUT_LEFT) != 0) buttons |= com.openggf.route.PhysicalButton.LEFT.bit();
        if ((held & AbstractPlayableSprite.INPUT_RIGHT) != 0) buttons |= com.openggf.route.PhysicalButton.RIGHT.bit();
        if ((held & AbstractPlayableSprite.INPUT_JUMP) != 0) buttons |= com.openggf.route.PhysicalButton.C.bit();
        return lane == ControllerLane.P1 ? new com.openggf.route.PadRow(buttons, 0) : new com.openggf.route.PadRow(0, buttons);
    }

    private PlayerInputState input(Performer p, int frame) {
        if (p.posed) return PlayerInputState.neutral();
        var frozen = frozenInput(p, frame);
        if (frozen != null) { perform(p, frame); return frozen; }
        if (gestureAt(p, frame) != null) {
            // A gesture holds the player still: no command starts inside one (document validation),
            // and any goal or jump still running when it begins is dropped.
            p.goal = null; p.jumpEnd = 0; p.previousHeld = 0;
            perform(p, frame);
            return PlayerInputState.neutral();
        }
        if (p.wait != null && waitSatisfied(p)) { event(p, frame, "WAIT_SATISFIED", p.wait.condition().name()); p.wait = null; p.status = PuppetStatus.SATISFIED; }
        if (p.wait != null && frame >= p.deadline) { event(p, frame, "WAIT_TIMED_OUT", p.wait.condition().name()); p.wait = null; p.status = PuppetStatus.TIMED_OUT; }
        var commands = p.track.commands();
        while (p.wait == null && p.index < commands.size() && commands.get(p.index).frame() <= frame) {
            var command = commands.get(p.index++);
            p.command = command;
            if (command.kind() == PuppetCommandKind.JUMP) p.jumpEnd = frame + command.holdFrames();
            else if (command.kind() == PuppetCommandKind.WAIT) {
                p.wait = command; p.deadline = frame + command.timeoutFrames(); p.waitRings = p.sprite.getRingCount();
                p.status = PuppetStatus.WAITING;
            } else {
                p.goal = command; p.goalStart = frame;
                // A new direction (a move or an authored turn) is newer than any facing an airborne
                // brake displaced; stops, holds and poses keep it.
                switch (command.kind()) {
                    case MOVE_TO, FLY_TO, GLIDE_TO, SPINDASH, FACE_LEFT, FACE_RIGHT -> p.restoreFacing = 0;
                    default -> { }
                }
                p.routeApproach = command.x() < p.sprite.getCentreX() ? -1 : 1; p.routeReturning = false; p.best = Double.POSITIVE_INFINITY; p.lastProgress = frame;
                p.status = PuppetStatus.IDLE;
                if (command.kind() == PuppetCommandKind.RELEASE) p.jumpEnd = frame;
                p.hoverY = p.sprite.getCentreY();
            }
        }
        int held = 0;
        var goal = p.goal;
        boolean jump = frame < p.jumpEnd;
        if (goal != null) {
            var kind = goal.kind();
            boolean move = kind == PuppetCommandKind.MOVE_TO || kind == PuppetCommandKind.FLY_TO || kind == PuppetCommandKind.GLIDE_TO;
            double[] target = move ? target(p, goal) : new double[]{p.sprite.getCentreX(),p.sprite.getCentreY()};
            var buttons = routeInput(goal, frame-p.goalStart,
                    com.openggf.sprites.playable.PlayablePuppet.observe(p.sprite), jump,
                    p.routeReturning, p.routeApproach, kind == PuppetCommandKind.SPINDASH ? goal.x() : target[0]);
            p.routeReturning = buttons.returning();
            int direction = buttons.direction();
            jump = buttons.jump();
            if (buttons.down()) held |= AbstractPlayableSprite.INPUT_DOWN;
            if (buttons.finished()) p.goal = null;
            if (direction < 0) held |= AbstractPlayableSprite.INPUT_LEFT;
            if (direction > 0) held |= AbstractPlayableSprite.INPUT_RIGHT;
            if (kind == PuppetCommandKind.CROUCH || kind == PuppetCommandKind.ROLL) held |= AbstractPlayableSprite.INPUT_DOWN;
            if (kind == PuppetCommandKind.LOOK_UP) held |= AbstractPlayableSprite.INPUT_UP;
            if (kind == PuppetCommandKind.FLY_TO || kind == PuppetCommandKind.HOVER) {
                double targetY = kind == PuppetCommandKind.HOVER ? p.hoverY : target[1];
                    // Readiness follows native state, including a spawn that lands after the
                    // intent starts. Flight's own controller owns flap acceleration/cooldown.
                    jump |= p.sprite.getDoubleJumpFlag() == 0 ? airAbilityButton(p)
                            : p.sprite.getCentreY() > targetY && p.sprite.getYSpeed() >= 0
                                    && (p.previousHeld & AbstractPlayableSprite.INPUT_JUMP) == 0;
            } else if (kind == PuppetCommandKind.GLIDE_TO) {
                jump |= p.sprite.getDoubleJumpFlag() != 0 || airAbilityButton(p);
            }
            if (kind == PuppetCommandKind.HOVER || kind == PuppetCommandKind.CROUCH || kind == PuppetCommandKind.LOOK_UP) {
                if (frame - p.goalStart >= goal.holdFrames()) { p.goal = null; jump = false; held = 0; }
            }
            if (goal.timeoutFrames() > 0 && frame - p.goalStart >= goal.timeoutFrames()) {
                event(p, frame, "INTENT_TIMED_OUT", goal.kind().name()); p.goal = null; p.status = PuppetStatus.TIMED_OUT; held = 0; jump = false;
            }
        }
        held = settleFacing(p, held, jump);
        perform(p, frame);
        if (jump) held |= AbstractPlayableSprite.INPUT_JUMP;
        int pressed = held & ~p.previousHeld; p.previousHeld = held;
        return PlayerInputState.of(held, pressed, jump ? InputActionMasks.ACTION_C : 0,
                (pressed & AbstractPlayableSprite.INPUT_JUMP) != 0 ? InputActionMasks.ACTION_C : 0, false, false);
    }

    /**
     * Gives back the facing an airborne brake took. Ground braking against inertia keeps the facing
     * (Sonic_TurnLeft, s2.asm:36905-36909), but in the air every held direction writes it
     * (Sonic_ChgJumpDir, s2.asm:37158-37177), so an arrival or stop that brakes in the air lands the
     * actor facing away from where it travelled, and it stood that way until a later command turned
     * it. The brake itself is unchanged, so every trajectory and landing is the same; the facing it
     * displaced is remembered and, once the actor stands still on the ground with no other direction
     * held, it presses that way until it turns back (Sonic_MoveLeft writes the facing at zero inertia,
     * s2.asm:36880-36885). Air presses, such as a glide's braking swing, keep it; a new
     * directional command, walking on along the ground or being hurt cancels it, and a gesture defers it.
     */
    private int settleFacing(Performer p, int held, boolean jump) {
        var sprite = p.sprite;
        int direction = (held & AbstractPlayableSprite.INPUT_LEFT) != 0 ? -1
                : (held & AbstractPlayableSprite.INPUT_RIGHT) != 0 ? 1 : 0;
        int facing = sprite.getDirection() == Direction.LEFT ? -1 : 1;
        if (sprite.isHurt()) p.restoreFacing = 0; // the knockback, not the brake, decides the facing now
        if (direction != 0) {
            boolean air = sprite.getAir();
            int motion = air ? sprite.getXSpeed() : sprite.getGSpeed();
            if (direction * motion < 0) {
                if (air && direction != facing && p.restoreFacing == 0) p.restoreFacing = facing;
            } else if (!air) p.restoreFacing = 0; // walking on: the actor has chosen its way again
            return held;
        }
        if (p.restoreFacing == 0 || jump || sprite.getAir() || sprite.getGSpeed() != 0) return held;
        int restore = p.restoreFacing;
        // Pressed until it takes: a landing that locks control (Knuckles getting up from a glide) ignores it.
        if (restore == facing) { p.restoreFacing = 0; return held; }
        return held | (restore < 0 ? AbstractPlayableSprite.INPUT_LEFT : AbstractPlayableSprite.INPUT_RIGHT);
    }

    /**
     * Presentation of a Live player's standing picture, applied before the world tick so the native
     * {@code Animate_*} pass publishes it (and its DPLC) in the ordinary way. A GESTURE selects
     * catalogued entries of the character's own ROM animation script ({@link StageplayGestures});
     * once it ends the native animation owner takes over again. Under the idle-hold marker the idle
     * script is held on its first entry, the standing frame. Both are read from the Live key in
     * force, whose {@code animation}/{@code pose} pair carries the marker. Each game's wait/boredom stages are
     * entries of that one script, advanced only by its animation timer: S1 SonAni_Wait
     * (_anim/Sonic.asm:181) under Sonic_Animate (_incObj/01 Sonic.asm:2176); S2 SonAni_Wait
     * (s2.asm:38702) under Sonic_Animate (s2.asm:38379) and TailsAni_Wait (s2.asm:41566) under
     * Tails_Animate (s2.asm:41268); S3K AniSonic05, AniTails05 and AniKnuckles05 under
     * Animate_Sonic (sonic3k.asm:24773), Animate_Tails (sonic3k.asm:29393) and Animate_Knuckles
     * (sonic3k.asm:33069). Sonic's S3K ground mode also reads {@code cmpi.b #$1E,anim_frame} on the
     * Wait script (loc_107F6, sonic3k.asm:21633-21643) and so never reaches that branch while held. Sonic CD's separate give-up timer
     * ({@code ObjSonic_ChkBoredom}, see {@code CdBoredom}) is gameplay and is not changed.
     * Input is never altered here.
     */
    private void perform(Performer p, int frame) {
        var sprite = p.sprite;
        var run = gestureAt(p, frame);
        if (run != null) {
            var gesture = run.gesture();
            int elapsed = frame - run.start();
            var script = sprite.getAnimationSet() == null ? null : sprite.getAnimationSet().getScript(gesture.animation());
            if (elapsed == 0) {
                if (script == null || script.frames().size() <= gesture.last()
                        || !script.frames().subList(gesture.first(), gesture.last() + 1).equals(gesture.mappingFrames()))
                    throw new IllegalStateException("The performer's ROM sheet does not hold gesture " + gesture.name()
                            + " for " + p.actor.id());
                event(p, frame, "GESTURE", gesture.name());
            }
            // The grounded control path drops a forced animation once move_lock is clear (the
            // stale-force release in PlayableSpriteMovement); a one-tick lock, which that same tick's
            // slope check counts back down, keeps the gesture's animation for this tick only.
            // Input is neutral throughout a gesture, so the lock changes no movement decision.
            if (sprite.getMoveLockTimer() < 1) sprite.setMoveLockTimer(1);
            sprite.setForcedAnimationId(gesture.animation());
            p.gesture = gesture.animation();
            if (gesture.mode() == StageplayGestures.Mode.PLAY) {
                if (elapsed == 0) sprite.forceAnimationRestart();
                return;
            }
            sprite.setAnimationId(gesture.animation());
            sprite.getAnimationManager().publishPreviousAnimationId(gesture.animation());
            sprite.setAnimationFrameIndex(StageplayGestures.entryAt(gesture, elapsed, (script.delay() & 0xFF) + 1));
            sprite.setAnimationTick(0); // this tick's Animate pass publishes the selected entry
            return;
        }
        if (p.gesture >= 0) {
            // The native animator selects again and restarts its script, as on any animation change.
            sprite.setForcedAnimationId(-1);
            sprite.forceAnimationRestart();
            p.gesture = -1;
        }
        var key = keyAt(p, frame);
        if (StageplayGestures.idleHold(key.animation(), key.pose())
                && sprite.getAnimationProfile() instanceof com.openggf.sprites.animation.ScriptedVelocityAnimationProfile profile
                && sprite.getAnimationId() == profile.getIdleAnimId() && sprite.getAnimationFrameIndex() > 0)
            sprite.setAnimationFrameIndex(0);
    }

    private record GestureRun(StageplayGestures.Gesture gesture, int start) { }

    private ActorKey keyAt(Performer p, int frame) {
        var keys = p.actor.keys();
        ActorKey held = keys.getFirst();
        for (ActorKey key : keys) if (key.frame() <= frame) held = key;
        return held;
    }

    /** The gesture marked on the Live key in force, with the frame its run of marked keys began. */
    private GestureRun gestureAt(Performer p, int frame) {
        var keys = p.actor.keys();
        int index = 0;
        for (int i = 0; i < keys.size(); i++) if (keys.get(i).frame() <= frame) index = i;
        ActorKey key = keys.get(index);
        var gesture = StageplayGestures.marked(p.actor.gameId(), p.actor.character(), key.animation(), key.pose());
        if (gesture.isEmpty()) return null;
        // A run of keys with the same marker is one gesture; shot entries and mode switches start a new one.
        while (index > 0 && !runBreak(p, keys.get(index).frame())) {
            ActorKey previous = keys.get(index - 1);
            if (previous.animation() != key.animation() || previous.pose() != key.pose()) break;
            index--;
        }
        return new GestureRun(gesture.get(), keys.get(index).frame());
    }

    private boolean runBreak(Performer p, int frame) {
        if (frame == 0 || p.track.modes().stream().anyMatch(m -> m.frame() == frame)) return true;
        return document().sceneChanges().stream().anyMatch(c -> c.frame() == frame);
    }

    private static boolean airAbilityButton(Performer performer) {
        var sprite = performer.sprite;
        boolean released = (performer.previousHeld & AbstractPlayableSprite.INPUT_JUMP) == 0;
        if (!sprite.getAir()) return released; // takeoff is a fresh native button edge
        if (!sprite.isJumping()) return false; // a falling spawn must land before takeoff
        if (com.openggf.sprites.managers.NativeAirAbilityReadiness.canAttempt(sprite)) return released;
        return true; // retain ordinary full-height jump until the native ability window opens
    }

    private static int steer(AbstractPlayableSprite sprite, double targetX, double urgency) {
        return com.openggf.stageplay.route.StageplayMovementIntent.direction(sprite.getCentreX(),
                sprite.getXSpeed(), sprite.getRunAccel(), sprite.getRunDecel(), sprite.getMax(),
                sprite.getAir(), targetX, urgency);
    }

    private double[] target(Performer p, PuppetCommand command) {
        var target = command.target();
        if (target.layoutIndex() == -1) { p.targetStatus = "COORDINATE"; return new double[]{command.x(), command.y()}; }
        var placed = resolveObject(p,target);
        if (placed == null) return new double[]{p.sprite.getCentreX(), p.sprite.getCentreY()};
        return new double[]{placed.getX() + target.offsetX(), placed.getY() + target.offsetY()};
    }
    private ObjectInstance resolveObject(Performer p, ObjectTarget target) {
        var value = object(target);
        if (value != null) { p.seenTargets.add(target.layoutIndex()); p.targetStatus="ACTIVE"; }
        else p.targetStatus = p.seenTargets.contains(target.layoutIndex()) ? "DESPAWNED" : "NOT_ACTIVE";
        return value;
    }
    private ObjectInstance object(ObjectTarget target) {
        var manager = owned.getLevelManager().getObjectManager();
        var identity = new com.openggf.level.objects.StageplayObjectDirection.PlacementIdentity(
                source.gameId(), source.zone(), source.act(), target.layoutIndex(), target.objectId(), target.subtype());
        return ObjectDirectionAccess.forManager(manager).findPlaced(identity).orElse(null);
    }

    private boolean waitSatisfied(Performer p) {
        var sprite = p.sprite;
        var expected = p.wait.target().layoutIndex() < 0 ? null : resolveObject(p,p.wait.target());
        return switch (p.wait.condition()) {
            case NONE -> false;
            case ARRIVED -> p.arrived;
            case ON_OBJECT -> sprite.isOnObject() && (p.wait.target().layoutIndex() == -1
                    || expected != null && owned.getLevelManager().getObjectManager().getRidingObject(sprite) == expected);
            case GROUNDED -> !sprite.getAir();
            case AIRBORNE -> sprite.getAir();
            case HURT -> sprite.isHurt();
            case RECOVERED -> !sprite.isHurt() && !sprite.getAir();
            case RING_COLLECTED -> sprite.getRingCount() > p.waitRings;
            case TARGET_AVAILABLE -> expected != null;
        };
    }
    private void observe(Performer p, int frame) {
        int rings = p.sprite.getRingCount(); p.ringDelta = rings - p.rings; p.rings = rings;
        if (p.ringDelta != 0) event(p, frame, "RINGS_CHANGED", Integer.toString(p.ringDelta));
        if (p.hurt != p.sprite.isHurt()) event(p, frame, p.sprite.isHurt() ? "HURT" : "RECOVERED", "native damage state");
        p.hurt = p.sprite.isHurt();
        if (p.onObject != p.sprite.isOnObject()) event(p, frame, p.sprite.isOnObject() ? "BOARDED" : "LEFT_OBJECT", "native solid contact");
        p.onObject = p.sprite.isOnObject();
        if (p.abilityState != p.sprite.getDoubleJumpFlag()) event(p, frame, "ABILITY_STATE", Integer.toString(p.sprite.getDoubleJumpFlag()));
        p.abilityState = p.sprite.getDoubleJumpFlag();
        p.arrived = false;
        if (p.sprite.getDead()) { p.status = PuppetStatus.DEAD; return; }
        if (p.wait != null) { p.status = PuppetStatus.WAITING; }
        if (p.goal == null || p.goal.kind() == PuppetCommandKind.STOP || p.goal.kind() == PuppetCommandKind.RELEASE) {
            if (p.wait == null && p.status != PuppetStatus.TIMED_OUT) p.status = PuppetStatus.IDLE; return;
        }
        if (p.goal.kind() != PuppetCommandKind.MOVE_TO && p.goal.kind() != PuppetCommandKind.FLY_TO
                && p.goal.kind() != PuppetCommandKind.GLIDE_TO) {
            if (p.wait == null) p.status = PuppetStatus.PERFORMING;
            return;
        }
        double[] target = target(p, p.goal);
        double distance = StrictMath.hypot(target[0] - p.sprite.getCentreX(), target[1] - p.sprite.getCentreY());
        p.arrived = (p.goal.target().layoutIndex() == -1 || p.targetStatus.equals("ACTIVE")) && Math.abs(target[0] - p.sprite.getCentreX()) <= 6 && Math.abs(target[1] - p.sprite.getCentreY()) <= 12;
        if (distance < p.best - .5) { p.best = distance; p.lastProgress = frame; }
        if (p.wait == null) p.status = !p.targetStatus.equals("ACTIVE") && p.goal.target().layoutIndex() != -1
                ? PuppetStatus.TARGET_UNAVAILABLE : p.arrived ? PuppetStatus.ARRIVED
                : frame - p.lastProgress >= 120 ? PuppetStatus.BLOCKED : PuppetStatus.MOVING;
    }

    private void event(Performer p, int frame, String kind, String detail) {
        events.add(new LiveEvent(frame, p.actor.id(), p.command == null ? "" : p.command.id(), kind, detail));
    }

    private void follow(Frame authored) {
        CameraKey key = document.camera().getFirst();
        for (var candidate : document.camera()) if (candidate.frame() <= cursor) key = candidate;
        var follow = key.follow();
        if (follow.actors().isEmpty()) { director = boundedCamera(authored.baseCamera()); return; }
        double minX = Double.POSITIVE_INFINITY, maxX = Double.NEGATIVE_INFINITY, minY = minX, maxY = maxX, velocity = 0;
        for (String id : follow.actors()) {
            var p = cast.stream().filter(a -> a.actor.id().equals(id)).findFirst()
                    .orElseThrow(() -> new IllegalArgumentException("Camera target is absent from this shot: " + id));
            minX = Math.min(minX, p.sprite.getCentreX()); maxX = Math.max(maxX, p.sprite.getCentreX());
            minY = Math.min(minY, p.sprite.getCentreY()); maxY = Math.max(maxY, p.sprite.getCentreY());
            velocity += p.sprite.getXSpeed() / 256.0;
        }
        double zoom = authored.baseCamera().zoom();
        double wantedX = (minX + maxX) / 2 - document.width() / 2.0 / zoom + velocity / follow.actors().size() * follow.lookAhead() + follow.offsetX();
        double wantedY = (minY + maxY) / 2 - document.height() / 2.0 / zoom + follow.offsetY();
        // Zoom changes the origin around the same framing centre before follow easing.
        double previousX = director.x() + document.width() / 2.0 / director.zoom() - document.width() / 2.0 / zoom;
        double previousY = director.y() + document.height() / 2.0 / director.zoom() - document.height() / 2.0 / zoom;
        double x = deadZone(previousX, wantedX, follow.deadZoneX(), follow.smoothing());
        double y = deadZone(previousY, wantedY, follow.deadZoneY(), follow.smoothing());
        director = boundedCamera(new CameraPose(x, y, zoom));
    }
    private static double deadZone(double previous, double wanted, double zone, double smoothing) {
        double delta = wanted - previous;
        return Math.abs(delta) <= zone ? previous : previous + (delta - Math.copySign(zone, delta)) * smoothing;
    }

    private Frame sample(Frame authored) {
        var poses = new ArrayList<ActorPose>(); var samples = new ArrayList<PuppetSample>(); var actors = new ArrayList<LiveActor>();
        for (var pose : authored.actors()) {
            var p = cast.stream().filter(a -> a.actor.id().equals(pose.actorId())).findFirst().orElse(null);
            if (p == null) {
                poses.add(pose);
                document.puppets().stream().filter(t -> t.actorId().equals(pose.actorId())).findFirst().ifPresent(t ->
                        samples.add(new PuppetSample(pose.actorId(), "", PuppetStatus.INACTIVE, 0, 0, 0, false, 0, t.collisionPath())));
                continue;
            }
            if (p.posed) {
                poses.add(pose);
                samples.add(new PuppetSample(pose.actorId(), "", PuppetStatus.POSED, 0, 0, 0, false, 0,
                        p.track.collisionPath()));
                continue;
            }
            var sprite = p.sprite;
            poses.add(new ActorPose(p.actor.id(), p.actor.gameId(), p.actor.character(),
                    sprite.getCentreX() + sprite.getXSubpixelRaw() / 65536.0,
                    sprite.getCentreY() + sprite.getYSubpixelRaw() / 65536.0, sprite.getAnimationId(), sprite.getAnimationTick(),
                    sprite.getMappingFrame(), sprite.getRenderHFlip(), pose.visible(), 1, sprite.getRenderVFlip()));
            var controller = sprite.getTailsTailsController();
            var tail = controller == null ? null : controller.presentation();
            samples.add(new PuppetSample(p.actor.id(), p.command == null ? "" : p.command.id(), p.status,
                    sprite.getXSpeed() / 256.0, sprite.getYSpeed() / 256.0, sprite.getGSpeed() / 256.0,
                    sprite.getAir(), sprite.getAngle() & 255, p.track.collisionPath(), tail == null ? null : new PuppetAccessory(tail.mappingFrame(), tail.flipX(), tail.flipY())));
            var riding = owned.getLevelManager().getObjectManager().getRidingObject(sprite);
            actors.add(new LiveActor(p.actor.id(), p.rings, p.ringDelta, sprite.isHurt(), sprite.getDead(), sprite.isOnObject(),
                    riding == null || riding.getSpawn() == null ? -1 : riding.getSpawn().layoutIndex(),
                    reportedAbility(sprite), sprite.getDoubleJumpFlag(), sprite.getDoubleJumpProperty() & 255,
                    sprite.getAnimationId(), sprite.getMappingFrame(), p.targetStatus));
        }
        var nativeObjects = owned.getLevelManager().getObjectManager().getActiveObjects().stream().filter(o -> o.getSpawn() != null)
                .filter(o -> objectCast == null || !objectCast.hiddenWithHolder(o))
                .map(o -> objectCast == null ? new LiveObject(o.getSpawn().layoutIndex(), o.getSpawn().objectId(), o.getSpawn().subtype(), o.getX(), o.getY(), o.getClass().getSimpleName())
                        : objectCast.observation(o)).toList();
        var allObjects = new ArrayList<>(nativeObjects);
        if (objectCast != null) allObjects.addAll(objectCast.visualObservations());
        var registry = com.openggf.level.objects.ObjectDirectionAccess.registry(owned.getLevelManager().getObjectManager());
        for (var spawn : originalObjects) {
            if (allObjects.stream().anyMatch(o -> o.layoutIndex() == spawn.layoutIndex() && o.objectId() == spawn.objectId() && o.subtype() == spawn.subtype())) continue;
            if (objectCast != null && !objectCast.allowsPlacement(spawn)) continue;
            allObjects.add(new LiveObject(spawn.layoutIndex(), spawn.objectId(), spawn.subtype(), spawn.x(), spawn.y(), registry.getPrimaryName(spawn.objectId())));
        }
        var objects = allObjects.stream()
                .sorted(Comparator.comparingInt(LiveObject::layoutIndex).thenComparing(LiveObject::type)
                        .thenComparingInt(LiveObject::x).thenComparingInt(LiveObject::y)).toList();
        var ringManager = owned.getLevelManager().getRingManager();
        var rings = owned.getLevelManager().getCurrentLevel().getRings().stream().map(r -> new LiveRing(r.placementId(), r.x(), r.y(),
                ringManager.isCollected(r), ringManager.getSparkleStartFrame(r))).toList();
        double shakeX = authored.camera().x() - authored.baseCamera().x(), shakeY = authored.camera().y() - authored.baseCamera().y();
        CameraKey key = document.camera().getFirst();
        for (var candidate : document.camera()) if (candidate.frame() <= cursor) key = candidate;
        var anchor = StageplayTimeline.sample(document, start).baseCamera();
        double zoom = authored.baseCamera().zoom();
        // Follow already centres for zoom. Only authored centre movement is an extra pan.
        double panX = key.follow().actors().isEmpty() ? 0 : authored.baseCamera().x()
                + document.width() / 2.0 / zoom - anchor.x() - document.width() / 2.0 / anchor.zoom();
        double panY = key.follow().actors().isEmpty() ? 0 : authored.baseCamera().y()
                + document.height() / 2.0 / zoom - anchor.y() - document.height() / 2.0 / anchor.zoom();
        var base = boundedCamera(new CameraPose(director.x() + panX, director.y() + panY, zoom));
        var camera = presentedCamera(new CameraPose(base.x() + shakeX, base.y() + shakeY, zoom));
        return new Frame(cursor, poses, camera, authored.captions(), source, authored.transition(), base, authored.dialogue(), samples,
                new WorldSample(owned.getLevelManager().getFrameCounter(), owned.getLevelManager().getObjectManager().getVblaCounter(), actors, objects, rings, events));
    }

    private static String reportedAbility(AbstractPlayableSprite sprite) {
        var capability = sprite.getGameRules().playerCapability();
        return switch (sprite.getSecondaryAbility()) {
            case INSTA_SHIELD -> capability.instaShieldEnabled() ? "INSTA_SHIELD" : "NONE";
            case FLY -> capability.tailsFlightEnabled() ? "FLY" : "NONE";
            default -> sprite.getSecondaryAbility().name();
        };
    }

    /** Clamp evaluated framing to loaded level bounds, independently of gameplay-owned arena locks. */
    public CameraPose boundedCamera(CameraPose view) {
        return boundedCamera(view, owned.getLevelManager().getCurrentLevel(), document.width(), document.height());
    }

    /** Resolve the displayed origin while retaining fractional follow and unshaken framing. */
    public CameraPose presentedCamera(CameraPose view) {
        return StageplayWorldPresentation.alignCamera(boundedCamera(view));
    }

    /** The origin {@link #draw} gives the picture; the view itself before a world is resolved. */
    CameraPose pictureCamera(CameraPose view) {
        return owned == null ? view : presentedCamera(view);
    }

    static CameraPose boundedCamera(CameraPose view, Level level, int width, int height) {
        // Preserve the authored coordinate/zoom contract. Only evaluation is clamped;
        // this never rewrites keys, moves the gameplay camera or changes activation.
        new CameraKey(0, view.x(), view.y(), view.zoom(), Interpolation.HOLD);
        return new CameraPose(boundedAxis(view.x(), level.getMinX(), level.getMaxX(), 320, width / view.zoom()),
                boundedAxis(view.y(), level.getMinY(), level.getMaxY(), 224, height / view.zoom()), view.zoom());
    }

    private static double boundedAxis(double value, int min, int max, int nativeExtent, double viewExtent) {
        // ROM maxima are camera origins, not terrain dimensions. Recover the native
        // right/bottom edge before accounting for the directed viewport and zoom.
        // An inverted interval retains Camera's signed-domain lower-only clamp.
        if (max < min) return Math.max(min, value);
        // A view larger than the entire envelope cannot fit; anchor at its minimum.
        double lastOrigin = Math.max(min, (double) max + nativeExtent - viewExtent);
        return Math.clamp(value, min, lastOrigin);
    }

    public void draw(Frame frame) { draw(frame,frame.camera()); }
    public List<StageplayObjectInspection> objectInspection() {
        return objectCast == null ? List.of() : objectCast.inspection();
    }
    StageplayObjectCast.PropPlacement propPlacement(String id) {
        return objectCast == null ? null : objectCast.propPlacement(id);
    }
    public void draw(Frame frame, CameraPose view) {
        draw(frame, view, (x, y, width, height) -> { });
    }
    /** Additional world layers must be drawn before opaque picture resampling, never as UI. */
    public void draw(Frame frame, CameraPose view, StageplayWorldPresentation.WorldDraw worldLayer) {
        if (last != frame || owned == null) throw new IllegalStateException("Resolve the live frame before drawing");
        Objects.requireNonNull(worldLayer);
        view = boundedCamera(view);
        var hidden = cast.stream().map(p -> p.sprite.isHidden()).toList();
        try {
            for (var p : cast) {
                boolean visible = frame.actors().stream().anyMatch(a -> a.actorId().equals(p.actor.id()) && a.visible());
                p.sprite.setHidden(p.sprite.isHidden() || !visible);
            }
            // Native fresh-level palette reveal is load presentation. The shot's authored
            // transitions own its reveal; leave native timers/CRAM publication intact for replay.
            StageplayWorldPresentation.WorldDraw draw = (x, y, width, height) -> {
                        if (owned.getLevelManager().getAnimatedPaletteManager() instanceof com.openggf.game.internal.LevelPaletteFadeOwner fade
                                && fade.presentsLevelFadeFromBlack())
                            com.openggf.graphics.PaletteUploadPresentation.withoutDisplayedFade(EngineServices.current().graphics(), this::drawNativeFrame);
                        else drawNativeFrame();
                        worldLayer.draw(x, y, width, height);
                    };
            presentation.draw(EngineServices.current().graphics(), owned.getLevelManager(),
                    view.x(), view.y(), view.zoom(), document.width(), document.height(), draw);
        } finally {
            for (int i=0; i<cast.size(); i++) cast.get(i).sprite.setHidden(hidden.get(i));
        }
    }

    private void drawNativeFrame() {
        owned.getLevelManager().setClearColor();
        com.openggf.platform.gl.GL.glClear(com.openggf.platform.gl.GL.GL_COLOR_BUFFER_BIT | com.openggf.platform.gl.GL.GL_DEPTH_BUFFER_BIT);
        owned.getLevelManager().drawCinematicWorld(owned.getSpriteManager());
        var graphics = EngineServices.current().graphics();
        graphics.flush();
        if (graphics.getUiRenderPipeline() != null) graphics.getUiRenderPipeline().renderFadePass();
    }

    private Saved capture() {
        return new Saved(owned.getRewindRegistry().capture(), director, cast.stream().map(p -> new Control(p.index, p.previousHeld,
                p.jumpEnd, p.goalStart, p.routeApproach, p.routeReturning, p.deadline, p.waitRings, p.lastProgress, p.rings, p.ringDelta, p.best, p.hoverY,
                p.goal, p.wait, p.command, p.status, p.arrived, p.targetStatus, p.hurt, p.onObject, p.abilityState, Set.copyOf(p.seenTargets), p.posed, p.gesture, p.restoreFacing)).toList(), List.copyOf(events), objectCast == null ? null : objectCast.capture());
    }
    private void restore(Saved saved) {
        owned.getRewindRegistry().restore(saved.world()); director = saved.camera();
        if (objectCast != null) objectCast.restore(saved.objects());
        events.clear(); events.addAll(saved.events());
        for (int i = 0; i < cast.size(); i++) {
            var p = cast.get(i); var s = saved.cast().get(i);
            p.index=s.index(); p.previousHeld=s.previousHeld(); p.jumpEnd=s.jumpEnd(); p.goalStart=s.goalStart(); p.routeApproach=s.routeApproach(); p.routeReturning=s.routeReturning();
            p.deadline=s.deadline(); p.waitRings=s.waitRings(); p.lastProgress=s.lastProgress(); p.rings=s.rings(); p.ringDelta=s.ringDelta();
            p.best=s.best(); p.hoverY=s.hoverY(); p.goal=s.goal(); p.wait=s.waiting(); p.command=s.command(); p.status=s.status(); p.arrived=s.arrived(); p.targetStatus=s.targetStatus(); p.hurt=s.hurt(); p.onObject=s.onObject(); p.abilityState=s.abilityState(); p.seenTargets.clear(); p.seenTargets.addAll(s.seenTargets()); p.posed=s.posed(); p.gesture=s.gesture(); p.restoreFacing=s.restoreFacing();
        }
    }
    private record Saved(CompositeSnapshot world, CameraPose camera, List<Control> cast, List<LiveEvent> events, StageplayObjectCast.Snapshot objects) { }
    private record Control(int index, int previousHeld, int jumpEnd, int goalStart, int routeApproach, boolean routeReturning, int deadline, int waitRings,
                           int lastProgress, int rings, int ringDelta, double best, double hoverY, PuppetCommand goal,
                           PuppetCommand waiting, PuppetCommand command, PuppetStatus status, boolean arrived, String targetStatus, boolean hurt, boolean onObject, int abilityState, Set<Integer> seenTargets, boolean posed, int gesture, int restoreFacing) { }
    private static final class Performer {
        final Actor actor; final PuppetTrack track; final ActorKey anchor; AbstractPlayableSprite sprite;
        final Set<Integer> seenTargets = new HashSet<>();
        int index, previousHeld, jumpEnd, goalStart, routeApproach, deadline, waitRings, lastProgress, rings, ringDelta;
        double best = Double.POSITIVE_INFINITY, hoverY; boolean arrived, hurt, onObject, routeReturning, posed; int abilityState;
        PuppetCommand goal, wait, command; PuppetStatus status = PuppetStatus.IDLE; String targetStatus = "NONE";
        int gesture = -1; // the animation a GESTURE forces, until it is released
        int restoreFacing; // -1/+1: the facing an airborne brake displaced, returned on settling; 0 none
        Performer(Actor actor, PuppetTrack track, ActorKey anchor) { this.actor=actor; this.track=track; this.anchor=anchor; }
    }
    /** Read-only diagnostics for native route qualification and focused authoring checks. */
    public record MotionState(int groundSpeed, int xSpeed, int maxSpeed, boolean skidding,
                              boolean spindash, boolean facingLeft, int angle) { }
    /** The routed performer's native sprite, read-only, for route hosts' observations. */
    public AbstractPlayableSprite routeSprite(String actorId) {
        return cast.stream().filter(p -> p.actor.id().equals(actorId)).findFirst().orElseThrow().sprite;
    }

    public MotionState routeMotionState(String actorId) {
        var sprite=cast.stream().filter(p->p.actor.id().equals(actorId)).findFirst().orElseThrow().sprite;
        return new MotionState(sprite.getGSpeed(),sprite.getXSpeed(),sprite.getMax(),sprite.getSkidding(),
                sprite.getSpindash(),sprite.getDirection()==Direction.LEFT,sprite.getAngle() & 0xFF);
    }

    /** Exact directed-object centre for isolated route qualification, never a native position write. */
    public com.openggf.stageplay.route.StageplayRoutePoint routeObjectPosition(String actorId) {
        return objectCast == null ? null : objectCast.routePosition(actorId, cursor);
    }

    public void reset() { closeOwned(); document=null; start=-1; cursor=-1; last=null; checkpoints.clear(); cast=List.of(); frozenTapes.clear(); }
    private final Map<String, com.openggf.route.InputTape> frozenTapes = new HashMap<>();
    private void closeOwned() {
        if (owned != null) {
            if (SessionManager.getCurrentGameplayMode() == owned) {
                if (objectCast != null) { objectCast.close(); objectCast = null; }
                StageplayNativeCast.releaseLoadedTeam(owned);
                owned.getWorldSession().getGameModule().resetModuleScopedState();
                SessionManager.closeGameplaySession();
            }
            owned=null;
            originalObjects=List.of();
        }
    }
    @Override public void close() { if (!closed) { try { reset(); } finally { presentation.close(); closed=true; } } }
}
