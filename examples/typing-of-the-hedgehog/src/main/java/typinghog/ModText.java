package typinghog;

import com.openggf.mods.ModMessages;
import java.text.BreakIterator;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.ToIntFunction;
import typinghog.core.KeyboardChoice;
import typinghog.core.KeyboardText;
import typinghog.hub.model.Drill;
import typinghog.save.LaunchIntent;

/**
 * Shared translation and line-wrapping helpers for Typing of the Hedgehog's hub and gameplay HUD.
 * Keeps {@code typinghog.core} and {@code typinghog.hub.model} engine-free while formatting
 * keyboard layouts, scripts, difficulties, modes and BreakIterator-wrapped blocks through
 * {@link ModMessages}.
 */
public final class ModText {
    private ModText() { }

    /** The active keyboard setting's translated label ({@code AUTO: FRENCH AZERTY} or manual name). */
    public static String keyboardLabel(ModMessages messages, KeyboardChoice.Active active) {
        String layoutName = layoutName(messages, active.layout().nameId(), active.layout().name());
        return active.automatic() ? messages.text("keyboard.auto", Map.of("layout", layoutName)) : layoutName;
    }

    /** A layout's translated display name. */
    public static String layoutName(ModMessages messages, String nameId, String fallback) {
        String key = KeyboardText.layoutKey(nameId);
        return key != null ? messages.text(key) : fallback;
    }

    /** The one-line notice when the player's keyboard types a non-Latin script. */
    public static String foreignScript(ModMessages messages, Character.UnicodeScript script) {
        String key = KeyboardText.scriptKey(script);
        String name = key != null ? messages.text(key) : KeyboardText.scriptName(script);
        return messages.text("keyboard.foreign_script", Map.of("script", name));
    }

    public static String difficulty(ModMessages messages, LaunchIntent.Difficulty difficulty) {
        return messages.text("difficulty." + difficulty.name().toLowerCase(Locale.ROOT));
    }

    public static String voice(ModMessages messages, LaunchIntent.Voice voice) {
        return messages.text("voice." + voice.name().toLowerCase(Locale.ROOT));
    }

    public static String mode(ModMessages messages, LaunchIntent.Mode mode) {
        return messages.text("mode." + mode.name().toLowerCase(Locale.ROOT));
    }

    public static String drillName(ModMessages messages, Drill drill) {
        return messages.text("school.drill." + drill.name().toLowerCase(Locale.ROOT));
    }

    public static boolean isRtl(String languageTag) {
        if (languageTag == null || languageTag.isBlank()) return false;
        String lang = Locale.forLanguageTag(languageTag).getLanguage();
        return lang.equals("ar") || lang.equals("ur") || lang.equals("he") || lang.equals("fa");
    }

    /**
     * Wraps {@code text} to lines no wider than {@code maxWidth} pixels using {@link BreakIterator}
     * for the active locale (so CJK and Thai break properly without spaces) and {@code measure}
     * for pixel width. A single token wider than {@code maxWidth} splits on grapheme boundaries.
     */
    public static List<String> wrap(String text, int maxWidth, ToIntFunction<String> measure, String languageTag) {
        List<String> lines = new ArrayList<>();
        if (text == null || text.isEmpty()) {
            lines.add("");
            return lines;
        }
        Locale locale = Locale.forLanguageTag(languageTag == null || languageTag.isBlank() ? "en" : languageTag);
        int limit = Math.max(8, maxWidth);
        for (String paragraph : text.split("\n", -1)) {
            if (paragraph.isEmpty()) {
                lines.add("");
                continue;
            }
            if (measure.applyAsInt(paragraph) <= limit) {
                lines.add(paragraph);
                continue;
            }
            BreakIterator breaks = BreakIterator.getLineInstance(locale);
            breaks.setText(paragraph);
            StringBuilder current = new StringBuilder();
            int start = breaks.first();
            for (int end = breaks.next(); end != BreakIterator.DONE; start = end, end = breaks.next()) {
                String token = paragraph.substring(start, end);
                String candidate = (current.toString() + token).stripTrailing();
                if (!current.isEmpty() && measure.applyAsInt(candidate) > limit) {
                    lines.add(current.toString().stripTrailing());
                    current.setLength(0);
                    String trimmed = token.stripLeading();
                    appendToken(lines, current, trimmed, limit, measure, locale);
                } else {
                    appendToken(lines, current, token, limit, measure, locale);
                }
            }
            String tail = current.toString().stripTrailing();
            if (!tail.isEmpty() || lines.isEmpty()) lines.add(tail);
        }
        return lines;
    }

    private static void appendToken(List<String> lines, StringBuilder current, String token, int limit,
                                    ToIntFunction<String> measure, Locale locale) {
        if (token.isEmpty()) return;
        String candidate = (current.toString() + token).stripTrailing();
        if (measure.applyAsInt(candidate) <= limit) {
            current.append(token);
            return;
        }
        if (!current.isEmpty()) {
            lines.add(current.toString().stripTrailing());
            current.setLength(0);
            token = token.stripLeading();
            if (measure.applyAsInt(token.stripTrailing()) <= limit) {
                current.append(token);
                return;
            }
        }
        // Over-wide single token (e.g. a file path or long unbroken word): split on grapheme boundaries.
        BreakIterator chars = BreakIterator.getCharacterInstance(locale);
        chars.setText(token);
        int cStart = chars.first();
        for (int cEnd = chars.next(); cEnd != BreakIterator.DONE; cStart = cEnd, cEnd = chars.next()) {
            String cluster = token.substring(cStart, cEnd);
            if (!current.isEmpty() && measure.applyAsInt((current.toString() + cluster).stripTrailing()) > limit) {
                lines.add(current.toString().stripTrailing());
                current.setLength(0);
            }
            current.append(cluster);
        }
    }

    /**
     * Fits a single-line label within {@code maxWidth}, trimming on grapheme boundaries with an
     * ellipsis only when it overflows. Never trims below 3 graphemes unless the box itself cannot fit.
     */
    public static String fitSingleLine(String text, int maxWidth, ToIntFunction<String> measure, String ellipsis,
                                       String languageTag) {
        if (text == null || measure.applyAsInt(text) <= maxWidth) return text == null ? "" : text;
        int ellW = measure.applyAsInt(ellipsis);
        if (ellW >= maxWidth) return text;
        Locale locale = Locale.forLanguageTag(languageTag == null || languageTag.isBlank() ? "en" : languageTag);
        BreakIterator chars = BreakIterator.getCharacterInstance(locale);
        chars.setText(text);
        int best = 0;
        int end = chars.next();
        while (end != BreakIterator.DONE) {
            String prefix = text.substring(0, end).stripTrailing();
            if (measure.applyAsInt(prefix + ellipsis) <= maxWidth) {
                best = end;
            } else {
                break;
            }
            end = chars.next();
        }
        return best == 0 ? text : text.substring(0, best).stripTrailing() + ellipsis;
    }
}
