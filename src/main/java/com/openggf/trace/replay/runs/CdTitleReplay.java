package com.openggf.trace.replay.runs;

import com.openggf.serialization.EngineMappers;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.openggf.trace.TraceFiles;
import com.openggf.trace.TraceRunManifest;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Read-only comparison for the physical TITLEM service observations. */
final class CdTitleReplay {
    private static final ObjectMapper JSON = EngineMappers.json().enable(JsonParser.Feature.STRICT_DUPLICATE_DETECTION);
    private static final String HEADER = "frame,vint_counter,vint_routine";

    private record Observation(int counter, int routine) { }

    private final int offset;
    private final List<Observation> observations;

    private CdTitleReplay(int offset, List<Observation> observations) {
        this.offset = offset;
        this.observations = List.copyOf(observations);
    }

    static CdTitleReplay load(Path directory, TraceRunManifest.Segment title, String movieName, String movieHash)
            throws IOException {
        var metadata = JSON.readTree(directory.resolve("metadata.json").toFile());
        if (!metadata.path("trace_schema").isInt() || metadata.path("trace_schema").intValue() != 5
                || !"scd".equals(metadata.path("game").textValue())
                || !"scd_title".equals(metadata.path("trace_profile").textValue())
                || !movieName.equals(metadata.path("source_bk2").textValue())
                || !movieHash.equals(metadata.path("source_bk2_sha256").textValue())
                || !metadata.path("bk2_frame_offset").isInt()
                || metadata.path("bk2_frame_offset").intValue() != title.bk2FrameOffset()
                || !metadata.path("trace_frame_count").isInt()
                || metadata.path("trace_frame_count").intValue() != title.traceFrameCount()) {
            throw new IOException("Sonic CD title metadata disagrees with the movie or manifest");
        }
        Path path = TraceFiles.resolve(directory, "physics.csv");
        if (path == null) throw new IOException("Missing Sonic CD title observations");
        List<Observation> rows = new ArrayList<>();
        try (var reader = TraceFiles.openReader(path)) {
            if (!HEADER.equals(reader.readLine())) throw new IOException("Invalid Sonic CD title observation header");
            for (String line; (line = reader.readLine()) != null; ) {
                String[] cells = line.split(",", -1);
                if (cells.length != 3 || rows.size() >= title.traceFrameCount()
                        || !cells[0].equals(Integer.toString(rows.size()))) {
                    throw new IOException("Invalid Sonic CD title observation row " + rows.size());
                }
                try {
                    int counter = Integer.parseInt(cells[1]);
                    int routine = Integer.parseInt(cells[2]);
                    if (counter < 0 || counter > 0xFFFF || routine < -1 || routine > 5) {
                        throw new IOException("Invalid Sonic CD title observation at row " + rows.size());
                    }
                    rows.add(new Observation(counter, routine));
                } catch (NumberFormatException invalid) {
                    throw new IOException("Invalid Sonic CD title observation at row " + rows.size(), invalid);
                }
            }
        }
        if (rows.size() != title.traceFrameCount()) throw new IOException("Incomplete Sonic CD title observations");
        return new CdTitleReplay(title.bk2FrameOffset(), rows);
    }

    int movieOffset() { return offset; }

    String compare(int bk2Row, long counter, int routine) {
        Observation expected = observations.get(bk2Row - offset);
        if (expected.counter() != counter || expected.routine() != routine) {
            return "TITLEM at BK2 row %d vint_counter expected %d actual %d; vint_routine expected %d actual %d"
                    .formatted(bk2Row, expected.counter(), counter, expected.routine(), routine);
        }
        return null;
    }
}
