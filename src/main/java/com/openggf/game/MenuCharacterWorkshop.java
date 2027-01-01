package com.openggf.game;

import com.openggf.control.InputHandler;
import com.openggf.control.MenuInput;
import com.openggf.game.WorkshopChoices.Action;
import com.openggf.game.WorkshopChoices.Choice;
import com.openggf.game.workshop.CharacterFile;
import com.openggf.game.workshop.CharacterLibrary;
import com.openggf.game.workshop.CharacterLibrary.Entry;
import com.openggf.game.workshop.CharacterRecipe;
import com.openggf.game.workshop.CharacterRecipe.Moves;
import com.openggf.game.workshop.WorkshopLaunch;
import com.openggf.graphics.PixelFont;
import com.openggf.i18n.UiMessages;

import java.io.IOException;
import java.nio.file.Path;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import static com.openggf.game.MenuChrome.*;

/** The hub owns one visit. The world receives only the frozen choices confirmed by Play. */
final class MenuCharacterWorkshop {
    private enum Field {
        PLAYERS(8, 33, 78), SEAT(90, 33, 70), LIBRARY(227, 33, 85),
        NAME(10, 59, 104), MOVES(10, 148, 104),
        SWATCH(119, 78, 193), RED(119, 101, 193), GREEN(119, 125, 193), BLUE(119, 149, 193),
        RESET(244, 56, 68), SAVE(8, 177, 97), PLAY(109, 177, 91), BACK(204, 177, 108), OUTFIT(164, 33, 59);

        final int x, y, width;
        Field(int x, int y, int width) { this.x = x; this.y = y; this.width = width; }
        boolean adjustable() {
            return this == PLAYERS || this == SEAT || this == MOVES || this == SWATCH || channel();
        }
        boolean channel() { return this == RED || this == GREEN || this == BLUE; }
        int shift() { return 3 * (BLUE.ordinal() - ordinal()); }
    }

    private record Draft(CharacterRecipe recipe, Entry entry, boolean dirty) {
        Draft edit(CharacterRecipe next) {
            return next.equals(recipe) ? this : new Draft(next, entry, entry == null || !next.equals(entry.design()));
        }
    }

    @FunctionalInterface private interface NameAction { void apply(String name) throws IOException; }
    private static final int HEIGHT = 20;
    private final WorkshopPreview preview;
    private final CharacterLibrary library;
    private final Draft[] slots = new Draft[4];
    private int players = 1;
    private int seat;
    private int ink;
    private boolean outfit;
    private int ticks;
    private Field focus = Field.SWATCH;
    private InputHandler input;
    private WorkshopChoices choices;
    private MenuTextEditor text;
    private NameAction onName;
    private MenuPathBrowser browser;
    private Entry exporting;
    private String status;
    private WorkshopLaunch launch;
    private boolean closed;

    MenuCharacterWorkshop(WorkshopPreview preview, CharacterLibrary library) {
        this.preview = preview;
        this.library = library;
        for (int i = 0; i < slots.length; i++) slots[i] = fresh(i);
    }

    static MenuCharacterWorkshop choose(List<String> available,
                                        java.util.function.Consumer<MasterTitleScreen.GameEntry> select) {
        var picker = new MenuCharacterWorkshop(null, null);
        var rows = available.stream().map(MasterTitleScreen.GameEntry::fromGameId)
                .map(game -> new Choice(game.localizedDisplayName(), () -> select.accept(game))).toList();
        picker.choices = new WorkshopChoices(UiMessages.text("workshop.game"), rows, picker::close);
        return picker;
    }

    private static Draft fresh(int slot) {
        String name = UiMessages.text("workshop.player", Map.of("number", slot + 1));
        return new Draft(CharacterRecipe.create(name, Moves.SONIC), null, false);
    }

    WorkshopLaunch launch() { return launch; }
    boolean closed() { return closed; }
    CharacterRecipe design() { return slots[seat].recipe(); }
    void close() {
        if (browser != null) browser.cancel();
        closed = true;
    }

    void update(InputHandler input, MasterTitlePointer pointer, int width) {
        this.input = input;
        ticks++;
        try {
            if (text != null) { updateName(pointer); return; }
            if (browser != null) { updateBrowser(pointer); return; }
            if (choices != null) { choices.update(input, pointer, width); return; }
            updateDesign(pointer, width);
        } catch (IOException | SecurityException failure) {
            status = UiMessages.text("workshop.file_error");
            MenuFeedback.emit(MenuFeedback.Cue.ERROR);
        }
    }

    private void updateDesign(MasterTitlePointer pointer, int width) throws IOException {
        if (MenuInput.back(input) || pointer != null && pointer.backClick()) { leave(false); return; }
        int direction = MenuInput.up(input) ? -1 : MenuInput.down(input) ? 1 : 0;
        if (pointer != null && pointer.wheel() != 0) direction = -Integer.signum(pointer.wheel());
        if (direction != 0) {
            var next = Field.values()[Math.floorMod(focus.ordinal() + direction, Field.values().length)];
            select(outfit && next == Field.RESET ? (direction > 0 ? Field.SAVE : Field.BLUE) : next);
            return;
        }
        if (pointer != null && (pointer.click() || pointer.moved())) {
            int left = (width - 320) / 2;
            for (var field : Field.values()) {
                if (outfit && field == Field.RESET) continue;
                if (!pointer.over(left + field.x, field.y, field.width, HEIGHT)) continue;
                select(field);
                if (pointer.click()) click(field, pointer.x() - left - field.x);
                return;
            }
        }
        int change = MenuInput.left(input) ? -1 : MenuInput.right(input) ? 1 : 0;
        if (change != 0 && focus.adjustable()) adjust(change);
        else if (MenuInput.accept(input)) activate();
    }

    private void select(Field field) {
        if (focus == field) return;
        focus = field;
        status = null;
        MenuFeedback.emit(MenuFeedback.Cue.NAVIGATE);
    }

    private void click(Field field, int x) throws IOException {
        if (outfit && (field == Field.SWATCH || field.channel())) adjust(x < field.width / 2 ? -1 : 1);
        else if (field == Field.SWATCH) {
            ink = Math.clamp((x - 8) / 11, 0, 15);
        } else if (field.channel()) {
            setChannel(Math.clamp((x - 52) / 15, 0, 7));
        } else if (field.adjustable()) adjust(x < field.width / 2 ? -1 : 1);
        else activate();
    }

    private void adjust(int delta) {
        status = null;
        if (outfit && (focus == Field.SWATCH || focus.channel())) {
            edit(WorkshopOutfit.values()[focus.ordinal() - Field.SWATCH.ordinal()].cycle(design(), delta));
            MenuFeedback.emit(MenuFeedback.Cue.NAVIGATE);
            return;
        }
        switch (focus) {
            case PLAYERS -> {
                players = 1 + Math.floorMod(players - 1 + delta, slots.length);
                seat = Math.min(seat, players - 1);
            }
            case SEAT -> seat = Math.floorMod(seat + delta, players);
            case MOVES -> edit(design().movingLike(preview.next(design().moves(), delta)));
            case SWATCH -> ink = Math.floorMod(ink + delta, 16);
            case RED, GREEN, BLUE -> setChannel(Math.floorMod(channel(focus) + delta, 8));
            default -> { return; }
        }
        MenuFeedback.emit(MenuFeedback.Cue.NAVIGATE);
    }

    private int selectedColour() {
        return preview.swatch(design(), WorkshopColours.source(design().moves(), ink));
    }

    private int channel(Field field) { return (selectedColour() >> field.shift()) & 7; }

    private void setChannel(int value) {
        int shift = focus.shift();
        edit(WorkshopColours.paint(preview.game, design(), ink, (selectedColour() & ~(7 << shift)) | (value << shift)));
    }

    private void edit(CharacterRecipe next) {
        status = null;
        slots[seat] = slots[seat].edit(next);
    }

    private void activate() throws IOException {
        status = null;
        if (focus.adjustable()) { adjust(1); return; }
        MenuFeedback.emit(MenuFeedback.Cue.CONFIRM);
        switch (focus) {
            case NAME -> askName(design(), name -> edit(design().renamed(name)));
            case RESET -> edit(WorkshopColours.paint(preview.game, design(), ink, CharacterRecipe.BASE));
            case LIBRARY -> openLibrary();
            case OUTFIT -> {
                outfit = !outfit;
                focus = Field.SWATCH;
            }
            case SAVE -> {
                var previous = slots[seat].entry();
                var saved = previous == null ? library.save(design()) : library.save(previous, design());
                replace(previous, saved);
                load(saved);
                status = UiMessages.text("workshop.saved");
            }
            case PLAY -> leave(true);
            case BACK -> leave(false);
            default -> throw new IllegalStateException();
        }
    }

    private void leave(boolean play) {
        Runnable finish = () -> {
            if (play) launch = new WorkshopLaunch(preview.game, Arrays.stream(slots).limit(players).map(Draft::recipe).toList());
            close();
        };
        if (Arrays.stream(slots).anyMatch(Draft::dirty)) {
            confirm(play ? UiMessages.text("workshop.play_unsaved") : UiMessages.text("workshop.discard"),
                    play ? UiMessages.text("workshop.play") : UiMessages.text("workshop.leave"), finish::run);
        } else finish.run();
    }

    private void confirm(String title, String label, Action action) {
        var parent = choices;
        Action cancel = () -> choices = parent;
        choices = new WorkshopChoices(title, List.of(
                new Choice(UiMessages.text("workshop.cancel"), cancel), new Choice(label, action)), cancel);
    }

    private void openLibrary() throws IOException {
        var listing = library.list();
        var rows = new ArrayList<Choice>();
        rows.add(new Choice(UiMessages.text("workshop.new"), () -> swap(() -> {
            slots[seat] = fresh(seat);
            choices = null;
        })));
        rows.add(new Choice(UiMessages.text("workshop.import"), () -> {
            exporting = null;
            browser = MenuPathBrowser.files("", CharacterFile.EXTENSION, UiMessages.text("workshop.import"),
                    UiMessages.text("workshop.choose_file"));
        }));
        for (var entry : listing.entries()) {
            String label = UiMessages.text("workshop.entry", Map.of(
                    "name", entry.design().name(), "moves", moves(entry.design())));
            rows.add(new Choice(label, () -> actions(entry)));
        }
        choices = new WorkshopChoices(UiMessages.text("workshop.library"), rows, () -> {
            choices = null;
            status = null;
        });
        status = listing.unreadable() == 0 ? null : UiMessages.text("workshop.unreadable");
    }

    private void actions(Entry entry) {
        status = unavailable(entry.design());
        choices = new WorkshopChoices(entry.design().name(), List.of(
                preview.supports(entry.design().moves())
                        ? new Choice(UiMessages.text("workshop.use", Map.of("number", seat + 1)), () -> swap(() -> load(entry)))
                        : new Choice(status, this::openLibrary),
                new Choice(UiMessages.text("workshop.rename"), () -> askName(entry.design(), name -> {
                    replace(entry, library.rename(entry, name));
                    openLibrary();
                })),
                new Choice(UiMessages.text("workshop.copy"), () -> askName(entry.design(), name -> {
                    library.copy(entry, name);
                    openLibrary();
                })),
                new Choice(UiMessages.text("workshop.export"), () -> {
                    exporting = entry;
                    browser = MenuPathBrowser.folder("", UiMessages.text("workshop.export"),
                            UiMessages.text("workshop.choose_folder"));
                }),
                new Choice(UiMessages.text("workshop.delete"), () -> confirm(UiMessages.text("workshop.delete_prompt"),
                        UiMessages.text("workshop.delete"), () -> {
                            library.delete(entry);
                            replace(entry, null);
                            openLibrary();
                        }))), this::openLibrary);
    }

    private void swap(Action change) throws IOException {
        if (slots[seat].dirty()) confirm(UiMessages.text("workshop.discard"), UiMessages.text("workshop.replace"), change);
        else change.run();
    }

    private void load(Entry entry) {
        slots[seat] = new Draft(entry.design(), entry, false);
        choices = null;
        status = null;
        focus = Field.SWATCH;
    }

    /** An edit on one seat must not silently change a different seat's current colours. */
    private void replace(Entry previous, Entry next) {
        if (previous == null) return;
        for (int i = 0; i < slots.length; i++) {
            var draft = slots[i];
            if (!previous.equals(draft.entry())) continue;
            if (next == null) slots[i] = draft.dirty() ? new Draft(draft.recipe(), null, true) : fresh(i);
            else if (!draft.dirty() && previous.design().renamed(next.design().name()).equals(next.design())) {
                slots[i] = new Draft(next.design(), next, false);
            } else slots[i] = new Draft(draft.recipe(), null, true);
        }
    }

    private void askName(CharacterRecipe recipe, NameAction action) {
        text = new MenuTextEditor(UiMessages.text("workshop.name"), recipe.name(), CharacterRecipe.NAME_LIMIT);
        text.deferAcceptanceFeedback();
        onName = action;
    }

    private void updateName(MasterTitlePointer pointer) {
        text.update(input, pointer);
        switch (text.consumeResult()) {
            case NONE -> { return; }
            case ACCEPTED -> {
                try {
                    onName.apply(Normalizer.normalize(text.value().strip(), Normalizer.Form.NFC));
                } catch (IllegalArgumentException badName) {
                    text.reject(UiMessages.text("workshop.invalid_name"));
                    return;
                } catch (IOException | SecurityException failure) {
                    text.reject(UiMessages.text("workshop.file_error"));
                    return;
                }
                MenuFeedback.emit(MenuFeedback.Cue.CONFIRM);
            }
            case CANCELLED -> { }
        }
        text = null;
        onName = null;
    }

    private void updateBrowser(MasterTitlePointer pointer) throws IOException {
        if (pointer != null) browser.pointer(pointer.x(), pointer.y(), pointer.moved(), pointer.click(),
                pointer.backClick(), pointer.wheel());
        browser.update(input);
        if (browser.cancelled()) { browser = null; return; }
        if (browser.selected() == null) return;
        Path path = Path.of(browser.selected());
        browser = null;
        if (exporting != null) {
            library.exportFile(exporting.design(), path);
            status = UiMessages.text("workshop.exported");
        } else {
            var entry = library.importFile(path);
            openLibrary();
            actions(entry);
            if (status == null) status = UiMessages.text("workshop.imported");
        }
    }

    private static String moves(CharacterRecipe recipe) {
        return switch (recipe.moves()) {
            case SONIC -> UiMessages.text("settings.value.sonic");
            case TAILS -> UiMessages.text("settings.value.tails");
            case KNUCKLES -> UiMessages.text("settings.value.knuckles");
        };
    }

    private String unavailable(CharacterRecipe recipe) {
        if (!preview.supports(recipe.moves())) return recipe.moves() == Moves.KNUCKLES
                ? UiMessages.text("workshop.needs_knuckles") : UiMessages.text("workshop.needs_tails");
        if (!recipe.packs().isEmpty()) return UiMessages.text("workshop.packs");
        return recipe.hasUnavailableParts() ? UiMessages.text("workshop.parts") : null;
    }

    void render(PixelFont font, int width) {
        if (text != null) { text.render(font, width); return; }
        if (browser != null) { browser.render(font, width); return; }
        font.beginMegaBatch();
        try { drawPage(font, width); }
        finally { font.endMegaBatch(); }
    }

    private void drawPage(PixelFont font, int width) {
        background(font, width);
        if (choices != null) choices.render(font, width, ticks);
        else drawDesign(font, width);
        var message = status == null && choices == null ? unavailable(design()) : status;
        String select = choices == null && focus == Field.NAME
                ? UiMessages.text("workshop.name") : UiMessages.text("workshop.select");
        List<Hint> hints = message == null ? List.of(
                upDown(input, UiMessages.text("workshop.move")),
                choices == null && focus.adjustable() ? leftRight(input, UiMessages.text("workshop.adjust"))
                        : hint(confirmKey(input), select),
                hint(backKey(input), UiMessages.text("menu.details.back"))) : List.of();
        footer(font, width, message, hints, controller(input), ticks);
    }

    private void drawDesign(PixelFont font, int width) {
        int left = (width - 320) / 2;
        header(font, width, UiMessages.text("workshop.title"), MasterTitleScreen.GameEntry.fromGameId(preview.game.code()).localizedMenuLabel());
        drawButton(font, left, Field.PLAYERS, players == 1 ? UiMessages.text("workshop.one_player")
                : UiMessages.text("workshop.players", Map.of("count", players)));
        drawButton(font, left, Field.SEAT, UiMessages.text("workshop.seat", Map.of("number", seat + 1)));
        drawButton(font, left, Field.OUTFIT, outfit ? UiMessages.text("workshop.colours") : UiMessages.text("workshop.outfit"));
        drawButton(font, left, Field.LIBRARY, UiMessages.text("workshop.library"));
        preview.show(design());
        panel(font, left + 8, 57, 108, 115);
        drawButton(font, left, Field.NAME, design().name());
        if (slots[seat].dirty()) changedMarker(font, left + 106, 62);
        fill(font, left + 10, 80, 104, 52, BUTTON);
        fill(font, left + 10, 128, 104, 2, EDGE);
        preview.draw(font, left + 62, 128, ticks);
        String like = MenuStyle.pageText(UiMessages.text("workshop.moves"), 96, MenuStyle.COMPACT, ticks);
        compact(font, like, left + 62 - compactWidth(like) / 2, 136, CYAN);
        drawButton(font, left, Field.MOVES, moves(design()));
        if (outfit) {
            compact(font, UiMessages.text("workshop.outfit"), left + 125, 62, CYAN);
            for (var row : WorkshopOutfit.values()) {
                drawButton(font, left, Field.values()[Field.SWATCH.ordinal() + row.ordinal()], row.label(design()));
            }
        } else drawColours(font, left);
        drawButton(font, left, Field.SAVE, UiMessages.text("workshop.save"));
        drawButton(font, left, Field.PLAY, UiMessages.text("workshop.play"));
        drawButton(font, left, Field.BACK, UiMessages.text("menu.details.back"));
    }

    private void drawColours(PixelFont font, int left) {
        String colour = preview.game == GameId.S3K && ink == 5 ? UiMessages.text("workshop.shoe_trim")
                : WorkshopColours.label(design().moves(), ink);
        compact(font, MenuStyle.pageText(colour, 111, MenuStyle.COMPACT, ticks), left + 125, 62, TEXT);
        drawButton(font, left, Field.RESET, UiMessages.text("workshop.reset"));
        drawSwatches(font, left + Field.SWATCH.x);
        drawChannel(font, left, Field.RED, UiMessages.text("workshop.red"));
        drawChannel(font, left, Field.GREEN, UiMessages.text("workshop.green"));
        drawChannel(font, left, Field.BLUE, UiMessages.text("workshop.blue"));
    }

    private void drawButton(PixelFont font, int left, Field field, String label) {
        int x = left + field.x;
        int room = field.width - (field.adjustable() ? 26 : 14);
        button(font, x, field.y, field.width, HEIGHT, MenuStyle.pageText(label, room, MenuStyle.COMPACT, ticks),
                focus == field, field == Field.PLAY, ticks);
        if (field.adjustable()) {
            triangle(font, x + 5, field.y + 7, 4, 'L', CYAN, 1);
            triangle(font, x + field.width - 9, field.y + 7, 4, 'R', CYAN, 1);
        }
    }

    private void drawSwatches(PixelFont font, int x) {
        int y = Field.SWATCH.y;
        if (focus == Field.SWATCH) focus(font, x, y, Field.SWATCH.width, HEIGHT, ticks);
        else panel(font, x, y, Field.SWATCH.width, HEIGHT);
        for (int i = 0; i <= 15; i++) {
            int at = x + 8 + i * 11;
            if (i == 0) {
                boolean tails = design().moves() == Moves.TAILS;
                preview.chip(font, tails ? 14 : preview.game == GameId.S3K ? 4 : 5, at, y + 4, 10, 4);
                preview.chip(font, tails ? 15 : 3, at, y + 8, 10, 4);
                preview.chip(font, tails ? 11 : 2, at, y + 12, 10, 4);
            } else preview.chip(font, i, at, y + 4, 10, 12);
            if (i == ink) outline(font, at - 1, y + 3, 12, 14, GOLD, 1, 1);
            if (i > 0 && design().colors().get(i - 1) != CharacterRecipe.BASE) fill(font, at + 3, y + 17, 5, 1, GOLD);
        }
    }

    private void drawChannel(PixelFont font, int left, Field field, String label) {
        int x = left + field.x, y = field.y, value = channel(field);
        if (focus == field) focus(font, x, y, field.width, HEIGHT, ticks);
        else panel(font, x, y, field.width, HEIGHT);
        compact(font, MenuStyle.pageText(label, 43, MenuStyle.COMPACT, ticks), x + 6, y + 6, TEXT);
        int color = selectedColour() & ~(7 << field.shift());
        for (int i = 0; i < 8; i++) {
            int rgb = color | (i << field.shift());
            int at = x + 52 + 15 * i;
            MenuStyle.fill(font, at, y + 4, 14, 12, (rgb >> 6) / 7f, ((rgb >> 3) & 7) / 7f,
                    (rgb & 7) / 7f, 1);
            if (value == i) outline(font, at - 1, y + 3, 16, 14, WHITE, 1, 1);
        }
        compact(font, String.valueOf(value), x + 178, y + 6, WHITE);
    }
}
