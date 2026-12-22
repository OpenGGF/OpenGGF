package openggf.racing.server.master;

import com.openggf.net.identity.PlayerIdentity;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Collection;
import java.util.List;

/**
 * Proof that a registering verifier holds the private half of the key it enrolls with.
 *
 * <p>A worker signs its public key, advertised fingerprints and the current time. The master
 * accepts the proof within {@link #MAX_SKEW_MILLIS} of its own clock. Without it, anyone with
 * the shared registration token and an enrolled worker's public key could register as that
 * worker and read its leased recordings, although not sign its verdicts.
 */
public final class VerifierRegistrationProof {
    /** Accepted clock difference between a worker and the master, either way. */
    public static final long MAX_SKEW_MILLIS = 5 * 60_000L;
    private static final String DOMAIN = "openggf-verifier-register-v1";

    private VerifierRegistrationProof() { }

    /** Unambiguous signed bytes: each field is length-prefixed and fingerprints are sorted. */
    public static byte[] canonicalBytes(byte[] publicKeyEncoded, Collection<String> fingerprints,
                                        long issuedAtMillis) {
        try {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            DataOutputStream out = new DataOutputStream(bytes);
            writeField(out, DOMAIN.getBytes(StandardCharsets.UTF_8));
            writeField(out, publicKeyEncoded);
            List<String> sorted = fingerprints.stream().sorted().toList();
            out.writeInt(sorted.size());
            for (String fingerprint : sorted) {
                writeField(out, fingerprint.getBytes(StandardCharsets.UTF_8));
            }
            out.writeLong(issuedAtMillis);
            out.flush();
            return bytes.toByteArray();
        } catch (IOException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    /** Whether {@code signature} proves key possession at a time close to {@code nowMillis}. */
    public static boolean verify(byte[] publicKeyEncoded, Collection<String> fingerprints,
                                 long issuedAtMillis, byte[] signature, long nowMillis) {
        if (signature == null || signature.length == 0
                || Math.abs(nowMillis - issuedAtMillis) > MAX_SKEW_MILLIS) {
            return false;
        }
        try {
            return PlayerIdentity.verify(publicKeyEncoded,
                    canonicalBytes(publicKeyEncoded, fingerprints, issuedAtMillis), signature);
        } catch (RuntimeException invalidKey) {
            return false;
        }
    }

    private static void writeField(DataOutputStream out, byte[] field) throws IOException {
        out.writeInt(field.length);
        out.write(field);
    }
}
