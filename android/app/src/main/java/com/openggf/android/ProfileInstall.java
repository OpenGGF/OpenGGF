package com.openggf.android;

import android.app.Application;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.net.Uri;
import android.os.Build;
import android.os.UserManager;
import android.provider.Settings;
import android.util.Log;

import com.openggf.platform.SpeedSetup;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.Properties;
import java.util.zip.CRC32;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Installs this same APK once more, together with the list of methods play needs.
 *
 * <p>Android 15 reads that list from the APK when it installs it. Earlier versions only read it from a
 * .dm file beside the APK, which a browser or file manager never supplies. Without it the game's code is
 * interpreted until each method has run tens of thousands of times.
 */
final class ProfileInstall implements SpeedSetup {
    /** Android 12 and later, and the older layout Android 10 and 11 read. */
    private static final String PROFILE = "art-profile/baseline.prof";
    private static final String OLD_PROFILE = "art-profile/android-10.prof";
    private static final String STATUS = "com.openggf.android.PROFILE_INSTALL";
    private static final int HEADER_BYTES = 1 << 16;

    private final Application application;
    private final AndroidSession session;
    private final File record;
    private final boolean available;
    private final Progress progress = new Progress();
    /** The attempt that waits for the player to come back from Settings, or 0. */
    private volatile int awaitingPermission;

    ProfileInstall(Application application, AndroidSession session) {
        this.application = application;
        this.session = session;
        record = new File(application.getNoBackupFilesDir(), "speed-setup.properties");
        available = needed();
        if (available) discardLeftovers();
    }

    @Override public boolean available() { return available; }
    @Override public Step step() { return progress.step(); }

    private boolean needed() {
        try {
            application.getAssets().open(profileAsset()).close();
        } catch (IOException missing) {
            return false;
        }
        var user = application.getSystemService(UserManager.class);
        if (user.hasUserRestriction(UserManager.DISALLOW_INSTALL_UNKNOWN_SOURCES)
                || user.hasUserRestriction(UserManager.DISALLOW_INSTALL_UNKNOWN_SOURCES_GLOBALLY)
                || user.hasUserRestriction(UserManager.DISALLOW_INSTALL_APPS)) return false;
        String header = codeHeader(new File(application.getApplicationInfo().sourceDir));
        Log.i("OpenGGF", "Installed code state: " + setting(header, "compiler-filter") + ", "
                + setting(header, "compilation-reason"));
        return !prepared(header, Build.VERSION.SDK_INT);
    }

    /** Whether Android compiled the code play uses. Only an unreadable state is judged by the version alone. */
    static boolean prepared(String header, int sdk) {
        String filter = setting(header, "compiler-filter");
        if (filter == null) return sdk >= 35;
        // Android 10 reports "speed-profile" for every install, even when it had no list to compile from.
        if (filter.equals("speed-profile") && sdk < 35) return !"install".equals(setting(header, "compilation-reason"));
        return filter.startsWith("speed") || filter.startsWith("everything");
    }

    private static String profileAsset() { return Build.VERSION.SDK_INT >= 31 ? PROFILE : OLD_PROFILE; }

    /** The start of the file Android compiled the APK into, which says how. Empty if it cannot be read. */
    private static String codeHeader(File apk) {
        for (String isa : Build.SUPPORTED_ABIS) {
            String folder = isa.startsWith("arm64") ? "arm64" : isa.startsWith("arm") ? "arm" : isa;
            File code = new File(apk.getParentFile(), "oat/" + folder + "/" + apk.getName().replace(".apk", ".odex"));
            if (!code.isFile()) continue;
            try (InputStream in = new FileInputStream(code)) {
                return new String(read(in, HEADER_BYTES), StandardCharsets.ISO_8859_1);
            } catch (IOException | SecurityException unreadable) {
                return "";
            }
        }
        return "";
    }

    /** InputStream.readNBytes and readAllBytes only exist from Android 13. */
    private static byte[] read(InputStream in, int limit) throws IOException {
        var bytes = new ByteArrayOutputStream();
        byte[] buffer = new byte[1 << 14];
        for (int count; bytes.size() < limit && (count = in.read(buffer, 0, Math.min(buffer.length, limit - bytes.size()))) > 0; ) {
            bytes.write(buffer, 0, count);
        }
        return bytes.toByteArray();
    }

    /** Compiled files open with NUL-terminated name and value pairs. */
    static String setting(String header, String name) {
        int start = header.indexOf(name + '\0');
        if (start < 0) return null;
        start += name.length() + 1;
        int end = header.indexOf('\0', start);
        return end < 0 ? null : header.substring(start, end);
    }

    // The answer. "yes" also names the version it was given for: after an update the player said yes
    // to before, ask once more. Neither answer opens the question twice for one version.
    private synchronized Properties answers() {
        var saved = new Properties();
        if (record.isFile()) {
            try (var in = Files.newBufferedReader(record.toPath())) {
                saved.load(in);
            } catch (IOException | IllegalArgumentException unreadable) {
                // Treat a damaged record as "no" rather than asking on every start.
                saved.setProperty("answer", "no");
            }
        }
        return saved;
    }

    private synchronized void answer(String answer, boolean permission) {
        var saved = new Properties();
        saved.setProperty("answer", answer);
        saved.setProperty("version", version());
        if (permission) saved.setProperty("permission", "asked");
        var temp = new File(record.getPath() + ".tmp");
        try {
            try (var out = Files.newBufferedWriter(temp.toPath())) { saved.store(out, null); }
            Files.move(temp.toPath(), record.toPath(), StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException unavailable) {
            Log.w("OpenGGF", "Could not remember the speed setup answer", unavailable);
        }
    }

    private String version() {
        return BuildConfig.VERSION_CODE + "/" + BuildConfig.VERSION_NAME;
    }

    @Override public boolean askNow() {
        if (!available || step() != Step.IDLE) return false;
        var saved = answers();
        if (!shouldAsk(saved, version(), canInstall())) return false;
        // Ask only once more about a permission that closed the app.
        if (version().equals(saved.getProperty("version"))) answer("yes", false);
        return true;
    }

    static boolean shouldAsk(Properties saved, String version, boolean canInstall) {
        String answer = saved.getProperty("answer");
        if (answer == null) return true;
        if (!answer.equals("yes")) return false;
        // Some versions close the app when the permission is switched on, before the work could start.
        return !version.equals(saved.getProperty("version")) || saved.getProperty("permission") != null && canInstall;
    }

    @Override public void decline() { answer("no", false); }

    private boolean canInstall() { return application.getPackageManager().canRequestPackageInstalls(); }

    @Override public void start() {
        int attempt = progress.begin();
        boolean allowed = canInstall();
        answer("yes", !allowed);
        if (allowed) install(attempt);
        else session.withActivity(activity -> {
            if (!progress.working(attempt)) return;
            awaitingPermission = attempt;
            try {
                activity.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:" + application.getPackageName())));
            } catch (RuntimeException unavailable) {
                Log.w("OpenGGF", "No settings page for installing apps", unavailable);
                permissionReturned();
            }
        }, this::cancel);
    }

    /**
     * Called on the UI thread whenever OpenGGF comes to the front. Android 14's settings page hands over
     * to a second page, so its result never says when the player is done.
     */
    void permissionReturned() {
        int attempt = awaitingPermission;
        awaitingPermission = 0;
        if (!progress.working(attempt)) return;
        answer("yes", false);
        if (canInstall()) install(attempt);
        else progress.finish(attempt, Step.NOT_ALLOWED);
    }

    @Override public void cancel() {
        int open = progress.cancel();
        if (open >= 0) abandon(open);
    }

    private PackageInstaller installer() { return application.getPackageManager().getPackageInstaller(); }

    private void abandon(int id) {
        try {
            installer().abandonSession(id);
        } catch (RuntimeException gone) {
            Log.i("OpenGGF", "Install session already closed");
        }
    }

    /** A copy left by a start that was killed halfway would only take up space. */
    private void discardLeftovers() {
        try {
            for (var left : installer().getMySessions()) abandon(left.getSessionId());
        } catch (RuntimeException unavailable) {
            Log.w("OpenGGF", "Could not check for old install sessions", unavailable);
        }
    }

    private void install(int attempt) {
        new Thread(() -> {
            int id = -1;
            try {
                File apk = new File(application.getApplicationInfo().sourceDir);
                // One copy for the session, one while Android swaps them, and the prepared code.
                if (apk.getUsableSpace() < apk.length() * 3) {
                    progress.finish(attempt, Step.NO_SPACE);
                    return;
                }
                var params = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
                params.setAppPackageName(application.getPackageName());
                params.setSize(apk.length());
                if (Build.VERSION.SDK_INT >= 31) {
                    params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED);
                }
                id = installer().createSession(params);
                if (!progress.opened(attempt, id)) {
                    abandon(id);
                    return;
                }
                try (var open = installer().openSession(id)) {
                    try (var in = new FileInputStream(apk); var out = open.openWrite("base.apk", 0, apk.length())) {
                        byte[] buffer = new byte[1 << 16];
                        for (int read; (read = in.read(buffer)) > 0; ) {
                            if (!progress.working(attempt)) return;
                            out.write(buffer, 0, read);
                        }
                        open.fsync(out);
                    }
                    byte[] metadata = metadata();
                    try (var out = open.openWrite("base.dm", 0, metadata.length)) {
                        out.write(metadata);
                        open.fsync(out);
                    }
                    var result = new Intent(application, Result.class).setAction(STATUS);
                    int flags = PendingIntent.FLAG_UPDATE_CURRENT
                            | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0);
                    var receiver = PendingIntent.getBroadcast(application, 0, result, flags).getIntentSender();
                    if (progress.commit(attempt)) open.commit(receiver);
                }
            } catch (IOException | RuntimeException failure) {
                Log.w("OpenGGF", "Could not install again", failure);
                if (id >= 0) abandon(id);
                progress.finish(attempt, Step.FAILED);
            }
        }, "OpenGGF speed setup").start();
    }

    /** The .dm file: a zip holding only the method list. */
    private byte[] metadata() throws IOException {
        byte[] profile;
        try (var in = application.getAssets().open(profileAsset())) { profile = read(in, Integer.MAX_VALUE); }
        var bytes = new ByteArrayOutputStream(profile.length + 256);
        try (var zip = new ZipOutputStream(bytes)) {
            var entry = new ZipEntry("primary.prof");
            entry.setMethod(ZipEntry.STORED);
            entry.setSize(profile.length);
            var crc = new CRC32();
            crc.update(profile);
            entry.setCrc(crc.getValue());
            zip.putNextEntry(entry);
            zip.write(profile);
            zip.closeEntry();
        }
        return bytes.toByteArray();
    }

    /**
     * How the latest attempt stands. The player cancels on one thread while another copies, so every change
     * names its attempt and is refused once that attempt is over.
     */
    static final class Progress {
        private Step step = Step.IDLE;
        private int attempt;
        private int session = -1;
        private boolean committed;

        synchronized Step step() { return step; }

        synchronized int begin() {
            step = Step.WORKING;
            session = -1;
            committed = false;
            return ++attempt;
        }

        synchronized boolean working(int id) { return id == attempt && step == Step.WORKING; }

        /** False if the attempt ended first: the caller still owns the session and must abandon it. */
        synchronized boolean opened(int id, int openSession) {
            if (!working(id)) return false;
            session = openSession;
            return true;
        }

        /** Whether to hand the session to Android. From then on only Android ends the attempt. */
        synchronized boolean commit(int id) {
            if (!working(id)) return false;
            committed = true;
            return true;
        }

        /** The session to abandon, or -1. */
        synchronized int cancel() {
            if (committed) return -1;
            step = Step.CANCELLED;
            return session;
        }

        synchronized void finish(int id, Step result) {
            if (!working(id)) return;
            step = result;
            committed = false;
        }

        /** Android's answer. A late one about an older session is ignored. */
        synchronized void answered(int answeredSession, Step result) {
            if (answeredSession == session) finish(attempt, result);
        }
    }

    private void result(Intent intent) {
        int id = intent.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1);
        int status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
        String detail = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);
        Log.i("OpenGGF", "Install again: status " + status + ", " + detail);
        switch (status) {
            case PackageInstaller.STATUS_PENDING_USER_ACTION -> session.withActivity(activity ->
                    activity.startActivity(intent.getParcelableExtra(Intent.EXTRA_INTENT)));
            case PackageInstaller.STATUS_SUCCESS -> { }
            case PackageInstaller.STATUS_FAILURE_ABORTED -> progress.answered(id,
                    detail != null && detail.contains("VERIFICATION") ? Step.BLOCKED : Step.CANCELLED);
            case PackageInstaller.STATUS_FAILURE_BLOCKED -> progress.answered(id, Step.BLOCKED);
            case PackageInstaller.STATUS_FAILURE_STORAGE -> progress.answered(id, Step.NO_SPACE);
            default -> progress.answered(id, detail != null && detail.contains("VERIFICATION") ? Step.BLOCKED : Step.FAILED);
        }
    }

    /** Android's answers about the session. */
    public static final class Result extends BroadcastReceiver {
        @Override public void onReceive(Context context, Intent intent) {
            var running = AndroidSession.running();
            if (running != null && STATUS.equals(intent.getAction())) running.host.speedSetup().result(intent);
        }
    }
}
