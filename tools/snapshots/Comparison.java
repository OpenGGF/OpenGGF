package com.openggf.tools;

import com.openggf.game.GameServices;
import com.openggf.game.rewind.snapshot.*;
import com.openggf.game.soniccd.audio.CdSubCpuAudio;
import com.openggf.level.objects.PerObjectRewindSnapshot;
import java.util.*;
import java.nio.file.*;
import java.io.*;
import java.security.*;
import java.nio.*;
import static com.openggf.tools.SnapshotTrial.*;

/**
 * Observe the uninterrupted suffix and compare the fresh process against it, starting at the paused picture.
 */
final class Comparison {
    static String hash(byte[] b) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(b));
    }
    static String actor(int slot, String type, PerObjectRewindSnapshot s) throws Exception {
        if (s == null)
            return slot + ":" + type;
        var blob = s.compactGenericState();
        return slot + ":" + type + ":" + s.dynamicSpawnX() + ":" + s.dynamicSpawnY() + ":" + s.preUpdateX()
            + ":" + s.preUpdateY() + ":" + s.destroyed() + ":"
            + (blob == null ? "-" : hash(blob.scalarData()));
    }
    static final List<String> cues = new ArrayList<>();
    static void observe() {
        GameServices.audio().setRequestObserver((kind, id) -> cues.add(kind.name() + id));
    }
    static String[] row(int i) throws Exception {
        var state = registry().capture();
        var l = GameServices.level();
        var om = (ObjectManagerSnapshot) state.get("object-manager");
        var actors = new ArrayList<String>();
        for (var o : om.slots()) actors.add(actor(o.slotIndex(), o.className(), o.state()));
        for (var o : om.dynamicObjects()) actors.add(actor(o.slotIndex(), o.className(), o.state()));
        Collections.sort(actors);
        var level = (LevelSnapshot) state.get("level");
        var cd = (CdSubCpuAudio.State) state.get("soniccd-subcpu-audio");
        var sound = cues.toString() + (cd == null ? "" : cd.cdda().toString() + "/" + cd.pcmQueue());
        cues.clear();
        int[] pixels = session.render().pixels();
        var buf = ByteBuffer.allocate(4 * pixels.length);
        buf.asIntBuffer().put(pixels);
        return new String[] {l.getCurrentZone() + "." + l.getCurrentAct() + "." + l.getApparentAct() + ":"
                + session.stateLine(i, null),
            hash(Wire.pack(state.get("sprites"))), hash(Wire.pack(actors)),
            String.valueOf(state.get("camera")), String.valueOf(state.get("gamerng")),
            level.frameCounter() + ":" + level.levelTimerFrames() + ":" + level.levelRings() + ":"
                + level.checkpointState() + ":" + hash(level.mapData()),
            hash(Wire.pack(state.get("rings"))), hash(Wire.pack(state.get("gamestate"))), hash(buf.array()),
            sound};
    }
    static String[] keys = {
        "motion", "sprites", "actors", "camera", "rng", "level", "rings", "progress", "pixels", "sound"};
    static void compare(boolean read) throws Exception {
        var first = new LinkedHashMap<String, Integer>();
        int requests = 0, bad = 0, last = -1;
        try (var out = read
                ? null
                : new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(file("expected"))));
            var in = read
                ? new DataInputStream(new BufferedInputStream(Files.newInputStream(file("expected"))))
                : null) {
            for (int i = cut(); i <= count; i++) {
                if (i > cut())
                    session.step(tape[i - 1]);
                if (!read)
                    checkpoints.poll(i);
                requests += cues.size();
                String[] actual = row(i);
                for (int k = 0; k < keys.length; k++) {
                    if (!read)
                        out.writeUTF(actual[k]);
                    else {
                        String expected = in.readUTF();
                        String key = keys[k];
                        if (k == 8 && !expected.equals(actual[k])) {
                            bad++;
                            last = i - cut();
                        }
                        if (!expected.equals(actual[k]) && first.putIfAbsent(key, i - cut()) == null)
                            System.out.printf(
                                "DIFF %s %d %.240s / %.240s%n", key, i - cut(), expected, actual[k]);
                    }
                }
            }
            if (read && in.read() != -1)
                throw new IOException("unexpected suffix");
        }
        System.out.println("RESULT " + game + " " + read + " " + first + " badPixels=" + bad + " last=" + last
            + " cues=" + requests + " end=" + GameServices.level().getCurrentAct() + "."
            + GameServices.level().getApparentAct() + " " + session.stateLine(count, null));
    }
}
