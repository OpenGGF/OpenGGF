package com.openggf.android;

import android.app.Service;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Binder;
import android.os.IBinder;
import android.os.Parcel;
import android.os.ParcelFileDescriptor;
import android.os.Process;
import android.os.RemoteException;
import android.util.Log;

import com.openggf.isolation.SessionWorker;

import java.io.File;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * One disposable game per process. The manifest declares this service isolated, so it runs
 * under a fresh isolated UID with no permissions, no app data access and no network. The
 * player hands over exactly two pipe ends. The process exits when the game ends, its
 * channel closes, the player asks, or the player unbinds.
 */
public final class IsolatedSessionService extends Service {
    private static final String TAG = "OpenGGFSession";
    private final AtomicBoolean started = new AtomicBoolean();

    private final Binder bootstrap = new Binder() {
        @Override protected boolean onTransact(int code, Parcel data, Parcel reply, int flags)
                throws RemoteException {
            if (code != IsolatedSessionLauncher.START && code != IsolatedSessionLauncher.KILL) {
                return super.onTransact(code, data, reply, flags);
            }
            data.enforceInterface(IsolatedSessionLauncher.DESCRIPTOR);
            // The service is not exported. Accept only the player's own application UID.
            if (Binder.getCallingUid() != getApplicationInfo().uid) return false;
            if (code == IsolatedSessionLauncher.KILL || !Process.isIsolated()
                    || !started.compareAndSet(false, true)) {
                terminate();
                return true;
            }
            ParcelFileDescriptor input = data.readFileDescriptor();
            ParcelFileDescriptor output = data.readFileDescriptor();
            if (input == null || output == null || data.dataAvail() != 0) {
                terminate();
                return true;
            }
            new Thread(() -> run(input, output), "OpenGGF isolated session").start();
            return true;
        }
    };

    @Override public IBinder onBind(Intent intent) {
        // Before accepting even the transport, check the actual UID and its privileges.
        // Inspect metadata only. Do not open any player files or create a network socket.
        if (!Process.isIsolated() || Process.myUid() == getApplicationInfo().uid
                || !IsolatedSessionLauncher.available()
                || checkSelfPermission(android.Manifest.permission.INTERNET) != PackageManager.PERMISSION_DENIED) {
            return null;
        }
        String path = getApplicationInfo().dataDir;
        if (path == null || path.isEmpty()) return null;
        File player = new File(path);
        if (player.canRead() || player.canWrite() || player.canExecute()) return null;
        return bootstrap;
    }

    @Override public boolean onUnbind(Intent intent) {
        terminate();
        return false;
    }

    @Override public void onDestroy() {
        super.onDestroy();
        terminate();
    }

    private static void run(ParcelFileDescriptor input, ParcelFileDescriptor output) {
        try (var in = new ParcelFileDescriptor.AutoCloseInputStream(input);
             var out = new ParcelFileDescriptor.AutoCloseOutputStream(output)) {
            SessionWorker.run(new AndroidWorkerPlatform(), in, out);
        } catch (Throwable failure) {
            // Never log creator-controlled exception text. The player sees a closed channel.
            Log.e(TAG, "Isolated session stopped: " + failure.getClass().getName());
        } finally {
            terminate();
        }
    }

    /** A spinning or blocked game thread cannot outlive its session. */
    private static void terminate() {
        // This process is unique to one binding. Never accept a PID from a peer.
        if (Process.isIsolated()) Process.killProcess(Process.myPid());
    }
}
