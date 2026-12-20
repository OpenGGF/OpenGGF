package typinghog.hub;

import com.openggf.mods.scene.SceneCanvas;
import java.util.List;
import typinghog.core.KeyboardChoice;
import typinghog.core.KeyboardText;
import typinghog.hub.model.Profile;
import typinghog.hub.model.WordMenu;
import typinghog.save.LaunchIntent;

/**
 * Options: difficulty, dictionaries (the standard list is always on; Sonic lore, tricky words
 * and the player's own {@code words.txt} mix in, as in Overkill), Capitals and Punctuation,
 * the No-Fail and Slow-Motion assists, the voice (the Mega Drive DAC render, the clean
 * render, or off) and the keyboard layout Tails' guide draws (AUTO or a listed layout). Left and Right (or Enter) change a row; typing a row's name changes it,
 * typing EASY, NORMAL, HARD or EXPERT sets the difficulty and MEGA DRIVE or CLEAN the voice.
 * Every change is saved at once and travels in each launch's intent.
 */
final class OptionsScreen implements Screen {
    private static final int ROWS = 11;
    private static final int ROW_H = 13;
    private static final int KEYBOARD = 9;
    private static final int TOP = 33;

    private final WordMenu words = new WordMenu(List.of(
            WordMenu.Item.of("DIFFICULTY", "difficulty"),
            WordMenu.Item.of("SONIC LORE WORDS", "lore", "sonic lore"),
            WordMenu.Item.of("TRICKY WORDS", "tricky"),
            WordMenu.Item.of("YOUR WORD LIST", "your words", "user", "word list"),
            WordMenu.Item.of("CAPITALS", "capitals"),
            WordMenu.Item.of("PUNCTUATION", "punctuation"),
            WordMenu.Item.of("NO-FAIL", "no fail", "nofail"),
            WordMenu.Item.of("SLOW-MOTION", "slow motion", "slowmo", "slow"),
            WordMenu.Item.of("VOICE", "voice"),
            WordMenu.Item.of(KeyboardText.OPTION, "keyboard", "layout"),
            WordMenu.Item.of("BACK", "back", "menu"),
            WordMenu.Item.of("EASY", "easy"),
            WordMenu.Item.of("NORMAL", "normal"),
            WordMenu.Item.of("HARD", "hard"),
            WordMenu.Item.of("EXPERT", "expert"),
            WordMenu.Item.of("MEGA DRIVE", "mega drive", "megadrive"),
            WordMenu.Item.of("CLEAN", "clean")));
    private int cursor;
    private int scroll;
    private long shakeTick = -100;
    private long changeTick = -100;

    @Override public String name() { return "OPTIONS"; }

    @Override public void open(HubScene hub) {
        words.clear();
        hub.audio.theme(HubAudio.Theme.MENU);
    }

    @Override public void update(HubScene hub) {
        Controls in = hub.controls;
        if (in.up()) move(hub, -1);
        if (in.down()) move(hub, 1);
        if (in.left()) change(hub, cursor, -1);
        if (in.right()) change(hub, cursor, 1);
        if (in.backspace()) words.backspace();
        switch (words.type(in.typed())) {
            case REJECTED -> {
                shakeTick = hub.ticks;
                hub.audio.cue(HubAudio.Cue.ERROR);
            }
            case MOVED -> {
                hub.audio.cue(HubAudio.Cue.KEY);
                if (words.cursor() < ROWS) cursor = words.cursor();
            }
            case SELECTED -> {
                int item = words.selected();
                if (item >= ROWS + 4) {
                    cursor = 8;
                    hub.profile.voice(item == ROWS + 4 ? LaunchIntent.Voice.MEGADRIVE : LaunchIntent.Voice.CLEAN);
                    changed(hub);
                } else if (item >= ROWS) {
                    cursor = 0;
                    set(hub, LaunchIntent.Difficulty.values()[item - ROWS]);
                } else {
                    cursor = item;
                    if (item == ROWS - 1) {
                        hub.go(hub.menu);
                        return;
                    }
                    change(hub, item, 1);
                }
            }
            default -> { }
        }
        if (in.accept()) {
            if (cursor == ROWS - 1) {
                hub.audio.cue(HubAudio.Cue.BACK);
                hub.go(hub.menu);
                return;
            }
            change(hub, cursor, 1);
        } else if (in.back()) {
            hub.audio.cue(HubAudio.Cue.BACK);
            hub.go(hub.menu);
        }
    }

    private void move(HubScene hub, int delta) {
        cursor = Math.floorMod(cursor + delta, ROWS);
        words.setCursor(cursor);
        words.clear();
        hub.audio.cue(HubAudio.Cue.MOVE);
    }

    private void set(HubScene hub, LaunchIntent.Difficulty d) {
        hub.profile.difficulty(d);
        changed(hub);
    }

    private void change(HubScene hub, int row, int delta) {
        Profile p = hub.profile;
        switch (row) {
            case 0 -> {
                LaunchIntent.Difficulty[] all = LaunchIntent.Difficulty.values();
                p.difficulty(all[Math.floorMod(p.difficulty().ordinal() + delta, all.length)]);
            }
            case 1 -> p.lore(!p.lore());
            case 2 -> p.tricky(!p.tricky());
            case 3 -> {
                if (hub.userWords() == 0 && !p.userWords()) {
                    hub.refuse(hub.msg("options.refuse.user_words",
                            java.util.Map.of("path", HubScene.MOD_FOLDER.toUpperCase(java.util.Locale.ROOT) + "WORDS.TXT")));
                    return;
                }
                p.userWords(!p.userWords());
            }
            case 4 -> p.capitals(!p.capitals());
            case 5 -> p.punctuation(!p.punctuation());
            case 6 -> p.noFail(!p.noFail());
            case 7 -> p.slowMotion(!p.slowMotion());
            case 8 -> {
                LaunchIntent.Voice[] all = LaunchIntent.Voice.values();
                p.voice(all[Math.floorMod(p.voice().ordinal() + delta, all.length)]);
            }
            case KEYBOARD -> {
                p.keyboard(KeyboardChoice.cycle(p.keyboard(), delta));
                // Choosing a layout here answers the first-launch question too.
                p.keyboardConfirmed(true);
                hub.refreshKeyboard();
            }
            default -> {
                return;
            }
        }
        changed(hub);
    }

    private void changed(HubScene hub) {
        changeTick = hub.ticks;
        hub.voiceMode();
        hub.save();
        hub.audio.cue(HubAudio.Cue.CONFIRM);
    }

    private static String rowLabel(HubScene hub, int row) {
        return hub.msg(switch (row) {
            case 0 -> "options.row.difficulty";
            case 1 -> "options.row.lore";
            case 2 -> "options.row.tricky";
            case 3 -> "options.row.user_words";
            case 4 -> "options.row.capitals";
            case 5 -> "options.row.punctuation";
            case 6 -> "options.row.no_fail";
            case 7 -> "options.row.slow_motion";
            case 8 -> "options.row.voice";
            case KEYBOARD -> "keyboard.option";
            default -> "common.back";
        });
    }

    private String value(HubScene hub, int row) {
        Profile p = hub.profile;
        return switch (row) {
            case 0 -> typinghog.ModText.difficulty(hub.messages(), p.difficulty());
            case 1 -> onOff(hub, p.lore());
            case 2 -> onOff(hub, p.tricky());
            case 3 -> p.userWords() ? hub.msg("options.value.on_count", java.util.Map.of("count", hub.userWords()))
                    : hub.userWords() == 0 ? hub.msg("common.none")
                    : hub.msg("options.value.off_count", java.util.Map.of("count", hub.userWords()));
            case 4 -> onOff(hub, p.capitals());
            case 5 -> onOff(hub, p.punctuation());
            case 6 -> onOff(hub, p.noFail());
            case 7 -> onOff(hub, p.slowMotion());
            case 8 -> typinghog.ModText.voice(hub.messages(), p.voice());
            case KEYBOARD -> typinghog.ModText.keyboardLabel(hub.messages(), hub.keyboard());
            default -> "";
        };
    }

    private static boolean isHighlighted(HubScene hub, int row) {
        Profile p = hub.profile;
        return switch (row) {
            case 0, KEYBOARD -> true;
            case 1 -> p.lore();
            case 2 -> p.tricky();
            case 3 -> p.userWords();
            case 4 -> p.capitals();
            case 5 -> p.punctuation();
            case 6 -> p.noFail();
            case 7 -> p.slowMotion();
            case 8 -> p.voice() != LaunchIntent.Voice.OFF;
            default -> false;
        };
    }

    private static String onOff(HubScene hub, boolean on) {
        return hub.msg(on ? "common.on" : "common.off");
    }

    private static String describe(HubScene hub, int row) {
        return switch (row) {
            case 0 -> hub.msg("options.desc.difficulty");
            case 1 -> hub.msg("options.desc.lore");
            case 2 -> hub.msg("options.desc.tricky");
            case 3 -> hub.msg("options.desc.user_words", java.util.Map.of("path", HubScene.MOD_FOLDER + "words.txt"));
            case 4 -> hub.msg("options.desc.capitals");
            case 5 -> hub.msg("options.desc.punctuation");
            case 6 -> hub.msg("options.desc.no_fail");
            case 7 -> hub.msg("options.desc.slow_motion");
            case 8 -> hub.msg("options.desc.voice");
            case KEYBOARD -> hub.msg("keyboard.option_help");
            default -> hub.msg("options.desc.back");
        };
    }

    @Override public void draw(HubScene hub, SceneCanvas c) {
        long t = hub.ticks;
        int w = c.width();
        hub.backdrop(c, 0.55f);
        hub.header(c, hub.msg("options.title"), hub.msg("options.header.saved"));
        String footerHint = hub.msg("options.footer");
        int footerY = hub.footerTop(c, footerHint);
        int shake = t - shakeTick < 10 ? (int) Math.round(Math.sin((t - shakeTick) * 2.2) * 3) : 0;
        boolean bilingual = !"en".equalsIgnoreCase(hub.languageTag());
        String[] keywords = new String[ROWS];
        String[] labels = new String[ROWS];
        String[] values = new String[ROWS];
        boolean rowsOwn = true;
        for (int i = 0; i < ROWS; i++) {
            keywords[i] = words.items().get(i).label();
            labels[i] = rowLabel(hub, i);
            values[i] = value(hub, i);
            if (!hub.font.covers(labels[i]) || !hub.font.covers(values[i])) rowsOwn = false;
        }
        int x = !bilingual && rowsOwn ? (w >= 380 ? 40 : 20) : (w >= 380 ? 16 : 8);
        int pw = w - 2 * x;
        // Decide upfront whether the selected row's gloss fits beside its keyword + value; if not, include it in the description.
        boolean selectedGlossFits = !bilingual || labels[cursor].equalsIgnoreCase(keywords[cursor]);
        if (bilingual && !selectedGlossFits) {
            String selVal = values[cursor];
            String selShown = !selVal.isEmpty() && (cursor == 0 || cursor == 8 || cursor == KEYBOARD)
                    ? "< " + selVal + " >" : selVal;
            int selValW = selShown.isEmpty() ? 0 : hub.font.measure(c, selShown, 1, rowsOwn);
            int selKwW = hub.font.width(keywords[cursor], 1);
            int selGlossW = hub.font.measure(c, labels[cursor], 1, rowsOwn);
            int avail = pw - 16 - selKwW - selValW - (selShown.isEmpty() ? 10 : 20);
            selectedGlossFits = selGlossW <= avail;
        }
        String descText = describe(hub, cursor);
        if (bilingual && !selectedGlossFits) descText = labels[cursor] + ": " + descText;
        HubFont.Block descBlock = hub.font.layout(c, descText, pw, 1, hub.languageTag(), false, 10);
        int wantedDescLines = Math.min(2, descBlock.lines().size());
        int descBoxH = wantedDescLines * descBlock.lineHeight() + 6;
        int rowH = ROW_H;
        int top = TOP;
        int visible = ROWS;
        if (!rowsOwn) {
            int maxTextH = 10;
            for (int i = 0; i < ROWS; i++) {
                maxTextH = Math.max(maxTextH, hub.font.height(c, labels[i], 1, false));
                if (!values[i].isEmpty()) maxTextH = Math.max(maxTextH, hub.font.height(c, values[i], 1, false));
            }
            if (maxTextH > ROW_H) {
                top = 30;
                rowH = Math.max(15, Math.min(19, maxTextH - 1));
            }
        }
        if (!bilingual && rowsOwn) {
            visible = ROWS;
        } else {
            int maxListH = footerY - descBoxH - 10 - top;
            visible = Math.max(5, Math.min(ROWS, maxListH / rowH));
        }
        if (cursor < scroll) scroll = cursor;
        if (cursor >= scroll + visible) scroll = cursor - visible + 1;
        scroll = Math.max(0, Math.min(scroll, ROWS - visible));
        Gfx.panel(c, x - 8 + shake, top - 6, pw + 16, visible * rowH + 10);
        for (int i = scroll; i < Math.min(ROWS, scroll + visible); i++) {
            int y = top + (i - scroll) * rowH;
            boolean on = i == cursor;
            if (on) Gfx.highlight(c, x + shake, y - 2, pw, rowH - 1, t);
            String keyword = keywords[i];
            String gloss = labels[i];
            String value = values[i];
            String shown = !value.isEmpty() && (i == 0 || i == 8 || i == KEYBOARD) && on ? "< " + value + " >" : value;
            int valW = shown.isEmpty() ? 0 : hub.font.measure(c, shown, 1, rowsOwn);
            int kwY = y - 2 + (rowH - 1 - HubFont.H) / 2;
            if (!bilingual) {
                kwY = y + 1;
            }
            hub.font.shadow(c, keyword, x + 8 + shake, kwY, on ? Gfx.WHITE : Gfx.TEXT, 1);
            if (on && words.matched(i) > 0) {
                String spelled = words.spelling(i).toUpperCase(java.util.Locale.ROOT);
                int at = keyword.toUpperCase(java.util.Locale.ROOT).replace('-', ' ')
                        .indexOf(spelled.substring(0, Math.min(spelled.length(), words.matched(i))));
                if (at >= 0 && at + words.matched(i) <= keyword.length()) {
                    hub.font.draw(c, keyword.substring(at, at + words.matched(i)), x + 8 + shake + at * HubFont.ADVANCE, kwY,
                            Gfx.TYPED, 1);
                }
            }
            if (bilingual && !gloss.equalsIgnoreCase(keyword)) {
                int kwW = hub.font.width(keyword, 1);
                int availGloss = pw - 16 - kwW - valW - (shown.isEmpty() ? 10 : 20);
                int glossW = hub.font.measure(c, gloss, 1, rowsOwn);
                if (glossW <= availGloss) {
                    int glossH = hub.font.height(c, gloss, 1, rowsOwn);
                    int gy = rowsOwn ? kwY : y - 2 + (rowH - 1 - glossH) / 2;
                    hub.font.drawText(c, gloss, x + 8 + kwW + 8 + shake, gy, on ? 0xFFD8E6FF : 0xFFA8BCE0, 1, rowsOwn);
                }
            }
            boolean bump = on && t - changeTick < 8;
            int colour = isHighlighted(hub, i) ? Gfx.GOLD : (rowsOwn ? Gfx.DIM : 0xFFB0C0DC);
            if (!shown.isEmpty()) {
                int valH = hub.font.height(c, shown, 1, rowsOwn);
                int vy = rowsOwn ? kwY - (bump ? 1 : 0) : y - 2 + (rowH - 1 - valH) / 2 - (bump ? 1 : 0);
                hub.font.drawRight(c, shown, x + pw - 8 + shake, vy, colour, 1, rowsOwn);
            }
        }
        if (scroll > 0) hub.font.centred(c, "^", w / 2, top - 4, Gfx.GOLD, 1);
        if (scroll + visible < ROWS) hub.font.centred(c, "v", w / 2, top + visible * rowH - 5, Gfx.GOLD, 1);
        int dy = top + visible * rowH + (!bilingual && rowsOwn ? 4 : 6);
        var lines = new java.util.ArrayList<>(descBlock.lines());
        int padY = !bilingual && rowsOwn ? 4 : 6;
        while (lines.size() > 1 && dy + padY + lines.size() * descBlock.lineHeight() > footerY - 1) lines.removeLast();
        int boxH = Math.min(footerY - 1 - dy, lines.size() * descBlock.lineHeight() + padY);
        Gfx.panel(c, x - 8, dy, pw + 16, boxH, 0xC0101830, 0xFF3058B0);
        HubFont.Block fitted = new HubFont.Block(lines, descBlock.ownFont(), descBlock.lineHeight());
        hub.font.drawBlock(c, fitted, x, dy + (padY / 2), pw, Gfx.TEXT, 1, typinghog.ModText.isRtl(hub.languageTag()));
        hub.footer(c, words.buffer(), footerHint);
    }
}
