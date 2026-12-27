package com.openggf.android;

import com.openggf.platform.PlatformHost;
import org.bouncycastle.asn1.x509.SubjectPublicKeyInfo;
import org.bouncycastle.crypto.params.Ed25519PublicKeyParameters;
import org.bouncycastle.crypto.signers.Ed25519Signer;

import java.util.Base64;
import java.util.Set;
import java.util.function.BiPredicate;

/** Build-time pins. Use a verifier local to the request, without modifying the system provider list. */
final class AndroidCatalogue {
    private AndroidCatalogue() { }

    static PlatformHost.CatalogueFeed configured() {
        return BuildConfig.CATALOGUE_URL.isEmpty() ? null
                : new PlatformHost.CatalogueFeed(BuildConfig.CATALOGUE_URL, signedBy(BuildConfig.CATALOGUE_KEY));
    }

    static PlatformHost.MarketplaceFeed marketplace() {
        if (BuildConfig.MARKETPLACE_URL.isEmpty()) return null;
        String hosts = BuildConfig.MARKETPLACE_REDIRECTHOSTS;
        return new PlatformHost.MarketplaceFeed(BuildConfig.MARKETPLACE_URL,
                hosts.isEmpty() ? Set.of() : Set.of(hosts.split(",")), anyOf(BuildConfig.MARKETPLACE_LISTKEYS), anyOf(BuildConfig.MARKETPLACE_CODEKEYS));
    }

    private static BiPredicate<byte[], byte[]> anyOf(String keys) {
        BiPredicate<byte[], byte[]> pinned = (message, signature) -> false;
        for (String key : keys.split(",")) pinned = pinned.or(signedBy(key));
        return pinned;
    }

    private static BiPredicate<byte[], byte[]> signedBy(String key) {
        // Gradle has already parsed and re-encoded this exact SPKI with the Ed25519 key factory.
        var spki = SubjectPublicKeyInfo.getInstance(Base64.getDecoder().decode(key));
        var pin = new Ed25519PublicKeyParameters(spki.getPublicKeyData().getOctets());
        return (message, signature) -> {
            var verifier = new Ed25519Signer();
            verifier.init(false, pin);
            verifier.update(message, 0, message.length);
            return verifier.verifySignature(signature);
        };
    }
}
