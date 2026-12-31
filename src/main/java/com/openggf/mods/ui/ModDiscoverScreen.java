package com.openggf.mods.ui;

import com.openggf.catalog.StockGameCatalog;
import com.openggf.game.MenuChrome;
import com.openggf.game.MenuStyle;
import com.openggf.graphics.text.HostTextContext;
import com.openggf.i18n.UiMessages;
import com.openggf.mods.ModManifest;
import com.openggf.mods.ui.DiscoverExampleLessons.Kind;
import com.openggf.mods.ui.DiscoverExampleLessons.Line;
import com.openggf.mods.ui.ModManagerScreen.Hint;
import com.openggf.mods.ui.ModManagerScreen.MenuInput;
import com.openggf.mods.ui.ModManagerScreen.ReadingStyle;
import com.openggf.mods.ui.ModManagerScreen.RowView;
import com.openggf.mods.ui.ModManagerScreen.TextSink;
import com.openggf.mods.ui.ModManagerScreen.Tone;
import com.openggf.version.AppVersion;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static com.openggf.game.MenuStyle.COMPACT;
import static com.openggf.mods.ui.ModManagerScreen.over;

/** Read-only shelf of build or signed catalogue metadata. No file or mod runtime access. */
final class ModDiscoverScreen {
    enum Result { NONE, CLOSE, MANAGE, LOCATE }

    /** @param manifest the installed mod's own, or null for a card of the isolated player's shelf */
    record Listing(int managerRow, PlayerModBrowser.Card card, RowView row, ModManifest manifest) {
        Listing(int managerRow, PlayerModBrowser.Card card, RowView row) {
            this(managerRow, card, row, null);
        }

        Listing(int managerRow, ModManifest manifest, RowView row) {
            this(managerRow, new PlayerModBrowser.Card(manifest.id(), manifest.name(), manifest.version().toString(),
                    String.join(", ", manifest.authors()), manifest.description(), manifest.baseGame(), null), row, manifest);
        }

        Optional<DiscoverExampleLessons.Lesson> lesson() {
            // The player shelf receives either a signed offer or a verified bundled index card.
            if (card.offer() != null) return Optional.empty();
            if (row != null && (managerRow < 0 || !row.valid() || row.badges().contains("ERROR")
                    || !row.badges().contains("BUNDLED"))) return Optional.empty();
            return DiscoverExampleLessons.bundled(card.id(), card.baseGame());
        }

        // Editorial grouping only. Unknown bundles are still browsable, and membership never grants trust.
        Category category() {
            if (card.offer() != null) return card.offer().includesCode() ? Category.CODE : Category.DATA;
            return genre(card.id());
        }

        static Category genre(String id) {
            return switch (id) {
                case "infinite-sonic", "flappy-tails", "putt-putt-paradise", "robotnik-tower-defense",
                        "sonic-survivors", "super-sonic-bros", "typing-of-the-hedgehog" -> Category.ARCADE;
                case "eggmans-sky", "slay-the-robotnik", "starfall-frontier", "starpost-valley",
                        "three-islands" -> Category.ADVENTURES;
                case "time-attack", "boss-rush", "act-practice" -> Category.CHALLENGES;
                case "emerald-remix", "example-mutators", "hardened-s3k", "second-strike",
                        "sonic3k-chaos-mode" -> Category.REMIXES;
                case "mica-and-talon" -> Category.CHARACTERS;
                case "sitar-hero" -> Category.MUSIC;
                case "hello-scene", "stageplay-demo" -> Category.DEMOS;
                default -> Category.OTHER;
            };
        }

        String byline() {
            if (card.offer() != null) return UiMessages.text("menu.mods.catalogue.release", Map.of(
                    "version", card.version(), "size", ModCatalogueScreen.size(card.offer().bytes())));
            if (card.authors().isBlank()) return card.id() + "  " + card.version();
            return UiMessages.text("menu.mods.discover.byline", Map.of(
                    "authors", card.authors(), "version", card.version()));
        }

        /** Short launch directions for the examples. The reader always includes the full credits. */
        String subtitle() {
            if (row == null) return byline();
            String directions = directions(card.id(), card.baseGame());
            return directions == null ? byline() : directions;
        }

        /**
         * How to play one of our mods once it is on, or null. A mod's own card exists only while it is on
         * (see ModCardCatalog), so this names the ones which will have one.
         */
        static String directions(String id, String game) {
            return switch (id) {
                case "act-practice", "boss-rush", "eggmans-sky", "flappy-tails", "hello-scene", "infinite-sonic",
                        "putt-putt-paradise", "robotnik-tower-defense", "sitar-hero", "slay-the-robotnik",
                        "sonic-survivors", "starfall-frontier", "starpost-valley", "super-sonic-bros", "three-islands",
                        "time-attack", "tractor-factor", "typing-of-the-hedgehog", "will-it-run" ->
                        UiMessages.text("menu.mods.discover.card");
                case "mica-and-talon" -> UiMessages.text("menu.mods.discover.players");
                default -> game == null || "any".equals(game) || genre(id) == Category.OTHER ? null
                        : UiMessages.text("menu.mods.discover.start", Map.of("game", MenuChrome.gameBadgeText(game)));
            };
        }

        Boolean cartridge(Map<String, Boolean> availability) {
            String game = card.baseGame();
            return game == null ? null : availability.get(game);
        }

        String badge() {
            return "any".equals(card.baseGame()) ? "all" : card.baseGame();
        }

        Status status(Map<String, Boolean> availability) {
            if (card.offer() != null) return card.offer().update() ? Status.UPDATE
                    : card.offer().installed() ? Status.INSTALLED : Status.AVAILABLE;
            if (row != null && (row.badges().contains("BLOCKED") || row.badges().contains("PLAY BLOCKED"))) return Status.BLOCKED;
            if (Boolean.FALSE.equals(cartridge(availability))) return Status.MISSING;
            if (row == null) return Status.INCLUDED;
            return row.enabled() ? Status.ON : Status.OFF;
        }
    }

    private enum Status {
        ON(Tone.GOOD), OFF(Tone.MUTED), MISSING(Tone.WARNING), BLOCKED(Tone.WARNING),
        INCLUDED(Tone.INFO), AVAILABLE(Tone.INFO), INSTALLED(Tone.GOOD), UPDATE(Tone.WARNING);

        final Tone tone;
        Status(Tone tone) { this.tone = tone; }

        String label() {
            return switch (this) {
                case ON -> UiMessages.text("launch.ui.on_caps");
                case OFF -> UiMessages.text("launch.ui.off_caps");
                case MISSING -> UiMessages.text("menu.mods.discover.missing_caps");
                case BLOCKED -> UiMessages.text("menu.mods.ui.blocked_caps");
                case INCLUDED -> UiMessages.text("menu.isolated.included");
                case AVAILABLE -> UiMessages.text("menu.isolated.available");
                case INSTALLED -> UiMessages.text("menu.isolated.installed");
                case UPDATE -> UiMessages.text("menu.isolated.update_ready");
            };
        }
    }

    enum Category {
        ALL(MenuChrome.Icon.FOLDER), ARCADE(MenuChrome.Icon.PLAY), ADVENTURES(MenuChrome.Icon.GLOBE),
        CHALLENGES(MenuChrome.Icon.REWIND), REMIXES(MenuChrome.Icon.GEAR), CHARACTERS(MenuChrome.Icon.PLAYERS),
        MUSIC(MenuChrome.Icon.PLAY), DEMOS(MenuChrome.Icon.FILM), OTHER(MenuChrome.Icon.PUZZLE),
        CODE(MenuChrome.Icon.GEAR), DATA(MenuChrome.Icon.FOLDER);

        final MenuChrome.Icon icon;
        Category(MenuChrome.Icon icon) { this.icon = icon; }

        String label() {
            return switch (this) {
                case ALL -> UiMessages.text("menu.mods.discover.all");
                case ARCADE -> UiMessages.text("menu.mods.discover.arcade");
                case ADVENTURES -> UiMessages.text("menu.mods.discover.adventures");
                case CHALLENGES -> UiMessages.text("menu.mods.discover.challenges");
                case REMIXES -> UiMessages.text("menu.mods.discover.remixes");
                case CHARACTERS -> UiMessages.text("menu.mods.discover.characters");
                case MUSIC -> UiMessages.text("menu.mods.catalogue.music");
                case DEMOS -> UiMessages.text("menu.mods.discover.demos");
                case OTHER -> UiMessages.text("menu.mods.discover.other");
                case CODE -> UiMessages.text("menu.mods.discover.code");
                case DATA -> UiMessages.text("menu.mods.discover.data");
            };
        }
    }

    private static final int FILTER_X = 164, FILTER_Y = 33, FILTER_W = 148;
    private static final int COPY_X = 58, COPY_W = 306 - COPY_X;
    private static final int DETAIL_W = 290;
    private final List<Listing> all;
    private final List<Category> categories;
    private List<Listing> listings;
    private int category, index, first;
    private boolean reading;
    private int offset, action, lessonStartOffset = -1;
    private long language;
    private List<Line> lines;

    ModDiscoverScreen(List<Listing> bundled, String lastId) {
        all = bundled.stream().sorted(Comparator.comparing(item -> item.card().name(),
                String.CASE_INSENSITIVE_ORDER)).toList();
        categories = Arrays.stream(Category.values()).filter(c -> c == Category.ALL
                || all.stream().anyMatch(item -> item.category() == c)).toList();
        listings = all;
        int start = 0;
        for (int i = 0; i < all.size(); i++) if (all.get(i).card().id().equals(lastId)) start = i;
        select(start);
        language = HostTextContext.revision();
    }

    Listing selected() { return listings.get(index); }
    Object feedbackState() { return List.of(category, index, reading, offset, action); }

    private void select(int next) {
        index = Math.clamp(next, 0, listings.size() - 1);
        first = Math.clamp(first, Math.max(0, index - visibleRows() + 1), index);
    }

    private void changeCategory(int step) {
        category = Math.floorMod(category + step, categories.size());
        Category chosen = categories.get(category);
        listings = chosen == Category.ALL ? all : all.stream().filter(item -> item.category() == chosen).toList();
        select(0);
    }

    boolean reading() { return reading; }

    void openDetails() {
        reading = true;
        action = offset = 0;
        lessonStartOffset = -1;
        Listing item = selected();
        List<Line> built = new ArrayList<>();
        for (String wrapped : MenuStyle.wrap(item.card().name(), DETAIL_W, COMPACT)) {
            built.add(new Line(wrapped, Kind.TITLE));
        }
        for (String paragraph : List.of(item.byline(), "", item.card().description())) {
            for (String wrapped : MenuStyle.wrap(paragraph, DETAIL_W, COMPACT)) {
                built.add(new Line(wrapped, Kind.BODY));
            }
        }
        if (item.card().offer() != null) {
            for (String id : MenuStyle.wrap(UiMessages.text("menu.mods.catalogue.packageId",
                    Map.of("id", item.card().id())), DETAIL_W, COMPACT)) {
                built.add(new Line(id, Kind.BODY));
            }
        }
        var lesson = item.lesson();
        if (lesson.isPresent()) {
            // Land directly on the section caption, skipping the blank separator line above it.
            lessonStartOffset = built.size() + 1;
            built.addAll(DiscoverExampleLessons.detailLines(lesson.get(),
                    item.card().authors(), AppVersion.identity(), DETAIL_W));
        }
        lines = List.copyOf(built);
    }

    private void refreshLanguage() {
        if (language == HostTextContext.revision()) return;
        language = HostTextContext.revision();
        select(index);
        if (reading) openDetails();
    }

    Result update(MenuInput input, int dx, int dy, boolean accept, boolean details, boolean back,
                  Map<String, Boolean> availability) {
        refreshLanguage();
        if (back) {
            if (!reading) return Result.CLOSE;
            reading = false;
            return Result.NONE;
        }
        int x = input.pointerX(), y = input.pointerY();
        boolean click = input.pointerClick(), hover = click || input.pointerMoved();
        if (input.wheel() != 0) dy = -input.wheel();
        if (reading) {
            boolean locate = StockGameCatalog.isCartridgeCode(selected().badge())
                    && Boolean.FALSE.equals(selected().cartridge(availability));
            int count = locate ? 3 : 2;
            int maxOffset = Math.max(0, lines.size() - visibleLines());
            if (details && lessonStartOffset >= 0) {
                int target = Math.min(lessonStartOffset, maxOffset);
                offset = offset == target ? 0 : target;
                return Result.NONE;
            }
            offset = Math.clamp(offset + dy, 0, maxOffset);
            action = Math.floorMod(action + dx, count);
            for (int i = 0; hover && i < count; i++) {
                if (!over(x, y, actionX(i, count), actionY(), actionWidth(count), actionHeight())) continue;
                action = i;
                accept |= click;
            }
            if (accept) {
                if (action == 0) return Result.MANAGE;
                if (locate && action == 1) { action = 0; return Result.LOCATE; }
                reading = false;
            }
            return Result.NONE;
        }
        if (input.horizontalSwipe() != 0) dx = -input.horizontalSwipe();
        if (click && over(x, y, FILTER_X, FILTER_Y, FILTER_W, filterHeight())) {
            dx = x < FILTER_X + FILTER_W / 2 ? -1 : 1;
        }
        if (dx != 0 && hasCategoryFilter()) changeCategory(dx);
        else if (dy != 0) select(index + dy);
        else if (hover && over(x, y, 8, listY(), 300, Math.min(visibleRows(), listings.size() - first) * rowHeight())) {
            int next = first + (y - listY()) / rowHeight();
            if (next != index) select(next);
            accept |= click;
        }
        if (accept || details || click && over(x, y, 6, cardY(), 308, cardHeight())) openDetails();
        return Result.NONE;
    }

    /** All is only useful when there is more than one populated category. */
    private boolean hasCategoryFilter() { return categories.size() > 2; }

    private static int pitch() { return Math.max(MenuChrome.DESCRIPTION_PITCH, MenuChrome.compactLineHeight()); }
    private static int filterHeight() { return Math.max(18, pitch() + 6); }
    private static int cardY() { return FILTER_Y + filterHeight() + 4; }
    private static int rowHeight() { return Math.max(17, pitch() + 6); }
    private static int cardHeight() {
        return Math.min(16 + MenuChrome.labelLineHeight() + 4 * pitch(),
                MenuStyle.footerTop() - cardY() - 2 * rowHeight() - 10);
    }
    private static int listY() { return cardY() + cardHeight() + 6; }
    private static int visibleRows() { return Math.max(1, (MenuStyle.footerTop() - listY() - 4) / rowHeight()); }
    private static int actionHeight() { return Math.max(20, pitch() + 6); }
    private static int actionY() { return MenuStyle.footerTop() - actionHeight() - 4; }
    private static int actionWidth(int count) { return 308 / count - 4; }
    private static int actionX(int i, int count) { return 8 + i * (308 / count); }
    private static int visibleLines() { return Math.max(1, (actionY() - cardY() - 16) / (pitch() + 1)); }

    void render(TextSink text, Map<String, Boolean> availability, MenuInput input, int ticks) {
        refreshLanguage();
        String vertical = input.verticalKey();
        String horizontal = input.horizontalKey();
        List<Hint> hints = new ArrayList<>();
        String title = selected().card().offer() == null ? UiMessages.text("menu.mods.discover.title")
                : UiMessages.text("menu.mods.discover.marketplace");
        text.page(MenuStyle.pageText(title, 220, 1, ticks), "");
        String position = (index + 1) + " / " + listings.size();
        text.tag(311 - text.tagWidth(position), 9, position, Tone.INFO);
        if (reading) {
            renderDetails(text, availability, ticks);
            if (lines.size() > visibleLines()) hints.add(new Hint(vertical, UiMessages.text("menu.mods.merge.read")));
            if (lessonStartOffset >= 0) {
                hints.add(new Hint(input.detailsLabel(), UiMessages.text("menu.mods.discover.learn.badge_caps")));
            }
            hints.add(new Hint(horizontal, UiMessages.text("menu.mods.merge.choose")));
            hints.add(new Hint(input.confirmLabel(), UiMessages.text("menu.mods.merge.select")));
        } else {
            renderShelf(text, availability, ticks);
            if (listings.size() > 1) hints.add(new Hint(vertical, UiMessages.text("menu.mods.merge.select")));
            if (hasCategoryFilter()) hints.add(new Hint(horizontal, UiMessages.text("menu.mods.discover.category_caps")));
            hints.add(new Hint(input.confirmLabel(), UiMessages.text("menu.mods.merge.details")));
        }
        hints.add(new Hint(input.backLabel(), UiMessages.text("menu.mods.merge.back")));
        text.footer(hints, input.controller(), ticks);
    }

    private void renderShelf(TextSink text, Map<String, Boolean> availability, int ticks) {
        int y = FILTER_Y + (filterHeight() - pitch()) / 2;
        label(text, selected().card().offer() == null ? UiMessages.text("menu.mods.discover.bundled")
                : UiMessages.text("menu.mods.discover.online"), 9, y, 148, MenuChrome.MUTED, ticks);
        if (hasCategoryFilter()) {
            text.button(FILTER_X, FILTER_Y, FILTER_W, filterHeight(), MenuStyle.pageText(
                    categories.get(category).label(), FILTER_W - 36, COMPACT, ticks), false, false);
            int arrowY = FILTER_Y + (filterHeight() - MenuChrome.ICON_SIZE) / 2;
            text.icon(MenuChrome.Icon.LEFT, FILTER_X + 6, arrowY, 1, Tone.INFO);
            text.icon(MenuChrome.Icon.RIGHT, FILTER_X + FILTER_W - 13, arrowY, 1, Tone.INFO);
        } else {
            label(text, selected().category().label(), FILTER_X, y, FILTER_W, MenuChrome.CYAN, ticks);
        }
        renderCard(text, ticks);
        int visible = Math.min(visibleRows(), listings.size() - first);
        Status selectedStatus = selected().status(availability);
        boolean varied = false;
        for (int i = first; i < first + visible; i++) {
            if (listings.get(i).status(availability) != selectedStatus) varied = true;
        }
        text.panel(6, listY() - 2, 308, visible * rowHeight() + 4);
        for (int i = first; i < first + visible; i++) {
            int top = listY() + (i - first) * rowHeight();
            if (i == index) text.focus(8, top, 300, rowHeight());
            Listing item = listings.get(i);
            int tagY = top + (rowHeight() - MenuChrome.compactLineHeight() - 2) / 2;
            if (item.badge() != null) text.gameBadge(13, tagY, item.badge(), 26);
            int right = 303;
            if (varied || i == index) {
                Status status = item.status(availability);
                String label = MenuStyle.pageText(status.label(), 86, COMPACT, ticks);
                right -= text.tagWidth(label);
                text.tag(right, tagY, label, status.tone);
            }
            int rowY = top + (rowHeight() - pitch()) / 2;
            if (category == 0 && hasCategoryFilter()) {
                int column = 180;
                label(text, item.category().label(), column, rowY, right - column - 6, MenuChrome.MUTED, ticks);
                right = column;
            }
            int left = item.badge() == null ? 14 : 45;
            label(text, item.card().name(), left, rowY, right - left - 5, i == index ? MenuChrome.WHITE : MenuChrome.TEXT, ticks);
        }
        text.scrollbar(309, listY(), visible * rowHeight(), first, visible, listings.size());
    }

    private void renderCard(TextSink text, int ticks) {
        Listing item = selected();
        int y = cardY() + 6;
        text.panel(6, cardY(), 308, cardHeight());
        text.icon(item.category().icon, 17, y + 2, 4, Tone.INFO);
        if (item.badge() != null) {
            int width = text.tagWidth(MenuChrome.gameBadgeText(item.badge()));
            text.gameBadge(31 - width / 2, cardY() + cardHeight() - pitch() - 8, item.badge());
        }
        int titleWidth = COPY_W;
        if (item.lesson().isPresent()) {
            String tag = MenuStyle.pageText(UiMessages.text("menu.mods.discover.learn.badge_caps"), 72, COMPACT, ticks);
            int tagWidth = text.tagWidth(tag);
            int tagX = COPY_X + COPY_W - tagWidth;
            int tagY = y + Math.max(0, (MenuChrome.labelLineHeight() - MenuChrome.compactLineHeight() - 2) / 2);
            text.tag(tagX, tagY, tag, Tone.INFO);
            titleWidth = Math.max(40, tagX - COPY_X - 4);
        }
        draw(text, MenuStyle.pageText(item.card().name(), titleWidth, 1, ticks), COPY_X, y, 1, MenuChrome.GOLD);
        y += MenuChrome.labelLineHeight() + 3;
        label(text, item.subtitle(), COPY_X, y, COPY_W, MenuChrome.CYAN, ticks);
        y += pitch() + 3;
        var preview = MenuStyle.wrap(item.card().description(), COPY_W, COMPACT);
        int count = (cardY() + cardHeight() - y - 4) / pitch();
        for (int i = 0; i < Math.min(count, preview.size()); i++) {
            String line = preview.get(i);
            if (i == count - 1 && preview.size() > count) line = previewEnd(line, COPY_W);
            draw(text, line, COPY_X, y + i * pitch(), COMPACT, MenuChrome.TEXT);
        }
    }

    static String previewEnd(String line, int width) {
        if (line.endsWith(".") || line.endsWith("!") || line.endsWith("?")) return line;
        int room = width - MenuChrome.compactWidth("...");
        if (MenuChrome.compactWidth(line) <= room) return line + "...";
        int split = line.lastIndexOf(' ');
        if (split <= 0 || MenuChrome.compactWidth(line.substring(0, split)) > room) {
            split = MenuStyle.fittingPrefix(line, room, COMPACT);
        }
        return line.substring(0, split) + "...";
    }

    private void renderDetails(TextSink text, Map<String, Boolean> availability, int ticks) {
        Listing item = selected();
        Boolean present = item.cartridge(availability);
        boolean missing = Boolean.FALSE.equals(present);
        boolean locate = missing && StockGameCatalog.isCartridgeCode(item.badge());
        String game = item.row() == null ? item.status(availability).label() : item.row().gameLabel().strip();
        if (present != null) game = missing
                ? UiMessages.text("menu.mods.discover.rom_missing", Map.of("game", MenuChrome.gameBadgeText(item.badge())))
                : UiMessages.text("menu.mods.discover.rom_found", Map.of("game", MenuChrome.gameBadgeText(item.badge())));
        int y = FILTER_Y + (filterHeight() - pitch()) / 2;
        label(text, item.category().label(), 9, y, 115, MenuChrome.CYAN, ticks);
        label(text, game, 130, y, 180, missing ? MenuChrome.AMBER : MenuChrome.MUTED, ticks);
        int height = actionY() - cardY() - 5;
        text.panel(6, cardY(), 308, height);
        int above = MenuChrome.compactMetrics().above();
        for (int i = 0; i < visibleLines() && i + offset < lines.size(); i++) {
            Line line = lines.get(i + offset);
            int lineY = cardY() + 6 + i * (pitch() + 1);
            switch (line.kind()) {
                case TITLE -> draw(text, line.text(), 13, lineY, COMPACT, MenuChrome.GOLD);
                case SECTION -> text.readingLine(line.text(), 13, lineY + above, ReadingStyle.SECTION, Tone.INFO);
                case FIELD -> text.readingLine(line.text(), 13, lineY + above, ReadingStyle.FIELD, Tone.MUTED);
                case BODY -> draw(text, line.text(), 13, lineY, COMPACT, MenuChrome.TEXT);
            }
        }
        text.scrollbar(308, cardY() + 3, height - 6, offset, visibleLines(), lines.size());
        int count = locate ? 3 : 2;
        for (int i = 0; i < count; i++) {
            String primary = item.row() == null ? UiMessages.text("menu.mods.discover.options")
                    : UiMessages.text("menu.mods.discover.manage");
            String title = i == 0 ? primary : i == count - 1
                    ? UiMessages.text("menu.mods.ui.back") : UiMessages.text("hub.ui.locate_rom");
            text.button(actionX(i, count), actionY(), actionWidth(count), actionHeight(),
                    MenuStyle.pageText(title, actionWidth(count) - 10, COMPACT, ticks), action == i, i == 0);
        }
    }

    private static void label(TextSink text, String value, int x, int y, int width, float[] colour, int ticks) {
        draw(text, MenuStyle.pageText(value, width, COMPACT, ticks), x, y, COMPACT, colour);
    }

    private static void draw(TextSink text, String value, int x, int y, float scale, float[] colour) {
        int above = scale == COMPACT ? MenuChrome.compactMetrics().above() : 0;
        text.draw(value, x, y + above, scale, colour[0], colour[1], colour[2], 1);
    }
}
