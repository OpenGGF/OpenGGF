package com.openggf.mods;

import java.util.Map;

/**
 * This mod's own translatable text, read from the ARB catalog it ships at {@code i18n/}
 * ({@code i18n/source/*.arb} in English, {@code i18n/locales/<tag>.arb} for translations; the
 * same format and tools as OpenGGF's own menus). Get it from {@code ModContext.messages()} in
 * {@code register} or {@code SceneContext.messages()} in a scene; the handle may be kept.
 *
 * <p>Text follows the player's OpenGGF language as it changes, with no restart: the mod's
 * translation for that language, then the languages its {@code @@parents} name, then the mod's
 * English. An ID the catalog lacks, or a mod with no catalog, gives back the ID itself, so a
 * missing message shows up on screen instead of crashing. A broken catalog is reported in the
 * Mod Manager and falls back to English. Messages are ICU MessageFormat with named arguments,
 * such as {@code "{count, plural, one {# ring} other {# rings}}"}.</p>
 *
 * <p>Some IDs are read by OpenGGF itself rather than by mod code: {@code mod.name},
 * {@code mod.description} and {@code mod.title_entry} replace the manifest name, description
 * and master-title entry label; {@code mutator.<id>.title}, {@code mutator.<id>.description},
 * {@code mutator.<id>.<option>.label}, {@code mutator.<id>.<option>.help} and
 * {@code mutator.<id>.<option>.choice.<token>} replace a mutator's English text. These take no
 * arguments.</p>
 */
@com.openggf.game.ModApi
public interface ModMessages {
    /** The message {@code id}, which takes no arguments, in the player's language; the ID itself when missing. */
    String text(String id);

    /**
     * The message {@code id} formatted with named {@code arguments}: numbers for plural and
     * {@code number} arguments, text for the rest. Throws {@link IllegalArgumentException} when
     * the argument names or kinds differ from the English message (the same in every language).
     * Returns the ID itself when the message is missing.
     */
    String text(String id, Map<String, ?> arguments);

    /**
     * Changes whenever the player picks another language. Cache laid-out text together with the
     * revision it was made at, and rebuild it when this differs.
     */
    long revision();

    /**
     * The BCP 47 tag of the language this mod's text is currently in ({@code "de"}, {@code "es"}
     * for a player using {@code es-419} when the mod has only Spanish, {@code "en"} otherwise).
     */
    String languageTag();
}
