package com.openggf.android.scene;

import static com.openggf.android.scene.SceneChannel.*;

import android.app.Service;
import android.content.Intent;
import android.os.Binder;
import android.os.IBinder;
import android.os.Parcel;
import android.os.ParcelFileDescriptor;
import android.os.Process;
import android.os.RemoteException;
import android.os.SharedMemory;
import android.system.ErrnoException;
import android.util.Log;

import com.openggf.IsolatedSceneLoop;
import com.openggf.mods.code.WorkerRegistration;
import com.openggf.mods.scene.host.SessionMedia;

import java.io.IOException;
import java.util.concurrent.atomic.AtomicBoolean;

/** One service instance, isolated UID, application entrypoint and callback thread per visit. */
public final class SceneWorker extends Service {
    private final AtomicBoolean started = new AtomicBoolean();
    private final Binder bootstrap = new Binder() {
        @Override protected boolean onTransact(int code, Parcel data, Parcel reply, int flags)
                throws RemoteException {
            if (code != FIRST_CALL_TRANSACTION) return super.onTransact(code, data, reply, flags);
            data.enforceInterface(DESCRIPTOR);
            check(Process.isIsolated() && started.compareAndSet(false, true));
            BundledScene scene = BundledScene.values()[data.readInt()];
            ParcelFileDescriptor socket = ParcelFileDescriptor.CREATOR.createFromParcel(data);
            SharedMemory memory = SharedMemory.CREATOR.createFromParcel(data);
            new Thread(() -> run(scene, socket, memory), "OpenGGF isolated scene").start();
            return true;
        }
    };

    @Override public IBinder onBind(Intent intent) {
        check(Process.isIsolated());
        return bootstrap;
    }

    @Override public void onDestroy() {
        super.onDestroy();
        // A callback may be spinning or blocked even after the host has revoked the channel.
        // This process is unique to this binding. Never accept a PID supplied by a peer.
        if (Process.isIsolated()) Process.killProcess(Process.myPid());
    }

    private static void run(BundledScene scene, ParcelFileDescriptor socket, SharedMemory memory) {
        try (socket; memory; var channel = new SceneChannel(socket, memory, false)) {
            serve(scene, channel);
        } catch (IOException | ErrnoException | RuntimeException | LinkageError failure) {
            // Closing the channel immediately wakes the owner. Do not send exception objects
            // or creator-controlled exception text back to the application.
            Log.e("OpenGGFScene", "Worker stopped: " + failure.getClass().getName());
        }
    }

    private static void serve(BundledScene scene, SceneChannel channel) throws IOException {
        int sequence = 1;
        var open = channel.receive(sequence);
        check(open.kind() == OPEN && open.argument() >= 320 && open.argument() <= 800 && open.flags() == 224);
        var broker = new WorkerPorts(channel, scene);
        broker.begin(sequence);
        var ports = broker.ports();
        var registration = WorkerRegistration.register(scene.owner, BundledScene.GAME,
                scene.width, scene.createInWorker());
        try (var library = SessionMedia.read(scene.cartridges(), channel.payload(open.size()))) {
            var loop = new IsolatedSceneLoop(registration, library, ports, open.argument(), open.flags());
            channel.send(sequence, DONE, OPEN, status(loop, false), 0);
            while (true) {
                Message message = channel.receive(++sequence);
                broker.begin(sequence);
                int bytes = 0;
                switch (message.kind()) {
                    case UPDATE -> loop.update(channel.payload(message.size()));
                    case DRAW -> bytes = loop.draw(channel.buffer());
                    case FOCUS_LOST -> loop.focusLost();
                    case CLOSE -> {
                        loop.close();
                        channel.send(sequence, DONE, CLOSE, 0, 0);
                        return;
                    }
                    default -> throw new IllegalStateException("Unknown scene command");
                }
                channel.send(sequence, DONE, message.kind(), status(loop, ports.input().takeStartKeyRead()), bytes);
            }
        }
    }

    private static int status(IsolatedSceneLoop loop, boolean claimed) {
        return (claimed ? KEY_CLAIMED : 0) | (loop.exitGame() ? GAME_TITLE : 0)
                | (loop.exitMaster() ? MASTER_TITLE : 0);
    }
}
