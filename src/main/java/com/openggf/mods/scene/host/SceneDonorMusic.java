package com.openggf.mods.scene.host;

import com.openggf.audio.AudioManager;
import com.openggf.audio.GameAudioProfile;
import com.openggf.audio.ScopedDonorAudio;
import com.openggf.audio.smps.AbstractSmpsData;
import com.openggf.audio.smps.DacData;
import com.openggf.audio.smps.SmpsLoader;
import com.openggf.data.Rom;
import com.openggf.game.BuiltInRomDetectors;
import com.openggf.game.GameId;
import com.openggf.game.GameModule;
import com.openggf.catalog.StockGameCatalog;
import com.openggf.mods.SceneSmpsSong;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * A scene's songs and effects from any supplied stock ROM, and songs it makes itself, all through
 * the base game's sound driver. The running game's own take the base route. Everything else takes the
 * cross-game donor route under a donor registration scoped to this scene, which closing restores.
 * Engine-internal.
 */
final class SceneDonorMusic implements AutoCloseable {
    private static final Logger LOG = Logger.getLogger(SceneDonorMusic.class.getName());
    /** The scene's own songs, registered like one more donor of the game whose driver they are written for. */
    private static final String SCENE_SONG = ":scene song";
    private final AudioManager audio;
    private final Function<String, SceneRomLibrary> libraries;
    private final String activeGame;
    private final Map<String, GameModule> modules = new HashMap<>();
    private final Map<String, SmpsLoader> loaders = new HashMap<>();
    private final Map<String, ScopedDonorAudio> scopes = new LinkedHashMap<>();
    private boolean donorPlaying;
    private boolean closed;

    SceneDonorMusic(AudioManager audio, SceneRomLibrary library) {
        this(audio, game -> library, library.activeGame());
    }

    /**
     * @param libraries  the library holding a game's ROM, or null when it was not supplied
     * @param activeGame the running game, or null in a scene opened from the title menu
     */
    SceneDonorMusic(AudioManager audio, Function<String, SceneRomLibrary> libraries, String activeGame) {
        this.audio = Objects.requireNonNull(audio, "audio");
        this.libraries = Objects.requireNonNull(libraries, "libraries");
        this.activeGame = activeGame;
    }

    /** The lower-case stock game code; throws for unknown games and negative music ids. */
    static String validate(String gameId, int musicId) {
        String game = Objects.requireNonNull(gameId, "gameId").toLowerCase(Locale.ROOT);
        if (!StockGameCatalog.isStockCode(game)) throw new IllegalArgumentException("Unknown stock game: " + gameId);
        if (musicId < 0) throw new IllegalArgumentException("music id must be non-negative");
        return game;
    }

    /** Plays a supplied ROM's song as the current music, or returns false when it is unavailable. */
    boolean play(String gameId, int musicId) {
        String game = validate(gameId, musicId);
        SceneRomLibrary library = closed ? null : libraries.apply(game);
        if (library == null) return false;
        if (game.equals(activeGame)
                && library.module(game).getAudioProfile() instanceof com.openggf.audio.ExternalMusicCommands) {
            com.openggf.game.audio.RomSoundCatalog.music(game, musicId);
            audio.playMusic(musicId);
            donorPlaying = false;
            return true;
        }
        Rom rom = library.sourceRom(game);
        if (rom == null) return false;
        GameAudioProfile profile = module(game).getAudioProfile();
        SmpsLoader loader = loaders.get(game);
        try {
            if (loader == null) {
                loader = profile.createSmpsLoader(rom);
                loaders.put(game, loader);
            }
            if (loader.loadMusic(musicId) == null) return false;
        } catch (RuntimeException unavailable) {
            LOG.log(Level.FINE, "Scene music unavailable: " + game + " 0x" + Integer.toHexString(musicId),
                    unavailable);
            return false;
        }
        if (game.equals(activeGame)) {
            audio.playMusic(musicId);
            donorPlaying = false;
            return true;
        }
        route(game);
        audio.playDonorMusic(game, musicId);
        donorPlaying = true;
        return true;
    }

    /** Plays a supplied ROM's effect, or returns false when it is unavailable. */
    boolean effect(String gameId, int sfxId) {
        String game = validate(gameId, 0);
        if (sfxId < 0) throw new IllegalArgumentException("sound effect id must be non-negative");
        SceneRomLibrary library = closed ? null : libraries.apply(game);
        Rom rom = library == null ? null : library.sourceRom(game);
        if (rom == null || loader(game, rom).loadSfx(sfxId) == null) return false;
        if (game.equals(activeGame)) {
            audio.playSfx(sfxId);
            return true;
        }
        route(game);
        audio.playDonorSfx(game, sfxId);
        return true;
    }

    /** Plays a song the scene made as the current music. */
    boolean play(SceneSmpsSong song) {
        if (closed) return false;
        SmpsLoader loader = new SingleSong(song);
        GameModule module = module(song.driver());
        GameAudioProfile profile = module.getAudioProfile();
        String donor = song.driver() + SCENE_SONG;
        if (scopes.containsKey(donor)) {
            audio.registerDonorLoader(donor, loader, song.dac(), profile.getSequencerConfig(), profile,
                    module.getPolicies().audio());
        } else {
            scopes.put(donor, ScopedDonorAudio.register(audio, donor, loader, song.dac(),
                    profile.getSequencerConfig(), profile, module.getPolicies().audio()));
        }
        audio.playDonorMusic(donor, SingleSong.ID);
        audio.retireDonorMusic(donor);
        donorPlaying = true;
        return true;
    }

    private GameModule module(String game) {
        return modules.computeIfAbsent(game,
                code -> BuiltInRomDetectors.forGame(GameId.fromCode(code)).createModule());
    }

    private SmpsLoader loader(String game, Rom rom) {
        return loaders.computeIfAbsent(game, code -> module(code).getAudioProfile().createSmpsLoader(rom));
    }

    /** Opens the donor route of a game whose loader is ready. */
    private void route(String game) {
        if (scopes.containsKey(game)) return;
        SmpsLoader loader = loaders.get(game);
        GameModule module = module(game);
        GameAudioProfile profile = module.getAudioProfile();
        scopes.put(game, ScopedDonorAudio.register(audio, game, loader, loader.loadDacData(),
                profile.getSequencerConfig(), profile, module.getPolicies().audio()));
    }

    /** One finished song, offered the way a ROM's songs are. */
    private record SingleSong(SceneSmpsSong song) implements SmpsLoader {
        private static final int ID = 1;

        @Override public AbstractSmpsData loadMusic(int musicId) { return musicId == ID ? song.data() : null; }
        @Override public AbstractSmpsData loadSfx(int sfxId) { return null; }
        @Override public AbstractSmpsData loadSfx(String sfxName) { return null; }
        @Override public DacData loadDacData() { return song.dac(); }
    }

    /** The scene asked the base driver for a song or command by its own id. */
    void driverMusicRequested(int musicId) {
        GameAudioProfile base = audio.getAudioProfile();
        // An override such as the 1-up hands the current song back when it ends.
        if (base == null || !base.isMusicOverride(musicId)) donorPlaying = false;
    }

    /** The base driver's music was stopped through the scene. */
    void driverMusicStopped() {
        donorPlaying = false;
    }

    /** Park borrowed routes without retiring this retained scene's decoded audio. */
    void suspend() {
        if (donorPlaying) audio.stopMusic();
        donorPlaying = false;
        List<ScopedDonorAudio> opened = new ArrayList<>(scopes.values());
        scopes.clear();
        for (int index = opened.size() - 1; index >= 0; index--) opened.get(index).close();
    }

    /** Stops another game's song still playing, then restores every borrowed donor route. */
    @Override public void close() {
        if (closed) return;
        closed = true;
        try {
            if (donorPlaying) audio.stopMusic();
        } finally {
            List<ScopedDonorAudio> opened = new ArrayList<>(scopes.values());
            scopes.clear();
            loaders.clear();
            RuntimeException failure = null;
            for (int index = opened.size() - 1; index >= 0; index--) {
                try {
                    opened.get(index).close();
                } catch (RuntimeException restore) {
                    if (failure == null) failure = restore; else failure.addSuppressed(restore);
                }
            }
            if (failure != null) throw failure;
        }
    }
}
