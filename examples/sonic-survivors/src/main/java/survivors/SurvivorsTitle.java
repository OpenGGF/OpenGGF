package survivors;

import com.openggf.audio.AudioManager;
import com.openggf.control.InputHandler;
import com.openggf.game.TitleScreenProvider;
import com.openggf.mods.ui.PixelCanvas;
import java.util.function.Supplier;

/**
 * Wraps the stock Sonic 2 title. Once it is interactive, a "SURVIVORS" wordmark sits under the
 * emblem and a start-zone picker appears at the bottom: left/right chooses any zone a previous
 * run has reached (later starts grant catch-up level-ups), and the title's Start launches that
 * zone's first act, which opens in camp. Everything else is the ROM-driven title.
 */
final class SurvivorsTitle implements TitleScreenProvider {
    static final int REVEAL_DELAY = 100;
    private final com.openggf.mods.ui.BitmapFont font = Draw.createFont();
    private final TitleScreenProvider base;
    private final Supplier<Profile> profile;
    private int selected;
    private int activeFrames;
    private int kick;
    private InputHandler input;

    SurvivorsTitle(TitleScreenProvider base, Supplier<Profile> profile) {
        this.base = base;
        this.profile = profile;
    }

    TitleScreenProvider base() { return base; }
    InputHandler input() { return input; }

    @Override public void initialize() { base.initialize(); }
    @Override public void setClearColor() { base.setClearColor(); }
    @Override public void reset() { base.reset(); activeFrames = 0; }
    @Override public State getState() { return base.getState(); }
    @Override public boolean isExiting() { return base.isExiting(); }
    @Override public boolean isActive() { return base.isActive(); }
    @Override public boolean supportsLevelSelectOverlay() { return false; }
    @Override public TitleScreenAction consumeExitAction() { return base.consumeExitAction(); }
    @Override public void setExitToLevelHandler(Runnable handler) { base.setExitToLevelHandler(handler); }
    @Override public int startZoneIndex() { return Stages.zone(Math.min(selected, unlocked())); }

    private int unlocked() {
        Profile p = profile.get();
        return p == null ? 0 : p.unlocked;
    }

    @Override public void update(InputHandler input) {
        update(input, null);
    }

    @Override public void update(InputHandler input, AudioManager audio) {
        this.input = input;
        boolean interactive = base.getState() == State.ACTIVE;
        if (interactive && input != null && activeFrames > 20) {
            var logical = input.logical();
            int step = (logical.menuRight() ? 1 : 0) - (logical.menuLeft() ? 1 : 0);
            int count = unlocked() + 1;
            if (step != 0 && count > 1) {
                selected = Math.floorMod(selected + step, count);
                kick = 8;
                if (audio != null) audio.playSfx(0xCD);
            }
        }
        if (kick > 0) kick--;
        base.update(input);
        activeFrames = base.getState() == State.ACTIVE ? activeFrames + 1 : 0;
    }

    @Override public void draw() {
        base.draw();
    }

    @Override public void drawOverlay(PixelCanvas canvas) {
        base.drawOverlay(canvas);
        // Wait for the emblem to rise into place, then fade in.
        if (activeFrames < REVEAL_DELAY) return;
        int width = canvas.width() > 0 ? canvas.width() : 320;
        float alpha = Math.min(1f, (activeFrames - REVEAL_DELAY) / 20f);
        drawWordmark(canvas, width, alpha);
        drawPicker(canvas, width, alpha);
    }

    private void drawWordmark(PixelCanvas canvas, int width, float alpha) {
        String word = "SURVIVORS";
        int scale = 3;
        int x = (width - Draw.width(word, scale)) / 2;
        int y = 150;
        rect(canvas, x - 8, y - 5, Draw.width(word, scale) + 16, 7 * scale + 10, 0x101848, alpha * 0.85f);
        text(canvas, word, x + 2, y + 2, scale, 0x000000, alpha * 0.6f);
        // A fire gradient: each glyph row a little redder.
        for (int row = 0; row < 7; row++) {
            int colour = row < 2 ? 0xFFF080 : row < 4 ? 0xFFC020 : row < 6 ? 0xFF7010 : 0xD02010;
            textRow(canvas, word, x, y, scale, row, colour, alpha);
        }
    }

    private void drawPicker(PixelCanvas canvas, int width, float alpha) {
        Profile p = profile.get();
        int stage = Math.min(selected, unlocked());
        String label = "START: " + Stages.name(stage);
        int y = 182;
        int labelW = Draw.width(label, 1);
        rect(canvas, (width - labelW) / 2 - 18, y - 4, labelW + 36, 15, 0x0A1440, alpha * 0.85f);
        text(canvas, label, (width - labelW) / 2, y, 1, 0xFFD030, alpha);
        if (unlocked() > 0) {
            int bob = kick / 2;
            text(canvas, "<", (width - labelW) / 2 - 12 - bob, y, 1, 0xFFFFFF, alpha);
            text(canvas, ">", (width + labelW) / 2 + 7 + bob, y, 1, 0xFFFFFF, alpha);
        }
        if (p != null) {
            String info = "RING BANK " + p.bank + "   EMERALDS " + p.emeraldCount() + "/7"
                    + (stage > 0 ? "   +" + 2 * stage + " LEVEL UPS" : "");
            text(canvas, info, (width - Draw.width(info, 1)) / 2, y + 14, 1, 0xA0C8FF, alpha);
        }
    }

    private void text(PixelCanvas canvas, String text, int x, int y, int scale, int rgb, float alpha) {
        font.draw(canvas, text.toUpperCase(java.util.Locale.ROOT), x, y, scale, argb(rgb, alpha));
    }

    private void textRow(PixelCanvas canvas, String text, int x, int y, int scale, int row, int rgb, float alpha) {
        int rowTop = y + row * scale;
        int color = argb(rgb, alpha);
        font.glyphs(text.toUpperCase(java.util.Locale.ROOT), x, y, scale, (px, py, w, h) -> {
            // Cached stems may span several differently coloured wordmark rows.
            int top = Math.max(py, rowTop), bottom = Math.min(py + h, rowTop + scale);
            if (bottom > top) canvas.fill(px, top, w, bottom - top, color);
        });
    }

    private static void rect(PixelCanvas canvas, int x, int y, int w, int h, int rgb, float alpha) {
        canvas.fill(x, y, w, h, argb(rgb, alpha));
    }

    private static int argb(int rgb, float alpha) {
        int a = Math.clamp(Math.round(alpha * 255f), 0, 255);
        return (a << 24) | (rgb & 0xFFFFFF);
    }
}
