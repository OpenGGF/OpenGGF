// Derived from Doom: Copyright (C) 1993-1996 Id Software, Inc.; Copyright (C) 2005-2014 Simon Howard.
// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.ui;

import java.util.function.Consumer;
import java.util.function.IntConsumer;
import willitrun.Doom;
import willitrun.api.Event;
import willitrun.api.Options;
import willitrun.core.Screen;
import willitrun.info.Sfx;
import willitrun.world.Defs;
import willitrun.world.Mobj;

/**
 * m_menu.c. A D-pad, accept (Enter) and back (Backspace or Escape) reach everything: questions offer Yes and No to
 * choose from instead of naming keys, and an empty save slot starts with the level's name. The original's letters and
 * function keys work too. Left out: detail level, mouse sensitivity, screenshots and the messages about netgames.
 */
final class Menu {
    private static final int LINE = 16;
    /** The last row of the options, there only for players with a Sonic ROM. */
    private static final int SONIC = 7;
    /** How an item answers: not at all, to accept, or to left and right as well. */
    private static final int SKIPPED = -1, EMPTY = 0, ACCEPT = 1, SLIDER = 2;
    private static final int F1 = Event.F1, F2 = F1 + 1, F3 = F1 + 2, F4 = F1 + 3, F6 = F1 + 5, F7 = F1 + 6, F8 = F1 + 7,
            F9 = F1 + 8, F10 = F1 + 9, F11 = 0x80 + 0x57;
    private static final int SLOTS = 6, SAVE_LENGTH = 23;
    /** I_WaitVBL(105): time for the last scream before the game closes. */
    private static final int QUIT_TICS = 52;

    /** {@code lump} is the item's picture; {@code text} is for items the original never had. */
    private static final class Item {
        int status;
        final String lump, text;
        final char letter;
        final IntConsumer action;

        Item(int status, String lump, String text, char letter, IntConsumer action) {
            this.status = status;
            this.lump = lump;
            this.text = text;
            this.letter = letter;
            this.action = action;
        }
    }

    private static final class Page {
        final int x, y;
        final Page back;
        final Consumer<Screen> drawing;
        final Item[] items;
        int lastOn;

        Page(int x, int y, Page back, Consumer<Screen> drawing, Item... items) {
            this.x = x;
            this.y = y;
            this.back = back;
            this.drawing = drawing;
            this.items = items;
        }
    }

    private final Doom doom;
    private final Paint paint;
    private final Strings strings;
    private final Hud hud;
    private final Page main, episodes, skills, options, volume, load, save, read;

    private Page page;
    private int itemOn, skullTics = 10, skull;
    private int episode = 1;
    /** The slot F6 and F9 use; -1 before the first quick save, -2 while the player picks one. */
    private int quickSlot = -1;

    /** The question or notice on screen, or null. */
    private String message;
    /** Told whether the player said yes; null for a notice. */
    private Consumer<Boolean> answer;
    private boolean yes;
    private int quitTics;

    private final String[] slots = new String[SLOTS];
    private boolean typing, untouched;
    private String oldName = "";

    Menu(Doom doom, Paint paint, Strings strings, Hud hud) {
        this.doom = doom;
        this.paint = paint;
        this.strings = strings;
        this.hud = hud;
        java.util.Arrays.fill(slots, "");
        boolean commercial = isCommercial();
        Item quit = new Item(ACCEPT, "M_QUITG", null, 'q', i -> askQuit());
        Item newGame = new Item(ACCEPT, "M_NGAME", null, 'n', i -> newGame());
        Item toOptions = new Item(ACCEPT, "M_OPTION", null, 'o', i -> openOptions());
        Item toLoad = new Item(ACCEPT, "M_LOADG", null, 'l', i -> openLoad());
        Item toSave = new Item(ACCEPT, "M_SAVEG", null, 's', i -> openSave());
        Item toRead = new Item(ACCEPT, "M_RDTHIS", null, 'r', i -> openRead());
        Consumer<Screen> logo = to -> picture(to, 94, 2, "M_DOOM");
        // Doom II has no Read This.
        main = commercial ? new Page(97, 72, null, logo, newGame, toOptions, toLoad, toSave, quit)
                : new Page(97, 64, null, logo, newGame, toOptions, toLoad, toSave, toRead, quit);

        Item[] parts = new Item[isRetail() ? 4 : 3];
        for (int i = 0; i < parts.length; i++)
            parts[i] = new Item(ACCEPT, "M_EPI" + (i + 1), null, "ktit".charAt(i), this::chooseEpisode);
        episodes = new Page(48, 63, main, to -> picture(to, 54, 38, "M_EPISOD"), parts);

        skills = new Page(48, 63, commercial ? main : episodes, this::drawSkills,
                new Item(ACCEPT, "M_JKILL", null, 'i', this::chooseSkill),
                new Item(ACCEPT, "M_ROUGH", null, 'h', this::chooseSkill),
                new Item(ACCEPT, "M_HURT", null, 'h', this::chooseSkill),
                new Item(ACCEPT, "M_ULTRA", null, 'u', this::chooseSkill),
                new Item(ACCEPT, "M_NMARE", null, 'n', this::chooseSkill));
        skills.lastOn = 2;

        Item gap = new Item(SKIPPED, null, null, '\0', null);
        options = new Page(60, 37, main, this::drawOptions,
                new Item(ACCEPT, "M_ENDGAM", null, 'e', i -> askEndGame()),
                new Item(ACCEPT, "M_MESSG", null, 'm', i -> toggleMessages()),
                new Item(ACCEPT, null, "Always run:", 'a', i -> doom.options.alwaysRun ^= true),
                new Item(ACCEPT, null, "Smooth motion:", 's', i -> doom.options.smooth ^= true),
                new Item(SLIDER, "M_SCRNSZ", null, 's', this::resizeView), gap,
                new Item(ACCEPT, "M_SVOL", null, 's', i -> open(volumePage())),
                new Item(SKIPPED, null, "Sonic look:", 'l', i -> doom.options.sonic ^= true));
        volume = new Page(80, 64, options, this::drawVolume,
                new Item(SLIDER, "M_SFXVOL", null, 's', i -> doom.options.sfxVolume = slide(doom.options.sfxVolume, i)), gap,
                new Item(SLIDER, "M_MUSVOL", null, 'm', i -> doom.options.musicVolume = slide(doom.options.musicVolume, i)),
                gap);
        load = new Page(80, 54, main, to -> drawSlots(to, "M_LOADG"), slotItems(this::loadSlot));
        save = new Page(80, 54, main, to -> drawSlots(to, "M_SAVEG"), slotItems(this::pickSaveSlot));
        read = new Page(280, 185, main, this::drawRead, new Item(ACCEPT, null, null, '\0', i -> open(mainPage())));
        page = main;
    }

    private static Item[] slotItems(IntConsumer action) {
        Item[] items = new Item[SLOTS];
        for (int i = 0; i < SLOTS; i++) items[i] = new Item(ACCEPT, null, null, (char) ('1' + i), action);
        return items;
    }

    // The game sets GameState.mode after building the parts, so the WAD itself says which menus to show.
    private boolean isCommercial() { return doom.wad.check("MAP01") >= 0; }
    private boolean isRetail() { return doom.wad.check("E4M1") >= 0; }
    private Page volumePage() { return volume; }
    private Page mainPage() { return main; }

    private void sound(int sfx) { doom.sound.start((Mobj) null, sfx); }
    private void setActive(boolean active) { doom.game.menuActive = active; }
    boolean active() { return doom.game.menuActive; }
    /** inhelpscreens: a full-screen page is up. */
    boolean coversScreen() { return active() && page == read && message == null; }

    /** M_StartControlPanel. */
    void open() {
        if (active()) return;
        setActive(true);
        open(main);
    }

    private void open(Page next) {
        page = next;
        itemOn = next.lastOn;
    }

    private void close() {
        page.lastOn = itemOn;
        setActive(false);
    }

    void toggle() {
        if (quitTics > 0) return;
        if (!active()) {
            open();
            sound(Sfx.sfx_swtchn);
            return;
        }
        if (typing) cancelTyping();
        message = null;
        answer = null;
        close();
        sound(Sfx.sfx_swtchx);
    }

    /** M_Ticker. */
    void ticker() {
        if (--skullTics <= 0) {
            skull ^= 1;
            skullTics = 8;
        }
        if (quitTics > 0 && --quitTics == 0) {
            message = null;
            setActive(false);
            doom.control.quit();
        }
    }

    // ---- What the items do

    private void newGame() { open(isCommercial() ? skills : episodes); }

    private void chooseEpisode(int choice) {
        if (doom.game.mode == Defs.SHAREWARE && choice > 0) {
            tell(strings.get("SWSTRING"));
            return;
        }
        episode = choice + 1;
        open(skills);
    }

    private void chooseSkill(int skill) {
        if (skill == 4) ask(strings.get("NIGHTMARE"), agreed -> { if (agreed) startGame(skill); });
        else startGame(skill);
    }

    private void startGame(int skill) {
        doom.control.newGame(skill, episode, 1);
        close();
    }

    private void openOptions() {
        options.items[SONIC].status = doom.options.sonicOffered ? ACCEPT : SKIPPED;
        open(options);
    }

    private void openLoad() {
        open(load);
        readSlots();
    }

    private void openSave() {
        if (!doom.game.userGame) {
            tell(strings.get("SAVEDEAD"));
        } else if (doom.game.state == Defs.GS_LEVEL) {
            open(save);
            readSlots();
        }
    }

    private void openRead() { open(read); }

    private void readSlots() {
        String[] found = doom.control.saveDescriptions();
        for (int i = 0; i < SLOTS; i++) {
            boolean used = found != null && i < found.length && found[i] != null;
            slots[i] = used ? found[i] : strings.get("EMPTYSTRING");
            load.items[i].status = used ? ACCEPT : EMPTY;
        }
    }

    private void loadSlot(int slot) {
        doom.control.loadGame(slot);
        close();
    }

    /** M_SaveSelect. Names the slot after the level unless the player gave it a name of their own. */
    private void pickSaveSlot(int slot) {
        typing = untouched = true;
        oldName = slots[slot];
        if (load.items[slot].status == EMPTY || strings.isLevelName(oldName)) {
            StringBuilder name = new StringBuilder();
            for (char c : Strings.saveName(strings.levelName(doom.game)).toCharArray())
                name.append(c == ' ' || Paint.hasGlyph(c) ? Paint.upper(c) : ' ');
            slots[slot] = name.isEmpty() ? "SAVED GAME" : name.toString();
        }
    }

    private void cancelTyping() {
        typing = false;
        slots[itemOn] = oldName;
    }

    private void saveSlot(int slot) {
        doom.control.saveGame(slot, slots[slot]);
        if (quickSlot == -2) quickSlot = slot;
        close();
    }

    private void toggleMessages() {
        Options o = doom.options;
        o.messages = !o.messages;
        doom.game.console().message = strings.get(o.messages ? "MSGON" : "MSGOFF");
        hud.forceNext();
    }

    private void resizeView(int up) {
        doom.options.screenBlocks = Math.clamp(doom.options.screenBlocks + (up > 0 ? 1 : -1), 3, 11);
    }

    private static int slide(int value, int up) { return Math.clamp(value + (up > 0 ? 1 : -1), 0, 15); }

    private void askEndGame() {
        if (!doom.game.userGame) {
            sound(Sfx.sfx_oof);
            return;
        }
        ask(strings.get("ENDGAME"), agreed -> { if (agreed) doom.control.endGame(); });
    }

    private void askQuit() {
        String[] texts = isCommercial() ? new String[] {
            strings.get("QUITMSG"),
            "you want to quit?\nthen, thou hast lost an eighth!",
            "don't go now, there's a \ndimensional shambler waiting\nat the dos prompt!",
            "get outta here and go back\nto your boring programs.",
            "if i were your boss, i'd \n deathmatch ya in a minute!",
            "look, bud. you leave now\nand you forfeit your body count!",
            "just leave. when you come\nback, i'll be waiting with a bat.",
            "you're lucky i don't smack\nyou for thinking about leaving."
        } : new String[] {
            strings.get("QUITMSG"),
            "please don't leave, there's more\ndemons to toast!",
            "let's beat it -- this is turning\ninto a bloodbath!",
            "i wouldn't leave if i were you.\ndos is much worse.",
            "you're trying to say you like dos\nbetter than me, right?",
            "don't leave yet -- there's a\ndemon around that corner!",
            "ya know, next time you come in here\ni'm gonna toast ya.",
            "go ahead and leave. see if i care."
        };
        ask(texts[doom.game.gametic % texts.length], agreed -> { if (agreed) quit(); });
    }

    private void quit() {
        int[] screams = isCommercial()
                ? new int[] {Sfx.sfx_vilact, Sfx.sfx_getpow, Sfx.sfx_boscub, Sfx.sfx_slop, Sfx.sfx_skeswg, Sfx.sfx_kntdth,
                    Sfx.sfx_bspact, Sfx.sfx_sgtatk}
                : new int[] {Sfx.sfx_pldeth, Sfx.sfx_dmpain, Sfx.sfx_popain, Sfx.sfx_slop, Sfx.sfx_telept, Sfx.sfx_posit1,
                    Sfx.sfx_posit3, Sfx.sfx_sgtatk};
        sound(screams[doom.game.gametic >> 2 & 7]);
        quitTics = QUIT_TICS;
    }

    private void quickSave() {
        if (!doom.game.userGame) {
            sound(Sfx.sfx_oof);
        } else if (doom.game.state == Defs.GS_LEVEL) {
            if (quickSlot >= 0) {
                ask(strings.get("QSPROMPT").replace("%s", slots[quickSlot]), agreed -> { if (agreed) saveSlot(quickSlot); });
                return;
            }
            open();
            open(save);
            readSlots();
            quickSlot = -2;
        }
    }

    private void quickLoad() {
        if (quickSlot < 0) tell(strings.get("QSAVESPOT"));
        else ask(strings.get("QLPROMPT").replace("%s", slots[quickSlot]), agreed -> { if (agreed) loadSlot(quickSlot); });
    }

    // ---- Questions

    private void tell(String text) { ask(text, null); }

    private void ask(String text, Consumer<Boolean> answer) {
        message = withoutKeys(text);
        this.answer = answer;
        yes = true;
        setActive(true);
    }

    /** The texts end with "press y or n.", and Freedoom's mention keys in the middle too. Drops those sentences. */
    static String withoutKeys(String text) {
        String key = "press (y|n|a key)\\b[^.!?\\n)]*[.!?)]*";
        return text.replaceAll("(?i)\\(?[^.!?\\n(]*" + key, "").replaceAll("[ \\n]+$", "");
    }

    private boolean messageKey(Event event) {
        int key = event.key();
        boolean question = answer != null;
        switch (key) {
            case Event.LEFT, Event.RIGHT, Event.UP, Event.DOWN -> {
                if (!question) return true;
                yes = !yes;
                sound(Sfx.sfx_pstop);
                return true;
            }
            case Event.ENTER -> { }
            case 'y' -> yes = true;
            case 'n', Event.SPACE, Event.ESCAPE, Event.BACKSPACE -> yes = false;
            default -> { if (question) return true; }
        }
        Consumer<Boolean> told = answer;
        message = null;
        answer = null;
        close();
        if (question) told.accept(yes);
        // Doom's menu goes away after any message; it stays shut unless the answer was to quit.
        if (quitTics > 0) setActive(true);
        sound(Sfx.sfx_swtchx);
        return true;
    }

    // ---- Keys

    /** M_Responder. */
    boolean responder(Event event) {
        if (event.type() != Event.KEY_DOWN) return false;
        if (quitTics > 0) return true;
        if (typing) {
            typeName(event);
            return true;
        }
        if (message != null) return messageKey(event);
        return active() ? menuKey(event) : closedKey(event.key());
    }

    /** The keys that work without the menu. */
    private boolean closedKey(int key) {
        switch (key) {
            case Event.MINUS, Event.EQUALS -> {
                if (doom.game.automapActive) return false;
                resizeView(key == Event.EQUALS ? 1 : 0);
                sound(Sfx.sfx_stnmov);
                return true;
            }
            case F11 -> {
                doom.options.gamma = (doom.options.gamma + 1) % 5;
                doom.game.console().message = strings.get("GAMMALVL" + doom.options.gamma);
                return true;
            }
            case F1, F2, F3, F4, Event.ESCAPE -> {
                open();
                sound(Sfx.sfx_swtchn);
                if (key == F1) openRead();
                else if (key == F2) openSave();
                else if (key == F3) openLoad();
                else if (key == F4) open(volume);
                return true;
            }
            case F6, F7, F8, F9, F10 -> {
                sound(Sfx.sfx_swtchn);
                if (key == F6) quickSave();
                else if (key == F7) askEndGame();
                else if (key == F8) toggleMessages();
                else if (key == F9) quickLoad();
                else askQuit();
                return true;
            }
            default -> { return false; }
        }
    }

    private boolean menuKey(Event event) {
        Item item = page.items[itemOn];
        switch (event.key()) {
            case Event.DOWN, Event.UP -> {
                int count = page.items.length, step = event.key() == Event.DOWN ? 1 : count - 1;
                do {
                    itemOn = (itemOn + step) % count;
                    sound(Sfx.sfx_pstop);
                } while (page.items[itemOn].status == SKIPPED);
            }
            case Event.LEFT, Event.RIGHT -> {
                if (item.status != SLIDER) return true;
                sound(Sfx.sfx_stnmov);
                item.action.accept(event.key() == Event.RIGHT ? 1 : 0);
            }
            case Event.ENTER -> {
                if (item.status <= EMPTY) return true;
                page.lastOn = itemOn;
                boolean slider = item.status == SLIDER;
                item.action.accept(slider ? 1 : itemOn);
                sound(slider ? Sfx.sfx_stnmov : Sfx.sfx_pistol);
            }
            case Event.ESCAPE -> {
                close();
                sound(Sfx.sfx_swtchx);
            }
            case Event.BACKSPACE -> {
                // The original stays on the first page; with only a back button it has to close.
                if (page.back == null) {
                    close();
                    sound(Sfx.sfx_swtchx);
                    return true;
                }
                page.lastOn = itemOn;
                open(page.back);
                sound(Sfx.sfx_swtchn);
            }
            default -> { return jump(Cheats.letter(event)); }
        }
        return true;
    }

    /** To the next item that starts with the letter. */
    private boolean jump(char letter) {
        if (letter == 0) return false;
        for (int i = 1; i <= page.items.length; i++) {
            int at = (itemOn + i) % page.items.length;
            if (page.items[at].letter != letter || page.items[at].status == SKIPPED) continue;
            itemOn = at;
            sound(Sfx.sfx_pstop);
            return true;
        }
        return false;
    }

    /** Naming a save. Accept keeps the name offered; back clears it, and back again leaves the slot alone. */
    private void typeName(Event event) {
        String name = slots[itemOn];
        switch (event.key()) {
            case Event.ESCAPE -> cancelTyping();
            case Event.ENTER -> {
                if (name.isBlank()) {
                    cancelTyping();
                    return;
                }
                typing = false;
                saveSlot(itemOn);
            }
            case Event.BACKSPACE -> {
                if (name.isEmpty()) cancelTyping();
                else slots[itemOn] = untouched ? "" : name.substring(0, name.length() - 1);
            }
            default -> {
                char c = Paint.upper((char) event.character());
                if (c != ' ' && !Paint.hasGlyph(c) || name.length() >= SAVE_LENGTH || paint.width(name) >= 22 * 8) return;
                slots[itemOn] = name + c;
            }
        }
        untouched = false;
    }

    // ---- Drawing. Positions are the original's, on a 320x200 screen in the middle of the real one.

    private void picture(Screen to, int x, int y, String name) { paint.picture(to, to.left() + x, to.top() + y, name); }
    private void text(Screen to, int x, int y, String text) { paint.text(to, to.left() + x, to.top() + y, text); }

    /** M_Drawer. */
    void draw(Screen to) {
        if (message != null || quitTics > 0) {
            if (message != null) drawMessage(to);
            return;
        }
        if (!active()) return;
        page.drawing.accept(to);
        for (int i = 0; i < page.items.length; i++) {
            Item item = page.items[i];
            if (item.lump != null) picture(to, page.x, page.y + LINE * i, item.lump);
            if (item.text != null && item.status != SKIPPED) text(to, page.x, page.y + LINE * i + 4, item.text);
        }
        picture(to, page.x - 32, page.y - 5 + LINE * itemOn, skullName());
    }

    private String skullName() { return skull == 0 ? "M_SKULL1" : "M_SKULL2"; }

    private void drawMessage(Screen to) {
        String[] lines = message.split("\n", -1);
        int step = paint.fontHeight();
        // The original's height, with the two lines that named the keys, so its texts stay where they were.
        int y = to.height / 2 - step * (lines.length + 2) / 2;
        for (String line : lines) {
            paint.text(to, to.width / 2 - paint.width(line) / 2, y, line);
            y += step;
        }
        y += step + 4;
        if (answer == null) {
            choice(to, to.width / 2 - paint.width("OK") / 2, y, "OK", true);
        } else {
            choice(to, to.width / 2 - 40, y, "YES", yes);
            choice(to, to.width / 2 + 32, y, "NO", !yes);
        }
    }

    private void choice(Screen to, int x, int y, String text, boolean chosen) {
        paint.text(to, x, y, text);
        if (chosen) paint.picture(to, x - 26, y - 6, skullName());
    }

    private void drawSkills(Screen to) {
        picture(to, 96, 14, "M_NEWG");
        picture(to, 54, 38, "M_SKILL");
    }

    private void drawOptions(Screen to) {
        Options o = doom.options;
        picture(to, 108, 15, "M_OPTTTL");
        onOff(to, 1, o.messages);
        onOff(to, 2, o.alwaysRun);
        onOff(to, 3, o.smooth);
        if (o.sonicOffered) onOff(to, SONIC, o.sonic);
        thermo(to, 60, 37 + LINE * 5, 9, Math.clamp(o.screenBlocks - 3, 0, 8));
    }

    /** Eight pixels right of the original's place, which leaves room for the longest label. */
    private void onOff(Screen to, int item, boolean on) {
        picture(to, 60 + 128, 37 + LINE * item, on ? "M_MSGON" : "M_MSGOFF");
    }

    private void drawVolume(Screen to) {
        picture(to, 60, 38, "M_SVOL");
        thermo(to, 80, 64 + LINE, 16, doom.options.sfxVolume);
        thermo(to, 80, 64 + LINE * 3, 16, doom.options.musicVolume);
    }

    /** M_DrawThermo. */
    private void thermo(Screen to, int x, int y, int width, int value) {
        picture(to, x, y, "M_THERML");
        for (int i = 1; i <= width; i++) picture(to, x + 8 * i, y, "M_THERMM");
        picture(to, x + 8 * (width + 1), y, "M_THERMR");
        picture(to, x + 8 * (value + 1), y, "M_THERMO");
    }

    private void drawSlots(Screen to, String title) {
        picture(to, 72, 28, title);
        for (int i = 0; i < SLOTS; i++) {
            int y = 54 + LINE * i;
            picture(to, 72, y + 7, "M_LSLEFT");
            for (int j = 0; j < 24; j++) picture(to, 80 + 8 * j, y + 7, "M_LSCNTR");
            picture(to, 80 + 8 * 24, y + 7, "M_LSRGHT");
            text(to, 80, y, slots[i]);
        }
        if (typing) text(to, 80 + paint.width(slots[itemOn]), 54 + LINE * itemOn, "_");
    }

    /** HELP and HELP1 list the original's keys, which are not this mod's, so the page without them is shown. */
    private void drawRead(Screen to) { paint.page(to, doom.wad.check("HELP2") >= 0 ? "HELP2" : "CREDIT"); }
}
