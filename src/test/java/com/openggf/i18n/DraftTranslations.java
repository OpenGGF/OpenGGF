package com.openggf.i18n;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.ibm.icu.util.ULocale;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

/**
 * Shows a language as it will look once draft wording is in its catalog, so a layout can be judged
 * in a long or right-to-left language before translators publish. Drafts are flat id-to-text JSON.
 */
public final class DraftTranslations {
    private DraftTranslations() { }

    /** Selects {@code language}, laying {@code drafts} over it when that file exists. Restore with {@link UiLocaleState}. */
    public static void select(String language, Path drafts) throws IOException {
        UiMessages.selectLanguage(language);
        if (drafts == null || !Files.isRegularFile(drafts)) return;
        LocaleView published = UiMessages.current();
        try {
            var field = LocaleView.class.getDeclaredField("messages");
            field.setAccessible(true);
            @SuppressWarnings("unchecked")
            var messages = new HashMap<>((Map<String, CatalogPattern>) field.get(published));
            var wording = new ObjectMapper().readTree(Files.readString(drafts));
            for (var entry : wording.properties()) messages.put(entry.getKey(), new CatalogPattern(entry.getValue().asText(),
                    com.fasterxml.jackson.databind.node.MissingNode.getInstance(), ULocale.forLocale(published.locale()), messages.get(entry.getKey()).arguments()));
            new UiLocaleState(new LocaleView(published.locale(), published.revision() + 1, messages),
                    com.openggf.graphics.text.HostTextContext.current()).restore();
        } catch (ReflectiveOperationException e) { throw new AssertionError(e); }
    }
}
