package openggf.timeattack;

import com.openggf.mods.ModMessages;
import com.openggf.mods.scene.SceneCanvas;
import com.openggf.net.protocol.ChatMode;
import com.openggf.mods.ui.NameFont;
import java.util.List;
import java.util.Map;
import openggf.timeattack.ui.LocalizedText;
import openggf.timeattack.ui.MenuCue;
import openggf.timeattack.ui.MenuPage;
import openggf.timeattack.ui.FullTextReader;
import openggf.timeattack.ui.TextEntry;
import openggf.timeattack.ui.ViewInput;

import java.util.Objects;
import java.util.function.Consumer;

/**
 * The Time Attack settings page: multiplayer display name and look ({@link ProfileView}), host
 * port, master server (build default, a custom host name or URL, or Off), the development-only
 * master TLS switch, the multiplayer minimap and the retry key. Every change attempts immediate checked publication; failed saves remain active
 * and retry.
 */
public final class SettingsView {

    enum Row { DISPLAY_NAME, LOOK, HOST_PORT, MASTER_SERVER, MASTER_TLS, MINIMAP, RETRY_KEY, CHAT_MODE, BACK }

    private final TimeAttackSettings settings;
    private final Runnable changed;
    private final Consumer<MenuCue> cues;
    private final String gameId;
    private final String character;
    private final int[] stockLine;
    private final ModMessages messages;
    private ProfileView profile;
    private Row focus = Row.DISPLAY_NAME;
    private TextEntry editor;
    private Row editing;
    private boolean capturingKey;
    private String status = "";
    private boolean portError;
    private final FullTextReader reader;
    private boolean closeRequested;
    private MenuPage.Keys keys = MenuPage.Keys.keyboard();

    /**
     * @param changed runs after every change (the owner saves and applies the settings)
     */
    public SettingsView(TimeAttackSettings settings, Runnable changed, Consumer<MenuCue> cues) {
        this(settings, changed, cues, null, null);
    }

    /**
     * @param gameId    the game chosen in the menu, whose character the look's palette is for (may be null)
     * @param character the character chosen in the menu (may be null)
     */
    public SettingsView(TimeAttackSettings settings, Runnable changed, Consumer<MenuCue> cues,
                        String gameId, String character) {
        this(settings, changed, cues, gameId, character, null);
    }

    /** @param stockLine the character's ROM palette line for the look page ({@link ProfileView}), or null */
    public SettingsView(TimeAttackSettings settings, Runnable changed, Consumer<MenuCue> cues,
                        String gameId, String character, int[] stockLine) {
        this(settings, changed, cues, gameId, character, stockLine, null);
    }

    public SettingsView(TimeAttackSettings settings, Runnable changed, Consumer<MenuCue> cues,
                        String gameId, String character, int[] stockLine, ModMessages messages) {
        this.stockLine = stockLine;
        this.settings = Objects.requireNonNull(settings, "settings");
        this.changed = Objects.requireNonNull(changed, "changed");
        this.cues = Objects.requireNonNull(cues, "cues");
        this.gameId = gameId;
        this.character = character;
        this.messages = messages;
        this.reader = new FullTextReader(messages);
    }

    private String t(String id, String fallback) { return messages == null ? fallback : messages.text(id); }

    private String t(String id, Map<String, ?> args, String fallback) {
        return messages == null ? fallback : messages.text(id, args);
    }

    private String lang() { return messages == null ? "en" : messages.languageTag(); }

    private String chatModeLabel(ChatMode mode) {
        if (messages == null) return MenuPage.sentence(mode.label());
        return switch (mode) {
            case FULL_CHAT -> messages.text("chat_mode.full_chat");
            case QUICK_CHAT -> messages.text("chat_mode.quick_chat");
            case OFF -> messages.text("chat_mode.off");
        };
    }

    public void update(ViewInput input) {
        keys = MenuPage.Keys.of(input, keys);
        if (profile != null) {
            profile.update(input);
            if (profile.consumeCloseRequested()) {
                profile = null;
            }
            return;
        }
        if (capturingKey) {
            if (input.keyPressed(com.openggf.mods.scene.SceneKeys.ESCAPE)) {
                capturingKey = false;
                cues.accept(MenuCue.CANCEL);
                return;
            }
            for (int key = 32; key <= 348; key++) {
                if (RetryKey.supported(key) && input.keyPressed(key)) {
                    settings.setRetryKey(key);
                    capturingKey = false;
                    changed();
                    return;
                }
            }
            return;
        }
        if (editor != null) {
            switch (editor.update(input)) {
                case ACCEPTED -> acceptEdit();
                case CANCELLED -> {
                    editor = null;
                    cues.accept(MenuCue.CANCEL);
                }
                case NONE -> { }
            }
            return;
        }
        if (reader.handle(input, this::detailsText)) return;
        if (input.back()) {
            closeRequested = true;
            cues.accept(MenuCue.CANCEL);
            return;
        }
        Row before = focus;
        Row[] rows = Row.values();
        if (input.up()) focus = rows[Math.floorMod(focus.ordinal() - 1, rows.length)];
        if (input.down()) focus = rows[(focus.ordinal() + 1) % rows.length];
        if (focus != before) {
            status = "";
            portError = false;
            cues.accept(MenuCue.NAVIGATE);
        }
        boolean toggle = input.left() || input.right() || input.accept();
        switch (focus) {
            case MASTER_SERVER -> {
                if (input.left() || input.right()) {
                    cycleMaster(input.left() ? -1 : 1);
                    changed();
                } else if (input.accept()) {
                    openEditor(focus);
                    cues.accept(MenuCue.CONFIRM);
                }
            }
            case MASTER_TLS -> {
                if (toggle) {
                    settings.setMasterTrustInsecure(!settings.masterTrustInsecure());
                    changed();
                }
            }
            case MINIMAP -> {
                if (toggle) {
                    settings.setMinimap(!settings.minimap());
                    changed();
                }
            }
            case CHAT_MODE -> {
                if (toggle) {
                    ChatMode[] modes = ChatMode.values();
                    int step = input.left() ? -1 : 1;
                    settings.setChatMode(modes[Math.floorMod(settings.chatMode().ordinal() + step, modes.length)]);
                    changed();
                }
            }
            case LOOK -> {
                if (input.accept()) {
                    profile = new ProfileView(settings, gameId, character, stockLine, this::changed, cues, messages);
                    cues.accept(MenuCue.CONFIRM);
                }
            }
            case RETRY_KEY -> {
                if (input.accept()) {
                    capturingKey = true;
                    cues.accept(MenuCue.CONFIRM);
                }
            }
            case BACK -> {
                if (input.accept()) {
                    closeRequested = true;
                    cues.accept(MenuCue.CANCEL);
                }
            }
            default -> {
                if (input.accept()) {
                    openEditor(focus);
                    cues.accept(MenuCue.CONFIRM);
                }
            }
        }
    }

    private void openEditor(Row row) {
        editing = row;
        editor = switch (row) {
            case DISPLAY_NAME -> TextEntry.name(t("settings.editor.display_name.title", "DISPLAY NAME"),
                            settings.displayName())
                    .withMessages(messages)
                    .withPrompt(t("settings.editor.display_name.prompt", "Shown to other racers, in any script"));
            case HOST_PORT -> new TextEntry(t("settings.editor.host_port.title", "HOST PORT (1-65535)"),
                    Integer.toString(settings.hostPort()), 5, "").withMessages(messages);
            // Brackets admit IPv6 literal URLs such as wss://[2001:db8::5]:27900/master.
            case MASTER_SERVER -> new TextEntry(t("settings.editor.master.title", "MASTER SERVER"),
                    settings.customMasterText(), TimeAttackSettings.MAX_TEXT_LENGTH, ".:/-_[]")
                    .withMessages(messages)
                    .withPrompt(t("settings.editor.master.prompt",
                            "Host name or wss:// URL. Empty: build default"));
            default -> throw new IllegalStateException("Row " + row + " has no editor");
        };
    }

    private void acceptEdit() {
        String value = editor.text();
        Row row = editing;
        editor = null;
        editing = null;
        switch (row) {
            case DISPLAY_NAME -> settings.setDisplayName(value);
            case MASTER_SERVER -> settings.setMasterSelection(MasterSelection.typed(value));
            case HOST_PORT -> {
                int port;
                try {
                    port = Integer.parseInt(value);
                    settings.setHostPort(port);
                } catch (IllegalArgumentException e) {
                    status = t("settings.status.port_invalid", "Port must be 1-65535");
                    portError = true;
                    cues.accept(MenuCue.ERROR);
                    return;
                }
            }
            default -> { }
        }
        changed();
    }

    private void changed() {
        changed.run();
        status = t("settings.status.changed", "Changed");
        portError = false;
        cues.accept(MenuCue.CONFIRM);
    }

    /** True once after the player backs out of the page. */
    public boolean consumeCloseRequested() {
        boolean result = closeRequested;
        closeRequested = false;
        return result;
    }

    /** True while a text field (name, port, master server) takes keyboard text. */
    public boolean isEditingText() {
        return editor != null || capturingKey || (profile != null && profile.isEditingText());
    }

    Row focusedRow() {
        return focus;
    }

    public void draw(SceneCanvas canvas) {
        int width = canvas.width();
        if (capturingKey) {
            MenuPage.page(canvas, t("settings.retry_key.title", "RETRY KEY"), null,
                    t("settings.retry_key.subtitle", "Press the key that restarts the act"));
            int y = MenuPage.BODY_TOP + 6;
            String currentKey = t("settings.retry_key.current", "Current key");
            LocalizedText.drawBody(canvas, currentKey, MenuPage.MARGIN + 6, y, MenuPage.MUTED);
            MenuPage.cap(canvas, MenuPage.MARGIN + 6 + LocalizedText.bodyWidth(canvas, currentKey) + 8, y + 1,
                    RetryKey.label(settings.retryKey()));
            MenuPage.notice(canvas, MenuPage.Tone.INFO,
                    t("settings.retry_key.help", "Letters, digits and function keys can be used."),
                    MenuPage.MARGIN + 6, y + 22, width - 28, lang());
            MenuPage.footer(canvas, "", MenuPage.TEXT, List.of(MenuPage.hint("ESC", t("common.cancel", "Cancel"))));
            return;
        }
        if (editor != null) {
            editor.draw(canvas);
            return;
        }
        if (profile != null) {
            profile.draw(canvas);
            return;
        }
        if (reader.draw(canvas)) return;
        MenuPage.page(canvas, t("settings.title", "SETTINGS"), t("mode.time_attack", "Time Attack"),
                t("settings.subtitle", "Your name, controls and multiplayer"));
        String lName = t("settings.row.name", "Name");
        String lLook = t("settings.row.look", "Look");
        String lPort = t("settings.row.host_port", "Host port");
        String lMaster = t("settings.row.master_server", "Master server");
        String lTls = t("settings.row.master_tls", "Master TLS");
        String lMinimap = t("settings.row.minimap", "Minimap");
        String lRetry = t("settings.row.retry_key", "Retry key");
        String lChat = t("settings.row.room_chat", "Room chat");
        List<String> labels = List.of(lName, lLook, lPort, lMaster, lTls, lMinimap, lRetry, lChat);
        int valueX = MenuPage.MARGIN + 6 + MenuPage.labelColumn(canvas, labels);
        if (settings.displayName().isBlank()) {
            row(canvas, Row.DISPLAY_NAME, valueX, lName,
                    t("settings.value.name_not_set", "Not set (identity prefix)"), MenuPage.DIM, false);
        } else {
            row(canvas, Row.DISPLAY_NAME, valueX, lName, "", MenuPage.TEXT, false);
            NameFont.draw(canvas, NameFont.fit(settings.displayName(), width - valueX - 14), valueX,
                    y(Row.DISPLAY_NAME), settings.appearanceFor(gameId, character).nameArgb());
        }
        row(canvas, Row.LOOK, valueX, lLook, LookPresets.label(settings, gameId, character, messages), MenuPage.TEXT, false);
        row(canvas, Row.HOST_PORT, valueX, lPort, Integer.toString(settings.hostPort()), MenuPage.TEXT, false);
        row(canvas, Row.MASTER_SERVER, valueX, lMaster, masterLabel(),
                settings.masterAddress().isEmpty() ? MenuPage.DIM : MenuPage.TEXT, true);
        row(canvas, Row.MASTER_TLS, valueX, lTls,
                settings.masterTrustInsecure()
                        ? t("settings.value.tls_insecure", "Trust any (local testing)")
                        : t("settings.value.tls_verify", "Verify certificate"),
                settings.masterTrustInsecure() ? MenuPage.AMBER : MenuPage.TEXT, true);
        row(canvas, Row.MINIMAP, valueX, lMinimap,
                settings.minimap() ? t("common.on", "On") : t("common.off", "Off"), MenuPage.TEXT, true);
        row(canvas, Row.RETRY_KEY, valueX, lRetry, "", MenuPage.TEXT, false);
        MenuPage.cap(canvas, valueX, y(Row.RETRY_KEY) + 1, RetryKey.label(settings.retryKey()));
        row(canvas, Row.CHAT_MODE, valueX, lChat, chatModeLabel(settings.chatMode()), MenuPage.TEXT, true);
        MenuPage.action(canvas, y(Row.BACK), t("common.back", "Back"), focus == Row.BACK, true);
        String outcome = settings.publicationNotice(messages);
        String outcomeId = settings.publicationNoticeId();
        boolean useStatus = portError || outcome.isEmpty();
        String message = useStatus ? status : outcome;
        int noteY = y(Row.BACK) + MenuPage.ROW_H + 5;
        if (message.isEmpty()) {
            MenuPage.notice(canvas, MenuPage.Tone.INFO,
                    t("settings.note.chat_filters", "Chat filters and hiding are in Settings > Gameplay"),
                    MenuPage.MARGIN + 6, noteY, width - 28, lang());
        } else {
            MenuPage.Tone tone = portError ? MenuPage.Tone.ERROR
                    : (useStatus || "settings.pub.saved".equals(outcomeId)) ? MenuPage.Tone.GOOD
                    : MenuPage.Tone.WARNING;
            MenuPage.notice(canvas, tone, message, MenuPage.MARGIN + 6, noteY, width - 28, lang());
        }
        List<MenuPage.Hint> hints = new java.util.ArrayList<>();
        hints.add(MenuPage.hint(MenuPage.ARROWS_UD, t("common.choose", "Choose")));
        switch (focus) {
            case MASTER_SERVER -> {
                hints.add(MenuPage.hint(MenuPage.ARROWS_LR, t("settings.hint.mode", "Mode")));
                hints.add(MenuPage.hint(keys.confirm(), t("common.edit", "Edit")));
            }
            case MASTER_TLS, MINIMAP, CHAT_MODE -> hints.add(MenuPage.hint(MenuPage.ARROWS_LR, t("common.change", "Change")));
            case LOOK -> hints.add(MenuPage.hint(keys.confirm(), t("common.open", "Open")));
            case RETRY_KEY -> hints.add(MenuPage.hint(keys.confirm(), t("settings.hint.rebind", "Rebind")));
            case BACK -> { }
            default -> hints.add(MenuPage.hint(keys.confirm(), t("common.edit", "Edit")));
        }
        hints.add(MenuPage.hint(keys.back(), t("common.back", "Back")));
        MenuPage.footerWithDetails(canvas, keys, "", MenuPage.TEXT, hints, messages);
    }

    /** Build default, then the last custom text when there is one, then Off. */
    private void cycleMaster(int step) {
        List<MasterSelection> modes = new java.util.ArrayList<>();
        modes.add(new MasterSelection.BuildDefault());
        if (!settings.customMasterText().isEmpty()) modes.add(new MasterSelection.Custom(settings.customMasterText()));
        modes.add(new MasterSelection.Off());
        int current = modes.indexOf(settings.masterSelection());
        settings.setMasterSelection(modes.get(Math.floorMod(Math.max(current, 0) + step, modes.size())));
    }

    /** "Build default (multi-dev.openggf.com)", the custom text, or "Off (LAN only)". */
    String masterLabel() {
        return switch (settings.masterSelection()) {
            case MasterSelection.BuildDefault ignored -> settings.buildDefaultMaster().isEmpty()
                    ? t("settings.value.master_default_none", "Build default (none)")
                    : t("settings.value.master_default", Map.of("address", settings.buildDefaultMaster()),
                            "Build default (" + settings.buildDefaultMaster() + ")");
            case MasterSelection.Custom custom -> custom.address();
            case MasterSelection.Off ignored -> t("settings.value.master_off", "Off (LAN only)");
        };
    }

    private static int y(Row row) {
        return MenuPage.BODY_TOP - 2 + row.ordinal() * MenuPage.ROW_H;
    }

    private void row(SceneCanvas canvas, Row row, int valueX, String label, String value, int valueColour,
                     boolean stepper) {
        MenuPage.field(canvas, y(row), valueX, label, value, valueColour, focus == row, stepper);
    }
    /** The page's complete text: every value as the rows show it, whole. */
    private FullTextReader.Text detailsText() {
        String outcome = settings.publicationNotice(messages);
        return FullTextReader.Text.of(t("settings.title", "SETTINGS"),
                        t("settings.subtitle", "Your name, controls and multiplayer"))
                .field(t("settings.row.name", "Name"), settings.displayName().isBlank()
                        ? t("settings.value.name_not_set", "Not set (identity prefix)") : settings.displayName())
                .field(t("settings.row.look", "Look"), LookPresets.label(settings, gameId, character, messages))
                .field(t("settings.row.host_port", "Host port"), Integer.toString(settings.hostPort()))
                .field(t("settings.row.master_server", "Master server"), masterLabel())
                .field(t("settings.row.master_tls", "Master TLS"), settings.masterTrustInsecure()
                        ? t("settings.value.tls_insecure", "Trust any (local testing)")
                        : t("settings.value.tls_verify", "Verify certificate"))
                .field(t("settings.row.minimap", "Minimap"),
                        settings.minimap() ? t("common.on", "On") : t("common.off", "Off"))
                .field(t("settings.row.retry_key", "Retry key"), RetryKey.label(settings.retryKey()))
                .field(t("settings.row.room_chat", "Room chat"), chatModeLabel(settings.chatMode()))
                .field(t("common.status", "Status"), portError || outcome.isEmpty() ? status : outcome)
                .line(t("settings.note.chat_filters", "Chat filters and hiding are in Settings > Gameplay"));
    }

    java.util.List<String> detailsVisibleLines() { return reader.visibleLines(); }

    int detailsFirstLine() { return reader.firstVisibleLine(); }

}
