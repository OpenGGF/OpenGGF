package com.openggf.android;

import android.app.Application;

import com.openggf.platform.HostGamepads;
import com.openggf.platform.PcmDevice;
import com.openggf.platform.HostCapabilities;
import com.openggf.platform.HostWindow;
import com.openggf.platform.PlatformHost;
import com.openggf.platform.StorageLocations;

import java.nio.file.Path;
import java.util.List;
import java.util.function.Consumer;

final class AndroidHost implements PlatformHost {
    private final AndroidSession session;
    private final Application application;
    private final StorageLocations storage;
    private Consumer<List<Path>> pickerResult;

    AndroidHost(AndroidSession session, Application application) {
        this.session = session;
        this.application = application;
        storage = StorageLocations.rootedAt(application.getFilesDir().toPath());
    }

    @Override public StorageLocations storage() { return storage; }
    @Override public HostCapabilities capabilities() {
        return new HostCapabilities(false, false, false, false, false, false, true);
    }
    @Override public HostGamepads gamepads() { return session.gamepads; }
    @Override public HostWindow openWindow(String title, int width, int height, HostWindow.Events events) {
        return new AndroidWindow(session, application, events);
    }
    @Override public PcmDevice openPcmDevice(boolean isolated) {
        return new AudioTrackDevice(application, session.ui);
    }

    @Override public boolean pickGameFiles(boolean folder, Consumer<List<Path>> result) {
        if (pickerResult != null) return false;
        pickerResult = result;
        session.withActivity(activity -> activity.pickRoms(folder));
        return true;
    }

    void pickerFinished(List<Path> files) {
        session.events.add(events -> {
            Consumer<List<Path>> callback = pickerResult;
            pickerResult = null;
            if (callback != null) callback.accept(files);
        });
    }
}
