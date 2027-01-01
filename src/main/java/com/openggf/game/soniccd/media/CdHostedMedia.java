package com.openggf.game.soniccd.media;

import com.openggf.serialization.EngineMappers;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.openggf.data.cd.chd.ChdFormatException;
import com.openggf.game.GameDataSource;
import com.openggf.game.GameModule;
import com.openggf.game.GameServices;
import com.openggf.game.internal.HostedGameMedia;
import com.openggf.game.soniccd.CdDiscDataSource;
import com.openggf.game.soniccd.CdPeriod;
import com.openggf.game.soniccd.CdStagePayload;
import com.openggf.game.soniccd.CdZone;
import com.openggf.game.soniccd.SonicCdZoneRegistry;
import com.openggf.game.soniccd.release.CdRetailRelease;
import com.openggf.game.soniccd.release.CdRetailReleases;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.i18n.UiMessages;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;

/**
 * Sonic CD's media: the user's USA disc and stage names. The launcher lists and boots the game through
 * this ({@link #probe}, {@link #openConfiguredMedia}); the capture tools open it the same way. The disc is
 * found by {@link CdDiscLocator}: for tests and tools {@code -Dsoniccd.media.root=<dir holding USA/*.cue or
 * USA/*.chd>}, else {@code -Dsoniccd.disc.path=<the .cue or .chd>}; then the {@code roms.soniccd} key (the sheet's
 * or CHD's path), then the ROM folder ({@code roms.directory}) and its sub-folders.
 *
 * <p>A trace names its stage by {@code stage_file} (the recorder writes the stage program, e.g.
 * {@code R11B}), which carries act and period; the CLI accepts that name, or a zone's initials
 * ({@code ppz}, {@code ccz}, ..., {@code mmz}) with a one-based act index in the zone's stage order
 * (1-4 act 1 Present, Past, Good Future, Bad Future; 5-8 act 2; 9-10 act 3 Good and Bad Future).
 */
public final class CdHostedMedia implements HostedGameMedia {
    private static final ObjectMapper TRACE_METADATA = EngineMappers.json()
            .enable(JsonParser.Feature.STRICT_DUPLICATE_DETECTION)
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);

    @Override
    public int displayAct(int zone, int act) {
        return com.openggf.game.soniccd.SonicCdZoneRegistry.payload(zone, act).stage().actNumber();
    }

    @Override
    public boolean hasPendingStage(GameModule module) {
        var scenes = module.getGameService(com.openggf.game.soniccd.program.CdSceneCoordinator.class);
        return scenes != null && scenes.afterProgram() != null;
    }

    @Override
    public void prepareDirectCampaign(GameModule module, int zone, int act) {
        // A creator-added act has its own progression, not a disc program.
        if (module.getZoneRegistry().getLevelDataForZone(zone).get(act) instanceof SonicCdZoneRegistry.StageDescriptor stage) {
            module.getGameService(com.openggf.game.soniccd.program.CdSceneCoordinator.class)
                    .startDirectCampaign(stage.payload());
        }
    }

    /** The tests' and tools' regional layout: a directory holding {@code USA/<disc>.cue} (or {@code .chd}). */
    public static final String MEDIA_ROOT_PROPERTY = "soniccd.media.root";
    /**
     * The tests' and tools' single disc, as {@code sonic1.rom.path} names a cartridge: the USA disc's {@code .cue}
     * sheet or {@code .chd}. The queued test wrapper sets it from the ROM folder; {@link #MEDIA_ROOT_PROPERTY} wins.
     */
    public static final String DISC_PATH_PROPERTY = "soniccd.disc.path";

    @Override public String displayName() { return "Sonic CD"; }

    @Override public boolean candidate(Path file) { return CdDiscLocator.candidate(file); }

    @Override public Inspection inspect(Path file) { return CdDiscLocator.inspect(file); }
    @Override public String menuLabel() { return "Sonic CD"; }

    @Override
    public Availability probe(SonicConfigurationService config) {
        CdDiscLocator.Result found = CdDiscLocator.locate(config);
        return new Availability(found.found(), found.detail());
    }

    /**
     * Opens the located USA disc and verifies it whole: every track's content must equal the USA
     * release's record ({@link CdRetailReleases#USA}, Redump 29188). Another release, a damaged or
     * replaced track, or a missing disc is refused with an {@link IOException} saying which.
     */
    @Override
    public CdDiscDataSource openConfiguredMedia(SonicConfigurationService config) throws IOException {
        return openConfiguredMedia(config, com.openggf.game.internal.MediaCheckProgress.NONE);
    }

    @Override
    public CdDiscDataSource openConfiguredMedia(SonicConfigurationService config,
                                                com.openggf.game.internal.MediaCheckProgress progress)
            throws IOException {
        CdDiscLocator.Result found = CdDiscLocator.locate(config);
        if (!found.found()) throw new IOException(found.detail());
        return openVerified(found.disc().orElseThrow(), progress);
    }

    /**
     * The player's own opens (the launch, the shelf's title preview and its menu music): a CHD whose
     * passed check is on record and unchanged opens without hashing; anything else gets the full check.
     * A disc named by the test and tool properties, or a process without an interactive host, always
     * gets the full check.
     */
    @Override
    public CdDiscDataSource openForPlayer(SonicConfigurationService config,
                                          com.openggf.game.internal.MediaCheckProgress progress)
            throws IOException {
        CdDiscLocator.Result found = CdDiscLocator.locate(config);
        if (!found.found()) throw new IOException(found.detail());
        Optional<Path> record = playerCheckRecord();
        if (record.isPresent() && propertyDisc().isPresent()) record = Optional.empty();
        return openForPlayer(found.disc().orElseThrow(), record, progress);
    }

    /** Once discovery has selected an image, keep its name on failures from either check. */
    static CdDiscDataSource openForPlayer(Path disc, Optional<Path> record,
                                          com.openggf.game.internal.MediaCheckProgress progress) throws IOException {
        try {
            return record.isPresent()
                    ? CdPlayerDiscCheck.open(disc, record.get(), progress) : openVerified(disc, progress);
        } catch (ChdFormatException failure) {
            throw new IOException(CdDiscLocator.describeUnreadable(disc, failure.getMessage()), failure);
        }
    }

    /** The machine-local record of a passed check, when an interactive host owns the storage. */
    private static Optional<Path> playerCheckRecord() {
        if (com.openggf.platform.PlatformRuntime.host() == null) return Optional.empty();
        return Optional.of(com.openggf.platform.PlatformRuntime.storage().machineState()
                .resolve(PLAYER_CHECK_RECORD));
    }

    static final String PLAYER_CHECK_RECORD = "soniccd-disc-check.json";

    @Override
    public Optional<com.openggf.game.internal.HostedMenuMusic> menuMusic(SonicConfigurationService config)
            throws IOException {
        var disc = openForPlayer(config, com.openggf.game.internal.MediaCheckProgress.NONE);
        var profile = new com.openggf.game.soniccd.audio.SonicCdAudioProfile(() -> disc);
        return Optional.of(new com.openggf.game.internal.HostedMenuMusic() {
            @Override public com.openggf.audio.GameAudioProfile profile() { return profile; }
            @Override public com.openggf.audio.AudioRules rules() {
                return com.openggf.game.soniccd.audio.SonicCdAudioRules.RULES;
            }
            @Override public int musicId() {
                // SPCmd_LoadDAGarden (SPX.asm:1363-1382) repeats the disc's own D.A. Garden track.
                return com.openggf.game.soniccd.audio.CdSubCpuAudio.commandId("SCMD_DAGRDNMUS");
            }
            @Override public void close() throws IOException { disc.close(); }
        });
    }

    @Override
    public Optional<com.openggf.game.preview.TitlePreviewProvider.Sequence> titlePreview(
            SonicConfigurationService config) throws IOException {
        try (var source = openForPlayer(config, com.openggf.game.internal.MediaCheckProgress.NONE)) {
            return Optional.of(com.openggf.game.soniccd.title.CdTitlePreview.load(source));
        }
    }

    @Override public Path configuredPath(SonicConfigurationService config) throws IOException {
        var found = CdDiscLocator.locate(config);
        return found.disc().orElseThrow(() -> new IOException(found.detail())).toAbsolutePath().normalize();
    }

    @Override public GameDataSource openMedia(Path path) throws IOException { return openVerified(path); }

    /** Accepts a CUE sheet or a CHD only when its decoded content equals the USA release's record. */
    static CdDiscDataSource openVerified(Path disc) throws IOException {
        return openVerified(disc, com.openggf.game.internal.MediaCheckProgress.NONE);
    }

    static CdDiscDataSource openVerified(Path disc, com.openggf.game.internal.MediaCheckProgress progress)
            throws IOException {
        CdDiscDataSource source = CdDiscDataSource.open(disc, progress);
        try {
            requireUsa(source, disc.getFileName().toString());
            return source;
        } catch (IOException refused) {
            try {
                source.close();
            } catch (IOException closeFailure) {
                refused.addSuppressed(closeFailure);
            }
            throw refused;
        }
    }

    /** Verify an already-open replay source, using decoded release identity. */
    public static void requireUsa(GameDataSource source) throws IOException {
        requireUsa(source, null);
    }

    /**
     * Refuses anything but the unmodified USA disc. The message is a complete catalog sentence: the
     * file name (null for replay media) and the matched release code are exact arguments.
     */
    static void requireUsa(GameDataSource source, String fileName) throws IOException {
        var release = source instanceof CdDiscDataSource disc
                ? CdRetailReleases.find(disc.assets().identity()) : Optional.<CdRetailRelease>empty();
        if (release.isEmpty() || release.get() != CdRetailReleases.USA) {
            String message = release.isPresent()
                    ? fileName == null
                            ? UiMessages.text("menu.soniccd.disc.replay_other_release",
                                    Map.of("release", release.get().variant().name()))
                            : UiMessages.text("menu.soniccd.disc.verify_other_release",
                                    Map.of("file", fileName, "release", release.get().variant().name()))
                    : fileName == null
                            ? UiMessages.text("menu.soniccd.disc.replay_modified")
                            : UiMessages.text("menu.soniccd.disc.verify_modified", Map.of("file", fileName));
            throw new IOException(message);
        }
    }

    /**
     * The disc the test and tool properties name, unprobed: {@link #MEDIA_ROOT_PROPERTY}'s USA image when it is set,
     * else {@link #DISC_PATH_PROPERTY}'s file (resolved against the working directory), else empty. A media root
     * without a USA image, or a disc path that is not a file, is an {@link IOException}, not an absent disc.
     */
    public static Optional<Path> propertyDisc() throws IOException {
        String root = System.getProperty(MEDIA_ROOT_PROPERTY);
        if (root != null && !root.isBlank()) return Optional.of(propertyDisc(root));
        String disc = System.getProperty(DISC_PATH_PROPERTY);
        if (disc == null || disc.isBlank()) return Optional.empty();
        Path path = CdDiscLocator.workingDirectory().resolve(disc.trim()).normalize();
        if (!Files.isRegularFile(path)) {
            throw new IOException(DISC_PATH_PROPERTY + " names " + path + ", which is not a file. Name the Sonic CD "
                    + "(USA) disc's .cue sheet or .chd.");
        }
        return Optional.of(path);
    }

    /**
     * The first {@code .cue} under {@code <root>/USA}, else the first {@code .chd} there: the layout the tests
     * and tools name with the property.
     */
    static Path propertyDisc(String root) throws IOException {
        Path usa = Path.of(root, "USA");
        if (!Files.isDirectory(usa)) {
            throw new IOException("No USA directory under " + MEDIA_ROOT_PROPERTY + "=" + root);
        }
        List<Path> images;
        try (Stream<Path> listed = Files.list(usa)) {
            images = listed.filter(CdDiscLocator::isDiscImageName).sorted().toList();
        }
        return images.stream().filter(p -> p.toString().toLowerCase(Locale.ROOT).endsWith(".cue")).findFirst()
                .or(() -> images.stream().findFirst())
                .orElseThrow(() -> new IOException("No USA .cue or .chd under " + usa));
    }

    /**
     * The stage was reached by New Game ({@code NewGame}/{@code RunR1}, IPX.asm:162-174), the campaign
     * route, so a warp continues into the new period ({@code RunLevel}, IPX.asm:555-573). The retail
     * stage-select route returns to the title after one stage (IPX.asm:726-727), which is not a run.
     * Only act 1 Present has a New Game entry.
     */
    @Override
    public void declareRunPastTrace(GameModule module) {
        var scenes = module.getGameService(com.openggf.game.soniccd.program.CdSceneCoordinator.class);
        if (scenes == null || !(GameServices.level().getCurrentLevel() instanceof com.openggf.game.soniccd.level.CdLevel level)
                || level.payload() != CdStagePayload.R11A) {
            throw new IllegalStateException("A clip past the trace's last row starts from Palmtree Panic act 1 Present (New Game)");
        }
        scenes.titleExited(com.openggf.game.soniccd.program.CdProgramFlow.EXIT_NEW_GAME);
    }

    public record TraceStage(CdStagePayload payload, Level level, String movieSha256) { }

    @Override
    public Level levelOfTrace(Path traceDir) throws IOException {
        return traceStage(traceDir).level();
    }

    /** Resolve the stage program and check every redundant stage identity that was declared. */
    public TraceStage traceStage(Path traceDir) throws IOException {
        Path metadata = traceDir.resolve("metadata.json");
        JsonNode root = TRACE_METADATA.readTree(metadata.toFile());
        if (root == null || !root.isObject()) throw new IOException("Missing trace metadata: " + metadata);
        if (!root.path("trace_schema").isInt() || root.path("trace_schema").intValue() != 5
                || !"scd".equals(root.path("game").asText())
                || !"scd_stage".equals(root.path("trace_profile").asText())) {
            throw new IOException(metadata + " must describe a V5 Sonic CD stage");
        }
        JsonNode program = root.path("stage_file");
        if (!program.isTextual() || program.textValue().isBlank()) {
            throw new IOException(metadata + " names no stage_file; a Sonic CD trace records its stage program");
        }
        CdStagePayload payload = payload(program.textValue());
        var stage = payload.stage();
        var period = stage.period();
        String timeZone = switch (period) {
            case PAST -> "past";
            case PRESENT -> "present";
            case GOOD_FUTURE, BAD_FUTURE -> "future";
        };
        int timeZoneId = switch (period) {
            case PAST -> 0;
            case PRESENT -> 1;
            case GOOD_FUTURE, BAD_FUTURE -> 2;
        };
        checkStageField(root, "zone", initials(stage.zone()).toLowerCase(Locale.ROOT), payload);
        checkStageField(root, "zone_id", stage.zone().ordinal(), payload);
        checkStageField(root, "act", stage.actNumber(), payload);
        checkStageField(root, "time_zone", timeZone, payload);
        checkStageField(root, "time_zone_id", timeZoneId, payload);
        checkStageField(root, "good_future", period == CdPeriod.GOOD_FUTURE ? 1 : 0, payload);
        JsonNode movieHash = root.get("source_bk2_sha256");
        if (movieHash != null && (!movieHash.isTextual() || !movieHash.textValue().matches("[0-9a-fA-F]{64}"))) {
            throw new IOException(metadata + " has an invalid source_bk2_sha256");
        }
        return new TraceStage(payload, level(payload), movieHash == null ? null : movieHash.textValue());
    }

    private static void checkStageField(JsonNode root, String field, Object expected, CdStagePayload payload)
            throws IOException {
        JsonNode actual = root.get(field);
        if (actual == null) return;
        boolean matches = expected instanceof Integer number
                ? actual.isIntegralNumber() && actual.canConvertToInt() && number == actual.intValue()
                : actual.isTextual() && expected.equals(actual.textValue());
        if (!matches) {
            throw new IOException(field + "=" + actual + " conflicts with stage_file " + payload
                    + " (expected " + expected + ")");
        }
    }

    @Override
    public Level levelNamed(String zone, int oneBasedAct) {
        String text = zone.trim().toUpperCase(Locale.ROOT);
        for (CdStagePayload payload : CdStagePayload.values()) {
            if (payload.name().equals(text)) return level(payload);
        }
        CdZone named = null;
        if (text.matches("\\d+")) {
            int index = Integer.parseInt(text);
            if (index < CdZone.values().length) named = CdZone.values()[index];
        } else {
            for (CdZone candidate : CdZone.values()) {
                if (initials(candidate).equals(text)) named = candidate;
            }
        }
        if (named == null) {
            throw new IllegalArgumentException("Unknown Sonic CD zone '" + zone
                    + "' (use a stage such as R11B, or ppz, ccz, ttz, qqz, wwz, ssz, mmz with --act)");
        }
        int act = oneBasedAct - 1;
        int count = stagesIn(named);
        if (act < 0 || act >= count) {
            throw new IllegalArgumentException("Sonic CD " + initials(named).toLowerCase(Locale.ROOT)
                    + " has stages 1-" + count + " (1-4 act 1 Present, Past, Good Future, Bad Future; 5-8 act 2; "
                    + "9-10 act 3 Good, Bad Future)");
        }
        return new Level(named.ordinal(), act);
    }

    private static CdStagePayload payload(String name) throws IOException {
        try {
            return CdStagePayload.valueOf(name.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException unknown) {
            throw new IOException("Unknown Sonic CD stage_file '" + name + "'");
        }
    }

    private static Level level(CdStagePayload payload) {
        return new Level(SonicCdZoneRegistry.zoneIndex(payload), SonicCdZoneRegistry.actIndex(payload));
    }

    private static int stagesIn(CdZone zone) {
        int count = 0;
        for (CdStagePayload p : CdStagePayload.values()) if (p.stage().zone() == zone) count++;
        return count;
    }

    /** {@code PALMTREE_PANIC} is {@code PPZ}. */
    static String initials(CdZone zone) {
        StringBuilder out = new StringBuilder();
        for (String word : zone.name().split("_")) out.append(word.charAt(0));
        return out.append('Z').toString();
    }
}
