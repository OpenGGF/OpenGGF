package com.openggf.game;

import com.openggf.catalog.StockGameCatalog;
import com.openggf.audio.GameAudioProfile;
import com.openggf.audio.debug.StandaloneAudioPresentationHost;
import com.openggf.audio.presentation.HubMusicPresentationSink;
import com.openggf.audio.smps.SmpsLoader;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.data.Rom;
import com.openggf.data.RomIdentity;
import com.openggf.data.RomImageCatalogue;
import com.openggf.game.launch.LaunchProfileStore;

import java.util.Objects;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.logging.Level;
import java.util.logging.Logger;

import static com.openggf.configuration.SonicConfiguration.*;

/** Owns an isolated optional hub session; never replaces or mutates the suspended game audio. */
public final class HubMusicController implements AutoCloseable {
    private static final Logger LOGGER = Logger.getLogger(HubMusicController.class.getName());
    interface Session extends AutoCloseable {
        void volume(int percent, boolean ducked);
        void frame();
        default boolean complete() { return false; }
        default void restart() { }
        @Override void close();
    }
    interface Factory { Session open(String gameId, SonicConfigurationService config) throws Exception; }
    private record Request(String gameId, int volume, boolean ducked, String romKey) { }
    private enum State { IDLE, PENDING, SELECTED }
    private final SonicConfigurationService config;
    private final Factory factory;
    private final Executor executor;
    // Guarded by this. A failed open still has a selected source until the worker clears it.
    private State state = State.IDLE;
    private volatile boolean closed;
    private volatile Request request; // null asks the worker to stop
    // Owned exclusively by the worker. A failed source is retried only after its identity changes.
    private String source;
    private Session session;

    public HubMusicController(SonicConfigurationService config) {
        this(config, (gameId, settings) -> openRomSession(gameId, settings, false), Executors.newSingleThreadExecutor(task -> {
            Thread thread = new Thread(task, "hub-music");
            thread.setDaemon(true);
            return thread;
        }));
    }

    HubMusicController(SonicConfigurationService config, Factory factory, Executor executor) {
        this.config = Objects.requireNonNull(config);
        this.factory = Objects.requireNonNull(factory);
        this.executor = Objects.requireNonNull(executor);
    }

    /** Called once per hub update, including child menus. Slow ROM/device work stays off the UI. */
    public synchronized void update(String gameId, boolean ducked) {
        if (closed) return;
        boolean enabled = config.getBoolean(AUDIO_HUB_MUSIC_ENABLED) && config.getBoolean(AUDIO_ENABLED)
                && StockGameCatalog.isStockCode(gameId);
        if (!enabled && state == State.IDLE) return;
        request = enabled ? capture(gameId, ducked) : null;
        if (state == State.PENDING) return;
        state = State.PENDING;
        executor.execute(this::presentLatest);
    }

    private Request capture(String gameId, boolean ducked) {
        return new Request(gameId, config.getInt(AUDIO_HUB_MUSIC_VOLUME), ducked,
                config.getString(ROMS_DIRECTORY) + "|" + config.getString(SONIC_1_ROM) + "|"
                        + config.getString(SONIC_2_ROM) + "|" + config.getString(SONIC_3K_ROM)
                        + "|" + config.getString(SONIC_3_ROM) + "|" + config.getString(SONIC_KNUCKLES_ROM)
                        + "|" + config.getBoolean(ROMS_PREFER_COMPOSITE) + "|" + config.getString(SONIC_CD_DISC)
                        + "|" + LaunchProfileStore.usesSonic3Music(gameId, config));
    }

    private void presentLatest() {
        Request next = request;
        try {
            if (!closed) present(next);
        } finally {
            synchronized (this) {
                // A stop or re-enable can arrive mid-service, with no later update to deliver it.
                Request handled = source == null ? null : next;
                if (!closed && !Objects.equals(request, handled)) {
                    executor.execute(this::presentLatest);
                } else {
                    state = source == null ? State.IDLE : State.SELECTED;
                }
            }
        }
    }

    private void present(Request next) {
        if (next == null) { closeSession(); return; }
        String nextSource = next.gameId + "|" + next.romKey;
        if (!nextSource.equals(source)) {
            closeSession();
            // Closing the previous device and opening its replacement can each block.
            if (closed || request == null) return;
            source = nextSource;
            try { session = factory.open(next.gameId, config); }
            catch (Exception failure) { LOGGER.log(Level.WARNING, "Hub ROM theme unavailable", failure); }
        }
        if (closed || request == null) { closeSession(); return; }
        if (session != null) {
            session.volume(next.volume, next.ducked);
            session.frame();
            if (session.complete() && request != null) session.restart();
        }
    }

    private void closeSession() {
        if (session != null) { session.close(); session = null; }
        source = null;
    }

    @Override public synchronized void close() {
        if (closed) return;
        closed = true;
        request = null;
        if (state != State.IDLE) executor.execute(() -> {
            for (int attempt = 0; attempt < 2; attempt++) {
                try { closeSession(); return; }
                catch (RuntimeException failure) {
                    LOGGER.log(attempt == 0 ? Level.FINE : Level.WARNING, "Hub theme cleanup failed", failure);
                }
            }
        });
        if (executor instanceof ExecutorService service) service.shutdown();
    }

    static Session openRomSession(String gameId, SonicConfigurationService config, boolean noDevice) throws Exception {
        GameId selected = GameId.fromCode(gameId);
        if (GameModuleRegistry.mediaKind(selected) == GameModuleRegistry.MediaKind.HOSTED_MEDIA)
            return openHostedSession(selected, config, noDevice);
        RomIdentity identity = selected.romGame().identity();
        var source = GameModuleRegistry.createStockMenuAudio(selected, config);
        GameAudioProfile profile = source.profile();
        int titleId = source.titleMusicId();
        try (Rom rom = Rom.fromReader(RomImageCatalogue.forCurrentWorkingDirectory(config).open(identity), "hub " + gameId)) {
            SmpsLoader loader = profile.createSmpsLoader(rom);
            var music = loader.loadMusic(titleId);
            var dac = loader.loadDacData();
            if (music == null) throw new IllegalStateException("Missing ROM title music");
            HubMusicPresentationSink[] filter = new HubMusicPresentationSink[1];
            StandaloneAudioPresentationHost host = StandaloneAudioPresentationHost.open(gameId, profile, source.rules(), config, null, noDevice,
                    sink -> filter[0] = new HubMusicPresentationSink(sink));
            try { host.playMusic(music, dac); }
            catch (Throwable failure) { host.close(); throw failure; }
            return new Session() {
                @Override public void volume(int percent, boolean ducked) { filter[0].setVolume(percent, ducked); }
                @Override public void frame() { host.presentFrame(); }
                @Override public boolean complete() { return host.isMusicComplete(); }
                @Override public void restart() { host.playMusic(music, dac); }
                @Override public void close() { host.close(); }
            };
        }
    }
    private static Session openHostedSession(GameId game, SonicConfigurationService config, boolean noDevice)
            throws Exception {
        var source = GameModuleRegistry.hostedMedia(game).menuMusic(config)
                .orElseThrow(() -> new IllegalArgumentException("Hosted media supplies no menu theme"));
        try {
            HubMusicPresentationSink[] filter = new HubMusicPresentationSink[1];
            var host = StandaloneAudioPresentationHost.open(
                    source.profile().presentationGameId(), source.profile(), source.rules(), config, null, noDevice,
                    sink -> filter[0] = new HubMusicPresentationSink(sink));
            try { host.playNativeMusic(source.musicId()); }
            catch (RuntimeException | Error failure) { host.close(); throw failure; }
            return new Session() {
                @Override public void volume(int percent, boolean ducked) { filter[0].setVolume(percent, ducked); }
                @Override public void frame() { host.presentFrame(); }
                // presentFrame synchronously finishes on the producer owner before this read.
                @Override public boolean complete() { return source.complete(); }
                @Override public void restart() { host.playNativeMusic(source.musicId()); }
                @Override public void close() {
                    try { host.close(); }
                    finally {
                        try { source.close(); }
                        catch (java.io.IOException failure) { throw new java.io.UncheckedIOException(failure); }
                    }
                }
            };
        } catch (Exception | Error failure) {
            try { source.close(); } catch (java.io.IOException cleanup) { failure.addSuppressed(cleanup); }
            throw failure;
        }
    }
}
