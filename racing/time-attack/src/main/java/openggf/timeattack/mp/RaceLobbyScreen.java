package openggf.timeattack.mp;

import com.openggf.mods.ModMessages;
import com.openggf.mods.ui.CompactFont;
import com.openggf.mods.ui.NameFont;
import com.openggf.mods.ui.PixelCanvas;
import openggf.timeattack.ui.LocalizedText;
import openggf.timeattack.ui.MenuPage;

import java.text.BreakIterator;
import java.util.ArrayList;
import java.util.List;

/**
 * The race lobby's main page as cards over the lobby level, in the in-race HUD's panel style
 * ({@link HudTextLayout}): a header with the room and what happens next, the players with their
 * ready state, the chat (or the vote, or the last round's results) and the menu. Cards size to
 * their content, so the level stays in view wherever they leave room. {@link #layout} is pure and
 * measured; {@link #draw} paints it in the compact and name fonts, or the faces of
 * {@link LocalizedText} for a language they do not cover. Scripts taller than those fonts get
 * taller titles, rows and bars.
 */
public final class RaceLobbyScreen {
    static final int MARGIN = 4;
    static final int GAP = 4;
    static final int INSET = 6;
    static final int TITLE_HEIGHT = 11;
    static final int HEADER_HEIGHT = 4 + NameFont.LINE_HEIGHT + 9 + 2;
    static final int PLAYER_HEIGHT = NameFont.LINE_HEIGHT + 1;
    static final int ACTION_HEIGHT = 12;
    static final int HINT_HEIGHT = 11;
    /** The same parts in a script that needs {@link LocalizedText#SHAPED_LINE} rows for a line. */
    private static final int TALL_TITLE_HEIGHT = LocalizedText.SHAPED_LINE + 1;
    private static final int TALL_HEADER_HEIGHT = 2 * LocalizedText.SHAPED_LINE + 4;
    private static final int TALL_HINT_HEIGHT = LocalizedText.SHAPED_LINE;
    /** Between a menu's notes and its actions, and between a card's two titles. */
    private static final int NOTES_GAP = 3;
    private static final int TITLES_GAP = 8;
    static final int DISABLED = 0xFF66778A;
    static final int READY = 0xFF80FF90;
    static final int FOCUS_FILL = 0x5067DDF5;
    static final int YOU_FILL = 0x26FFFFFF;
    static final int BAR = 0x70FFDD67;
    /**
     * Denser than the in-race HUD panel ({@link HudTextLayout#FILL}): the lobby's cards hold more
     * text, and ghost nameplates in the level behind must not show through it.
     */
    static final int CARD_FILL = 0xE6122032;

    private RaceLobbyScreen() {
    }

    /** One player row: the name in its owner's colour, a ready box, a HOST/NEW badge and the character. */
    public record Player(String name, int colour, boolean ready, boolean you, String badge, String tag, boolean hostBadge)
            implements Row {
        public Player(String name, int colour, boolean ready, boolean you, String badge, String tag) {
            this(name, colour, ready, you, badge, tag, "HOST".equals(badge));
        }
        public int height() { return PLAYER_HEIGHT; }
        public String plain() { return (ready ? "[x] " : "[ ] ") + name + " " + suffix(); }
        String suffix() { return badge.isEmpty() ? tag : badge + " " + tag; }
    }

    /**
     * A chat message; the sender's name takes their colour when it names exactly one player.
     * {@code split} is where the text's second line starts (after a space), or -1 for one line;
     * {@link #layout} wraps only the newest shown message.
     */
    public record Chat(String sender, int senderColour, String text, int split) implements Row {
        public Chat(String sender, int senderColour, String text) { this(sender, senderColour, text, -1); }
        public int height() { return split < 0 ? lineHeight() : 2 * lineHeight(); }
        int lineHeight() { return Math.max(LocalizedText.bodyHeight(sender), LocalizedText.bodyHeight(text)); }
        public String plain() { return sender.isEmpty() ? text : sender + ": " + text; }
    }

    /** A continuation line starts this far in from the sender, so it reads as the same message. */
    static final int CHAT_CONTINUATION_INDENT = 6;

    /** The sender as drawn: at most a third of the row, so the message keeps most of it. */
    static String chatSender(String sender, int rowWidth) {
        return sender.isEmpty() ? "" : LocalizedText.fitBody(null, sender, rowWidth / 3, "en");
    }

    /** Pixels the first line's text may use after the sender and its colon. */
    static int chatFirstRoom(Chat chat, int rowWidth) {
        String sender = chatSender(chat.sender(), rowWidth);
        return rowWidth - (sender.isEmpty() ? 0 : LocalizedText.bodyWidth(null, sender) + NameFont.width(": "));
    }

    /**
     * The newest message on two lines when it does not fit one: the first line ends at the last
     * space that fits (or, for one long word, its last fitting character), the rest continues
     * indented. A message longer than two lines ends with an ellipsis; Room details has it whole.
     */
    static Chat wrapNewest(Chat chat, int rowWidth) {
        int first = chatFirstRoom(chat, rowWidth);
        String text = chat.text();
        boolean shaped = LocalizedText.needsShaping(text);
        if (LocalizedText.bodyWidth(null, text, shaped) <= first) return chat;
        int split = 0;
        for (int space = text.indexOf(' ', 1); space > 0; space = text.indexOf(' ', space + 1)) {
            if (LocalizedText.bodyWidth(null, text.substring(0, space), shaped) > first) break;
            split = space + 1;
        }
        if (split == 0) {
            BreakIterator graphemes = BreakIterator.getCharacterInstance();
            graphemes.setText(text);
            split = graphemes.next();
            for (int end = graphemes.next(); end != BreakIterator.DONE; end = graphemes.next()) {
                if (LocalizedText.bodyWidth(null, text.substring(0, end), shaped) > first) break;
                split = end;
            }
        }
        return new Chat(chat.sender(), chat.senderColour(), text, split);
    }

    /**
     * A menu entry. A stepper shows its value between arrows. {@code split} is where the label's second
     * line starts, or -1 for one line; {@link #layout} wraps the labels too long for the card.
     */
    public record Action(String label, boolean focused, boolean enabled, int split) implements Row {
        public Action(String label, boolean focused, boolean enabled) { this(label, focused, enabled, -1); }
        public int height() { return split < 0 ? lineHeight() : 2 * lineHeight(); }
        int lineHeight() { return LocalizedText.needsShaping(label) ? LocalizedText.SHAPED_LINE : ACTION_HEIGHT; }
        /** Rows from its top to its capitals. */
        int capitalsTop() { return lineHeight() > ACTION_HEIGHT ? 4 : 2; }
        public String plain() { return (focused ? "> " : "  ") + label; }
    }

    /** A menu entry's label starts this far in, after its focus mark, and its second line this much further. */
    private static final int ACTION_INDENT = 8;

    /** {@code action} on two lines when one does not hold it: a stepper's value, or the words that no longer fit. */
    static Action wrapAction(Action action, int rowWidth) {
        String label = action.label();
        boolean shaped = LocalizedText.needsShaping(label);
        int room = rowWidth - ACTION_INDENT;
        if (LocalizedText.bodyWidth(null, label, shaped) <= room) return action;
        int split = label.lastIndexOf(" < ") + 1;
        for (int space = split > 0 ? -1 : label.indexOf(' ', 1); space > 0; space = label.indexOf(' ', space + 1)) {
            if (LocalizedText.bodyWidth(null, label.substring(0, space), shaped) > room) break;
            split = space + 1;
        }
        return split == 0 ? action : new Action(label, action.focused(), action.enabled(), split);
    }

    /** A numbered vote option with its share of the votes. */
    public record Choice(int number, String label, int votes, int total) implements Row {
        public int height() { return ACTION_HEIGHT; }
        public String plain() { return number + " " + label + " " + votes; }
    }

    /** A line of compact text, or of name-font text for sentences and anything a player typed. */
    public record Note(String text, int colour, boolean names) implements Row {
        public Note { names = names || !LocalizedText.compactCovers(text, true); }
        public int height() { return names ? LocalizedText.bodyHeight(text) : HudTextLayout.LINE_HEIGHT; }
        public String plain() { return text; }
    }

    public sealed interface Row permits Player, Chat, Action, Choice, Note {
        int height();
        String plain();
    }

    /**
     * A translucent card with an accent bar, a compact title (and right-hand title, in
     * {@code titleRightColour}: amber for an UNVERIFIED board) and its rows. A menu too long for the
     * screen shows the {@code actionsFirst}th of its {@code actionsTotal} entries first.
     */
    public record Card(int x, int y, int width, int height, String title, String titleRight,
                       boolean focused, List<Row> rows, int titleRightColour, int actionsFirst, int actionsTotal) {
        public Card { rows = List.copyOf(rows); }

        public Card(int x, int y, int width, int height, String title, String titleRight, boolean focused,
                    List<Row> rows, int titleRightColour) {
            this(x, y, width, height, title, titleRight, focused, rows, titleRightColour, 0, 0);
        }

        public Card(int x, int y, int width, int height, String title, String titleRight, boolean focused,
                    List<Row> rows) {
            this(x, y, width, height, title, titleRight, focused, rows, HudTextLayout.MUTED);
        }
    }

    /**
     * Everything the lobby shows, as cards plus the key hint along the bottom edge. {@code chip} is
     * an outlined tag beside the phase ({@code LOADING} while a mass start loads), or empty.
     */
    public record Screen(Card header, String headerName, String phase, int phaseColour,
                         List<Card> cards, List<MenuPage.Hint> hints, String chip) {
        public Screen { cards = List.copyOf(cards); hints = List.copyOf(hints); }

        public Screen(Card header, String headerName, String phase, int phaseColour, List<Card> cards,
                      List<MenuPage.Hint> hints) {
            this(header, headerName, phase, phaseColour, cards, hints, "");
        }

        /** The page's text in drawing order (tests and logs). */
        public String plain() {
            StringBuilder out = new StringBuilder(headerName).append(" | ").append(phase);
            if (!chip.isEmpty()) out.append(" [").append(chip).append(']');
            for (Row row : header.rows()) out.append(" | ").append(row.plain());
            for (Card card : cards) {
                out.append(" || ").append(card.title());
                if (!card.titleRight().isEmpty()) out.append(" ").append(card.titleRight());
                for (Row row : card.rows()) out.append(" | ").append(row.plain());
            }
            out.append(" ||");
            for (MenuPage.Hint hint : hints) out.append(' ').append(hint.key()).append(' ').append(hint.label());
            return out.toString();
        }
    }

    /**
     * What the lobby has to say, gathered by {@link RaceLobbyView}.
     *
     * @param players     every player, the room's owner first
     * @param secondary   the card under the players: the vote, the results or the chat
     * @param status      the right-hand card's notes above the menu (how many are not ready, a notice)
     */
    public record Model(String roomName, String track, String phase, int phaseColour, boolean verified,
                        List<Player> players, int maxPlayers, int playerPage, boolean playersFocused,
                        Secondary secondary, String menuTitle, String menuTitleRight, List<Note> status,
                        List<Action> actions, List<MenuPage.Hint> hints, String timesLabel, String chip) {
        public Model(String roomName, String track, String phase, int phaseColour, boolean verified,
                     List<Player> players, int maxPlayers, int playerPage, boolean playersFocused,
                     Secondary secondary, String menuTitle, String menuTitleRight, List<Note> status,
                     List<Action> actions, List<MenuPage.Hint> hints) {
            this(roomName, track, phase, phaseColour, verified, players, maxPlayers, playerPage, playersFocused,
                    secondary, menuTitle, menuTitleRight, status, actions, hints, "", "");
        }
    }

    /**
     * The card under the players: its title, right-hand title (in {@code titleRightColour}), rows and
     * whether it holds the focus.
     */
    public record Secondary(String title, String titleRight, List<Row> rows, boolean focused,
                            int newestFirstOffset, int titleRightColour) {
        public Secondary(String title, String titleRight, List<Row> rows, boolean focused, int newestFirstOffset) {
            this(title, titleRight, rows, focused, newestFirstOffset, HudTextLayout.MUTED);
        }
    }

    /** Players per page on a screen this size: as many as leave the card under them, if any, room for its rows. */
    public static int playersPerPage(int width, int height, Secondary secondary, ModMessages messages) {
        boolean tall = tall(messages);
        int cardWidth = leftWidth(width);
        int room = columnBottom(height, tall) - columnTop(tall)
                - frameHeight(playersTitle(messages), "< 99/99 >", cardWidth);
        if (secondary != null) room -= GAP
                + frameHeight(secondary.title(), secondary.titleRight(), cardWidth) + secondaryRoom(secondary, tall);
        return Math.max(1, room / PLAYER_HEIGHT);
    }

    /**
     * Rows of pixels the card under the players can count on: a vote or results show every row. The
     * chat always gets two lines, which its newest message may take, so that a long message does not
     * change how many players a page holds.
     */
    private static int secondaryRoom(Secondary secondary, boolean tall) {
        int chat = 2 * (tall ? LocalizedText.SHAPED_LINE : NameFont.LINE_HEIGHT);
        return secondary.newestFirstOffset() < 0 ? Math.max(chat, height(secondary.rows())) : chat;
    }

    private static String playersTitle(ModMessages messages) {
        return messages == null ? "PLAYERS" : messages.text("lobby.card.players");
    }

    /** Width of the cards in the left column. */
    private static int leftWidth(int width) {
        return (width - 2 * MARGIN - GAP) * 54 / 100;
    }

    /** Whether the page's own words are in a script taller than its fonts. */
    private static boolean tall(ModMessages messages) {
        return messages != null && LocalizedText.needsShaping(messages.text("lobby.card.players"));
    }

    private static int columnTop(boolean tall) {
        return MARGIN + (tall ? TALL_HEADER_HEIGHT : HEADER_HEIGHT) + GAP;
    }

    static int columnBottom(int height) {
        return columnBottom(height, false);
    }

    private static int columnBottom(int height, boolean tall) {
        return height - MARGIN - (tall ? TALL_HINT_HEIGHT : HINT_HEIGHT) - 2;
    }

    private static int titleHeight(String title, String titleRight) {
        return LocalizedText.needsShaping(title) || LocalizedText.needsShaping(titleRight) ? TALL_TITLE_HEIGHT
                : TITLE_HEIGHT;
    }

    /** Whether the right-hand title of a card {@code width} wide takes a line of its own, as one does not hold both. */
    private static boolean titlesStack(String title, String titleRight, int width) {
        if (titleRight.isEmpty()) return false;
        boolean names = LocalizedText.anyNames(title, titleRight);
        return LocalizedText.compactWidth(null, title, names) + TITLES_GAP
                + LocalizedText.compactWidth(null, titleRight, names) > width - 2 * INSET;
    }

    /** Rows of a card {@code width} wide besides those of its content. */
    private static int frameHeight(String title, String titleRight, int width) {
        return titleHeight(title, titleRight) * (titlesStack(title, titleRight, width) ? 2 : 1) + 4;
    }

    private static int height(List<? extends Row> rows) {
        return rows.stream().mapToInt(Row::height).sum();
    }

    public static Screen layout(Model model, int width, int height) {
        return layout(model, width, height, null);
    }

    public static Screen layout(Model model, int width, int height, ModMessages messages) {
        int inner = width - 2 * MARGIN;
        boolean tall = tall(messages);
        // Room members see the times; a Competition room's view names its own label (design D17).
        String times = !model.timesLabel().isEmpty() ? model.timesLabel()
                : RoomAccessView.sharedTimes(messages) + "  "
                        + RoomAccessView.verificationFact(model.verified(), messages);
        List<Row> headerRows = List.of(new Note(model.track() + "   " + times, HudTextLayout.MUTED, false));
        int top = columnTop(tall);
        int bottom = columnBottom(height, tall);
        Card header = new Card(MARGIN, MARGIN, inner, top - GAP - MARGIN, "", "", false, headerRows);

        int leftWidth = leftWidth(width);
        int rightX = MARGIN + leftWidth + GAP;
        int rightWidth = width - MARGIN - rightX;
        List<Card> cards = new ArrayList<>();

        boolean secondary = model.secondary() != null;
        int perPage = playersPerPage(width, height, model.secondary(), messages);
        int pages = Math.max(1, (model.players().size() + perPage - 1) / perPage);
        int page = Math.clamp(model.playerPage(), 0, pages - 1);
        List<Row> shown = new ArrayList<>(model.players().subList(Math.min(model.players().size(), page * perPage),
                Math.min(model.players().size(), (page + 1) * perPage)));
        String count = model.players().size() + (model.maxPlayers() > 0 ? "/" + model.maxPlayers() : "");
        String pageLabel = pages > 1 ? "< " + (page + 1) + "/" + pages + " >" : count;
        String playersTitle = playersTitle(messages);
        int playersHeight = frameHeight(playersTitle, pageLabel, leftWidth) + Math.max(1, shown.size()) * PLAYER_HEIGHT;
        cards.add(new Card(MARGIN, top, leftWidth, playersHeight, playersTitle, pageLabel,
                model.playersFocused(), shown));

        if (secondary) {
            Secondary second = model.secondary();
            int y = top + playersHeight + GAP;
            int frame = frameHeight(second.title(), second.titleRight(), leftWidth);
            int room = bottom - y - frame;
            List<Row> secondRows = new ArrayList<>(second.rows());
            int newest = secondRows.size() - 1 - Math.max(0, second.newestFirstOffset());
            // The newest message may take a second line; older ones stay one line each.
            if (second.newestFirstOffset() >= 0 && newest >= 0 && secondRows.get(newest) instanceof Chat chat)
                secondRows.set(newest, wrapNewest(chat, leftWidth - 2 * INSET));
            List<Row> rows = fitRows(secondRows, room, second.newestFirstOffset());
            cards.add(new Card(MARGIN, y, leftWidth, frame + height(rows), second.title(), second.titleRight(),
                    second.focused(), rows, second.titleRightColour()));
        }

        // Status notes wrap by measured width inside the menu card, within the room the actions
        // leave; a note that still does not fit ends its last line with an ellipsis. Sentences use
        // the name font (13 px lines), as the rows do.
        int noteWidth = rightWidth - 2 * INSET;
        int frame = frameHeight(model.menuTitle(), model.menuTitleRight(), rightWidth)
                + (model.status().isEmpty() ? 0 : NOTES_GAP);
        List<Action> actions = model.actions().stream().map(action -> wrapAction(action, noteWidth)).toList();
        // A tall script's menu may scroll, so its notes only leave room for a few entries.
        int noteRoom = bottom - top - frame - (tall ? Math.min(height(actions), 3 * LocalizedText.SHAPED_LINE) : height(actions));
        List<Row> menu = new ArrayList<>();
        String languageTag = messages == null ? "en" : messages.languageTag();
        for (Note note : model.status()) {
            int lineHeight = note.height();
            List<String> lines = note.names() ? wrapNames(note.text(), noteWidth, languageTag)
                    : wrapCompact(note.text(), noteWidth, languageTag);
            int fit = Math.max(1, Math.min(lines.size(), noteRoom / lineHeight));
            for (int i = 0; i < fit; i++) {
                String line = lines.get(i);
                if (i == fit - 1 && fit < lines.size()) {
                    String rest = line + " " + lines.get(i + 1);
                    line = note.names() ? LocalizedText.fitBody(null, rest, noteWidth, languageTag)
                            : CompactFont.fit(rest, noteWidth, 1);
                }
                menu.add(new Note(line, note.colour(), note.names()));
            }
            noteRoom -= fit * lineHeight;
        }
        int[] visible = visibleActions(actions, bottom - top - frame - height(menu));
        menu.addAll(actions.subList(visible[0], visible[1]));
        cards.add(new Card(rightX, top, rightWidth, frame + height(menu), model.menuTitle(), model.menuTitleRight(),
                false, menu, HudTextLayout.MUTED, visible[0], actions.size()));
        return new Screen(header, model.roomName(), model.phase(), model.phaseColour(), cards, model.hints(),
                model.chip());
    }

    /** The menu entries that fit in {@code room} pixels around the focused one: {@code {first, end}}. */
    private static int[] visibleActions(List<Action> actions, int room) {
        if (actions.isEmpty()) return new int[] {0, 0};
        int first = 0;
        for (int i = 0; i < actions.size(); i++) if (actions.get(i).focused()) first = i;
        int end = first + 1;
        int used = actions.get(first).height();
        for (boolean grew = true; grew; ) {
            grew = false;
            if (first > 0 && used + actions.get(first - 1).height() <= room) {
                used += actions.get(--first).height();
                grew = true;
            }
            if (end < actions.size() && used + actions.get(end).height() <= room) {
                used += actions.get(end++).height();
                grew = true;
            }
        }
        return new int[] {first, end};
    }

    /** Lines of names or sentences no wider than {@code width}, split at locale break points. */
    static List<String> wrapNames(String text, int width) {
        return wrapNames(text, width, "en");
    }

    static List<String> wrapNames(String text, int width, String languageTag) {
        List<String> lines = new ArrayList<>();
        for (String line : MenuPage.wrap(null, text, Math.max(1, width), languageTag)) {
            lines.add(LocalizedText.fitBody(null, line, width, languageTag));
        }
        return lines;
    }

    /** Compact-font lines no wider than {@code width}, split at locale break points. */
    static List<String> wrapCompact(String text, int width) {
        return wrapCompact(text, width, "en");
    }

    static List<String> wrapCompact(String text, int width, String languageTag) {
        List<String> lines = new ArrayList<>();
        for (String line : LocalizedText.wrap(text, Math.max(1, width), t -> CompactFont.width(t, 1), languageTag)) {
            lines.add(CompactFont.fit(line, width, 1));
        }
        return lines;
    }

    /**
     * The rows that fit in {@code room} pixels. Chat keeps its newest lines (skipping
     * {@code newestFirstOffset} of them when paging back); other cards keep their first rows.
     */
    private static List<Row> fitRows(List<Row> rows, int room, int newestFirstOffset) {
        if (newestFirstOffset < 0) {
            List<Row> kept = new ArrayList<>();
            int used = 0;
            for (Row row : rows) {
                if (used + row.height() > room) break;
                kept.add(row);
                used += row.height();
            }
            return kept;
        }
        int end = Math.max(0, rows.size() - newestFirstOffset);
        List<Row> kept = new ArrayList<>();
        int used = 0;
        for (int i = end - 1; i >= 0; i--) {
            Row row = rows.get(i);
            if (used + row.height() > room) break;
            kept.addFirst(row);
            used += row.height();
        }
        return kept;
    }

    public static void draw(PixelCanvas canvas, Screen screen) {
        Card header = screen.header();
        panel(canvas, header, false);
        int right = header.x() + header.width() - INSET;
        int capitals = header.y() + (header.height() > HEADER_HEIGHT ? 7 : 5);
        int phaseWidth = LocalizedText.compactWidth(canvas, screen.phase());
        int chipWidth = screen.chip().isEmpty() ? 0 : MenuPage.tagWidth(canvas, screen.chip()) + 4;
        int nameRoom = header.width() - 2 * INSET - phaseWidth - chipWidth - 8;
        LocalizedText.drawCompact(canvas, LocalizedText.fitBody(canvas, screen.headerName(), nameRoom, "en"),
                header.x() + INSET, capitals, HudTextLayout.WHITE, true);
        LocalizedText.drawCompact(canvas, screen.phase(), right - phaseWidth, capitals, screen.phaseColour());
        if (chipWidth > 0) MenuPage.tag(canvas, right - phaseWidth - chipWidth, capitals - 2, screen.chip(),
                HudTextLayout.ACCENT);
        Note track = (Note) header.rows().getFirst();
        String fittedTrack = LocalizedText.fitCompact(canvas, track.text(), header.width() - 2 * INSET, "en");
        HudTextLayout.compact(canvas, fittedTrack, header.x() + INSET,
                header.y() + header.height() - (header.height() > HEADER_HEIGHT ? 13 : 11), track.colour());

        for (Card card : screen.cards()) {
            panel(canvas, card, card.focused());
            int y = titles(canvas, card, card.focused() ? HudTextLayout.GOLD : HudTextLayout.ACCENT,
                    card.focused() ? HudTextLayout.GOLD : card.titleRightColour());
            boolean afterNotes = false;
            for (Row row : card.rows()) {
                if (row instanceof Action && afterNotes) {
                    y += NOTES_GAP;
                    afterNotes = false;
                }
                if (row instanceof Note) afterNotes = true;
                drawRow(canvas, card, row, y);
                y += row.height();
            }
            List<Row> actions = card.rows().stream().filter(Action.class::isInstance).toList();
            if (card.actionsTotal() > actions.size()) MenuPage.scrollbar(canvas, card.x() + card.width() - 3,
                    y - height(actions), height(actions), card.actionsFirst(), actions.size(), card.actionsTotal());
        }

        // Key caps on a plate along the bottom edge; arrow hints give way first at narrow widths.
        List<MenuPage.Hint> hints = MenuPage.fitHints(canvas, screen.hints(), canvas.width() - 2 * MARGIN - 2 * INSET);
        int hintWidth = MenuPage.hintsWidth(canvas, hints) + 2 * INSET;
        int hintX = (canvas.width() - hintWidth) / 2;
        int hintHeight = 2 + (hints.stream().anyMatch(hint -> LocalizedText.needsShaping(hint.label()))
                ? TALL_HINT_HEIGHT : HINT_HEIGHT);
        int hintY = canvas.height() - MARGIN - hintHeight;
        canvas.fill(hintX, hintY, hintWidth, hintHeight, CARD_FILL);
        MenuPage.hints(canvas, hintX + INSET, hintY + (hintHeight - HINT_HEIGHT) / 2, hints, HudTextLayout.WHITE);
    }

    /** Draws a card's titles, the right-hand one below the other where they would meet, and returns the y of its first row. */
    private static int titles(PixelCanvas canvas, Card card, int titleColour, int rightColour) {
        boolean names = LocalizedText.anyNames(card.title(), card.titleRight());
        int titleHeight = titleHeight(card.title(), card.titleRight());
        int capitals = card.y() + (titleHeight > TITLE_HEIGHT ? 6 : 3);
        int inner = card.width() - 2 * INSET;
        LocalizedText.drawCompact(canvas, LocalizedText.fitCompact(canvas, card.title(), inner, "en", names),
                card.x() + INSET, capitals, titleColour, names);
        String right = LocalizedText.fitCompact(canvas, card.titleRight(), inner, "en", names);
        LocalizedText.drawCompact(canvas, right, card.x() + INSET + inner - LocalizedText.compactWidth(canvas, right, names),
                capitals + (titlesStack(card.title(), card.titleRight(), card.width()) ? titleHeight : 0), rightColour, names);
        return card.y() + frameHeight(card.title(), card.titleRight(), card.width()) - 2;
    }

    private static void panel(PixelCanvas canvas, Card card, boolean focused) {
        canvas.fill(card.x(), card.y(), card.width(), card.height(), CARD_FILL);
        canvas.fill(card.x(), card.y(), 2, card.height(), focused ? HudTextLayout.GOLD : HudTextLayout.ACCENT);
    }

    private static void drawRow(PixelCanvas canvas, Card card, Row row, int y) {
        int left = card.x() + INSET;
        int right = card.x() + card.width() - INSET;
        switch (row) {
            case Player player -> {
                if (player.you()) canvas.fill(card.x() + 3, y, card.width() - 5, PLAYER_HEIGHT - 1, YOU_FILL);
                int boxY = y + 4;
                if (player.ready()) {
                    canvas.fill(left, boxY, 5, 5, READY);
                } else {
                    canvas.fill(left, boxY, 5, 1, DISABLED);
                    canvas.fill(left, boxY + 4, 5, 1, DISABLED);
                    canvas.fill(left, boxY, 1, 5, DISABLED);
                    canvas.fill(left + 4, boxY, 1, 5, DISABLED);
                }
                int tagWidth = LocalizedText.compactWidth(canvas, player.tag());
                int badgeWidth = player.badge().isEmpty() ? 0 : LocalizedText.compactWidth(canvas, player.badge()) + 4;
                int nameX = left + 9;
                int capitals = y + NameFont.BASELINE - 7;
                String name = LocalizedText.fitBody(canvas, player.name(), right - nameX - tagWidth - badgeWidth - 4, "en");
                LocalizedText.drawCompact(canvas, name, nameX, capitals, player.colour(), true);
                LocalizedText.drawCompact(canvas, player.tag(), right - tagWidth, capitals, HudTextLayout.MUTED);
                if (!player.badge().isEmpty()) {
                    LocalizedText.drawCompact(canvas, player.badge(), right - tagWidth - badgeWidth, capitals,
                            player.hostBadge() ? HudTextLayout.GOLD : HudTextLayout.ACCENT);
                }
            }
            case Chat chat -> {
                boolean shaped = LocalizedText.needsShaping(chat.text());
                int lineHeight = chat.lineHeight();
                int capitals = y + HudTextLayout.capitalsTop(lineHeight);
                // Where a line of the message goes for its capitals to start there.
                int textY = y + LocalizedText.rowInset(lineHeight, LocalizedText.bodyHeight(chat.text()));
                String sender = chatSender(chat.sender(), right - left);
                int x = left;
                if (!sender.isEmpty()) {
                    LocalizedText.drawCompact(canvas, sender, left, capitals, chat.senderColour(), true);
                    x += LocalizedText.bodyWidth(canvas, sender);
                    LocalizedText.drawCompact(canvas, ":", x, capitals, HudTextLayout.WHITE, true);
                    x += NameFont.width(": ");
                }
                String first = chat.split() < 0 ? chat.text() : chat.text().substring(0, chat.split()).stripTrailing();
                LocalizedText.drawBody(canvas, LocalizedText.fitBody(canvas, first, right - x, "en", shaped), x, textY,
                        HudTextLayout.WHITE, shaped);
                if (chat.split() >= 0) {
                    int indent = left + CHAT_CONTINUATION_INDENT;
                    String rest = chat.text().substring(chat.split());
                    LocalizedText.drawBody(canvas, LocalizedText.fitBody(canvas, rest, right - indent, "en", shaped), indent,
                            textY + lineHeight, HudTextLayout.WHITE, shaped);
                }
            }
            case Action action -> {
                int capitals = y + action.capitalsTop();
                if (action.focused()) {
                    canvas.fill(card.x() + 3, y, card.width() - 5, action.height() - 1, FOCUS_FILL);
                    CompactFont.draw(canvas, ">", left, capitals, 1, HudTextLayout.GOLD);
                }
                int argb = action.enabled() ? HudTextLayout.WHITE : DISABLED;
                int textX = left + ACTION_INDENT;
                String label = action.split() < 0 ? action.label()
                        : action.label().substring(0, action.split()).stripTrailing();
                LocalizedText.drawCompact(canvas, LocalizedText.fitBody(canvas, label, right - textX, "en"), textX, capitals,
                        argb, true);
                if (action.split() >= 0) {
                    textX += ACTION_INDENT;
                    String rest = action.label().substring(action.split());
                    LocalizedText.drawCompact(canvas, LocalizedText.fitBody(canvas, rest, right - textX, "en"), textX,
                            capitals + action.lineHeight(), argb, true);
                }
            }
            case Choice choice -> {
                canvas.fill(left, y + 1, 9, 9, HudTextLayout.GOLD);
                CompactFont.draw(canvas, Integer.toString(choice.number()), left + 2, y + 2, 1, 0xFF122032);
                String votes = Integer.toString(choice.votes());
                int votesWidth = CompactFont.width(votes, 1);
                int labelX = left + 13;
                CompactFont.draw(canvas, CompactFont.fit(choice.label(), right - labelX - votesWidth - 6, 1),
                        labelX, y + 2, 1, HudTextLayout.WHITE);
                CompactFont.draw(canvas, votes, right - votesWidth, y + 2, 1, HudTextLayout.GOLD);
                if (choice.total() > 0 && choice.votes() > 0) {
                    int span = right - labelX;
                    canvas.fill(labelX, y + 10, Math.max(1, span * choice.votes() / choice.total()), 1, BAR);
                }
            }
            case Note note -> {
                String shown = note.names() ? LocalizedText.fitBody(canvas, note.text(), right - left, "en")
                        : CompactFont.fit(note.text(), right - left, 1);
                HudTextLayout.compact(canvas, shown, left, y + HudTextLayout.capitalsTop(note.height()), note.colour(),
                        note.names());
            }
        }
    }

    /**
     * The Competition race menu, opened by the pause key during a race that never pauses (design
     * D11): CHAT and LEAVE, where LEAVE asks first because leaving forfeits the round as a DNF. It is
     * a small card in the right column above the progress strip, so the race stays in view and the
     * room's plates stay readable; the runtime acts on its {@link Outcome} and keeps stepping.
     */
    public static final class RaceMenu {
        /** What the player chose this tick. RETRY is a solo race's restart. */
        public enum Outcome { NONE, CHAT, FORFEIT, CLOSE, RETRY }

        private boolean confirming;
        private int focus;
        private final boolean solo;
        private final ModMessages messages;

        public RaceMenu() { this(false, null); }

        public RaceMenu(boolean solo) { this(solo, null); }

        public RaceMenu(boolean solo, ModMessages messages) {
            this.solo = solo;
            this.messages = messages;
        }

        private String t(String id, String fallback) { return messages == null ? fallback : messages.text(id); }

        public boolean solo() { return solo; }

        public boolean confirming() { return confirming; }

        public int focus() { return focus; }

        /** One tick of edge-triggered input. Back closes, or cancels the confirm. */
        public Outcome update(boolean up, boolean down, boolean accept, boolean back) {
            if (back) {
                if (!confirming) return Outcome.CLOSE;
                confirming = false;
                focus = 1;
                return Outcome.NONE;
            }
            if (up || down) focus = 1 - focus;
            if (!accept) return Outcome.NONE;
            if (solo) return focus == 0 ? Outcome.RETRY : Outcome.FORFEIT;
            if (confirming) {
                if (focus == 1) return Outcome.FORFEIT;
                confirming = false;
                focus = 1;
                return Outcome.NONE;
            }
            if (focus == 0) return Outcome.CHAT;
            // The safe choice takes the focus first, so a second press never forfeits by accident.
            confirming = true;
            focus = 0;
            return Outcome.NONE;
        }

        /** The card's rows: the two actions, or the forfeit question and its two answers. */
        public List<Row> rows() {
            if (confirming) return List.of(
                    new Note(t("race_menu.counts_as_dnf", "COUNTS AS DNF"), HudTextLayout.AMBER, false),
                    new Action(t("race_menu.keep_racing", "Keep racing"), focus == 0, true),
                    new Action(t("race_menu.forfeit_leave", "Forfeit and leave"), focus == 1, true));
            if (solo) return List.of(
                    new Action(t("race_menu.restart", "Restart race"), focus == 0, true),
                    new Action(t("race_menu.leave", "Leave race"), focus == 1, true));
            return List.of(
                    new Action(t("race_menu.chat", "Chat"), focus == 0, true),
                    new Action(t("race_menu.leave", "Leave race"), focus == 1, true));
        }

        /** The card sized to its widest row, right-aligned above the progress strip. */
        public Card layout(int width, int height) {
            List<Row> rows = rows();
            String title = confirming ? t("race_menu.title_leave", "LEAVE RACE?") : t("race_menu.title", "RACE");
            String right = confirming || solo ? "" : t("badge.live", "LIVE");
            boolean names = LocalizedText.anyNames(title, right);
            int inner = LocalizedText.compactWidth(null, title, names)
                    + (right.isEmpty() ? 0 : TITLES_GAP + LocalizedText.compactWidth(null, right, names));
            for (Row row : rows) {
                inner = Math.max(inner, switch (row) {
                    case Action action -> 10 + LocalizedText.bodyWidth(null, action.label());
                    case Note note -> LocalizedText.compactWidth(null, note.text());
                    default -> 0;
                });
            }
            // Wide enough for the language's longest row, clear of the native HUD's left columns.
            int cardWidth = Math.min(Math.min(HudTextLayout.WIDEST_PANEL, width - 104), inner + 2 * INSET);
            int cardHeight = frameHeight(title, right, cardWidth) + RaceLobbyScreen.height(rows) + (confirming ? NOTES_GAP : 0);
            int y = height - 3 - 13 - MultiplayerHudRenderer.PLATE_GAP - cardHeight;
            return new Card(width - MARGIN - cardWidth, y, cardWidth, cardHeight, title, right, true, rows,
                    HudTextLayout.GOLD);
        }

        /** Draws the card; in the question each answer leads with its consequence's icon. */
        public void draw(PixelCanvas canvas) {
            Card card = layout(canvas.width(), canvas.height());
            panel(canvas, card, true);
            int y = titles(canvas, card, confirming ? HudTextLayout.AMBER : HudTextLayout.GOLD, HudTextLayout.ACCENT);
            int left = card.x() + INSET;
            int room = card.width() - 2 * INSET;
            int actionIndex = 0;
            for (Row row : card.rows()) {
                if (row instanceof Note note) {
                    drawRow(canvas, card, note, y);
                    y += note.height() + NOTES_GAP;
                    continue;
                }
                Action action = (Action) row;
                int capitals = y + action.capitalsTop();
                if (action.focused()) canvas.fill(card.x() + 3, y, card.width() - 5, action.height() - 1, FOCUS_FILL);
                if (confirming) {
                    MenuPage.icon(canvas, actionIndex == 1 ? MenuPage.Tone.WARNING : MenuPage.Tone.GOOD, left, capitals);
                } else if (action.focused()) {
                    CompactFont.draw(canvas, ">", left, capitals, 1, HudTextLayout.GOLD);
                }
                String label = LocalizedText.fitBody(canvas, action.label(), room - 10, "en");
                LocalizedText.drawCompact(canvas, label, left + 10, capitals, HudTextLayout.WHITE, true);
                actionIndex++;
                y += action.height();
            }
        }
    }
}
