package com.openggf.game.soniccd;

import com.openggf.game.timing.DiscWorkRole;
import com.openggf.data.Rom;
import com.openggf.game.GameDataSource;
import com.openggf.game.soniccd.audio.CdCddaPlayer;
import com.openggf.game.soniccd.media.CdProgramAssets;
import com.openggf.game.timing.HardwareSubmissionFingerprint;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.util.Objects;
import java.util.Optional;

/**
 * The played disc owns the session, identity and all ISO files, including the PCM banks and
 * movies. Only the Red Book transport may read a second, independently verified disc.
 */
public final class CdDiscDataSource implements GameDataSource, java.io.Closeable {
    private final CdProgramAssets assets;
    private final String identity;
    private CdDiscDataSource soundtrack;
    private volatile boolean musicReadFailed;

    private CdDiscDataSource(CdProgramAssets assets) {
        this.assets = assets;
        this.identity = "disc:scd:sha256:" + assets.identity().normalizedSha256();
    }

    /** Opens a user-supplied disc image: its CUE sheet, or a CHD. */
    public static CdDiscDataSource open(Path disc) throws IOException {
        return new CdDiscDataSource(CdProgramAssets.open(Objects.requireNonNull(disc, "disc")));
    }

    /** Wraps opened program assets; the source owns and closes them. */
    public static CdDiscDataSource of(CdProgramAssets assets) {
        return new CdDiscDataSource(Objects.requireNonNull(assets, "assets"));
    }

    /** {@link #open(Path)} reporting the identity check's progress; the listener only hears. */
    public static CdDiscDataSource open(Path disc, com.openggf.game.internal.MediaCheckProgress progress)
            throws IOException {
        return new CdDiscDataSource(CdProgramAssets.open(Objects.requireNonNull(disc, "disc"),
                java.util.Optional.empty(), java.util.Optional.empty(), progress));
    }

    public CdProgramAssets assets() {
        return assets;
    }

    /** Transfer ownership of the checked music disc before handing the session to the game. */
    public void attachSoundtrack(CdDiscDataSource source) {
        if (source == this || soundtrack != null || source.soundtrack != null
                || source.assets.retailRelease().isEmpty()) {
            throw new IllegalArgumentException("Expected one independent retail soundtrack");
        }
        soundtrack = source;
    }

    private CdDiscDataSource musicDisc() {
        return soundtrack == null || musicReadFailed ? this : soundtrack;
    }

    /** For music-only cue selection. The game still runs with {@link #variant()}. */
    public CdReleaseVariant soundtrackVariant() { return musicDisc().variant(); }

    public CdCddaPlayer.TrackSource audioTracks() {
        return new CdCddaPlayer.TrackSource() {
            @Override public long programFrames(int track) { return musicDisc().assets.audioTrackFrames(track); }
            @Override public byte[] readFrames(int track, long firstFrame, int count) throws IOException {
                return musicDisc().assets.readAudioFrames(track, firstFrame, count);
            }
            @Override public boolean fallBackToGame() {
                if (musicDisc() == CdDiscDataSource.this) return false;
                musicReadFailed = true;
                return true;
            }
        };
    }

    /** The release belongs to this session, never to the process or a file name. */
    public CdReleaseVariant variant() {
        return assets.retailRelease().orElseThrow(() ->
                new IllegalStateException("Gameplay requires a verified Sonic CD disc")).variant();
    }

    /** Read-only disc identity check before a stage readiness replay starts. */
    public String stageEntryFingerprint(CdStagePayload payload) throws IOException {
        return programEntryFingerprint(payload.file());
    }

    public String programEntryFingerprint(CdNativeFile file) throws IOException {
        var program = assets.entry(file);
        return CdDiscWork.resolve(program, DiscWorkRole.RUN_MMD).fingerprint();
    }

    /** The resident results setup retains its independent fingerprint domain. */
    public String residentResultsProgramFingerprint() throws IOException {
        var program = assets.entry(CdNativeFile.SPECMAIN);
        return HardwareSubmissionFingerprint.computeCdResidentResultsProgram(
                Math.toIntExact(program.extentBlock()), Math.toIntExact(program.size()));
    }

    /** Reads one complete program file from the disc. */
    public byte[] readFile(CdNativeFile file) throws IOException {
        long size = assets.entry(file).size();
        return assets.read(file, 0, Math.toIntExact(size));
    }

    @Override
    public Optional<Rom> rom() {
        return Optional.empty();
    }

    @Override
    public InputStream openAsset(String normalizedPath) throws IOException {
        for (CdNativeFile file : CdNativeFile.values()) {
            if (file.isoName().equals(normalizedPath)) {
                return new ByteArrayInputStream(readFile(file));
            }
        }
        throw new IOException("Not a Sonic CD disc file: " + normalizedPath);
    }

    @Override
    public String identity() {
        return identity;
    }

    @Override
    public void close() throws IOException {
        try (var music = soundtrack) {
            assets.close();
        }
    }
}
