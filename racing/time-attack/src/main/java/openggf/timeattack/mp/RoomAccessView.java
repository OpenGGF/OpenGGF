package openggf.timeattack.mp;

import com.openggf.mods.ModMessages;
import com.openggf.mods.scene.SceneCanvas;
import openggf.timeattack.ui.LocalizedText;
import openggf.timeattack.ui.MenuCue;
import openggf.timeattack.ui.MenuPage;
import openggf.timeattack.ui.FullTextReader;
import openggf.timeattack.ui.TextEntry;
import openggf.timeattack.ui.ViewInput;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * Who may join a new room: public (listed) or private (password), and whether members may share
 * the room's invite code. The password is held only in its masked editor and is cleared when the
 * room is created, the form is cancelled or the view closes; it is never drawn, not even as a length.
 */
public final class RoomAccessView {
    static final int MIN_PASSWORD_CODE_POINTS = 15;
    static final int MAX_PASSWORD_CODE_POINTS = 128;
    static final int MAX_PASSWORD_UTF8_BYTES = 512;


    /** The connection the host chose, independent of password protection. */
    public enum Route {
        LAN_ONLY("lan_only", "LAN only. No master listing.", "Share a LAN invite to let people join"),
        DIRECT("direct", "Guests can see your IP address.", "The master can list this room"),
        RELAY("relay", "The server relays room traffic.", "Listed in the room browser");

        final String key;
        final String summary;
        final String publicAccess;

        Route(String key, String summary, String publicAccess) {
            this.key = key;
            this.summary = summary;
            this.publicAccess = publicAccess;
        }

        String summary(ModMessages messages) {
            return messages == null ? summary : messages.text("access.route." + key + ".summary");
        }

        String publicAccess(ModMessages messages) {
            return messages == null ? publicAccess : messages.text("access.route." + key + ".public");
        }
    }

    static final String SHARING = "Room members see names and times.";
    static final String SPOT_CHECK = "The server may request recorded inputs.";
    /** The capitals-font form of {@link #timesShared}; the verification state follows it as its own fact. */
    static final String SHARED_TIMES = "SHARED TIMES";

    static String sharing(ModMessages messages) {
        return messages == null ? SHARING : messages.text("access.sharing");
    }

    static String spotCheck(ModMessages messages) {
        return messages == null ? SPOT_CHECK : messages.text("access.spot_check");
    }

    static String sharedTimes(ModMessages messages) {
        return messages == null ? SHARED_TIMES : messages.text("access.shared_times_caps");
    }

    static String timesShared(boolean verified) {
        return timesShared(verified, null);
    }

    static String timesShared(boolean verified, ModMessages messages) {
        if (messages == null) return "Times shared in this room · " + (verified ? "Verified" : "Unverified");
        return messages.text(verified ? "access.times_shared.verified" : "access.times_shared.unverified");
    }

    static String timesSharedFull(boolean verified, ModMessages messages) {
        if (messages == null) return timesShared(verified) + ". " + SHARING;
        return messages.text(verified ? "access.times_shared.verified_full" : "access.times_shared.unverified_full");
    }

    static String verificationFact(boolean verified) {
        return verificationFact(verified, null);
    }

    static String verificationFact(boolean verified, ModMessages messages) {
        if (messages == null) return verified ? "VERIFIED" : "UNVERIFIED";
        return messages.text(verified ? "badge.verified" : "badge.unverified");
    }

    private enum Focus { ACCESS, PASSWORD, INVITES, CREATE, BACK }

    /** What the form asks its owner to do. */
    public interface Actions {
        /** {@code password} is empty for a public room; the owner must not retain or log it. */
        void create(boolean privateRoom, boolean membersCanInvite, String password);

        void cancelled();
    }

    private final Route route;
    private final Actions actions;
    private final Consumer<MenuCue> cues;
    private final ModMessages messages;
    private final TextEntry password;
    private final FullTextReader reader;
    private Focus focus = Focus.ACCESS;
    private boolean privateRoom;
    private boolean membersCanInvite = true;
    private boolean editing;
    /** Created or cancelled: later presses must not create a second room. */
    private boolean finished;
    private LocalizedText.Message notice = LocalizedText.Message.empty();
    private MenuPage.Keys keys = MenuPage.Keys.keyboard();

    public RoomAccessView(Route route, Actions actions, Consumer<MenuCue> cues) {
        this(route, actions, cues, null);
    }

    public RoomAccessView(Route route, Actions actions, Consumer<MenuCue> cues, ModMessages messages) {
        this.route = Objects.requireNonNull(route, "route");
        this.actions = Objects.requireNonNull(actions, "actions");
        this.cues = Objects.requireNonNull(cues, "cues");
        this.messages = messages;
        this.password = TextEntry.password(t("menu.prompt.room_password.title", "ROOM PASSWORD")).withMessages(messages);
        this.reader = new FullTextReader(messages);
    }

    private String t(String id, String fallback) { return messages == null ? fallback : messages.text(id); }

    private String t(String id, Map<String, ?> args, String fallback) {
        return messages == null ? fallback : messages.text(id, args);
    }

    private String lang() { return messages == null ? "en" : messages.languageTag(); }

    public void update(ViewInput input) {
        keys = MenuPage.Keys.of(input, keys);
        if (finished) return;
        if (editing) {
            switch (password.update(input)) {
                case ACCEPTED -> {
                    editing = false;
                    notice = LocalizedText.Message.empty();
                    cues.accept(MenuCue.CONFIRM);
                }
                case CANCELLED -> {
                    editing = false;
                    password.clear();
                    cues.accept(MenuCue.CANCEL);
                }
                case NONE -> { }
            }
            return;
        }
        if (reader.handle(input, this::detailsText)) return;
        if (input.back()) {
            cancel();
            return;
        }
        Focus before = focus;
        boolean wasPrivate = privateRoom;
        boolean couldInvite = membersCanInvite;
        int vertical = input.up() ? -1 : input.down() ? 1 : 0;
        if (vertical != 0) {
            List<Focus> rows = rows();
            int row = rows.indexOf(focus == Focus.BACK ? Focus.CREATE : focus);
            focus = rows.get(Math.floorMod(row + vertical, rows.size()));
        }
        int horizontal = input.left() ? -1 : input.right() ? 1 : 0;
        if (horizontal != 0) {
            switch (focus) {
                case ACCESS -> privateRoom = horizontal > 0;
                case INVITES -> membersCanInvite = horizontal < 0;
                case CREATE, BACK -> focus = horizontal < 0 ? Focus.CREATE : Focus.BACK;
                case PASSWORD -> { }
            }
        }
        if (!privateRoom && wasPrivate) password.clear();
        if (focus != before || privateRoom != wasPrivate || membersCanInvite != couldInvite) {
            notice = LocalizedText.Message.empty();
            cues.accept(MenuCue.NAVIGATE);
        }
        if (input.accept()) {
            switch (focus) {
                case ACCESS -> {
                    privateRoom = !privateRoom;
                    if (!privateRoom) password.clear();
                    cues.accept(MenuCue.NAVIGATE);
                }
                case PASSWORD -> {
                    editing = true;
                    cues.accept(MenuCue.CONFIRM);
                }
                case INVITES -> {
                    membersCanInvite = !membersCanInvite;
                    cues.accept(MenuCue.NAVIGATE);
                }
                case CREATE -> create();
                case BACK -> cancel();
            }
        }
    }

    /** The rows up and down step through; CREATE stands for the last row, which BACK shares. */
    private List<Focus> rows() {
        List<Focus> rows = new ArrayList<>(List.of(Focus.ACCESS));
        if (privateRoom) rows.add(Focus.PASSWORD);
        rows.add(Focus.INVITES);
        rows.add(Focus.CREATE);
        return rows;
    }

    private void create() {
        LocalizedText.Message problem = privateRoom ? passwordProblemMessage() : LocalizedText.Message.empty();
        if (!problem.isEmpty()) {
            notice = problem;
            focus = Focus.PASSWORD;
            cues.accept(MenuCue.ERROR);
            return;
        }
        String secret = privateRoom ? password.text() : "";
        password.clear();
        finished = true;
        cues.accept(MenuCue.CONFIRM);
        actions.create(privateRoom, membersCanInvite, secret);
    }

    private void cancel() {
        password.clear();
        editing = false;
        finished = true;
        cues.accept(MenuCue.CANCEL);
        actions.cancelled();
    }

    /** Why the typed password cannot be used, or null; exact code points, no trimming. */
    private String passwordProblem() {
        LocalizedText.Message problem = passwordProblemMessage();
        return problem.isEmpty() ? null : problem.resolve(messages);
    }

    private LocalizedText.Message passwordProblemMessage() {
        String value = password.text();
        int points = value.codePointCount(0, value.length());
        if (points == 0) {
            return LocalizedText.Message.of("access.password.err_empty", "Set a password for a private room");
        }
        if (points < MIN_PASSWORD_CODE_POINTS) {
            return LocalizedText.Message.of("access.password.err_short", Map.of("min", MIN_PASSWORD_CODE_POINTS),
                    "Password needs at least " + MIN_PASSWORD_CODE_POINTS + " characters");
        }
        if (points > MAX_PASSWORD_CODE_POINTS
                || value.getBytes(StandardCharsets.UTF_8).length > MAX_PASSWORD_UTF8_BYTES) {
            return LocalizedText.Message.of("access.password.err_long", "Password is too long");
        }
        return LocalizedText.Message.empty();
    }

    /** True while the password editor takes keyboard text. */
    public boolean isEditingText() {
        return editing;
    }

    /** The window lost focus: leave the editor so later keys cannot type into a field out of sight. */
    public void focusLost() {
        editing = false;
        password.clear();
    }

    /** The owner discards the form: the password is erased. */
    public void close() {
        editing = false;
        finished = true;
        password.clear();
    }

    public void draw(SceneCanvas canvas, MenuPage.Keys sceneKeys) {
        keys = sceneKeys;
        draw(canvas);
    }

    public void draw(SceneCanvas canvas) {
        if (editing) {
            password.draw(canvas, keys);
            return;
        }
        if (reader.draw(canvas, keys)) return;
        int width = canvas.width();
        String subtitle = route.summary(messages);
        MenuPage.page(canvas, t("access.title", "CREATE ROOM"), null, subtitle);
        String accessLabel = t("access.row.who_can_join", "Who can join");
        String createLabel = t("access.button.create", "CREATE ROOM");
        int lineH = LocalizedText.bodyHeight(accessLabel);
        // Taller scripts leave less between the options, the buttons and the notice under them.
        int optionH = 2 * lineH + (lineH > MenuPage.ROW_H ? 2 : 4);
        int capitals = LocalizedText.rowInset(lineH, MenuPage.ROW_H);
        int buttonH = MenuPage.buttonHeight(createLabel);
        int y = MenuPage.bodyTop(subtitle) - 2;
        int gap = Math.clamp((MenuPage.FOOTER_Y - 1 - y - 3 * optionH - buttonH - 2 * lineH) / 2, 1, 6);
        option(canvas, Focus.ACCESS, accessLabel, y, accessText(), MenuPage.DIM);
        MenuPage.segments(canvas, width - MenuPage.MARGIN - 6, y + capitals + 1,
                t("access.switch.public", "PUBLIC"), t("access.switch.private", "PRIVATE"), privateRoom,
                focus == Focus.ACCESS);
        y += optionH;
        String passwordLabel = t("access.row.password", "Password");
        if (privateRoom) {
            String problem = passwordProblem();
            option(canvas, Focus.PASSWORD, passwordLabel, y,
                    problem == null ? t("access.password.set_change", "Set. Choose to change it") : problem,
                    problem == null ? MenuPage.GREEN : MenuPage.AMBER);
            boolean set = !password.text().isEmpty();
            int right = width - MenuPage.MARGIN - 6;
            if (set) {
                for (int i = 0; i < 8; i++) canvas.fill(right - 8 * 7 + i * 7, y + capitals + 5, 3, 3, MenuPage.TEXT);
                MenuPage.lock(canvas, right - 8 * 7 - 12, y + capitals + 2, MenuPage.CYAN);
            } else {
                String notSet = t("access.password.not_set", "Not set");
                LocalizedText.drawBody(canvas, notSet, right - LocalizedText.bodyWidth(canvas, notSet), y, MenuPage.DIM);
            }
        } else {
            LocalizedText.drawBody(canvas, passwordLabel, MenuPage.MARGIN + 6, y, MenuPage.FAINT);
            String notNeeded = LocalizedText.fitBody(canvas,
                    t("access.password.not_needed", "Not needed for a public room"), width - 34, lang());
            LocalizedText.drawBody(canvas, notNeeded, MenuPage.MARGIN + 6, y + lineH, MenuPage.FAINT);
        }
        y += optionH;
        option(canvas, Focus.INVITES, t("access.row.members_invite", "Members can invite"), y, membersCanInvite
                ? t("access.members_invite.on", "Everyone in the room can share its code")
                : t("access.members_invite.off", "Only you can share the room's code"), MenuPage.DIM);
        MenuPage.segments(canvas, width - MenuPage.MARGIN - 6, y + capitals + 1,
                t("common.on_caps", "ON"), t("common.off_caps", "OFF"), !membersCanInvite,
                focus == Focus.INVITES);
        y += optionH + gap;
        int half = (width - 2 * MenuPage.MARGIN - 6) / 2;
        MenuPage.button(canvas, MenuPage.MARGIN, y, half, createLabel,
                focus == Focus.CREATE, true);
        MenuPage.button(canvas, MenuPage.MARGIN + half + 6, y, half, t("access.button.back", "BACK"),
                focus == Focus.BACK, false);
        String noticeText = notice.resolve(messages);
        MenuPage.notice(canvas, noticeText.isEmpty() ? MenuPage.Tone.INFO : MenuPage.Tone.WARNING,
                noticeText.isEmpty() ? sharingText() : noticeText, MenuPage.MARGIN + 6, y + buttonH + gap, width - 28,
                lang());
        List<MenuPage.Hint> hints = new ArrayList<>();
        hints.add(MenuPage.hint(MenuPage.ARROWS_UD, t("common.choose", "Choose")));
        switch (focus) {
            case ACCESS, INVITES -> hints.add(MenuPage.hint(MenuPage.ARROWS_LR, t("common.change", "Change")));
            case PASSWORD -> hints.add(MenuPage.hint(keys.confirm(), t("access.hint.set_password", "Set password")));
            case CREATE -> hints.add(MenuPage.hint(keys.confirm(), t("menu.hint.create", "Create")));
            case BACK -> hints.add(MenuPage.hint(keys.confirm(), t("common.back", "Back")));
        }
        hints.add(MenuPage.hint(keys.back(), t("common.back", "Back")));
        MenuPage.footerWithDetails(canvas, keys, "", MenuPage.TEXT, hints, messages);
    }

    private String accessText() {
        if (!privateRoom) return route.publicAccess(messages);
        return route == Route.LAN_ONLY ? t("access.private.lan_only", "Guests need a password")
                : t("access.private.master", "Hidden from the room browser. Password required.");
    }

    /** Created rooms are casual, so their times are shared unverified. */
    private String sharingText() {
        return timesShared(false, messages) + "\n"
                + (route == Route.RELAY ? spotCheck(messages) : sharing(messages));
    }

    /** A two-line setting: its label, and under it what the current choice means. */
    private void option(SceneCanvas canvas, Focus item, String label, int y, String detail, int detailColour) {
        boolean focused = focus == item;
        int lineH = LocalizedText.bodyHeight(label);
        if (focused) MenuPage.focus(canvas, MenuPage.MARGIN, y - 1, canvas.width() - 2 * MenuPage.MARGIN, 2 * lineH + 2);
        LocalizedText.drawBody(canvas, label, MenuPage.MARGIN + 6, y, focused ? MenuPage.TEXT : MenuPage.MUTED);
        String fitted = LocalizedText.fitBody(canvas, detail, canvas.width() - 2 * MenuPage.MARGIN - 12, lang());
        LocalizedText.drawBody(canvas, fitted, MenuPage.MARGIN + 6, y + lineH, detailColour);
    }

    /** The page's complete text: each choice and what it means; the password never appears. */
    private FullTextReader.Text detailsText() {
        String problem = privateRoom ? passwordProblem() : null;
        String whoValue = privateRoom
                ? t("access.details.who_private", Map.of("detail", accessText()), "Private. " + accessText())
                : t("access.details.who_public", Map.of("detail", accessText()), "Public. " + accessText());
        return FullTextReader.Text.of(t("access.title", "CREATE ROOM"),
                        t("access.details.subtitle", "Choose who can join before the room opens"))
                .field(t("access.details.connection", "Connection"), route.summary(messages))
                .field(t("access.row.who_can_join", "Who can join"), whoValue)
                .field(t("browser.details.results", "Results"), timesSharedFull(false, messages))
                .field(t("browser.details.checks", "Checks"), route == Route.RELAY ? spotCheck(messages) : "")
                .field(t("access.row.password", "Password"),
                        !privateRoom ? t("access.password.not_needed", "Not needed for a public room")
                        : problem == null ? t("access.password.set_change", "Set. Choose to change it") : problem)
                .field(t("access.row.members_invite", "Members can invite"), membersCanInvite
                        ? t("access.details.members_on", "On. Everyone in the room can share its code")
                        : t("access.details.members_off", "Off. Only you can share the room's code"))
                .field(t("common.status", "Status"), notice.resolve(messages));
    }

    List<String> detailsVisibleLines() { return reader.visibleLines(); }

    int detailsFirstLine() { return reader.firstVisibleLine(); }

}
