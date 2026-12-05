package com.openggf.android;

import android.app.Application;
import android.content.SharedPreferences;
import com.openggf.platform.TouchPreferences;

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
    private final SharedPreferences touchSettings;
    private TouchPreferences touchPreferences;

    AndroidHost(AndroidSession session, Application application) {
        this.session = session;
        this.application = application;
        storage = StorageLocations.rootedAt(application.getFilesDir().toPath());
        touchSettings = application.getSharedPreferences("touch", 0);
        var defaults = TouchPreferences.DEFAULT;
        touchPreferences = new TouchPreferences(touchSettings.getInt("size", defaults.size()),
                touchSettings.getInt("opacity", defaults.opacity()),
                touchSettings.getBoolean("leftHanded", defaults.leftHanded()),
                touchSettings.getBoolean("vibration", defaults.vibration()));
    }

    @Override public StorageLocations storage() { return storage; }
    @Override public HostCapabilities capabilities() {
        return new HostCapabilities(false, false, false, false, false, false, true);
    }
    @Override public void touchPulse() {
        session.withActivity(MainActivity::touchPulse);
    }
    @Override public TouchPreferences touchPreferences() { return touchPreferences; }

    @Override public boolean saveTouchPreferences(TouchPreferences settings) {
        if (!touchSettings.edit().putInt("size", settings.size()).putInt("opacity", settings.opacity())
                .putBoolean("leftHanded", settings.leftHanded()).putBoolean("vibration", settings.vibration())
                .commit()) return false;
        touchPreferences = settings;
        return true;
    }

    @Override public boolean gameFolderPickerRestricted() { return true; }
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
