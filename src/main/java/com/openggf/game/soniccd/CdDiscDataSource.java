package com.openggf.game.soniccd;

import com.openggf.game.timing.DiscWorkRole;
import com.openggf.data.Rom;
import com.openggf.game.GameDataSource;
import com.openggf.game.soniccd.media.CdProgramAssets;
import com.openggf.game.timing.HardwareSubmissionFingerprint;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.util.Objects;
import java.util.Optional;

/**
 * Session source for one user-supplied Sonic CD disc. It has no cartridge ROM:
 * every runtime byte is read from the disc's ISO file system through
 * {@link CdProgramAssets}. Assets are addressed by their ISO names
 * ({@code R11A__.MMD;1}), which are the {@link CdNativeFile} names.
 */
public final class CdDiscDataSource implements GameDataSource, java.io.Closeable {
    private final CdProgramAssets assets;
    private final String identity;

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
        assets.close();
    }
}
