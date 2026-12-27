package survivors;

import com.openggf.audio.AudioManager;
import com.openggf.control.InputHandler;
import com.openggf.game.TitleScreenProvider;
import com.openggf.mods.ModMessages;
import com.openggf.mods.ui.NameFont;
import com.openggf.mods.ui.PixelCanvas;
import java.util.Map;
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
    private final ModMessages messages;
    private int selected;
    private int activeFrames;
    private int kick;
    private InputHandler input;

    SurvivorsTitle(TitleScreenProvider base, Supplier<Profile> profile, ModMessages messages) {
        this.base = base;
        this.profile = profile;
        this.messages = messages;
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
        String label = messages != null
                ? messages.text("title.start_zone", Map.of("zone", Stages.name(stage)))
                : "START: " + Stages.name(stage);
        // The label's capitals start at y in every language; accents, tails and shaped letters reach beyond them.
        int y = 180;
        int labelW = measure(canvas, label);
        boolean shaped = Text.needsShaping(label);
        int boxTop = y - (shaped ? 8 : 4), boxH = ownFont(label) ? 15 : shaped ? 21 : 16;
        rect(canvas, (width - labelW) / 2 - 18, boxTop, labelW + 36, boxH, 0x0A1440, alpha * 0.85f);
        drawText(canvas, label, (width - labelW) / 2, y, 0xFFD030, alpha);
        if (unlocked() > 0) {
            int bob = kick / 2;
            int arrowY = y;
            text(canvas, "<", (width - labelW) / 2 - 12 - bob, arrowY, 1, 0xFFFFFF, alpha);
            text(canvas, ">", (width + labelW) / 2 + 7 + bob, arrowY, 1, 0xFFFFFF, alpha);
        }
        if (p != null) {
            String info;
            if (messages != null) {
                info = stage > 0
                        ? messages.text("title.bank_emeralds_levels",
                                Map.of("bank", p.bank, "emeralds", p.emeraldCount(), "levels", RunState.catchUpLevels(stage)))
                        : messages.text("title.bank_emeralds",
                                Map.of("bank", p.bank, "emeralds", p.emeraldCount()));
            } else {
                info = "RING BANK " + p.bank + "   EMERALDS " + p.emeraldCount() + "/7"
                        + (stage > 0 ? "   +" + RunState.catchUpLevels(stage) + " LEVEL UPS" : "");
            }
            int infoW = measure(canvas, info);
            if (infoW > width - 8) {
                info = info.replace("   ", " ").replace("  ", " ");
                infoW = measure(canvas, info);
            }
            int infoY = boxTop + boxH + (ownFont(info) ? 2 : shaped ? 8 : 4);
            drawText(canvas, info, Math.max(4, (width - infoW) / 2), infoY, 0xA0C8FF, alpha);
        }
    }

    private boolean ownFont(String s) {
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == ' ') continue;
            if (Draw.CHARS.indexOf(c) < 0) return false;
        }
        return true;
    }

    private int measure(PixelCanvas canvas, String s) {
        return ownFont(s) ? Draw.width(s, 1) : Text.needsShaping(s) ? canvas.textWidth(s) : NameFont.width(Text.visible(s));
    }

    /** One line of text whose capitals start at {@code y}. */
    private void drawText(PixelCanvas canvas, String s, int x, int y, int rgb, float alpha) {
        if (ownFont(s)) font.draw(canvas, s, x, y, 1, argb(rgb, alpha));
        else if (Text.needsShaping(s)) canvas.text(s, x, y - Text.SHAPED_TOP, argb(rgb, alpha));
        else Text.name(canvas, Text.visible(s), x, y, 1, argb(rgb, alpha));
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
