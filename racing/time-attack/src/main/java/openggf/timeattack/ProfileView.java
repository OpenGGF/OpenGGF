package openggf.timeattack;

import com.openggf.mods.ModMessages;
import com.openggf.mods.run.CharacterLooks;
import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.ui.NameFont;
import com.openggf.mods.ui.CompactFont;
import com.openggf.net.identity.PlayerAppearance;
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
import java.util.TreeMap;
import java.util.function.Consumer;

/**
 * The player profile page: display name and look. The look is a base colour (the colour of the
 * player's name and ghost) chosen from {@link LookPresets} or set channel by channel over the Mega
 * Drive's 512 colours (three bits each of red, green and blue), plus an optional custom palette
 * for the character being raced: any of the 16 entries of its palette line can be given its own
 * colour. Without one the character's body ramp follows the base colour.
 *
 * <p>The page edits a copy; SAVE writes the name, base colour and this character's palette to
 * the settings and runs the owner's callback (which saves them and, in a race lobby, announces
 * the new profile). Back or CANCEL discards the copy.
 */
public final class ProfileView {
    private static final int DIM = 0xFF8C8C8C;
    private static final int PLATE = 0xE0060A14;
    private static final int STOCK_SWATCH = 0xFF283040;
    private static final int RAMP_MARK = 0xFFFFDD67;
    /** From the name plate's top to the first row. */
    private static final int ROWS_TOP = 22;
    /** Top of the palette's swatches, and what they and the marks under them take. */
    private static final int SWATCH_Y = 174;
    private static final int SWATCH_H = 17;
    /** Azure: the starting base colour when a custom edit begins from the stock look. */
    private static final int DEFAULT_BASE = 0x0E62;

    enum Row { NAME, PRESET, EDIT, RED, GREEN, BLUE, SAVE, CANCEL }

    private final TimeAttackSettings settings;
    private final String gameId;
    private final String character;
    private final Runnable saved;
    private final Consumer<MenuCue> cues;
    private final ModMessages messages;
    private final int[] ramp;
    /** The character's ROM palette line as Mega Drive colour words, or null when the ROM cannot supply it. */
    private final int[] stockLine;
    private String name;
    private final FullTextReader reader;
    private int base;
    /** Entry index to colour; null while the palette follows the base colour. */
    private Map<Integer, Integer> custom;
    /** -1 edits the base colour, 1..15 a palette entry. */
    private int target = -1;
    private Row focus = Row.PRESET;
    /** First row shown, for scripts whose taller rows do not all fit. */
    private int scroll;
    private MenuPage.Keys keys = MenuPage.Keys.keyboard();
    private TextEntry nameEditor;
    private boolean closeRequested;
    private boolean savedOnce;
    private final boolean online;

    /** The rows this host shows; a solo-only host has no use for the name other racers see. */
    Row[] rows() {
        if (online) return Row.values();
        return java.util.Arrays.stream(Row.values()).filter(r -> r != Row.NAME).toArray(Row[]::new);
    }

    private static int indexOf(Row[] rows, Row row) {
        for (int i = 0; i < rows.length; i++) if (rows[i] == row) return i;
        return 0;
    }

    /**
     * @param gameId    the game whose character the palette belongs to, or null
     * @param character the character being raced, or null when none is chosen (base colour only)
     * @param saved     runs after SAVE has written the settings
     */
    public ProfileView(TimeAttackSettings settings, String gameId, String character,
                       Runnable saved, Consumer<MenuCue> cues) {
        this(settings, gameId, character, null, saved, cues);
    }

    /**
     * @param stockLine the character's 16-entry ROM palette line as Mega Drive colour words, shown
     *                  for entries without an override and used as the starting colour when one is
     *                  edited; null when the ROM cannot supply it (stock entries then show as dots)
     */
    public ProfileView(TimeAttackSettings settings, String gameId, String character, int[] stockLine,
                       Runnable saved, Consumer<MenuCue> cues) {
        this(settings, gameId, character, stockLine, saved, cues, null);
    }

    public ProfileView(TimeAttackSettings settings, String gameId, String character, int[] stockLine,
                       Runnable saved, Consumer<MenuCue> cues, ModMessages messages) {
        this(settings, gameId, character, stockLine, saved, cues, messages, TimeAttackScene.onlineRacingSupported());
    }

    /** @param online false on a solo-only host, which leaves out the Name row only other racers see */
    ProfileView(TimeAttackSettings settings, String gameId, String character, int[] stockLine,
                Runnable saved, Consumer<MenuCue> cues, ModMessages messages, boolean online) {
        this.online = online;
        this.stockLine = stockLine == null || stockLine.length != 16 || character == null ? null : stockLine.clone();
        this.settings = Objects.requireNonNull(settings, "settings");
        this.gameId = gameId;
        this.character = gameId == null ? null : character;
        this.saved = Objects.requireNonNull(saved, "saved");
        this.cues = Objects.requireNonNull(cues, "cues");
        this.messages = messages;
        this.reader = new FullTextReader(messages);
        this.ramp = this.character == null ? new int[0] : CharacterLooks.bodyRamp(gameId, this.character);
        name = settings.displayName();
        base = settings.lookBase();
        List<PlayerAppearance.Entry> stored = this.character == null ? null
                : settings.customPalette(gameId, this.character);
        if (stored != null) {
            custom = new TreeMap<>();
            stored.forEach(entry -> custom.put(entry.index(), entry.colour()));
        }
    }

    private String t(String id, String fallback) { return messages == null ? fallback : messages.text(id); }

    private String t(String id, Map<String, ?> args, String fallback) {
        return messages == null ? fallback : messages.text(id, args);
    }

    private String lang() { return messages == null ? "en" : messages.languageTag(); }

    public void update(ViewInput input) {
        keys = MenuPage.Keys.of(input, keys);
        if (nameEditor != null) {
            switch (nameEditor.update(input)) {
                case ACCEPTED -> {
                    name = nameEditor.acceptedName();
                    nameEditor = null;
                    cues.accept(MenuCue.CONFIRM);
                }
                case CANCELLED -> {
                    nameEditor = null;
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
        Row[] rows = rows();
        Row before = focus;
        if (input.up()) focus = rows[Math.floorMod(indexOf(rows, focus) - 1, rows.length)];
        if (input.down()) focus = rows[(indexOf(rows, focus) + 1) % rows.length];
        if (focus != before) cues.accept(MenuCue.NAVIGATE);
        int delta = input.left() ? -1 : input.right() ? 1 : 0;
        switch (focus) {
            case NAME -> {
                if (input.accept()) {
                    nameEditor = TextEntry.name(t("settings.editor.display_name.title", "DISPLAY NAME"), name)
                            .withMessages(messages)
                            .withPrompt(t("settings.editor.display_name.prompt",
                                    "Shown to other racers, in any script"));
                    cues.accept(MenuCue.CONFIRM);
                }
            }
            case PRESET -> {
                if (delta != 0) {
                    stepPreset(delta);
                    cues.accept(MenuCue.NAVIGATE);
                }
            }
            case EDIT -> {
                if (delta != 0 && character != null) {
                    target = target + delta < -1 ? 15 : target + delta > 15 ? -1 : target + delta;
                    if (target == 0) target = delta > 0 ? 1 : -1; // entry 0 is transparent
                    cues.accept(MenuCue.NAVIGATE);
                }
                if (input.accept()) {
                    if (target > 0) {
                        restoreStock(target);
                        cues.accept(MenuCue.CONFIRM);
                    } else {
                        cues.accept(MenuCue.ERROR);
                    }
                }
            }
            case RED, GREEN, BLUE -> {
                if (delta != 0) {
                    if (adjust(focus, delta)) cues.accept(MenuCue.NAVIGATE);
                }
            }
            case SAVE -> {
                if (input.accept()) save();
            }
            case CANCEL -> {
                if (input.accept()) {
                    closeRequested = true;
                    cues.accept(MenuCue.CANCEL);
                }
            }
        }
    }

    private void stepPreset(int delta) {
        List<LookPresets.Preset> presets = LookPresets.all();
        LookPresets.Preset current = custom == null ? LookPresets.forBase(base) : null;
        int index = current == null ? (delta > 0 ? -1 : presets.size()) : presets.indexOf(current);
        LookPresets.Preset next = presets.get(Math.floorMod(index + delta, presets.size()));
        base = next.baseColour();
        custom = null;
        target = -1;
    }

    /** Moves one channel of the edited colour; false at the channel's limit. */
    private boolean adjust(Row channel, int delta) {
        int shift = switch (channel) {
            case RED -> 1;
            case GREEN -> 5;
            default -> 9;
        };
        int candidate = base == PlayerAppearance.NO_BASE_COLOUR ? DEFAULT_BASE : base;
        int colour = target < 0 ? candidate : appearance().colourAt(target, stockLine != null ? stockLine[target] : candidate);
        int level = (colour >> shift) & 7;
        int moved = Math.clamp(level + delta, 0, 7);
        if (moved == level) return false;
        base = candidate;
        int updated = (colour & ~(7 << shift)) | moved << shift;
        if (target < 0) {
            base = updated;
        } else {
            materializeCustom();
            custom.put(target, updated);
        }
        return true;
    }

    private void restoreStock(int index) {
        if (base == PlayerAppearance.NO_BASE_COLOUR) return;
        materializeCustom();
        custom.remove(index);
    }

    /** Turns a preset ramp into explicit entries so single entries can change. */
    private void materializeCustom() {
        if (custom != null) return;
        List<PlayerAppearance.Entry> ramp = appearance().palette(); // read before custom stops being null
        custom = new TreeMap<>();
        for (PlayerAppearance.Entry entry : ramp) custom.put(entry.index(), entry.colour());
    }

    private void save() {
        settings.setDisplayName(name);
        settings.setLookBase(base);
        if (character != null) {
            settings.setCustomPalette(gameId, character, custom == null || base == PlayerAppearance.NO_BASE_COLOUR
                    ? null : entries());
        }
        savedOnce = true;
        closeRequested = true;
        cues.accept(MenuCue.CONFIRM);
        saved.run();
    }

    private List<PlayerAppearance.Entry> entries() {
        List<PlayerAppearance.Entry> list = new ArrayList<>();
        custom.forEach((index, colour) -> list.add(new PlayerAppearance.Entry(index, colour)));
        return list;
    }

    /** The look being edited, in canonical form. */
    public PlayerAppearance appearance() {
        if (base == PlayerAppearance.NO_BASE_COLOUR) return PlayerAppearance.STOCK;
        if (custom != null) return new PlayerAppearance(base, entries());
        if (character == null) return new PlayerAppearance(base, List.of());
        return CharacterLooks.withBaseColour(gameId, character, base);
    }

    /** The name being edited. */
    public String name() {
        return name;
    }

    /** True once after the page closes. */
    public boolean consumeCloseRequested() {
        boolean result = closeRequested;
        closeRequested = false;
        return result;
    }

    /** True when the page closed through SAVE. */
    public boolean wasSaved() {
        return savedOnce;
    }

    /** True while the name field takes keyboard text. */
    public boolean isEditingText() {
        return nameEditor != null;
    }

    Row focusedRow() {
        return focus;
    }

    public void draw(SceneCanvas canvas, MenuPage.Keys sceneKeys) {
        keys = sceneKeys;
        draw(canvas);
    }

    public void draw(SceneCanvas canvas) {
        if (nameEditor != null) {
            nameEditor.draw(canvas, keys);
            return;
        }
        if (reader.draw(canvas, keys)) return;
        int width = canvas.width();
        PlayerAppearance look = appearance();
        String who = character == null ? null : MenuPage.words(character.toUpperCase(java.util.Locale.ROOT));
        String subtitle = who == null
                ? t("profile.subtitle.name_only", "Your name and its colour")
                : t("profile.subtitle.character", Map.of("character", who), "Your name and " + who + "'s colours");
        MenuPage.page(canvas, t("profile.title", "PLAYER PROFILE"),
                character == null ? null : MenuPage.gameName(gameId), subtitle);
        // The name as other racers will see it over the ghost.
        int plateY = MenuPage.bodyTop(subtitle) - 2;
        canvas.fill(MenuPage.MARGIN, plateY, width - 2 * MenuPage.MARGIN, 18, PLATE);
        canvas.fill(MenuPage.MARGIN, plateY, 3, 18, swatch(base == PlayerAppearance.NO_BASE_COLOUR ? -1 : base));
        if (name.isEmpty()) {
            LocalizedText.drawBodyInRow(canvas, t("profile.no_name", "No name yet"), MenuPage.MARGIN + 8, plateY, 18,
                    MenuPage.DIM);
        } else if (LocalizedText.needsShaping(name)) {
            LocalizedText.drawBodyInRow(canvas, LocalizedText.fitBody(canvas, name, width - 36, lang()),
                    MenuPage.MARGIN + 8, plateY, 18, look.nameArgb());
        } else {
            NameText.shadowed(canvas, NameFont.fit(name, width - 36), MenuPage.MARGIN + 8, plateY + 2, look.nameArgb());
        }
        String previewLabel = t("profile.preview", "PREVIEW");
        LocalizedText.drawCompact(canvas, previewLabel,
                width - MenuPage.MARGIN - 6 - LocalizedText.compactWidth(canvas, previewLabel),
                plateY + 6, MenuPage.FAINT);
        String nameLbl = t("profile.row.name", "Name");
        String lookLbl = t("profile.row.look", "Look");
        String editLbl = t("profile.row.edit", "Edit");
        String redLbl = t("profile.row.red", "Red");
        String greenLbl = t("profile.row.green", "Green");
        String blueLbl = t("profile.row.blue", "Blue");
        String saveLbl = t("common.save", "Save");
        String discardLbl = t("profile.row.discard", "Discard changes");
        int valueX = MenuPage.MARGIN + 6 + MenuPage.labelColumn(canvas, List.of(nameLbl, lookLbl, editLbl, redLbl, greenLbl, blueLbl));
        int rowH = MenuPage.rowHeight(nameLbl, lookLbl, editLbl, redLbl, greenLbl, blueLbl, saveLbl, discardLbl);
        // Taller rows push the palette down to the footer, without its legend (the details page has it), and scroll.
        boolean legend = rowH == MenuPage.ROW_H;
        int swatchY = legend ? SWATCH_Y : MenuPage.FOOTER_Y - SWATCH_H;
        int firstRowY = plateY + ROWS_TOP;
        Row[] rows = rows();
        int rowsBottom = character == null ? MenuPage.FOOTER_Y : swatchY - 2;
        int visible = Math.clamp((rowsBottom - firstRowY) / rowH, 1, rows.length);
        scroll = MenuPage.scrollFirst(scroll, indexOf(rows, focus), rows.length, visible);
        int colour = target < 0 ? base : look.colourAt(target, stock(target));
        for (int i = scroll; i < scroll + visible; i++) {
            Row row = rows[i];
            int y = firstRowY + (i - scroll) * rowH;
            boolean focused = focus == row;
            switch (row) {
                case NAME -> MenuPage.field(canvas, y, rowH, valueX, nameLbl,
                        name.isEmpty() ? t("profile.value.choose_to_enter", "Choose to enter")
                                : t("profile.value.change", "Change"), MenuPage.TEXT, focused, false);
                case PRESET -> MenuPage.field(canvas, y, rowH, valueX, lookLbl, lookLabel(), MenuPage.TEXT, focused, true);
                case EDIT -> MenuPage.field(canvas, y, rowH, valueX, editLbl, editing(), MenuPage.TEXT, focused, character != null);
                case RED -> channel(canvas, y, rowH, valueX, redLbl, colour, 1, focused);
                case GREEN -> channel(canvas, y, rowH, valueX, greenLbl, colour, 5, focused);
                case BLUE -> {
                    channel(canvas, y, rowH, valueX, blueLbl, colour, 9, focused);
                    // The colour beside its three channels, under the next row's focus edge.
                    int swatchX = width - MenuPage.MARGIN - 52;
                    int top = y - 2 * rowH;
                    canvas.fill(swatchX - 1, top, 46, 3 * rowH, 0xFF000000);
                    canvas.fill(swatchX, top + 1, 44, 3 * rowH - 2, swatch(colour));
                }
                case SAVE -> MenuPage.action(canvas, y, rowH, saveLbl, focused, true);
                case CANCEL -> MenuPage.action(canvas, y, rowH, discardLbl, focused, true);
            }
        }
        MenuPage.scrollbar(canvas, width - MenuPage.MARGIN - 3, firstRowY, visible * rowH, scroll, visible, rows.length);
        drawPalette(canvas, look, swatchY, legend);
        List<MenuPage.Hint> hints = new java.util.ArrayList<>();
        hints.add(MenuPage.hint(MenuPage.ARROWS_UD, t("common.choose", "Choose")));
        switch (focus) {
            case NAME -> hints.add(MenuPage.hint(keys.confirm(), t("common.edit", "Edit")));
            case PRESET -> hints.add(MenuPage.hint(MenuPage.ARROWS_LR, t("profile.hint.look", "Look")));
            case EDIT -> {
                if (character != null) hints.add(MenuPage.hint(MenuPage.ARROWS_LR, t("profile.hint.entry", "Entry")));
                if (target > 0) hints.add(MenuPage.hint(keys.confirm(), t("profile.hint.rom_colour", "ROM colour")));
            }
            case RED, GREEN, BLUE -> hints.add(MenuPage.hint(MenuPage.ARROWS_LR, t("profile.hint.channel_range", "0-7")));
            case SAVE -> hints.add(MenuPage.hint(keys.confirm(), t("common.save", "Save")));
            case CANCEL -> hints.add(MenuPage.hint(keys.confirm(), t("profile.hint.discard", "Discard")));
        }
        hints.add(MenuPage.hint(keys.back(), t("profile.hint.discard", "Discard")));
        MenuPage.footerWithDetails(canvas, keys, "", MenuPage.TEXT, hints, messages);
    }

    /** What the colour rows edit: the name's colour or an entry of the palette. */
    private String editing() {
        return target < 0 ? t("profile.value.name_colour", "Name colour")
                : inRamp(target) ? t("profile.value.entry_body", Map.of("index", target), "Entry " + target + " (body)")
                : t("profile.value.entry", Map.of("index", target), "Entry " + target);
    }

    /** One of the edited colour's channels: its level from 0 to 7 and a meter. */
    private static void channel(SceneCanvas canvas, int y, int rowH, int valueX, String label, int colour, int shift,
                                boolean focused) {
        int level = colour < 0 ? -1 : (colour >> shift) & 7;
        int x = MenuPage.field(canvas, y, rowH, valueX, label, level < 0 ? "-" : Integer.toString(level),
                level < 0 ? MenuPage.DIM : MenuPage.TEXT, focused, true);
        int meterX = x + NameFont.width("7") + 14;
        int meterY = y + LocalizedText.rowInset(rowH, MenuPage.ROW_H) + 5;
        for (int segment = 0; segment < 7; segment++) {
            canvas.fill(meterX + segment * 5, meterY, 4, 3, segment < level ? MenuPage.CYAN : 0xFF1A2B5E);
        }
    }

    /** The character's 16-colour line: overridden entries in colour, stock ones dotted, body ramp marked. */
    private void drawPalette(SceneCanvas canvas, PlayerAppearance look, int swatchY, boolean legend) {
        if (character == null) return;
        int x0 = Math.max(8, (canvas.width() - 16 * 18) / 2);
        for (int index = 0; index < 16; index++) {
            int x = x0 + index * 18;
            int override = index == 0 ? -1 : look.colourAt(index, -1);
            int colour = override >= 0 ? override : index == 0 ? -1 : stock(index);
            if (index == target) canvas.fill(x - 2, swatchY - 2, 18, 16, MenuPage.GOLD);
            canvas.fill(x - 1, swatchY - 1, 16, 14, 0xFF000000);
            canvas.fill(x, swatchY, 14, 12, colour < 0 ? STOCK_SWATCH : swatch(colour));
            if (override < 0 && index > 0) {
                canvas.fill(x + 5, swatchY + 4, 4, 4, 0xFF000000); // follows the ROM
                canvas.fill(x + 6, swatchY + 5, 2, 2, DIM);
            }
            if (inRamp(index)) canvas.fill(x + 3, swatchY + 14, 8, 2, RAMP_MARK);
        }
        if (!legend) return;
        // The legend draws the same marks it explains. Without the ROM's palette line the dotted entries
        // still keep the game's colours in play; the page says it cannot show them instead of implying grey.
        int y = swatchY + SWATCH_H;
        int x = x0;
        String dotted = romColours() ? t("profile.legend.rom_colour", "ROM colour")
                : t("profile.legend.rom_unreadable", "ROM colour, not readable here");
        canvas.fill(x, y + 4, 4, 4, 0xFF000000);
        canvas.fill(x + 1, y + 5, 2, 2, DIM);
        LocalizedText.drawBody(canvas, dotted, x + 7, y, romColours() ? MenuPage.DIM : MenuPage.AMBER);
        x += 7 + LocalizedText.bodyWidth(canvas, dotted) + 12;
        canvas.fill(x, y + 6, 8, 2, RAMP_MARK);
        LocalizedText.drawBody(canvas, romColours() ? t("profile.legend.body_colours", "Body colours")
                : t("profile.legend.body_short", "Body"), x + 11, y, MenuPage.DIM);
    }

    /** True when the character's ROM palette line was read, so stock swatches show real colours. */
    boolean romColours() {
        return stockLine != null;
    }

    private String lookLabel() {
        if (base == PlayerAppearance.NO_BASE_COLOUR) return t("look.preset.classic", "Classic");
        if (custom != null) return t("look.custom_palette", "Custom palette");
        LookPresets.Preset preset = LookPresets.forBase(base);
        return preset != null ? LookPresets.name(preset, messages) : t("look.custom_colour", "Custom colour");
    }

    private int stock(int index) {
        return stockLine == null ? -1 : stockLine[index];
    }

    private boolean inRamp(int index) {
        for (int entry : ramp) if (entry == index) return true;
        return false;
    }

    private static int swatch(int colour) {
        return colour < 0 ? STOCK_SWATCH : 0xFF000000 | PlayerAppearance.rgb(colour);
    }

    /** The page's complete text: the name, the look and the entry being edited, as the rows show them. */
    private FullTextReader.Text detailsText() {
        String who = character == null ? null : MenuPage.words(character.toUpperCase(java.util.Locale.ROOT));
        int colour = target < 0 ? base : appearance().colourAt(target, stock(target));
        String channels = colour < 0 ? t("profile.details.not_set", "Not set")
                : t("profile.details.channels", Map.of("r", (colour >> 1) & 7, "g", (colour >> 5) & 7,
                        "b", (colour >> 9) & 7),
                        "Red " + ((colour >> 1) & 7) + ", green " + ((colour >> 5) & 7)
                                + ", blue " + ((colour >> 9) & 7) + " (each 0 to 7)");
        String subtitle = who == null ? t("profile.subtitle.name_only", "Your name and its colour")
                : t("profile.subtitle.character", Map.of("character", who), "Your name and " + who + "'s colours");
        return FullTextReader.Text.of(t("profile.title", "PLAYER PROFILE"), subtitle)
                .field(t("profile.row.name", "Name"), name.isEmpty() ? t("profile.no_name", "No name yet") : name)
                .field(t("profile.row.look", "Look"), lookLabel())
                .field(t("profile.row.edit", "Edit"), editing())
                .field(t("profile.details.colour", "Colour"), channels)
                .field(t("profile.details.rom_colours_label", "ROM colours"), character == null ? ""
                        : romColours() ? t("profile.details.rom_shown", "Shown in the palette")
                        : t("profile.details.rom_not_readable",
                                "Not readable on this page; entries you have not changed keep the game's own colours"))
                .line(character == null ? "" : t("profile.details.legend_note",
                        "In the palette, a dot marks an entry that keeps the ROM colour; a gold bar marks the body colours."))
                .line(t("profile.details.save_note", "Save keeps the changes; Discard changes or Back leaves them."));
    }

    List<String> detailsVisibleLines() { return reader.visibleLines(); }

    int detailsFirstLine() { return reader.firstVisibleLine(); }

}
