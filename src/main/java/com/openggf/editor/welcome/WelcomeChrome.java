package com.openggf.editor.welcome;

import com.openggf.control.InputHandler;
import com.openggf.game.GameId;
import com.openggf.game.MenuChrome;
import com.openggf.graphics.PixelFont;
import com.openggf.graphics.TexturedQuadRenderer;
import com.openggf.graphics.text.HostText;
import com.openggf.graphics.text.HostTextContext;
import com.openggf.graphics.text.TextFace;
import com.openggf.i18n.UiMessages;
import com.openggf.platform.image.PixelImage;
import com.openggf.platform.image.PngCodec;
import com.openggf.platform.memory.MemoryUtil;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static com.openggf.platform.gl.GL.*;

/**
 * Shared warm responsive studio chrome for all welcome-lane full-screen pages (Project Hub,
 * New Project, Saved Versions, Level Check). Works smoothly across 1280x720 (640x360),
 * 640x448, and 320x224, honors RTL languages, and reuses the shared {@link MenuChrome} palette,
 * fonts, key caps, and icons.
 */
public final class WelcomeChrome {
    static final int HEADER_H = 26;
    static final int FOOTER_H = 19;
    static final float[] STUDIO_BG = {0.032f, 0.058f, 0.145f};
    static final float[] STUDIO_CHECK = {0.044f, 0.078f, 0.185f};
    static final float[] CARD_BG = {0.055f, 0.110f, 0.245f};
    static final float[] CARD_RAISED = {0.078f, 0.155f, 0.330f};
    static final float[] HERO_BG = {0.068f, 0.145f, 0.315f};
    static final float[] GOLD_BTN = {0.96f, 0.74f, 0.20f};
    static final float[] GOLD_BTN_FOCUS = {1.00f, 0.83f, 0.34f};
    static final float[] RECOVERY_BG = {0.14f, 0.095f, 0.035f};

    private static volatile Boolean reducedMotionOverride;

    private WelcomeChrome() { }

    /**
     * Returns true when UI motion should stay still (e.g. template card focus animation).
     * Honors {@code -Dopenggf.reduced.motion=true} and test overrides; the engine does not
     * currently define a dedicated {@code SonicConfiguration} reduced-motion key.
     */
    public static boolean isReducedMotion() {
        Boolean override = reducedMotionOverride;
        if (override != null) return override;
        return Boolean.getBoolean("openggf.reduced.motion");
    }

    static void setReducedMotionOverride(Boolean value) {
        reducedMotionOverride = value;
    }

    public static boolean isRtl() {
        var lang = HostTextContext.current();
        if (lang.direction() == com.openggf.graphics.text.TextDirection.RTL) return true;
        if (lang.direction() == com.openggf.graphics.text.TextDirection.LTR) return false;
        String code = lang.locale().getLanguage();
        return "ar".equals(code) || "he".equals(code) || "iw".equals(code)
                || "fa".equals(code) || "ur".equals(code) || "yi".equals(code);
    }

    /** Full-canvas warm studio background with subtle architectural checks at any viewport height. */
    static void pageBackground(PixelFont font, int width, int height) {
        MenuChrome.fill(font, 0, 0, width, height, STUDIO_BG, 1f);
        int cell = width >= 540 ? 16 : 12;
        for (int y = HEADER_H; y < height - FOOTER_H; y += cell) {
            int row = (y - HEADER_H) / cell;
            int h = Math.min(cell, height - FOOTER_H - y);
            for (int x = (row & 1) * cell; x < width; x += cell * 2) {
                MenuChrome.fill(font, x, y, Math.min(cell, width - x), h, STUDIO_CHECK, 0.75f);
            }
        }
    }

    /** Responsive header bar with gold underline, bold title, and optional scope pill; mirrors in RTL. */
    static void header(PixelFont font, int width, String title, String scopeBadge) {
        MenuChrome.fill(font, 0, 0, width, HEADER_H, MenuChrome.HEAD, 1f);
        MenuChrome.fill(font, 0, HEADER_H - 1, width, 1, MenuChrome.GOLD, 1f);
        boolean rtl = isRtl();
        int badgeW = scopeBadge == null || scopeBadge.isEmpty() ? 0 : MenuChrome.tagWidth(scopeBadge) + 8;
        int titleRoom = Math.max(40, width - 22 - badgeW);
        String upper = title.toUpperCase(Locale.ROOT);
        String fitted = MenuChrome.fitLabel(upper, titleRoom);
        int textY = 8 + HostText.shared().lineMetrics(com.openggf.graphics.text.TextFace.LABEL, HostTextContext.current()).above();
        if (rtl) {
            int tw = MenuChrome.labelWidth(fitted);
            MenuChrome.label(font, fitted, width - 10 - tw, textY, MenuChrome.GOLD);
            if (badgeW > 0) MenuChrome.tag(font, 10, 7, scopeBadge, MenuChrome.CYAN);
        } else {
            MenuChrome.label(font, fitted, 10, textY, MenuChrome.GOLD);
            if (badgeW > 0) MenuChrome.tag(font, width - 10 - MenuChrome.tagWidth(scopeBadge), 7, scopeBadge, MenuChrome.CYAN);
        }
    }

    /** A place on the page the mouse can press. */
    record Spot(int x, int y, int w, int h) {
        static final Spot NONE = new Spot(0, 0, 0, 0);
        boolean pressed(com.openggf.control.MenuInput.Pointer pointer) {
            return pointer.leftPressed() && pointer.over(x, y, w, h);
        }
    }

    /**
     * Responsive footer bar anchored at {@code height - FOOTER_H} with fitted key-cap hints. Returns the last
     * cap, which is always the way out, so a page can also be left with the mouse.
     */
    static Spot footer(PixelFont font, int width, int height, List<MenuChrome.Hint> hints, boolean controller, int frame) {
        int fy = height - FOOTER_H;
        MenuChrome.fill(font, 0, fy, width, FOOTER_H, MenuChrome.INK, 0.96f);
        MenuChrome.fill(font, 0, fy, width, 1, MenuChrome.EDGE, 0.65f);
        if (hints == null || hints.isEmpty()) return Spot.NONE;

        // Measure total width and drop optional middle hints or tighten spacing so bottom line never clips.
        int maxW = width - 16;
        List<MenuChrome.Hint> shown = new java.util.ArrayList<>(hints);
        int gap = 10;
        while (shown.size() > 2 && measureHints(shown, gap) > maxW) {
            shown.remove(shown.size() - 2);
        }
        if (measureHints(shown, gap) > maxW) gap = 5;
        int totalW = Math.min(maxW, measureHints(shown, gap));
        int x = isRtl() ? 8 : Math.max(8, width - 8 - totalW);
        int above = MenuChrome.compactMetrics().above();
        int capY = fy + (FOOTER_H - 12) / 2;
        int textY = fy + (FOOTER_H - MenuChrome.compactLineHeight()) / 2 + above;
        int rightLimit = width - 8;
        int last = x;
        for (MenuChrome.Hint h : shown) {
            last = x;
            int kw = MenuChrome.keyCapWidth(h.key());
            if (x + kw > rightLimit) break;
            MenuChrome.keyCap(font, x, capY, h.key(), controller);
            x += kw + 3;
            if (!h.label().isEmpty()) {
                String lbl = h.label().toUpperCase(Locale.ROOT);
                int avail = Math.max(0, rightLimit - x);
                if (avail > 8) {
                    String fitted = MenuChrome.fitCompact(lbl, avail);
                    MenuChrome.compact(font, fitted, x, textY, MenuChrome.TEXT);
                    x += MenuChrome.compactWidth(fitted) + gap;
                }
            } else {
                x += Math.max(4, gap - 4);
            }
        }
        return new Spot(last - 4, fy, x - last, FOOTER_H);
    }

    private static int measureHints(List<MenuChrome.Hint> hints, int gap) {
        int total = 0;
        for (MenuChrome.Hint h : hints) {
            total += MenuChrome.keyCapWidth(h.key()) + 3;
            if (!h.label().isEmpty()) {
                total += MenuChrome.compactWidth(h.label().toUpperCase(Locale.ROOT)) + gap;
            } else {
                total += Math.max(4, gap - 4);
            }
        }
        return Math.max(0, total - gap);
    }

    /** Warm primary (gold) or secondary (navy) button with crisp breathing focus highlight. */
    static void warmButton(PixelFont font, int x, int y, int w, int h, String label, boolean focused, boolean primary, int frame) {
        if (primary) {
            float[] fill = focused ? GOLD_BTN_FOCUS : GOLD_BTN;
            MenuChrome.fill(font, x, y, w, h, fill, 1f);
            if (focused) {
                MenuChrome.outline(font, x - 1, y - 1, w + 2, h + 2, MenuChrome.WHITE, 0.95f, 1);
            } else {
                MenuChrome.outline(font, x, y, w, h, MenuChrome.GOLD, 1f, 1);
            }
            String fitted = MenuChrome.fitCompact(label, Math.max(8, w - 10));
            int tx = x + (w - MenuChrome.compactWidth(fitted)) / 2;
            int ty = y + (h - MenuChrome.compactLineHeight()) / 2 + MenuChrome.compactMetrics().above();
            MenuChrome.compact(font, fitted, tx, ty, MenuChrome.GOLD_INK);
        } else {
            MenuChrome.button(font, x, y, w, h, label, focused, false, frame);
        }
    }

    /** Draws a warm framed studio card surface with subtle bottom shadow and gold focus outline. */
    static void cardBox(PixelFont font, int x, int y, int w, int h, boolean focused, boolean hero) {
        MenuChrome.fill(font, x + 2, y + 2, w, h, MenuChrome.INK, 0.45f);
        MenuChrome.fill(font, x, y, w, h, focused ? CARD_RAISED : (hero ? HERO_BG : CARD_BG), 0.98f);
        if (focused) {
            MenuChrome.outline(font, x, y, w, h, MenuChrome.GOLD, 1f, 2);
        } else {
            MenuChrome.outline(font, x, y, w, h, hero ? MenuChrome.GOLD : MenuChrome.EDGE, hero ? 0.65f : 0.85f, 1);
        }
    }

    /** Draws aligned text cleanly (right-aligned in RTL, left-aligned in LTR). */
    static void alignedCompact(PixelFont font, String text, int x, int roomW, int y, float[] color) {
        String fitted = MenuChrome.fitCompact(text, Math.max(8, roomW));
        int drawX = isRtl() ? x + roomW - MenuChrome.compactWidth(fitted) : x;
        MenuChrome.compact(font, fitted, drawX, y, color);
    }

    /** Draws aligned bold label text cleanly (right-aligned in RTL, left-aligned in LTR). */
    static void alignedLabel(PixelFont font, String text, int x, int roomW, int y, float[] color) {
        String fitted = MenuChrome.fitLabel(text, Math.max(8, roomW));
        int drawX = isRtl() ? x + roomW - MenuChrome.labelWidth(fitted) : x;
        MenuChrome.label(font, fitted, drawX, y, color);
    }

    /** Wraps text into at most {@code maxLines} measured lines and draws them aligned to {@code x..x+roomW}. */
    static int wrappedCompact(PixelFont font, String text, int x, int roomW, int y, int maxLines, float[] color) {
        List<String> lines = HostText.shared().wrap(text, Math.max(24, roomW), TextFace.COMPACT, HostTextContext.current());
        int pitch = Math.max(9, MenuChrome.compactLineHeight() + 1);
        int drawn = Math.min(maxLines, lines.size());
        for (int i = 0; i < drawn; i++) {
            String line = (i == drawn - 1 && lines.size() > drawn)
                    ? MenuChrome.fitCompact(lines.get(i) + "...", roomW)
                    : lines.get(i);
            int drawX = isRtl() ? x + roomW - MenuChrome.compactWidth(line) : x;
            MenuChrome.compact(font, line, drawX, y + i * pitch, color);
        }
        return drawn * pitch;
    }

    /** Localized human name for each supported host game without switching on GameId enum constants. */
    static String gameDisplayName(GameId game) {
        if (game == null) return UiMessages.text("editor.editor_project_workspace.sonic_2_1t0f5su");
        return switch (game.code()) {
            case "s1" -> UiMessages.text("editor.editor_project_workspace.sonic_1_1t0f5st");
            case "s2" -> UiMessages.text("editor.editor_project_workspace.sonic_2_1t0f5su");
            case "s3k" -> UiMessages.text("editor.editor_project_workspace.sonic_3_knuckles_138eayj");
            case "scd" -> UiMessages.text("editor.project.sonic_cd");
            default -> game.code().toUpperCase(Locale.ROOT);
        };
    }

    /** Short crisp game label for compact tabs at 320px. */
    static String gameShortTab(GameId game) {
        return switch (game.code()) {
            case "s1" -> "S1";
            case "s2" -> "S2";
            case "s3k" -> "S3K";
            case "scd" -> "CD";
            default -> game.code().toUpperCase(Locale.ROOT);
        };
    }

    /** Draws a thumbnail texture using the shared MenuPixelFont top-left origin (glY = 224 - y - h). */
    static void drawThumbnail(PixelFont font, TexturedQuadRenderer renderer, int texId, int x, int y, int w, int h) {
        if (renderer != null && texId != 0) {
            font.endMegaBatch();
            float glY = 224f - y - h;
            renderer.drawTextureRegion(texId, x, glY, w, h, 0f, 1f, 1f, 0f, 1f, 1f, 1f, 1f);
            font.beginMegaBatch();
        } else {
            MenuChrome.fill(font, x, y, w, h, MenuChrome.INK, 1f);
        }
        MenuChrome.outline(font, x, y, w, h, MenuChrome.EDGE, 0.85f, 1);
    }

    /** Bounded LRU GPU texture cache shared by Hub, New Project, and Saved Versions screens. */
    static final class TextureCache implements AutoCloseable {
        private final int maxEntries;
        private final Map<String, Integer> map;

        TextureCache(int maxEntries) {
            this.maxEntries = maxEntries;
            this.map = new LinkedHashMap<>(16, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, Integer> eldest) {
                    if (size() > TextureCache.this.maxEntries) {
                        deleteTex(eldest.getValue());
                        return true;
                    }
                    return false;
                }
            };
        }

        int forFile(Path thumbFile, GameId fallbackGame) {
            String key;
            if (thumbFile != null && Files.isRegularFile(thumbFile)) {
                long mtime = 0L;
                try { mtime = Files.getLastModifiedTime(thumbFile).toMillis(); }
                catch (IOException ignored) { }
                key = "file:" + thumbFile.toAbsolutePath().normalize() + ":" + mtime;
            } else {
                key = "placeholder:" + (fallbackGame == null ? "s2" : fallbackGame.code());
            }
            Integer existing = map.get(key);
            if (existing != null) return existing;
            PixelImage image = null;
            if (thumbFile != null && Files.isRegularFile(thumbFile)) {
                try { image = PngCodec.decode(thumbFile); }
                catch (IOException ignored) { image = null; }
            }
            if (image == null) image = ProjectThumbnailRenderer.renderPlaceholder(fallbackGame);
            int id = upload(image);
            if (id != 0) map.put(key, id);
            return id;
        }

        int forTemplate(EditorStarterTemplates.Template template) {
            return forTemplate(template, false, 0);
        }

        int forTemplate(EditorStarterTemplates.Template template, boolean focused, int frame) {
            int animStep = (focused && !WelcomeChrome.isReducedMotion())
                    ? Math.floorMod(frame / 8, ProjectThumbnailRenderer.TEMPLATE_ANIM_FRAMES)
                    : 0;
            String key = "tpl:" + template.name() + ":" + animStep;
            Integer existing = map.get(key);
            if (existing != null) return existing;
            float phase = animStep / (float) ProjectThumbnailRenderer.TEMPLATE_ANIM_FRAMES;
            int id = upload(ProjectThumbnailRenderer.renderTemplatePreview(template, phase));
            if (id != 0) map.put(key, id);
            return id;
        }

        /** A picture that is made once and never changes under its name. */
        int forPicture(String name, PixelImage picture) {
            String key = "picture:" + name;
            Integer existing = map.get(key);
            if (existing != null) return existing;
            int id = upload(picture);
            if (id != 0) map.put(key, id);
            return id;
        }

        private static int upload(PixelImage image) {
            int w = image.getWidth(), h = image.getHeight();
            ByteBuffer buf = MemoryUtil.memAlloc(w * h * 4);
            try {
                for (int y = 0; y < h; y++) {
                    for (int x = 0; x < w; x++) {
                        int argb = image.getRGB(x, y);
                        buf.put((byte) ((argb >> 16) & 0xFF));
                        buf.put((byte) ((argb >> 8) & 0xFF));
                        buf.put((byte) (argb & 0xFF));
                        buf.put((byte) ((argb >>> 24) & 0xFF));
                    }
                }
                buf.flip();
                int id = glGenTextures();
                glBindTexture(GL_TEXTURE_2D, id);
                glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
                glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
                glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
                glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
                glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, w, h, 0, GL_RGBA, GL_UNSIGNED_BYTE, buf);
                glBindTexture(GL_TEXTURE_2D, 0);
                return id;
            } finally {
                MemoryUtil.memFree(buf);
            }
        }

        private static void deleteTex(int id) {
            if (id != 0) glDeleteTextures(id);
        }

        @Override
        public void close() {
            for (int id : map.values()) deleteTex(id);
            map.clear();
        }
    }

    /** Helper to read current device confirm/back hints consistently. */
    static boolean isController(InputHandler input) {
        return MenuChrome.controller(input);
    }
}
