package com.openggf.isolation;

import com.openggf.mods.catalogue.ModCatalogue;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;

/**
 * Single request in flight. The player allocates picture storage once. No worker-chosen
 * dimensions, message types, object graphs, paths, text or compression formats while playing.
 * {@link SharedLevelCard} is the one exception, with its own limits.
 */
final class SessionWire {
    private SessionWire() { }

    static final int MAGIC = 0x47474609;
    static final int PACK_CHECKED = 0x50414301;
    private static final int MAX_LISTING_BYTES = 64 * 1024;
    static final int HELLO = 0x48454c01;
    static final int READY = 0x52445901;
    static final int STEP = 1;
    static final int SAVE_AND_EXIT = 2;
    static final int FRAME = 3;
    static final int SAVED = 4;
    static final int CHECKPOINT = 5;
    static final int START_GAME = 6;
    static final int CHECK_PACK = 7;
    static final int CHECK_MARKET = 8;
    static final int READ_LEVEL = 9;
    static final int WIDTH = 320;
    static final int HEIGHT = 224;
    static final int VIDEO_BYTES = WIDTH * HEIGHT * 4;
    static final int AUDIO_RATE = 48_000;
    static final int MAX_AUDIO_FRAMES = 4096;
    static final int MAX_SAVE = 8 << 20;

    static void sendVersion(DataOutputStream out) throws IOException {
        out.writeInt(MAGIC);
        out.write(buildId());
        out.flush();
    }

    static void checkVersion(DataInputStream in) throws IOException {
        expect(in.readInt(), MAGIC);
        byte[] build = new byte[32];
        in.readFully(build);
        if (!java.util.Arrays.equals(build, buildId())) throw new IOException("Worker build mismatch");
    }

    /** Compare builds before admitting packages. This is a compatibility check, not attestation. */
    static byte[] buildId() {
        var build = com.openggf.version.AppVersion.identity();
        return SessionPlan.digest().digest((build.baseVersion() + "\n" + build.commit() + "\n" + build.dirty())
                .getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    static void start(DataOutputStream out, SessionPlan selection, byte[] save, SessionSettings settings)
            throws IOException {
        out.writeByte(START_GAME);
        writePlan(out, selection, save, settings);
    }

    static void writePlan(DataOutputStream out, SessionPlan selection, byte[] save, SessionSettings settings)
            throws IOException {
        settings.send(out);
        out.writeBoolean(selection.startAtHub());
        out.writeByte(selection.artifacts().size());
        for (var artifact : selection.artifacts()) artifact.send(out);
        out.writeByte(selection.cartridges().size());
        for (var cartridge : selection.cartridges()) cartridge.send(out);
        writeSave(out, save);
        out.flush();
    }

    /** A validation request sends only one signed data pack. No settings, game bytes or save. */
    static void checkPack(DataOutputStream out, SessionPlan.Artifact pack) throws IOException {
        if (pack.dataPack() == null) throw new IOException("Expected a data pack");
        out.writeByte(CHECK_PACK);
        pack.send(out);
        out.flush();
    }

    static void writeListing(DataOutputStream out, ModCatalogue.Release listing) throws IOException {
        if (listing == null) {
            out.writeInt(0);
            return;
        }
        byte[] json = ModCatalogue.mapper().writeValueAsBytes(listing);
        out.writeInt(bounded(json.length, 1, MAX_LISTING_BYTES));
        out.write(json);
    }

    static ModCatalogue.Release readListing(DataInputStream in) throws IOException {
        int length = bounded(in.readInt(), 0, MAX_LISTING_BYTES);
        if (length == 0) return null;
        byte[] bytes = new byte[length];
        in.readFully(bytes);
        return ModCatalogue.mapper().readValue(bytes, ModCatalogue.Release.class);
    }

    static void expect(int actual, int expected) throws IOException {
        if (actual != expected) throw new IOException("Invalid session response");
    }

    static int bounded(int value, int min, int max) throws IOException {
        if (value < min || value > max) throw new IOException("Session limit exceeded");
        return value;
    }

    static byte[] readSave(DataInputStream in) throws IOException {
        byte[] bytes = new byte[bounded(in.readInt(), 0, MAX_SAVE)];
        in.readFully(bytes);
        return bytes;
    }

    static void writeSave(DataOutputStream out, byte[] bytes) throws IOException {
        out.writeInt(bounded(bytes.length, 0, MAX_SAVE));
        out.write(bytes);
    }

    static void request(DataOutputStream out, int sequence, SessionInput pad) throws IOException {
        out.writeByte(STEP);
        out.writeInt(sequence);
        pad.write(out);
        out.flush();
    }

    /** The answer to {@link #READ_LEVEL}. A {@link SharedLevelCard} follows LEVEL, nothing the others. */
    enum LevelAnswer {
        LEVEL, OTHER_PACKAGE, DAMAGED, INVALID, TOO_BIG;
        private static final LevelAnswer[] VALUES = values();
        static LevelAnswer read(DataInputStream in) throws IOException {
            return VALUES[bounded(in.readUnsignedByte(), 0, VALUES.length - 1)];
        }
    }

    /**
     * Layout hint only. All three layouts retain the player-owned Pause control. OVER says that the
     * shared level was left or finished, so that the player can close the game.
     */
    enum Controls {
        BUTTONS, MENU, BUTTONS_WITH_REWIND, OVER;
        private static final Controls[] VALUES = values();
        static Controls read(DataInputStream in) throws IOException {
            return VALUES[bounded(in.readUnsignedByte(), 0, VALUES.length - 1)];
        }
    }

    /** Reused by the host. Audio and video bytes are opaque to the protocol. */
    static final class Picture {
        final byte[] rgba = new byte[VIDEO_BYTES];
        private final byte[] audio = new byte[MAX_AUDIO_FRAMES * 4];
        final short[] pcm = new short[MAX_AUDIO_FRAMES * 2];
        int frames;
        Controls controls = Controls.BUTTONS;

        void read(DataInputStream in, int sequence) throws IOException {
            expect(in.readUnsignedByte(), FRAME);
            expect(in.readInt(), sequence);
            frames = bounded(in.readInt(), 0, MAX_AUDIO_FRAMES);
            controls = Controls.read(in);
            in.readFully(rgba);
            in.readFully(audio, 0, frames * 4);
            ByteBuffer.wrap(audio).asShortBuffer().get(pcm, 0, frames * 2);
        }

        void write(DataOutputStream out, int sequence) throws IOException {
            out.writeByte(FRAME);
            out.writeInt(sequence);
            out.writeInt(bounded(frames, 0, MAX_AUDIO_FRAMES));
            out.writeByte(controls.ordinal());
            out.write(rgba);
            ByteBuffer.wrap(audio).asShortBuffer().put(pcm, 0, frames * 2);
            out.write(audio, 0, frames * 4);
            out.flush();
        }
    }
}
