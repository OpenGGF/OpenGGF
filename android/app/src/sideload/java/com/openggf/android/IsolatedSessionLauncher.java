package com.openggf.android;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.IBinder;
import android.os.Looper;
import android.os.Parcel;
import android.os.ParcelFileDescriptor;
import android.os.RemoteException;
import android.util.Log;

import com.openggf.isolation.SessionLauncher;
import com.openggf.isolation.SessionTransport;
import com.openggf.mods.marketplace.Ed25519SignatureProvider;
import com.openggf.mods.marketplace.TrustedCatalogKey;
import org.bouncycastle.math.ec.rfc8032.Ed25519;

import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.io.OutputStream;
import java.security.SecureRandom;
import java.util.NoSuchElementException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Player side of one disposable game. Every launch binds a new instance of the isolated
 * service, so Android creates a new process with a new isolated UID. Only two pipe ends
 * cross: no file, URI grant, intent extra or permission reaches the worker.
 */
final class IsolatedSessionLauncher implements SessionLauncher {
    /** The JCA verifier is unavailable on older Android. Use the same Ed25519 library on every API. */
    static Ed25519SignatureProvider catalogSignatures() {
        return (spki, message, signature) -> message != null && signature != null
                && signature.length == Ed25519SignatureProvider.SIGNATURE_BYTES
                && TrustedCatalogKey.isValidEd25519Spki(spki)
                && Ed25519.verify(signature, 0, spki, spki.length - TrustedCatalogKey.RAW_KEY_BYTES,
                        message, 0, message.length);
    }

    static final String DESCRIPTOR = "com.openggf.android.session.v1";
    static final int START = IBinder.FIRST_CALL_TRANSACTION;
    static final int KILL = IBinder.FIRST_CALL_TRANSACTION + 1;
    private static final String TAG = "OpenGGFSession";
    private static final long CONNECT_SECONDS = 10;
    private static final SecureRandom INSTANCES = new SecureRandom();

    private final Context context;

    private IsolatedSessionLauncher(Context context) {
        this.context = context.getApplicationContext();
    }

    /**
     * Data and prelinked examples run on API 29 and later. Creator bytecode needs API 34 for exact
     * caller identity and exists only in sideloaded builds. Play builds have no launcher.
     */
    static boolean available() {
        return BuildConfig.EXAMPLE_MODS || BuildConfig.SIDELOAD_CODE;
    }

    static IsolatedSessionLauncher create(Context context) {
        return available() ? new IsolatedSessionLauncher(context) : null;
    }

    @Override public SessionTransport launch() throws IOException {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            throw new IllegalStateException("Launch isolated sessions from a background thread");
        }
        var connection = new Connection();
        Intent intent = new Intent(context, IsolatedSessionService.class);
        // A fresh instance name always means a fresh process. Never reuse a worker.
        String instance = "game" + Long.toUnsignedString(INSTANCES.nextLong(), 36);
        if (!context.bindIsolatedService(intent, Context.BIND_AUTO_CREATE, instance, Runnable::run, connection)) {
            unbind(connection);
            throw new IOException("Isolated session service unavailable");
        }
        ParcelFileDescriptor[] toWorker = null;
        ParcelFileDescriptor[] fromWorker = null;
        Transport transport = null;
        boolean launched = false;
        try {
            IBinder worker = connection.first.get(CONNECT_SECONDS, TimeUnit.SECONDS);
            toWorker = ParcelFileDescriptor.createPipe();
            fromWorker = ParcelFileDescriptor.createPipe();
            transport = new Transport(connection, worker,
                    new ParcelFileDescriptor.AutoCloseInputStream(fromWorker[0]),
                    new ParcelFileDescriptor.AutoCloseOutputStream(toWorker[1]));
            fromWorker[0] = null;
            toWorker[1] = null;
            worker.linkToDeath(transport, 0);
            start(worker, toWorker[0], fromWorker[1]);
            launched = true;
            return transport;
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new InterruptedIOException("Interrupted while opening an isolated session");
        } catch (TimeoutException | ExecutionException | RemoteException failure) {
            throw new IOException("Cannot open an isolated session", failure);
        } finally {
            // Parcel duplicated the worker's ends. Ours close on every path.
            closeAll(toWorker);
            closeAll(fromWorker);
            if (transport != null && !launched) transport.close();
            else if (transport == null) unbind(connection);
        }
    }

    private static void start(IBinder worker, ParcelFileDescriptor input, ParcelFileDescriptor output)
            throws RemoteException {
        Parcel data = Parcel.obtain();
        try {
            data.writeInterfaceToken(DESCRIPTOR);
            data.writeFileDescriptor(input.getFileDescriptor());
            data.writeFileDescriptor(output.getFileDescriptor());
            // One way: a stuck worker can never hold the player's thread inside Binder.
            if (!worker.transact(START, data, null, IBinder.FLAG_ONEWAY)) {
                throw new RemoteException("Isolated session refused its channels");
            }
        } finally {
            data.recycle();
        }
    }

    private void unbind(Connection connection) {
        try {
            context.unbindService(connection);
        } catch (IllegalArgumentException alreadyUnbound) {
            // The binding never completed or was already released.
        }
    }

    private static void closeAll(ParcelFileDescriptor[] ends) {
        if (ends == null) return;
        for (ParcelFileDescriptor end : ends) closeQuietly(end);
    }

    private static void closeQuietly(Closeable closeable) {
        if (closeable == null) return;
        try {
            closeable.close();
        } catch (IOException ignored) {
            // The channel is being revoked; there is nothing else to release.
        }
    }

    private static final class Connection implements ServiceConnection {
        final CompletableFuture<IBinder> first = new CompletableFuture<>();

        @Override public void onServiceConnected(ComponentName name, IBinder service) {
            first.complete(service);
        }

        @Override public void onServiceDisconnected(ComponentName name) {
            first.completeExceptionally(new IOException("Isolated session disconnected"));
        }

        @Override public void onNullBinding(ComponentName name) {
            first.completeExceptionally(new IOException("Isolated session refused the binding"));
        }

        @Override public void onBindingDied(ComponentName name) { onServiceDisconnected(name); }
    }

    /**
     * Closing has three independent effects. A one-way request asks the worker's Binder
     * thread to exit at once, even while the game thread spins. Closing the pipes wakes any
     * blocked read or write on either side. Unbinding removes the only client, after which
     * the system destroys the service and reaps the isolated process whatever it does.
     */
    final class Transport implements SessionTransport, IBinder.DeathRecipient {
        private final Connection connection;
        private final IBinder worker;
        private final InputStream input;
        private final OutputStream output;
        private final AtomicBoolean closed = new AtomicBoolean();

        private Transport(Connection connection, IBinder worker, InputStream input, OutputStream output) {
            this.connection = connection;
            this.worker = worker;
            this.input = input;
            this.output = output;
        }

        @Override public InputStream input() { return input; }
        @Override public OutputStream output() { return output; }

        /** True until the worker process has gone. Exposed for the on-device check. */
        boolean workerAlive() {
            return worker.isBinderAlive() && worker.pingBinder();
        }

        @Override public void binderDied() {
            Log.w(TAG, "Isolated session ended");
            close();
        }

        @Override public void close() {
            if (!closed.compareAndSet(false, true)) return;
            Parcel data = Parcel.obtain();
            try {
                data.writeInterfaceToken(DESCRIPTOR);
                worker.transact(KILL, data, null, IBinder.FLAG_ONEWAY);
            } catch (RemoteException | RuntimeException gone) {
                // Already dead, or its queue is full. The other two effects still apply.
            } finally {
                data.recycle();
            }
            closeQuietly(input);
            closeQuietly(output);
            try {
                worker.unlinkToDeath(this, 0);
            } catch (NoSuchElementException notLinked) {
                // Linking failed during launch.
            }
            unbind(connection);
        }
    }
}
