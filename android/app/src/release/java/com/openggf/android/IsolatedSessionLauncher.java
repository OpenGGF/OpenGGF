package com.openggf.android;

import android.content.Context;
import com.openggf.isolation.SessionLauncher;
import com.openggf.mods.marketplace.Ed25519SignatureProvider;

/** This distribution has no mod worker, service declaration, executable importer or network permission. */
final class IsolatedSessionLauncher {
    private IsolatedSessionLauncher() { }

    static SessionLauncher create(Context context) { return null; }
    static Ed25519SignatureProvider catalogSignatures() { return (key, message, signature) -> false; }
}
