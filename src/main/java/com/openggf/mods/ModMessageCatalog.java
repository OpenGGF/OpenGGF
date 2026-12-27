package com.openggf.mods;

import com.openggf.i18n.LocaleView;
import com.openggf.i18n.ScopedCatalog;
import com.openggf.i18n.UiMessages;
import com.openggf.io.ModAssetRoot;
import com.openggf.io.ModInputLimits;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

/**
 * Engine-only owner of one mod's {@code i18n/} catalog, loaded from the mod's own bounded asset
 * snapshot during validation. It is the {@link ModMessages} handed to that mod, and the host reads
 * reserved IDs through {@link #textOr} for the mod's name, description and mutator text.
 * Not part of the creator API.
 */
public final class ModMessageCatalog implements ModMessages {
    public static final String ROOT = "i18n/";
    public static final String MOD_NAME = "mod.name";
    public static final String MOD_DESCRIPTION = "mod.description";
    public static final String MOD_TITLE_ENTRY = "mod.title_entry";
    /** Most ARB documents one mod catalog may ship (sources plus locales). */
    public static final int MAX_DOCUMENTS = 64;
    /** Most bytes all of one mod's ARB documents may hold together. */
    public static final long MAX_TOTAL_BYTES = 8L << 20;
    private static final String CATALOG_PATH = "i18n";

    private record Cached(long hostRevision, Locale hostLocale, LocaleView view) { }

    private final String owner;
    private final ScopedCatalog catalog;
    private final List<ModFinding> findings;
    private volatile Cached cached;

    private ModMessageCatalog(String owner, ScopedCatalog catalog, List<ModFinding> findings) {
        this.owner = Objects.requireNonNull(owner, "owner");
        this.catalog = Objects.requireNonNull(catalog, "catalog");
        this.findings = List.copyOf(findings);
    }

    /** A mod without a catalog: every lookup returns its ID, and the host keeps the manifest text. */
    public static ModMessageCatalog none(String owner) {
        return new ModMessageCatalog(owner, ScopedCatalog.empty(), List.of());
    }

    /**
     * Reads {@code i18n/source/*.arb} and {@code i18n/locales/*.arb} from {@code entries} of the
     * owner's immutable snapshot. Problems become WARNING findings and the affected documents
     * fall back to English; only an unreadable snapshot throws.
     */
    public static ModMessageCatalog load(String owner, ModAssetRoot assets, List<String> entries,
                                         ModInputLimits limits) throws IOException {
        Objects.requireNonNull(assets, "assets");
        Objects.requireNonNull(limits, "limits");
        List<ModFinding> findings = new ArrayList<>();
        Map<String, String> documents = new TreeMap<>();
        long total = 0;
        for (String entry : entries) {
            if (!entry.startsWith(ROOT) || entry.endsWith("/")) continue;
            if (entry.equals(com.openggf.i18n.ScopedCatalog.HOST_MARKER_ENTRY)) {
                // On a shared classpath this file would claim the mod's i18n/ as the host catalog.
                findings.add(new ModFinding(ModFindingSeverity.ERROR, "MOD_CATALOG_HOST_MARKER",
                        "Mods must not ship OpenGGF's host catalog marker", entry));
                continue;
            }
            String relative = entry.substring(ROOT.length());
            if (!isDocument(entry)) {
                findings.add(warning("MOD_CATALOG_ENTRY_IGNORED",
                        "Only i18n/source/*.arb and i18n/locales/<tag>.arb are read", entry));
                continue;
            }
            if (documents.size() >= MAX_DOCUMENTS) {
                findings.add(warning("MOD_CATALOG_INVALID", "More than " + MAX_DOCUMENTS
                        + " catalog documents; the mod's text stays in its manifest English", CATALOG_PATH));
                return new ModMessageCatalog(owner, ScopedCatalog.empty(), findings);
            }
            byte[] bytes;
            try {
                bytes = assets.readBounded(entry, limits.maxMetadataBytes());
            } catch (IOException tooLarge) {
                findings.add(warning("MOD_CATALOG_LOCALE_INVALID", message(tooLarge), entry));
                if (relative.startsWith("source/")) return failed(owner, findings);
                continue;
            }
            total += bytes.length;
            if (total > MAX_TOTAL_BYTES) {
                findings.add(warning("MOD_CATALOG_INVALID", "Catalog documents exceed "
                        + (MAX_TOTAL_BYTES >> 20) + " MiB together", CATALOG_PATH));
                return failed(owner, findings);
            }
            try {
                documents.put(relative, StandardCharsets.UTF_8.newDecoder()
                        .onMalformedInput(CodingErrorAction.REPORT)
                        .onUnmappableCharacter(CodingErrorAction.REPORT)
                        .decode(ByteBuffer.wrap(bytes)).toString());
            } catch (CharacterCodingException malformed) {
                findings.add(warning("MOD_CATALOG_LOCALE_INVALID", "Catalog is not UTF-8", entry));
                if (relative.startsWith("source/")) return failed(owner, findings);
            }
        }
        return fromDocuments(owner, documents, findings, limits);
    }

    /**
     * Builds a catalog from ARB text keyed by path below {@code i18n/} ({@code source/x.arb},
     * {@code locales/de.arb}), as {@link #load} does after reading the snapshot.
     */
    public static ModMessageCatalog fromDocuments(String owner, Map<String, String> documents, ModInputLimits limits) {
        return fromDocuments(owner, new TreeMap<>(documents), new ArrayList<>(), limits);
    }

    private static ModMessageCatalog fromDocuments(String owner, Map<String, String> documents,
                                                   List<ModFinding> findings, ModInputLimits limits) {
        if (documents.isEmpty()) return new ModMessageCatalog(owner, ScopedCatalog.empty(), findings);
        ScopedCatalog.Loaded loaded = ScopedCatalog.load(documents);
        ScopedCatalog catalog = loaded.catalog();
        boolean sourceFailed = catalog.isEmpty() && !loaded.problems().isEmpty();
        for (String problem : loaded.problems()) {
            findings.add(warning(sourceFailed ? "MOD_CATALOG_INVALID" : "MOD_CATALOG_LOCALE_INVALID",
                    sourceFailed ? problem + "; the mod's text stays in English" : problem
                            + "; that language falls back to English", CATALOG_PATH));
        }
        if (catalog.ids().size() > limits.maxCollectionEntries()) {
            findings.add(warning("MOD_CATALOG_INVALID", "More than " + limits.maxCollectionEntries()
                    + " messages; the mod's text stays in English", CATALOG_PATH));
            return new ModMessageCatalog(owner, ScopedCatalog.empty(), findings);
        }
        for (String id : catalog.ids()) {
            boolean hostRead = id.startsWith("mod.") || id.startsWith("mutator.");
            if (id.startsWith("mod.") && !id.equals(MOD_NAME) && !id.equals(MOD_DESCRIPTION)
                    && !id.equals(MOD_TITLE_ENTRY)) {
                findings.add(warning("MOD_CATALOG_RESERVED_ID", "Unknown reserved ID " + id
                        + "; OpenGGF reads only mod.name, mod.description and mod.title_entry", CATALOG_PATH));
            } else if (hostRead && !catalog.argumentNames(id).isEmpty()) {
                findings.add(warning("MOD_CATALOG_RESERVED_ID", id + " is read by OpenGGF and must take no "
                        + "arguments; the manifest or registration English is shown instead", CATALOG_PATH));
            }
        }
        return new ModMessageCatalog(owner, catalog, findings);
    }

    /** Whether {@code entry} sits where {@link #load} reads English or translated text. */
    public static boolean isDocument(String entry) {
        int prefixLength;
        if (entry.startsWith("i18n/source/")) {
            prefixLength = "i18n/source/".length();
        } else if (entry.startsWith("i18n/locales/")) {
            prefixLength = "i18n/locales/".length();
        } else {
            return false;
        }
        return entry.endsWith(".arb")
                && entry.length() > prefixLength + ".arb".length()
                && entry.indexOf('/', prefixLength) < 0;
    }

    private static ModMessageCatalog failed(String owner, List<ModFinding> findings) {
        return new ModMessageCatalog(owner, ScopedCatalog.empty(), findings);
    }

    /** The verified owner this catalog was loaded for. */
    public String ownerModId() {
        return owner;
    }

    /** Problems found while loading, reported as mod findings. */
    public List<ModFinding> findings() {
        return findings;
    }

    /** True when the mod shipped a usable English source catalog. */
    public boolean present() {
        return !catalog.isEmpty();
    }

    /** Locale tags with a loaded translation, English excluded. */
    public List<String> locales() {
        return catalog.locales();
    }

    /** Host-displayed text: the argument-free message {@code id}, or {@code fallback} when it is missing or unusable. */
    public String textOr(String id, String fallback) {
        if (!catalog.ids().contains(id) || !catalog.argumentNames(id).isEmpty()) return fallback;
        // Loading validated every pattern, so an argument-free message always formats.
        return view().text(id);
    }

    @Override
    public String text(String id) {
        return text(id, Map.of());
    }

    @Override
    public String text(String id, Map<String, ?> arguments) {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(arguments, "arguments");
        LocaleView view = view();
        return view.has(id) ? view.text(id, arguments) : id;
    }

    @Override
    public String languageTag() {
        return UiMessages.locale().toLanguageTag();
    }

    private LocaleView view() {
        long revision = UiMessages.revision();
        Locale host = UiMessages.locale();
        Cached current = cached;
        if (current == null || current.hostRevision() != revision || !current.hostLocale().equals(host)) {
            current = new Cached(revision, host, catalog.view(host, revision));
            cached = current;
        }
        return current.view();
    }

    /** The reserved ID for a mutator's text, with {@code /} in local names read as {@code .}. */
    public static String mutatorId(String localId, String... parts) {
        StringBuilder id = new StringBuilder("mutator.").append(localId.replace('/', '.'));
        for (String part : parts) id.append('.').append(part.replace('/', '.'));
        return id.toString();
    }

    private static ModFinding warning(String code, String message, String path) {
        return new ModFinding(ModFindingSeverity.WARNING, code, message, path);
    }

    private static String message(Throwable error) {
        String message = error.getMessage();
        return message == null || message.isBlank() ? error.getClass().getSimpleName() : message;
    }

    @Override
    public String toString() {
        return "ModMessageCatalog[" + owner + ", " + catalog.ids().size() + " messages, " + locales() + "]";
    }
}
