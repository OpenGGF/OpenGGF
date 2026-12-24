package com.openggf.mods.code;

import com.openggf.mods.ModDescriptor;
import com.openggf.mods.ModStorage;
import com.openggf.mods.ModMessageCatalog;
import com.openggf.mods.settings.SettingsDeclaration;

/** One successfully registered owner's pages and save handle. No owner field in the resource. */
public final class OwnedModSettings {
    private final ModDescriptor descriptor;
    private final ModStorage storage;

    OwnedModSettings(ModDescriptor descriptor, ModStorage storage) {
        this.descriptor = descriptor;
        this.storage = storage;
    }

    public String name() { return descriptor.displayName(); }
    public String description() { return descriptor.displayDescription(); }
    public ModStorage storage() { return storage; }
    public String id() { return descriptor.manifest().id(); }
    public ModMessageCatalog messages() { return descriptor.messages(); }
    public SettingsDeclaration schema() { return descriptor.settings(); }

    /** Literals work without a catalog. @name is resolved on each presentation, in the mod's language. */
    public String text(String value) {
        return value.startsWith("@") ? descriptor.messages().textOr(value.substring(1), value.substring(1)) : value;
    }

    public String choice(String key, String token) {
        return descriptor.messages().textOr("settings.choice." + key + "." + token, token);
    }
}
