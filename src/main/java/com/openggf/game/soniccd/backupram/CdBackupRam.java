package com.openggf.game.soniccd.backupram;

import com.openggf.game.rewind.RewindSnapshottable;

import java.util.Arrays;
import java.util.Objects;
import java.util.Optional;

/**
 * Sonic CD's backup RAM for one session: the internal device and an optional RAM cartridge
 * ({@link CdBackupRamVolume}), the {@code saveDisabled} fallback and its temporary save buffer, and the
 * game's save operations in the order the native programs run them. Records are encoded by
 * {@link CdSaveRecord}; durable storage is {@link CdBackupRamHost}'s. After each game-driven change the
 * changed device bytes go to the host once; a rewind restore replaces the bytes and commits nothing.
 */
public final class CdBackupRam {
    /** How {@code BRAMINIT} (Backup RAM/Initialization/Main.asm:51-110) ends. */
    public enum Init {
        /** Save data found and read, or created; saving enabled. */
        READY,
        /** {@code BuRAMFull} (Initialization/Main.asm:146-161): no room; the message waits for a button, then saving is disabled. */
        FULL,
        /** Host storage could not be read or safely preserved; this visit uses temporary progress and writes nothing. */
        HOST_UNAVAILABLE,
        /** {@code BuRAMCorrupted} (Initialization/Main.asm:119-125): the message, then {@code ErrorLoop} forever. */
        CORRUPTED,
        /** {@code InternalUnformatted} (Initialization/Main.asm:128-134), then {@code ErrorLoop}. */
        INTERNAL_UNFORMATTED,
        /** {@code CartUnformatted} (Initialization/Main.asm:137-143), then {@code ErrorLoop}. */
        CART_UNFORMATTED;

        /** The native program never returns from these. */
        public boolean fatal() { return this != READY && this != FULL && this != HOST_UNAVAILABLE; }
    }

    private final CdBackupRamVolume internal;
    private final CdBackupRamVolume cartridge;
    private final byte[] initialRecord;
    private final CdBackupRamHost host;
    /** Host storage was unavailable at startup: keep durable storage unwritable for the entire visit. */
    private final boolean hostUnavailable;
    /** {@code saveDisabled} bit 0 (Main CPU Variables.inc:37). */
    private boolean saveDisabled;
    /** {@code SaveDataTemp} (System.inc:372): the save while backup RAM is disabled. */
    private final byte[] temp = new byte[CdSaveRecord.FILE_BYTES];
    private byte[] committedInternal;
    private byte[] committedCartridge;
    private int commits;

    private CdBackupRam(CdBackupRamVolume internal, CdBackupRamVolume cartridge, byte[] initialRecord,
                        CdBackupRamHost host, boolean hostUnavailable) {
        this.internal = internal;
        this.cartridge = cartridge;
        this.initialRecord = initialRecord.clone();
        this.host = host;
        this.hostUnavailable = hostUnavailable;
        this.saveDisabled = hostUnavailable;
        if (hostUnavailable) {
            System.arraycopy(this.initialRecord, 0, temp, 0, temp.length);
        }
        committedInternal = internal.image();
        committedCartridge = cartridge == null ? null : cartridge.image();
    }

    /**
     * The session's devices: the host's stored images, else a freshly formatted 8 KiB internal device
     * (and a formatted cartridge of {@code cartridgeBytes} when one is attached, 0 for none).
     * When host storage is unavailable, the session keeps temporary progress and never writes back.
     *
     * @param initialRecord {@link CdBackupRamAssets#initialRecord}, the {@code InitSaveData} bytes from the disc
     */
    public static CdBackupRam open(byte[] initialRecord, CdBackupRamHost host, int cartridgeBytes) {
        Objects.requireNonNull(host, "host");
        CdBackupRamHost.LoadResult loaded = host.loadState();
        boolean hostUnavailable = loaded instanceof CdBackupRamHost.LoadResult.Unavailable;
        CdBackupRamHost.Images stored = loaded instanceof CdBackupRamHost.LoadResult.Loaded(var images) ? images : null;
        CdBackupRamVolume internal = stored != null
                ? CdBackupRamVolume.of(stored.internal())
                : CdBackupRamVolume.formatted(CdBackupRamVolume.INTERNAL_BYTES);
        CdBackupRamVolume cartridge = null;
        if (stored != null && stored.cartridge() != null) cartridge = CdBackupRamVolume.of(stored.cartridge());
        else if (cartridgeBytes > 0) cartridge = CdBackupRamVolume.formatted(cartridgeBytes);
        return new CdBackupRam(internal, cartridge, initialRecord, host, hostUnavailable);
    }

    /**
     * Why stored images would stop BRAMINIT ({@link #initialize}), or null when they pass its checks. The durable
     * host uses it to set a damaged save file aside (host policy, not the firmware's: native BRAMINIT stops on its
     * unformatted or corrupted message, Initialization/Main.asm:119-163).
     */
    static String damage(CdBackupRamHost.Images images) {
        try {
            if (images.internal() == null || images.internal().length != CdBackupRamVolume.INTERNAL_BYTES) {
                return "internal image is " + (images.internal() == null ? "absent" : images.internal().length + " bytes");
            }
            CdBackupRamVolume internal = CdBackupRamVolume.of(images.internal());
            if (!internal.isFormatted()) return "internal backup RAM is not formatted";
            if (internal.search(CdSaveRecord.FILE_NAME).isPresent()) {
                Optional<byte[]> read = internal.read(CdSaveRecord.FILE_NAME);
                if (read.isEmpty() || read.get().length != CdSaveRecord.FILE_BYTES) return "the save record does not read back";
            }
            if (images.cartridge() != null && !CdBackupRamVolume.of(images.cartridge()).isFormatted()) {
                return "cartridge backup RAM is not formatted";
            }
            return null;
        } catch (IllegalArgumentException | IndexOutOfBoundsException unreadable) {
            // A user's save file is outside input: a bad size or directory reads as damage, not a crash.
            return "unreadable image: " + unreadable.getMessage();
        }
    }

    public CdBackupRamVolume internal() { return internal; }

    /** The RAM cartridge, or null when none is attached ({@code DetectRAMCart} not found, Main CPU Functions.asm:364-470). */
    public CdBackupRamVolume cartridge() { return cartridge; }

    public boolean saveDisabled() { return saveDisabled; }

    /** Device images sent to the host so far (each one a game-driven change). */
    public int commits() { return commits; }

    /**
     * {@code BRAMINIT} as IPX runs it at start-up ({@code SCMD_BURAMINIT}, IPX.asm:41-45): {@code InitBuRAM},
     * then search, read or create {@code SONICCD____}. IPX sets {@code saveDisabled} when it does not return 0.
     */
    public Init initialize() {
        if (hostUnavailable) {
            saveDisabled = true;
            System.arraycopy(initialRecord, 0, temp, 0, temp.length);
            return Init.HOST_UNAVAILABLE;
        }
        // InitBuRAM (Main CPU Functions.asm:307-361): a found but unformatted cartridge is -2; then internal.
        if (cartridge != null && !cartridge.isFormatted()) return Init.CART_UNFORMATTED;
        if (!internal.isFormatted()) return Init.INTERNAL_UNFORMATTED;
        Init result;
        if (internal.search(CdSaveRecord.FILE_NAME).isPresent()) {
            Optional<byte[]> read = internal.read(CdSaveRecord.FILE_NAME);           // ReadBuRAM; bne BuRAMCorrupted
            if (read.isEmpty() || read.get().length != CdSaveRecord.FILE_BYTES) return Init.CORRUPTED;
            saveDisabled = false;
            System.arraycopy(read.get(), 0, temp, 0, temp.length);                    // Cmd_ReadSaveData: WriteTempSaveData
            result = Init.READY;
        } else {
            // .NotFound (Initialization/Main.asm:90-102): InitSaveData, WriteBuRAM (BRMWRITE then BRMVERIFY).
            boolean written = internal.write(CdSaveRecord.FILE_NAME, 0, CdSaveRecord.FILE_BLOCKS, initialRecord)
                    && internal.verify(CdSaveRecord.FILE_NAME, CdSaveRecord.FILE_BLOCKS, initialRecord);
            System.arraycopy(initialRecord, 0, temp, 0, temp.length);                 // JmpTo_WriteSaveData writes temp either way
            if (written) {
                saveDisabled = false;
                internal.write(CdSaveRecord.FILE_NAME, 0, CdSaveRecord.FILE_BLOCKS, initialRecord);
                result = Init.READY;
            } else {
                saveDisabled = true;
                internal.delete(CdSaveRecord.FILE_NAME);                              // DeleteBuRAM
                result = Init.FULL;
            }
        }
        commitIfChanged();
        return result;
    }

    /**
     * IPX {@code GetBuRAMData} (IPX.asm:1437-1446): {@code SCMD_READSAVE} ({@code SPCmd_ReadSaveData},
     * SPX.asm:668-685, BRMREAD into Word RAM) or {@code SCMD_RDTEMPSAVE} when saving is disabled.
     */
    public CdSaveRecord readSave() {
        if (hostUnavailable || saveDisabled) return CdSaveRecord.decode(temp);
        Optional<byte[]> read = internal.read(CdSaveRecord.FILE_NAME);
        // .ReadData: bcs .ReadData -- native retries a failed read forever; it never returns.
        if (read.isEmpty()) throw new IllegalStateException("SONICCD____ is missing: SPCmd_ReadSaveData retries BRMREAD forever (SPX.asm:675-683)");
        return CdSaveRecord.decode(read.get());
    }

    /**
     * {@code SCMD_WRITESAVE} ({@code SPCmd_WriteSaveData}, SPX.asm:689-706: BRMWRITE "SONICCD____", mode 0, 11
     * blocks) or {@code SCMD_WRTEMPSAVE} (SPX.asm:728-741) when saving is disabled.
     */
    public void writeSave(CdSaveRecord record) {
        byte[] bytes = record.encode();
        if (hostUnavailable || saveDisabled) {
            System.arraycopy(bytes, 0, temp, 0, temp.length);
            return;
        }
        // .WriteData: bcs .WriteData -- native retries forever when the write does not fit.
        if (!internal.write(CdSaveRecord.FILE_NAME, 0, CdSaveRecord.FILE_BLOCKS, bytes)) {
            throw new IllegalStateException("No room for SONICCD____: SPCmd_WriteSaveData retries BRMWRITE forever (SPX.asm:696-703)");
        }
        commitIfChanged();
    }

    /** Restore this game's record to disc defaults, preserving other files and the RAM cartridge. */
    void resetGameSave() {
        if (hostUnavailable || saveDisabled) {
            System.arraycopy(initialRecord, 0, temp, 0, temp.length);
            return;
        }
        CdBackupRamVolume reset = CdBackupRamVolume.of(internal.image());
        if (!reset.write(CdSaveRecord.FILE_NAME, 0, CdSaveRecord.FILE_BLOCKS, initialRecord)) {
            throw new java.io.UncheckedIOException(new java.io.IOException("No room for the Sonic CD save"));
        }
        byte[] now = reset.image();
        byte[] cart = cartridge == null ? null : cartridge.image();
        host.commitReset(new CdBackupRamHost.Images(now, cart));
        internal.restore(now);
        committedInternal = now;
        committedCartridge = cart;
        System.arraycopy(initialRecord, 0, temp, 0, temp.length);
        commits++;
    }

    /** IPX {@code ReadSaveData} (IPX.asm:1420-1432). */
    public CdSaveVariables readVariables() { return readSave().variables(); }

    /** IPX {@code WriteSaveData} (IPX.asm:1448-1475): read the record back, store the variables, write it. */
    public void writeVariables(CdSaveVariables variables) {
        CdSaveRecord record = readSave();
        record.store(variables);
        writeSave(record);
    }

    /** A manager operation changed a device: send it to the host. */
    public void deviceChanged() { commitIfChanged(); }

    private void commitIfChanged() {
        if (hostUnavailable) return;
        byte[] now = internal.image();
        byte[] cart = cartridge == null ? null : cartridge.image();
        if (Arrays.equals(now, committedInternal) && Arrays.equals(cart, committedCartridge)) return;
        committedInternal = now;
        committedCartridge = cart;
        commits++;
        host.commit(new CdBackupRamHost.Images(now, cart));
    }

    /** Immutable device images and temporary progress, shared by unchanged rewind checkpoints. */
    public record Snapshot(byte[] internal, byte[] cartridge, boolean saveDisabled, byte[] temp) {
        public Snapshot {
            internal = internal.clone();
            cartridge = cartridge == null ? null : cartridge.clone();
            temp = temp.clone();
        }

        @Override public byte[] internal() { return internal.clone(); }
        @Override public byte[] cartridge() { return cartridge == null ? null : cartridge.clone(); }
        @Override public byte[] temp() { return temp.clone(); }
    }

    /** The scene follows the currently attached RAM. Keep its last image with that owner. */
    public RewindSnapshottable<Snapshot> rewindAdapter() { return rewindAdapter; }

    private final RewindSnapshottable<Snapshot> rewindAdapter = new RewindSnapshottable<>() {
        private Snapshot last;
        private int lastInternal, lastCartridge;

        @Override public String key() { return "soniccd.backupRam"; }

        private void remember(Snapshot snapshot) {
            last = snapshot;
            lastInternal = internal.version();
            if (cartridge != null) lastCartridge = cartridge.version();
        }

        @Override public Snapshot capture() {
            if (last == null || lastInternal != internal.version()
                    || (cartridge != null && lastCartridge != cartridge.version())
                    || last.saveDisabled() != saveDisabled || !Arrays.equals(last.temp, temp)) {
                remember(CdBackupRamVolume.snapshot(internal, cartridge, saveDisabled, temp));
            }
            return last;
        }

        @Override public void restore(Snapshot s) {
            internal.restore(s.internal);
            if (cartridge != null && s.cartridge != null) cartridge.restore(s.cartridge);
            saveDisabled = hostUnavailable || s.saveDisabled();
            System.arraycopy(s.temp, 0, temp, 0, temp.length);

            // A replacement owner can have a different cartridge or a read-only host.
            boolean exact = (cartridge == null) == (s.cartridge == null)
                    && saveDisabled == s.saveDisabled() && temp.length == s.temp.length;
            remember(exact ? s
                    : CdBackupRamVolume.snapshot(internal, cartridge, saveDisabled, temp));
            // The volumes copied these bytes. Keep the immutable originals for change detection
            // so restoring and replaying unchanged frames never send a save to the host.
            committedInternal = last.internal;
            committedCartridge = last.cartridge;
        }
    };
}
