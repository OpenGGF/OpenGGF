package sitarhero.ui;

import com.openggf.mods.ModMessages;
import java.text.BreakIterator;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.ToIntFunction;
import sitarhero.model.CareerTour;
import sitarhero.model.CareerWorld;
import sitarhero.model.Difficulty;
import sitarhero.model.Role;

/** Localization helpers and BreakIterator line wrapping for Sitar Hero. */
public final class SitarMessages {
    private SitarMessages() { }

    public static ModMessages fallback() {
        return new ModMessages() {
            @Override public String text(String id) { return id; }
            @Override public String text(String id, Map<String, ?> arguments) { return id; }
            @Override public String languageTag() { return "en"; }
        };
    }

    public static String roleName(ModMessages m, Role role) {
        return m.text("role." + role.name().toLowerCase(Locale.ROOT) + ".name");
    }

    public static String roleLabel(ModMessages m, Role role) {
        return m.text("role." + role.name().toLowerCase(Locale.ROOT) + ".label");
    }

    public static String difficultyLabel(ModMessages m, Difficulty difficulty) {
        return m.text("difficulty." + difficulty.name().toLowerCase(Locale.ROOT));
    }

    public static String tourTitle(ModMessages m, CareerTour tour) {
        return m.text("tour." + tour.id() + ".title");
    }

    /** The tour's game alone, for a list too narrow for the tour's title. */
    public static String tourGame(CareerTour tour) {
        return switch (tour.game()) {
            case "s1" -> "Sonic 1";
            case "s2" -> "Sonic 2";
            default -> "Sonic 3 & Knuckles";
        };
    }

    public static String tourSubtitle(ModMessages m, CareerTour tour) {
        return m.text("tour." + tour.id() + ".subtitle");
    }

    public static String worldTitle(ModMessages m, CareerWorld world) {
        return switch (world.id()) {
            case "s1-finale", "s1-encore", "s2-finale", "s2-encore", "s3k-finale", "s3k-encore" ->
                    m.text("world." + world.id());
            default -> world.title();
        };
    }

    public static String actionName(ModMessages m, int action, boolean drums) {
        if (action < 5) {
            if (drums) {
                return action == 4 ? m.text("settings.action.kick")
                        : m.text("settings.action.pad", Map.of("index", action + 1));
            }
            return m.text("settings.action.fret", Map.of("index", action + 1));
        }
        return switch (action) {
            case 5 -> m.text("settings.action.strum_up");
            case 6 -> m.text("settings.action.strum_down");
            case 7 -> m.text("settings.action.whammy");
            case 8 -> m.text("settings.action.star_power");
            case 9 -> m.text("settings.action.pause");
            default -> "";
        };
    }

    public static String onlineMessage(ModMessages m, String raw) {
        if (raw == null || raw.isEmpty()) return "";
        return switch (raw) {
            case "CONNECTING" -> m.text("online.state.connecting");
            case "LISTENING" -> m.text("online.state.listening");
            case "CLOSED" -> m.text("online.state.closed");
            case "FAILED" -> m.text("online.state.failed");
            case "Waiting for peer result / host rematch" -> m.text("online.match.waiting_result");
            case "Match paused" -> m.text("online.match.paused");
            case "Match playing" -> m.text("online.match.playing");
            case "Connected / host chooses song" -> m.text("online.match.host_chooses");
            case "Synchronized count-in" -> m.text("online.match.count_in");
            case "Waiting for peer readiness" -> m.text("online.match.waiting_ready");
            case "Peer disconnected. Return to title and reconnect." -> m.text("online.err.disconnected");
            case "Invalid peer message; match stopped" -> m.text("online.err.invalid_message");
            case "Peer handshake timed out; match stopped" -> m.text("online.err.handshake_timeout");
            case "Peer timed out; match stopped" -> m.text("online.err.peer_timeout");
            case "Song preparation timed out; match stopped" -> m.text("online.err.prep_timeout");
            case "Peer clock synchronization timed out; match stopped" -> m.text("online.err.sync_timeout");
            case "Peer did not acknowledge the count-in; match stopped" -> m.text("online.err.countin_timeout");
            case "Peer pause request timed out; match stopped" -> m.text("online.err.pause_timeout");
            case "Peer pause synchronization timed out; match stopped" -> m.text("online.err.pause_sync_timeout");
            case "Protocol mismatch. Use matching Sitar Hero mod versions." -> m.text("online.err.protocol_mismatch");
            case "No shared ROM library. Both players need at least one matching game." -> m.text("online.err.no_shared_rom");
            case "Chart or audio-rate mismatch. Use matching mod builds and audio rates." -> m.text("online.err.chart_mismatch");
            case "Peer send queue unavailable; match stopped" -> m.text("online.err.send_queue");
            default -> raw;
        };
    }

    /** Wraps text with ICU/JDK BreakIterator so CJK and Thai break without requiring spaces. */
    public static List<String> wrapLines(String text, int maxWidth, ToIntFunction<String> width, String languageTag) {
        if (text == null || text.isEmpty()) return List.of();
        if (maxWidth <= 0) return List.of(text);
        Locale locale = (languageTag == null || languageTag.isBlank())
                ? Locale.ENGLISH : Locale.forLanguageTag(languageTag);
        var out = new ArrayList<String>();
        for (String paragraph : text.split("\n", -1)) {
            if (paragraph.isEmpty()) {
                out.add("");
                continue;
            }
            BreakIterator breaker = BreakIterator.getLineInstance(locale);
            breaker.setText(paragraph);
            StringBuilder line = new StringBuilder();
            int start = breaker.first();
            for (int end = breaker.next(); end != BreakIterator.DONE; end = breaker.next()) {
                // These marks never start a line: French sets a space before them, and a slash parts two halves.
                if (end < paragraph.length() && "!?;:\u00BB/".indexOf(paragraph.charAt(end)) >= 0) continue;
                String token = paragraph.substring(start, end);
                start = end;
                String candidate = line.toString() + token;
                if (line.isEmpty() || width.applyAsInt(candidate.stripTrailing()) <= maxWidth) {
                    line.append(token);
                } else {
                    String finished = line.toString().stripTrailing();
                    if (!finished.isEmpty()) out.add(finished);
                    line.setLength(0);
                    String trimmed = token.stripLeading();
                    if (!trimmed.isEmpty()) line.append(trimmed);
                }
            }
            String tail = line.toString().stripTrailing();
            if (!tail.isEmpty()) out.add(tail);
        }
        return out;
    }
}
