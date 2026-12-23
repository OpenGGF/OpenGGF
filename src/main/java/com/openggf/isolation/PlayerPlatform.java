package com.openggf.isolation;

import com.openggf.mods.code.ModExecutionHost;
import com.openggf.mods.marketplace.Ed25519SignatureProvider;

/** A trusted player. No package from its library ever enters the player's class loader. */
public interface PlayerPlatform extends ModExecutionHost {
    @Override default Role modRole() { return Role.PLAYER; }

    /** A missing launcher means mod play is unavailable on this build. */
    SessionLauncher sessionLauncher();

    /** Document import and catalogues are separate from worker bytecode admission. */
    default boolean acceptsExternalPackages() { return false; }

    /** Mobile builds accept only the signed feed selected at build time. */
    default boolean allowsCatalogueProperties() { return false; }

    /** Use one verifier per platform, including Android versions without Ed25519 in JCA. */
    default Ed25519SignatureProvider catalogSignatures() { return Ed25519SignatureProvider.jdkDefault(); }

    /** UI hint only. Each worker must enforce its own executable policy before linking. */
    default boolean acceptsCreatorCode() { return acceptsExternalPackages(); }

    /** Platforms with a distinct bytecode format must check the closure before accepting it. */
    default boolean requiresMarketplaceCheck() { return false; }

    /** May open a platform document picker. Only deliver private copies or an empty list. */
    default boolean pickModFiles(java.util.function.Consumer<java.util.List<java.nio.file.Path>> result) {
        return false;
    }

    default SessionPairing pairing() { return null; }

    /** Cancel the private copy after the system picker returns. Its callback must then be suppressed. */
    default boolean cancelModImport() { return false; }

    /** Release only temporary documents owned by the picker. Desktop paths belong to the user. */
    default void releasePickedFiles() { }
}
