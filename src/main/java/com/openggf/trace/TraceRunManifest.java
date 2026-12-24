package com.openggf.trace;

import com.openggf.serialization.EngineMappers;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.core.JsonFactory;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Parsed {@code run_manifest.json} for a multi-segment trace run
 * (spec: docs/architecture/designs/2026-07-18-multi-stage-trace-runs-design.md).
 * A run bundles ordered per-mode segment trace directories recorded from one
 * shared BK2 movie, plus the transition boundary records between them.
 * Comparison-only: this class is read by replay/validation code and never
 * feeds engine state.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record TraceRunManifest(
    @JsonProperty("game") String game,
    @JsonProperty("run_id") String runId,
    @JsonProperty("source_bk2") String sourceBk2,
    @JsonProperty("rom_checksum") String romChecksum,
    @JsonProperty("segments") List<Segment> segments,
    @JsonProperty("transitions") List<Transition> transitions,
    @JsonProperty("dynamic_art_gap_transitions")
        List<DynamicArtTransfer.GapTransition> dynamicArtGapTransitions,
    @JsonProperty("expected_movie_end_mode") ExpectedMovieEndMode expectedMovieEndMode,
    @JsonProperty("terminal_admission_runs") List<Integer> terminalAdmissionRuns
) {

    public static final int TRACE_SCHEMA = 5;
    private static final Set<String> REMOVED_VERSION_FIELDS = Set.of(
            "run_schema", "lua_script_version", "csv_version",
            "ss_csv_version", "hardware_timing_schema");
    public static final Set<String> SEGMENT_KINDS = Set.of("level", "special_stage", "bonus_stage", "special_stage_results", "title_screen");
    public static final Set<String> ENTRY_KINDS =
        Set.of("giant_ring", "starpost_special", "starpost_bonus", "stage_exit",
            "death_restart", "level_advance", "time_warp", "special_results", "new_game", "opening_return", "demo_entry", "demo_return", "ending_return");

    public TraceRunManifest {
        terminalAdmissionRuns = terminalAdmissionRuns == null ? null : List.copyOf(terminalAdmissionRuns);
        if (terminalAdmissionRuns != null) {
            for (int index = 0; index < terminalAdmissionRuns.size(); index++) {
                int count = terminalAdmissionRuns.get(index);
                if (count < 0 || (index > 0 && count == 0))
                    throw new IllegalArgumentException("invalid terminal admission run");
            }
        }
        dynamicArtGapTransitions = dynamicArtGapTransitions == null
                ? List.of()
                : List.copyOf(dynamicArtGapTransitions);
        if (expectedMovieEndMode == null) {
            expectedMovieEndMode = ExpectedMovieEndMode.UNSPECIFIED;
        }
    }

    /** Compatibility for manifests recorded before the terminal lag census. */
    public TraceRunManifest(String game, String runId, String sourceBk2, String romChecksum,
            List<Segment> segments, List<Transition> transitions,
            List<DynamicArtTransfer.GapTransition> dynamicArtGapTransitions,
            ExpectedMovieEndMode expectedMovieEndMode) {
        this(game, runId, sourceBk2, romChecksum, segments, transitions,
                dynamicArtGapTransitions, expectedMovieEndMode, null);
    }

    /** Contract-1 lag admission only; the caller supplies the established physical-row mapping. */
    public boolean terminalRowIsLagged(int tailStart, int movieFrameCount, int movieRow) {
        if (terminalAdmissionRuns == null) return false;
        long total = 0;
        boolean lag = false;
        Boolean selected = null;
        for (int count : terminalAdmissionRuns) {
            long next = Math.addExact(total, count);
            if (movieRow - (long) tailStart >= total && movieRow - (long) tailStart < next) selected = lag;
            total = next;
            lag = !lag;
        }
        if (total != (long) movieFrameCount - tailStart || selected == null)
            throw new IllegalStateException("terminal admission census does not cover its physical movie tail");
        return selected;
    }

    /** Convenience constructor for manifests without an explicit terminal mode. */
    public TraceRunManifest(
            String game, String runId, String sourceBk2,
            String romChecksum, List<Segment> segments,
            List<Transition> transitions) {
        this(game, runId, sourceBk2, romChecksum,
                segments, transitions, List.of(),
                ExpectedMovieEndMode.UNSPECIFIED);
    }

    /** Convenience constructor for manifests without dynamic-art gaps. */
    public TraceRunManifest(
            String game, String runId, String sourceBk2,
            String romChecksum, List<Segment> segments,
            List<Transition> transitions,
            ExpectedMovieEndMode expectedMovieEndMode) {
        this(game, runId, sourceBk2, romChecksum,
                segments, transitions, List.of(), expectedMovieEndMode);
    }

    /**
     * Terminal mode sampled by the recorder at movie completion. Its wire form
     * is deliberately lowercase and optional: missing data disables terminal
     * tail playback rather than inferring a lifecycle from the game.
     */
    public enum ExpectedMovieEndMode {
        UNSPECIFIED,
        LEVEL,
        TITLE_SCREEN;

        @JsonCreator
        public static ExpectedMovieEndMode fromJson(String wireValue) {
            return switch (wireValue) {
                case "level" -> LEVEL;
                case "title_screen" -> TITLE_SCREEN;
                default -> throw new IllegalArgumentException(
                        "Unknown expected_movie_end_mode '" + wireValue + "'");
            };
        }
    }

    /**
     * Requires the recorder's movie-end observation for complete-campaign
     * certification. Loading and replaying partial runs deliberately keep the
     * optional endpoint contract; neither a run name nor a complete_run segment
     * profile establishes that the movie's ending was observed.
     */
    public ExpectedMovieEndMode requireRecordedMovieEndMode() {
        if (expectedMovieEndMode == ExpectedMovieEndMode.UNSPECIFIED) {
            throw new IllegalStateException("Run '" + runId + "' (" + sourceBk2
                    + ") cannot certify a complete campaign without a recorder-observed"
                    + " expected_movie_end_mode; partial replay remains supported");
        }
        return expectedMovieEndMode;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Segment(
        @JsonProperty("dir") String dir,
        @JsonProperty("kind") String kind,
        @JsonProperty("trace_profile") String traceProfile,
        @JsonProperty("bk2_frame_offset") int bk2FrameOffset,
        @JsonProperty("trace_frame_count") int traceFrameCount,
        @JsonProperty("zone_id") Integer zoneId,
        @JsonProperty("act") Integer act,
        @JsonProperty("special_stage_index") Integer specialStageIndex,
        @JsonProperty("bonus_stage_type") String bonusStageType,
        @JsonProperty("dynamic_art_initial_ledger_descriptors")
            List<DynamicArtTransfer.Descriptor> dynamicArtInitialLedgerDescriptors,
        @JsonProperty("dynamic_art_initial_ledger_fingerprint")
            String dynamicArtInitialLedgerFingerprint,
        @JsonProperty("stage_file") @JsonInclude(JsonInclude.Include.NON_NULL) String stageFile
    ) {
        public Segment {
            dynamicArtInitialLedgerDescriptors =
                    dynamicArtInitialLedgerDescriptors == null
                            ? List.of()
                            : List.copyOf(dynamicArtInitialLedgerDescriptors);
            if (dynamicArtInitialLedgerFingerprint == null
                    && dynamicArtInitialLedgerDescriptors.isEmpty()) {
                dynamicArtInitialLedgerFingerprint =
                        DynamicArtTransfer.ledgerHash(List.of());
            }
        }

        public Segment(
                String dir, String kind, String traceProfile,
                int bk2FrameOffset, int traceFrameCount,
                Integer zoneId, Integer act, Integer specialStageIndex,
                String bonusStageType,
                List<DynamicArtTransfer.Descriptor> dynamicArtInitialLedgerDescriptors,
                String dynamicArtInitialLedgerFingerprint) {
            this(dir, kind, traceProfile, bk2FrameOffset, traceFrameCount,
                    zoneId, act, specialStageIndex, bonusStageType,
                    dynamicArtInitialLedgerDescriptors, dynamicArtInitialLedgerFingerprint, null);
        }

        public Segment(
                String dir, String kind, String traceProfile,
                int bk2FrameOffset, int traceFrameCount,
                Integer zoneId, Integer act, Integer specialStageIndex,
                String bonusStageType) {
            this(dir, kind, traceProfile, bk2FrameOffset, traceFrameCount,
                    zoneId, act, specialStageIndex, bonusStageType,
                    List.of(), null);
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Transition(
        @JsonProperty("from_segment") int fromSegment,
        @JsonProperty("to_segment") int toSegment,
        @JsonProperty("entry_kind") String entryKind,
        @JsonProperty("mode_change_bk2_frame") int modeChangeBk2Frame,
        @JsonProperty("special_bonus_entry_flag") Integer specialBonusEntryFlag,
        @JsonProperty("saved_x_pos") Integer savedXPos,
        @JsonProperty("saved_y_pos") Integer savedYPos,
        @JsonProperty("last_star_post_hit") Integer lastStarPostHit,
        @JsonProperty("rings_before") Integer ringsBefore,
        @JsonProperty("rings_after") Integer ringsAfter,
        @JsonProperty("emeralds_before") Integer emeraldsBefore,
        @JsonProperty("emeralds_after") Integer emeraldsAfter,
        @JsonProperty("gap_admission_runs") List<Integer> gapAdmissionRuns,
        @JsonProperty("gap_unserviced_vint_runs") List<Integer> gapUnservicedVintRuns
    ) {

        public Transition {
            gapAdmissionRuns = gapAdmissionRuns == null
                    ? null : List.copyOf(gapAdmissionRuns);
            gapUnservicedVintRuns = gapUnservicedVintRuns == null
                    ? null : List.copyOf(gapUnservicedVintRuns);
        }

        /** Shape without the V-int companion census. */
        public Transition(
                int fromSegment, int toSegment, String entryKind,
                int modeChangeBk2Frame, Integer specialBonusEntryFlag,
                Integer savedXPos, Integer savedYPos, Integer lastStarPostHit,
                Integer ringsBefore, Integer ringsAfter,
                Integer emeraldsBefore, Integer emeraldsAfter,
                List<Integer> gapAdmissionRuns) {
            this(fromSegment, toSegment, entryKind, modeChangeBk2Frame,
                    specialBonusEntryFlag, savedXPos, savedYPos,
                    lastStarPostHit, ringsBefore, ringsAfter, emeraldsBefore,
                    emeraldsAfter, gapAdmissionRuns, null);
        }

        /**
         * Companion census over the same gap rows as
         * {@link #gapAdmissionRuns()}: whether the frame's V-int reached the
         * ROM's run counter, run-length encoded and alternating from serviced
         * (even index) to unserviced (odd index). S3K's {@code VInt_Done}
         * increments {@code V_int_run_count} on every completed dispatch
         * (sonic3k.asm:558-561); a row without one had its interrupt masked
         * across the whole V-blank, as around {@code j_LevelSetup} in
         * {@code SpecialStage_Results} (sonic3k.asm:63224-63226).
         *
         * <p>One bit per physical frame, counts only: no counter value,
         * position, speed or object state.
         *
         * @return the census, or an empty list when the recorder did not
         *         observe one, in which case every unadmitted row is serviced
         */
        public List<Integer> gapUnservicedVintRuns() {
            return gapUnservicedVintRuns == null ? List.of() : gapUnservicedVintRuns;
        }

        /**
         * Contract-1 main-loop admission census for this transition's movie
         * gap, run-length encoded, alternating, starting with a NON-lag run.
         *
         * <p>Each entry is a COUNT of physical frames on which the ROM's main
         * loop did (even index) or did not (odd index) run — the recorder's
         * {@code IsLagFrame}, which coincides with the S2 ROM's own
         * {@code Vint_Lag} classification because {@code Vint_Lag} never calls
         * {@code ReadJoypads} (s2.asm:481-484, 501, 529-583). It carries no
         * position, speed, object state, or any comparison value, and it holds
         * lengths, never a movie frame index.
         *
         * @return the census, or an empty list when the recorder did not
         *         publish one for this transition
         */
        public List<Integer> gapAdmissionRuns() {
            return gapAdmissionRuns == null ? List.of() : gapAdmissionRuns;
        }

        /** Legacy shape for fixtures and tests without an admission census. */
        public Transition(
                int fromSegment, int toSegment, String entryKind,
                int modeChangeBk2Frame, Integer specialBonusEntryFlag,
                Integer savedXPos, Integer savedYPos, Integer lastStarPostHit,
                Integer ringsBefore, Integer ringsAfter,
                Integer emeraldsBefore, Integer emeraldsAfter) {
            this(fromSegment, toSegment, entryKind, modeChangeBk2Frame,
                    specialBonusEntryFlag, savedXPos, savedYPos,
                    lastStarPostHit, ringsBefore, ringsAfter, emeraldsBefore,
                    emeraldsAfter, List.of());
        }
    }

    public static TraceRunManifest load(Path manifestPath) throws IOException {
        JsonFactory factory = new JsonFactory()
                .enable(JsonParser.Feature.STRICT_DUPLICATE_DETECTION);
        ObjectMapper mapper = EngineMappers.json(factory);
        try (InputStream input = Files.newInputStream(manifestPath);
             JsonParser parser = factory.createParser(input)) {
            JsonNode root = mapper.readTree(parser);
            if (root == null || !root.isObject() || parser.nextToken() != null) {
                throw new IOException(manifestPath.getFileName()
                        + ": manifest must be one JSON object");
            }
            JsonNode expectedEndMode = root.get("expected_movie_end_mode");
            if (expectedEndMode != null && !expectedEndMode.isTextual()) {
                throw new IOException("expected_movie_end_mode must be a string when present");
            }
            for (String field : REMOVED_VERSION_FIELDS) {
                if (root.has(field)) {
                    throw new IOException("Removed manifest field '" + field + "'");
                }
            }
            JsonNode schemaNode = root.get("trace_schema");
            if (schemaNode == null || !schemaNode.isIntegralNumber()
                    || !schemaNode.canConvertToInt() || schemaNode.asInt() != TRACE_SCHEMA) {
                throw new IOException("trace_schema must be integer " + TRACE_SCHEMA);
            }
            JsonNode terminalCensus = root.get("terminal_admission_runs");
            if (terminalCensus != null) {
                if (!terminalCensus.isArray()) throw new IOException("terminal_admission_runs must be an integer array");
                for (int i = 0; i < terminalCensus.size(); i++) {
                    JsonNode count = terminalCensus.get(i);
                    if (!count.isIntegralNumber() || !count.canConvertToInt()
                            || count.intValue() < 0 || (i > 0 && count.intValue() == 0))
                        throw new IOException("invalid terminal admission run");
                }
            }
            JsonNode gapNode = root.get("dynamic_art_gap_transitions");
            if (gapNode == null || !gapNode.isArray()) {
                throw new IOException(
                        "trace_schema 5 requires dynamic_art_gap_transitions array");
            }
            List<DynamicArtTransfer.GapTransition> gaps = new ArrayList<>();
            try {
                for (JsonNode transition : gapNode) {
                    gaps.add(DynamicArtTransfer.parseGapTransition(transition));
                }
            } catch (IllegalArgumentException e) {
                throw new IOException("Invalid dynamic_art_gap_transitions", e);
            }
            List<List<DynamicArtTransfer.Descriptor>> segmentInitialLedgers =
                    parseSegmentInitialLedgers(root);
            com.fasterxml.jackson.databind.node.ObjectNode base =
                    ((com.fasterxml.jackson.databind.node.ObjectNode) root.deepCopy());
            base.remove("trace_schema");
            base.remove("dynamic_art_gap_transitions");
            JsonNode baseSegments = base.get("segments");
            if (baseSegments != null && baseSegments.isArray()) {
                for (JsonNode segment : baseSegments) {
                    if (segment instanceof com.fasterxml.jackson.databind.node.ObjectNode object) {
                        object.remove("dynamic_art_initial_ledger_descriptors");
                    }
                }
            }
            TraceRunManifest parsed = mapper.treeToValue(base, TraceRunManifest.class);
            List<Segment> parsedSegments = restoreSegmentInitialLedgers(
                    parsed.segments(), segmentInitialLedgers);
            return new TraceRunManifest(parsed.game(), parsed.runId(),
                    parsed.sourceBk2(), parsed.romChecksum(), parsedSegments, parsed.transitions(),
                    gaps, parsed.expectedMovieEndMode(), parsed.terminalAdmissionRuns());
        }
    }

    private static List<List<DynamicArtTransfer.Descriptor>> parseSegmentInitialLedgers(
            JsonNode root) throws IOException {
        JsonNode segments = root.get("segments");
        if (segments == null || !segments.isArray()) {
            return List.of();
        }
        List<List<DynamicArtTransfer.Descriptor>> ledgers = new ArrayList<>();
        for (int segmentIndex = 0; segmentIndex < segments.size(); segmentIndex++) {
            JsonNode descriptorNode = segments.get(segmentIndex)
                    .get("dynamic_art_initial_ledger_descriptors");
            if (descriptorNode == null) {
                ledgers.add(List.of());
                continue;
            }
            if (!descriptorNode.isArray()) {
                throw new IOException("Segment " + segmentIndex
                        + " dynamic_art_initial_ledger_descriptors must be an array");
            }
            List<DynamicArtTransfer.Descriptor> descriptors = new ArrayList<>();
            try {
                for (JsonNode descriptor : descriptorNode) {
                    descriptors.add(DynamicArtTransfer.parseDescriptor(descriptor));
                }
            } catch (IllegalArgumentException e) {
                throw new IOException("Invalid segment " + segmentIndex
                        + " dynamic_art_initial_ledger_descriptors", e);
            }
            ledgers.add(List.copyOf(descriptors));
        }
        return List.copyOf(ledgers);
    }

    private static List<Segment> restoreSegmentInitialLedgers(
            List<Segment> segments,
            List<List<DynamicArtTransfer.Descriptor>> ledgers) throws IOException {
        if (segments == null || ledgers.isEmpty()) {
            return segments;
        }
        if (segments.size() != ledgers.size()) {
            throw new IOException("Parsed segment count changed while reading initial ledgers");
        }
        List<Segment> restored = new ArrayList<>(segments.size());
        for (int i = 0; i < segments.size(); i++) {
            Segment segment = segments.get(i);
            restored.add(new Segment(
                    segment.dir(), segment.kind(), segment.traceProfile(),
                    segment.bk2FrameOffset(), segment.traceFrameCount(),
                    segment.zoneId(), segment.act(), segment.specialStageIndex(),
                    segment.bonusStageType(), ledgers.get(i),
                    segment.dynamicArtInitialLedgerFingerprint(), segment.stageFile()));
        }
        return List.copyOf(restored);
    }

    /** Check the complete identity before borrowing the parent movie's timing for a level. */
    public boolean matchesLevelMember(int index, Path directory, TraceMetadata metadata) {
        if (index < 0 || index >= segments.size() || !Integer.valueOf(index).equals(metadata.segmentIndex())) {
            return false;
        }
        Segment segment = segments.get(index);
        return "level".equals(segment.kind()) && segment.dir().equals(directory.getFileName().toString())
                && Integer.valueOf(TRACE_SCHEMA).equals(metadata.traceSchema())
                && game != null && game.equals(metadata.game()) && runId != null && runId.equals(metadata.runId())
                && sourceBk2 != null && sourceBk2.equals(metadata.sourceBk2())
                && romChecksum != null && romChecksum.equals(metadata.romChecksum())
                && Objects.equals(segment.traceProfile(), metadata.traceProfile())
                && Objects.equals(segment.zoneId(), metadata.zoneId())
                && Objects.equals(segment.act(), metadata.act())
                && segment.bk2FrameOffset() == metadata.bk2FrameOffset()
                && segment.traceFrameCount() == metadata.traceFrameCount();
    }

    /**
     * Structural validation against the run directory. Throws
     * {@link IllegalStateException} naming the first violation.
     */
    public void validate(Path runDir) {
        if (segments == null || segments.isEmpty()) {
            throw new IllegalStateException("Manifest has no segments");
        }
        int previousOffset = -1;
        int previousEnd = -1;
        Set<String> segmentDirs = new HashSet<>();
        for (int i = 0; i < segments.size(); i++) {
            Segment seg = segments.get(i);
            if (!SEGMENT_KINDS.contains(seg.kind())
                    || Set.of("special_stage_results", "title_screen").contains(seg.kind()) && !"scd".equals(game)) {
                throw new IllegalStateException(
                    "Segment " + i + " has unknown kind '" + seg.kind() + "'");
            }
            if (seg.bk2FrameOffset() <= previousOffset) {
                throw new IllegalStateException(
                    "Segment " + i + " bk2_frame_offset " + seg.bk2FrameOffset()
                        + " is not strictly increasing");
            }
            if (seg.traceFrameCount() < 0) {
                throw new IllegalStateException(
                        "Segment " + i + " has negative trace_frame_count");
            }
            if (seg.bk2FrameOffset() < previousEnd) {
                throw new IllegalStateException(
                        "Segment " + i + " overlaps the preceding segment range");
            }
            previousOffset = seg.bk2FrameOffset();
            previousEnd = Math.addExact(
                    seg.bk2FrameOffset(), seg.traceFrameCount());
            if ("bonus_stage".equals(seg.kind()) && seg.bonusStageType() == null) {
                throw new IllegalStateException(
                    "Segment " + i + " is bonus_stage but has no bonus_stage_type");
            }
            if (("special_stage".equals(seg.kind()) || "special_stage_results".equals(seg.kind())) && seg.specialStageIndex() == null) {
                throw new IllegalStateException(
                    "Segment " + i + " is special_stage but has no special_stage_index");
            }
            if (!segmentDirs.add(seg.dir())) {
                throw new IllegalStateException(
                    "Segment " + i + " has duplicate segment directory '" + seg.dir() + "'");
            }
            Path segDir = runDir.resolve(seg.dir());
            if (!Files.isDirectory(segDir) || !Files.exists(segDir.resolve("metadata.json"))) {
                throw new IllegalStateException(
                    "Segment " + i + " directory missing or lacks metadata.json: " + seg.dir());
            }
        }
        if (transitions != null) {
            Set<Integer> fromSegments = new HashSet<>();
            int previousFrom = -1;
            for (int i = 0; i < transitions.size(); i++) {
                Transition t = transitions.get(i);
                if (!ENTRY_KINDS.contains(t.entryKind())
                        || Set.of("time_warp", "special_results", "new_game", "opening_return", "demo_entry", "demo_return", "ending_return").contains(t.entryKind()) && !"scd".equals(game)) {
                    throw new IllegalStateException(
                        "Transition " + i + " has unknown entry_kind '" + t.entryKind() + "'");
                }
                if (t.fromSegment() < 0 || t.fromSegment() >= segments.size()) {
                    throw new IllegalStateException(
                        "Transition " + i + " from_segment out of range: " + t.fromSegment());
                }
                if (t.toSegment() != t.fromSegment() + 1 || t.toSegment() >= segments.size()) {
                    throw new IllegalStateException(
                        "Transition " + i + " to_segment invalid: " + t.toSegment());
                }
                if (t.fromSegment() <= previousFrom
                        || !fromSegments.add(t.fromSegment())) {
                    throw new IllegalStateException(
                            "Transition " + i
                                    + " does not preserve unique segment adjacency");
                }
                previousFrom = t.fromSegment();
                validateGapVintCensus(i, t);
            }
        }
        if ("scd".equals(game)) {
            validateCdStageRun();
        }
    }

    /**
     * The V-int companion must describe exactly the admission census's rows,
     * and an unserviced row must be one the main loop did not run on.
     */
    private static void validateGapVintCensus(int index, Transition t) {
        if (t.gapUnservicedVintRuns == null) {
            return;
        }
        if (t.gapAdmissionRuns == null) {
            throw new IllegalStateException("Transition " + index
                    + " has a V-int census without an admission census");
        }
        long admissionTotal = sumNonNegativeRuns(t.gapAdmissionRuns);
        long unservicedTotal = sumNonNegativeRuns(t.gapUnservicedVintRuns);
        if (admissionTotal < 0 || unservicedTotal < 0 || admissionTotal != unservicedTotal) {
            throw new IllegalStateException("Transition " + index
                    + " V-int census does not cover its admission census rows");
        }
        // Stream both alternating run lists in O(runs) time and O(1) memory without
        // expanding to boolean[] (prevents unbounded allocation on malformed manifests).
        int admIdx = 0;
        int vintIdx = 0;
        int admRem = 0;
        int vintRem = 0;
        long row = 0;
        while (row < admissionTotal) {
            while (admRem == 0) {
                admRem = t.gapAdmissionRuns.get(admIdx++);
            }
            while (vintRem == 0) {
                vintRem = t.gapUnservicedVintRuns.get(vintIdx++);
            }
            boolean lag = ((admIdx - 1) & 1) == 1;
            boolean unserviced = ((vintIdx - 1) & 1) == 1;
            if (unserviced && !lag) {
                throw new IllegalStateException("Transition " + index
                        + " gap row " + row + " admitted the main loop without a V-int");
            }
            int step = Math.min(admRem, vintRem);
            admRem -= step;
            vintRem -= step;
            row += step;
        }
    }

    private static long sumNonNegativeRuns(List<Integer> runs) {
        long total = 0;
        for (Integer run : runs) {
            if (run == null || run < 0) return -1;
            try {
                total = Math.addExact(total, (long) run);
            } catch (ArithmeticException overflow) {
                return -1;
            }
        }
        return total;
    }

    public boolean isCdOpeningReturn() {
        return "scd".equals(game) && transitions != null && transitions.size() == 1
                && "opening_return".equals(transitions.getFirst().entryKind());
    }

    public boolean isCdAttractDemo() {
        return "scd".equals(game) && transitions != null
                && transitions.stream().map(Transition::entryKind).toList()
                        .equals(List.of("opening_return", "demo_entry", "demo_return"));
    }

    /**
     * A Metallic Madness act 3 visit that ends in one naturally returning TITLEM: {@code ending_return} is the
     * run's final transition, and the run has no opening return.
     */
    public boolean isCdEndingReturn() {
        return "scd".equals(game) && transitions != null && !transitions.isEmpty()
                && "ending_return".equals(transitions.getLast().entryKind());
    }

    private void validateCdStageRun() {
        if (segments.size() < 2 || transitions == null || transitions.size() != segments.size() - 1
                || !dynamicArtGapTransitions.isEmpty() || terminalAdmissionRuns != null
                || expectedMovieEndMode != ExpectedMovieEndMode.UNSPECIFIED) {
            throw new IllegalStateException("Sonic CD stage run requires only adjacent stage transitions");
        }
        boolean openingReturn = isCdOpeningReturn() || isCdAttractDemo();
        boolean endingReturn = isCdEndingReturn();
        List<String> entryKinds = transitions.stream().map(Transition::entryKind).toList();
        if (entryKinds.subList(0, entryKinds.size() - 1).contains("ending_return")
                || endingReturn && entryKinds.contains("opening_return")) {
            throw new IllegalStateException("Sonic CD ending_return must be the run's only return and final transition");
        }
        if (!Set.of("level", "title_screen").contains(segments.getFirst().kind())
                || !openingReturn && !(endingReturn ? "title_screen" : "level").equals(segments.getLast().kind())) {
            throw new IllegalStateException("Invalid Sonic CD program endpoints");
        }
        for (int i = 0; i < segments.size(); i++) {
            Segment segment = segments.get(i);
            boolean validIdentity = switch (segment.kind()) {
                case "title_screen" -> (i == 0 || openingReturn || endingReturn && i == segments.size() - 1)
                        && "scd_title".equals(segment.traceProfile())
                        && segment.stageFile() == null && segment.zoneId() == null && segment.act() == null
                        && segment.specialStageIndex() == null;
                case "level" -> "scd_stage".equals(segment.traceProfile()) && segment.stageFile() != null
                        && segment.zoneId() != null && segment.act() != null && segment.specialStageIndex() == null;
                case "special_stage", "special_stage_results" -> ("special_stage".equals(segment.kind()) ? "scd_special_stage" : "scd_special_results")
                        .equals(segment.traceProfile())
                        && segment.stageFile() == null && segment.zoneId() == null && segment.act() == null
                        && segment.specialStageIndex() != null && segment.specialStageIndex() >= 0
                        && segment.specialStageIndex() < 7;
                default -> false;
            };
            if (!validIdentity || segment.traceFrameCount() == 0 || segment.bonusStageType() != null
                    || !segment.dynamicArtInitialLedgerDescriptors().isEmpty()) {
                throw new IllegalStateException("Invalid Sonic CD program segment " + i);
            }
            if (i == transitions.size()) break;
            Transition edge = transitions.get(i);
            Segment destination = segments.get(i + 1);
            boolean validEdge = switch (edge.entryKind()) {
                case "opening_return" -> "title_screen".equals(segment.kind()) && "title_screen".equals(destination.kind());
                case "new_game" -> "title_screen".equals(segment.kind()) && "level".equals(destination.kind())
                        && "R11A".equals(destination.stageFile());
                case "demo_entry" -> isCdAttractDemo() && "title_screen".equals(segment.kind())
                        && "level".equals(destination.kind()) && "DEMO11A".equals(destination.stageFile());
                // GameDone follows only RunR8's act 3 (IPX.asm:283-326); the returning title is the run's last member.
                case "ending_return" -> "level".equals(segment.kind())
                        && Set.of("R83C", "R83D").contains(segment.stageFile())
                        && "title_screen".equals(destination.kind()) && i + 1 == segments.size() - 1;
                case "demo_return" -> isCdAttractDemo() && "level".equals(segment.kind())
                        && "DEMO11A".equals(segment.stageFile()) && "title_screen".equals(destination.kind());
                case "level_advance", "time_warp" -> "level".equals(segment.kind()) && "level".equals(destination.kind());
                case "giant_ring" -> "level".equals(segment.kind()) && "special_stage".equals(destination.kind());
                case "special_results" -> "special_stage".equals(segment.kind())
                        && "special_stage_results".equals(destination.kind())
                        && Objects.equals(segment.specialStageIndex(), destination.specialStageIndex());
                case "stage_exit" -> "special_stage_results".equals(segment.kind()) && "level".equals(destination.kind());
                default -> false;
            };
            if (!validEdge || edge.fromSegment() != i || edge.modeChangeBk2Frame()
                    != segment.bk2FrameOffset() + segment.traceFrameCount()
                    || edge.gapAdmissionRuns != null || edge.gapUnservicedVintRuns != null
                    || edge.specialBonusEntryFlag() != null || edge.savedXPos() != null || edge.savedYPos() != null
                    || edge.lastStarPostHit() != null || edge.ringsBefore() != null || edge.ringsAfter() != null
                    || edge.emeraldsBefore() != null || edge.emeraldsAfter() != null) {
                throw new IllegalStateException("Invalid Sonic CD transition at segment " + i);
            }
        }
    }

    public List<DynamicArtTransfer.Descriptor> validateDynamicArtGaps(
            List<DynamicArtTransfer.Descriptor> openingLedger,
            boolean requireEmptyPostGap) {
        return validateDynamicArtGaps(
                openingLedger, requireEmptyPostGap,
                new DynamicArtTransfer.LifecycleIdentity());
    }

    private List<DynamicArtTransfer.Descriptor> validateDynamicArtGaps(
            List<DynamicArtTransfer.Descriptor> openingLedger,
            boolean requireEmptyPostGap,
            DynamicArtTransfer.LifecycleIdentity identity) {
        List<DynamicArtTransfer.Descriptor> terminal;
        try {
            terminal = DynamicArtTransfer.validateGaps(
                    dynamicArtGapTransitions, openingLedger, game, romChecksum, identity);
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException(
                    "Invalid dynamic-art gap lifecycle", e);
        }
        if (requireEmptyPostGap && !terminal.isEmpty()) {
            throw new IllegalStateException(
                    "dynamic-art post-gap ledger must be empty");
        }
        return terminal;
    }

    /**
     * Validates segment/gap adjacency with one run-wide edge-ordinal identity
     * set. Each segment loader has already validated its manifest-declared
     * opening ledger independently; this pass proves that ledger is exactly
     * what the preceding production gap produced and preserves run-wide IDs.
     */
    public void validateDynamicArtRun(List<TraceData> traces) {
        if (traces.size() != segments.size()) {
            throw new IllegalStateException(
                    "dynamic-art run trace count does not match segments");
        }
        DynamicArtRunValidator validator = new DynamicArtRunValidator();
        for (int segmentIndex = 0; segmentIndex < traces.size(); segmentIndex++) {
            validator.accept(segmentIndex, traces.get(segmentIndex));
        }
        validator.finish();
    }

    /**
     * Incremental form of {@link #validateDynamicArtRun(List)} for planners
     * that release each eager trace payload before opening the next segment.
     */
    public final class DynamicArtRunValidator {
        private final DynamicArtTransfer.LifecycleIdentity identity =
                new DynamicArtTransfer.LifecycleIdentity();
        private int gapIndex;
        private int nextSegmentIndex;
        private List<DynamicArtTransfer.Descriptor> opening = List.of();
        private boolean capabilitySupported = true;
        private boolean finished;

        public void accept(int segmentIndex, TraceData trace) {
            if (finished) {
                throw new IllegalStateException(
                        "dynamic-art run validator is already finished");
            }
            if (segmentIndex != nextSegmentIndex || segmentIndex >= segments.size()) {
                throw new IllegalStateException(
                        "dynamic-art run segment index " + segmentIndex
                                + " does not match expected " + nextSegmentIndex);
            }
            String traceGame = trace.metadata().game();
            if (!DynamicArtTransfer.supportsCapability(traceGame)) {
                // The capability is not merely absent from this recording -- it
                // does not exist for this game at either end of the contract.
                // DynamicArtTransfer.validateCallback pins a ROM-callback PC set
                // for s1 and s2 and throws for anything else, and there is no
                // S3K dynamic-art observer in tools/tracechaser/bizhawk-headless. Requiring
                // it game-agnostically here demanded something the sibling
                // validator refuses, so no S3K run fixture could pass chain
                // validation however it was recorded.
                capabilitySupported = false;
                nextSegmentIndex++;
                return;
            }
            if (!capabilitySupported) {
                nextSegmentIndex++;
                return;
            }
            if (!trace.metadata().hasPerFrameDynamicArtTransferState()) {
                throw new IllegalStateException(
                        "trace_schema 5 segment omits dynamic-art capability");
            }
            if (segmentIndex == 0) {
                int firstOffset = segments.getFirst().bk2FrameOffset();
                List<DynamicArtTransfer.GapTransition> beforeFirst =
                        new ArrayList<>();
                while (gapIndex < dynamicArtGapTransitions.size()
                        && dynamicArtGapTransitions.get(gapIndex)
                                .dynamicArtGapEdge().movieLogicalFrame()
                                < firstOffset) {
                    beforeFirst.add(dynamicArtGapTransitions.get(gapIndex++));
                }
                opening = validateGapSlice(
                        beforeFirst, opening, false, identity);
            }

            Segment segment = segments.get(segmentIndex);
            List<DynamicArtTransfer.Descriptor> declared =
                    segment.dynamicArtInitialLedgerDescriptors();
            if ("s1".equals(game) && !declared.isEmpty()) {
                throw new IllegalStateException(
                        "S1 run segments cannot declare a submitted initial ledger");
            }
            if (!DynamicArtTransfer.ledgerHash(declared).equals(
                    segment.dynamicArtInitialLedgerFingerprint())) {
                throw new IllegalStateException(
                        "dynamic-art initial ledger fingerprint mismatch");
            }
            if (!descriptorsMatch(opening, declared)) {
                throw new IllegalStateException(
                        "dynamic-art post-gap ledger does not match next segment initial ledger");
            }
            try {
                opening = trace.validateDynamicArtLifecycle(identity, declared);
            } catch (IllegalArgumentException e) {
                throw new IllegalStateException(
                        "Invalid dynamic-art segment lifecycle", e);
            }
            int segmentEnd = Math.addExact(
                    segment.bk2FrameOffset(), segment.traceFrameCount());
            int nextOffset = segmentIndex + 1 < segments.size()
                    ? segments.get(segmentIndex + 1).bk2FrameOffset()
                    : Integer.MAX_VALUE;
            List<DynamicArtTransfer.GapTransition> slice = new ArrayList<>();
            while (gapIndex < dynamicArtGapTransitions.size()
                    && dynamicArtGapTransitions.get(gapIndex)
                            .dynamicArtGapEdge().movieLogicalFrame() < nextOffset) {
                DynamicArtTransfer.GapTransition transition =
                        dynamicArtGapTransitions.get(gapIndex++);
                if (transition.dynamicArtGapEdge().movieLogicalFrame()
                        < segmentEnd) {
                    throw new IllegalStateException(
                            "dynamic-art gap edge is not adjacent to its segment gap");
                }
                slice.add(transition);
            }
            opening = validateGapSlice(slice, opening, false, identity);
            nextSegmentIndex++;
        }

        public void finish() {
            if (finished) {
                throw new IllegalStateException(
                        "dynamic-art run validator is already finished");
            }
            finished = true;
            if (nextSegmentIndex != segments.size()) {
                throw new IllegalStateException(
                        "dynamic-art run trace count does not match segments");
            }
            if (capabilitySupported
                    && gapIndex != dynamicArtGapTransitions.size()) {
                throw new IllegalStateException(
                        "dynamic-art gap transition lies beyond the run segment order");
            }
        }
    }

    private static boolean descriptorsMatch(
            List<DynamicArtTransfer.Descriptor> expected,
            List<DynamicArtTransfer.Descriptor> actual) {
        if (expected.size() != actual.size()) {
            return false;
        }
        for (int index = 0; index < expected.size(); index++) {
            if (!expected.get(index).fingerprint()
                    .equals(actual.get(index).fingerprint())) {
                return false;
            }
        }
        return true;
    }

    private List<DynamicArtTransfer.Descriptor> validateGapSlice(
            List<DynamicArtTransfer.GapTransition> transitions,
            List<DynamicArtTransfer.Descriptor> opening,
            boolean requireEmpty,
            DynamicArtTransfer.LifecycleIdentity identity) {
        List<DynamicArtTransfer.Descriptor> terminal;
        try {
            terminal = DynamicArtTransfer.validateGaps(
                    transitions, opening, game, romChecksum, identity);
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException(
                    "Invalid dynamic-art run lifecycle", e);
        }
        if (requireEmpty && !terminal.isEmpty()) {
            throw new IllegalStateException(
                    "dynamic-art post-gap ledger must be empty before segment arm");
        }
        return terminal;
    }
}
