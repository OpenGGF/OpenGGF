package com.openggf.game.crackers;

import com.openggf.game.common.LinkedCartridge;
import com.openggf.game.rewind.RewindSnapshottable;
import com.openggf.graphics.color.DisplayColorExpansion;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.util.Objects;

import static com.openggf.game.crackers.CrackersPad.*;

/**
 * Controller-driven April prototype. The game and its diagnostic share the
 * same stage update. All stages and front-end assets come from one verified
 * cartridge, independent of the stock game's current ROM and player team.
 */
public final class CrackersGame {
    public enum Mode { LOGO, TITLE, SOUND_TEST, SELECT, FIELD, CARD, PLAY, RESULT }
    public enum Stage { TECHNO_TOWER, SPEED_SLIDER }

    public static final int BUTTON_UP = UP, BUTTON_DOWN = DOWN, BUTTON_LEFT = LEFT, BUTTON_RIGHT = RIGHT;
    public static final int B = 0x10, C = 0x20, A = 0x40, START = 0x80;

    private final LinkedCartridge image;
    private final CrackersLogo logo;
    private final CrackersMenu menu;
    private Mode mode;
    private int previous, age, display, selection, number, world, attraction, variant;
    private boolean following, paused, cardStarted;
    private int pauseWindow, logoFade;
    private boolean showPause, border, restoringArt;
    private int sound = -1;
    private CrackersField field;
    private CrackersSession session;
    private CrackersScene scene;
    private CrackersCard card;

    public static CrackersGame open(InputStream stream) throws IOException {
        return new CrackersGame(LinkedCartridge.read(stream));
    }

    CrackersGame(LinkedCartridge image) throws IOException {
        if (image.revision() != LinkedCartridge.Revision.CRACKERS) {
            throw new IOException("Expected the April Sonic Crackers prototype");
        }
        this.image = image;
        logo = new CrackersLogo(image.rom());
        menu = new CrackersMenu(image.rom());
        reset();
    }

    private CrackersGame(CrackersGame source) {
        image = source.image;
        logo = source.logo;
        menu = source.menu;
        copyFrom(source);
    }

    // The snapshot owns its copies, including the prepared display at a
    // result or halfway through a card. Copy again on restore so a later
    // branch can never mutate a retained keyframe.
    private void copyFrom(CrackersGame source) {
        mode = source.mode;
        previous = source.previous;
        age = source.age;
        display = source.display;
        selection = source.selection;
        number = source.number;
        world = source.world;
        attraction = source.attraction;
        variant = source.variant;
        following = source.following;
        paused = source.paused;
        cardStarted = source.cardStarted;
        pauseWindow = source.pauseWindow;
        logoFade = source.logoFade;
        showPause = source.showPause;
        border = source.border;
        restoringArt = source.restoringArt;
        sound = source.sound;
        field = source.field == null ? null : new CrackersField(source.field);
        session = source.session == null ? null : new CrackersSession(source.session);
        scene = source.scene == null ? null : new CrackersScene(source.scene, session);
        card = source.card == null ? null : new CrackersCard(source.card);
    }

    RewindSnapshottable<?> history() {
        return new RewindSnapshottable<CrackersGame>() {
            public String key() { return "crackers"; }
            public CrackersGame capture() { return new CrackersGame(CrackersGame.this); }
            public void restore(CrackersGame state) { copyFrom(state); }
        };
    }

    CrackersSoundBank soundBank() { return new CrackersSoundBank(image.rom()); }

    public void reset() {
        previous = display = selection = number = world = attraction = variant = 0;
        logoFade = -1;
        following = true;
        sound = 0xE1;
        clearPlay();
        enter(Mode.LOGO);
    }

    public Mode mode() { return mode; }
    public boolean awaitingStart() { return mode == Mode.CARD && cardStarted && card.waiting(); }
    public boolean emptySlot() { return mode == Mode.SELECT && !available(); }
    public boolean outsideMap() {
        return mode == Mode.RESULT && session.result == CrackersSession.Result.OUTSIDE_MAP;
    }
    public boolean paused() { return paused; }
    public boolean following() { return following; }
    public Stage stage() { return world == 0 ? Stage.SPEED_SLIDER : Stage.TECHNO_TOWER; }

    /** Labels for desktop window chrome. The game itself uses ROM text. */
    public String location() {
        return switch (mode) {
            case LOGO, TITLE -> "Sonic Crackers";
            case SOUND_TEST -> "Sound test";
            case SELECT -> available() ? "Level select" : "No attraction in this prototype";
            case FIELD -> world == 0 ? "Rainbow Field" : "Electric Field";
            case CARD -> session.stage.title + (card.waiting() ? "  /  Press Start" : "");
            case PLAY -> session.stage.title;
            case RESULT -> outsideMap() ? "Outside map  /  Start to retry" : session.result.label;
        };
    }

    private boolean available() {
        // word_8FB6 exposes ten columns. sub_8634 aliases the nonzero
        // fields. sub_9514 only installs side maps for the first two.
        return world != 9 && (attraction == 0 || world < 2);
    }

    private void enter(Mode next) {
        mode = next;
        age = 0;
    }

    private void clearPlay() {
        paused = cardStarted = showPause = border = restoringArt = false;
        pauseWindow = 0;
        session = null;
        scene = null;
        card = null;
        field = null;
    }

    private void openField() throws IOException {
        clearPlay();
        field = new CrackersField(image, world != 0, following);
        // loc_7EEC waits for a fresh display. On a direct handoff
        // from loc_EC20 the display clock also runs through the Electric
        // load (loc_866E). Only its parity is visible to loc_CEF2.
        if (mode == Mode.RESULT && world != 0) display++;
        display++;
        attraction = 0;
        sound = 0x81;
        enter(Mode.FIELD);
    }

    private void openStage(boolean showCard) throws IOException {
        clearPlay();
        var stage = world == 0 ? CrackersStage.SPEED_SLIDER : CrackersStage.TECHNO_TOWER;
        session = new CrackersSession(image, stage, following);
        scene = new CrackersScene(session, variant);
        sound = world == 0 ? 0x81 : 0x82 + (variant & 3);
        attraction = 1;
        if (showCard) {
            // The alternate Tower presentation (loc_8CE4 / loc_ED36)
            // starts its sweep on the opposite display phase. Preserve
            // that change across the Start wait, including field exits.
            if (world != 0 && variant != 0) display++;
            card = scene.card();
            enter(Mode.CARD);
        } else {
            enter(Mode.PLAY);
        }
    }

    /** Direct route used by the side-stage tools. */
    public void start(Stage stage, boolean twoPlayer) throws IOException {
        following = !twoPlayer;
        world = Objects.requireNonNull(stage) == Stage.SPEED_SLIDER ? 0 : 1;
        variant = previous = 0;
        openStage(false);
        display = 0;
    }

    public String check(Stage stage, boolean twoPlayer, BufferedReader observations) throws IOException {
        start(stage, twoPlayer);
        int steps = CrackersComparison.verify(session, observations);
        return "Matched " + steps + " updates and RGB checksums for " + session.stage.title
                + " (" + session.result.label + ")";
    }

    /** Poll one controller pair. Bits 0..7 are U, D, L, R, B, C, A and Start. */
    public void step(int primary, int partner) throws IOException {
        if (restoringArt) {
            // loc_89E0 continues the poll that closed the pause window.
            // The display has advanced but neither pad was sampled again.
            restoringArt = false;
            session.advance(display);
            completeStep();
            display++;
            return;
        }
        int pressed = primary & ~previous;
        previous = primary;
        boolean start = (pressed & START) != 0;
        if (start && (primary & ACTION) == ACTION) {
            reset();
            previous = primary;
            return;
        }
        age++;
        if (mode != Mode.TITLE && mode != Mode.SELECT && mode != Mode.SOUND_TEST) display++;
        var direction = CrackersPad.sample(pressed, 0, false, false);
        switch (mode) {
            case LOGO -> {
                if (logoFade >= 0) {
                    if (++logoFade == 8) enter(Mode.TITLE);
                } else if ((primary & START) != 0 || age >= CrackersLogo.DURATION + 3) {
                    logoFade = 0;
                }
            }
            case TITLE -> {
                selection = Math.clamp(selection + direction.vertical(), 0, 3);
                if (start) choose();
            }
            case SOUND_TEST -> {
                // loc_944C changes the low byte only. Up subtracts sixteen.
                number = (number + direction.horizontal() + 16 * direction.vertical()) & 255;
                if (start) {
                    sound = 0xE0;
                    selection = 0;
                    enter(Mode.TITLE);
                } else if (direction.action()) sound = number;
            }
            case SELECT -> {
                world = Math.clamp(world + direction.horizontal(), 0, 9);
                attraction = Math.clamp(attraction - direction.vertical(), 0, menu.lastAttraction(world));
                if (start && available()) {
                    if (attraction == 0) openField();
                    else {
                        variant = attraction & 3;
                        openStage(true);
                    }
                } else if ((pressed & B) != 0) {
                    // Escape the prototype's empty selection slots without
                    // entering UnkRet001 or trying to read absent level data.
                    enter(Mode.TITLE);
                }
            }
            case FIELD, PLAY -> play(primary, partner, start);
            case CARD -> updateCard(primary, partner, start);
            case RESULT -> {
                // A safety stop past the decoded data is never a clear.
                // Allow a retry or rewind without awarding the next field.
                if (outsideMap()) {
                    if (start) openStage(true);
                } else if (age > 0x300) {
                    // loc_EC20 includes both ends of the $300 countdown.
                    world = (world + 1) & 1;
                    openField();
                }
            }
        }
    }

    private void choose() throws IOException {
        variant = 0;
        following = selection != 1;
        if (selection < 2) {
            world = 1;
            openStage(true);
        } else if (selection == 2) {
            number = 0x80;
            enter(Mode.SOUND_TEST);
        } else {
            world = attraction = 0;
            enter(Mode.SELECT);
        }
    }

    private void updateCard(int primary, int partner, boolean start) {
        // loc_89E0 has already run the pair's first update when sub_9514
        // reaches sub_F538. The camera, objects and clock wait for Start.
        if (card.done()) {
            scene.complete(display);
            card = null;
            enter(Mode.PLAY);
        } else if (card.waiting() && !cardStarted) {
            scene.begin(primary, partner, display);
            cardStarted = true;
        } else {
            card.step(start);
        }
    }

    private void play(int one, int two, boolean start) throws IOException {
        // sub_1640 publishes sprites before sub_F374 changes their links.
        showPause = paused && pauseWindow > 0;
        if (paused) {
            if (mode == Mode.FIELD && (one & ACTION) != 0) {
                if (world != 0) variant = (variant + 1) & 3;
                if (world > 1) {
                    clearPlay();
                    enter(Mode.SELECT);
                } else openStage(true);
                return;
            }
            if (mode == Mode.FIELD) field.step(one, two, true, (display & 1) != 0);
            else scene.reposition(one, two, display);
            pauseWindow = Math.min(4, pauseWindow + 1);
            border = true;
            if (!start) return;
            paused = false;
            // Both pause loops return to the caller with the last sample.
            if (mode == Mode.FIELD) {
                field.update(false, (display & 1) != 0);
                return;
            }
            session.advance(display);
        } else {
            boolean closed = pauseWindow > 0 && --pauseWindow == 0;
            if (start) {
                if (mode == Mode.FIELD) field.poll(one, two);
                else session.poll(one, two);
                paused = true;
                return;
            }
            if (mode == Mode.FIELD) {
                field.step(one, two, false, (display & 1) != 0);
                return;
            }
            if (closed) {
                // At the end of sub_F390, sub_FA44 restores the common
                // sprite art. In the side loop this spans two displays.
                // loc_8A3A has already sampled both pads on the first.
                session.poll(one, two);
                restoringArt = true;
                return;
            }
            session.move(one, two, display);
        }
        completeStep();
    }

    private void completeStep() {
        scene.complete(display);
        if (session.finished()) {
            enter(Mode.RESULT);
            sound = outsideMap() ? 0xE0 : 0x86;
        }
    }

    public int[] pixels(DisplayColorExpansion expansion) {
        return switch (mode) {
            case LOGO -> logo.pixels(age - 3 - Math.max(0, logoFade), Math.max(0, logoFade - 1), expansion);
            case TITLE -> menu.title(selection, expansion);
            case SELECT -> menu.select(world, attraction, expansion);
            case SOUND_TEST -> menu.option(number, expansion);
            case FIELD -> field.pixels(expansion, pauseWindow);
            case CARD -> scene.cardPixels(card, expansion);
            case PLAY, RESULT -> scene.pixels(expansion, pauseWindow, showPause, border && !paused);
        };
    }

    /** Audio is advanced separately from drawing, including on skipped draws. */
    int takeSound() {
        int id = sound;
        sound = -1;
        return id;
    }
}
