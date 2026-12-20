package slaytherobotnik.scene;

import com.openggf.mods.ModMessages;
import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneContext;
import java.util.Map;
import slaytherobotnik.art.Art;
import slaytherobotnik.core.Card;
import slaytherobotnik.core.Catalog;
import slaytherobotnik.core.Msg;
import slaytherobotnik.run.Run;
import slaytherobotnik.run.SaveCodec;
import slaytherobotnik.ui.Colors;
import slaytherobotnik.ui.Lettering;
import slaytherobotnik.ui.Controls;
import slaytherobotnik.ui.SmallFont;

/**
 * Shared state and services for all screens: the scene context, input, font, art, content
 * catalog, the current run, music, saving, and fade transitions between screens.
 *
 * <p>The fields are public and some are mutable on purpose: every screen reads the same tick's
 * input and state from here, and wrapping each in a getter would add ceremony without
 * protecting anything in a single-threaded scene.
 */
public final class Shell {
    private static final int FADE_TICKS = 14;
    static final String SAVE_FILE = "run.properties";

    public final SceneContext ctx;
    public final Controls in = new Controls();
    public final SmallFont font;
    public final Art art;
    public final Catalog catalog;
    public final Profile profile;
    public Run run;
    public long ticks;

    private Screen screen;
    private Screen pending;
    private int fadeOut;
    private int fadeIn;
    private int currentMusic = -1;
    private int shake;
    private final CardTips cardTips = new CardTips();
    private String pendingRunSave;
    private boolean runWritable = true;
    private boolean replacementAuthorized;
    private boolean pendingDelete;
    private String persistenceNotice;

    Shell(SceneContext ctx, SmallFont font, Art art, Catalog catalog) {
        this.ctx = ctx;
        this.font = font;
        this.art = art;
        this.catalog = catalog;
        this.profile = Profile.load(ctx.storage());
        readRun();
        if (!profile.writable()) persistenceNotice = "save.profile_preserved";
    }

    /** The mod's live message catalog (follows OpenGGF language changes immediately). */
    public ModMessages messages() {
        return ctx == null ? null : ctx.messages();
    }

    /** Resolves an argument-free message ID in the active language. */
    public String tr(String id) {
        ModMessages m = messages();
        return m == null ? id : m.text(id);
    }

    /** Resolves a message ID with named arguments in the active language. */
    public String tr(String id, Map<String, ?> args) {
        ModMessages m = messages();
        return m == null ? id : m.text(id, args);
    }

    /** Resolves a structured {@link Msg} in the active language. */
    public String tr(Msg msg) {
        return msg == null ? "" : msg.resolve(messages());
    }

    public int width() {
        return ctx.width();
    }

    public int height() {
        return ctx.height();
    }

    public Screen screen() {
        return screen;
    }

    /** Fades to black, switches to {@code next}, and fades back in. */
    public void go(Screen next) {
        if (pending != null) {
            return;
        }
        pending = next;
        fadeOut = FADE_TICKS;
    }

    /** Switches immediately (no fade). */
    public void goNow(Screen next) {
        screen = next;
        pending = null;
        fadeOut = 0;
        in.consume();
        next.enter(this);
    }

    /** True while a transition is running (screens ignore input). */
    public boolean transitioning() {
        return pending != null || fadeOut > 0;
    }

    /** Plays a music track unless it is already playing. */
    public void music(int id) {
        if (profile.get(SettingsScreen.NO_MUSIC) == 1) {
            currentMusic = id;
            return;
        }
        if (id != currentMusic) {
            currentMusic = id;
            ctx.audio().playMusic(id);
        }
    }

    public void stopMusic() {
        currentMusic = -1;
        ctx.audio().fadeOutMusic();
    }

    /** Plays the current track again after the music setting is switched back on. */
    public void resumeMusic() {
        if (currentMusic >= 0 && profile.get(SettingsScreen.NO_MUSIC) == 0) {
            ctx.audio().playMusic(currentMusic);
        }
    }

    public void sfx(int id) {
        if (profile.get(SettingsScreen.NO_SFX) == 1) {
            return;
        }
        ctx.audio().playSfx(id);
    }

    /** Shakes the screen for a few ticks (big hits). */
    public void shake(int ticks) {
        if (profile.get(SettingsScreen.NO_SHAKE) == 1) {
            return;
        }
        shake = Math.max(shake, ticks);
    }

    // ----- saving -----

    public boolean saveRun() {
        if (run != null && !run.over()) {
            pendingRunSave = SaveCodec.encode(run);
        }
        return pendingRunSave == null || publishRun();
    }

    public boolean deleteRun() {
        pendingRunSave = null;
        pendingDelete = true;
        return publishDelete();
    }

    public boolean hasSavedRun() {
        return readRun() != null;
    }

    public Run loadRun() {
        return readRun();
    }

    /** Starts autosaving the run at every save point. */
    public void attach(Run newRun) {
        run = newRun;
        run.setSaver(r -> saveRun());
    }

    /** The existing New Run -> Embark interaction explicitly replaces a rejected run slot. */
    public void beginRun(Run newRun) {
        replacementAuthorized = true;
        runWritable = true;
        pendingDelete = false;
        pendingRunSave = null;
        attach(newRun);
        saveRun();
    }

    private Run readRun() {
        try {
            var text = ctx.storage().read(SAVE_FILE);
            if (text.isEmpty()) {
                runWritable = replacementAuthorized || !ctx.storage().list().contains(SAVE_FILE);
                if (!runWritable) persistenceNotice = "save.run_preserved";
                return null;
            }
            Run candidate = SaveCodec.decode(catalog, text.get());
            runWritable = replacementAuthorized || candidate != null;
            if (!runWritable) persistenceNotice = "save.run_preserved";
            return candidate;
        } catch (RuntimeException unavailable) {
            runWritable = replacementAuthorized;
            persistenceNotice = "save.run_unavailable";
            return null;
        }
    }

    private boolean publishRun() {
        if (!runWritable) return false;
        try {
            if (ctx.storage().write(SAVE_FILE, pendingRunSave)) {
                pendingRunSave = null;
                replacementAuthorized = false;
                clearPersistenceNotice();
                return true;
            }
        } catch (RuntimeException unavailable) { /* Keep the checkpoint for a bounded retry. */ }
        persistenceNotice = "save.run_retrying";
        return false;
    }

    public boolean saveProfile() {
        if (profile.save(ctx.storage())) {
            clearPersistenceNotice();
            return true;
        }
        persistenceNotice = profile.writable() ? "save.records_retrying" : "save.profile_preserved";
        return false;
    }

    private boolean publishDelete() {
        // Publish counted records before deleting their resume generation.
        if (!runWritable || profile.dirty()) return false;
        try {
            if (!ctx.storage().list().contains(SAVE_FILE) || ctx.storage().delete(SAVE_FILE)) {
                pendingDelete = false;
                clearPersistenceNotice();
                return true;
            }
        } catch (RuntimeException unavailable) { /* Retry without recounting the result. */ }
        persistenceNotice = "save.delete_retrying";
        return false;
    }

    public void flushPersistence() {
        if (profile.dirty()) saveProfile();
        if (pendingRunSave != null && !pendingDelete) publishRun();
        if (pendingDelete) publishDelete();
    }

    public String persistenceNotice() { return persistenceNotice; }

    private void clearPersistenceNotice() {
        if (profile.writable() && runWritable && !profile.dirty() && pendingRunSave == null && !pendingDelete)
            persistenceNotice = null;
    }

    // ----- loop -----

    /**
     * Sonic 3 &amp; Knuckles' own lettering (title-card letters, HUD, level-select font), decoded
     * once the ROM is open; until then null, and every caller falls back to the small font.
     */
    public Lettering text() {
        if (font.lettering() == null && art.hasRom()) {
            font.useLettering(new Lettering(art.rom()));
        }
        return font.lettering();
    }

    void update() {
        ticks++;
        text();
        if (ticks % 120 == 0) flushPersistence();
        in.read(ctx);
        if (shake > 0) {
            shake--;
        }
        if (fadeOut > 0) {
            fadeOut--;
            if (fadeOut == 0 && pending != null) {
                Screen next = pending;
                pending = null;
                screen = next;
                in.consume();
                next.enter(this);
                fadeIn = FADE_TICKS;
            }
            in.consume();
            return;
        }
        if (fadeIn > 0) {
            fadeIn--;
        }
        if (screen != null) {
            screen.update(this);
        }
    }

    /** What this frame has drawn that a tip should not cover: {x, y, w, h, weight} per rectangle. */
    private final java.util.List<int[]> keepClear = new java.util.ArrayList<>();

    /**
     * Notes a rectangle drawn this frame that tips should avoid covering; {@code weight} says how
     * much covering it costs per pixel (card titles and headings 10, card bodies 1).
     */
    public void keepClear(int x, int y, int w, int h, int weight) {
        keepClear.add(new int[] {x, y, w, h, weight});
    }

    java.util.List<int[]> keepClearRects() {
        return keepClear;
    }

    void draw(SceneCanvas canvas) {
        if (font != null && messages() != null) {
            font.setLanguage(messages().languageTag());
        }
        keepClear.clear();
        if (screen != null) {
            screen.draw(this, canvas);
        }
        cardTips.draw(this, canvas);
        if (persistenceNotice != null) {
            String notice = tr(persistenceNotice);
            font.drawCentered(canvas, notice, width() / 2, height() - font.height(canvas, notice) - 2, Colors.TEXT_BAD);
        }
        float dark = 0f;
        if (fadeOut > 0) {
            dark = 1f - fadeOut / (float) FADE_TICKS;
        } else if (fadeIn > 0) {
            dark = fadeIn / (float) FADE_TICKS;
        }
        if (dark > 0f) {
            canvas.fill(0, 0, width(), height(), Colors.alpha(Colors.BLACK, dark));
        }
    }

    /**
     * Explains the gold terms of {@code card} beside it this frame (see {@link CardTips}); views
     * call it for the card they show at full size, giving its position and width.
     */
    public void cardTips(Card card, int x, int y, int w) {
        cardTips.show(this, card, x, y, w);
    }

    /** Horizontal shake offset for this frame. */
    public int shakeOffset() {
        return shake == 0 ? 0 : (int) ((ticks % 4 < 2 ? 1 : -1) * Math.min(3, 1 + shake / 4));
    }
}
