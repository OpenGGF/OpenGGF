package com.openggf.android;

import com.openggf.platform.PlatformHost;
import org.bouncycastle.asn1.x509.SubjectPublicKeyInfo;
import org.bouncycastle.crypto.params.Ed25519PublicKeyParameters;
import org.bouncycastle.crypto.signers.Ed25519Signer;

import java.util.Base64;

/** Build-time pin. Use a verifier local to the request, without modifying the system provider list. */
final class AndroidCatalogue {
    private AndroidCatalogue() { }

    static PlatformHost.CatalogueFeed configured() {
        // Gradle has already parsed and re-encoded this exact SPKI with the Ed25519 key factory.
        var spki = SubjectPublicKeyInfo.getInstance(Base64.getDecoder().decode(BuildConfig.CATALOGUE_KEY));
        var pin = new Ed25519PublicKeyParameters(spki.getPublicKeyData().getOctets());
        return new PlatformHost.CatalogueFeed(BuildConfig.CATALOGUE_URL, (message, signature) -> {
            var verifier = new Ed25519Signer();
            verifier.init(false, pin);
            verifier.update(message, 0, message.length);
            return verifier.verifySignature(signature);
        });
    }
}
