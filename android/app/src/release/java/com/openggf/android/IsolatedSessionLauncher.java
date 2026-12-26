package com.openggf.android;

import android.content.Context;
import com.openggf.isolation.SessionLauncher;
import com.openggf.mods.marketplace.Ed25519SignatureProvider;

/** These builds have no mod worker, service declaration or executable importer. */
final class IsolatedSessionLauncher {
    private IsolatedSessionLauncher() { }

    static SessionLauncher create(Context context) { return null; }
    static Ed25519SignatureProvider catalogSignatures() { return (key, message, signature) -> false; }
}
