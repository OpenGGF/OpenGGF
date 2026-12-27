package com.openggf.android;

import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.ClipData;
import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import com.openggf.platform.PerformanceReport;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.UUID;

/** Grants read access to a single immutable generation only after the player taps Share. */
public final class ReportProvider extends ContentProvider {
    static final PerformanceReport.ShareOffer OFFER = new PerformanceReport.ShareOffer();

    public static final class Chosen extends BroadcastReceiver {
        @Override public void onReceive(Context context, Intent intent) {
            OFFER.shared(intent.getAction());
        }
    }

    private static final String NAME = "OpenGGF-performance.txt";
    private static final String TYPE = "text/plain";
    private static final String PREFIX = "performance-";

    private static File directory(Context context) {
        return new File(context.getNoBackupFilesDir(), "performance");
    }

    static File latest(Context context) {
        File[] files = directory(context).listFiles((dir, name) -> name.startsWith(PREFIX) && name.endsWith(".txt"));
        if (files == null || files.length == 0) return null;
        File latest = files[0];
        for (File file : files) if (file.lastModified() > latest.lastModified()) latest = file;
        return latest;
    }

    static boolean save(Context context, String text) {
        File directory = directory(context);
        if (!directory.isDirectory() && !directory.mkdirs()) return false;
        File temp = new File(directory, "pending");
        File next = new File(directory, PREFIX + UUID.randomUUID() + ".txt");
        try {
            Files.write(temp.toPath(), text.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            Files.move(temp.toPath(), next.toPath(), StandardCopyOption.ATOMIC_MOVE);
            File[] files = directory.listFiles();
            if (files != null) for (File old : files) {
                if (!old.equals(next) && old.getName().startsWith(PREFIX)) old.delete();
            }
            OFFER.saved(next.getName());
            return true;
        } catch (IOException | SecurityException unavailable) {
            temp.delete();
            return false;
        }
    }

    private static Uri uri(Context context, File file) {
        return new Uri.Builder().scheme("content").authority(context.getPackageName() + ".performance")
                .appendPath(file.getName()).appendPath(NAME).build();
    }

    static void share(MainActivity activity) {
        File file = latest(activity);
        if (file == null) return;
        Uri content = uri(activity, file);
        Intent send = new Intent(Intent.ACTION_SEND).setType(TYPE).putExtra(Intent.EXTRA_STREAM, content)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        send.setClipData(ClipData.newRawUri(NAME, content));
        // Only choosing a target dismisses the shortcut. Back leaves it on the pause menu.
        Intent chosen = new Intent(activity, Chosen.class).setAction(file.getName());
        var callback = PendingIntent.getBroadcast(activity, 0, chosen,
                PendingIntent.FLAG_ONE_SHOT | PendingIntent.FLAG_IMMUTABLE);
        activity.startActivity(Intent.createChooser(send, null, callback.getIntentSender()));
    }

    private File resolve(Uri requested) {
        Context context = getContext();
        File file = latest(context);
        return file != null && uri(context, file).equals(requested) ? file : null;
    }

    @Override public boolean onCreate() { return true; }
    @Override public String getType(Uri uri) { return resolve(uri) == null ? null : TYPE; }

    @Override public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        File file = resolve(uri);
        if (file == null || !"r".equals(mode)) throw new FileNotFoundException();
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override public Cursor query(Uri uri, String[] projection, String selection, String[] args, String order) {
        File file = resolve(uri);
        if (file == null) return null;
        String[] columns = projection == null ? new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE} : projection;
        MatrixCursor cursor = new MatrixCursor(columns, 1);
        var row = cursor.newRow();
        for (String column : columns) {
            if (OpenableColumns.DISPLAY_NAME.equals(column)) row.add(NAME);
            else if (OpenableColumns.SIZE.equals(column)) row.add(file.length());
            else row.add(null);
        }
        return cursor;
    }

    @Override public Uri insert(Uri uri, ContentValues values) { throw new UnsupportedOperationException(); }
    @Override public int update(Uri uri, ContentValues values, String selection, String[] args) { throw new UnsupportedOperationException(); }
    @Override public int delete(Uri uri, String selection, String[] args) { throw new UnsupportedOperationException(); }
}
