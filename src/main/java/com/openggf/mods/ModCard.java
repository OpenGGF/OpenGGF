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
        if (art != null) {
            art = ModManifest.requireArtPath(art, ModInputLimits.DEFAULT_MAX_ENTRY_NAME_BYTES);
            if (!art.toLowerCase(Locale.ROOT).endsWith(".png"))
                throw new IllegalArgumentException("cards.art must name a packaged PNG");
        }
        if (entry != null) entry = ModKeySyntax.requireLocalName(entry);
    }
}
