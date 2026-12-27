package openggf.timeattack.ghost;

import com.openggf.game.arena.ArenaOptions;
import com.openggf.game.arena.MonitorRule;
import com.openggf.net.ghost.GhostFrameCodec;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.ByteArrayInputStream;
import java.io.BufferedOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Reader/writer for .ggfghost files: header + 7-byte frame stream (main spec §3/§7).
 *
 * <p>Format 1 (0.7) recorded solo acts only. Format 2 adds the track kind,
 * room mode, monitor rule and lap times. An arena ghost's lap total is its lap count (1 to
 * {@link ArenaOptions#MAX_LAPS}) and its items setting is its monitor rule, so the arena options a
 * solo record is keyed on need no further header field.
 */
public final class GhostFileCodec {
    public static final int FORMAT_VERSION = 2;
    /** Most laps a ghost can carry: the longest hosted arena race. */
    public static final int MAX_LAPS = ArenaOptions.MAX_LAPS;
    /** Ten minutes thirty seconds; also bounds hostile-file allocations. */
    public static final int MAX_FRAMES = 37_800;
    public static final int MAX_SPLITS = 255;
    public static final int MAX_TEXT_BYTES = 576;
    public static final int MAX_FILE_BYTES = MAX_FRAMES * GhostFrameCodec.BYTES + MAX_SPLITS * 4 + 3 * MAX_TEXT_BYTES + 256;
    private static final int HASH_LENGTH = 32;
    private static final String MAGIC_TEXT = "GGFGHOST";

    private GhostFileCodec() {
    }

    public static void write(GhostRecording r, Path path) throws IOException {
        validateRecording(r);
        if (path.getParent()!=null) Files.createDirectories(path.getParent());
        try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(path)))) {
            writeTo(r, out);
        }
    }

    /** The exact bytes {@link #write} puts in a file, for stores that hold whole files. */
    public static byte[] encode(GhostRecording r) throws IOException {
        validateRecording(r);
        java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream(64 + r.frameData().length);
        try (DataOutputStream out = new DataOutputStream(bytes)) {
            writeTo(r, out);
        }
        return bytes.toByteArray();
    }

    /** Reads {@link #encode}'s bytes with the same validation as {@link #read}. */
    public static GhostRecording decode(byte[] encoded) throws IOException {
        if (encoded == null || encoded.length > MAX_FILE_BYTES) throw new IOException("ghost exceeds ghost file byte limit");
        try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(encoded))) {
            GhostRecording ghost = readFrom(in, "ghost");
            // Only 0.7's files hold format 1. They are never in storage which writes the current one.
            if (ghost.header().formatVersion() != FORMAT_VERSION) throw new IOException("Unsupported ghost format version");
            return ghost;
        } catch (java.io.EOFException truncated) {
            throw new IOException("ghost is truncated", truncated);
        }
    }

    private static void validateRecording(GhostRecording r) throws IOException {
        if (r.frameCount() > MAX_FRAMES) {
            throw new IOException("recording has " + r.frameCount()
                    + " frames, exceeding MAX_FRAMES " + MAX_FRAMES);
        }
        if (r.header() == null || r.header().formatVersion() != FORMAT_VERSION) throw new IOException("Unsupported ghost format version");
        validateHeader(r.header());
    }

    private static void writeTo(GhostRecording r, DataOutputStream out) throws IOException {
        out.write(magic());
        GhostHeader h = r.header();
        out.writeShort(h.formatVersion());
        out.writeUTF(h.gameId());
        out.writeByte(h.zone());
        out.writeByte(h.act());
        out.writeUTF(h.character());
        out.writeUTF(h.displayName());
        out.writeUTF(h.trackKind().name());
        out.writeUTF(h.mode().name());
        out.writeUTF(h.monitors().name());
        out.writeByte(h.lapFrames().length);
        for (int lap : h.lapFrames()) out.writeInt(lap);
        out.writeInt(h.firstInputFrame());
        out.writeInt(h.finishFrame());
        out.writeByte(h.splitFrames().length);
        for (int split : h.splitFrames()) out.writeInt(split);
        out.writeByte(h.inputRecordingHash().length);
        out.write(h.inputRecordingHash());
        out.writeInt(r.frameCount());
        out.write(r.frameData());
    }

    /** Only a format rejection may be archived. An I/O failure must stop publication. */
    public static final class InvalidGhost extends IOException {
        public InvalidGhost(String message) { super(message); }
        private InvalidGhost(IOException cause) { super(cause.getMessage(), cause); }
    }

    public static GhostRecording read(Path path) throws IOException {
        byte[] data;
        try (var input = Files.newInputStream(path, java.nio.file.LinkOption.NOFOLLOW_LINKS)) {
            data = input.readNBytes(MAX_FILE_BYTES + 1);
        }
        if (data.length > MAX_FILE_BYTES) throw new InvalidGhost(path+" exceeds ghost file byte limit");
        try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(data))) {
            return readFrom(in, path);
        } catch (IOException malformed) {
            throw new InvalidGhost(malformed);
        }
    }

    private static GhostRecording readFrom(DataInputStream in, Object path) throws IOException {
        byte[] magic = new byte[MAGIC_TEXT.length()];
        in.readFully(magic);
        if (!java.util.Arrays.equals(magic, magic())) {
            throw new IOException(path + " is not a .ggfghost file");
        }
        int version = in.readUnsignedShort();
        if (version != 1 && version != FORMAT_VERSION) {
            throw new IOException(path + " has unsupported .ggfghost format version " + version);
        }
        String gameId = readText(in);
        int zone = in.readUnsignedByte();
        int act = in.readUnsignedByte();
        String character = readText(in);
        String displayName = readText(in);
        // v1 used the same first-input clock and frame stream, with no room or arena rules.
        var kind = com.openggf.mods.run.TrackKind.ACT;
        var mode = openggf.timeattack.CompetitionRoomSettings.Mode.TIME_ATTACK;
        var monitors = MonitorRule.NORMAL;
        int[] laps = new int[0];
        if (version == FORMAT_VERSION) {
            try {
                kind = com.openggf.mods.run.TrackKind.valueOf(readText(in));
                mode = openggf.timeattack.CompetitionRoomSettings.Mode.valueOf(readText(in));
                monitors = MonitorRule.valueOf(readText(in));
            } catch (IllegalArgumentException invalid) { throw new IOException("Invalid ghost rules", invalid); }
            int lapCount = in.readUnsignedByte();
            if (lapCount > MAX_LAPS) throw new IOException("Too many ghost laps");
            laps = new int[lapCount];
            for (int i = 0; i < lapCount; i++) laps[i] = in.readInt();
        }
        int firstInput = in.readInt();
        int finish = in.readInt();
        int[] splits = new int[in.readUnsignedByte()];
        for (int i = 0; i < splits.length; i++) splits[i] = in.readInt();
        int hashLength = in.readUnsignedByte();
        if (hashLength != HASH_LENGTH) {
            throw new IOException(path + " has invalid input-recording hash length " + hashLength);
        }
        byte[] hash = new byte[HASH_LENGTH];
        in.readFully(hash);
        int frameCount = in.readInt();
        int limit = version == 1 ? 36_000 : MAX_FRAMES;
        if (frameCount < 1 || frameCount > limit || finish > limit) {
            throw new IOException(path + " has invalid frame count " + frameCount);
        }
        byte[] frames = new byte[frameCount * GhostFrameCodec.BYTES];
        in.readFully(frames);
        if (in.read()!=-1) throw new IOException(path+" has trailing ghost bytes");
        GhostHeader header=new GhostHeader(version, gameId, zone, act, character,
                displayName, firstInput, finish, splits, hash, kind, mode, monitors, laps);
        validateHeader(header);
        return new GhostRecording(header, frames);
    }

    public static void validateRoute(String gameId,int zone,int act,String character) throws IOException {
        if (gameId==null || !java.util.List.of("s1","s2","s3k").contains(gameId) || zone<0 || zone>255 || act<0 || act>255)
            throw new IOException("Invalid ghost game/zone/act");
        try { com.openggf.game.CharacterKey.parsePersisted(character); }
        catch (IllegalArgumentException | NullPointerException invalid) { throw new IOException("Invalid ghost character",invalid); }
    }

    private static void validateHeader(GhostHeader h) throws IOException {
        validateRoute(h.gameId(),h.zone(),h.act(),h.character());
        for(String text:new String[]{h.gameId(),h.character(),h.displayName()}) {
            if (text==null || modifiedUtfLength(text)>MAX_TEXT_BYTES) throw new IOException("Ghost text exceeds byte limit");
        }
        if (h.firstInputFrame()<0 || h.finishFrame()<h.firstInputFrame() || h.finishFrame()>MAX_FRAMES)
            throw new IOException("Invalid ghost first/finish frame bounds");
        int[] laps = h.lapFrames();
        if (laps.length > MAX_LAPS || java.util.Arrays.stream(laps).anyMatch(lap -> lap < 1)
                || laps.length > 0 && java.util.Arrays.stream(laps).asLongStream().sum() != h.finalTimeFrames())
            throw new IOException("Invalid ghost lap partition");
        if (h.trackKind() == com.openggf.mods.run.TrackKind.ARENA
                && (!h.gameId().equals("s3k") || h.zone() > 4 || h.act() != 0 || laps.length < ArenaOptions.MIN_LAPS
                || h.monitors() != MonitorRule.OFF && h.monitors() != MonitorRule.COMPETITION_ITEMS))
            throw new IOException("Invalid arena ghost route/laps");
        int[] splits=h.splitFrames();
        if (splits.length>MAX_SPLITS) throw new IOException("Ghost split count exceeds byte limit");
        int previous=h.firstInputFrame();
        for(int index=0;index<splits.length;index++) {
            int split=splits[index];
            if (split<previous || index>0 && split==previous || split>h.finishFrame())
                throw new IOException("Invalid ghost split frame bounds/order");
            previous=split;
        }
        if (h.inputRecordingHash().length!=HASH_LENGTH) throw new IOException("Invalid ghost input-recording hash length");
    }

    private static int modifiedUtfLength(String text) {
        long bytes=0;
        for(int index=0;index<text.length();index++) {
            int ch=text.charAt(index);bytes+=ch>=1 && ch<=127 ? 1 : ch<=2047 ? 2 : 3;
            if(bytes>MAX_TEXT_BYTES)return MAX_TEXT_BYTES+1;
        }
        return (int)bytes;
    }

    private static String readText(DataInputStream input) throws IOException {
        int length=input.readUnsignedShort();
        if(length>MAX_TEXT_BYTES)throw new IOException("Ghost text exceeds byte limit");
        byte[] encoded=new byte[length+2];encoded[0]=(byte)(length>>>8);encoded[1]=(byte)length;
        input.readFully(encoded,2,length);
        try(var text=new DataInputStream(new ByteArrayInputStream(encoded))) { return text.readUTF(); }
    }

    private static byte[] magic() {
        return MAGIC_TEXT.getBytes(java.nio.charset.StandardCharsets.US_ASCII);
    }
}
