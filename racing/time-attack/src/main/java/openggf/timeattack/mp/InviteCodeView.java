package openggf.timeattack.mp;

import com.openggf.mods.ModMessages;
import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneMouse;
import com.openggf.mods.ui.NameFont;
import openggf.timeattack.ui.LocalizedText;
import openggf.timeattack.ui.MenuCue;
import openggf.timeattack.ui.MenuPage;
import openggf.timeattack.ui.FullTextReader;
import openggf.timeattack.ui.NameText;
import openggf.timeattack.ui.TextEntry;
import openggf.timeattack.ui.ViewInput;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

/**
 * The room's invite code, masked until the player asks to see it. A reveal lasts ten seconds and
 * ends early when the code expires, is replaced (a new invite epoch), the player's permission
 * changes or the owner calls {@link #hide()}. Copy never reveals. The view only asks: fetching,
 * copying, replacing the code and the sharing switch belong to the owner's {@link Action} handler,
 * whose results reach the view through the next {@link Snapshot}.
 */
public final class InviteCodeView {
    static final long REVEAL_MILLIS = 10_000;
    static final long CONFIRM_MILLIS = 3_000;

    private static final int PUPIL = 0xFF101830;
    private static final int CARD_Y = MenuPage.BODY_TOP - 2;
    private static final int CARD_H = 48;
    private static final int MANUAL_CARD_H = 86;
    private static final int ROW_H = MenuPage.ROW_H + 1;
    /** The eye button's least and greatest width; it grows for a longer label. */
    private static final int EYE_W = 68;
    private static final int EYE_MAX_W = 126;
    private static final int EYE_H = 24;
    private static final int EYE_LABEL_X = 24;
    /** The button beside the expiry line, or above it when the line needs the card's whole width. */
    private static final int EYE_TOP = 12;
    private static final int EYE_TOP_RAISED = 5;

    /** What the view asks its owner to do. */
    public enum Action { FETCH, COPY, ROTATE, TOGGLE_SHARING, CHANGE_PASSWORD, HIDE }

    /** The owner's current view of the room's invite; {@code code} is null until fetched. */
    public record Snapshot(String code, long expiresAtMillis, long inviteEpoch, boolean canInvite, boolean host,
                           boolean membersCanInvite, String status, boolean manual, boolean privateRoom) {
        public Snapshot(String code, long expiresAtMillis, long inviteEpoch, boolean canInvite, boolean host,
                        boolean membersCanInvite, String status) {
            this(code, expiresAtMillis, inviteEpoch, canInvite, host, membersCanInvite, status, false, false);
        }
        @Override
        public String toString() {
            return "Snapshot[code=" + (code == null ? "none" : "redacted") + ", epoch=" + inviteEpoch
                    + ", canInvite=" + canInvite + ", host=" + host + "]";
        }
    }

    private enum Focus { REVEAL, COPY, ROTATE, SHARING, PASSWORD, BACK }

    private final Supplier<Snapshot> snapshots;
    private final Consumer<Action> actions;
    private final Consumer<MenuCue> cues;
    private final LongSupplier clockMillis;
    private final ModMessages messages;
    private Snapshot shown;
    private final FullTextReader reader;
    private Focus focus = Focus.REVEAL;
    private boolean revealed;
    private long revealedEpoch;
    private long revealedAt;
    /** When the player asked to see a code nobody had fetched yet; the next live code is shown. */
    private long revealRequestedAt = -1;
    private long rotateArmedAt = -1;
    private LocalizedText.Message notice = LocalizedText.Message.empty();
    private boolean noticeWarning;
    private boolean closed;
    private int lastWidth = 320;
    private MenuPage.Keys keys = MenuPage.Keys.keyboard();

    public InviteCodeView(Supplier<Snapshot> snapshots, Consumer<Action> actions, Consumer<MenuCue> cues,
                          LongSupplier clockMillis) {
        this(snapshots, actions, cues, clockMillis, null);
    }

    public InviteCodeView(Supplier<Snapshot> snapshots, Consumer<Action> actions, Consumer<MenuCue> cues,
                          LongSupplier clockMillis, ModMessages messages) {
        this.snapshots = Objects.requireNonNull(snapshots, "snapshots");
        this.actions = Objects.requireNonNull(actions, "actions");
        this.cues = Objects.requireNonNull(cues, "cues");
        this.clockMillis = Objects.requireNonNull(clockMillis, "clockMillis");
        this.messages = messages;
        this.reader = new FullTextReader(messages);
        shown = Objects.requireNonNull(snapshots.get(), "snapshot");
        if (!shown.canInvite()) focus = Focus.BACK;
    }

    private String t(String id, String fallback) { return messages == null ? fallback : messages.text(id); }

    private String t(String id, Map<String, ?> args, String fallback) {
        return messages == null ? fallback : messages.text(id, args);
    }

    private String lang() { return messages == null ? "en" : messages.languageTag(); }

    public void update(ViewInput input, SceneMouse mouse) {
        keys = MenuPage.Keys.of(input, keys);
        if (closed) return;
        long now = clockMillis.getAsLong();
        observe(Objects.requireNonNull(snapshots.get(), "snapshot"), now);
        if (reader.handle(input, this::detailsText)) return;
        List<Focus> choices = choices();
        if (!choices.contains(focus)) focus = choices.getFirst();
        if (input.back()) {
            close();
            return;
        }
        Focus before = focus;
        Focus clicked = null;
        for (Focus item : choices) {
            int[] r = bounds(item, lastWidth);
            if (mouse.over(r[0], r[1], r[2], r[3])) {
                if (mouse.moved()) focus = item;
                if (mouse.leftPressed()) clicked = item;
            }
        }
        int vertical = input.up() ? -1 : input.down() ? 1 : 0;
        if (vertical != 0) focus = choices.get(Math.floorMod(choices.indexOf(focus) + vertical, choices.size()));
        if (focus != before) {
            withdraw();
            notice = LocalizedText.Message.empty();
            noticeWarning = false;
            cues.accept(MenuCue.NAVIGATE);
        }
        if (focus == Focus.SHARING && (input.left() || input.right())) activate(Focus.SHARING, now);
        if (clicked != null) {
            focus = clicked;
            activate(clicked, now);
        } else if (input.accept()) {
            activate(focus, now);
        }
    }

    /** Takes the owner's latest snapshot and withdraws a reveal it no longer supports. */
    private void observe(Snapshot next, long now) {
        boolean permissionChanged = next.canInvite() != shown.canInvite() || next.host() != shown.host()
                || next.membersCanInvite() != shown.membersCanInvite() || next.manual() != shown.manual();
        shown = next;
        if (permissionChanged || !next.canInvite()) hide();
        if (revealed && (next.inviteEpoch() != revealedEpoch || !live(next, now)
                || now - revealedAt >= REVEAL_MILLIS)) {
            withdraw();
        }
        if (revealRequestedAt >= 0) {
            if (now - revealRequestedAt >= REVEAL_MILLIS) {
                revealRequestedAt = -1;
                notice = LocalizedText.Message.of("invite.notice.did_not_arrive", "The invite code did not arrive");
                noticeWarning = true;
            } else if (live(next, now)) {
                reveal(next, now);
            }
        }
        if (rotateArmedAt >= 0 && now - rotateArmedAt >= CONFIRM_MILLIS) {
            rotateArmedAt = -1;
            notice = LocalizedText.Message.empty();
            noticeWarning = false;
        }
    }

    private void activate(Focus item, long now) {
        if (item != Focus.ROTATE) rotateArmedAt = -1;
        switch (item) {
            case REVEAL -> {
                if (revealed || revealRequestedAt >= 0) {
                    withdraw();
                    cues.accept(MenuCue.CANCEL);
                } else if (live(shown, now)) {
                    reveal(shown, now);
                    cues.accept(MenuCue.CONFIRM);
                } else {
                    revealRequestedAt = now;
                    notice = LocalizedText.Message.of("invite.notice.fetching", "Fetching the invite code...");
                    noticeWarning = false;
                    actions.accept(Action.FETCH);
                    cues.accept(MenuCue.CONFIRM);
                }
            }
            case COPY -> {
                notice = LocalizedText.Message.empty();
                noticeWarning = false;
                actions.accept(Action.COPY);
                cues.accept(MenuCue.CONFIRM);
            }
            case ROTATE -> {
                if (rotateArmedAt < 0) {
                    rotateArmedAt = now;
                    notice = LocalizedText.Message.of("invite.notice.rotate_confirm",
                            "Press again: the current code stops working");
                    noticeWarning = true;
                    cues.accept(MenuCue.NAVIGATE);
                } else {
                    withdraw();
                    actions.accept(Action.ROTATE);
                    cues.accept(MenuCue.CONFIRM);
                }
            }
            case SHARING -> {
                withdraw();
                actions.accept(Action.TOGGLE_SHARING);
                cues.accept(MenuCue.CONFIRM);
            }
            case PASSWORD -> { withdraw(); actions.accept(Action.CHANGE_PASSWORD); }
            case BACK -> close();
        }
    }

    private void reveal(Snapshot snapshot, long now) {
        revealed = true;
        revealedEpoch = snapshot.inviteEpoch();
        revealedAt = now;
        revealRequestedAt = -1;
        notice = LocalizedText.Message.empty();
        noticeWarning = false;
    }

    private static boolean live(Snapshot snapshot, long now) {
        return snapshot.canInvite() && snapshot.code() != null && !snapshot.code().isEmpty()
                && now < snapshot.expiresAtMillis();
    }

    /** Masks the code and forgets a pending reveal; the owner calls this when the window loses focus. */
    void hideDisclosureOnly() {
        if (revealed || revealRequestedAt >= 0 || shown.code() != null) hide();
    }

    public void hide() {
        notice = LocalizedText.Message.empty();
        noticeWarning = false;
        revealed = false;
        revealRequestedAt = -1;
        rotateArmedAt = -1;
        shown = new Snapshot(null, 0, shown.inviteEpoch(), shown.canInvite(), shown.host(),
                shown.membersCanInvite(), shown.status(), shown.manual(), shown.privateRoom());
    }

    public boolean closed() {
        return closed;
    }

    private void withdraw() {
        hide();
        actions.accept(Action.HIDE);
    }

    private void close() {
        withdraw();
        closed = true;
        cues.accept(MenuCue.CANCEL);
    }

    private List<Focus> choices() {
        if (!shown.canInvite()) return List.of(Focus.BACK);
        List<Focus> choices = new ArrayList<>(List.of(Focus.REVEAL, Focus.COPY));
        if (shown.host()) {
            if (!shown.manual()) {
                choices.add(Focus.ROTATE);
                choices.add(Focus.SHARING);
            }
            if (shown.privateRoom()) choices.add(Focus.PASSWORD);
        }
        choices.add(Focus.BACK);
        return choices;
    }

    /** Where the last drawn page put its card, eye button and rows, which the mouse points at. */
    private int cardY = CARD_Y;
    private int eyeWidth = EYE_W;
    private int eyeTop = EYE_TOP;
    private int rowHeight = ROW_H;

    /** Places the card, eye button and rows for the texts of the player's language. */
    private void layout(SceneCanvas canvas, String subtitle) {
        cardY = MenuPage.bodyTop(subtitle) - 2;
        int label = 0;
        for (String text : List.of(t("invite.eye.show", "SHOW"), t("invite.eye.hide", "HIDE"), t("invite.eye.wait", "WAIT"))) {
            label = Math.max(label, canvas.textWidth(eyeLabel(canvas, text)));
        }
        eyeWidth = Math.clamp(label + EYE_LABEL_X + 2, EYE_W, EYE_MAX_W);
        int expiry = Math.max(LocalizedText.bodyWidth(canvas, expired()), LocalizedText.bodyWidth(canvas, expiresAndHides("59:59", 10)));
        eyeTop = expiry <= canvas.width() - 48 - eyeWidth ? EYE_TOP : EYE_TOP_RAISED;
        rowHeight = Math.max(ROW_H, MenuPage.rowHeight(choices().stream().map(this::label).toArray(String[]::new)));
    }

    /** {x, y, w, h} of an item's hit box: the eye button in the card, the rest as rows below it. */
    private int[] bounds(Focus item, int width) {
        if (item == Focus.REVEAL) return new int[] {width - 20 - eyeWidth,
                cardY + (shown.manual() ? MANUAL_CARD_H - 30 : eyeTop), eyeWidth, EYE_H};
        int row = choices().indexOf(item) - (shown.canInvite() ? 1 : 0);
        return new int[] {MenuPage.MARGIN, rowsY() + row * rowHeight, width - 2 * MenuPage.MARGIN, rowHeight};
    }

    private int rowsY() {
        return cardY + (shown.manual() ? MANUAL_CARD_H : CARD_H) + 6;
    }

    public void draw(SceneCanvas canvas, MenuPage.Keys sceneKeys) {
        keys = sceneKeys;
        draw(canvas);
    }

    public void draw(SceneCanvas canvas) {
        if (reader.draw(canvas, keys)) return;
        int width = canvas.width();
        lastWidth = width;
        long now = clockMillis.getAsLong();
        String subtitle = shown.canInvite() ? t("invite.subtitle.allowed", "Friends join this room with the code below")
                : t("invite.subtitle.disabled", "Invites are switched off for members");
        MenuPage.page(canvas, shown.manual() ? t("invite.title.lan", "LAN INVITE") : t("invite.title.room", "ROOM INVITE"),
                shown.host() ? t("invite.role.host", "Host") : t("invite.role.member", "Member"), subtitle);
        layout(canvas, subtitle);
        int cardWidth = width - 2 * MenuPage.MARGIN;
        int cardHeight = shown.manual() ? MANUAL_CARD_H : CARD_H;
        canvas.fill(MenuPage.MARGIN, cardY, cardWidth, cardHeight, MenuPage.INK);
        MenuPage.outline(canvas, MenuPage.MARGIN, cardY, cardWidth, cardHeight, MenuPage.EDGE);
        int textX = MenuPage.MARGIN + 8;
        if (shown.canInvite() && shown.manual()) {
            boolean visible = revealed && shown.inviteEpoch() == revealedEpoch && live(shown, now);
            int y = cardY + 5;
            if (visible) {
                for (String line : MenuPage.wrap(shown.code(), cardWidth - 16)) {
                    NameFont.draw(canvas, line, textX, y, MenuPage.TEXT);
                    y += NameFont.LINE_HEIGHT;
                }
                String help = t("invite.manual.help", "Replace HOST_IP with your LAN address and share the whole invite.");
                int helpWidth = width - 20 - eyeWidth - 6 - textX;
                int helpHeight = LocalizedText.bodyHeight(help);
                int helpBottom = cardY + MANUAL_CARD_H - 4;
                int helpLines = Math.clamp(MenuPage.wrap(canvas, help, helpWidth, lang()).size(), 2,
                        Math.max(2, (helpBottom - y) / helpHeight));
                MenuPage.paragraph(canvas, help, textX, helpBottom - helpLines * helpHeight, helpWidth, helpLines,
                        MenuPage.DIM, lang());
            } else {
                masked(canvas, textX, y + 4);
                LocalizedText.drawBody(canvas, t("invite.hidden_until_show", "Hidden until you choose Show"),
                        textX, y + 18, MenuPage.DIM);
            }
            drawEye(canvas, width, visible);
        } else if (shown.canInvite()) {
            boolean visible = revealed && shown.inviteEpoch() == revealedEpoch && live(shown, now);
            if (visible) {
                String code = shown.code();
                int scale = NameFont.width(code) * 2 <= width - 52 - eyeWidth ? 2 : 1;
                NameText.draw(canvas, code, textX, cardY + (scale == 2 ? 4 : 10), scale, MenuPage.TEXT);
            } else {
                masked(canvas, textX, cardY + 12);
            }
            String exp = LocalizedText.fitBody(canvas, expiry(now, visible),
                    eyeTop == EYE_TOP ? width - 48 - eyeWidth : cardWidth - 16, lang());
            LocalizedText.drawBody(canvas, exp, textX, cardY + CARD_H - 2 - LocalizedText.bodyHeight(exp), MenuPage.DIM);
            drawEye(canvas, width, visible);
        } else {
            String only = t("invite.host_only", "Only the host can invite");
            int onlyW = LocalizedText.bodyWidth(canvas, only);
            MenuPage.lock(canvas, (width - onlyW) / 2 - 12, cardY + CARD_H / 2 - 4, MenuPage.DIM);
            LocalizedText.drawBody(canvas, only, (width - onlyW) / 2, cardY + (CARD_H - LocalizedText.bodyHeight(only)) / 2,
                    MenuPage.MUTED);
        }

        int lastRow = rowsY();
        String membersLabel = t("access.row.members_invite", "Members can invite");
        for (Focus item : choices()) {
            if (item == Focus.REVEAL) continue;
            int[] r = bounds(item, width);
            if (item == Focus.SHARING) {
                MenuPage.field(canvas, r[1], MenuPage.rowHeight(membersLabel),
                        MenuPage.MARGIN + 6 + MenuPage.labelColumn(canvas, List.of(membersLabel)), membersLabel, shown.membersCanInvite() ? t("common.on", "On") : t("common.off", "Off"),
                        MenuPage.TEXT, focus == item, true);
            } else {
                MenuPage.action(canvas, r[1], MenuPage.rowHeight(label(item)), label(item), focus == item, true);
            }
            lastRow = r[1] + rowHeight;
        }

        String noticeText = notice.resolve(messages);
        String status = !noticeText.isEmpty() ? noticeText : safeStatus();
        if (!status.isEmpty()) {
            int lineHeight = LocalizedText.bodyHeight(status);
            int lines = Math.max(1, (MenuPage.FOOTER_Y - 2 - lastRow - 3) / lineHeight);
            int statusY = Math.min(lastRow + 3, MenuPage.FOOTER_Y - lines * lineHeight);
            MenuPage.Tone tone = rotateArmedAt >= 0 || noticeWarning ? MenuPage.Tone.WARNING : MenuPage.Tone.INFO;
            MenuPage.icon(canvas, tone, MenuPage.MARGIN + 6, MenuPage.iconTop(status, statusY));
            MenuPage.paragraph(canvas, status, MenuPage.MARGIN + 16, statusY, width - 2 * MenuPage.MARGIN - 16,
                    lines, tone == MenuPage.Tone.INFO ? MenuPage.MUTED : MenuPage.AMBER, lang());
        }
        List<MenuPage.Hint> hints = new ArrayList<>();
        hints.add(MenuPage.hint(MenuPage.ARROWS_UD, t("common.choose", "Choose")));
        if (focus == Focus.SHARING) hints.add(MenuPage.hint(MenuPage.ARROWS_LR, t("common.change", "Change")));
        else hints.add(MenuPage.hint(keys.confirm(), switch (focus) {
            case REVEAL -> revealed ? t("invite.hint.hide", "Hide") : t("invite.hint.show", "Show");
            case COPY -> t("invite.hint.copy", "Copy");
            case ROTATE -> t("invite.action.new_code", "New code");
            case PASSWORD -> t("common.change", "Change");
            case SHARING, BACK -> t("common.back", "Back");
        }));
        hints.add(MenuPage.hint(keys.back(), t("common.back", "Back")));
        MenuPage.footerWithDetails(canvas, keys, "", MenuPage.TEXT, hints, messages);
    }

    /** Six masked characters as dots in two groups: the code's shape, never its contents. */
    private static void masked(SceneCanvas canvas, int x, int y) {
        for (int i = 0; i < 6; i++) canvas.fill(x + i * 9 + (i >= 3 ? 8 : 0), y, 5, 5, MenuPage.DIM);
    }

    /** Reads guidance/status only: entering this page never reveals, copies or rotates a credential. */
    private FullTextReader.Text detailsText() {
        FullTextReader.Text text = FullTextReader.Text.of(
                shown.manual() ? t("invite.title.lan", "LAN INVITE") : t("invite.title.room", "ROOM INVITE"),
                shown.canInvite() ? t("invite.subtitle.allowed", "Friends join this room with the code below")
                        : t("invite.subtitle.disabled", "Invites are switched off for members"));
        if (!shown.canInvite()) {
            text.line(t("invite.details.host_only", "Only the host can invite."));
        } else {
            text.field(shown.manual() ? t("menu.row.invite", "Invite") : t("invite.details.code_label", "Code"),
                    t("invite.details.hidden_value", "Hidden on this page; choose Show on the invite page to see it"));
            if (shown.manual()) text.line(t("invite.manual.help",
                    "Replace HOST_IP with your LAN address and share the whole invite."));
            else text.field(t("invite.details.expiry_label", "Expiry"), expiry(clockMillis.getAsLong(), false));
        }
        if (choices().contains(Focus.SHARING)) {
            text.field(t("access.row.members_invite", "Members can invite"),
                    shown.membersCanInvite() ? t("common.on", "On") : t("common.off", "Off"));
        }
        String noticeText = notice.resolve(messages);
        text.field(t("common.status", "Status"), noticeText.isEmpty() ? safeStatus() : noticeText);
        if (shown.host() && !shown.manual()) {
            text.line(t("invite.details.rotate_note",
                    "New code replaces the room's code: choose it twice, and the current code stops working."));
        }
        return text;
    }

    List<String> detailsVisibleLines() { return reader.visibleLines(); }

    int detailsFirstLine() { return reader.firstVisibleLine(); }

    private String label(Focus item) {
        return switch (item) {
            case COPY -> shown.manual() ? t("invite.action.copy_lan", "Copy LAN invite")
                    : t("invite.action.copy_code", "Copy code");
            case ROTATE -> rotateArmedAt >= 0
                    ? t("invite.action.new_code_confirm", "New code: press again to replace it")
                    : t("invite.action.new_code", "New code");
            case SHARING -> t("access.row.members_invite", "Members can invite");
            case PASSWORD -> t("invite.action.change_password", "Change room password");
            case BACK -> t("common.back", "Back");
            case REVEAL -> "";
        };
    }

    private String expiry(long now, boolean visible) {
        if (revealRequestedAt >= 0) return t("invite.expiry.fetching", "Fetching...");
        if (shown.code() == null || shown.code().isEmpty()) return t("invite.expiry.not_fetched", "Not fetched yet");
        long left = shown.expiresAtMillis() - now;
        if (left <= 0) return expired();
        long seconds = (left + 999) / 1000;
        String time = seconds >= 3600 ? "%d:%02d:%02d".formatted(seconds / 3600, seconds / 60 % 60, seconds % 60)
                : "%d:%02d".formatted(seconds / 60, seconds % 60);
        if (visible) {
            int hideSec = (int) Math.max(1, (REVEAL_MILLIS - (now - revealedAt) + 999) / 1000);
            return expiresAndHides(time, hideSec);
        }
        return t("invite.expiry.time", Map.of("time", time), "Expires " + time);
    }

    private String expired() { return t("invite.expiry.expired", "Expired; SHOW gets a new one"); }

    private String expiresAndHides(String time, int seconds) {
        return t("invite.expiry.time_and_hides", Map.of("time", time, "seconds", seconds),
                "Expires " + time + "  Hides " + seconds + "s");
    }

    /** The owner's status, unless it would print the code. */
    private String safeStatus() {
        String status = Objects.requireNonNullElse(shown.status(), "");
        String code = shown.code();
        return code != null && !code.isBlank() && status.contains(code.strip()) ? "" : status;
    }

    /** An eye button label, in the engine's narrower letters where the wide menu letters would not fit. */
    private static String eyeLabel(SceneCanvas canvas, String text) {
        return canvas.textWidth(text) <= EYE_MAX_W - EYE_LABEL_X - 2 ? text : text + "\u2060";
    }

    /** The eye button: an open eye with SHOW, or a struck-through one with HIDE while the code shows. */
    private void drawEye(SceneCanvas canvas, int width, boolean visible) {
        int[] r = bounds(Focus.REVEAL, width);
        boolean lit = focus == Focus.REVEAL;
        if (lit) MenuPage.focus(canvas, r[0], r[1], r[2], r[3]);
        else {
            canvas.fill(r[0], r[1], r[2], r[3], MenuPage.BUTTON);
            MenuPage.outline(canvas, r[0], r[1], r[2], r[3], MenuPage.EDGE);
        }
        int cx = r[0] + 12;
        int cy = r[1] + EYE_H / 2;
        int[] halfWidths = {3, 6, 8, 8, 6, 3};
        for (int i = 0; i < halfWidths.length; i++) {
            canvas.fill(cx - halfWidths[i], cy - 3 + i, halfWidths[i] * 2, 1, MenuPage.TEXT);
        }
        canvas.fill(cx - 2, cy - 2, 4, 4, PUPIL);
        canvas.fill(cx - 1, cy - 2, 1, 1, MenuPage.TEXT);
        if (visible) {
            int back = lit ? MenuPage.FOCUS_FILL : MenuPage.BUTTON;
            for (int i = -6; i < 6; i++) canvas.fill(cx + i, cy - i - 1, 2, 2, back);
            for (int i = -6; i < 6; i++) canvas.fill(cx + i, cy - i, 1, 1, MenuPage.AMBER);
        }
        String text = visible ? t("invite.eye.hide", "HIDE")
                : revealRequestedAt >= 0 ? t("invite.eye.wait", "WAIT")
                : t("invite.eye.show", "SHOW");
        String shownText = com.openggf.mods.ui.TextLayout.ellipsis(eyeLabel(canvas, text), r[2] - EYE_LABEL_X - 2,
                canvas::textWidth);
        int th = canvas.textHeight(shownText);
        canvas.text(shownText, r[0] + EYE_LABEL_X, r[1] + Math.max(1, (r[3] - th) / 2), lit ? MenuPage.GOLD : MenuPage.TEXT);
    }

}
