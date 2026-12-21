package com.openggf.game.soniccd.backupram;

import com.openggf.game.save.SaveManager;
import com.openggf.game.save.SaveSlotState;
import com.openggf.game.save.SavePaths;
import com.openggf.game.save.SaveSlotSummary;
import com.openggf.util.QuarantineFiles;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.logging.Logger;

/**
 * Host persistence, the third backup-RAM owner: it keeps the devices' bytes between runs of the program
 * and nothing else. It never decodes the game's record and never writes a device. {@link CdBackupRam}
 * hands it the device images after a game-driven change; restoring a rewind snapshot does not, so a
 * rewind or replay never writes the host file again.
 */
public interface CdBackupRamHost {
    /** The devices' bytes; {@code cartridge} is null when no RAM cartridge is attached. */
    record Images(byte[] internal, byte[] cartridge) { }

    /** Outcome of reading durable storage at startup: stored images, genuinely empty, or unavailable. */
    sealed interface LoadResult {
        record Loaded(Images images) implements LoadResult {
            public Loaded { Objects.requireNonNull(images, "images"); }
        }

        record Empty() implements LoadResult {
            public static final Empty INSTANCE = new Empty();
        }

        record Unavailable(String reason) implements LoadResult { }
    }

    Optional<Images> load();

    /**
     * Reads durable storage while distinguishing a genuinely missing/empty slot from unavailable storage
     * (host read errors or damaged files that could not be safely quarantined).
     */
    default LoadResult loadState() {
        return load().<LoadResult>map(LoadResult.Loaded::new).orElse(LoadResult.Empty.INSTANCE);
    }

    void commit(Images images);

    /** A player-confirmed reset must report disk errors before the screen exits. */
    default void commitReset(Images images) { commit(images); }

    /** No host file: the backup RAM lives for this session only (tests, replays, capture tools). */
    CdBackupRamHost SESSION = new CdBackupRamHost() {
        @Override public Optional<Images> load() { return Optional.empty(); }
        @Override public void commit(Images images) { }
    };

    /** Validate the movie's internal device image and keep only a session-local copy. */
    static CdBackupRamHost replayInternalImage(byte[] image) throws IOException {
        Images initial = new Images(image.clone(), null);
        String damage = CdBackupRam.damage(initial);
        if (damage != null || CdBackupRamVolume.of(initial.internal()).search(CdSaveRecord.FILE_NAME).isEmpty()) {
            throw new IOException("Invalid Sonic CD movie backup RAM: "
                    + (damage == null ? "saved game is missing" : damage));
        }
        return new CdBackupRamHost() {
            @Override public Optional<Images> load() {
                return Optional.of(new Images(initial.internal().clone(), null));
            }

            @Override public void commit(Images images) { }
        };
    }

    /**
     * Atomic durable commits through the engine's save owner: one {@link SaveManager} slot whose payload is
     * the raw device images (Base64). {@code writeSlotAsync} encodes on the calling frame and renames a
     * finished temporary file into place on the save writer. Because the slot file path is unknown here, a
     * structurally damaged CD image cannot be quarantined and leaves storage unavailable to preserve it.
     */
    static CdBackupRamHost durable(SaveManager saves) {
        return durable(saves, null);
    }

    /**
     * {@link #durable(SaveManager)} on {@code <root>/soniccd/slot0.json}. A slot the save owner cannot read
     * due to a transient I/O error stays unavailable; one it reads whose images are damaged is moved aside
     * here ({@code .corrupt} or a unique numbered sibling) before a fresh slot becomes writable, or stays
     * unavailable if the file cannot be moved safely.
     */
    static CdBackupRamHost durable(Path root) {
        return durable(new SaveManager(root), root.resolve(Durable.GAME).resolve("slot" + Durable.SLOT + ".json"));
    }

    private static CdBackupRamHost durable(SaveManager saves, Path slotFile) {
        return new Durable(saves, slotFile);
    }

    /** The durable host; {@code slotFile} is null when the caller supplied only the save owner. */
    final class Durable implements CdBackupRamHost {
        private static final String GAME = SavePaths.CD_BACKUP_RAM;
        private static final int SLOT = 0;
        private static final String FORMAT = "soniccd-backup-ram-1";
        private static final Logger LOG = Logger.getLogger(Durable.class.getName());
        private final SaveManager saves;
        private final Path slotFile;

        private Durable(SaveManager saves, Path slotFile) {
            this.saves = Objects.requireNonNull(saves, "saves");
            this.slotFile = slotFile;
        }

        @Override public Optional<Images> load() {
            return loadState() instanceof LoadResult.Loaded(Images images) ? Optional.of(images) : Optional.empty();
        }

        @Override public LoadResult loadState() {
            SaveSlotSummary summary;
            try {
                summary = saves.readSlotSummary(GAME, SLOT);
            } catch (IOException failure) {
                LOG.warning("Could not read Sonic CD backup RAM save; keeping storage unavailable: "
                        + failure.getMessage());
                return new LoadResult.Unavailable("save read failed: " + failure.getMessage());
            }
            if (summary.state() == SaveSlotState.UNAVAILABLE) {
                LOG.warning("Sonic CD backup RAM save is unavailable; using temporary backup RAM for this session");
                return new LoadResult.Unavailable("save slot is unavailable");
            }
            if (summary.state() == SaveSlotState.EMPTY) {
                if (slotFile != null && !Files.notExists(slotFile)) {
                    LOG.warning("Sonic CD backup RAM slot reported empty while " + slotFile
                            + " could not be confirmed absent; keeping storage unavailable");
                    return new LoadResult.Unavailable("slot file still present after empty summary");
                }
                return LoadResult.Empty.INSTANCE;
            }
            if (!summary.hasRecoverablePayload() || summary.payload() == null) {
                return new LoadResult.Unavailable("unexpected save slot state " + summary.state());
            }
            Map<String, Object> payload = summary.payload();
            if (!FORMAT.equals(payload.get("format"))) {
                return reject("unknown format " + payload.get("format"));
            }
            Object internal = payload.get("internal");
            if (!(internal instanceof String text)) {
                return reject("no internal backup RAM image");
            }
            byte[] internalBytes;
            try {
                internalBytes = Base64.getDecoder().decode(text);
            } catch (IllegalArgumentException damaged) {
                return reject("internal image is not Base64: " + damaged.getMessage());
            }
            byte[] cartridgeBytes = null;
            if (payload.containsKey("cartridge")) {
                Object cartridge = payload.get("cartridge");
                if (!(cartridge instanceof String cartridgeText)) {
                    return reject("cartridge backup RAM image is malformed");
                }
                try {
                    cartridgeBytes = Base64.getDecoder().decode(cartridgeText);
                } catch (IllegalArgumentException damaged) {
                    return reject("cartridge image is not Base64: " + damaged.getMessage());
                }
            }
            Images images = new Images(internalBytes, cartridgeBytes);
            // A file BRAMINIT would stop on (unformatted, unreadable record) cannot come from this host's own
            // commits: it is damage. Set it aside before allowing a fresh writable slot.
            String damage = CdBackupRam.damage(images);
            if (damage != null) {
                return reject(damage);
            }
            return new LoadResult.Loaded(images);
        }

        @Override public void commit(Images images) {
            try {
                saves.writeSlotAsync(GAME, SLOT, payload(images));
            } catch (IOException failure) {
                throw new UncheckedIOException(failure);
            }
        }

        @Override public void commitReset(Images images) {
            try {
                saves.writeSlot(GAME, SLOT, payload(images));
            } catch (IOException failure) {
                throw new UncheckedIOException(failure);
            }
        }

        private static Map<String, Object> payload(Images images) {
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("format", FORMAT);
            payload.put("internal", Base64.getEncoder().encodeToString(images.internal()));
            if (images.cartridge() != null) payload.put("cartridge", Base64.getEncoder().encodeToString(images.cartridge()));
            return payload;
        }

        /**
         * The stored file was structurally unusable: move it aside to a unique {@code .corrupt} backup before
         * starting from formatted backup RAM. If the file path is unknown or moving fails, leave storage
         * unavailable so the existing file is preserved safely.
         */
        private LoadResult reject(String reason) {
            if (slotFile == null) {
                LOG.warning("Sonic CD backup RAM save rejected (" + reason
                        + "); slot path is unknown, keeping storage unavailable to preserve the file");
                return new LoadResult.Unavailable(reason);
            }
            saves.flushPendingWrites();
            try {
                if (Files.notExists(slotFile)) {
                    LOG.warning("Sonic CD backup RAM save rejected (" + reason
                            + "); file is already absent, starting from formatted backup RAM");
                    return LoadResult.Empty.INSTANCE;
                }
                if (!Files.exists(slotFile)) {
                    LOG.warning("Sonic CD backup RAM save rejected (" + reason
                            + "); could not confirm slot file state, keeping storage unavailable");
                    return new LoadResult.Unavailable(reason);
                }
                Path aside = QuarantineFiles.uniqueCorruptSibling(slotFile);
                Files.move(slotFile, aside);
                LOG.warning("Sonic CD backup RAM save rejected (" + reason + "); kept as " + aside
                        + " and starting from formatted backup RAM");
                return LoadResult.Empty.INSTANCE;
            } catch (IOException | IllegalStateException | SecurityException failure) {
                LOG.warning("Sonic CD backup RAM save rejected (" + reason
                        + ") and could not be moved aside (" + failure.getMessage()
                        + "); keeping storage unavailable to preserve the file");
                return new LoadResult.Unavailable(reason);
            }
        }
    }
}
