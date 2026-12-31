package com.openggf.route;

import com.openggf.control.InputActionMasks;
import com.openggf.debug.playback.RecordedInputSnapshots;
import com.openggf.game.recording.RecordedFrameInput;
import com.openggf.game.recording.UserRecordingWriter;
import com.openggf.sprites.playable.AbstractPlayableSprite;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.IntSupplier;
import java.util.regex.Pattern;

/**
 * Compiles a compact, human-writable input script into BizHawk input-log frames.
 *
 * <p>Purpose: let an agent (or a person) author a Genesis controller sequence in a
 * few lines and get a real {@code Input Log.txt} back, so the same
 * {@code Bk2MovieLoader} that replays recorded movies also drives authored
 * gameplay captures. Originating task: the FBZ2 {@code $1DC0} squeeze capture
 * (2026-09-13); see {@code GameplayCaptureTool}.
 *
 * <p>Grammar, one instruction per line or separated by {@code ;}:
 * <pre>
 *   # comment
 *   60 R              hold Right for 60 frames
 *   30 D+R            hold Down and Right for 30 frames (separators: + or spaces)
 *   1 A               press A (jump) for one frame
 *   10 -              neutral for 10 frames ('-' or '.')
 *   4 R / L           P1 holds Right, P2 holds Left
 *   repeat 3          block repeated 3 times; nestable
 *     1 A
 *     1 -
 *   end
 *   repeat 2 { 1 A ; 1 - }   inline form
 * </pre>
 * Button tokens are case-insensitive: {@code U D L R A B C X Y Z S} or the words
 * {@code up down left right a b c x y z start jump} ({@code jump} is {@code A}).
 * Every frame line is a held state, exactly as BizHawk records it; a tap is a
 * one-frame press followed by a release.
 */
public final class InputScriptCompiler {

    private static final Pattern NEWLINE = Pattern.compile("\\r?\\n");
    // The same ASCII separators as \s in the script grammar.
    private static final String WHITESPACE = " \t\n\u000B\f\r";
    private static final String BUTTON_SEPARATORS = "+" + WHITESPACE;

    private InputScriptCompiler() {
    }

    /** Compiles script text into per-frame held states, frame indices starting at zero. */
    public static List<RecordedFrameInput> compile(String script) {
        List<Instruction> instructions = new ArrayList<>();
        parse(script, instructions::size, instructions::add, (from, count) -> {
            var body = instructions.subList(from, instructions.size());
            var repeat = new Repeat(count, List.copyOf(body));
            body.clear();
            instructions.add(repeat);
        });
        List<RecordedFrameInput> frames = new ArrayList<>();
        expand(instructions, frames);
        return frames;
    }

    /** Accept the same holds directly into a bounded tape, without an instruction tree or frame list. */
    static InputTape compileTape(String script) {
        var rows = new InputTape.Runs();
        parse(script, rows::size, hold -> rows.hold(hold.frames(), hold.row()), rows::repeat);
        return rows.finish();
    }

    /** A repeat covers the output since its opening, measured in instructions or packed rows. */
    private static void parse(String script, IntSupplier position, Consumer<Hold> hold, Repeater repeat) {
        Objects.requireNonNull(script, "script");
        record Block(int from, int count) {}
        Deque<Block> blocks = new ArrayDeque<>();
        int lineNumber = 0;
        var lines = NEWLINE.splitAsStream(script).iterator();
        while (lines.hasNext()) {
            lineNumber++;
            String line = stripComment(lines.next());
            for (int start = 0; start < line.length();) {
                int end = statementEnd(line, start);
                String trimmed = line.substring(start, end).trim();
                start = end + 1;
                if (trimmed.isEmpty()) {
                    continue;
                }
                // Validate every statement, but never emit rows or instructions inside repeat 0.
                boolean discarded = !blocks.isEmpty() && blocks.peek().count() == 0;
                if (trimmed.regionMatches(true, 0, "repeat", 0, "repeat".length())) {
                    String rest = trimmed.substring("repeat".length()).trim();
                    boolean inline = rest.endsWith("}");
                    String countText = inline ? rest.substring(0, rest.indexOf('{')).trim() : rest;
                    int count = parseCount(countText, lineNumber, "repeat count");
                    if (discarded) count = 0;
                    if (inline) {
                        String body = rest.substring(rest.indexOf('{') + 1, rest.length() - 1);
                        int from = position.getAsInt();
                        compileBody(body, lineNumber, count == 0 ? ignored -> {} : hold);
                        if (count > 0) repeat.apply(from, count);
                    } else {
                        blocks.push(new Block(position.getAsInt(), count));
                    }
                    continue;
                }
                if (trimmed.equalsIgnoreCase("end")) {
                    if (blocks.isEmpty()) {
                        throw new IllegalArgumentException("Line " + lineNumber + ": 'end' without 'repeat'");
                    }
                    Block block = blocks.pop();
                    if (block.count() > 0) repeat.apply(block.from(), block.count());
                    continue;
                }
                Hold parsed = parseHold(trimmed, lineNumber);
                if (!discarded) hold.accept(parsed);
            }
        }
        if (!blocks.isEmpty()) {
            throw new IllegalArgumentException("Unterminated 'repeat' block (missing 'end')");
        }
    }

    /** Compiles and formats as a BizHawk {@code Input Log.txt} body. */
    public static String compileToInputLog(String script) {
        return UserRecordingWriter.inputLogText(compile(script));
    }

    /** One-line run-length summary such as {@code 60xR, 30xD+R, 1xA, 10x-}. */
    public static String summarize(List<RecordedFrameInput> frames) {
        StringBuilder out = new StringBuilder();
        int index = 0;
        while (index < frames.size()) {
            RecordedFrameInput first = frames.get(index);
            int run = 1;
            while (index + run < frames.size() && sameState(frames.get(index + run), first)) {
                run++;
            }
            if (out.length() > 0) {
                out.append(", ");
            }
            out.append(run).append('x').append(describe(first));
            index += run;
        }
        return out.toString();
    }

    private static void compileBody(String body, int lineNumber, Consumer<Hold> hold) {
        for (int start = 0; start < body.length();) {
            int end = statementEnd(body, start);
            String trimmed = body.substring(start, end).trim();
            start = end + 1;
            if (!trimmed.isEmpty()) {
                hold.accept(parseHold(trimmed, lineNumber));
            }
        }
    }

    private static Hold parseHold(String statement, int lineNumber) {
        int end = tokenEnd(statement, 0, statement.length(), WHITESPACE);
        int count = parseCount(statement.substring(0, end), lineNumber, "frame count");
        int slash = statement.indexOf('/', end);
        Lane p1 = parseLane(statement, end, slash < 0 ? statement.length() : slash, lineNumber);
        Lane p2 = slash < 0 ? Lane.NEUTRAL : parseLane(statement, slash + 1, statement.length(), lineNumber);
        return new Hold(count, p1, p2);
    }

    private static int tokenEnd(String text, int start, int limit, String separators) {
        int end = start;
        while (end < limit && separators.indexOf(text.charAt(end)) < 0) end++;
        return end;
    }

    private static Lane parseLane(String text, int from, int to, int lineNumber) {
        while (from < to && text.charAt(from) <= ' ') from++;
        while (to > from && text.charAt(to - 1) <= ' ') to--;
        int input = 0;
        int action = 0;
        boolean start = false;
        for (int pos = from, end; pos < to; pos = end + 1) {
            end = tokenEnd(text, pos, to, BUTTON_SEPARATORS);
            if (end == pos) continue;
            switch (button(text, pos, end)) {
                case '-', '.' -> { }
                case 'u' -> input |= AbstractPlayableSprite.INPUT_UP;
                case 'd' -> input |= AbstractPlayableSprite.INPUT_DOWN;
                case 'l' -> input |= AbstractPlayableSprite.INPUT_LEFT;
                case 'r' -> input |= AbstractPlayableSprite.INPUT_RIGHT;
                case 'a' -> action |= InputActionMasks.ACTION_A;
                case 'b' -> action |= InputActionMasks.ACTION_B;
                case 'c' -> action |= InputActionMasks.ACTION_C;
                case 'x' -> action |= InputActionMasks.ACTION_X;
                case 'y' -> action |= InputActionMasks.ACTION_Y;
                case 'z' -> action |= InputActionMasks.ACTION_Z;
                case 's' -> start = true;
                default -> throw new IllegalArgumentException(
                        "Line " + lineNumber + ": unknown button token '" + text.substring(pos, end) + "'");
            }
        }
        return new Lane(RecordedInputSnapshots.gameplayMask(input, action), action, start);
    }

    private static char button(String text, int from, int to) {
        // The route writer emits one letter per button. Only word aliases need a string.
        while (from < to && text.charAt(from) <= ' ') from++;
        while (to > from && text.charAt(to - 1) <= ' ') to--;
        if (to - from == 1) return Character.toLowerCase(text.charAt(from));
        return switch (text.substring(from, to).toLowerCase(Locale.ROOT)) {
            case "", "neutral", "none" -> '-';
            case "up" -> 'u';
            case "down" -> 'd';
            case "left" -> 'l';
            case "right" -> 'r';
            case "jump" -> 'a';
            case "start" -> 's';
            default -> '?';
        };
    }

    private static int parseCount(String text, int lineNumber, String what) {
        try {
            int value = Integer.parseInt(text.trim());
            if (value < 0) {
                throw new IllegalArgumentException("Line " + lineNumber + ": negative " + what);
            }
            return value;
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Line " + lineNumber + ": expected " + what + ", got '" + text + "'");
        }
    }

    private static void expand(List<Instruction> instructions, List<RecordedFrameInput> frames) {
        for (Instruction instruction : instructions) {
            if (instruction instanceof Hold hold) {
                for (int i = 0; i < hold.frames(); i++) {
                    frames.add(new RecordedFrameInput(frames.size(),
                            hold.p1().input(), hold.p1().action(), hold.p1().start(),
                            hold.p2().input(), hold.p2().action(), hold.p2().start()));
                }
            } else if (instruction instanceof Repeat repeat) {
                for (int i = 0; i < repeat.count(); i++) {
                    expand(repeat.body(), frames);
                }
            }
        }
    }

    private static String stripComment(String line) {
        int hash = line.indexOf('#');
        return hash >= 0 ? line.substring(0, hash) : line;
    }

    /** Keep inline "repeat n { ... }" intact. Only a semicolon outside braces ends a statement. */
    private static int statementEnd(String text, int start) {
        int depth = 0;
        for (int i = start; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '{') {
                depth++;
            } else if (c == '}') {
                depth--;
            }
            if (c == ';' && depth == 0) {
                return i;
            }
        }
        return text.length();
    }

    private static boolean sameState(RecordedFrameInput a, RecordedFrameInput b) {
        return a.p1InputMask() == b.p1InputMask() && a.p1ActionMask() == b.p1ActionMask()
                && a.p1Start() == b.p1Start() && a.p2InputMask() == b.p2InputMask()
                && a.p2ActionMask() == b.p2ActionMask() && a.p2Start() == b.p2Start();
    }

    private static String describe(RecordedFrameInput frame) {
        String p1 = describeLane(frame.p1InputMask(), frame.p1ActionMask(), frame.p1Start());
        boolean p2Active = frame.p2InputMask() != 0 || frame.p2ActionMask() != 0 || frame.p2Start();
        return p2Active ? p1 + "/" + describeLane(frame.p2InputMask(), frame.p2ActionMask(), frame.p2Start()) : p1;
    }

    /** One controller in input-script order. Branches and retimed movies use the same spelling. */
    public static String describeLane(int input, int action, boolean start) {
        StringBuilder out = new StringBuilder();
        if ((input & AbstractPlayableSprite.INPUT_UP) != 0) out.append("U+");
        if ((input & AbstractPlayableSprite.INPUT_DOWN) != 0) out.append("D+");
        if ((input & AbstractPlayableSprite.INPUT_LEFT) != 0) out.append("L+");
        if ((input & AbstractPlayableSprite.INPUT_RIGHT) != 0) out.append("R+");
        if ((action & InputActionMasks.ACTION_A) != 0) out.append("A+");
        if ((action & InputActionMasks.ACTION_B) != 0) out.append("B+");
        if ((action & InputActionMasks.ACTION_C) != 0) out.append("C+");
        if ((action & InputActionMasks.ACTION_X) != 0) out.append("X+");
        if ((action & InputActionMasks.ACTION_Y) != 0) out.append("Y+");
        if ((action & InputActionMasks.ACTION_Z) != 0) out.append("Z+");
        if (start) out.append("S+");
        if (out.length() == 0) {
            return "-";
        }
        out.setLength(out.length() - 1);
        return out.toString();
    }

    private sealed interface Instruction permits Hold, Repeat {
    }

    @FunctionalInterface
    private interface Repeater {
        void apply(int from, int count);
    }

    private record Lane(int input, int action, boolean start) {
        private static final Lane NEUTRAL = new Lane(0, 0, false);

        int physical() {
            return PadRow.physical(input, action, start);
        }
    }

    private record Hold(int frames, Lane p1, Lane p2) implements Instruction {
        PadRow row() {
            return new PadRow(p1.physical(), p2.physical());
        }
    }

    private record Repeat(int count, List<Instruction> body) implements Instruction {
    }
}
