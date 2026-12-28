package openggf.racing.server.master;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.openggf.net.protocol.VerdictCodec;
import openggf.timeattack.AttemptInputRecording;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/**
 * A private, portable snapshot of a moderation item and its exact input recording.
 * The digest detects a wrong or damaged upload. It does not authenticate an edited export.
 * Older items may still have the upload but lack the original job and swap receipts.
 */
public record ModerationEvidence(int version, IdentityStore.ModerationItemRecord item,
                                 VerificationJobQueue.Job claim, byte[] recording) {
    public static final int VERSION = 1;
    private static final int MAX_FILE_BYTES = 2 * 1024 * 1024;
    private static final ObjectMapper JSON = new ObjectMapper()
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .enable(com.fasterxml.jackson.core.JsonParser.Feature.STRICT_DUPLICATE_DETECTION);

    public ModerationEvidence {
        if (version != VERSION || item == null || item.id() < 1 || !VerdictCodec.isFail(item.result())
                || item.fingerprint() == null || item.jobId() == null || item.attemptRef() == null
                || item.roomId() == null || item.trackKey() == null
                || recording == null || recording.length > AttemptInputRecording.MAX_ENCODED_BYTES
                || !digest(recording).equals(item.recordingHash())) {
            throw new IllegalArgumentException("recording does not match the moderation item");
        }
        if (claim != null && (!item.recordingHash().equals(claim.inputRecordingHashHex())
                || !item.jobId().equals(claim.jobId()) || !item.attemptRef().equals(claim.attemptRef())
                || !item.fingerprint().equals(claim.identityFingerprint())
                || !item.roomId().equals(claim.roomId()) || !item.trackKey().equals(claim.trackKey()))) {
            throw new IllegalArgumentException("verification claim does not match the moderation item");
        }
        recording = recording.clone();
    }

    @Override public byte[] recording() {
        return recording.clone();
    }

    /** Private from creation on POSIX. Do not overwrite an existing file or publish a partial export. */
    static void save(Path destination, String response, long itemId) throws IOException {
        Path temp = Files.createTempFile(destination.toAbsolutePath().getParent(), ".moderation-", ".tmp");
        try {
            Files.writeString(temp, response);
            if (read(temp).item().id() != itemId) throw new IOException("unexpected moderation item");
            Files.move(temp, destination);
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    public static ModerationEvidence read(Path path) throws IOException {
        try (var input = Files.newInputStream(path)) {
            byte[] bytes = input.readNBytes(MAX_FILE_BYTES + 1);
            if (bytes.length > MAX_FILE_BYTES) throw new IOException("moderation file too large");
            ModerationEvidence evidence = JSON.readValue(bytes, ModerationEvidence.class);
            if (evidence == null) throw new IOException("missing moderation item");
            return evidence;
        }
    }

    private static String digest(byte[] data) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
        } catch (NoSuchAlgorithmException unavailable) {
            throw new IllegalStateException(unavailable);
        }
    }
}
