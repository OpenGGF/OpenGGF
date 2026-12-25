package com.openggf.trace.timing;

import com.openggf.serialization.EngineMappers;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static com.openggf.trace.timing.StrictTimingFields.decodeUtf8;
import static com.openggf.trace.timing.StrictTimingFields.rejected;
import static com.openggf.trace.timing.StrictTimingFields.requireInt;

/** Physical lag admission for an already-prepared TITLEM member. */
public final class CdTitleLagTimingPort {
    private static final String FILE = "title_lag_timing.jsonl";
    private static final ObjectMapper JSON = EngineMappers.json()
            .enable(JsonParser.Feature.STRICT_DUPLICATE_DETECTION)
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);
    private final List<Integer> rows;
    private int next;

    private CdTitleLagTimingPort(List<Integer> rows) {
        this.rows = List.copyOf(rows);
    }

    public static CdTitleLagTimingPort load(Path directory, int count, boolean titleMember) throws IOException {
        Path plain = directory.resolve(FILE);
        Path gzip = directory.resolve(FILE + ".gz");
        boolean hasPlain = Files.isRegularFile(plain);
        boolean hasGzip = Files.isRegularFile(gzip);
        Path path = hasGzip ? gzip : plain;
        if (hasPlain && hasGzip) throw rejected(path, "found both plain and gzip payloads");
        if (!titleMember && (hasPlain || hasGzip)) throw rejected(path, "title lag requires a Sonic CD title member");
        if (!titleMember) return new CdTitleLagTimingPort(List.of());
        if (!hasPlain && !hasGzip) throw rejected(path, "missing required title lag payload");

        String content = decodeUtf8(path, FILE);
        if (!content.isEmpty() && (!content.endsWith("\n") || content.indexOf('\r') >= 0)) {
            throw rejected(path, FILE + " must use LF-terminated UTF-8 lines");
        }
        List<Integer> rows = new ArrayList<>();
        String[] lines = content.split("\n", -1);
        int previous = 0;
        for (int index = 0; index < lines.length - 1; index++) {
            String line = lines[index];
            int number = index + 1;
            var event = JSON.readTree(line);
            if (event == null || !event.isObject() || event.size() != 3 || !line.equals(line.trim())
                    || !"title_lag".equals(event.path("event").textValue())
                    || !"vint_lag".equals(event.path("handler").textValue())) {
                throw rejected(path, "line " + number + " has invalid title lag event or handler");
            }
            int row = requireInt(path, number, event, "raw_frame");
            if (row <= 0 || row >= count - 1) {
                throw rejected(path, "line " + number + " is outside the title lag phase");
            }
            if (row <= previous) throw rejected(path, "line " + number + " raw_frame must be strictly increasing");
            rows.add(row);
            previous = row;
        }
        return new CdTitleLagTimingPort(rows);
    }

    public boolean admitTitleLag(int row, boolean titleActive) {
        if (next == rows.size() || rows.get(next) > row) return false;
        if (rows.get(next) != row || !titleActive) {
            throw new IllegalStateException("Cannot admit recorded lag at title row " + row);
        }
        next++;
        return true;
    }
}
