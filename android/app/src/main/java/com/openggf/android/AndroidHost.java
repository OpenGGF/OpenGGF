package com.openggf.android;

import android.app.Application;
import android.content.SharedPreferences;
import com.openggf.platform.TouchPreferences;
import com.openggf.platform.TouchPreferences.Control;

import com.openggf.platform.HostGamepads;
import com.openggf.platform.PcmDevice;
import com.openggf.platform.HostCapabilities;
import com.openggf.platform.HostWindow;
import com.openggf.platform.PlatformHost;
import com.openggf.platform.PickedModPackage;
import com.openggf.platform.StorageLocations;
import com.openggf.platform.VorbisDecoder;
import com.openggf.platform.text.FontShaper;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

final class AndroidHost implements PlatformHost, com.openggf.platform.PerformanceReport.Host {
    final AndroidAudioFocus audioFocus;
    private AudioTrackDevice liveDevice;
    private Boolean savedReport;

    @Override public AndroidPerformance openReport() {
        return new AndroidPerformance(application, session, () -> liveDevice == null ? 0 : liveDevice.underrunCount(),
                () -> savedReport = true);
    }

    @Override public boolean reportSaved() {
        if (savedReport == null) savedReport = ReportProvider.latest(application) != null;
        return savedReport;
    }
    @Override public com.openggf.platform.PerformanceReport.ShareOffer pauseOffer() {
        return ReportProvider.OFFER;
    }
    @Override public void shareReport() { session.withActivity(ReportProvider::share); }

    private final ProfileInstall speedSetup;
    @Override public ProfileInstall speedSetup() { return speedSetup; }

    private final AndroidSession session;
    private final Application application;
    private AndroidDiagnostics diagnostics;

    AndroidDiagnostics startDiagnostics(long created) {
        if (!"off".equals(BuildConfig.PERF_TRIAL)) {
            diagnostics = new AndroidDiagnostics(session, application, created);
        }
        return diagnostics;
    }

    @Override public AndroidDiagnostics diagnostics() { return diagnostics; }
    private final StorageLocations storage;
    private final CatalogueFeed catalogue = AndroidCatalogue.configured();
    private final MarketplaceFeed marketplace = AndroidCatalogue.marketplace();
    private final DownloadedCode downloadedCode;
    private final AtomicReference<Consumer<List<Path>>> pickerResult = new AtomicReference<>();
    private final SharedPreferences touchSettings;
    private volatile VorbisPcmCache vorbisPcmCache;
    private volatile TouchPreferences touchPreferences;

    AndroidHost(AndroidSession session, Application application) {
        this.session = session;
        this.application = application;
        audioFocus = new AndroidAudioFocus(application.getSystemService(android.media.AudioManager.class),
                session.ui, AudioTrackDevice.ATTRIBUTES);
        downloadedCode = new DownloadedCode(application.getCodeCacheDir());
        Path files = application.getFilesDir().toPath();
        try {
            // Android 10 aliases /data/user/0 to /data/data. Resolve only the OS-owned
            // parent so links at files/ or inside the package stores still fail validation.
            files = files.getParent().toRealPath().resolve(files.getFileName());
        } catch (IOException unavailable) {
            // Keep the game usable. The catalogue still rejects any unresolved link.
        }
        storage = StorageLocations.rootedAt(files);
        touchSettings = application.getSharedPreferences("touch", 0);
        touchPreferences = readTouchPreferences();
        speedSetup = new ProfileInstall(application, session);
    }

    private TouchPreferences readTouchPreferences() {
        var defaults = TouchPreferences.DEFAULT;
        int size = touchSettings.getInt("size", defaults.size());
        int opacity = touchSettings.getInt("opacity", defaults.opacity());
        boolean vibration = touchSettings.getBoolean("vibration", defaults.vibration());
        var saved = touchSettings.getStringSet("rightControls", null);
        // An empty set is intentional when all four controls are on the left.
        if (saved == null) {
            return new TouchPreferences(size, opacity, touchSettings.getBoolean("leftHanded", false), vibration);
        }
        var right = EnumSet.noneOf(Control.class);
        for (Control control : Control.values()) {
            if (saved.contains(control.name())) right.add(control);
        }
        return new TouchPreferences(size, opacity, right, vibration);
    }

    @Override public StorageLocations storage() { return storage; }
    @Override public CatalogueFeed catalogueFeed() { return catalogue; }
    @Override public MarketplaceFeed marketplaceFeed() { return marketplace; }
    @Override public ClassLoader modClasses(String sha256, byte[] code, Set<String> packages) throws IOException {
        return downloadedCode.load(sha256, code, packages);
    }
    @Override public HostCapabilities capabilities() {
        return new HostCapabilities(false, false, false, BuildConfig.EXAMPLE_MODS, false, false, true,
                catalogue != null || marketplace != null);
    }
    @Override public void touchPulse() {
        session.withActivity(MainActivity::touchPulse);
    }
    @Override public TouchPreferences touchPreferences() { return touchPreferences; }

    @Override public boolean saveTouchPreferences(TouchPreferences settings) {
        var right = new HashSet<String>();
        for (Control control : settings.rightControls()) right.add(control.name());
        if (!touchSettings.edit().putInt("size", settings.size()).putInt("opacity", settings.opacity())
                .putStringSet("rightControls", right).remove("leftHanded").putBoolean("vibration", settings.vibration())
                .commit()) return false;
        touchPreferences = settings;
        return true;
    }

    @Override public boolean gameFolderPickerRestricted() { return true; }
    @Override public boolean importsGameCopies() { return true; }
    @Override public HostGamepads gamepads() { return session.gamepads; }
    @Override public VorbisDecoder vorbisDecoder() { return new AndroidVorbisDecoder(vorbisPcmCache()); }

    // Decoded voice clips for later starts; Android may clear the cache folder at any time.
    private VorbisPcmCache vorbisPcmCache() {
        VorbisPcmCache cache = vorbisPcmCache;
        if (cache == null) {
            cache = new VorbisPcmCache(application.getCacheDir().toPath().resolve("vorbis-pcm"));
            vorbisPcmCache = cache;
        }
        return cache;
    }
    @Override public FontShaper fontShaper() { return AndroidFont::new; }
    @Override public HostWindow openWindow(String title, int width, int height, HostWindow.Events events) {
        return new AndroidWindow(session, application, events);
    }
    @Override public PcmDevice openPcmDevice(boolean isolated) {
        var device = new AudioTrackDevice(application, session.ui, audioFocus);
        if (!isolated) liveDevice = device;
        return device;
    }

    final ModPackagePicker packages = new ModPackagePicker();

    @Override public CompletableFuture<PickedModPackage> pickModPackage() {
        var selection = packages.begin();
        session.withActivity(activity -> packages.open(activity, selection),
                () -> packages.finish(selection.code(), application, null));
        return selection.result();
    }

    @Override public boolean pickGameFiles(boolean folder, Consumer<List<Path>> result) {
        if (!pickerResult.compareAndSet(null, result)) return false;
        session.withActivity(activity -> activity.pickRoms(folder), () -> pickerFinished(Collections.emptyList()));
        return true;
    }

    boolean hasPendingPicker() { return pickerResult.get() != null; }

    void pickerFinished(List<Path> files) {
        Consumer<List<Path>> callback = pickerResult.get();
        if (callback != null) {
            session.postEvent(events -> {
                if (pickerResult.compareAndSet(callback, null)) callback.accept(files);
            });
        }
    }
}
