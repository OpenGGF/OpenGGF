package com.openggf.android.scene;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.IBinder;
import android.os.Parcel;
import android.os.ParcelFileDescriptor;
import android.os.RemoteException;
import android.os.SharedMemory;
import android.system.ErrnoException;
import android.system.OsConstants;
import android.util.Log;

import com.openggf.mods.scene.host.SceneFrameCodec;
import java.io.IOException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicLong;

/** Host-side lifetime of one isolated service. A reconnect never resumes a broken visit. */
final class SceneBinding implements ServiceConnection, AutoCloseable {
    private static final AtomicLong VISITS = new AtomicLong();
    private final Context context;
    private final CompletableFuture<IBinder> first = new CompletableFuture<>();
    private boolean bound;
    private SceneChannel channel;

    SceneBinding(Context context) { this.context = context; }

    SceneChannel connect(BundledScene scene) {
        Intent intent = new Intent(context, SceneWorker.class);
        try {
            bound = context.bindIsolatedService(intent, Context.BIND_AUTO_CREATE,
                    "visit" + VISITS.incrementAndGet(), Runnable::run, this);
            if (!bound) throw new IllegalStateException("Scene service unavailable");
            IBinder worker = first.get(3, TimeUnit.SECONDS);
            try (SharedMemory memory = SharedMemory.create("scene", SceneFrameCodec.CAPACITY)) {
                SceneChannel.check(memory.setProtect(OsConstants.PROT_READ | OsConstants.PROT_WRITE));
                ParcelFileDescriptor[] sockets = ParcelFileDescriptor.createSocketPair();
                try (ParcelFileDescriptor remote = sockets[1]) {
                    try {
                        channel = new SceneChannel(sockets[0], memory, true);
                    } finally {
                        if (channel == null) sockets[0].close();
                    }
                    send(worker, scene, remote, memory);
                }
            }
            return channel;
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted opening scene", interrupted);
        } catch (TimeoutException | ExecutionException | IOException | ErrnoException | RemoteException failure) {
            throw new IllegalStateException("Cannot open isolated scene", failure);
        }
    }

    private static void send(IBinder worker, BundledScene scene, ParcelFileDescriptor remote,
                             SharedMemory memory) throws RemoteException {
        Parcel data = Parcel.obtain();
        try {
            data.writeInterfaceToken(SceneChannel.DESCRIPTOR);
            data.writeInt(scene.ordinal());
            remote.writeToParcel(data, 0);
            memory.writeToParcel(data, 0);
            SceneChannel.check(worker.transact(IBinder.FIRST_CALL_TRANSACTION, data, null, IBinder.FLAG_ONEWAY));
        } finally {
            data.recycle();
        }
    }

    @Override public void onServiceConnected(ComponentName name, IBinder worker) {
        first.complete(worker);
    }

    @Override public void onServiceDisconnected(ComponentName name) {
        first.completeExceptionally(new IllegalStateException("Scene disconnected during bind"));
    }

    @Override public void onNullBinding(ComponentName name) { onServiceDisconnected(name); }
    @Override public void onBindingDied(ComponentName name) { onServiceDisconnected(name); }

    @Override public void close() {
        try {
            if (channel != null) channel.close();
        } catch (IOException failure) {
            Log.w("OpenGGFScene", "Closing isolated scene socket", failure);
        } finally {
            channel = null;
            unbind();
        }
    }

    void unbind() {
        if (bound) {
            bound = false;
            context.unbindService(this);
        }
    }
}
