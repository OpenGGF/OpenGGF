package openggf.timeattack.mp;

import java.net.URI;
import java.util.function.Consumer;

/**
 * Link target for the built-in Time Attack on Android. The menu only offers solo play.
 * Even an accidental call from the multiplayer coordinator must fail before it retains
 * a token, starts a worker, or tries to load the desktop JDK HTTP client.
 */
public final class RecordingUploader implements AutoCloseable {
    public enum Admission { ACCEPTED, DUPLICATE, FULL, TOO_LARGE, CONFLICT, CLOSED, INVALID_URL }

    public RecordingUploader(String sessionToken, boolean trustInsecure) {
        throw unavailable();
    }

    public static String resolveUploadUrl(String uploadUrlOrPath, URI admittedMaster) {
        throw unavailable();
    }

    public synchronized Admission upload(String uploadUrl, byte[] recording, Consumer<Boolean> onDone) {
        throw unavailable();
    }

    @Override public void close() { }

    private static UnsupportedOperationException unavailable() {
        return new UnsupportedOperationException("Time Attack on Android supports solo play only");
    }
}
