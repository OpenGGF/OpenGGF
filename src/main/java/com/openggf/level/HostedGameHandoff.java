package com.openggf.level;

import com.openggf.audio.AudioManagerInternalAccess;
import com.openggf.audio.AudioManagerInternalAccess.DriverPreparation;
import com.openggf.audio.AudioManagerInternalAccess.PreparedDriver;
import com.openggf.audio.GameSound;
import com.openggf.data.Rom;
import com.openggf.game.CharacterKey;
import com.openggf.game.Game;
import com.openggf.game.GameDataSource;
import com.openggf.game.GameId;
import com.openggf.game.GameModule;
import com.openggf.game.GameModuleRegistry;
import com.openggf.game.GameServices;
import com.openggf.game.ObjectArtOverlayProvider;
import com.openggf.game.ShieldType;
import com.openggf.game.StockGameDataSources;
import com.openggf.game.internal.CarriedPlainShieldArt;
import com.openggf.game.internal.CarriedShieldAnimation;
import com.openggf.game.patch.GameplayLaunchRequest;
import com.openggf.game.patch.ModuleResolutionService;
import com.openggf.game.save.SaveSessionContext;
import com.openggf.game.save.SelectedTeam;
import com.openggf.game.session.EngineServices;
import com.openggf.game.session.GameplayModeContext;
import com.openggf.game.session.GameplayRunRouting;
import com.openggf.game.session.SessionManager;
import com.openggf.game.session.WorldSession;
import com.openggf.game.timing.LoadTimeSimulationMode;
import com.openggf.game.timing.ProfiledLoadTimeManifest;
import com.openggf.graphics.PreparedLevelGraphics;
import com.openggf.level.objects.ObjectArtKeys;
import com.openggf.level.objects.ObjectManagerInternalAccess;
import com.openggf.level.objects.ObjectSpriteSheet;
import com.openggf.level.objects.PowerUpSheet;
import com.openggf.level.render.ScenePresentationPass;
import com.openggf.level.resources.PreparableLevelLoader;
import com.openggf.level.resources.PreparedLevelBuild;
import com.openggf.physics.Direction;
import com.openggf.sprites.NativePositionOps;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.sprites.playable.CrossingMoves;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** A private cartridge build, reserved by a hosted run and published between world iterations. */
public final class HostedGameHandoff {
    private final GameId destination;
    private final LevelRunway.Encounter arrival;
    private final int apparentAct;
    private final String character;
    private final Consumer<WorldSession> prepareInput;
    private DriverPreparation driver;
    private CompletableFuture<Prepared> build;
    private Prepared sampled;
    private PreparedDriver sound;
    private CompletableFuture<Supplier<PreparedDriver>> replacement;
    private boolean resumeAtStride;
    private boolean audioPublished;
    private ObjectSpriteSheet shieldArt;
    private RunwayActor actor;
    private java.util.Map<GameSound, Integer> movesSounds = java.util.Map.of();
    private boolean reserved;
    private volatile boolean installing;
    private int departureX;
    private boolean presentationReady;
    private record Stride(int mapping, int index, int remaining, int shield,
                          CarriedShieldAnimation.Cursor cursor) { }
    private final java.util.Set<Stride> observed = new java.util.HashSet<>();
    private Stride departure;
    private static final int MAX_FORWARD_TICKS_WITHOUT_STRIDE = 3 * 60;
    private int forwardTicksWithoutStride;
    // Observe the first recurring running stride. Its fractions belong
    // only to the flat landing of an accepted transfer. Never write them
    // to the outgoing actor, even if the host declines a thousand laps.
    private record Release(int fractionX, int fractionY, short speed, int bias) {
        int nextX() { return (fractionX + (speed << 8)) & 0xffff; }
    }
    private Release release;
    private Release reservedRelease;
    private int animation;
    private ShieldType observedShield;
    private volatile boolean retired;

    record Entry(GameModule module, GameDataSource source, Game game, PreparedLevelBuild level) { }

    @FunctionalInterface
    private interface SoundFactory {
        Supplier<PreparedDriver> build(DriverPreparation output);
    }

    private record Prepared(Entry entry, SoundFactory soundFactory, Supplier<PreparedDriver> bindAudio,
                            Runnable publishSource,
                            Runnable installMap, SessionManager.PreparedGameplay session,
                            PreparedLevelGraphics graphics, RunwayApproach approach) { }

    public record Entrance(int zone, int act, int centreX, int centreY, int music, int apparentAct, int leadIn) {
        LevelRunway.Encounter arrival() {
            return new LevelRunway.Encounter(zone, act, centreX, centreY, music, leadIn);
        }
    }

    /**
     * First execution links lambdas, concat sites and method handles which
     * class initialisation alone misses. Do this while the scene still owns
     * the screen. A worker-triggered metadata GC stops the frame thread too.
     */
    public static int prepareRoute(java.util.Map<GameId, Entrance> games, String character) {
        if (games.isEmpty()) {
            // No route hint. Preserve the ordinary asynchronous strip warm-up.
            LevelLoadPreparer.submit(() -> {
                linkRunwayTypes();
                return null;
            }).exceptionally(error -> {
                LevelManager.LOGGER.log(java.util.logging.Level.WARNING, "Could not prepare runway types", error);
                return null;
            });
            return 0;
        }
        int prepared = 0;
        // Keep verification, snapshot readers and all per-ROM caches local.
        var images = com.openggf.data.RomImageCatalogue.forCurrentWorkingDirectory(GameServices.configuration());
        for (GameId game : games.keySet()) {
            var module = GameModuleRegistry.createStockModule(game);
            module.createObjectRegistry().reportCoverage(List.of());
            if (module instanceof com.openggf.level.resources.HostedEntryLinkage.Contributor types) {
                types.linkHostedEntryTypes();
            }
            var identity = game.romGame().identity();
            if (images.resolve(identity).isEmpty()) continue;
            try (var rom = Rom.fromReader(images.open(identity), game.code())) {
                rehearseEntry(module, rom, games.get(game), character);
                prepared++;
            } catch (Exception failure) {
                throw new IllegalStateException("Could not preflight hosted entrance for " + game.code(), failure);
            }
        }
        linkRunwayTypes();
        linkEntryTypes();
        com.openggf.level.resources.HostedEntryLinkage.prepare(
                com.openggf.LevelFrameStep.class, LevelScrollPresentation.class, RunwayApproach.class,
                com.openggf.level.render.SpritePresentationRenderer.class,
                com.openggf.level.objects.ObjectAnimationState.class,
                com.openggf.level.objects.ObjectDirectionAccess.class,
                com.openggf.physics.ObjectTerrainUtils.class, com.openggf.physics.TrigLookupTable.class,
                com.openggf.game.mutators.LivePresentationRuntime.class,
                com.openggf.data.RomImageCatalogue.class);
        return prepared;
    }

    // No installed session, live graphics, shared reader, sequencer or output device.
    private static void rehearseEntry(GameModule module, Rom rom, Entrance entrance, String character)
            throws Exception {
        var source = StockGameDataSources.pinned(rom, module);
        var game = module.createGame(source);
        if (!(game instanceof PreparableLevelLoader loader)) {
            throw new IllegalStateException("Destination has no prepared loader");
        }
        var zones = module.getZoneRegistry();
        if (entrance.zone() >= zones.getZoneCount()) {
            throw new IllegalArgumentException("Unknown route zone " + entrance.zone());
        }
        var acts = zones.getLevelDataForZone(entrance.zone());
        if (entrance.act() >= acts.size()) {
            throw new IllegalArgumentException("Unknown route act " + entrance.act() + " in zone " + entrance.zone());
        }
        int index = acts.get(entrance.act()).levelIndex();
        var level = loader.buildHostedEntry(index, character, PreparableLevelLoader.EntryUse.SETUP);
        if (level == null || level.levelIndex() != index) {
            throw new IllegalStateException("Route setup requires a matching level build");
        }
        var team = new SelectedTeam(character, List.of());
        var save = SaveSessionContext.noSave(module.getGameCode(), team, entrance.zone(), entrance.act());
        var current = SessionManager.getCurrentWorldSession();
        var timing = current == null ? LoadTimeSimulationMode.NONE : current.loadTimeSimulationMode();
        var policy = com.openggf.game.session.GameplayRunPolicy.isolatedAct().withoutZoneIntros();
        var banks = new PreparedLevelGraphics.Reservation(EngineServices.current().graphics());
        // Reading the ROM alone leaves the player, object list, animated art and
        // initial draw callbacks unlinked. Use the same unpublished assembly as
        // the worker. No live input, GL transfer, activation or level tick.
        ProfiledLoadTimeManifest.withPrivateResources(() -> banks.prepareWorld(graphics -> {
            try (var world = new SessionManager.PreparedGameplay(module, module, source, save, timing)) {
                return world.assemble(policy, mode -> {
                    var entry = new Entry(module, source, game, level);
                    assembleTerrain(mode, entry, entrance.arrival(), entrance.apparentAct());
                    graphics.rehearseSpriteTable(() -> prepareSprites(mode));
                    var registry = module.createObjectRegistry();
                    if (registry instanceof com.openggf.level.objects.MutatorPlacementClassifier placements) {
                        var spawn = placements.supplyMonitor(0, 0, com.openggf.game.mutators.MonitorContent.RINGS);
                        if (spawn != null) {
                            com.openggf.level.objects.ObjectConstructionContext.withProbeConstruction(() -> registry.create(spawn));
                        }
                    }
                    rehearseAudio(module, game, rom, entrance.music());
                    return null;
                });
            } finally {
                graphics.discard();
            }
        }));
    }

    private static void rehearseAudio(GameModule module, Game game, Rom rom, int music) {
        var audio = AudioManagerInternalAccess.createDeviceFreePresentation();
        try {
            var profile = module.getAudioProfile();
            var rules = module.getPolicies().audio();
            var plan = AudioManagerInternalAccess.prepareHandoff(audio, LevelRunway.DISSOLVE_FRAMES);
            try (var driver = plan.build(profile.createSmpsLoader(rom), profile, rules, music).get()) {
                if (!driver.tryInstall(() -> AudioManagerInternalAccess.installMatchedSource(audio, rom, profile, rules))) {
                    throw new IllegalStateException("Private audio output changed during setup");
                }
                // Exercise the actual native mailboxes and their first two
                // packets. A silent simulation returns before either request
                // reaches the driver. Keep both clocks on this private sink.
                audio.setSoundMap(game.getSoundMap());
                audio.beginGameplayAudioFrame(1);
                if (music >= 0) audio.playMusic(music);
                audio.presentFrame(com.openggf.audio.presentation.PresentationMode.FORWARD);
                audio.beginGameplayAudioFrame(2);
                audio.playSfx(com.openggf.audio.GameSound.RING);
                audio.presentFrame(com.openggf.audio.presentation.PresentationMode.FORWARD);
            }
        } finally {
            audio.destroy();
        }
    }

    private static void prepareSprites(GameplayModeContext mode) {
        mode.getLevelManager().spritePresentationRenderer().prepareSpritePresentation(mode.getSpriteManager());
    }

    private static void linkRunwayTypes() {
        com.openggf.level.resources.HostedEntryLinkage.prepare(
                LevelRunway.class, RunwayActor.class, HostedGameHandoff.class,
                ScenePresentationPass.HudScope.class,
                RunwayStop.class, RunwayStopRunner.class, RunwayLedge.class, RunwaySupport.class,
                com.openggf.sprites.playable.PlayablePuppet.class,
                com.openggf.sprites.playable.PlayableRuntimeContext.class,
                com.openggf.game.mutation.MutationBatch.class,
                com.openggf.level.render.PlaneRasterizer.class,
                com.openggf.level.render.DynamicPatternBank.class,
                com.openggf.level.render.SpriteMappingRasterizer.class);
    }

    private static void linkEntryTypes() {
        com.openggf.level.resources.HostedEntryLinkage.prepare(
                Carry.class, RunwayApproach.View.class, LevelRunway.Arrival.class,
                LevelFrameRuntimeAccess.RunwayJoin.class,
                com.openggf.game.internal.DynamicWaterMotionPolicy.class,
                com.openggf.game.internal.HostedSuperForm.class,
                com.openggf.game.internal.CameraMinimumYPolicy.class,
                com.openggf.physics.CollisionSystemInternalAccess.class,
                com.openggf.game.palette.PaletteWrite.class,
                com.openggf.game.palette.PaletteSurface.class,
                com.openggf.graphics.TilemapGpuRendererInternalAccess.BackgroundProjection.class,
                com.openggf.level.objects.ObjectPlayerQuery.class,
                com.openggf.level.objects.TouchListedBeforeRangeTail.class,
                com.openggf.util.LazyMappingHolder.class,
                // The first native mailbox dispatch also links the command
                // transaction and its outcomes. No request is issued here.
                com.openggf.audio.presentation.AudioPresentationCommandResolver.class,
                com.openggf.audio.presentation.AudioPresentationSourceFactory.class,
                com.openggf.audio.rewind.AudioCommandTimeline.class,
                com.openggf.audio.session.SmpsFadeOutEffects.class,
                com.openggf.game.render.SpecialRenderEffectContext.class,
                com.openggf.sprites.playable.PlayableSpriteInternalAccess.class,
                CrossingMoves.class,
                com.openggf.sprites.playable.PlayableSpriteInternalAccess.DetachedAnimation.class,
                com.openggf.sprites.playable.NativePlayableRoutine.class,
                com.openggf.game.profiles.touchresponse.TouchResponseProfileMapper.class,
                com.openggf.game.mutators.MonitorContent.class);
    }

    HostedGameHandoff(GameId destination, LevelRunway.Encounter arrival, int apparentAct, String character,
                      Consumer<WorldSession> prepareInput) {
        this.destination = destination;
        this.arrival = arrival;
        this.apparentAct = apparentAct;
        this.character = character;
        this.prepareInput = prepareInput;
    }

    private CompletableFuture<Prepared> submit(DriverPreparation audio) {
        var services = EngineServices.current();
        var banks = new PreparedLevelGraphics.Reservation(services.graphics());
        var world = GameServices.level().getWorldSession();
        var timing = world.loadTimeSimulationMode();
        var carrySceneRun = GameplayRunRouting.carrySceneRun(world);
        var policy = GameServices.level().runPolicy();
        var resolver = services.moduleResolutionService();
        String activeGame = GameServices.module().getGameCode();
        Rom current = services.roms().loadedRom();
        var shield = copyPlainShield(GameServices.module().getObjectArtProvider().getSheet(ObjectArtKeys.SHIELD));
        shieldArt = shield;
        var colours = new Palette();
        if (shield != null) {
            colours.mergeColorsFrom(GameServices.level().getCurrentLevel().getPalette(shield.getPaletteIndex()),
                    0, Palette.PALETTE_SIZE - 1);
        }
        return LevelLoadPreparer.submit(() -> banks.prepareWorld(graphics -> {
            if (retired) throw new java.util.concurrent.CancellationException();
            // The deterministic launch reads the installed built-ins only. Construct
            // and sort its resolution context with the module on the worker.
            var launch = resolver.prepareLaunch(ModuleResolutionService.LaunchPolicy.DETERMINISTIC);
            var rom = services.roms().prepareCartridge(activeGame, current, destination.code());
            var root = GameModuleRegistry.createStockModule(destination);
            var source = StockGameDataSources.pinned(rom, root);
            var module = resolver.resolveForLaunch(launch, root,
                    new GameplayLaunchRequest(destination.code(), character, List.of()));
            if (!module.getStockRunCharacters().contains(character)) {
                throw new IllegalArgumentException("Unsupported stock run character");
            }
            var team = new SelectedTeam(character, List.of());
            var save = SaveSessionContext.noSave(destination.code(), team, arrival.zone(), arrival.act());
            var session = new SessionManager.PreparedGameplay(root, module, source, save, timing);
            return session.assemble(policy, mode -> {
                carrySceneRun.accept(mode.getWorldSession());
                prepareInput.accept(mode.getWorldSession());
                return prepare(mode, session, rom, audio, shield, colours, graphics);
            });
        }));
    }

    private static ObjectSpriteSheet copyPlainShield(ObjectSpriteSheet source) {
        if (source == null) return null;
        var patterns = new Pattern[source.getPatterns().length];
        for (int i = 0; i < patterns.length; i++) {
            patterns[i] = new Pattern();
            patterns[i].copyFrom(source.getPatterns()[i]);
        }
        var frames = new java.util.ArrayList<com.openggf.level.render.SpriteMappingFrame>(source.getFrameCount());
        for (int i = 0; i < source.getFrameCount(); i++) frames.add(source.getFrame(i));
        if (source instanceof PowerUpSheet shield) {
            return new PowerUpSheet(patterns, frames, shield);
        }
        return new ObjectSpriteSheet(patterns, frames, source.getPaletteIndex(), source.getFrameDelay());
    }

    private static void assembleTerrain(GameplayModeContext mode, Entry entry,
                                        LevelRunway.Encounter arrival, int apparentAct) {
        var manager = mode.getLevelManager();
        manager.preparedLoads.assembleHostedEntry(manager, entry, arrival);
        LevelFrameRuntimeAccess.prepareEncounterEntry(manager, apparentAct, arrival.centreX(), arrival.centreY());
        if (entry.module().getPhysicsProvider() instanceof com.openggf.game.internal.NativePlayerSpeedPolicy speeds) {
            // Link the stock player's type dispatch against the real private
            // roster. Querying eligibility advances no movement or clocks.
            speeds.supports(manager.camera.getFocusedSprite(), mode.getWorldSession());
        }
        manager.consumePendingInitialProcessSpritesPass();
        // An entry script can queue art and layout writes on that pass.
        // Commit them before staging either plane. Leaving them for the
        // first column would invalidate its already uploaded pattern lookup.
        manager.flushQueuedLayoutMutations();
        manager.ensureForegroundTilemapData();
        manager.ensureBackgroundTilemapData();
        manager.tilemapManager.ensurePatternLookupData();
    }

    private Prepared prepare(GameplayModeContext mode, SessionManager.PreparedGameplay session, Rom rom,
                             DriverPreparation audio,
                             ObjectSpriteSheet shield, Palette colours,
                             PreparedLevelGraphics graphics) throws Exception {
        linkEntryTypes();
        var module = mode.getWorldSession().getGameModule();
        var source = mode.getWorldSession().getDataSource();
        var game = module.createGame(source);
        if (!(game instanceof PreparableLevelLoader loader)) {
            throw new IllegalStateException("Destination has no prepared loader");
        }
        int index = module.getZoneRegistry().getLevelDataForZone(arrival.zone()).get(arrival.act()).levelIndex();
        if (retired) throw new java.util.concurrent.CancellationException();
        var level = loader.buildHostedEntry(index, character, PreparableLevelLoader.EntryUse.PLAY);
        if (level == null || level.levelIndex() != index) {
            throw new IllegalStateException("Encounter requires a matching build");
        }
        if (shield != null && ObjectArtOverlayProvider.owner(module.getObjectArtProvider())
                instanceof CarriedPlainShieldArt receiver) {
            // The outgoing actor still addresses source palette slots. Only the
            // receiving copy may be remapped to the new player line.
            receiver.acceptPlainShield(copyPlainShield(shield), colours, level.level().getPalette(shield.getPaletteIndex()));
        }
        var profile = module.getAudioProfile();
        var rules = module.getPolicies().audio();
        var soundMap = game.getSoundMap();
        Runnable publishSource = () -> AudioManagerInternalAccess.installMatchedSource(
                GameServices.audio(), rom, profile, rules);
        Runnable installMap = () -> {
            var manager = GameServices.audio();
            manager.setSoundMap(soundMap);
            manager.resetRingSound();
        };
        var entry = new Entry(module, source, game, level);
        assembleTerrain(mode, entry, arrival, apparentAct);
        var approach = new RunwayApproach(mode.getLevelManager(), arrival);
        // A retry can run outside the scoped world. Keep the exact profile and
        // rules that will be published, including any cartridge-specific resources.
        SoundFactory factory = output -> output.build(profile.createSmpsLoader(rom), profile, rules, arrival.musicId());
        return new Prepared(entry, factory, factory.build(audio), publishSource, installMap, session, graphics, approach);
    }

    void retire() {
        if (retired) return;
        retired = true;
        if (sound != null) sound.close();
        if (build == null || installing) return;
        if (sampled != null) sampled.graphics().discard();
        // A running decode may finish. Its private world and prepared graphics still
        // need retiring, so cancelling the future and dropping its eventual result is unsafe.
        build.thenAccept(prepared -> {
            try {
                if (!installing) prepared.graphics().discard();
            } finally {
                prepared.session().close();
            }
        });
    }

    PreparedLevelBuild sample() {
        if (replacement != null) {
            if (!replacement.isDone()) return null;
            sound = replacement.join().get();
            replacement = null;
        }
        if (presentationReady) return sampled.entry().level();
        if (build != null && !build.isDone()) return null;
        long start = System.nanoTime();
        String section = stage();
        GameServices.profiler().recordSectionTime(section, System.nanoTime() - start);
        return presentationReady ? sampled.entry().level() : null;
    }

    private String stage() {
        // The host accepts a request while opening the floor. Each subsequent
        // admission performs one owner-thread operation, even if the worker
        // is already free. A replaced request can retire before submission.
        if (build == null) {
            if (driver == null) {
                driver = AudioManagerInternalAccess.prepareHandoff(EngineServices.current().audio(),
                        LevelRunway.DISSOLVE_FRAMES);
                return "level.runway.stage.output";
            }
            build = submit(driver);
            driver = null;
            return "level.runway.stage.submit";
        }
        if (sampled == null) {
            sampled = build.getNow(null);
            if (sampled == null) return "level.runway.stage.waiting";
            sound = sampled.bindAudio().get();
            return "level.runway.stage.audio";
        }
        var liveGraphics = GameServices.graphics();
        if (actor == null && liveGraphics.isGlInitialized() && !liveGraphics.isHeadlessMode()) {
            // Snapshot the outgoing art only on its owner thread. Keep this
            // off the frame which stitched the original arena's terrain.
            actor = new RunwayActor(GameServices.level(), shieldArt);
            return "level.runway.stage.actor";
        }
        var graphics = sampled.graphics();
        var approach = sampled.approach();
        if (!graphics.columnsReady()) {
            var transfer = approach.stageArt(graphics);
            if (transfer != PreparedLevelGraphics.Transfer.COMPLETE) return transfer.section;
            if (!approach.complete()) {
                sampled.session().preparePresentation(mode -> approach.stage(graphics));
                return "level.runway.stage.foreground_column";
            }
            // A hidden or throttled renderer may have submitted no source picture yet.
            // Fence only after the real output format and retained planes have been used.
            if (actor != null && !GameServices.level().spritePresentationRenderer().hasRunwayStrip()) {
                return "level.runway.stage.waiting";
            }
            // Resolve native producers separately from the last transfer.
            // Rebuild with the carried pose and camera at publication.
            sampled.session().preparePresentation(mode -> graphics.prepareSpriteTable(() -> prepareSprites(mode)));
            return "level.runway.stage.sprites";
        }
        presentationReady = graphics.ready();
        return "level.runway.stage.fence";
    }

    // The first runway tick already rebuilds the outgoing floor. Start
    // capturing its scroll once the destination starts staging. Every
    // sample needed at publication will be from the latest displayed tick.
    boolean retainingStrip() { return actor != null; }

    com.openggf.level.render.ZonePictureSource.Picture outgoingActor() {
        return actor == null ? null : actor.visible().pixels();
    }

    boolean canDepart(AbstractPlayableSprite player, boolean ready) {
        // Observe the cycle during loading too. Only spend the extra wait
        // once the host can actually leave, outside any supply room.
        if (departureStride(player)) {
            forwardTicksWithoutStride = 0;
            return ready;
        }
        if (!ready || player.getXSpeed() <= 0) return false;

        // Jumps, rolls and long shield scripts can prevent a repeat forever.
        // After three seconds of forward motion offer the live pose instead.
        forwardTicksWithoutStride = Math.min(forwardTicksWithoutStride + 1, MAX_FORWARD_TICKS_WITHOUT_STRIDE);
        return forwardTicksWithoutStride == MAX_FORWARD_TICKS_WITHOUT_STRIDE;
    }

    /**
     * Observe a complete cycle before picking a departure pose. When speed
     * first reaches its cap the player can still be displaying a walking
     * frame until its timer expires. That frame may never recur. The shield
     * has an independent script, so include its cursor and remaining hold.
     * The final input after reservation still belongs to the running player.
     */
    boolean departureStride(AbstractPlayableSprite player) {
        var power = player.getShieldObject();
        var cursor = power instanceof CarriedShieldAnimation animated ? animated.shieldCursor() : null;
        // The script for a shield with its own animation advances independently
        // of the plain shield. Only its own cursor determines a repeated stride.
        int shield = cursor == null ? ObjectManagerInternalAccess.plainShieldTick(power) : -1;
        var track = GameServices.level().runway;
        boolean undulating = track.bank != null && !track.bank.isFlat();
        // Sonic_MoveRight (s2.asm:36945-36961) and sub_11482 (sonic3k.asm:22893-22911)
        // preserve speed above the running cap. A Spin Dash jump can land
        // faster and stay there indefinitely while Right is held.
        //
        // A natural dip temporarily changes both velocity components.
        // Dropping the cursor at each lip would prevent a complete stride.
        boolean advancing = !player.getAir() && !player.getRolling() && player.getGSpeed() > 0
                && (undulating ? player.isRightPressed() && !player.isLeftPressed()
                : player.getGSpeed() >= player.getMax() && player.getXSpeed() == player.getGSpeed()
                    && player.getYSpeed() == 0 && player.getAngle() == 0);
        if (!advancing || shield == 0 || animation != player.getAnimationId() || observedShield != player.getShieldType()) {
            observed.clear();
            departure = null;
            release = null;
            animation = player.getAnimationId();
            observedShield = player.getShieldType();
        }
        if (!advancing || player.getGSpeed() < player.getMax() || shield == 0
                || undulating && !track.bank.canDepart(
                        player.getCentreX() - track.foregroundStrip().recipe().left(), player)) return false;
        var pose = new Stride(player.getMappingFrame(), player.getAnimationFrameIndex(),
                player.getAnimationTick(), shield, cursor);
        if (departure != null && !departure.equals(pose)) return false;
        if (departure == null) {
            if (observed.add(pose)) return false;
            departure = pose;
            observed.clear();
            if (undulating) {
                release = new Release(player.getXSubpixelRaw(), player.getYSubpixelRaw(), player.getMax(),
                        player.getCentreY() - GameServices.camera().getY());
            }
        }
        return true;
    }

    boolean reserve(GameId game, LevelRunway.Encounter target, int apparent) {
        if (sampled == null || reserved || destination != game || !target.equals(arrival) || apparentAct != apparent) {
            return false;
        }
        reserved = true;
        markDeparture();
        return true;
    }

    private void markDeparture() {
        var level = GameServices.level();
        // Only a matched stride can use its saved flat landing. Freeze
        // that choice before sampling the final outgoing input.
        reservedRelease = forwardTicksWithoutStride == 0 ? release : null;
        departureX = level.camera.getX() + level.runway.distance();
    }

    // The host can reserve before the last native input. Inspect the
    // outgoing pose at publication so a jump, roll or brake made on
    // that step keeps its own velocity and both fractions.
    private Release landingAfterInput(AbstractPlayableSprite player) {
        return !player.getAir() && !player.getRolling() && !player.isJumping()
                && player.isRightPressed() && !player.isLeftPressed() && player.getGSpeed() > 0
                ? reservedRelease : null;
    }

    /** The host already accepted this transfer. Recheck departure after output changes. */
    void resumeReservation() {
        if (resumeAtStride) {
            markDeparture();
            resumeAtStride = false;
        }
    }

    private void replaceSound() {
        sound.close();
        sound = null;
        resumeAtStride = true;
        var plan = AudioManagerInternalAccess.prepareHandoff(GameServices.audio(), LevelRunway.DISSOLVE_FRAMES);
        var factory = sampled.soundFactory();
        replacement = LevelLoadPreparer.submit(() -> factory.build(plan));
    }

    public static HostedGameHandoff pending(LevelManager level) {
        if (level == null || level.runway == null) return null;
        var change = level.runway.gameChange();
        return change != null && !change.retired && change.reserved && !change.resumeAtStride ? change : null;
    }

    public int entranceX() { return arrival.centreX(); }
    public int entranceY() { return arrival.centreY(); }

    /** Validate the output under the host's fault boundary, before moving any world resources. */
    public void publishAudio() {
        if (pending(GameServices.level()) != this) throw new IllegalStateException("Unreserved cartridge change");
        var audio = GameServices.audio();
        var missing = new java.util.EnumMap<GameSound, Integer>(GameSound.class);
        if (audio.getAudioProfile() != null) missing.putAll(audio.getAudioProfile().getSoundMap());
        missing.keySet().removeAll(sampled.entry().module().getAudioProfile().getSoundMap().keySet());
        var keep = AudioManagerInternalAccess.keepDepartingEffects(audio);
        audioPublished = sound.tryInstall(sampled.publishSource());
        if (!audioPublished) {
            replaceSound();
        } else if (!missing.isEmpty()) {
            keep.run();
            movesSounds = missing;
        }
    }

    /** No sprites, native services, event routines or palette owners survive the change. */
    public boolean install(Consumer<GameplayModeContext> publish) {
        if (!audioPublished) return false;
        var previous = GameServices.level();
        if (pending(previous) != this) throw new IllegalStateException("Unreserved cartridge change");
        boolean worldInstalled = false;
        ScenePresentationPass terrain = null;
        try {
            installing = true;
            sampled.graphics().claim();
            var carry = Carry.from(previous, departureX);
            var moves = departingMoves(previous);
            var landing = landingAfterInput(previous.camera.getFocusedSprite());
            if (actor != null) sampled.approach().retainBank(previous.runway);
            if (actor != null) actor.capture(previous);
            terrain = new ScenePresentationPass();
            previous.spritePresentationRenderer().moveRunwayTerrainTo(terrain);
            var services = EngineServices.current();
            var mode = sampled.session().install(previous.getWorldSession());
            // From here the destination owns its resources, even if a live
            // callback fails. Adopt all staged graphics before invoking one.
            worldInstalled = true;
            var level = mode.getLevelManager();
            LevelPreparedLoads.installHostedGraphics(level, sampled.graphics());
            services.roms().setRom(sampled.entry().source().rom().orElseThrow());
            publish.accept(mode);
            sampled.installMap().run();
            level.audioManager.setSpeedShoes(false);
            level.audioManager.playMusic(arrival.musicId());
            LevelPreparedLoads.publishHostedEntry(level);
            var approach = sampled.approach();
            approach.transferAfterTargetInit();
            carry.apply(level, approach, landing);
            giveMoves(level, moves, approach.joinX);
            if (actor != null) {
                actor.rebase(level.camera.getFocusedSprite());
                approach.actor = actor;
            }
            level.recomputeParallaxOnlyForCurrentFrame();
            level.spritePresentationRenderer().takeRunwayTerrainFrom(terrain);
            level.runway.finishTrack(arrival.centreX(), arrival.centreY());
            return true;
        } finally {
            installing = false;
            if (!worldInstalled) {
                sampled.graphics().discard();
                sampled.session().close();
            }
            if (terrain != null) terrain.cleanup();
        }
    }

    /** Every character keeps its own copy until it passes the bar itself. */
    private java.util.Map<CharacterKey, CrossingMoves> departingMoves(LevelManager level) {
        var moves = new java.util.HashMap<CharacterKey, CrossingMoves>();
        if (GameServices.module().getGameId() == destination) return moves;
        for (var sprite : level.spriteManager.getAllSprites()) {
            if (sprite instanceof AbstractPlayableSprite player) {
                moves.put(player.characterKey(), CrossingMoves.of(player, movesSounds));
            }
        }
        return moves;
    }

    private static void giveMoves(LevelManager level, java.util.Map<CharacterKey, CrossingMoves> departing, int bar) {
        for (var sprite : level.spriteManager.getAllSprites()) {
            if (sprite instanceof AbstractPlayableSprite player) {
                var moves = departing.get(player.characterKey());
                if (moves != null) moves.give(player, bar);
            }
        }
    }

    private record Carry(int screenX, int screenY, int subX, int subY, short groundSpeed, short speedX, short speedY,
                         boolean airborne, boolean jumping, boolean rolling, boolean underwater, Direction direction,
                         int rings, ShieldType shield, int doubleJump, byte doubleJumpTime,
                         CarriedShieldAnimation.Cursor shieldCursor, int heightAboveFloor, int motion, int period) {
        static Carry from(LevelManager level, int departureX) {
            var camera = level.camera;
            var player = camera.getFocusedSprite();
            return new Carry(player.getCentreX() - camera.getX(), player.getCentreY() - camera.getY(),
                    player.getXSubpixelRaw(), player.getYSubpixelRaw(), player.getGSpeed(),
                    player.getXSpeed(), player.getYSpeed(), player.getAir(), player.isJumping(), player.getRolling(),
                    player.isInWater(), player.getDirection(),
                    player.getRingCount(), player.getShieldType(),
                    player.getDoubleJumpFlag(), player.getDoubleJumpProperty(),
                    player.getShieldObject() instanceof CarriedShieldAnimation animated ? animated.shieldCursor() : null,
                    level.runway.standingFloor() - player.getCentreY(), camera.getX() + level.runway.distance() - departureX,
                    level.runway.sourcePeriod());
        }

        void apply(LevelManager level, RunwayApproach approach, Release release) {
            var camera = level.camera;
            var player = camera.getFocusedSprite();
            player.setRolling(rolling);
            player.setAir(airborne);
            player.setJumping(jumping);
            // A flight continues, and a used double jump stays used until the landing.
            player.setDoubleJumpFlag(doubleJump);
            player.setDoubleJumpProperty(doubleJumpTime);
            player.setDirection(direction);
            int y = approach.floorY - heightAboveFloor;
            // Banks like Lava Reef need not contain a long straight.
            // Only the new world's decoded landing may define flat motion.
            if (release != null && !approach.onFlatLanding(screenX, player.getXRadius(), release.speed())) {
                release = null;
            }
            int fraction = release == null ? subX : release.nextX();
            short vx = release == null ? speedX : release.speed();
            int nextStride = (fraction + (vx << 8)) >> 16;
            // In flight the camera follows a window around its bias. Centring
            // that window on the distant floor forces a fast scroll on the
            // first destination tick, even with perfectly continuous velocity.
            int bias = airborne ? screenY : screenY + heightAboveFloor - player.getStandYRadius() - 1;
            if (release != null) bias = release.bias();
            approach.start(y - screenY, screenY + heightAboveFloor, motion, nextStride, period, bias);
            NativePositionOps.writeXPosResetSubpixel(player, camera.getX() + screenX);
            NativePositionOps.writeYPosResetSubpixel(player, y);
            player.setSubpixelRaw(fraction, release == null ? subY : release.fractionY());
            player.setGSpeed(release == null ? groundSpeed : release.speed());
            player.setXSpeed(vx);
            player.setYSpeed(release == null ? speedY : (short) 0);
            // Continuing under water is not a new splash. Re-entering
            // would halve X speed and quarter Y speed on the next tick.
            int zone = level.getFeatureZoneId(), act = level.getFeatureActId();
            if (underwater && level.waterSystem.hasWater(zone, act)
                    && y > level.waterSystem.getGameplayWaterLevelY(zone, act)) {
                player.setInWater(true);
            }
            player.setRingCount(rings);
            player.forceAnimationRestart();
            player.getAnimationManager().update(level.frameCounter);
            if (shield != null) {
                player.giveShield(player.getGameRules().playerCapability().elementalShieldsEnabled()
                        ? shield : ShieldType.BASIC);
                if (shieldCursor != null && player.getShieldType() == shield
                        && player.getShieldObject() instanceof CarriedShieldAnimation animated) {
                    animated.resumeShield(shieldCursor);
                }
            }
        }
    }
}
