package com.openggf.trace.timing;

import com.openggf.serialization.EngineMappers;

import static com.openggf.trace.timing.StrictTimingFields.*;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Admits only an observed, serviced lag interrupt during an already-active entry fade. */
public final class SpecialStageFadeTimingPort {
    private static final String FILE = "special_stage_fade_timing.jsonl";
    private static final String LAG = "special_stage_fade_lag";
    private static final String END = "special_stage_fade_end";
    private static final Set<String> FIELDS = Set.of("event", "raw_frame", "handler");
    private static final ObjectMapper JSON = EngineMappers.json()
            .enable(JsonParser.Feature.STRICT_DUPLICATE_DETECTION)
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);

    private final List<Integer> lagRows;
    private int nextLag;

    private SpecialStageFadeTimingPort(List<Integer> lagRows) {
        this.lagRows = List.copyOf(lagRows);
    }

    public static SpecialStageFadeTimingPort load(Path directory, int frameCount, boolean specialMember)
            throws IOException {
        Path plain = directory.resolve(FILE);
        Path gzip = directory.resolve(FILE + ".gz");
        if (Files.isRegularFile(plain) && Files.isRegularFile(gzip)) {
            throw rejected(plain, "found both plain and gzip payloads");
        }
        Path path = Files.isRegularFile(gzip) ? gzip : plain;
        if (!Files.isRegularFile(path)) return new SpecialStageFadeTimingPort(List.of());
        if (!specialMember) throw rejected(path, "fade timing is declared only for Sonic CD special-stage members");
        String content = decodeUtf8(path, FILE);
        if (!content.isEmpty() && (!content.endsWith("\n") || content.indexOf('\r') >= 0)) {
            throw rejected(path, FILE + " must use LF-terminated UTF-8 lines");
        }

        List<Integer> rows = new ArrayList<>();
        String[] lines = content.split("\n", -1);
        int previous = 0;
        boolean ended = false;
        for (int index = 0; index < lines.length - 1; index++) {
            String line = lines[index];
            int number = index + 1;
            JsonNode event = parse(path, number, line);
            String name = requireText(path, number, event, "event", null);
            String handler = switch (name) {
                case LAG -> "vint_lag";
                case END -> "vint_copy_stage1_1";
                default -> throw lineError(path, number, "has invalid event");
            };
            if (!handler.equals(event.path("handler").textValue())) {
                throw lineError(path, number, "has invalid handler for its event");
            }
            int row = requireInt(path, number, event, "raw_frame");
            boolean finalVSync = name.equals(END);
            // Start's first VSync plus the three eight-step channels (Main.asm:162-166,2493-2521).
            if (ended || row <= 0 || row >= frameCount || (finalVSync && row < 24)) {
                throw lineError(path, number, "is outside the entry fade");
            }
            if (row <= previous) throw lineError(path, number, "raw_frame must be strictly increasing");
            if (!finalVSync) rows.add(row);
            previous = row;
            ended = finalVSync;
        }
        if (!ended) throw rejected(path, "missing observed fade end");
        return new SpecialStageFadeTimingPort(rows);
    }

    private static JsonNode parse(Path path, int number, String line) throws IOException {
        if (line.isEmpty() || !line.equals(line.trim())) {
            throw lineError(path, number, "must be one compact JSON event");
        }
        JsonNode node;
        try {
            node = JSON.readTree(line);
        } catch (JsonProcessingException invalid) {
            throw lineError(path, number, "malformed JSON or duplicate field");
        }
        Set<String> fields = new HashSet<>();
        if (node != null) node.fieldNames().forEachRemaining(fields::add);
        if (!fields.equals(FIELDS)) throw lineError(path, number, "has unknown or missing field");
        return node;
    }

    private static IOException lineError(Path path, int number, String message) {
        return rejected(path, "line " + number + " " + message);
    }

    public boolean admitSpecialStageFadeLag(int row, boolean fadeActive) {
        if (nextLag == lagRows.size() || lagRows.get(nextLag) > row) return false;
        if (lagRows.get(nextLag) < row || !fadeActive) {
            throw new IllegalStateException("Cannot admit recorded lag at special-stage fade row " + row
                    + ", next event is at " + lagRows.get(nextLag));
        }
        nextLag++;
        return true;
    }
}
