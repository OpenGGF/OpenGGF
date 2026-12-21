package com.openggf.game.soniccd.backupram;

import com.openggf.game.save.SavePaths;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Arrays;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class TestCdBackupRamControls {

    @Test
    void durableBackupRamReadsAndWritesOnlyItsLaunchRoot(@TempDir Path root) {
        var initial = new byte[CdSaveRecord.FILE_BYTES];
        Path modded = SavePaths.forMods(root, java.util.Set.of("alpha"));
        var plainHost = CdBackupRamHost.durable(root);
        var moddedHost = CdBackupRamHost.durable(modded);
        var moddedRam = CdBackupRam.open(initial, moddedHost, 0);
        moddedRam.initialize();
        moddedRam.writeVariables(new CdSaveVariables(0x0200, 0, 0x70, 6, 0, 0, 0));
        assertTrue(plainHost.load().isEmpty());

        var plainRam = CdBackupRam.open(initial, plainHost, 0);
        plainRam.initialize();
        assertTrue(plainHost.load().isPresent());
        assertEquals(0, plainRam.readSave().variables().savedLevel());
        var reopened = CdBackupRam.open(initial, moddedHost, 0);
        assertEquals(CdBackupRam.Init.READY, reopened.initialize());
        assertEquals(0x0206, reopened.readVariables().savedLevel());
    }

    @Test
    void ramDataResetOnUnavailableHostResetsTemporaryProgressWithoutWritingHost() {
        var initial = new byte[CdSaveRecord.FILE_BYTES];
        var host = new CdBackupRamHost() {
            @Override public Optional<Images> load() { return Optional.empty(); }
            @Override public LoadResult loadState() { return new LoadResult.Unavailable("transient lock"); }
            @Override public void commit(Images images) { fail("unavailable visit must not commit"); }
            @Override public void commitReset(Images images) { fail("unavailable visit must not commitReset"); }
        };

        var ram = CdBackupRam.open(initial, host, 0);
        assertEquals(CdBackupRam.Init.HOST_UNAVAILABLE, ram.initialize());
        assertTrue(ram.saveDisabled());

        var tempProgress = new CdSaveVariables(0x0206, 3, 0x70, 6, 0, 2, 7);
        ram.writeVariables(tempProgress);
        assertEquals(tempProgress, ram.readVariables());

        // Even after restoring a snapshot with saveDisabled=false, RAM DATA must not write to the host.
        ram.rewindAdapter().restore(new CdBackupRam.Snapshot(
                ram.internal().image(), null, false, ram.readSave().encode()));
        assertTrue(ram.saveDisabled());

        ram.resetGameSave();
        assertTrue(ram.saveDisabled());
        assertEquals(CdSaveRecord.decode(initial).variables(), ram.readVariables());
        assertEquals(0, ram.commits());
    }

    @Test
    void healthyRamDataResetCommitsSynchronouslyAndPreservesOtherFilesAndCartridge() {
        var initial = new byte[CdSaveRecord.FILE_BYTES];
        var internal = CdBackupRamVolume.formatted(CdBackupRamVolume.INTERNAL_BYTES);
        byte[] otherFile = CdBackupRamFile.name("OTHERGAME__");
        byte[] otherBytes = new byte[64];
        Arrays.fill(otherBytes, (byte) 0x3C);
        assertTrue(internal.write(otherFile, 0, 1, otherBytes));
        var cart = CdBackupRamVolume.formatted(0x8000);

        AtomicInteger commits = new AtomicInteger();
        AtomicInteger resets = new AtomicInteger();
        boolean[] failReset = {false};
        CdBackupRamHost.Images[] stored = {new CdBackupRamHost.Images(internal.image(), cart.image())};
        var host = new CdBackupRamHost() {
            @Override public Optional<Images> load() { return Optional.of(stored[0]); }
            @Override public void commit(Images images) {
                commits.incrementAndGet();
                stored[0] = images;
            }
            @Override public void commitReset(Images images) {
                if (failReset[0]) throw new UncheckedIOException(new IOException("disk full"));
                resets.incrementAndGet();
                stored[0] = images;
            }
        };

        var ram = CdBackupRam.open(initial, host, 0);
        assertEquals(CdBackupRam.Init.READY, ram.initialize());
        var progress = new CdSaveVariables(0x040C, 0x0F, 0x70, 12, 0, 3, 0x1F);
        ram.writeVariables(progress);
        assertEquals(progress, ram.readVariables());

        // Failed reset propagates disk error without mutating in-memory progress.
        failReset[0] = true;
        assertThrows(UncheckedIOException.class, ram::resetGameSave);
        assertEquals(progress, ram.readVariables());
        assertEquals(0, resets.get());

        // Confirmed reset succeeds, restores defaults, and preserves other files and the cartridge.
        failReset[0] = false;
        ram.resetGameSave();
        assertEquals(1, resets.get());
        assertEquals(CdSaveRecord.decode(initial).variables(), ram.readVariables());
        assertArrayEquals(otherBytes, ram.internal().read(otherFile).orElseThrow());
        assertArrayEquals(cart.image(), ram.cartridge().image());
    }

    @Test
    void hostUnavailableIsDistinctFromMediaOutcomesAndHealthyRewindCommitsNothing() {
        var initial = new byte[CdSaveRecord.FILE_BYTES];

        // Genuine FULL internal backup RAM stays Init.FULL (not HOST_UNAVAILABLE).
        var fullVol = CdBackupRamVolume.formatted(CdBackupRamVolume.INTERNAL_BYTES);
        int free = fullVol.freeBlocks();
        assertTrue(fullVol.write(CdBackupRamFile.name("FILLER_____"), 0, free, new byte[free * CdBackupRamVolume.BLOCK]));
        var fullRam = CdBackupRam.open(initial, readOnlyHost(fullVol.image(), null), 0);
        assertEquals(CdBackupRam.Init.FULL, fullRam.initialize());
        assertFalse(CdBackupRam.Init.FULL.fatal());
        assertTrue(fullRam.saveDisabled());

        // Unformatted internal and cartridge volumes stay fatal media outcomes.
        var unformattedInternal = CdBackupRam.open(initial, readOnlyHost(new byte[CdBackupRamVolume.INTERNAL_BYTES], null), 0);
        assertEquals(CdBackupRam.Init.INTERNAL_UNFORMATTED, unformattedInternal.initialize());
        assertTrue(CdBackupRam.Init.INTERNAL_UNFORMATTED.fatal());

        var okInternal = CdBackupRamVolume.formatted(CdBackupRamVolume.INTERNAL_BYTES).image();
        var unformattedCart = CdBackupRam.open(initial, readOnlyHost(okInternal, new byte[0x8000]), 0);
        assertEquals(CdBackupRam.Init.CART_UNFORMATTED, unformattedCart.initialize());
        assertTrue(CdBackupRam.Init.CART_UNFORMATTED.fatal());

        // Healthy rewind restores device bytes without issuing a host commit.
        AtomicInteger commitCount = new AtomicInteger();
        var sessionHost = new CdBackupRamHost() {
            @Override public Optional<Images> load() { return Optional.empty(); }
            @Override public void commit(Images images) { commitCount.incrementAndGet(); }
        };
        var healthy = CdBackupRam.open(initial, sessionHost, 0);
        assertEquals(CdBackupRam.Init.READY, healthy.initialize());
        var before = healthy.rewindAdapter().capture();
        int commitsBefore = commitCount.get();
        var progress = new CdSaveVariables(0x0309, 7, 0x70, 9, 0, 2, 7);
        healthy.writeVariables(progress);
        assertEquals(commitsBefore + 1, commitCount.get());
        healthy.rewindAdapter().restore(before);
        assertEquals(CdSaveRecord.decode(initial).variables(), healthy.readVariables());
        assertEquals(commitsBefore + 1, commitCount.get(), "rewind restore must not commit to host");
    }

    private static CdBackupRamHost readOnlyHost(byte[] internal, byte[] cartridge) {
        return new CdBackupRamHost() {
            @Override public Optional<Images> load() { return Optional.of(new Images(internal, cartridge)); }
            @Override public void commit(Images images) { }
        };
    }
}
