package com.openggf.mods.catalogue;

import com.fasterxml.jackson.core.JsonFactory;
import com.fasterxml.jackson.core.StreamReadConstraints;
import com.fasterxml.jackson.core.StreamReadFeature;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.MapperFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.cfg.CoercionAction;
import com.fasterxml.jackson.databind.cfg.CoercionInputShape;
import com.fasterxml.jackson.databind.type.LogicalType;
import com.openggf.catalog.StockGameCatalog;
import com.openggf.game.ModKeySyntax;
import com.openggf.io.ModInputLimits;
import com.openggf.level.objects.HostObjectKeyRegistry;
import com.openggf.mods.SemanticVersion;
import com.openggf.mods.VersionRange;
import com.openggf.mods.marketplace.ModShelf;
import com.openggf.serialization.EngineMappers;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Base64;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Pattern;

/**
 * The distribution index. A listing carries no local path, download URL, enablement or code trust.
 * The installed-mod catalogue is still built exclusively from the packages on the player's machine.
 */
public record ModCatalogue(int formatVersion, long revision, String expires,
                           List<Release> releases, List<String> revokedSha256, List<Listing> listings,
                           List<Official> official) {
    public static final int FORMAT = 1;
    public static final int GALLERY_FORMAT = 2;
    /** OpenGGF's own code mods. Each package also carries a signature from the separate code key. */
    public static final int OFFICIAL_FORMAT = 3;
    public static final int MAX_BYTES = 2 * 1024 * 1024;
    public static final int MAX_RELEASES = 512;
    static final int MAX_WITHDRAWALS = 4096;
    /** The largest file Import takes: every official mod in one ZIP. */
    public static final long MAX_DOWNLOAD_BYTES = 256L * 1024 * 1024;
    public static final long MAX_PACKAGE_BYTES = 32L * 1024 * 1024;
    private static final Pattern HASH = Pattern.compile("[0-9a-f]{64}");
    private static final ObjectMapper JSON = mapper();

    public ModCatalogue(int formatVersion, long revision, String expires, List<Release> releases,
                        List<String> revokedSha256) {
        this(formatVersion, revision, expires, releases, revokedSha256, List.of(), List.of());
    }

    public ModCatalogue(int formatVersion, long revision, String expires, List<Release> releases,
                        List<String> revokedSha256, List<Listing> listings) {
        this(formatVersion, revision, expires, releases, revokedSha256, listings, List.of());
    }

    public ModCatalogue {
        if (formatVersion < FORMAT || formatVersion > OFFICIAL_FORMAT)
            throw new IllegalArgumentException("Unsupported catalogue format");
        if (revision < 1 || revision > 9_007_199_254_740_991L)
            throw new IllegalArgumentException("Catalogue revision must be a positive JSON safe integer");
        if (!Instant.parse(expires).toString().equals(expires) || !Character.isDigit(expires.charAt(0)))
            throw new IllegalArgumentException("Catalogue expiry must use canonical UTC");
        releases = List.copyOf(releases);
        revokedSha256 = List.copyOf(revokedSha256);
        listings = List.copyOf(listings);
        official = List.copyOf(official);
        boolean code = formatVersion == OFFICIAL_FORMAT;
        // Extra text and screenshots are optional for official mods. Their cover is not.
        if (code ? listings.size() > releases.size() : listings.size() != (formatVersion == FORMAT ? 0 : releases.size()))
            throw new IllegalArgumentException("Expected one listing per gallery release");
        if (official.size() != (code ? releases.size() : 0))
            throw new IllegalArgumentException("Expected one code signature per official release");
        if (releases.size() > MAX_RELEASES || revokedSha256.size() > MAX_WITHDRAWALS)
            throw new IllegalArgumentException("Too many catalogue entries");

        var ids = new HashSet<String>();
        var hashes = new HashSet<String>();
        for (String hash : revokedSha256) {
            requireHash(hash);
            if (!hashes.add(hash)) throw new IllegalArgumentException("Duplicate revocation");
        }
        long bytes = 0;
        for (Release release : releases) {
            if (!ids.add(release.id())) throw new IllegalArgumentException("Duplicate catalogue id " + release.id());
            if (!hashes.add(release.sha256())) throw new IllegalArgumentException("Revoked or duplicate package " + release.id());
            bytes += release.size();
            if (!code && (!release.kind().data || release.baseGame().equals("any")))
                throw new IllegalArgumentException("Only official mods may contain code " + release.id());
        }
        if (bytes > ModInputLimits.production().maxRepositoryValidationBytes())
            throw new IllegalArgumentException("Catalogue exceeds the repository byte budget");
        for (int i = 0; i < official.size(); i++) {
            if (!official.get(i).id().equals(releases.get(i).id()))
                throw new IllegalArgumentException("Official details must follow the release order");
        }
        for (Listing listing : listings) {
            if (!ids.remove(listing.id())) throw new IllegalArgumentException("Unknown or duplicate gallery listing");
        }
    }

    /** The listed version of a mod, or null. */
    public Release release(String id) {
        return releases.stream().filter(item -> item.id().equals(id)).findFirst().orElse(null);
    }

    /** Details for one release, or null in a list of data packs. */
    public Official official(Release release) {
        int index = releases.indexOf(release);
        return index < 0 || official.isEmpty() ? null : official.get(index);
    }

    /**
     * What the code key vouches for, together with the release's exact bytes.
     *
     * @param minimumEngine the lowest OpenGGF build, such as 0.8.20270110
     * @param unavailable   why the mod does not run on a platform, for each platform it does not support
     * @param requires      the lowest version of each mod it needs, by ID. The package's own manifest must agree.
     * @param whatsNew      plain text about this version, or empty
     * @param signature     Ed25519 over {@link #statement}, in Base64
     */
    public record Official(String id, String minimumEngine, Map<String, String> unavailable,
                           Map<String, String> requires, String whatsNew, Screenshot cover, String signature) {
        public static final Set<String> PLATFORMS = Set.of("android", "java", "linux", "macos", "windows");
        public static final int MAX_WHATS_NEW = 280, MAX_REQUIRED = 16;

        public Official {
            ModKeySyntax.requireManifestId(id);
            SemanticVersion.parse(minimumEngine);
            unavailable = Collections.unmodifiableMap(new TreeMap<>(unavailable));
            if (!PLATFORMS.containsAll(unavailable.keySet()) || unavailable.size() == PLATFORMS.size())
                throw new IllegalArgumentException("Unknown or missing platforms for " + id);
            for (String reason : unavailable.values()) {
                display(reason, 256);
                if (reason.chars().anyMatch(Character::isISOControl))
                    throw new IllegalArgumentException("Expected a one-line platform reason");
            }
            requires = Collections.unmodifiableMap(new TreeMap<>(requires));
            if (requires.size() > MAX_REQUIRED || requires.containsKey(id))
                throw new IllegalArgumentException("Invalid required mods for " + id);
            requires.forEach((mod, version) -> {
                ModKeySyntax.requireManifestId(mod);
                SemanticVersion.parse(version);
            });
            if (!whatsNew.equals(whatsNew.strip()) || whatsNew.codePointCount(0, whatsNew.length()) > MAX_WHATS_NEW
                    || whatsNew.codePoints().anyMatch(c -> Character.isISOControl(c) || switch (Character.getType(c)) {
                        case Character.LINE_SEPARATOR, Character.PARAGRAPH_SEPARATOR, Character.SURROGATE -> true;
                        default -> false;
                    }))
                throw new IllegalArgumentException("What is new in " + id + " must be one plain line of up to "
                        + MAX_WHATS_NEW + " characters");
            if (cover.width() != ModShelf.COVER_WIDTH || cover.height() != ModShelf.COVER_HEIGHT
                    || cover.size() > ModShelf.MAX_COVER_BYTES)
                throw new IllegalArgumentException("Invalid cover for " + id);
            if (signatureBytes(signature).length != 64) throw new IllegalArgumentException("Invalid code signature");
        }

        private static byte[] signatureBytes(String signature) { return Base64.getDecoder().decode(signature); }

        byte[] signatureBytes() { return signatureBytes(signature); }

        /** Every field is on its own line, and none of them can contain a line break. */
        public static byte[] statement(Release release, String minimumEngine, Map<String, String> unavailable,
                                       Map<String, String> requires, String whatsNew) {
            var text = new StringBuilder("OpenGGF code package 1\n").append(release.id()).append('\n')
                    .append(release.version()).append('\n').append(release.sha256()).append('\n')
                    .append(release.size()).append('\n').append(minimumEngine).append('\n');
            new TreeMap<>(unavailable).forEach((platform, reason) ->
                    text.append(platform).append('=').append(reason).append('\n'));
            new TreeMap<>(requires).forEach((mod, version) ->
                    text.append("requires ").append(mod).append('=').append(version).append('\n'));
            text.append("new ").append(whatsNew).append('\n');
            return text.toString().getBytes(StandardCharsets.UTF_8);
        }
    }

    /** Editorial fields are separate from the exact package metadata which the client rechecks. */
    public record Listing(String id, boolean featured, String added, String notes, String licence,
                          List<Screenshot> screenshots) {
        public Listing {
            ModKeySyntax.requireManifestId(id);
            if (added.length() != 10 || !LocalDate.parse(added).toString().equals(added))
                throw new IllegalArgumentException("Expected an ISO publication date");
            display(notes, 1024);
            display(licence, 128);
            screenshots = List.copyOf(screenshots);
            if (screenshots.size() > 3 || screenshots.stream().map(Screenshot::sha256).distinct().count() != screenshots.size())
                throw new IllegalArgumentException("Expected up to three distinct screenshots");
        }
    }

    public record Screenshot(String sha256, int size, int width, int height) {
        public static final int MAX_SIZE = 512 * 1024;
        public Screenshot {
            requireHash(sha256);
            if (size < 1 || size > MAX_SIZE) throw new IllegalArgumentException("Invalid screenshot size");
            checkDimensions(width, height);
        }

        public static void checkDimensions(int width, int height) {
            if (width < 1 || height < 1 || width > 640 || height > 480)
                throw new IllegalArgumentException("Expected a screenshot no larger than 640 x 480");
        }

        public String fileName() { return sha256 + ".png"; }
    }

    public enum Kind {
        MUSIC(true), RESKIN(true), CAMPAIGN(true), GAME(false), CHALLENGE(false), CHARACTER(false);

        private final boolean data;

        Kind(boolean data) { this.data = data; }
    }

    public record Release(String id, String version, String name, List<String> authors, String description,
                          String baseGame, String engineApiRange, Kind kind, long size, String sha256) {
        public Release {
            ModKeySyntax.requireManifestId(id);
            if (HostObjectKeyRegistry.RESERVED_OWNER.equals(id))
                throw new IllegalArgumentException("Reserved catalogue id");
            SemanticVersion.parse(version);
            display(name, 192);
            authors = List.copyOf(authors);
            if (authors.isEmpty() || authors.size() > 32) throw new IllegalArgumentException("Invalid author count");
            authors.forEach(author -> display(author, 192));
            display(description, 4096);
            if (!StockGameCatalog.isStockCode(baseGame) && !baseGame.equals("any")) throw new IllegalArgumentException("Invalid base game");
            if (!VersionRange.parse(engineApiRange).toString().equals(engineApiRange))
                throw new IllegalArgumentException("Expected canonical engine API range");
            Objects.requireNonNull(kind, "kind");
            if (size <= 0 || size > MAX_PACKAGE_BYTES) throw new IllegalArgumentException("Invalid package size");
            requireHash(sha256);
        }

        public String fileName() { return sha256 + ".jar"; }
    }

    static void requireHash(String value) {
        if (!HASH.matcher(value).matches()) throw new IllegalArgumentException("Invalid catalogue SHA-256");
    }

    private static void display(String value, int limit) {
        if (value.isBlank() || value.length() > limit || value.codePoints().anyMatch(c ->
                Character.getType(c) == Character.SURROGATE
                        || (Character.isISOControl(c) && c != '\n' && c != '\r' && c != '\t')))
            throw new IllegalArgumentException("Invalid catalogue display text");
    }

    // Keep v1's wire shape and strict missing-field checks for both formats.
    private record Legacy(int formatVersion, long revision, String expires,
                          List<Release> releases, List<String> revokedSha256) { }

    private record Gallery(int formatVersion, long revision, String expires, List<Release> releases,
                           List<String> revokedSha256, List<Listing> listings) { }

    public byte[] encode() throws IOException {
        byte[] bytes = JSON.writeValueAsBytes(switch (formatVersion) {
            case FORMAT -> new Legacy(formatVersion, revision, expires, releases, revokedSha256);
            case GALLERY_FORMAT -> new Gallery(formatVersion, revision, expires, releases, revokedSha256, listings);
            default -> this;
        });
        if (bytes.length > MAX_BYTES) throw new IOException("Catalogue exceeds the metadata byte limit");
        return bytes;
    }

    /** What a list can never take back, whatever else is in it. */
    record Floor(long revision, Set<String> revokedSha256) { }

    Floor floor() { return new Floor(revision, Set.copyOf(revokedSha256)); }

    /** Only the floor, from a signed list whose other fields belong to another version of OpenGGF. */
    static Floor floor(byte[] bytes) throws IOException {
        try {
            var tree = JSON.readTree(StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString());
            var revoked = JSON.treeToValue(tree.required("revokedSha256"), String[].class);
            for (String hash : revoked) requireHash(hash);
            return new Floor(JSON.treeToValue(tree.required("revision"), long.class), Set.of(revoked));
        } catch (IllegalArgumentException | NullPointerException invalid) {
            throw new IOException("Invalid catalogue", invalid);
        }
    }

    // Only the signature verifier accepts external bytes. Decode strictly as UTF-8, without encoding sniffing.
    static ModCatalogue decode(byte[] bytes) throws IOException {
        if (bytes.length > MAX_BYTES) throw new IOException("Catalogue exceeds the metadata byte limit");
        String json = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
        var tree = JSON.readTree(json);
        if (tree == null || !tree.isObject()) throw new IOException("Missing catalogue");
        if (tree.has("official")) {
            ModCatalogue mods = JSON.treeToValue(tree, ModCatalogue.class);
            if (mods.formatVersion != OFFICIAL_FORMAT) throw new IOException("Unexpected official fields");
            return mods;
        }
        try {
            if (tree.has("listings")) {
                var gallery = JSON.treeToValue(tree, Gallery.class);
                if (gallery.formatVersion != GALLERY_FORMAT) throw new IOException("Unexpected gallery fields");
                return new ModCatalogue(GALLERY_FORMAT, gallery.revision, gallery.expires, gallery.releases,
                        gallery.revokedSha256, gallery.listings);
            }
            var legacy = JSON.treeToValue(tree, Legacy.class);
            if (legacy.formatVersion != FORMAT) throw new IOException("Missing gallery fields");
            return new ModCatalogue(FORMAT, legacy.revision, legacy.expires, legacy.releases, legacy.revokedSha256);
        } catch (IllegalArgumentException | java.time.DateTimeException | NullPointerException invalid) {
            throw new IOException("Invalid catalogue", invalid);
        }
    }

    /** Fresh strict mapper for catalogue and submission records. Never expose the verifier's instance. */
    public static ObjectMapper mapper() {
        JsonFactory factory = JsonFactory.builder().enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
                .streamReadConstraints(StreamReadConstraints.builder().maxDocumentLength(MAX_BYTES)
                        .maxNestingDepth(6).maxTokenCount(100_000).maxNameLength(64)
                        .maxNumberLength(16).maxStringLength(4096).build()).build();
        ObjectMapper mapper = EngineMappers.jsonBuilder(factory)
                .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES,
                        DeserializationFeature.FAIL_ON_TRAILING_TOKENS,
                        DeserializationFeature.FAIL_ON_MISSING_CREATOR_PROPERTIES,
                        DeserializationFeature.FAIL_ON_NULL_CREATOR_PROPERTIES,
                        DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES,
                        DeserializationFeature.FAIL_ON_NUMBERS_FOR_ENUMS)
                .disable(DeserializationFeature.ACCEPT_FLOAT_AS_INT)
                .disable(MapperFeature.ALLOW_COERCION_OF_SCALARS).build();
        mapper.coercionConfigFor(LogicalType.Textual)
                .setCoercion(CoercionInputShape.Integer, CoercionAction.Fail)
                .setCoercion(CoercionInputShape.Float, CoercionAction.Fail)
                .setCoercion(CoercionInputShape.Boolean, CoercionAction.Fail);
        return mapper;
    }
}
