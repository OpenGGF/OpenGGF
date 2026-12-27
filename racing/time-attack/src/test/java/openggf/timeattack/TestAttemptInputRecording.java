package openggf.timeattack;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class TestAttemptInputRecording {
    @Test
    void checkedDecoderRejectsTrailingBytesInvalidMasksAndOversizedPayloads() throws Exception {
        AttemptInputRecording recording=new AttemptInputRecording(start());recording.appendFrame(0x08,false);
        byte[] encoded=recording.encode();
        assertThrows(java.io.IOException.class,()->AttemptInputRecording.decodeChecked(java.util.Arrays.copyOf(encoded,encoded.length+1)));
        encoded[encoded.length-1]=(byte)0x80;
        assertThrows(java.io.IOException.class,()->AttemptInputRecording.decodeChecked(encoded));
        assertThrows(java.io.IOException.class,()->AttemptInputRecording.decodeChecked(new byte[AttemptInputRecording.MAX_ENCODED_BYTES+1]));
    }

    @Test
    void checkedDecoderRejectsNoncanonicalUtfBeforeHashingCanThrowUncheckedIo() throws Exception {
        var bytes=new java.io.ByteArrayOutputStream();
        try(var output=new java.io.DataOutputStream(bytes)) {
            output.writeByte(AttemptInputRecording.FORMAT_VERSION);
            output.writeUTF("s3k");output.writeByte(0);output.writeByte(0);output.writeUTF("sonic");
            // DataInputStream accepts raw NUL bytes, but canonical modified UTF needs twice the bytes.
            // Re-encoding this decoded value would exceed writeUTF's unsigned-short limit.
            output.writeShort(40000);output.write(new byte[40000]);
            output.writeUTF("ACT");output.writeUTF("TIME_ATTACK");output.writeUTF("NORMAL");
            output.writeUTF("FAST_FROM_START");output.writeBoolean(false);output.writeInt(0);output.writeByte(0);
        }
        assertTrue(bytes.size()<AttemptInputRecording.MAX_ENCODED_BYTES);
        assertThrows(java.io.IOException.class,()->AttemptInputRecording.decodeChecked(bytes.toByteArray()));
    }
    @Test
    void arenaOptionsAreRecordedAndHashedWhileVersionThreeStillDecodes() throws Exception {
        java.util.function.IntFunction<AttemptInputRecording> arena = laps -> {
            var rec = new AttemptInputRecording(new AttemptStartDescriptor("s3k", 4, 0, "sonic", "fp",
                    com.openggf.mods.run.TrackKind.ARENA, CompetitionRoomSettings.Mode.COMPETITION,
                    com.openggf.game.arena.MonitorRule.OFF,
                    com.openggf.game.session.GameplayRunPolicy.DeathRestart.FAST_FROM_CHECKPOINT, false,
                    new com.openggf.game.arena.ArenaOptions(com.openggf.game.arena.ArenaMode.MATCH_RACE, laps)));
            rec.appendFrame(3, false);
            return rec;
        };
        var seven = arena.apply(7);
        var decoded = AttemptInputRecording.decodeChecked(seven.encode());
        assertEquals(seven.start(), decoded.start());
        assertEquals(7, decoded.start().arenaOptions().laps());
        assertFalse(java.util.Arrays.equals(seven.sha256(), arena.apply(5).sha256()), "the lap total is hashed");
        // A version 3 recording (no arena options) decodes as the native default and re-encodes unchanged.
        var bytes = new java.io.ByteArrayOutputStream();
        try (var out = new java.io.DataOutputStream(bytes)) {
            out.writeByte(3); out.writeUTF("s3k"); out.writeByte(0); out.writeByte(0); out.writeUTF("sonic");
            out.writeUTF("fp"); out.writeUTF("ARENA"); out.writeUTF("COMPETITION"); out.writeUTF("COMPETITION_ITEMS");
            out.writeUTF("FAST_FROM_CHECKPOINT"); out.writeBoolean(false); out.writeInt(1); out.writeByte(0);
            out.writeShort(0);
        }
        var legacy = AttemptInputRecording.decodeChecked(bytes.toByteArray());
        assertEquals(com.openggf.game.arena.ArenaOptions.DEFAULT, legacy.start().arenaOptions());
        assertArrayEquals(bytes.toByteArray(), legacy.encode());
    }

    @Test
    void actAttemptsCarryNoArenaOptions() {
        assertThrows(IllegalArgumentException.class, () -> new AttemptStartDescriptor("s3k", 0, 0, "sonic", "fp",
                com.openggf.mods.run.TrackKind.ACT, CompetitionRoomSettings.Mode.TIME_ATTACK,
                com.openggf.game.arena.MonitorRule.NORMAL,
                com.openggf.game.session.GameplayRunPolicy.DeathRestart.FAST_FROM_START, false,
                new com.openggf.game.arena.ArenaOptions(com.openggf.game.arena.ArenaMode.MATCH_RACE, 3)));
    }

    private static AttemptStartDescriptor start() {
        return new AttemptStartDescriptor("s3k", 0, 0, "sonic", "0.6:cafe1234");
    }

    @Test
    void recordsIdleFramesFromSpawn() {
        AttemptInputRecording rec = new AttemptInputRecording(start());
        rec.appendFrame(0, false);            // spawn frame, idle
        rec.appendFrame(0, false);
        rec.appendFrame(0x08, false);         // first input (RIGHT) at frame 2
        assertEquals(3, rec.frameCount());
        assertEquals(0, rec.heldMaskAt(0));
        assertEquals(0x08, rec.heldMaskAt(2));
    }

    @Test
    void ordinaryPressesMatchVersionFourByteForByte() throws Exception {
        // Captured from the version 4 encoder at 0922bded5483.
        byte[] original = java.util.HexFormat.of().parseHex(
                "04000373336b00000005736f6e6963000c302e363a63616665313233340003414354"
                + "000b54494d455f41545441434b00064e4f524d414c000f464153545f46524f4d5f"
                + "535441525400000a4d415443485f524143450500000007002818182810000000");
        var recording = new AttemptInputRecording(start());
        int[] masks = {0, 8, 24, 24, 8, 16, 0};
        for (int i = 0; i < masks.length; i++) {
            recording.appendFrame(masks[i], masks[i] == 8, i == 2 || i == 5);
        }
        assertArrayEquals(original, recording.encode());
        var decoded = AttemptInputRecording.decodeChecked(original);
        assertArrayEquals(original, decoded.encode());
        for (int i = 0; i < masks.length; i++) assertEquals(i == 2 || i == 5, decoded.jumpPressedAt(i));
    }

    @Test
    void extraPressesNeedVersionFiveAndNeverEnterTheHeldMask() throws Exception {
        var held = new AttemptInputRecording(start());
        var overlap = new AttemptInputRecording(start());
        for (int i = 0; i < 4; i++) {
            held.appendFrame(0x18, true);
            overlap.appendFrame(0x18, true, i != 2);
        }
        assertEquals(4, held.encode()[0]);
        assertArrayEquals(held.encode(), AttemptInputRecording.decodeChecked(held.encode()).encode());
        assertEquals(5, overlap.encode()[0]);
        assertFalse(java.util.Arrays.equals(held.sha256(), overlap.sha256()));
        var decoded = AttemptInputRecording.decodeChecked(overlap.encode());
        assertArrayEquals(overlap.sha256(), decoded.sha256());
        for (int i = 0; i < 4; i++) {
            assertEquals(0x38, decoded.heldMaskAt(i));
            assertEquals(i != 2, decoded.jumpPressedAt(i));
        }
    }

    @Test
    void overrideRequiresHeldJumpAndVersionFive() throws Exception {
        var rec = new AttemptInputRecording(start());
        rec.appendFrame(0x10, false);
        rec.appendFrame(0x10, false, true);
        byte[] bytes = rec.encode();
        int second = bytes.length - 3; // followed by the two-byte event count
        bytes[0] = 4;
        assertThrows(java.io.IOException.class, () -> AttemptInputRecording.decodeChecked(bytes));
        bytes[0] = 5;
        bytes[second] = 0x40;
        assertThrows(java.io.IOException.class, () -> AttemptInputRecording.decodeChecked(bytes));
        bytes[second] = 0x50;
        bytes[second - 1] = 0;
        assertFalse(AttemptInputRecording.decodeChecked(bytes).jumpPressedAt(1));
        bytes[second] = (byte) 0xD0;
        assertThrows(java.io.IOException.class, () -> AttemptInputRecording.decodeChecked(bytes));
        bytes[second] = 0x10;
        assertThrows(java.io.IOException.class, () -> AttemptInputRecording.decodeChecked(bytes));
    }

    @Test
    void foldsStartHeldIntoBit5() {
        AttemptInputRecording rec = new AttemptInputRecording(start());
        rec.appendFrame(0x10, true);
        assertEquals(0x30, rec.heldMaskAt(0));
    }

    @Test
    void encodeDecodeRoundTripsAndHashIsStable() {
        AttemptInputRecording rec = new AttemptInputRecording(start());
        rec.appendFrame(0, false);
        rec.appendFrame(0x0C, false);
        byte[] encoded = rec.encode();
        AttemptInputRecording back = AttemptInputRecording.decode(encoded);
        assertEquals(rec.frameCount(), back.frameCount());
        assertEquals(start(), back.start());
        assertArrayEquals(rec.sha256(), back.sha256());
        assertEquals(32, rec.sha256().length);
    }

    @Test
    void hashChangesWhenAnyMaskChanges() {
        AttemptInputRecording a = new AttemptInputRecording(start());
        a.appendFrame(0x08, false);
        AttemptInputRecording b = new AttemptInputRecording(start());
        b.appendFrame(0x04, false);
        assertFalse(java.util.Arrays.equals(a.sha256(), b.sha256()));
    }

    @Test
    void decodeRejectsHostileFrameLength() {
        AttemptInputRecording rec = new AttemptInputRecording(start());
        rec.appendFrame(0x08, false);
        byte[] encoded = rec.encode();
        // The frame-count int is the 4 bytes immediately before the single mask byte.
        int lengthOffset = encoded.length - 1 - 1 - 4;
        encoded[lengthOffset] = (byte) 0x7F; // claim ~2 billion frames
        assertThrows(java.io.UncheckedIOException.class, () -> AttemptInputRecording.decode(encoded));
    }

    @Test
    void heldMaskReadsDoNotAllocateARecordingCopyPerFrame() {
        AttemptInputRecording rec = new AttemptInputRecording(start());
        for (int frame = 0; frame < 8_192; frame++) {
            rec.appendFrame(frame, (frame & 32) != 0);
        }
        var bean = (com.sun.management.ThreadMXBean)
                java.lang.management.ManagementFactory.getThreadMXBean();
        org.junit.jupiter.api.Assumptions.assumeTrue(bean.isThreadAllocatedMemorySupported());
        if (!bean.isThreadAllocatedMemoryEnabled()) {
            bean.setThreadAllocatedMemoryEnabled(true);
        }
        long thread = Thread.currentThread().threadId();
        org.junit.jupiter.api.Assumptions.assumeTrue(
                bean.isThreadAllocatedMemoryEnabled()
                        && bean.getThreadAllocatedBytes(thread) >= 0);

        int checksum = 0;
        long before = bean.getThreadAllocatedBytes(thread);
        for (int frame = 0; frame < rec.frameCount(); frame++) {
            checksum += rec.heldMaskAt(frame);
        }
        long allocated = bean.getThreadAllocatedBytes(thread) - before;

        assertTrue(checksum > 0);
        assertTrue(allocated < 64 * 1024,
                "sequential verifier reads allocated " + allocated + " bytes");
    }
}
