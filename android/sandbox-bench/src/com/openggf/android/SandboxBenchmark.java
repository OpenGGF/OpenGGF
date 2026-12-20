package com.openggf.android;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.opengl.GLES30;
import android.os.Build;
import android.os.Bundle;
import android.os.Debug;
import android.os.Process;
import android.util.Log;
import com.openggf.BenchLoop;
import com.openggf.BenchLoop.Example;
import com.openggf.mods.scene.host.BenchRenderer;
import com.openggf.mods.scene.host.SceneDrawOp;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.ByteBuffer;
import java.util.List;
import java.util.concurrent.locks.LockSupport;
import java.util.zip.CRC32;
import org.json.JSONArray;
import org.json.JSONObject;

/** Matched input, scene code and trusted renderer across placements. Never starts the game APK. */
public final class SandboxBenchmark extends Instrumentation {
    private enum Mode { LOCAL, SPLIT, BATCH, SESSION }
    private static final int[] ORDER = {0, 1, 3, 2};
    private Bundle args;
    private int frames, warmup, rounds;
    private boolean paced;
    private File sentinel;
    private final ByteBuffer audit = ByteBuffer.allocate(FrameWire.CAPACITY);

    @Override public void onCreate(Bundle args) {
        super.onCreate(args);
        this.args = args;
        start();
    }

    @Override public void onStart() {
        Bundle result = new Bundle();
        try {
            frames = number("frames", 600, 1, 5000);
            warmup = number("warmup", 180, 0, 5000);
            rounds = number("rounds", 4, 1, 20);
            paced = Boolean.parseBoolean(args.getString("paced", "false"));
            boolean render = Boolean.parseBoolean(args.getString("render", "false"));
            Context context = getTargetContext();
            sentinel = new File(context.getFilesDir(), "host-only");
            try (var file = new FileOutputStream(sentinel)) { file.write(42); }
            try (var file = new FileInputStream(sentinel)) {
                if (file.read() != 42) throw new IllegalStateException("Unusable host sentinel");
            }
            try (Offscreen gl = render ? new Offscreen() : null) {
                send(new JSONObject().put("build", Build.FINGERPRINT).put("api", Build.VERSION.SDK_INT)
                        .put("hostUid", Process.myUid()).put("hostPid", Process.myPid())
                        .put("renderer", render ? GLES30.glGetString(GLES30.GL_RENDERER) : "none")
                        .put("frames", frames).put("warmup", warmup).put("rounds", rounds).put("paced", paced));
                for (int round = 0; round < rounds; round++) {
                    for (Example example : Example.values()) {
                        // A four-round Williams design balances position and immediate predecessor.
                        for (int offset : ORDER) {
                            Mode mode = Mode.values()[(offset + round) % ORDER.length];
                            send(trial(context, gl, round, example, mode));
                        }
                    }
                }
                if (gl != null) gl.checkOrientation();
            }
            result.putString(REPORT_KEY_STREAMRESULT, "\nSANDBOX_COMPLETE\n");
            finish(Activity.RESULT_OK, result);
        } catch (Throwable failure) {
            Log.e("SandboxBench", "Invalid run", failure);
            result.putString(REPORT_KEY_STREAMRESULT, "\n" + Log.getStackTraceString(failure));
            finish(Activity.RESULT_CANCELED, result);
        }
    }

    private int number(String name, int fallback, int min, int max) {
        int value = Integer.parseInt(args.getString(name, Integer.toString(fallback)));
        if (value < min || value > max) throw new IllegalArgumentException(name);
        return value;
    }

    private void send(JSONObject data) {
        var status = new Bundle();
        status.putString(REPORT_KEY_STREAMRESULT, "\nSANDBOX " + data + "\n");
        sendStatus(0, status);
    }

    private JSONObject trial(Context context, Offscreen gl, int round, Example example, Mode mode)
            throws Exception {
        var row = new JSONObject().put("round", round).put("scene", example.name()).put("mode", mode.name());
        var commands = new CRC32();
        var pixels = new CRC32();
        var encoder = new FrameWire.Writer();
        long[] prepare = new long[frames], total = new long[frames];
        long payload = 0, operations = 0;
        boolean session = mode == Mode.SESSION;
        long start = System.nanoTime();
        try (WorkerConnection worker = mode == Mode.LOCAL ? null : new WorkerConnection(context)) {
            if (worker != null) {
                worker.open(example, session, sentinel);
                row.put("workerUid", worker.uid).put("workerPid", worker.pid)
                        .put("errno", worker.errno).put("bindNs", worker.bindNanos);
            }
            var proxy = worker != null && !session ? worker.proxy(mode == Mode.BATCH) : null;
            try (BenchLoop loop = session ? null : new BenchLoop(example, true, proxy);
                    BenchRenderer renderer = gl == null ? null : new BenchRenderer()) {
                long next = 0;
                int previous = 0;
                for (int i = 0; i < warmup + frames; i++) {
                    int held = example.buttons(i), pressed = held & ~previous;
                    previous = held;
                    int f = i - warmup;
                    if (paced && f >= 0) {
                        long delay;
                        while ((delay = next - System.nanoTime()) > 0) LockSupport.parkNanos(delay);
                    }
                    long before = System.nanoTime();
                    List<SceneDrawOp> ops;
                    if (session) {
                        ops = worker.frame(held, pressed);
                    } else {
                        loop.update(held, pressed);
                        ops = loop.draw();
                    }
                    long prepared = System.nanoTime();
                    if (renderer != null) {
                        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT);
                        renderer.render(ops);
                        GLES30.glFinish();
                    }
                    long end = renderer == null ? prepared : System.nanoTime();
                    next = before + 1_000_000_000L / 60;
                    if (i == 0) row.put("firstNs", end - start);
                    if (f >= 0) {
                        prepare[f] = prepared - before;
                        total[f] = end - before;
                        if (worker != null) payload += worker.frameBytes;
                        operations += ops.size();
                    }
                    // Audit the host's reconstructed frame outside the timer, including warm-up.
                    int size = encoder.write(audit, ops);
                    commands.update(audit.array(), 0, size);
                    if (gl != null && (i % 60 == 0 || f == frames - 1)) gl.sample(pixels);
                }
                if (gl != null) Offscreen.checkGl();
                row.put("hostKiB", Debug.getPss());
                if (worker != null) row.put("workerKiB", worker.finish());
            }
        }
        return row.put("commands", commands.getValue()).put("pixels", pixels.getValue())
                .put("ops", operations).put("bytes", payload)
                .put("prepareNs", new JSONArray(prepare)).put("totalNs", new JSONArray(total));
    }
}
