package com.openggf.debug.playback;

import com.openggf.control.InputActionMasks;
import com.openggf.sprites.playable.AbstractPlayableSprite;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Loads BizHawk BK2 movies (zip container + Input Log) for deterministic input playback.
 */
public final class Bk2MovieLoader {
    private static final String BK2_EXTENSION = ".bk2";
    private static final String INPUT_LOG_ENTRY = "Input Log.txt";
    private static final String HEADER_ENTRY = "Header.txt";

    /** Research tools retain their existing unrestricted profile unless a caller opts into limits. */
    public record ReadLimits(long maxHeaderBytes, long maxInputBytes, int maxLineBytes, int maxFrames) {
        public ReadLimits {
            if (maxHeaderBytes < 0 || maxInputBytes < 0 || maxLineBytes < 1 || maxFrames < 0) {
                throw new IllegalArgumentException("Invalid BK2 read limits");
            }
        }

        public static ReadLimits unrestricted() {
            return new ReadLimits(Long.MAX_VALUE, Long.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE);
        }
    }

    public Bk2Movie load(Path bk2Path) throws IOException {
        return load(bk2Path, ReadLimits.unrestricted());
    }

    public Bk2Movie load(Path bk2Path, ReadLimits limits) throws IOException {
        checkMoviePath(bk2Path, limits);
        return loadZip(bk2Path, limits);
    }

    /** Checks the same archive and input as playback without retaining or decoding the pad rows. */
    public int countFrames(Path bk2Path, ReadLimits limits) throws IOException {
        checkMoviePath(bk2Path, limits);
        try (ZipFile zip = new ZipFile(bk2Path.toFile())) {
            MovieInput input = readEntries(zip, limits);
            SystemActionCheck actions = new SystemActionCheck();
            InputLog log = input.scan(actions::accept);
            actions.finish(log.logKey(), input);
            return log.frameCount();
        }
    }

    private static void checkMoviePath(Path bk2Path, ReadLimits limits) throws IOException {
        Objects.requireNonNull(bk2Path, "bk2Path");
        Objects.requireNonNull(limits, "limits");
        String pathString = bk2Path.toString().toLowerCase(Locale.ROOT);
        if (!pathString.endsWith(BK2_EXTENSION)) {
            throw new IOException("Unsupported movie file extension (expected .bk2): " + bk2Path);
        }
        if (!Files.exists(bk2Path)) {
            throw new IOException("Movie file not found: " + bk2Path);
        }
    }

    private Bk2Movie loadZip(Path bk2Path, ReadLimits limits) throws IOException {
        try (ZipFile zip = new ZipFile(bk2Path.toFile())) {
            MovieInput input = readEntries(zip, limits);
            DecodedInput decoded;
            try (var reader = input.openReader()) {
                decoded = decodeInputLog(reader::readLine, limits.maxFrames());
            }
            return decoded.toMovie(bk2Path, input.headerMetadata());
        }
    }

    private static MovieInput readEntries(ZipFile zip, ReadLimits limits) throws IOException {
        ZipEntry inputLogEntry = Bk2Archive.findUniqueEntry(zip, INPUT_LOG_ENTRY);
        if (inputLogEntry == null) {
            throw new IOException("BK2 missing required entry: " + INPUT_LOG_ENTRY);
        }

        ZipEntry headerEntry = Bk2Archive.findUniqueEntry(zip, HEADER_ENTRY);
        Map<String, String> headerMetadata = Map.of();
        if (headerEntry != null) {
            try (var reader = new Bk2Archive.LineReader(
                    Bk2Archive.openEntry(zip, headerEntry, limits.maxHeaderBytes()),
                    limits.maxHeaderBytes(), (int) Math.min(Integer.MAX_VALUE, Math.max(1, limits.maxHeaderBytes())))) {
                headerMetadata = parseHeader(reader::readLine);
            }
        }
        return new MovieInput(zip, inputLogEntry, limits, headerMetadata);
    }

    private record MovieInput(ZipFile zip, ZipEntry inputLogEntry, ReadLimits limits, Map<String, String> headerMetadata) {
        Bk2Archive.LineReader openReader() throws IOException {
            return new Bk2Archive.LineReader(
                    Bk2Archive.openEntry(zip, inputLogEntry, limits.maxInputBytes()),
                    limits.maxInputBytes(), limits.maxLineBytes());
        }

        InputLog scan(FrameConsumer frames) throws IOException {
            try (var reader = openReader()) {
                return scanInputLog(reader::readLine, limits.maxFrames(), frames);
            }
        }
    }

    /**
     * Loads a bare BizHawk {@code Input Log.txt} (the {@code [Input]} block with
     * its {@code LogKey:} line) that is not wrapped in a BK2 zip container. The
     * frame lines use the same parser as {@link #load(Path)}, so an authored log
     * plays back exactly as a BizHawk-recorded movie would.
     */
    public Bk2Movie loadInputLog(Path inputLogPath) throws IOException {
        Objects.requireNonNull(inputLogPath, "inputLogPath");
        if (!Files.exists(inputLogPath)) {
            throw new IOException("Input log file not found: " + inputLogPath);
        }
        return parseInputLogText(inputLogPath, Files.readAllLines(inputLogPath, StandardCharsets.UTF_8));
    }

    /**
     * Loads either container: a {@code .bk2} zip or a plain input-log text file,
     * decided by the zip magic bytes rather than the extension.
     */
    public Bk2Movie loadMovieOrInputLog(Path path) throws IOException {
        Objects.requireNonNull(path, "path");
        if (!Files.exists(path)) {
            throw new IOException("Movie file not found: " + path);
        }
        return isZipFile(path) ? loadZip(path, ReadLimits.unrestricted()) : loadInputLog(path);
    }

    /** Parses in-memory input-log lines; {@code sourcePath} is diagnostic only. */
    public Bk2Movie parseInputLogText(Path sourcePath, List<String> lines) throws IOException {
        var iterator = Objects.requireNonNull(lines, "lines").iterator();
        return decodeInputLog(() -> iterator.hasNext() ? iterator.next() : null, Integer.MAX_VALUE)
                .toMovie(sourcePath, Map.of());
    }

    private static boolean isZipFile(Path path) throws IOException {
        try (InputStream in = Files.newInputStream(path)) {
            int first = in.read();
            int second = in.read();
            return first == 'P' && second == 'K';
        }
    }

    private static Map<String, String> parseHeader(LineSource lines) throws IOException {
        Map<String, String> metadata = new HashMap<>();
        String line;
        while ((line = lines.readLine()) != null) {
            String trimmed = stripBom(line).trim();
            if (trimmed.isEmpty() || trimmed.startsWith("[")) {
                continue;
            }
            // BizHawk writes "Key value" (first whitespace); OpenGGF recordings wrote "Key: value".
            int space = indexOfWhitespace(trimmed);
            int colon = trimmed.indexOf(':');
            int sep = colon > 0 && (space < 0 || colon < space) ? colon : space;
            if (sep <= 0 || sep >= trimmed.length() - 1) {
                continue;
            }
            String key = trimmed.substring(0, sep).trim();
            String value = trimmed.substring(sep + 1).trim();
            if (!key.isEmpty()) {
                metadata.put(key, value);
            }
        }
        return metadata;
    }

    private static int indexOfWhitespace(String text) {
        for (int i = 0; i < text.length(); i++) {
            if (Character.isWhitespace(text.charAt(i))) return i;
        }
        return -1;
    }

    @FunctionalInterface
    private interface LineSource { String readLine() throws IOException; }

    @FunctionalInterface
    private interface FrameConsumer { void accept(int index, String line, String logKey); }

    private static InputLog scanInputLog(LineSource lines, int maxFrames, FrameConsumer frames) throws IOException {
        String logKey = null;
        String firstFrame = null;
        int frameCount = 0;
        boolean inInputBlock = false;
        // Track the 1-based line number of the first frame data line so that
        // frame indices match BizHawk's display (which uses 1-based file line numbers).
        int firstFrameLineNumber = -1;
        int lineNumber = 0;

        String line;
        while ((line = lines.readLine()) != null) {
            lineNumber++;
            String stripped = stripBom(line);
            String trimmed = stripped.trim();
            if (trimmed.startsWith("LogKey:")) {
                logKey = trimmed.substring("LogKey:".length()).trim();
            }
            if ("[Input]".equalsIgnoreCase(trimmed)) {
                inInputBlock = true;
                continue;
            }
            if ("[/Input]".equalsIgnoreCase(trimmed)) {
                inInputBlock = false;
                continue;
            }
            if (!inInputBlock) {
                continue;
            }
            if (trimmed.isEmpty() || trimmed.startsWith(";") || trimmed.startsWith("//")) {
                continue;
            }
            if (trimmed.startsWith("LogKey:")) {
                continue;
            }
            if (firstFrameLineNumber < 0) {
                firstFrameLineNumber = lineNumber;
                firstFrame = trimmed;
            }
            if (frameCount == maxFrames) throw new IOException("BK2 input exceeds frame limit");
            frames.accept(frameCount, trimmed, logKey);
            frameCount++;
        }

        if (logKey == null || logKey.isBlank()) {
            throw new IOException("BK2 Input Log missing LogKey");
        }
        if (firstFrame == null) {
            throw new IOException("BK2 Input Log contains no frame lines");
        }

        List<String> logKeyFields = splitFields(logKey);
        List<String> firstFrameFields = splitFields(firstFrame);
        FrameBindings p1Bindings = resolveBindings(logKeyFields, firstFrameFields, Lane.P1);
        if (p1Bindings.bindings().isEmpty()) {
            throw new IOException("Unable to resolve P1 Genesis bindings from LogKey");
        }
        // P2 bindings are optional — older single-controller BK2s won't carry P2 fields.
        FrameBindings p2Bindings = resolveBindings(logKeyFields, firstFrameFields, Lane.P2);
        return new InputLog(logKey, frameCount, Math.max(1, firstFrameLineNumber), p1Bindings, p2Bindings);
    }

    // The final LogKey can follow the rows. Keep just the first string of each run
    // and mark repeated frame indexes until the scanner resolves both pad bindings.
    private static DecodedInput decodeInputLog(LineSource lines, int maxFrames) throws IOException {
        List<String> runs = new ArrayList<>();
        BitSet repeated = new BitSet();
        InputLog log = scanInputLog(lines, maxFrames, (index, line, key) -> {
            if (index > 0 && line.equals(runs.getLast())) {
                repeated.set(index);
            } else {
                runs.add(line);
            }
        });
        Bk2FrameInput[] frames = new Bk2FrameInput[log.frameCount()];
        int i = 0;
        for (String raw : runs) {
            List<String> fields = splitFields(raw);

            ParsedLane p1 = parseLane(log.p1Bindings(), fields);
            ParsedLane p2 = parseLane(log.p2Bindings(), fields);

            // A held input can span hundreds of rows. The row text, both pads
            // and the system buttons stay the same, but each frame has its own index.
            do {
                frames[i] = new Bk2FrameInput(
                        i,
                        p1.inputMask(), p1.actionMask(), p1.startPressed(),
                        p2.inputMask(), p2.actionMask(), p2.startPressed(),
                        raw);
                i++;
            } while (repeated.get(i));
        }

        return new DecodedInput(log.logKey(), List.of(frames), log.firstFrameLineNumber());
    }

    // Only Reset/Power impose per-row constraints. Playback checks them after the entire log
    // and both pad bindings. Preserve that error order even if another LogKey follows the rows.
    private static final class SystemActionCheck {
        private String firstKey;
        private Bk2SystemActions.Decoder decoder;
        private IllegalArgumentException failure;

        void accept(int index, String line, String logKey) {
            if (index == 0 && logKey != null) {
                firstKey = logKey;
                decoder = Bk2SystemActions.decoder(logKey);
            }
            if (decoder != null && failure == null) {
                try {
                    decoder.read(index, line);
                } catch (IllegalArgumentException invalid) {
                    failure = invalid;
                }
            }
        }

        void finish(String finalKey, MovieInput input) throws IOException {
            if (finalKey.equals(firstKey)) {
                if (failure != null) throw failure;
                return;
            }
            // A late key applies to every row. Only reread the same bounded entry if it
            // introduces system fields that couldn't be checked on the first pass.
            var finalDecoder = Bk2SystemActions.decoder(finalKey);
            if (finalDecoder.hasBindings()) {
                input.scan((index, line, key) -> finalDecoder.read(index, line));
            }
        }
    }

    /**
     * Resolves a single controller-lane's bindings into mask/action-mask/start.
     * Returns zero/false fields if the lane has no resolved bindings (older
     * single-controller BK2s).
     */
    private static ParsedLane parseLane(FrameBindings bindings, List<String> fields) {
        if (bindings == null || bindings.bindings().isEmpty()) {
            return ParsedLane.EMPTY;
        }
        int actionMask = 0;
        if (isPressed(bindings.bindings().get(Button.A), fields)) actionMask |= InputActionMasks.ACTION_A;
        if (isPressed(bindings.bindings().get(Button.B), fields)) actionMask |= InputActionMasks.ACTION_B;
        if (isPressed(bindings.bindings().get(Button.C), fields)) actionMask |= InputActionMasks.ACTION_C;
        if (isPressed(bindings.bindings().get(Button.X), fields)) actionMask |= InputActionMasks.ACTION_X;
        if (isPressed(bindings.bindings().get(Button.Y), fields)) actionMask |= InputActionMasks.ACTION_Y;
        if (isPressed(bindings.bindings().get(Button.Z), fields)) actionMask |= InputActionMasks.ACTION_Z;

        int mask = 0;
        if (isPressed(bindings.bindings().get(Button.UP), fields)) {
            mask |= AbstractPlayableSprite.INPUT_UP;
        }
        if (isPressed(bindings.bindings().get(Button.DOWN), fields)) {
            mask |= AbstractPlayableSprite.INPUT_DOWN;
        }
        if (isPressed(bindings.bindings().get(Button.LEFT), fields)) {
            mask |= AbstractPlayableSprite.INPUT_LEFT;
        }
        if (isPressed(bindings.bindings().get(Button.RIGHT), fields)) {
            mask |= AbstractPlayableSprite.INPUT_RIGHT;
        }
        boolean startPressed = isPressed(bindings.bindings().get(Button.START), fields);
        return new ParsedLane(RecordedInputSnapshots.gameplayMask(mask, actionMask), actionMask, startPressed);
    }

    private static FrameBindings resolveBindings(List<String> logKeyFields, List<String> firstFrameFields, Lane lane) {
        EnumMap<Button, FieldBinding> map = new EnumMap<>(Button.class);

        resolveHashGroupedBindings(logKeyFields, firstFrameFields, map, lane);
        if (hasDirectionMapping(map)) {
            return new FrameBindings(map);
        }

        // Direct field-by-field mapping is only valid when line/token arity matches.
        if (Math.abs(logKeyFields.size() - firstFrameFields.size()) <= 2) {
            for (int i = 0; i < logKeyFields.size(); i++) {
                putButtonBinding(map, logKeyFields.get(i), FieldBinding.field(i), lane);
            }
        }

        if (hasDirectionMapping(map)) {
            return new FrameBindings(map);
        }

        // P2 has no fallback for unlabelled grouped/single tokens — without an
        // explicit "P2" label we can't tell which lane owns it. Return empty so
        // callers see no P2 bindings.
        if (lane == Lane.P2) {
            return new FrameBindings(map);
        }

        int groupedFieldIndex = -1;
        String groupedToken = "";
        for (int i = 0; i < logKeyFields.size(); i++) {
            String raw = logKeyFields.get(i).trim().toUpperCase(Locale.ROOT);
            if (raw.length() >= 8 && raw.indexOf('U') >= 0 && raw.indexOf('D') >= 0
                    && raw.indexOf('L') >= 0 && raw.indexOf('R') >= 0) {
                groupedFieldIndex = i;
                groupedToken = raw;
                break;
            }
        }

        if (groupedFieldIndex >= 0) {
            bindGroupedToken(map, groupedFieldIndex, groupedToken);
            return new FrameBindings(map);
        }

        int fallbackIndex = -1;
        for (int i = 0; i < firstFrameFields.size(); i++) {
            String token = firstFrameFields.get(i);
            if (token.length() >= 8) {
                fallbackIndex = i;
                break;
            }
        }
        if (fallbackIndex >= 0) {
            map.put(Button.UP, FieldBinding.charAt(fallbackIndex, 0));
            map.put(Button.DOWN, FieldBinding.charAt(fallbackIndex, 1));
            map.put(Button.LEFT, FieldBinding.charAt(fallbackIndex, 2));
            map.put(Button.RIGHT, FieldBinding.charAt(fallbackIndex, 3));
            map.put(Button.START, FieldBinding.charAt(fallbackIndex, 4));
            map.put(Button.A, FieldBinding.charAt(fallbackIndex, 5));
            map.put(Button.B, FieldBinding.charAt(fallbackIndex, 6));
            map.put(Button.C, FieldBinding.charAt(fallbackIndex, 7));
        }

        return new FrameBindings(map);
    }

    private static void resolveHashGroupedBindings(List<String> logKeyFields, List<String> firstFrameFields,
            EnumMap<Button, FieldBinding> map, Lane lane) {
        List<GroupDescriptor> groups = buildHashGroups(logKeyFields);
        if (groups.isEmpty()) {
            return;
        }
        int[] dataIndices = middleFieldIndices(firstFrameFields);
        if (dataIndices.length != groups.size()) {
            return;
        }
        for (int groupIndex = 0; groupIndex < groups.size(); groupIndex++) {
            GroupDescriptor group = groups.get(groupIndex);
            int fieldIndex = dataIndices[groupIndex];
            for (int charIndex = 0; charIndex < group.tokens().size(); charIndex++) {
                putButtonBinding(map, group.tokens().get(charIndex), FieldBinding.charAt(fieldIndex, charIndex), lane);
            }
        }
    }

    private static List<GroupDescriptor> buildHashGroups(List<String> logKeyFields) {
        List<GroupDescriptor> groups = new ArrayList<>();
        List<String> current = null;
        for (String raw : logKeyFields) {
            String trimmed = raw.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            boolean startsGroup = trimmed.startsWith("#");
            String token = startsGroup ? trimmed.substring(1).trim() : trimmed;
            if (token.isEmpty()) {
                continue;
            }
            if (startsGroup || current == null) {
                current = new ArrayList<>();
                groups.add(new GroupDescriptor(current));
            }
            current.add(token);
        }
        return groups;
    }

    private static int[] middleFieldIndices(List<String> fields) {
        if (fields.size() <= 2) {
            return new int[0];
        }
        int[] indices = new int[fields.size() - 2];
        int out = 0;
        for (int i = 1; i < fields.size() - 1; i++) {
            indices[out++] = i;
        }
        return indices;
    }

    private static void putButtonBinding(EnumMap<Button, FieldBinding> map, String rawToken, FieldBinding binding,
            Lane lane) {
        String token = normalize(rawToken);
        if (token.isEmpty()) {
            return;
        }
        boolean p1Scoped = token.contains("p1");
        boolean p2Scoped = token.contains("p2");
        // Lane filter:
        //   - When asked for P1 bindings, skip tokens explicitly tagged "p2".
        //   - When asked for P2 bindings, ONLY accept tokens explicitly tagged "p2".
        //     (Unscoped tokens — e.g. plain "Up" — implicitly belong to P1.)
        if (lane == Lane.P1) {
            if (p2Scoped) {
                return;
            }
        } else { // Lane.P2
            if (!p2Scoped) {
                return;
            }
        }
        boolean laneAccepts = (lane == Lane.P1)
                ? (p1Scoped || !containsLanePrefix(token))
                : p2Scoped;
        String leaf = token;
        int lastSpace = token.lastIndexOf(' ');
        if (lastSpace >= 0 && lastSpace < token.length() - 1) {
            leaf = token.substring(lastSpace + 1);
        }
        if (!laneAccepts) {
            return;
        }
        switch (leaf) {
            case "up" -> map.putIfAbsent(Button.UP, binding);
            case "down" -> map.putIfAbsent(Button.DOWN, binding);
            case "left" -> map.putIfAbsent(Button.LEFT, binding);
            case "right" -> map.putIfAbsent(Button.RIGHT, binding);
            case "a" -> map.putIfAbsent(Button.A, binding);
            case "b" -> map.putIfAbsent(Button.B, binding);
            case "c" -> map.putIfAbsent(Button.C, binding);
            case "x" -> map.putIfAbsent(Button.X, binding);
            case "y" -> map.putIfAbsent(Button.Y, binding);
            case "z" -> map.putIfAbsent(Button.Z, binding);
            case "start" -> map.putIfAbsent(Button.START, binding);
            default -> {
                // Not a recognised Genesis-pad button leaf; ignore.
            }
        }
    }

    private static void bindGroupedToken(EnumMap<Button, FieldBinding> map, int fieldIndex, String groupedToken) {
        putCharBindingIfFound(map, Button.UP, fieldIndex, groupedToken.indexOf('U'));
        putCharBindingIfFound(map, Button.DOWN, fieldIndex, groupedToken.indexOf('D'));
        putCharBindingIfFound(map, Button.LEFT, fieldIndex, groupedToken.indexOf('L'));
        putCharBindingIfFound(map, Button.RIGHT, fieldIndex, groupedToken.indexOf('R'));
        putCharBindingIfFound(map, Button.START, fieldIndex, groupedToken.indexOf('S'));
        putCharBindingIfFound(map, Button.A, fieldIndex, groupedToken.indexOf('A'));
        putCharBindingIfFound(map, Button.B, fieldIndex, groupedToken.indexOf('B'));
        putCharBindingIfFound(map, Button.C, fieldIndex, groupedToken.indexOf('C'));
        putCharBindingIfFound(map, Button.X, fieldIndex, groupedToken.indexOf('X'));
        putCharBindingIfFound(map, Button.Y, fieldIndex, groupedToken.indexOf('Y'));
        putCharBindingIfFound(map, Button.Z, fieldIndex, groupedToken.indexOf('Z'));
    }

    private static void putCharBindingIfFound(EnumMap<Button, FieldBinding> map, Button button, int fieldIndex,
            int charIndex) {
        if (charIndex >= 0) {
            map.putIfAbsent(button, FieldBinding.charAt(fieldIndex, charIndex));
        }
    }

    private static boolean hasDirectionMapping(EnumMap<Button, FieldBinding> map) {
        return map.containsKey(Button.UP)
                || map.containsKey(Button.DOWN)
                || map.containsKey(Button.LEFT)
                || map.containsKey(Button.RIGHT);
    }

    private static boolean containsLanePrefix(String token) {
        return token.contains("p1") || token.contains("p2");
    }

    private static boolean isPressed(FieldBinding binding, List<String> fields) {
        if (binding == null || binding.fieldIndex() < 0 || binding.fieldIndex() >= fields.size()) {
            return false;
        }
        String token = fields.get(binding.fieldIndex()).trim();
        if (token.isEmpty()) {
            return false;
        }
        if (binding.charIndex() >= 0) {
            return binding.charIndex() < token.length() && token.charAt(binding.charIndex()) != '.';
        }
        for (int i = 0; i < token.length(); i++) {
            if (token.charAt(i) != '.') {
                return true;
            }
        }
        return false;
    }

    private static List<String> splitFields(String line) {
        return Arrays.asList(stripBom(line).split("\\|", -1));
    }

    private static String normalize(String value) {
        return value.toLowerCase(Locale.ROOT).replace('_', ' ').trim();
    }

    private static String stripBom(String value) {
        if (value != null && !value.isEmpty() && value.charAt(0) == '\uFEFF') {
            return value.substring(1);
        }
        return value;
    }

    private enum Button {
        UP, DOWN, LEFT, RIGHT, START, A, B, C, X, Y, Z
    }

    /** Which controller-lane to resolve bindings for. */
    private enum Lane {
        P1, P2
    }

    /** Parsed per-lane input fields for a single frame. */
    private record ParsedLane(int inputMask, int actionMask, boolean startPressed) {
        static final ParsedLane EMPTY = new ParsedLane(0, 0, false);
    }

    private record FieldBinding(int fieldIndex, int charIndex) {
        private static FieldBinding field(int fieldIndex) {
            return new FieldBinding(fieldIndex, -1);
        }

        private static FieldBinding charAt(int fieldIndex, int charIndex) {
            return new FieldBinding(fieldIndex, charIndex);
        }
    }

    private record FrameBindings(EnumMap<Button, FieldBinding> bindings) {
    }

    private record InputLog(String logKey, int frameCount, int firstFrameLineNumber,
                            FrameBindings p1Bindings, FrameBindings p2Bindings) {
    }

    private record DecodedInput(String logKey, List<Bk2FrameInput> frames, int firstFrameLineNumber) {
        Bk2Movie toMovie(Path path, Map<String, String> header) {
            return new Bk2Movie(path, logKey, header, frames, firstFrameLineNumber);
        }
    }

    private record GroupDescriptor(List<String> tokens) {
    }
}
