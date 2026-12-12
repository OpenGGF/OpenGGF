package com.openggf.level;

import com.openggf.audio.AudioManagerInternalAccess;
import com.openggf.data.Rom;
import com.openggf.game.Game;
import com.openggf.game.GameDataSource;
import com.openggf.game.GameId;
import com.openggf.game.GameModule;
import com.openggf.game.GameModuleRegistry;
import com.openggf.game.GameServices;
import com.openggf.game.ShieldType;
import com.openggf.game.StockGameDataSources;
import com.openggf.game.internal.CarriedPlainShieldArt;
import com.openggf.game.patch.GameplayLaunchRequest;
import com.openggf.game.patch.ModuleResolutionService;
import com.openggf.game.save.SaveSessionContext;
import com.openggf.game.save.SelectedTeam;
import com.openggf.game.session.EngineServices;
import com.openggf.game.session.GameplayModeContext;
import com.openggf.game.session.SessionManager;
import com.openggf.graphics.RenderContext;
import com.openggf.graphics.PreparedLevelGraphics;
import com.openggf.level.objects.ObjectArtKeys;
import com.openggf.level.objects.ObjectSpriteSheet;
import com.openggf.level.render.ScenePresentationPass;
import com.openggf.level.resources.PreparableLevelLoader;
import com.openggf.level.resources.PreparedLevelBuild;
import com.openggf.physics.Direction;
import com.openggf.sprites.NativePositionOps;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

/** A private cartridge build, reserved by a hosted run and published between world iterations. */
public final class HostedGameHandoff {
    private final GameId destination;
    private final LevelRunway.Encounter arrival;
    private final int apparentAct;
    private final String character;
    private final CompletableFuture<Prepared> build;
    private Prepared sampled;
    private Runnable publishAudio;
    private boolean reserved;
    private boolean presentationReady;
    private volatile boolean retired;

    record Entry(GameModule module, GameDataSource source, Game game, PreparedLevelBuild level) { }

    private record Prepared(Entry entry, java.util.function.Supplier<Runnable> prepareAudio, SessionManager.PreparedGameplay session,
                            PreparedLevelGraphics graphics) { }

    HostedGameHandoff(GameId destination, LevelRunway.Encounter arrival, int apparentAct, String character) {
        this.destination = destination;
        this.arrival = arrival;
        this.apparentAct = apparentAct;
        this.character = character;
        var services = EngineServices.current();
        var audio = AudioManagerInternalAccess.prepareHandoff(services.audio(), LevelRunway.DISSOLVE_FRAMES);
        var timing = GameServices.level().getWorldSession().loadTimeSimulationMode();
        var policy = GameServices.level().runPolicy();
        var resolver = services.moduleResolutionService();
        var launch = resolver.prepareLaunch(ModuleResolutionService.LaunchPolicy.DETERMINISTIC);
        var shield = copyPlainShield(GameServices.module().getObjectArtProvider().getSheet(ObjectArtKeys.SHIELD));
        var colours = new Palette();
        if (shield != null) {
            colours.mergeColorsFrom(GameServices.level().getCurrentLevel().getPalette(shield.getPaletteIndex()),
                    0, Palette.PALETTE_SIZE - 1);
        }
        build = LevelLoadPreparer.submit(() -> {
            if (retired) throw new java.util.concurrent.CancellationException();
            var rom = services.roms().getSecondaryRom(destination.code());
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
            return session.assemble(policy, mode -> prepare(mode, session, rom, audio, shield, colours));
        });
    }

    private static ObjectSpriteSheet copyPlainShield(ObjectSpriteSheet source) {
        if (source == null) return null;
        var patterns = new Pattern[source.getPatterns().length];
        for (int i = 0; i < patterns.length; i++) {
            patterns[i] = new Pattern();
            patterns[i].copyFrom(source.getPatterns()[i]);
        }
        var frames = java.util.stream.IntStream.range(0, source.getFrameCount()).mapToObj(source::getFrame).toList();
        return new ObjectSpriteSheet(patterns, frames, source.getPaletteIndex(), source.getFrameDelay());
    }

    private Prepared prepare(GameplayModeContext mode, SessionManager.PreparedGameplay session, Rom rom,
                             AudioManagerInternalAccess.DriverPreparation audio,
                             ObjectSpriteSheet shield, Palette colours) throws Exception {
        var module = mode.getWorldSession().getGameModule();
        var source = mode.getWorldSession().getDataSource();
        var game = module.createGame(source);
        if (!(game instanceof PreparableLevelLoader loader)) {
            throw new IllegalStateException("Destination has no prepared loader");
        }
        int index = module.getZoneRegistry().getLevelDataForZone(arrival.zone()).get(arrival.act()).levelIndex();
        if (retired) throw new java.util.concurrent.CancellationException();
        var level = loader.buildHostedEntry(index, character);
        if (level == null || level.levelIndex() != index || level.runwayBackground() == null) {
            throw new IllegalStateException("Encounter requires a matching build and background");
        }
        if (shield != null && module.getObjectArtProvider() instanceof CarriedPlainShieldArt receiver) {
            receiver.acceptPlainShield(shield, colours, level.level().getPalette(shield.getPaletteIndex()));
        }
        var profile = module.getAudioProfile();
        var rules = module.getPolicies().audio();
        var driver = audio.build(profile.createSmpsLoader(rom), profile, rules, arrival.musicId());
        java.util.function.Supplier<Runnable> prepareAudio = () -> {
            var presentation = driver.get();
            return () -> presentation.install(() ->
                    AudioManagerInternalAccess.installMatchedSource(GameServices.audio(), rom, profile, rules));
        };
        var entry = new Entry(module, source, game, level);
        var manager = mode.getLevelManager();
        var graphics = PreparedLevelGraphics.prepare(manager.graphicsManager, () -> {
            manager.preparedLoads.assembleHostedEntry(manager, entry, arrival);
            manager.writeApparentAct(apparentAct);
            manager.consumePendingInitialProcessSpritesPass();
            manager.ensureForegroundTilemapData();
            manager.ensureBackgroundTilemapData();
            manager.tilemapManager.ensurePatternLookupData();
        });
        return new Prepared(entry, prepareAudio, session, graphics);
    }

    void retire() {
        retired = true;
        if (sampled != null) sampled.graphics().discard();
        // A running decode may finish. Its private world still needs retiring,
        // so cancelling the future and dropping its eventual result is unsafe.
        build.thenAccept(prepared -> prepared.session().close());
    }

    PreparedLevelBuild sample() {
        if (sampled == null) {
            sampled = build.getNow(null);
            if (sampled != null) publishAudio = sampled.prepareAudio().get();
        }
        if (sampled == null || !sampled.graphics().ready()) return null;
        if (!presentationReady) {
            sampled.session().preparePresentation(mode -> sampled.graphics().prepareSpriteTable(() -> {
                // The entry table links stock sprite producers and resolves native
                // mappings. Rebuild with the carried pose and camera at publication.
                mode.getLevelManager().spritePresentationRenderer().prepareSpritePresentation(mode.getSpriteManager());
            }));
            presentationReady = true;
        }
        return sampled.entry().level();
    }

    boolean reserve(GameId game, LevelRunway.Encounter target, int apparent) {
        if (sampled == null || reserved || destination != game || !target.equals(arrival) || apparentAct != apparent) {
            return false;
        }
        reserved = true;
        return true;
    }

    public static HostedGameHandoff pending(LevelManager level) {
        if (level == null || level.runway == null) return null;
        var change = level.runway.gameChange();
        return change != null && change.reserved ? change : null;
    }

    /** No sprites, native services, event routines or palette owners survive the change. */
    public void install(Consumer<GameplayModeContext> publish) {
        var previous = GameServices.level();
        if (pending(previous) != this) throw new IllegalStateException("Unreserved cartridge change");
        sampled.graphics().claim();
        var carry = Carry.from(previous);
        var terrain = new ScenePresentationPass();
        previous.spritePresentationRenderer().moveRunwayTerrainTo(terrain);
        if (previous.runway.background() != null) previous.runway.background().giveBlendProgramTo(terrain);
        try {
            var services = EngineServices.current();
            var mode = sampled.session().install(previous.getWorldSession());
            services.roms().setRom(sampled.entry().source().rom().orElseThrow());
            RenderContext.reset();
            services.graphics().clearPaletteTextures();
            publish.accept(mode);
            var level = mode.getLevelManager();
            publishAudio.run();
            level.configureAudio();
            level.audioManager.playMusic(arrival.musicId());
            LevelPreparedLoads.publishHostedEntry(level, sampled.graphics());
            carry.apply(level, arrival);
            level.recomputeParallaxOnlyForCurrentFrame();
            level.spritePresentationRenderer().takeRunwayTerrainFrom(terrain);
            level.runway.finishArrival(arrival.centreX(), arrival.centreY());
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        } finally {
            terrain.cleanup();
        }
    }

    private record Carry(int screenX, int screenY, int subX, int subY, short groundSpeed, short speedX, short speedY,
                         boolean airborne, boolean rolling, Direction direction, int rings, ShieldType shield) {
        static Carry from(LevelManager level) {
            var camera = level.camera;
            var player = camera.getFocusedSprite();
            return new Carry(player.getCentreX() - camera.getXCopy(), player.getCentreY() - camera.getYCopy(),
                    player.getXSubpixelRaw(), player.getYSubpixelRaw(), player.getGSpeed(),
                    player.getXSpeed(), player.getYSpeed(), player.getAir(), player.getRolling(), player.getDirection(),
                    player.getRingCount(), player.getShieldType());
        }

        void apply(LevelManager level, LevelRunway.Encounter arrival) {
            var camera = level.camera;
            var player = camera.getFocusedSprite();
            player.setRolling(rolling);
            player.setAir(airborne);
            player.setDirection(direction);
            NativePositionOps.writeXPosResetSubpixel(player, arrival.centreX());
            NativePositionOps.writeYPosResetSubpixel(player, arrival.centreY());
            player.setSubpixelRaw(subX, subY);
            player.setGSpeed(groundSpeed);
            player.setXSpeed(speedX);
            player.setYSpeed(speedY);
            player.setRingCount(rings);
            player.forceAnimationRestart();
            player.getAnimationManager().update(level.frameCounter);
            if (shield != null) {
                player.giveShield(player.getGameRules().playerCapability().elementalShieldsEnabled()
                        ? shield : ShieldType.BASIC);
            }
            camera.setX((short) (arrival.centreX() - screenX));
            camera.setY((short) (arrival.centreY() - screenY));
        }
    }
}
