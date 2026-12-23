import com.openggf.data.RomByteReader;
import com.openggf.data.RomFingerprint;
import com.openggf.data.RomIdentity;
import com.openggf.data.RomIdentityTable;
import com.openggf.desktop.DesktopSessionLauncher;
import com.openggf.isolation.SessionClient;
import com.openggf.isolation.SessionInput;
import com.openggf.isolation.SessionPlan;
import com.openggf.isolation.SessionProfiles;
import com.openggf.isolation.probe.FrameTransfer;
import com.openggf.platform.PcmDevice;

import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import java.util.zip.CRC32;

/**
 * End-to-end qualification of an installed player and restricted worker.
 * Inputs are a built package, frame count, optional game and local ROM directory.
 * Origin: Android and desktop mod-session qualification, December 2026.
 * Run with the player's jar-with-dependencies on the classpath. No direct worker launch.
 */
public final class CheckSession {
    private static final class Audio implements PcmDevice {
        volatile long frames, audible;

        @Override public int initialize() { return 48_000; }
        @Override public void enqueue(short[] pcm, int count, int rate) {
            if (rate != 48_000 || count > BUFFER_STEREO_FRAMES) throw new AssertionError("Unexpected PCM");
            frames += count;
            for (int i = 0; i < count * 2; i++) {
                if (pcm[i] != 0) { audible++; break; }
            }
        }
        @Override public QueueState update() { return new QueueState(0, 0, false); }
        @Override public void flush() { }
        @Override public void pause() { }
        @Override public void resume() { }
        @Override public void close() { }
    }

    private static SessionPlan.Cartridge cartridge(RomIdentity id, Path folder) throws Exception {
        try (var files = Files.list(folder)) {
            for (var file : files.filter(p -> p.toString().toLowerCase(Locale.ROOT).endsWith(".gen")).toList()) {
                if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS) || Files.size(file) > 4_194_304) continue;
                byte[] bytes = Files.readAllBytes(file);
                if (RomIdentityTable.verify(id, RomFingerprint.of(bytes)).isPresent()) {
                    return new SessionPlan.Cartridge(id, RomByteReader.fromBytes(bytes));
                }
            }
        }
        throw new IllegalArgumentException("Missing verified cartridge " + id);
    }

    public static void main(String[] args) throws Exception {
        if (args.length != 2 && args.length != 4) {
            throw new IllegalArgumentException("CheckSession package.jar frames [S1|S2|S3K rom-directory]");
        }
        int total = Integer.parseInt(args[1]);
        if (total < 10 || total > 3600) throw new IllegalArgumentException("10 to 3600 frames");
        var grants = new ArrayList<SessionPlan.Cartridge>();
        if (args.length == 4) grants.add(cartridge(RomIdentity.valueOf(args[2]), Path.of(args[3])));
        var plan = new SessionPlan(List.of(SessionPlan.Artifact.local(Path.of(args[0]))), grants, grants.isEmpty());
        var launcher = DesktopSessionLauncher.installed();
        if (launcher == null) throw new IllegalStateException("Missing installed restricted runtime");
        Path sandbox = Files.createTempDirectory("check-session-");
        try {
            var audio = new Audio();
            var transfer = new FrameTransfer(launcher, Math.min(60, total / 3));
            long start = System.nanoTime();
            try (var session = new SessionClient(transfer, plan, new SessionProfiles(sandbox), () -> audio)) {
                long deadline = start + TimeUnit.SECONDS.toNanos(70 + total / 10);
                long last = 0, seen = 0, first = 0, previous = -1;
                int changed = 0;
                boolean picture = false;
                var samples = new ArrayList<Double>();
                var frame = ByteBuffer.allocateDirect(320 * 224 * 4);
                var checksum = new CRC32();
                while (session.acceptedFrames() < total && System.nanoTime() < deadline) {
                    var state = session.state();
                    if (state != SessionClient.State.STARTING && state != SessionClient.State.PLAYING) {
                        throw new IllegalStateException("Worker stopped: " + state + ", frame " + seen);
                    }
                    if (!session.copyLatest(frame)) { Thread.sleep(1); continue; }
                    long now = System.nanoTime();
                    seen = session.acceptedFrames();
                    if (first == 0) first = now;
                    if (last != 0 && seen > Math.min(60, total / 3)) samples.add((now - last) / 1e6);
                    last = now;
                    checksum.reset();
                    checksum.update(frame);
                    if (previous != checksum.getValue()) changed++;
                    previous = checksum.getValue();
                    for (int i = 4; !picture && i < frame.limit(); i += 4) {
                        picture = frame.getInt(i) != frame.getInt(0);
                    }
                    // Exercise ordinary logical input, including a rewind hold in longer sessions.
                    boolean startHeld = seen % 120 >= 40 && seen % 120 < 44 && seen < 500;
                    int mask = startHeld ? 128 : seen >= 500 ? 8 : 0;
                    session.update(new SessionInput(mask, 0, seen >= 720 && seen < 750, false, -1, -1, false, 0));
                }
                if (session.acceptedFrames() < total || !picture || samples.isEmpty()) {
                    throw new AssertionError("No timely game picture at " + session.stage());
                }
                session.pause(true);
                Thread.sleep(75);
                session.finish();
                long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(15);
                while (session.state() == SessionClient.State.SAVING && System.nanoTime() < end) Thread.sleep(5);
                if (session.state() != SessionClient.State.FINISHED || session.audioUnavailable()) {
                    throw new AssertionError("Save or audio failed: " + session.state());
                }
                Collections.sort(samples);
                System.out.println(transfer.report());
                System.out.printf(Locale.ROOT,
                        "PASS %s frames=%d changes=%d startup_ms=%.1f median_ms=%.2f p95_ms=%.2f pcm=%d audible=%d%n",
                        plan.profile().substring(0, 12), session.acceptedFrames(), changed, (first - start) / 1e6,
                        samples.get(samples.size() / 2), samples.get(samples.size() * 95 / 100), audio.frames, audio.audible);
            }
        } finally {
            try (var files = Files.walk(sandbox)) {
                for (var file : files.sorted(Comparator.reverseOrder()).toList()) Files.delete(file);
            }
        }
    }
}
