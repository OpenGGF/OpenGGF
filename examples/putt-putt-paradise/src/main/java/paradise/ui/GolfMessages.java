package paradise.ui;

import com.openggf.mods.ModMessages;
import com.openggf.mods.ui.PixelCanvas;
import java.util.Map;

/** Shared localization helpers and script-height probing for Putt Putt Paradise. */
public final class GolfMessages {
    /** The fewest rows a line of shaped text takes. */
    static final int SHAPED_LINE = 16;

    private GolfMessages() { }

    /** Stateless fallback for unit tests that construct UI classes without a ModContext. */
    public static ModMessages fallback() {
        return new ModMessages() {
            @Override public String text(String id) { return id; }
            @Override public String text(String id, Map<String, ?> arguments) { return id; }
            @Override public String languageTag() { return "en"; }
        };
    }

    /** The letters {@code messages}' language is drawn in, and the rows its shaped lines take. Measured once per language. */
    public static GolfCanvas.Lettering lettering(ModMessages messages) {
        String title = messages.text("pause.title");
        if (GolfText.needsShaping(title)) {
            return new GolfCanvas.Lettering(GolfCanvas.Letters.SHAPED,
                    shapedHeight(title, messages.text("mode.local"), messages.text("setup.rewinds_hole"),
                            messages.text("menu.controls.keyboard"), messages.text("hint.aim")));
        }
        return "en".equals(java.util.Locale.forLanguageTag(messages.languageTag()).getLanguage())
                ? GolfCanvas.Lettering.compact() : new GolfCanvas.Lettering(GolfCanvas.Letters.NAME, SHAPED_LINE);
    }

    /** Rows the host's shaped text needs for {@code samples}. */
    private static int shapedHeight(String... samples) {
        int[] maxY = {0};
        PixelCanvas probe = new PixelCanvas() {
            @Override public int width() { return 1024; }
            @Override public int height() { return 64; }
            @Override public void fill(int x, int y, int w, int h, int argb) {
                if ((argb >>> 24) != 0 && y + h > maxY[0]) maxY[0] = y + h;
            }
        };
        for (String sample : samples) probe.text(sample, 0, 0, 0xFFFFFFFF);
        return Math.max(SHAPED_LINE, maxY[0]);
    }

    /** Maps known GolfRoom status/reason tokens to translated player-facing strings. */
    public static String roomMessage(ModMessages text, String raw) {
        if (raw == null || raw.isEmpty()) return "";
        return switch (raw) {
            case "waiting for peer" -> text.text("online.status.waiting_for_peer");
            case "connecting" -> text.text("online.status.connecting");
            case "reconnecting" -> text.text("online.status.reconnecting");
            case "waiting for ready" -> text.text("online.status.waiting_for_ready");
            case "ready" -> text.text("online.status.ready");
            case "paused" -> text.text("online.status.paused");
            case "PAUSED - START TO RESUME" -> text.text("online.paused");
            case "fingerprints mismatch" -> text.text("online.status.fingerprints_mismatch");
            case "room occupied" -> text.text("online.status.room_occupied");
            case "reconnect character mismatch" -> text.text("online.status.reconnect_character_mismatch");
            case "invalid room handshake" -> text.text("online.status.invalid_handshake");
            case "reconnect window expired" -> text.text("online.status.reconnect_expired");
            case "guest left" -> text.text("online.status.guest_left");
            case "host left" -> text.text("online.status.host_left");
            case "conceded" -> text.text("online.status.conceded");
            case "room held" -> text.text("online.status.room_held");
            case "not ready" -> text.text("online.status.not_ready");
            case "host closed the connection - check matching versions" -> text.text("online.status.host_closed");
            case "connect failed" -> text.text("online.status.connect_failed");
            case "remote closed" -> text.text("online.status.remote_closed");
            default -> raw;
        };
    }
}
