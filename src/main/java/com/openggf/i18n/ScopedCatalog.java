package com.openggf.i18n;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Engine-only catalog for content the host does not ship, such as one mod's {@code i18n/} tree.
 * It uses the host's ARB schema, ICU parser, argument contracts and {@code @@parents} fallback,
 * but a broken locale document is reported and left out instead of failing the whole catalog,
 * and a broken English source yields an empty catalog. Never throws for catalog content.
 */
public final class ScopedCatalog {
    /** Resource that marks OpenGGF's own catalog root on a classpath; a mod must never ship it. */
    public static final String HOST_MARKER_ENTRY = "i18n/" + CatalogRepository.HOST_MARKER;
    /** A loaded catalog and the problems found while loading it (empty when everything loaded). */
    public record Loaded(ScopedCatalog catalog, List<String> problems) {
        public Loaded {
            problems = List.copyOf(problems);
        }
    }

    private static final ScopedCatalog EMPTY = new ScopedCatalog(null);
    private final CatalogRepository repository;

    private ScopedCatalog(CatalogRepository repository) {
        this.repository = repository;
    }

    public static ScopedCatalog empty() {
        return EMPTY;
    }

    /**
     * Loads ARB documents keyed by their path below the catalog root ({@code source/<name>.arb},
     * {@code locales/<tag>.arb}). An absent source tree loads as an empty catalog with no problem.
     */
    public static Loaded load(Map<String, String> documents) {
        List<String> problems = new ArrayList<>();
        if (documents.keySet().stream().noneMatch(path -> path.startsWith("source/"))) {
            if (!documents.isEmpty()) problems.add("Locale catalogs need English messages in i18n/source/");
            return new Loaded(EMPTY, problems);
        }
        try {
            return new Loaded(new ScopedCatalog(CatalogRepository.fromDocuments(documents, problems::add)), problems);
        } catch (IllegalArgumentException | IllegalStateException invalid) {
            problems.add(invalid.getMessage() == null ? invalid.getClass().getSimpleName() : invalid.getMessage());
            return new Loaded(EMPTY, problems);
        }
    }

    public boolean isEmpty() {
        return repository == null;
    }

    /** English source message IDs. */
    public Set<String> ids() {
        return repository == null ? Set.of() : repository.ids();
    }

    /** Named arguments {@code id} takes, or an empty set for an unknown ID. */
    public Set<String> argumentNames(String id) {
        return repository == null || !repository.ids().contains(id) ? Set.of() : repository.contract(id).keySet();
    }

    /** Locale tags with a loaded translation document, English excluded. */
    public List<String> locales() {
        if (repository == null) return List.of();
        return repository.languages().stream().map(UiLanguage::tag).filter(tag -> !tag.equals("en")).toList();
    }

    /** The view negotiated for {@code requested}: the same tag, a same-language-and-script relative, or English. */
    public LocaleView view(Locale requested, long revision) {
        if (repository == null) return new LocaleView(Locale.ENGLISH, revision, Map.of());
        return repository.view(requested.toLanguageTag(), revision);
    }
}
