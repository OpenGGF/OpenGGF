package openggf.timeattack;

import com.openggf.mods.ModMessages;
import com.openggf.mods.scene.SceneCanvas;
import com.openggf.net.protocol.ChatMode;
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
    private int scrollFirst;
    private TextEntry editor;
    private Row editing;
    private boolean capturingKey;
    private LocalizedText.Message status = LocalizedText.Message.empty();
    private boolean portError;
    private final FullTextReader reader;
    private boolean closeRequested;
    private MenuPage.Keys keys = MenuPage.Keys.keyboard();
    private final boolean online;

    /** The rows this host shows, in order. */
    Row[] rows() {
        if (online) return Row.values();
        return new Row[] { Row.LOOK, Row.MINIMAP, Row.RETRY_KEY, Row.BACK };
    }

    private static int indexOf(Row[] rows, Row row) {
        for (int i = 0; i < rows.length; i++) if (rows[i] == row) return i;
        return 0;
    }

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
        this(settings, changed, cues, gameId, character, stockLine, messages, TimeAttackScene.onlineRacingSupported());
    }

    /**
     * @param online false on a solo-only host (Android), which leaves out the rows that only
     *               matter online: name, host port, master server, master TLS and room chat
     */
    SettingsView(TimeAttackSettings settings, Runnable changed, Consumer<MenuCue> cues,
                 String gameId, String character, int[] stockLine, ModMessages messages, boolean online) {
        this.online = online;
        this.focus = rows()[0];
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
            if (input.back()) {
                capturingKey = false;
                cues.accept(MenuCue.CANCEL);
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
        Row[] rows = rows();
        if (input.up()) focus = rows[Math.floorMod(indexOf(rows, focus) - 1, rows.length)];
        if (input.down()) focus = rows[(indexOf(rows, focus) + 1) % rows.length];
        if (focus != before) {
            status = LocalizedText.Message.empty();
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
                    profile = new ProfileView(settings, gameId, character, stockLine, this::changed, cues, messages, online);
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
                    status = LocalizedText.Message.of("settings.status.port_invalid", "Port must be 1-65535");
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
        status = LocalizedText.Message.of("settings.status.changed", "Changed");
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

    public void draw(SceneCanvas canvas, MenuPage.Keys sceneKeys) {
        keys = sceneKeys;
        draw(canvas);
    }

    public void draw(SceneCanvas canvas) {
        int width = canvas.width();
        if (capturingKey) {
            String sub = t("settings.retry_key.subtitle", "Press the key that restarts the act");
            MenuPage.page(canvas, t("settings.retry_key.title", "RETRY KEY"), null, sub);
            int y = MenuPage.bodyTop(sub) + 6;
            String currentKey = t("settings.retry_key.current", "Current key");
            int keyRowH = MenuPage.rowHeight(currentKey);
            LocalizedText.drawBody(canvas, currentKey, MenuPage.MARGIN + 6, y, MenuPage.MUTED);
            MenuPage.cap(canvas, MenuPage.MARGIN + 6 + LocalizedText.bodyWidth(canvas, currentKey) + 8,
                    y + Math.max(1, (keyRowH - 10) / 2), RetryKey.label(settings.retryKey()));
            MenuPage.notice(canvas, MenuPage.Tone.INFO,
                    t("settings.retry_key.help", "Letters, digits and function keys can be used."),
                    MenuPage.MARGIN + 6, y + Math.max(22, keyRowH + 8), width - 28, lang());
            MenuPage.footer(canvas, "", MenuPage.TEXT, List.of(MenuPage.hint(keys.back(), t("common.cancel", "Cancel"))));
            return;
        }
        if (editor != null) {
            editor.draw(canvas, keys);
            return;
        }
        if (profile != null) {
            profile.draw(canvas, keys);
            return;
        }
        if (reader.draw(canvas, keys)) return;
        String subtitle = t("settings.subtitle", "Your name, controls and multiplayer");
        MenuPage.page(canvas, t("settings.title", "SETTINGS"), t("mode.time_attack", "Time Attack"), subtitle);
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
        String backLabel = t("common.back", "Back");
        int rowH = Math.max(MenuPage.rowHeight(labels.toArray(String[]::new)), MenuPage.rowHeight(backLabel));
        int listTop = MenuPage.bodyTop(subtitle) - 2;
        Row[] allRows = rows();
        int noticeReserve = rowH > MenuPage.ROW_H ? rowH + 6 : MenuPage.ROW_H + 8;
        int visibleRows = Math.max(1, Math.min(allRows.length, (MenuPage.FOOTER_Y - 2 - listTop - noticeReserve) / rowH));
        scrollFirst = MenuPage.scrollFirst(scrollFirst, indexOf(allRows, focus), allRows.length, visibleRows);
        int y = listTop;
        for (int i = scrollFirst; i < Math.min(allRows.length, scrollFirst + visibleRows); i++) {
            Row r = allRows[i];
            switch (r) {
                case DISPLAY_NAME -> {
                    if (settings.displayName().isBlank()) {
                        MenuPage.field(canvas, y, rowH, valueX, lName,
                                t("settings.value.name_not_set", "Not set (identity prefix)"), MenuPage.DIM,
                                focus == r, false);
                    } else {
                        MenuPage.field(canvas, y, rowH, valueX, lName, "", MenuPage.TEXT, focus == r, false);
                        LocalizedText.drawBodyInRow(canvas, LocalizedText.fitBody(canvas, settings.displayName(),
                                width - valueX - 14, lang()), valueX, y, rowH,
                                settings.appearanceFor(gameId, character).nameArgb());
                    }
                }
                case LOOK -> MenuPage.field(canvas, y, rowH, valueX, lLook,
                        LookPresets.label(settings, gameId, character, messages), MenuPage.TEXT, focus == r, false);
                case HOST_PORT -> MenuPage.field(canvas, y, rowH, valueX, lPort,
                        Integer.toString(settings.hostPort()), MenuPage.TEXT, focus == r, false);
                case MASTER_SERVER -> MenuPage.field(canvas, y, rowH, valueX, lMaster, masterLabel(),
                        settings.masterAddress().isEmpty() ? MenuPage.DIM : MenuPage.TEXT, focus == r, true);
                case MASTER_TLS -> MenuPage.field(canvas, y, rowH, valueX, lTls,
                        settings.masterTrustInsecure()
                                ? t("settings.value.tls_insecure", "Trust any (local testing)")
                                : t("settings.value.tls_verify", "Verify certificate"),
                        settings.masterTrustInsecure() ? MenuPage.AMBER : MenuPage.TEXT, focus == r, true);
                case MINIMAP -> MenuPage.field(canvas, y, rowH, valueX, lMinimap,
                        settings.minimap() ? t("common.on", "On") : t("common.off", "Off"),
                        MenuPage.TEXT, focus == r, true);
                case RETRY_KEY -> {
                    MenuPage.field(canvas, y, rowH, valueX, lRetry, "", MenuPage.TEXT, focus == r, false);
                    MenuPage.cap(canvas, valueX, y + Math.max(1, (rowH - 10) / 2), RetryKey.label(settings.retryKey()));
                }
                case CHAT_MODE -> MenuPage.field(canvas, y, rowH, valueX, lChat,
                        chatModeLabel(settings.chatMode()), MenuPage.TEXT, focus == r, true);
                case BACK -> MenuPage.action(canvas, y, rowH, backLabel, focus == r, true);
            }
            y += rowH;
        }
        MenuPage.scrollbar(canvas, width - MenuPage.MARGIN - 3, listTop,
                Math.min(allRows.length, visibleRows) * rowH, scrollFirst, visibleRows, allRows.length);
        String outcome = settings.publicationNotice(messages);
        String outcomeId = settings.publicationNoticeId();
        boolean useStatus = portError || outcome.isEmpty();
        String message = useStatus ? status.resolve(messages) : outcome;
        int noteY = y + (rowH > MenuPage.ROW_H ? 3 : 5);
        int noteLines = Math.max(1, (MenuPage.FOOTER_Y - 1 - noteY) / rowH);
        if (message.isEmpty()) {
            MenuPage.icon(canvas, MenuPage.Tone.INFO, MenuPage.MARGIN + 6, noteY + Math.max(3, (rowH - 7) / 2));
            MenuPage.paragraph(canvas,
                    t("settings.note.chat_filters", "Chat filters and hiding are in Settings > Gameplay"),
                    MenuPage.MARGIN + 16, noteY, width - 38, noteLines, MenuPage.MUTED, lang());
        } else {
            MenuPage.Tone tone = portError ? MenuPage.Tone.ERROR
                    : (useStatus || "settings.pub.saved".equals(outcomeId)) ? MenuPage.Tone.GOOD
                    : MenuPage.Tone.WARNING;
            MenuPage.icon(canvas, tone, MenuPage.MARGIN + 6, noteY + Math.max(3, (rowH - 7) / 2));
            MenuPage.paragraph(canvas, message, MenuPage.MARGIN + 16, noteY, width - 38, noteLines,
                    MenuPage.colour(tone), lang());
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

    /** The page's complete text: every value as the rows show it, whole. */
    private FullTextReader.Text detailsText() {
        String outcome = settings.publicationNotice(messages);
        FullTextReader.Text text = FullTextReader.Text.of(t("settings.title", "SETTINGS"),
                t("settings.subtitle", "Your name, controls and multiplayer"));
        if (online) text = text.field(t("settings.row.name", "Name"), settings.displayName().isBlank()
                ? t("settings.value.name_not_set", "Not set (identity prefix)") : settings.displayName());
        text = text.field(t("settings.row.look", "Look"), LookPresets.label(settings, gameId, character, messages));
        if (online) text = text.field(t("settings.row.host_port", "Host port"), Integer.toString(settings.hostPort()))
                .field(t("settings.row.master_server", "Master server"), masterLabel())
                .field(t("settings.row.master_tls", "Master TLS"), settings.masterTrustInsecure()
                        ? t("settings.value.tls_insecure", "Trust any (local testing)")
                        : t("settings.value.tls_verify", "Verify certificate"));
        text = text.field(t("settings.row.minimap", "Minimap"),
                        settings.minimap() ? t("common.on", "On") : t("common.off", "Off"))
                .field(t("settings.row.retry_key", "Retry key"), RetryKey.label(settings.retryKey()));
        if (online) text = text.field(t("settings.row.room_chat", "Room chat"), chatModeLabel(settings.chatMode()));
        text = text.field(t("common.status", "Status"), portError || outcome.isEmpty() ? status.resolve(messages) : outcome);
        return online ? text.line(t("settings.note.chat_filters", "Chat filters and hiding are in Settings > Gameplay")) : text;
    }

    java.util.List<String> detailsVisibleLines() { return reader.visibleLines(); }

    int detailsFirstLine() { return reader.firstVisibleLine(); }

}
