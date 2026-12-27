package com.openggf.i18n;

import com.fasterxml.jackson.databind.node.MissingNode;
import com.ibm.icu.util.ULocale;
import com.openggf.graphics.text.HostTextContext;

import java.lang.reflect.Field;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/** Test-only locale overlay for visual inspection in German without editing committed locale ARBs. */
public final class UiLocalePreviewOverlay {
    private UiLocalePreviewOverlay() { }

    @SuppressWarnings("unchecked")
    public static void install(String languageTag, Map<String, String> overrides) throws Exception {
        UiMessages.selectLanguage(languageTag);
        LocaleView base = UiMessages.current();
        Field msgField = LocaleView.class.getDeclaredField("messages");
        msgField.setAccessible(true);
        Map<String, CatalogPattern> merged = new LinkedHashMap<>((Map<String, CatalogPattern>) msgField.get(base));
        ULocale uLocale = ULocale.forLocale(base.locale());
        for (var entry : overrides.entrySet()) {
            merged.put(entry.getKey(), new CatalogPattern(entry.getValue(), MissingNode.getInstance(), uLocale, null));
        }
        LocaleView next = new LocaleView(base.locale(), base.revision() + 1, merged);
        Field active = UiMessages.class.getDeclaredField("active");
        active.setAccessible(true);
        active.set(null, next);
        HostTextContext.activate(Locale.forLanguageTag(languageTag));
    }
}
