package paradise.ui;

import com.openggf.mods.ModMessages;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Transitional presentation drawn over the course: the hole title sweep, the turn handoff
 * card, result toasts, the bobbing golfer tag, the last shot's trail and the course
 * progress line. Values arrive from {@link GolfFeedback} and the adapter; nothing advances here.
 */
public final class GolfCards {
    private GolfCards() { }

    /**
     * Incoming golfer at a handoff. button is the incoming player's own action-A label
     * (for example "SPACE", "RIGHT SHIFT" or "SQUARE"); viewerOwns is false for spectators.
     */
    public record Handoff(int owner, String name, boolean viewerOwns, String button, boolean requested,
                          boolean firstOfHole, int hole) {
        public Handoff {
            Objects.requireNonNull(name); Objects.requireNonNull(button);
            if (owner < 0 || owner > 1 || hole < 1 || hole > 2) throw new IllegalArgumentException("handoff");
        }
        public String title() { return title(GolfMessages.fallback()); }
        public String title(ModMessages messages) {
            ModMessages m = messages == null ? GolfMessages.fallback() : messages;
            return m.text("card.handoff.turn", Map.of("name", name));
        }
        public String prompt() { return prompt(GolfMessages.fallback()); }
        public String prompt(ModMessages messages) {
            ModMessages m = messages == null ? GolfMessages.fallback() : messages;
            if (!viewerOwns) return m.text("card.handoff.waiting", Map.of("player", owner + 1, "name", name));
            if (requested) return m.text("card.handoff.requested");
            return m.text("card.handoff.press_ready", Map.of("button", button.isEmpty() ? "A" : button));
        }
        /** Where the button stands in {@link #prompt(ModMessages)}, whose words may hold the same letter earlier. */
        int buttonAt(ModMessages messages) {
            return messages.text("card.handoff.press_ready", Map.of("button", "\0")).indexOf('\0');
        }
    }

    // ---- hole title sweep ---------------------------------------------------------------
    public static void hole(GolfCanvas c, GolfFeedback f, int hole, String subtitle) {
        hole(c, f, hole, subtitle, GolfMessages.fallback());
    }

    public static void hole(GolfCanvas c, GolfFeedback f, int hole, String subtitle, ModMessages messages) {
        if (f.card() != GolfFeedback.Card.HOLE) return;
        ModMessages m = messages == null ? GolfMessages.fallback() : messages;
        float in = f.cardIn();
        float second = f.cardLeaving() ? in : GolfMotion.easeOutBack(GolfMotion.progress(f.cardAge() - 6, GolfFeedback.CARD_IN));
        int width = c.width();
        // Sonic 2 title-card homage: a blue band from the left, a gold band from the right.
        // The bands sit under the score chips, clear of the golfer at screen centre.
        int top = 38 + Math.min(10, GolfOverlay.chipDrop(c));
        var blue = c.offset(Math.round((in - 1) * width), 0);
        blue.rect(0, top, width, 28, 0x1F49B8, 0.95f);
        blue.rect(0, top, width, 2, 0x6F9BFF);
        blue.rect(0, top + 26, width, 2, 0x0D2466);
        String zoneTitle = m.text("card.hole.title");
        int titleScale = blue.scale(zoneTitle, 2, width - 16);
        blue.centeredShadowed(zoneTitle, top + Math.max(2, (28 - blue.textHeight(zoneTitle, titleScale)) / 2), titleScale, GolfText.CREAM);
        var gold = c.offset(Math.round((1 - second) * width), 0);
        String line = subtitle;
        int lineH = gold.textHeight(line, 1);
        int bandH = Math.max(15 + gold.accents(), lineH + 6);
        int bandWidth = Math.min(width - 12, gold.textWidth(line, 1) + 28), left = (width - bandWidth) / 2;
        // Shaped text has a dark outline, so there the band is dark and the lettering gold.
        boolean shaped = GolfText.needsShaping(line);
        gold.rect(left, top + 30, bandWidth, bandH, shaped ? GolfOverlay.NIGHT : GolfText.GOLD, 0.97f);
        gold.rect(left, top + 30, 4, bandH, 0xAC2638);
        gold.rect(left + bandWidth - 4, top + 30, 4, bandH, 0xAC2638);
        String fitted = gold.fit(line, bandWidth - 20, 1);
        gold.text(fitted, left + (bandWidth - gold.textWidth(fitted, 1)) / 2, top + 30 + Math.max(2, (bandH - lineH) / 2), 1,
                shaped ? GolfText.GOLD : GolfOverlay.NIGHT);
    }

    // ---- handoff card -------------------------------------------------------------------
    public static void handoff(GolfCanvas c, GolfFeedback f, Handoff h) {
        handoff(c, f, h, GolfMessages.fallback());
    }

    public static void handoff(GolfCanvas c, GolfFeedback f, Handoff h, ModMessages messages) {
        if (f.card() != GolfFeedback.Card.HANDOFF) return;
        ModMessages m = messages == null ? GolfMessages.fallback() : messages;
        float in = f.cardIn();
        int width = c.width(), cardWidth = Math.min(width - 20, 260), left = (width - cardWidth) / 2;
        String playerText = m.text("card.handoff.player", Map.of("player", h.owner() + 1));
        String holeText = h.firstOfHole()
                ? m.text("hud.hole", Map.of("hole", h.hole()))
                : m.text("card.handoff.next_turn");
        String title = h.title(m);
        int headerH = Math.max(16, Math.max(c.textHeight(playerText, 1), c.textHeight(holeText, 1)) + 4);
        int promptH = c.textHeight(h.prompt(m), 1);
        int cardH = headerH <= 16 && promptH <= 7 ? 82 : Math.min(104, headerH + 34 + promptH + 14);
        int cardTop = Math.min(122, 224 - cardH - 12);
        // Lower third: the incoming golfer and their tag stay visible above the card.
        c.rect(0, cardTop - 4, width, cardH + 10, GolfOverlay.NIGHT, 0.5f * Math.clamp(in, 0f, 1f));
        int slide = f.cardLeaving() ? Math.round((1 - in) * width) : Math.round((in - 1) * width);
        var card = c.offset(slide, 0).fade(f.cardLeaving() ? Math.max(0, in) : 1);
        int colour = GolfOverlay.characterColour(h.name());
        card.panel(left, cardTop, cardWidth, cardH, GolfOverlay.NIGHT, 0.96f, colour);
        card.rect(left, cardTop, cardWidth, headerH, colour, 0.95f);
        int headerTextY = cardTop + Math.max(2, (headerH - c.textHeight(playerText, 1)) / 2);
        card.text(card.fit(playerText, cardWidth / 2 - 12, 1), left + 8, headerTextY, 1, GolfOverlay.WHITE);
        String fittedHole = card.fit(holeText, cardWidth / 2 - 12, 1);
        card.text(fittedHole, left + cardWidth - 8 - card.textWidth(fittedHole, 1),
                cardTop + Math.max(2, (headerH - c.textHeight(fittedHole, 1)) / 2), 1, GolfOverlay.WHITE);
        int scale = c.scale(title, 3, cardWidth - 16);
        String fittedTitle = card.fit(title, cardWidth - 16, scale);
        int titleY = cardTop + headerH + (scale == 3 ? 7 : 10);
        card.centeredShadowed(fittedTitle, titleY, scale, GolfText.GOLD);
        // Underline sweep grows after the card lands.
        int lineY = titleY + card.textHeight(fittedTitle, scale) + 6;
        int line = Math.round(GolfMotion.easeOut(GolfMotion.progress(f.cardAge() - GolfFeedback.CARD_IN, 16)) * (cardWidth - 40));
        card.rect(left + (cardWidth - line) / 2, lineY, line, 1, colour);
        promptLine(card, h, m, f.clock(), lineY + 8, cardWidth - 16);
    }

    /** Draws the key on a keycap, except in joined and right-to-left scripts, whose sentence stays whole. */
    private static void promptLine(GolfCanvas card, Handoff h, ModMessages m, long clock, int y, int maxWidth) {
        String full = h.prompt(m);
        if (!h.viewerOwns() || h.requested() || h.button().isEmpty()) {
            String text = card.fit(full + (h.viewerOwns() && !h.requested() ? "" : dots(clock)), maxWidth, 1);
            card.centered(text, y, 1, h.requested() ? GolfText.CYAN : GolfOverlay.MUTED);
            return;
        }
        String key = h.button();
        int idx = GolfText.needsShaping(full) ? -1 : h.buttonAt(m);
        if (idx >= 0) {
            String before = full.substring(0, idx);
            String after = full.substring(idx + key.length());
            int keyWidth = card.textWidth(key, 1) + 8;
            int total = card.textWidth(before, 1) + 6 + keyWidth + card.textWidth(after, 1);
            if (total <= maxWidth) {
                int x = (card.width() - total) / 2;
                card.text(before, x, y, 1, GolfText.CREAM);
                x += card.textWidth(before, 1) + 6;
                float glow = 0.75f + 0.25f * GolfMotion.pulse(clock, 30);
                card.rect(x, y - 3, keyWidth, 13, GolfText.CREAM, glow);
                card.rect(x, y + 9, keyWidth, 1, 0x8A7A4F);
                card.text(key, x + 4, y, 1, GolfOverlay.NIGHT);
                x += keyWidth;
                card.text(after, x, y, 1, GolfText.CREAM);
                return;
            }
        }
        card.centered(card.fit(full, maxWidth, 1), y, 1, GolfText.CREAM);
    }

    private static String dots(long clock) { return ".".repeat((int) (Math.floorMod(clock / 15, 4))); }

    // ---- toasts -------------------------------------------------------------------------
    public static void toast(GolfCanvas c, GolfFeedback f, List<GolfOverlay.PlayerScore> players) {
        toast(c, f, players, GolfMessages.fallback());
    }

    public static void toast(GolfCanvas c, GolfFeedback f, List<GolfOverlay.PlayerScore> players, ModMessages messages) {
        var kind = f.toast();
        if (kind == GolfFeedback.Toast.NONE) return;
        ModMessages m = messages == null ? GolfMessages.fallback() : messages;
        long age = f.toastAge();
        int lifetime = kind == GolfFeedback.Toast.TEE_OFF ? GolfFeedback.TEE_OFF_TICKS : GolfFeedback.TOAST_TICKS;
        float fade = 1 - GolfMotion.progress(age - (lifetime - 16), 16);
        var view = c.offset(f.shake(), 0).fade(fade);
        int drop = GolfOverlay.chipDrop(c);
        switch (kind) {
            case TEE_OFF -> {
                // Waits for the handoff card to leave, then rises into its place.
                if (age < GolfFeedback.CARD_OUT) break;
                int rise = Math.round((1 - GolfMotion.easeOut(GolfMotion.progress(age - GolfFeedback.CARD_OUT, 12))) * 10);
                String teeOff = m.text("toast.tee_off");
                int scale = view.scale(teeOff, 3, c.width() - 16);
                view.centeredShadowed(view.fit(teeOff, c.width() - 16, scale), 134 + rise, scale, GolfText.GOLD);
            }
            case PENALTY_DAMAGE, PENALTY_LOST, PENALTY_TIME, PENALTY -> {
                float in = GolfMotion.easeOutBack(GolfMotion.progress(age, 14));
                String headline = m.text("toast.penalty.title");
                String why = switch (kind) {
                    case PENALTY_DAMAGE -> m.text("toast.penalty.damage");
                    case PENALTY_LOST -> m.text("toast.penalty.lost");
                    case PENALTY_TIME -> m.text("toast.penalty.time");
                    default -> m.text("toast.penalty.generic");
                };
                int headScale = view.scale(headline, 2, c.width() - 32);
                int headH = view.textHeight(headline, headScale);
                int whyH = view.textHeight(why, 1);
                int h = Math.max(38, 6 + headH + 5 + whyH + 6);
                int w = Math.min(c.width() - 20, Math.max(220, view.textWidth(why, 1) + 20));
                int left = (c.width() - w) / 2, top = GolfMotion.lerp(18, 36, in) + drop;
                view.panel(left, top, w, h, 0x7A1420, 0.95f, GolfOverlay.RED);
                view.centeredShadowed(view.fit(headline, w - 12, headScale), top + 6, headScale, GolfOverlay.WHITE);
                view.centered(view.fit(why, w - 12, 1), top + 6 + headH + 5, 1, 0xFFD0D0);
            }
            case FINISH, GOLFER_DONE -> {
                String title = m.text(kind == GolfFeedback.Toast.FINISH ? "toast.finish.hole_complete" : "toast.finish.in_the_hole");
                if (!GolfText.needsShaping(title)) {
                    // Letters drop in one after another and bounce on a common baseline.
                    int scale = view.scale(title, 2, c.width() - 16);
                    view.spelled(title, (c.width() - view.textWidth(title, scale)) / 2, scale, GolfText.GOLD,
                            i -> GolfMotion.lerp(-14, 42 + drop, GolfMotion.bounce(GolfMotion.progress(age - i * 2, 20))));
                } else {
                    // Joined and right-to-left scripts stay whole.
                    float t = GolfMotion.bounce(GolfMotion.progress(age, 20));
                    int y = GolfMotion.lerp(-14, 42 + drop, t);
                    view.centeredShadowed(view.fit(title, c.width() - 16, 1), y, 1, GolfText.GOLD);
                }
                int owner = Math.clamp(f.toastOwner(), 0, Math.max(0, players.size() - 1));
                String who = "";
                if (!players.isEmpty()) {
                    String name = players.get(owner).name();
                    if (kind == GolfFeedback.Toast.GOLFER_DONE && players.size() > 1) {
                        who = m.text("toast.finish.next_plays", Map.of("name", name, "strokes", f.toastValue(), "next", 2 - owner));
                    } else {
                        who = m.text("toast.finish.solo_summary", Map.of("name", name, "strokes", f.toastValue()));
                    }
                }
                if (age > 24 && !who.isEmpty()) view.centeredShadowed(view.fit(who, c.width() - 16, 1), 62 + drop, 1, GolfText.CREAM);
            }
            case REFUND -> {
                String text = f.toastValue() < 0
                        ? m.text("toast.refund.unlimited")
                        : m.text("toast.refund.limited", Map.of("count", f.toastValue()));
                int textH = view.textHeight(text, 1);
                int h = Math.max(13, textH + 6);
                int w = Math.min(c.width() - 16, view.textWidth(text, 1) + 14), left = (c.width() - w) / 2;
                int top = GolfMotion.lerp(24, 34, GolfMotion.easeOut(GolfMotion.progress(age, 12))) + drop;
                view.panel(left, top, w, h, GolfOverlay.NIGHT, 0.9f, GolfText.CYAN);
                String fitted = view.fit(text, w - 10, 1);
                view.text(fitted, left + (w - view.textWidth(fitted, 1)) / 2, top + Math.max(2, (h - textH) / 2), 1, GolfText.CYAN);
            }
            default -> { }
        }
    }

    /** "P2" tag bobbing above the incoming golfer, so a same-character match stays unambiguous. */
    public static void tag(GolfCanvas c, long clock, int x, int y, int owner, String name) {
        tag(c, clock, x, y, owner, name, GolfMessages.fallback());
    }

    public static void tag(GolfCanvas c, long clock, int x, int y, int owner, String name, ModMessages messages) {
        ModMessages m = messages == null ? GolfMessages.fallback() : messages;
        int colour = GolfOverlay.characterColour(name), bob = Math.round(GolfMotion.pulse(clock, 36) * 3);
        String tag = m.text("hud.player_short", Map.of("player", owner + 1));
        int h = Math.max(11, c.textHeight(tag, 1) + 4);
        int w = c.textWidth(tag, 1) + 8, top = y - 40 - bob;
        c.panel(x - w / 2, top, w, h, colour, 0.95f, GolfOverlay.WHITE);
        c.text(tag, x - w / 2 + 4, top + Math.max(1, (h - c.textHeight(tag, 1)) / 2), 1, GolfOverlay.WHITE);
        for (int row = 0; row < 3; row++) c.rect(x - 2 + row, top + h + row, 5 - row * 2, 1, colour);
    }

    /** The shot's path, newest bright and oldest faint; the samples nearest the ball stay hidden under it. */
    public static void trail(GolfCanvas c, List<Integer> points, int cameraX, int cameraY) {
        int count = points.size() / 2;
        for (int i = 0; i < count - 3; i++) {
            float age = (i + 1) / (float) count;
            int x = points.get(i * 2) - cameraX, y = points.get(i * 2 + 1) - cameraY;
            // A dark rim keeps the dotted path legible over sky, grass and checkerboard alike.
            c.rect(x - 2, y - 2, 4, 4, GolfOverlay.NIGHT, 0.2f + 0.35f * age);
            c.rect(x - 1, y - 1, 2, 2, GolfText.CREAM, 0.3f + 0.65f * age);
        }
    }

    /**
     * Course progress inside the hole chip: start, the finish pennant and each golfer's lie.
     * xs holds course x positions (negative when unknown).
     */
    public static void progress(GolfCanvas c, int left, int width, int y, int startX, int finishX,
                                int[] xs, String[] names, int active, long clock) {
        if (finishX <= startX) return;
        int track = width - 6;
        c.rect(left, y, track, 1, GolfOverlay.MUTED, 0.6f);
        c.rect(left + track, y - 3, 1, 4, GolfText.CREAM);
        c.rect(left + track + 1, y - 3, 3, 2, GolfText.GOLD);
        for (int i = 0; i < xs.length; i++) {
            if (xs[i] < 0) continue;
            int at = left + Math.round(Math.clamp((xs[i] - startX) / (float) (finishX - startX), 0f, 1f) * track);
            boolean pulse = i == active && GolfMotion.blink(clock, 24);
            c.rect(at - 1, y - 1, 3, 3, pulse ? GolfOverlay.WHITE : GolfOverlay.characterColour(names[i]));
        }
    }
}
