package com.openggf.debug.playback;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/** Engine-internal system-action view; the public BK2 pad records stay unchanged. */
public final class Bk2SystemActions {
    private Bk2SystemActions() { }

    public static Bk2SystemAction at(Bk2Movie movie, int frame) {
        return Objects.requireNonNull(movie, "movie").systemAction(frame);
    }

    /** Uses the real movie cursor, never a comparator's applied-pad-row offset. */
    public static Bk2SystemAction current(PlaybackDebugManager playback) {
        return playback.currentSystemAction();
    }

    /** A reset boundary consumes one row and clears pad-edge carry from the retired world. */
    public static void completeReset(PlaybackDebugManager playback) {
        playback.onLevelFrameAdvanced();
        playback.clearLastAppliedState();
    }

    public static boolean playing(PlaybackDebugManager playback) {
        return playback.isSystemActionPlaybackRunning();
    }

    public static Bk2Movie movie(PlaybackDebugManager playback) {
        return playback.systemActionMovie();
    }

    /** Timeline identity survives pause, but changes when the same movie is restarted. */
    public static Object sessionIdentity(PlaybackDebugManager playback) {
        return playback.systemActionSessionIdentity();
    }

    static List<Bk2SystemAction> parse(String logKey, List<Bk2FrameInput> frames) {
        Decoder decoder = decoder(logKey);
        // Validate every row, but only store individual actions after the first Reset or Power.
        Bk2SystemAction[] actions = null;
        int index = 0;
        for (Bk2FrameInput frame : frames) {
            Bk2SystemAction action = decoder.read(frame.frameIndex(), frame.rawLine());
            if (actions == null && action != Bk2SystemAction.NONE) {
                actions = new Bk2SystemAction[frames.size()];
                Arrays.fill(actions, 0, index, Bk2SystemAction.NONE);
            }
            if (actions != null) actions[index] = action;
            index++;
        }
        return actions == null ? Collections.nCopies(index, Bk2SystemAction.NONE) : List.of(actions);
    }

    static Decoder decoder(String logKey) {
        List<String> keys = fields(logKey);
        List<List<String>> groups = new ArrayList<>();
        List<String> group = null;
        boolean hashed = keys.stream().anyMatch(key -> key.trim().startsWith("#"));
        if (hashed) {
            for (String key : keys) {
                String token = key.trim();
                if (token.isEmpty()) continue;
                if (token.startsWith("#") || group == null) {
                    group = new ArrayList<>();
                    groups.add(group);
                }
                group.add(token.replaceFirst("^#", ""));
            }
        } else {
            // Direct named fields, with or without the optional outer separators.
            for (String key : keys) if (!key.isBlank()) groups.add(List.of(key));
        }
        List<Binding> bindings = new ArrayList<>();
        for (int field = 0; field < groups.size(); field++) {
            List<String> tokens = groups.get(field);
            for (int ch = 0; ch < tokens.size(); ch++) {
                String token = tokens.get(ch).trim().toLowerCase(Locale.ROOT);
                Bk2SystemAction action = switch (token) {
                    case "power" -> Bk2SystemAction.POWER;
                    case "reset" -> Bk2SystemAction.RESET;
                    default -> Bk2SystemAction.NONE;
                };
                if (action != Bk2SystemAction.NONE) bindings.add(new Binding(field, ch, action));
            }
        }
        return new Decoder(groups.size(), bindings);
    }

    record Decoder(int fieldCount, List<Binding> bindings) {
        boolean hasBindings() {
            return !bindings.isEmpty();
        }

        Bk2SystemAction read(int index, String rawLine) {
            if (!hasBindings()) return Bk2SystemAction.NONE;
            Objects.requireNonNull(rawLine, "system-action row");

            Bk2SystemAction action = Bk2SystemAction.NONE;
            int field = 0;
            int nextBinding = 0;
            boolean truncated = false;
            // Skip one optional outer pipe at each end. Adjacent pipes still delimit empty fields.
            int start = rawLine.startsWith("|") ? 1 : 0;
            while (start < rawLine.length()) {
                int end = rawLine.indexOf('|', start);
                if (end < 0) end = rawLine.length();
                // The LogKey supplies bindings in field order, sometimes several in one field.
                while (nextBinding < bindings.size() && bindings.get(nextBinding).field() == field) {
                    Binding binding = bindings.get(nextBinding++);
                    if (binding.character() >= end - start) {
                        // Finish counting first. A wrong field count takes precedence.
                        truncated = true;
                        continue;
                    }
                    char held = rawLine.charAt(start + binding.character());
                    if (held == '.' || held == ' ' || held == '0') continue;
                    // A cold boot dominates when both requests are present on one row.
                    if (binding.action() == Bk2SystemAction.POWER || action == Bk2SystemAction.NONE) {
                        action = binding.action();
                    }
                }
                field++;
                start = end + 1;
            }
            if (field != fieldCount) {
                throw new IllegalArgumentException("BK2 system-action field count at row " + index);
            }
            if (truncated) {
                throw new IllegalArgumentException("Truncated BK2 system-action field at row " + index);
            }
            return action;
        }
    }

    private static List<String> fields(String line) {
        return List.of(line.split("\\|", -1));
    }

    private record Binding(int field, int character, Bk2SystemAction action) { }
}
