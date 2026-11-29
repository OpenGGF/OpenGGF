package com.openggf.mods;

import com.openggf.game.ModKeySyntax;
import com.openggf.io.ModInputLimits;

import java.util.Locale;

/** One manifest-declared hub card. All fields are safe to read before code trust. */
public record ModCard(String id, String title, String subtitle, String art, String entry) {
    public ModCard {
        id = ModKeySyntax.requireLocalName(id);
        title = ModManifest.requireDisplayText(title, "cards.title");
        if (subtitle != null) subtitle = ModManifest.requireDisplayText(subtitle, "cards.subtitle");
        if (art != null) art = requirePngPath(art, "cards.art");
        if (entry != null) entry = ModKeySyntax.requireLocalName(entry);
    }

    static String requirePngPath(String art, String field) {
        String path = ModManifest.requireArtPath(art, ModInputLimits.DEFAULT_MAX_ENTRY_NAME_BYTES);
        if (!path.toLowerCase(Locale.ROOT).endsWith(".png"))
            throw new IllegalArgumentException(field + " must name a packaged PNG");
        return path;
    }
}
