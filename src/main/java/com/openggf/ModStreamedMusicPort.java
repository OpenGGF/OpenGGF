package com.openggf;

import com.openggf.audio.CreationSoundPort;
import com.openggf.audio.GameSound;
import com.openggf.audio.NativeMusicOverridePort;
import com.openggf.game.SfxTarget;
import com.openggf.game.session.PlayedZone;
import com.openggf.mods.ModMusicResolver;
import com.openggf.mods.PreparedModMusic;
import com.openggf.mods.PreparedTrack;
import com.openggf.mods.ResolvedMusic;
import com.openggf.mods.StreamedFadeSnapshot;
import com.openggf.mods.StreamedMusicPlayer;
import com.openggf.mods.StreamedPlaybackSnapshot;
import com.openggf.mods.TrackKey;
import com.openggf.mods.PreparedSfx;
import com.openggf.mods.PreparedSfxCursor;
import com.openggf.mods.SfxKey;

import java.util.Objects;
import java.util.Optional;

/** Mod-runtime adapter for the audio-owned streamed presentation boundary. */
public final class ModStreamedMusicPort implements NativeMusicOverridePort, CreationSoundPort {
    private final PreparedModMusic music;
    private final ModMusicResolver resolver;
    private final StreamedMusicPlayer player;
    private final String gameCode;
    private final String playtestOwner;
    private boolean closed;

    public ModStreamedMusicPort(PreparedModMusic music, StreamedMusicPlayer player, String gameCode) {
        this(music, player, gameCode, null);
    }

    /** During a playtest a single document supplies the act without registering a campaign. */
    ModStreamedMusicPort(PreparedModMusic music, StreamedMusicPlayer player, String gameCode, String playtestOwner) {
        this.playtestOwner = playtestOwner;
        this.music = Objects.requireNonNull(music, "music");
        this.resolver = ModMusicResolver.from(music);
        this.player = Objects.requireNonNull(player, "player");
        this.gameCode = requireGameCode(gameCode);
        if (music.outputRate() != player.outputRate()) {
            throw new IllegalArgumentException("Prepared music and player output rates differ");
        }
    }

    @Override
    public int outputRate() {
        requireOpen();
        return music.outputRate();
    }

    @Override
    public Song nativeMusicOverride(int musicId) {
        requireOpen();
        var song = music.resolveSmpsOverride(gameCode, musicId, PlayedZone.owner());
        if (song == null) return null;
        return new Song(new TrackRef(song.key().modId(), song.key().localName()), song.data(), song.dac());
    }

    @Override
    public TrackRef characterSong(String characterKey, CharacterCue cue) {
        requireOpen();
        var slot = switch (cue) {
            case TITLE -> PreparedModMusic.CharacterSlot.TITLE;
            case ALTERNATE_TITLE -> PreparedModMusic.CharacterSlot.ALTERNATE_TITLE;
            case SOUND_TEST -> PreparedModMusic.CharacterSlot.SOUND_TEST;
        };
        TrackKey key = music.characterSong(characterKey, slot);
        return key == null ? null : new TrackRef(key.modId(), key.localName());
    }

    @Override
    public Song nativeMusicTrack(TrackRef track) {
        requireOpen();
        var song = music.resolveSmpsTrack(toTrackKey(track));
        return song == null ? null : new Song(track, song.data(), song.dac());
    }

    private Optional<ResolvedMusic> stockOverride(int musicId) {
        return resolver.resolveStockOverride(gameCode, musicId, PlayedZone.owner());
    }

    @Override
    public boolean hasStockOverride(int musicId) {
        requireOpen();
        return stockOverride(musicId).isPresent();
    }

    @Override
    public boolean isCurrentStockOverride(int musicId) {
        requireOpen();
        Optional<ResolvedMusic> resolved = stockOverride(musicId);
        Optional<StreamedPlaybackSnapshot> current = player.capture();
        return resolved.isPresent() && current.isPresent()
                && current.get().logicalMusicId() == musicId
                && current.get().key().equals(resolved.get().track().key());
    }

    @Override
    public void playStockOverride(int musicId) {
        requireOpen();
        ResolvedMusic resolved = stockOverride(musicId).orElseThrow(() ->
                new IllegalArgumentException("No streamed override for stock music id " + musicId));
        player.play(resolved.logicalMusicId(), resolved.track());
    }

    @Override
    public boolean hasTrack(TrackRef track) {
        requireOpen();
        Objects.requireNonNull(track, "track");
        return resolver.resolve(toTrackKey(track)).isPresent();
    }

    @Override
    public void playTrack(TrackRef track) {
        requireOpen();
        Objects.requireNonNull(track, "track");
        PreparedTrack prepared = resolver.resolve(toTrackKey(track)).orElseThrow(() ->
                new IllegalArgumentException("Unknown namespaced streamed track: " + track));
        player.play(prepared);
    }

    @Override
    public Optional<SfxRef> stockSfx(GameSound sound) {
        requireOpen();
        String cue = SfxTarget.stockCue(sound);
        return cue == null ? Optional.empty() : Optional.ofNullable(effect(cue));
    }

    @Override
    public SfxRef creationSound(String spriteId, Moment moment) {
        requireOpen();
        if (!music.hasEffectOverrides()) return null;
        return effect("sprite/" + spriteId + "/" + moment.name().toLowerCase(java.util.Locale.ROOT));
    }

    private SfxRef effect(String cue) {
        if (!music.hasEffectOverrides()) return null;
        String owner = playtestOwner == null ? PlayedZone.owner() : playtestOwner;
        int act = playtestOwner == null ? PlayedZone.actNumber() : 1;
        SfxKey effect = music.effectOverride(gameCode, owner, act, cue);
        return effect == null ? null : new SfxRef(effect.modId(), effect.localName());
    }

    @Override
    public boolean hasSfx(SfxRef sfx) {
        requireOpen();
        Objects.requireNonNull(sfx, "sfx");
        return music.resolveSfx(new SfxKey(sfx.owner(), sfx.name())).isPresent();
    }

    @Override
    public Optional<SfxPcm> sfxPcm(SfxRef sfx) {
        requireOpen();
        Objects.requireNonNull(sfx, "sfx");
        return music.resolveSfx(new SfxKey(sfx.owner(), sfx.name()))
                .map(prepared -> new SfxPcm(
                        prepared.pcm().sampleRate(),
                        prepared.pcm().channels(),
                        prepared.pcm().copySamples(),
                        prepared.gain()));
    }

    @Override
    public OneShot openSfx(SfxRef sfx) {
        requireOpen();
        Objects.requireNonNull(sfx, "sfx");
        PreparedSfx prepared = music.resolveSfx(new SfxKey(sfx.owner(), sfx.name())).orElseThrow(() ->
                new IllegalArgumentException("Unknown namespaced streamed SFX: " + sfx));
        return new PreparedSfxCursor(prepared);
    }

    @Override public boolean hasSource() { requireOpen(); return player.playing(); }
    @Override public int mixInto(short[] output, int frames) { requireOpen(); return player.mixInto(output, frames); }
    @Override public void pause(int reason) { requireOpen(); player.pause(reason); }
    @Override public void resume(int reason) { requireOpen(); player.resume(reason); }
    @Override public void fadeOut(int steps, int stepDelay) { requireOpen(); player.fadeOut(steps, stepDelay); }
    @Override public void fadeIn(int steps, int stepDelay) { requireOpen(); player.fadeIn(steps, stepDelay); }
    @Override public void advanceFade() { requireOpen(); player.advanceFade(); }
    @Override public boolean fadeActive() { requireOpen(); return player.fadeActive(); }
    @Override public boolean fadeAtFullGain() { requireOpen(); return player.fadeAtFullGain(); }
    @Override public void setSpeedMultiplier(int multiplier) { requireOpen(); player.setSpeedMultiplier(multiplier); }
    @Override public void stop() { requireOpen(); player.stop(); }
    @Override public void reset() { requireOpen(); player.reset(); }

    @Override
    public Optional<State> captureState() {
        requireOpen();
        return player.capture().map(ModStreamedMusicPort::toPortState);
    }

    @Override
    public boolean restoreState(State state) {
        requireOpen();
        Objects.requireNonNull(state, "state");
        TrackKey key = new TrackKey(state.track().owner(), state.track().name());
        Optional<PreparedTrack> prepared = resolver.resolve(key);
        if (prepared.isEmpty()) return false;
        StreamedPlaybackSnapshot snapshot = new StreamedPlaybackSnapshot(key, state.logicalMusicId(),
                state.sourceFramePosition(), state.pauseMask(),
                new StreamedFadeSnapshot(state.fade().gain(), state.fade().remainingSteps(),
                        state.fade().stepDelay(), state.fade().delayCounter(), state.fade().stepAmount()),
                state.rate());
        player.restore(snapshot, ignored -> prepared.get());
        return true;
    }

    @Override
    public void close() {
        if (closed) return;
        closed = true;
        try {
            player.close();
        } finally {
            music.close();
        }
    }

    private static State toPortState(StreamedPlaybackSnapshot snapshot) {
        StreamedFadeSnapshot fade = snapshot.fade();
        return new State(new TrackRef(snapshot.key().modId(), snapshot.key().localName()),
                snapshot.logicalMusicId(), snapshot.sourceFramePosition(), snapshot.pauseMask(),
                new FadeState(fade.gain(), fade.remainingSteps(), fade.stepDelay(),
                        fade.delayCounter(), fade.stepAmount()), snapshot.rate());
    }

    private static TrackKey toTrackKey(TrackRef track) {
        return new TrackKey(track.owner(), track.name());
    }

    private static String requireGameCode(String gameCode) {
        return com.openggf.game.ModKeySyntax.requireManifestId(gameCode);
    }

    private void requireOpen() {
        if (closed) throw new IllegalStateException("Streamed music port is closed");
    }
}
