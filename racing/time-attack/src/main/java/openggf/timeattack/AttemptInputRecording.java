package openggf.timeattack;

import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/**
 * One held byte per executed step from spawn. Bits 0-4 are directions and jump,
 * bit 5 is Start. Version 5 also stores the actual jump press in bit 6 and
 * follows the held bytes with two direction press masks per byte, low nibble
 * first. This leaves room for all 37,800 steps and 1,024 full swap events.
 * The canonical versioned bytes bind both the inputs and the server commands.
 */
public final class AttemptInputRecording {
    private static final int GAMEPLAY = 0x1F;
    private static final int JUMP = 0x10;
    private static final int JUMP_PRESSED = 0x40;
    public static final int START_HELD_BIT = 0x20;
    /** Ten minutes thirty seconds, including native countdown and completion steps. */
    public static final int MAX_FRAMES = 37_800;
    public static final int MAX_ENCODED_BYTES = MAX_FRAMES + 1024 * 64 + 8192;

    /**
     * 5 stores presses explicitly. Use 4 whenever adjacent holds imply every press.
     * 4 adds the arena mode and lap total after the swap flag. Versions 2 and 3 (no arena options)
     * still decode, as {@link com.openggf.game.arena.ArenaOptions#DEFAULT}, and re-encode unchanged.
     */
    public static final int FORMAT_VERSION = 5;
    public static final int MAX_EVENTS = 1024;
    private int encodingVersion = 4;
    public record RecordedEvent(int step, com.openggf.game.arena.RaceEvent event) { }
    private final java.util.List<RecordedEvent> events = new java.util.ArrayList<>();
    public java.util.List<RecordedEvent> events() { return java.util.List.copyOf(events); }
    /** Append the engine's actual result before its input step is appended. */
    public void appendEvent(int step, com.openggf.game.arena.RaceEvent event) {
        if (start.mode() != CompetitionRoomSettings.Mode.COMPETITION || !start.swapEnabled())
            throw new IllegalArgumentException("race events require a swap-enabled competition attempt");
        if (event == null || step < 0 || step >= MAX_FRAMES || events.size() >= MAX_EVENTS
                || !events.isEmpty() && step <= events.getLast().step())
            throw new IllegalArgumentException("invalid race event order/count");
        events.add(new RecordedEvent(step, event));
    }

    private final AttemptStartDescriptor start;
    private byte[] held = new byte[256];
    private byte[] pressed = new byte[256];
    private int frames;

    public AttemptInputRecording(AttemptStartDescriptor start) {
        this.start = start;
    }

    private int inferredPress(int heldMask) {
        int previous = frames == 0 ? 0 : held[frames - 1];
        return heldMask & ~previous & GAMEPLAY;
    }

    public void appendFrame(int heldMask, boolean startHeld) {
        appendFrame(heldMask, startHeld, inferredPress(heldMask));
    }

    void appendFrame(int heldMask, boolean startHeld, int pressedMask) {
        if (frames >= MAX_FRAMES) throw new IllegalStateException("attempt frame cap");
        // Presses are independent. If a gameplay key doubles as a debug or frame-step
        // binding, a pad shortcut can press it without a keyboard hold (TestHostedRaceInput).
        if ((pressedMask & ~GAMEPLAY) != 0) throw new IllegalArgumentException("invalid press mask");
        if (frames == held.length) {
            held = java.util.Arrays.copyOf(held, Math.min(MAX_FRAMES, frames * 2));
            pressed = java.util.Arrays.copyOf(pressed, held.length);
        }
        if (pressedMask != inferredPress(heldMask)) encodingVersion = FORMAT_VERSION;
        held[frames] = (byte) ((heldMask & GAMEPLAY) | (startHeld ? START_HELD_BIT : 0));
        pressed[frames] = (byte) pressedMask;
        frames++;
    }

    public AttemptStartDescriptor start() { return start; }
    public int frameCount() { return frames; }
    public int heldMaskAt(int frame) { return held[java.util.Objects.checkIndex(frame, frames)]; }
    public int pressedMaskAt(int frame) { return pressed[java.util.Objects.checkIndex(frame, frames)]; }

    private void writeInputs(DataOutputStream out) throws IOException {
        out.writeInt(frames);
        if (encodingVersion < 5) {
            out.write(held, 0, frames);
            return;
        }
        for (int i = 0; i < frames; i++) {
            out.writeByte(held[i] | ((pressed[i] & JUMP) != 0 ? JUMP_PRESSED : 0));
        }
        for (int i = 0; i < frames; i += 2) {
            int next = i + 1 < frames ? pressed[i + 1] & 0x0F : 0;
            out.writeByte((pressed[i] & 0x0F) | (next << 4));
        }
    }

    public byte[] encode() {
        try (ByteArrayOutputStream bytes = new ByteArrayOutputStream();
             DataOutputStream out = new DataOutputStream(bytes)) {
            out.writeByte(encodingVersion);
            out.writeUTF(start.gameId());
            out.writeByte(start.zone());
            out.writeByte(start.act());
            out.writeUTF(start.character());
            out.writeUTF(start.fingerprint());
            out.writeUTF(start.trackKind().name());
            out.writeUTF(start.mode().name());
            out.writeUTF(start.monitors().name());
            out.writeUTF(start.deathRestart().name());
            out.writeBoolean(start.swapEnabled());
            if (encodingVersion >= 4) {
                out.writeUTF(start.arenaOptions().mode().name());
                out.writeByte(start.arenaOptions().laps());
            } else if (!start.arenaOptions().equals(com.openggf.game.arena.ArenaOptions.DEFAULT)) {
                throw new IllegalStateException("version " + encodingVersion + " recordings have no arena options");
            }
            writeInputs(out);
            if (encodingVersion == 2) out.writeByte(events.size());
            else out.writeShort(events.size());
            for (RecordedEvent e : events) {
                if (e.step() >= frames) throw new IllegalStateException("event has no recorded step");
                out.writeInt(e.step());
                boolean apply = e.event() instanceof com.openggf.game.arena.RaceEvent.SwapApply;
                out.writeByte(apply ? 1 : 2);
                long id = apply ? ((com.openggf.game.arena.RaceEvent.SwapApply)e.event()).swapId()
                        : ((com.openggf.game.arena.RaceEvent.SwapFallback)e.event()).swapId();
                if (id < 0 || id > 0xffffffffL) throw new IllegalArgumentException("swap id outside u32");
                out.writeInt((int)id);
                if (e.event() instanceof com.openggf.game.arena.RaceEvent.SwapApply a) {
                    var t = a.target();
                    out.writeInt(t.centreX()); out.writeInt(t.centreY());
                    out.writeInt(t.xVel()); out.writeInt(t.yVel());
                    out.writeBoolean(t.facingLeft()); out.writeBoolean(t.secondaryPath());
                    out.writeInt(t.priorityBucket()); out.writeBoolean(t.highPriority());
                    out.writeInt(t.shoeKind()); out.writeInt(t.shoeTimer()); out.writeInt(t.progress());
                }
            }
            out.flush();
            return bytes.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public static AttemptInputRecording decode(byte[] encoded) {
        try { return decodeChecked(encoded); }
        catch(IOException e) { throw new UncheckedIOException(e); }
    }

    /** Checked bounded decoding for persisted/uploadable sidecars; the compatibility decoder retains its exception shape. */
    public static AttemptInputRecording decodeChecked(byte[] encoded) throws IOException {
        if(encoded==null || encoded.length>MAX_ENCODED_BYTES) throw new IOException("Attempt recording exceeds byte limit");
        try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(encoded))) {
            int version = in.readUnsignedByte();
            if (version < 2 || version > FORMAT_VERSION) throw new IOException("Unsupported recording version");
            AttemptStartDescriptor start;
            try {
                String gameId = in.readUTF();
                int zone = in.readUnsignedByte(), act = in.readUnsignedByte();
                String character = in.readUTF(), fingerprint = in.readUTF();
                var kind = com.openggf.mods.run.TrackKind.valueOf(in.readUTF());
                var mode = CompetitionRoomSettings.Mode.valueOf(in.readUTF());
                var monitors = com.openggf.game.arena.MonitorRule.valueOf(in.readUTF());
                var restart = com.openggf.game.session.GameplayRunPolicy.DeathRestart.valueOf(in.readUTF());
                boolean swaps = in.readBoolean();
                var options = version >= 4 ? new com.openggf.game.arena.ArenaOptions(
                        com.openggf.game.arena.ArenaMode.valueOf(in.readUTF()), in.readUnsignedByte())
                        : com.openggf.game.arena.ArenaOptions.DEFAULT;
                start = new AttemptStartDescriptor(gameId, zone, act, character, fingerprint, kind, mode, monitors,
                        restart, swaps, options);
            } catch (IllegalArgumentException invalid) { throw new IOException("Invalid recording rules", invalid); }
            openggf.timeattack.ghost.GhostFileCodec.validateRoute(start.gameId(),start.zone(),start.act(),start.character());
            int length = in.readInt();
            if (length < 0 || length > MAX_FRAMES) {
                throw new IOException("invalid attempt recording frame count " + length);
            }
            byte[] data = new byte[length];
            in.readFully(data);

            var recording = new AttemptInputRecording(start);
            // Rebuild through the writer so a redundant v5 and nonzero nibble padding
            // fail the canonical byte comparison below. Preserve legacy v2/v3 headers.
            if (version < 5) recording.encodingVersion = version;
            int directions = 0;
            for (int i = 0; i < length; i++) {
                int mask = data[i];
                if ((mask & (version < 5 ? 0xC0 : 0x80)) != 0) {
                    throw new IOException("Attempt recording has invalid input mask");
                }
                boolean startHeld = (mask & START_HELD_BIT) != 0;
                if (version < 5) {
                    recording.appendFrame(mask, startHeld);
                    continue;
                }
                if ((i & 1) == 0) directions = in.readUnsignedByte();
                int presses = (directions & 0x0F) | ((mask & JUMP_PRESSED) != 0 ? JUMP : 0);
                directions >>>= 4;
                recording.appendFrame(mask, startHeld, presses);
            }
            int eventCount = version == 2 ? in.readUnsignedByte() : in.readUnsignedShort();
            if (eventCount > MAX_EVENTS) throw new IOException("Too many race events");
            for (int i = 0; i < eventCount; i++) {
                int step = in.readInt();
                int kind = in.readUnsignedByte();
                long id = Integer.toUnsignedLong(in.readInt());
                com.openggf.game.arena.RaceEvent event;
                if (kind == 1) event = new com.openggf.game.arena.RaceEvent.SwapApply(id,
                        new com.openggf.game.arena.SwapTarget(in.readInt(), in.readInt(), in.readInt(), in.readInt(),
                                in.readBoolean(), in.readBoolean(), in.readInt(), in.readBoolean(),
                                in.readInt(), in.readInt(), in.readInt()));
                else if (kind == 2) event = new com.openggf.game.arena.RaceEvent.SwapFallback(id);
                else throw new IOException("Unknown race event kind");
                if (step >= length) throw new IOException("Race event outside recording");
                try { recording.appendEvent(step, event); }
                catch (IllegalArgumentException invalid) { throw new IOException("Invalid race event", invalid); }
            }
            if (in.read() != -1) throw new IOException("Attempt recording has trailing bytes");
            // Hashes bind encoded bytes. Reject alternate modified-UTF encodings before sha256()
            // can canonicalize them or encounter an unchecked writeUTF overflow.
            try {
                if(!java.util.Arrays.equals(encoded,recording.encode()))throw new IOException("Attempt recording has noncanonical encoding");
            } catch(UncheckedIOException invalidEncoding) {
                throw new IOException("Attempt recording cannot be encoded canonically",invalidEncoding.getCause());
            }
            return recording;
        }
    }

    public byte[] sha256() {
        try {
            return MessageDigest.getInstance("SHA-256").digest(encode());
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
