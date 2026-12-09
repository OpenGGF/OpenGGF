package com.openggf.trace.timing;

import com.openggf.serialization.EngineMappers;

import static com.openggf.trace.timing.StrictTimingFields.*;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.JsonParser;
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

/** Physical admission for a prepared SPMM results continuation. */
public final class SpecialResultsSetupTimingPort {
    private static final String FILE = "special_results_setup_timing.jsonl";
    private static final String LAG = "results_setup_lag";
    private static final String END = "results_setup_end";
    private static final Set<String> FIELDS =
            Set.of("event", "raw_frame", "setup_ordinal", "submission_fingerprint", "handler");
    private static final ObjectMapper JSON = EngineMappers.json()
            .enable(JsonParser.Feature.STRICT_DUPLICATE_DETECTION)
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);

    /** Manifest coordinates bound validation. They supply no readiness. */
    public record Gap(int start, int firstResultsRow) { }
    public record Setup(List<Integer> lagRows, int endRow, String fingerprint) { }

    private final List<Setup> setups;
    private int ordinal;
    private int nextLag;
    private int row = -1;

    private SpecialResultsSetupTimingPort(List<Setup> setups) {
        this.setups = List.copyOf(setups);
    }

    public static SpecialResultsSetupTimingPort load(Path directory, List<Gap> gaps, boolean runRoot)
            throws IOException {
        Path plain = directory.resolve(FILE);
        Path gzip = directory.resolve(FILE + ".gz");
        if (Files.isRegularFile(plain) && Files.isRegularFile(gzip)) {
            throw rejected(plain, "found both plain and gzip payloads");
        }
        Path path = Files.isRegularFile(gzip) ? gzip : plain;
        if (!Files.isRegularFile(path)) return new SpecialResultsSetupTimingPort(List.of());
        if (!runRoot) throw rejected(path, "results setup timing requires a Sonic CD run root");
        String content = decodeUtf8(path, FILE);
        if (!content.endsWith("\n") || content.indexOf('\r') >= 0) {
            throw rejected(path, FILE + " must use LF-terminated UTF-8 lines");
        }
        List<Setup> setups = new ArrayList<>();
        List<Integer> lags = new ArrayList<>();
        String identity = null;
        String[] lines = content.split("\n", -1);
        for (int index = 0; index < lines.length - 1; index++) {
            int line = index + 1;
            var event = parse(path, line, lines[index]);
            var name = requireText(path, line, event, "event", null);
            String handler = switch (name) {
                case LAG -> "vint_lag";
                case END -> "vint_results";
                default -> "";
            };
            if (handler.isEmpty() || !handler.equals(event.path("handler").textValue())) {
                throw invalid(path, line, "has invalid handler for its event");
            }
            if (requireInt(path, line, event, "setup_ordinal") != setups.size() || setups.size() >= gaps.size()) {
                throw invalid(path, line, "has invalid setup ordinal");
            }
            var gap = gaps.get(setups.size());
            int row = requireInt(path, line, event, "raw_frame");
            if (row < gap.start() || row >= gap.firstResultsRow()) {
                throw invalid(path, line, "is outside the results setup gap");
            }
            String fingerprint = event.path("submission_fingerprint").textValue();
            if (fingerprint == null || !fingerprint.matches("sha256:[0-9a-f]{64}")
                    || identity != null && !identity.equals(fingerprint)) {
                throw invalid(path, line, "has inconsistent results setup identity");
            }
            identity = fingerprint;
            if (name.equals(END)) {
                if (row != gap.firstResultsRow() - 1 || !lags.isEmpty() && lags.getLast() != row) {
                    throw invalid(path, line, "results setup end must follow its last lag and precede first service");
                }
                setups.add(new Setup(List.copyOf(lags), row, identity));
                lags.clear();
                identity = null;
            } else {
                if (!lags.isEmpty() && row != lags.getLast() + 1) {
                    throw invalid(path, line, "setup lag rows must be consecutive and ordered");
                }
                lags.add(row);
            }
        }
        if (gaps.isEmpty() || setups.size() != gaps.size()) throw rejected(path, "missing observed results setup end");
        return new SpecialResultsSetupTimingPort(setups);
    }

    private static JsonNode parse(Path path, int number, String line) throws IOException {
        JsonNode event;
        try {
            event = JSON.readTree(line);
        } catch (JsonProcessingException invalid) {
            throw invalid(path, number, "malformed JSON or duplicate field");
        }
        Set<String> fields = new HashSet<>();
        if (event != null) event.fieldNames().forEachRemaining(fields::add);
        if (!line.equals(line.strip()) || !fields.equals(FIELDS)) {
            throw invalid(path, number, "has unknown or missing field");
        }
        return event;
    }

    private static IOException invalid(Path path, int line, String detail) {
        return rejected(path, "line " + line + " " + detail);
    }

    public List<Setup> setups() { return setups; }

    public void validateDiscIdentity(String fingerprint) throws IOException {
        if (setups.stream().anyMatch(setup -> !setup.fingerprint().equals(fingerprint))) {
            throw new IOException("Recorded results setup has no matching resident disc operation");
        }
    }

    public void beginResultsSetupRow(int physicalRow) { row = physicalRow; }

    public boolean admitResultsSetup(int submittedOrdinal, String fingerprint) {
        if (setups.isEmpty()) return true;
        if (submittedOrdinal != ordinal || ordinal >= setups.size()
                || !setups.get(ordinal).fingerprint().equals(fingerprint)) {
            throw new IllegalStateException("Unmatched SPMM results setup at BK2 row " + row);
        }
        var setup = setups.get(ordinal);
        if (nextLag < setup.lagRows().size() && setup.lagRows().get(nextLag) == row) {
            nextLag++;
            return false;
        }
        if (nextLag == setup.lagRows().size() && row == setup.endRow() + 1) {
            ordinal++;
            nextLag = 0;
            return true;
        }
        throw new IllegalStateException("Missing matching SPMM results setup lag or first service at BK2 row " + row);
    }

    public void verifyResultsSetupRow() {
        if (ordinal >= setups.size()) return;
        var setup = setups.get(ordinal);
        if (nextLag < setup.lagRows().size() && setup.lagRows().get(nextLag) <= row || setup.endRow() < row) {
            throw new IllegalStateException("Unconsumed SPMM results setup timing at BK2 row " + row);
        }
    }

    public void verifyResultsSetupsComplete() {
        if (ordinal != setups.size()) throw new IllegalStateException("Unconsumed SPMM results setups");
    }
}
