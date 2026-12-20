package com.openggf.android;

import android.app.Service;
import android.content.Intent;
import android.os.Binder;
import android.os.Debug;
import android.os.IBinder;
import android.os.Parcel;
import android.os.Process;
import android.os.RemoteException;
import android.os.SharedMemory;
import android.system.ErrnoException;
import android.system.Os;
import android.system.OsConstants;
import android.util.Log;
import com.openggf.BenchLoop;
import java.nio.ByteBuffer;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/** Fresh isolated UID per trial. Only the fixed examples built into this APK can execute. */
public final class SceneWorker extends Service {
    static final String INTERFACE = "com.openggf.android.sandboxbench.Scene";
    static final int OPEN = IBinder.FIRST_CALL_TRANSACTION, UPDATE = OPEN + 1,
            DRAW = OPEN + 2, FRAME = OPEN + 3, CLOSE = OPEN + 4;

    // The thread which enters a scene must own every callback, even if Binder changes threads.
    private final ExecutorService thread = Executors.newSingleThreadExecutor();
    private final FrameWire.Writer writer = new FrameWire.Writer();
    private BenchLoop loop;
    private ByteBuffer mapped;

    private final Binder binder = new Binder() {
        @Override protected boolean onTransact(int code, Parcel data, Parcel reply, int flags)
                throws RemoteException {
            if (code < OPEN || code > CLOSE) return super.onTransact(code, data, reply, flags);
            data.enforceInterface(INTERFACE);
            try {
                if (code == OPEN) {
                    int example = data.readInt();
                    boolean session = data.readInt() == 1;
                    String sentinel = data.readString();
                    try (SharedMemory memory = SharedMemory.CREATOR.createFromParcel(data)) {
                        if (mapped != null || memory.getSize() != FrameWire.CAPACITY || !Process.isIsolated()) {
                            throw new IllegalStateException("Invalid worker");
                        }
                        mapped = memory.mapReadWrite();
                    }
                    int errno = checkIsolation(sentinel);
                    thread.submit(() -> loop = new BenchLoop(BenchLoop.Example.values()[example], session, null))
                            .get(30, TimeUnit.SECONDS);
                    reply.writeNoException();
                    reply.writeInt(Process.myUid());
                    reply.writeInt(Process.myPid());
                    reply.writeInt(errno);
                    reply.writeString(sentinel);
                } else {
                    int held = data.readInt(), pressed = data.readInt();
                    int result = thread.submit(() -> dispatch(code, held, pressed)).get(15, TimeUnit.SECONDS);
                    reply.writeNoException();
                    reply.writeInt(result);
                }
                return true;
            } catch (Exception failure) {
                Log.e("SandboxBench", "Worker failed", failure);
                throw new IllegalStateException(failure.toString());
            }
        }
    };

    private static int checkIsolation(String path) throws ErrnoException {
        try {
            Os.close(Os.open(path, OsConstants.O_RDONLY | OsConstants.O_CLOEXEC, 0));
        } catch (ErrnoException denied) {
            return denied.errno;
        }
        throw new SecurityException("Worker could read a host-private file");
    }

    private int dispatch(int code, int held, int pressed) {
        if (code == CLOSE) {
            int pss = (int) Debug.getPss();
            loop.close();
            loop = null;
            return pss;
        }
        if (code != DRAW) loop.update(held, pressed);
        return code == UPDATE ? 0 : writer.write(mapped, loop.draw());
    }

    @Override public IBinder onBind(Intent intent) {
        return binder;
    }

    @Override public void onDestroy() {
        thread.execute(() -> {
            if (mapped != null) SharedMemory.unmap(mapped);
            if (loop != null) loop.close();
        });
        thread.shutdown();
        super.onDestroy();
    }
}
