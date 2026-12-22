package com.openggf.i18n;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Offline authoring validation using exactly the production JSON and ICU boundaries. */
public final class CatalogTool {
    private CatalogTool() { }

    /** Checks each catalog root given, or the bundled host catalog when there is none. */
    public static void main(String[] args) throws Exception {
        if (args.length == 0) report(CatalogRepository.bundled());
        List<String> problems = new ArrayList<>();
        for (String root : args) {
            if (args.length > 1) System.out.println("== " + root);
            report(CatalogRepository.directory(Path.of(root)));
            problems.addAll(PluralNumbers.hidden(Path.of(root)));
        }
        if (!problems.isEmpty()) throw new IllegalArgumentException(String.join("\n", problems));
    }

    private static void report(CatalogRepository catalogs) {
        System.out.println("Validated " + catalogs.ids().size() + " source messages and "
                + catalogs.languages().size() + " locale catalogs using the runtime ICU parser.");
        for (UiLanguage language : catalogs.languages())
            System.out.println(language.tag() + ": " + language.translated() + "/" + language.total()
                    + " current entries, " + language.stale() + " stale; " + language.quality());
    }
}
