package com.openggf.mods.marketplace;

import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.Provider;
import java.security.PublicKey;
import java.security.Signature;
import java.security.spec.X509EncodedKeySpec;
import java.util.Objects;

/**
 * Abstraction over an established JCA Ed25519 signature verification provider.
 * No custom cryptographic primitives are implemented here.
 */
@FunctionalInterface
public interface Ed25519SignatureProvider {
    String ALGORITHM = "Ed25519";
    int SIGNATURE_BYTES = 64;

    /**
     * Verifies an exact Ed25519 signature over {@code message} using an X.509 SPKI-encoded
     * Ed25519 public key.
     */
    boolean verify(byte[] x509SpkiPublicKey, byte[] message, byte[] signatureBytes);

    /** Returns the default provider backed by the JVM's installed {@code Ed25519} JCA provider. */
    static Ed25519SignatureProvider jdkDefault() {
        return JdkEd25519SignatureProvider.DEFAULT;
    }

    /** Returns a provider pinned to a specific JCA {@link Provider} instance (for example Conscrypt). */
    static Ed25519SignatureProvider forProvider(Provider provider) {
        Objects.requireNonNull(provider, "provider");
        return new JdkEd25519SignatureProvider(provider);
    }

    /** Standard JCA-backed verifier using {@link KeyFactory} and {@link Signature} with {@code Ed25519}. */
    final class JdkEd25519SignatureProvider implements Ed25519SignatureProvider {
        static final JdkEd25519SignatureProvider DEFAULT = new JdkEd25519SignatureProvider(null);

        private final Provider provider;

        private JdkEd25519SignatureProvider(Provider provider) {
            this.provider = provider;
        }

        @Override
        public boolean verify(byte[] x509SpkiPublicKey, byte[] message, byte[] signatureBytes) {
            if (x509SpkiPublicKey == null || message == null || signatureBytes == null) {
                return false;
            }
            if (!TrustedCatalogKey.isValidEd25519Spki(x509SpkiPublicKey)
                    || signatureBytes.length != SIGNATURE_BYTES) {
                return false;
            }
            try {
                KeyFactory keyFactory = provider == null
                        ? KeyFactory.getInstance(ALGORITHM)
                        : KeyFactory.getInstance(ALGORITHM, provider);
                PublicKey publicKey = keyFactory.generatePublic(new X509EncodedKeySpec(x509SpkiPublicKey));
                Signature verifier = provider == null
                        ? Signature.getInstance(ALGORITHM)
                        : Signature.getInstance(ALGORITHM, provider);
                verifier.initVerify(publicKey);
                verifier.update(message);
                return verifier.verify(signatureBytes);
            } catch (GeneralSecurityException | IllegalArgumentException failure) {
                return false;
            }
        }
    }
}
