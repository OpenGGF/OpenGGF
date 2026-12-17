package com.openggf.game.sonic3k.competition;

import com.openggf.game.save.SaveManager;
import com.openggf.game.save.SaveSlotState;
import com.openggf.game.save.SaveSlotSummary;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HexFormat;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

/** A Competition visit writes its records only over a healthy or empty slot. */
class TestS3kCompetitionRecordWriter {
    private static final String KEY = "s3k-competition";

    @TempDir
    Path root;

    @Test
    void healthyAndEmptySlotsTakeNewRecords() throws Exception {
        var saves = new SaveManager(root);
        var empty = saves.readSlotSummary(KEY, 0);
        assertEquals(SaveSlotState.EMPTY, empty.state());
        S3kNativeTitleModeProvider.recordWriter(empty, saves, KEY).accept(records(1));
        saves.flushPendingWrites();
        assertEquals(hex(1), saves.readSlotSummary(KEY, 0).payload().get("nativeRecords"));

        var valid = saves.readSlotSummary(KEY, 0);
        assertEquals(SaveSlotState.VALID, valid.state());
        S3kNativeTitleModeProvider.recordWriter(valid, saves, KEY).accept(records(2));
        saves.flushPendingWrites();
        assertEquals(hex(2), saves.readSlotSummary(KEY, 0).payload().get("nativeRecords"));
    }

    @Test
    void unreadableOrHashInvalidRecordsAreNotReplacedByDefaults() throws Exception {
        var saves = new SaveManager(root);
        saves.writeSlot(KEY, 0, Map.of("nativeRecords", hex(7)));
        Path file = root.resolve(KEY).resolve("slot0.json");
        Files.writeString(file, Files.readString(file).replace(hex(7), hex(8)));
        byte[] stored = Files.readAllBytes(file);

        var tampered = saves.readSlotSummary(KEY, 0);
        assertEquals(SaveSlotState.HASH_WARNING, tampered.state());
        S3kNativeTitleModeProvider.recordWriter(tampered, saves, KEY).accept(records(1));
        S3kNativeTitleModeProvider.recordWriter(SaveSlotSummary.unavailable(0), saves, KEY).accept(records(1));
        saves.flushPendingWrites();

        assertArrayEquals(stored, Files.readAllBytes(file));
    }

    private static byte[] records(int fill) {
        byte[] block = new byte[S3kCompetitionRecords.BYTE_COUNT];
        java.util.Arrays.fill(block, (byte) fill);
        return block;
    }

    private static String hex(int fill) {
        return HexFormat.of().formatHex(records(fill));
    }
}
