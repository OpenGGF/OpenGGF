package com.openggf.trace.replay.runs;

import com.openggf.serialization.EngineMappers;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.openggf.debug.playback.Bk2FrameInput;
import com.openggf.debug.playback.Bk2Movie;
import com.openggf.game.GameMode;
import com.openggf.game.soniccd.special.CdSpecialStageResults;
import com.openggf.game.soniccd.special.CdSpecialStageSession;
import com.openggf.trace.TraceFiles;
import com.openggf.trace.TraceRunManifest;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** Physical observations of SPMM/SPSS. These values are compared after each production step. */
final class CdSpecialProgramReplay {
    private static final ObjectMapper JSON = EngineMappers.json()
            .enable(JsonParser.Feature.STRICT_DUPLICATE_DETECTION)
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);
    private static final String STAGE_COLUMNS =
            "x,y,z,x_speed,y_speed,routine,flags,animation,mapping_frame,timer_fraction";
    private static final String RESULTS_COLUMNS =
            "score,lives,ring_bonus,time_bonus,extra_lives,time_stones,next_special_stage,complete";

    private final TraceRunManifest.Segment member;
    private final List<int[]> observations;
    private final GameMode mode;
    private final String[] columns;
    private int cursor;

    private CdSpecialProgramReplay(TraceRunManifest.Segment member, List<int[]> observations,
                                   GameMode mode, String[] columns) {
        this.member = member;
        this.observations = List.copyOf(observations);
        this.mode = mode;
        this.columns = columns;
    }

    static CdSpecialProgramReplay prepare(Path directory, TraceRunManifest.Segment member,
                                          TraceRunManifest run, Bk2Movie movie, String sha256) throws IOException {
        JsonNode metadata = JSON.readTree(directory.resolve("metadata.json").toFile());
        if (metadata == null || !metadata.isObject()
                || metadata.has("lua_script_version") || metadata.has("csv_version") || metadata.has("ss_csv_version")
                || metadata.has("run_schema") || metadata.has("hardware_timing_schema")
                || !number(metadata, "trace_schema", TraceRunManifest.TRACE_SCHEMA)
                || !number(metadata, "trace_frame_count", member.traceFrameCount())
                || !number(metadata, "bk2_frame_offset", member.bk2FrameOffset())
                || !number(metadata, "special_stage_index", member.specialStageIndex())
                || !"scd".equals(metadata.path("game").textValue())
                || !member.traceProfile().equals(metadata.path("trace_profile").textValue())
                || !run.sourceBk2().equals(metadata.path("source_bk2").textValue())
                || !Objects.equals(sha256, metadata.path("source_bk2_sha256").textValue())) {
            throw new IOException("Sonic CD special program disagrees with its run metadata: " + directory);
        }
        boolean results = "special_stage_results".equals(member.kind());
        String header = results ? RESULTS_COLUMNS : STAGE_COLUMNS;
        String[] columns = header.split(",");
        Path csv = TraceFiles.resolve(directory, "physics.csv");
        if (csv == null || (long) member.bk2FrameOffset() + member.traceFrameCount() > movie.getFrameCount()) {
            throw new IOException("Missing physics or invalid BK2 span for " + directory);
        }
        List<int[]> data = new ArrayList<>();
        try (var reader = TraceFiles.openReader(csv)) {
            if (!("frame,input," + header).equals(reader.readLine())) {
                throw new IOException("Invalid Sonic CD special program CSV header: " + csv);
            }
            for (int row = 0; row < member.traceFrameCount(); row++) {
                String line = reader.readLine();
                String[] values = line == null ? new String[0] : line.split(",", -1);
                if (values.length != columns.length + 2) {
                    throw new IOException("Invalid Sonic CD special program CSV width at row " + row + ": " + csv);
                }
                if (hex(values[0], csv, row) != row
                        || hex(values[1], csv, row) != nativePad(movie.getFrame(member.bk2FrameOffset() + row))) {
                    throw new IOException("Sonic CD special program BK2 alignment error at row " + row + ": " + csv);
                }
                int[] state = new int[columns.length];
                for (int i = 0; i < state.length; i++) {
                    state[i] = hex(values[i + 2], csv, row);
                }
                data.add(state);
            }
            if (reader.readLine() != null) {
                throw new IOException("Extra rows in Sonic CD special program: " + csv);
            }
        }
        return new CdSpecialProgramReplay(member, data,
                results ? GameMode.SPECIAL_STAGE_RESULTS : GameMode.SPECIAL_STAGE, columns);
    }

    private static boolean number(JsonNode metadata, String field, int value) {
        var node = metadata.path(field);
        return node.isIntegralNumber() && node.canConvertToInt() && node.intValue() == value;
    }

    private static int hex(String value, Path csv, int row) throws IOException {
        if (!value.matches("[0-9a-fA-F]{1,8}")) {
            throw new IOException("Invalid hexadecimal observation at row " + row + ": " + csv);
        }
        return Integer.parseUnsignedInt(value, 16);
    }

    private static int nativePad(Bk2FrameInput input) {
        int actions = input.p1ActionMask();
        return (input.p1InputMask() & 0x0F) | ((actions & 1) << 6) | ((actions & 2) << 3)
                | ((actions & 4) << 3) | (input.p1StartPressed() ? 0x80 : 0);
    }

    public GameMode mode() { return mode; }
    public int movieOffset() { return member.bk2FrameOffset(); }
    public boolean isComplete() { return cursor == observations.size(); }

    String compareNext(CdSpecialStageSession stage, CdSpecialStageResults results) {
        int actualStage;
        int actualFrame;
        int[] actual;
        if (mode == GameMode.SPECIAL_STAGE && stage != null) {
            var state = stage.stage();
            var sonic = state.sonic();
            actualStage = state.stageId();
            actualFrame = stage.frameCount();
            actual = new int[] { sonic.x(), sonic.y(), sonic.z(), sonic.xVelocity(), sonic.yVelocity(),
                    sonic.routine(), sonic.flags(), sonic.anim(), sonic.mappingFrame(), state.timerFraction() };
        } else if (mode == GameMode.SPECIAL_STAGE_RESULTS && results != null) {
            var result = results.result();
            actualStage = result.stageId();
            actualFrame = results.frameCount();
            actual = new int[] { results.score(), results.lives(), results.ringBonus(), results.timeBonus(),
                    results.extraLives(), result.timeStones(), result.nextStageId(), results.isComplete() ? 1 : 0 };
        } else {
            throw new IllegalStateException("Missing production " + mode + " at BK2 row " + (movieOffset() + cursor));
        }
        String location = mode + " at BK2 row " + (movieOffset() + cursor);
        if (actualStage != member.specialStageIndex() || actualFrame != cursor + 1) {
            throw new IllegalStateException(location + " expected stage " + member.specialStageIndex()
                    + " frame " + (cursor + 1) + ", got stage " + actualStage + " frame " + actualFrame);
        }
        int[] expected = observations.get(cursor++);
        for (int i = 0; i < expected.length; i++) {
            if (actual[i] != expected[i]) {
                return "%s %s expected 0x%X, actual 0x%X".formatted(location, columns[i], expected[i], actual[i]);
            }
        }
        return null;
    }
}
