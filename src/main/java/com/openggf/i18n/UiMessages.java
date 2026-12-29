package com.openggf.i18n;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import com.openggf.graphics.text.HostTextContext;

/** Host-only presentation language. Does not change the JVM's default locale. */
public final class UiMessages {
    private static final Locale SYSTEM_LANGUAGE = Locale.getDefault(Locale.Category.DISPLAY);
    private static final class Holder {
        static final CatalogRepository CATALOGS = CatalogRepository.bundled();
    }
    private static volatile LocaleView active;
    private UiMessages() { }

    public static LocaleView current() {
        LocaleView view = active;
        if (view == null) {
            synchronized (UiMessages.class) {
                if (active == null) active = Holder.CATALOGS.view("en", 0);
                view = active;
            }
        }
        return view;
    }

    public static String text(String id) {
        return current().text(id);
    }

    public static String text(String id, Map<String, ?> arguments) {
        return current().text(id, arguments);
    }

    public static long revision() { return current().revision(); }
    public static Locale locale() { return current().locale(); }

    public static void selectLanguage(String preference) {
        selectLanguage(preference, () -> {});
    }

    @FunctionalInterface
    public interface PreferenceSave<E extends Exception> {
        void save() throws E;
    }

    /** Resolve the entire lazy fallback chain before saving, then publish that exact view on success. */
    public static synchronized <E extends Exception> void selectLanguage(String preference, PreferenceSave<E> save) throws E {
        String requested = preference == null || preference.equals("auto") ? SYSTEM_LANGUAGE.toLanguageTag() : preference;
        LocaleView before = current();
        LocaleView next = before.locale().toLanguageTag().equalsIgnoreCase(requested)
                ? before : Holder.CATALOGS.view(requested, before.revision() + 1);
        save.save();
        HostTextContext.activate(next.locale());
        if (!next.locale().equals(before.locale())) active = next;
    }

    public static List<UiLanguage> languages() {
        return Holder.CATALOGS.languages();
    }

    /** A preview view which does not change the application language. */
    public static LocaleView forLanguage(String preference) {
        return Holder.CATALOGS.view(preference, 0);
    }
}
