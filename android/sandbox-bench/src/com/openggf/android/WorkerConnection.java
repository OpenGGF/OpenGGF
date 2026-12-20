package com.openggf.android;

import static com.openggf.android.SceneWorker.*;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.IBinder;
import android.os.Parcel;
import android.os.Process;
import android.os.RemoteException;
import android.os.SharedMemory;
import android.system.OsConstants;
import com.openggf.BenchLoop;
import com.openggf.mods.scene.ModScene;
import com.openggf.mods.scene.SceneButtons;
import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneContext;
import com.openggf.mods.scene.host.BenchRenderer;
import com.openggf.mods.scene.host.SceneDrawOp;
import java.io.File;
import java.io.FileInputStream;
import java.nio.ByteBuffer;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

final class WorkerConnection implements AutoCloseable, ServiceConnection {
    private final Context context;
    private final CountDownLatch connected = new CountDownLatch(1);
    private final FrameWire.Reader reader = new FrameWire.Reader();
    private IBinder binder;
    private ByteBuffer mapped;
    private boolean bound;
    int uid, pid, errno, frameBytes;
    long bindNanos;

    WorkerConnection(Context context) {
        this.context = context;
    }

    void open(BenchLoop.Example example, boolean session, File sentinel) throws Exception {
        long start = System.nanoTime();
        bound = context.bindIsolatedService(new Intent(context, SceneWorker.class), Context.BIND_AUTO_CREATE,
                "trial" + start, context.getMainExecutor(), this);
        if (!bound || !connected.await(15, TimeUnit.SECONDS)) throw new IllegalStateException("Bind failed");
        bindNanos = System.nanoTime() - start;
        Parcel request = Parcel.obtain(), reply = Parcel.obtain();
        try (var memory = SharedMemory.create("scene", FrameWire.CAPACITY)) {
            mapped = memory.mapReadOnly();
            request.writeInterfaceToken(INTERFACE);
            request.writeInt(example.ordinal());
            request.writeInt(session ? 1 : 0);
            request.writeString(sentinel.getAbsolutePath());
            memory.writeToParcel(request, 0);
            transact(OPEN, request, reply);
            uid = reply.readInt();
            pid = reply.readInt();
            errno = reply.readInt();
            // The isolated process can see a different mount namespace. In that case even
            // the directory is invisible. Verify the exact returned path still works here.
            if (uid == Process.myUid() || pid == Process.myPid() || !sentinel.getAbsolutePath().equals(reply.readString())
                    || (errno != OsConstants.EACCES && errno != OsConstants.EPERM && errno != OsConstants.ENOENT)) {
                throw new SecurityException("Isolation check failed");
            }
            try (var input = new FileInputStream(sentinel)) {
                if (input.read() != 42) throw new SecurityException("Host lost the sentinel");
            }
        } finally {
            reply.recycle();
            request.recycle();
        }
    }

    @Override public void onServiceConnected(ComponentName name, IBinder service) {
        binder = service;
        connected.countDown();
    }

    @Override public void onServiceDisconnected(ComponentName name) {
        // No reconnection or retry. Binder death invalidates the run.
    }

    private void transact(int code, Parcel request, Parcel reply) {
        try {
            if (!binder.transact(code, request, reply, 0)) throw new IllegalStateException("Unknown message");
            reply.readException();
        } catch (RemoteException failure) {
            throw new IllegalStateException("Worker died", failure);
        }
    }

    private int call(int code, int held, int pressed) {
        Parcel request = Parcel.obtain(), reply = Parcel.obtain();
        try {
            request.writeInterfaceToken(INTERFACE);
            request.writeInt(held);
            request.writeInt(pressed);
            transact(code, request, reply);
            return reply.readInt();
        } finally {
            reply.recycle();
            request.recycle();
        }
    }

    int finish() {
        return call(CLOSE, 0, 0);
    }

    List<SceneDrawOp> frame(int held, int pressed) {
        frameBytes = call(FRAME, held, pressed);
        return reader.read(mapped, frameBytes);
    }

    ModScene proxy(boolean batch) {
        return new ModScene() {
            private List<SceneDrawOp> pending;

            @Override public void enter(SceneContext ctx) {}

            @Override public void update(SceneContext ctx) {
                int held = 0, pressed = 0;
                for (int bit = 1; bit <= SceneButtons.START; bit <<= 1) {
                    if (ctx.buttonDown(bit)) held |= bit;
                    if (ctx.buttonPressed(bit)) pressed |= bit;
                }
                if (batch) {
                    if (pending != null) throw new IllegalStateException("Two updates before draw");
                    pending = frame(held, pressed);
                } else {
                    call(UPDATE, held, pressed);
                }
            }

            @Override public void draw(SceneContext ctx, SceneCanvas canvas) {
                if (!batch) {
                    frameBytes = call(DRAW, 0, 0);
                    pending = reader.read(mapped, frameBytes);
                }
                BenchRenderer.replay(canvas, pending);
                pending = null;
            }
        };
    }

    @Override public void close() {
        if (mapped != null) SharedMemory.unmap(mapped);
        if (bound) context.unbindService(this);
    }
}
