package com.openggf.mods.mutators;

import com.openggf.game.ModKeySyntax;
import com.openggf.mods.ModMessageCatalog;
import java.util.Objects;

/**
 * Engine-derived registration provenance. Creator definitions contain no claimed owner.
 * {@code messages} is the owner's catalog; the display methods read its reserved
 * {@code mutator.<id>...} IDs and fall back to the definition's English.
 */
public record OwnedMutator(String ownerModId, MutatorDefinition definition, ModMessageCatalog messages) {
    public OwnedMutator(String ownerModId, MutatorDefinition definition) {
        this(ownerModId, definition, null);
    }
    public OwnedMutator {
        ModKeySyntax.requireManifestId(ownerModId);
        Objects.requireNonNull(definition, "definition");
        ModKeySyntax.requireOwnedKey(ownerModId, definition.localId());
        if (messages == null) messages = ModMessageCatalog.none(ownerModId);
        else if (!messages.ownerModId().equals(ownerModId))
            throw new IllegalArgumentException("Catalog belongs to another mod");
    }
    public String key() { return ModKeySyntax.requireOwnedKey(ownerModId, definition.localId()); }

    /** The title in the player's language ({@code mutator.<id>.title}). */
    public String title() {
        return messages.textOr(ModMessageCatalog.mutatorId(definition.localId(), "title"), definition.title());
    }

    /** The description in the player's language ({@code mutator.<id>.description}). */
    public String description() {
        return messages.textOr(ModMessageCatalog.mutatorId(definition.localId(), "description"),
                definition.description());
    }

    /** An option's label ({@code mutator.<id>.<option>.label}). */
    public String optionLabel(String optionId) {
        return messages.textOr(ModMessageCatalog.mutatorId(definition.localId(), optionId, "label"),
                definition.option(optionId).label());
    }

    /** An option's help ({@code mutator.<id>.<option>.help}). */
    public String optionHelp(String optionId) {
        return messages.textOr(ModMessageCatalog.mutatorId(definition.localId(), optionId, "help"),
                definition.option(optionId).help());
    }

    /**
     * A choice token's label ({@code mutator.<id>.<option>.choice.<token>}), else the token as
     * words: {@code low_gravity} reads "Low gravity".
     */
    public String choiceLabel(String optionId, String token) {
        String words = token.replace('_', ' ');
        String fallback = words.isEmpty() ? words : Character.toUpperCase(words.charAt(0)) + words.substring(1);
        return messages.textOr(ModMessageCatalog.mutatorId(definition.localId(), optionId, "choice", token), fallback);
    }
}
