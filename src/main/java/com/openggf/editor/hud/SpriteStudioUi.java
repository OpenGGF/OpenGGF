package com.openggf.editor.hud;

import com.openggf.editor.hud.EditorHudCanvas.Size;
import com.openggf.editor.hud.EditorHudLayout.Rect;
import com.openggf.editor.hud.SpriteStudioPictures.Icon;
import com.openggf.game.MenuStyle;
import com.openggf.graphics.text.HostTextContext;
import com.ibm.icu.util.ULocale;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.DoubleUnaryOperator;
import java.util.function.IntConsumer;

import static com.openggf.editor.hud.EditorHudTheme.*;

/**
 * One pass over a studio page. The same page code runs before input, when nothing is drawn, and
 * when drawing, so what a creator sees and what a click or focus move reaches cannot differ.
 */
final class SpriteStudioUi implements SpriteStudioPainter {
    /** Something that can be clicked or focused. */
    static final class Widget {
        final String id;
        final Rect rect;
        Runnable run, secondary;
        IntConsumer adjust;
        IntConsumer drag;
        String tip = "", key = "";
        boolean focusable = true, enabled = true, shows, heard;

        Widget(String id, Rect rect) { this.id = id; this.rect = rect; }

        Widget run(Runnable value) { run = value; return this; }
        /** What a right click or the pad's West button does. */
        Widget secondary(Runnable value) { secondary = value; return this; }
        /** Left and right while focused, and the mouse wheel. */
        Widget adjust(IntConsumer value) { adjust = value; return this; }
        /** Called with the pointer's x in units while the button that pressed this stays down. */
        Widget drag(IntConsumer value) { drag = value; return this; }
        Widget tip(String text, String cap) { tip = text; key = cap; return this; }
        /** Shows the game's own picture for as long as it is held down. */
        Widget shows() { shows = true; return this; }
        /** Makes a sound of its own, so the menu's stays out of it. */
        Widget heard() { heard = true; return this; }
        Widget pointerOnly() { focusable = false; return this; }
        Widget enabled(boolean value) { enabled = value; return this; }
    }

    private static final class Scroll { float offset, height; Rect view; }

    final List<Widget> widgets = new ArrayList<>();
    /** Interface text that had to be cut to fit. Names a creator typed are not counted. */
    final List<String> cut = new ArrayList<>();
    private final Map<String, Scroll> scrolls = new HashMap<>();
    private final Deque<Rect> clips = new ArrayDeque<>();
    private EditorHudCanvas canvas;
    private SpriteStudioPictures pictures;
    private boolean rightToLeft;
    /** Which widget keyboard or pad focus is on; null while the canvas has it. */
    String focus;
    String hover;
    /** The focus frame shows only while keys or a pad are in use. */
    boolean focusShown;
    long tick;
    int scale = 1;

    void begin(EditorHudCanvas target, SpriteStudioPictures art, int uiScale) {
        canvas = target;
        pictures = art;
        scale = uiScale;
        widgets.clear();
        cut.clear();
        clips.clear();
        rightToLeft = ULocale.forLocale(HostTextContext.current().locale()).isRightToLeft();
    }

    @Override public boolean drawing() { return canvas != null; }
    @Override public int scale() { return scale; }
    @Override public long tick() { return tick; }
    EditorHudCanvas canvas() { return canvas; }
    @Override public SpriteStudioPictures pictures() { return pictures; }

    // ------------------------------------------------------------------ widgets

    Widget add(String id, Rect rect) {
        Rect seen = rect;
        if (!clips.isEmpty()) {
            Rect clip = clips.peek();
            float x = Math.max(rect.x(), clip.x()), y = Math.max(rect.y(), clip.y());
            seen = new Rect(x, y, Math.max(0, Math.min(rect.right(), clip.right()) - x), Math.max(0, Math.min(rect.bottom(), clip.bottom()) - y));
        }
        var widget = new Widget(id, seen);
        widgets.add(widget);
        // Focus can travel to rows scrolled out of view; the list then follows it.
        if (focusShown && id.equals(focus) && !clips.isEmpty()) follow(rect);
        return widget;
    }

    private void follow(Rect rect) {
        for (Scroll scroll : scrolls.values()) if (scroll.view != null && scroll.view.equals(clips.peek())) {
            if (rect.y() < scroll.view.y() + 2) scroll.offset -= scroll.view.y() + 2 - rect.y();
            else if (rect.bottom() > scroll.view.bottom() - 2) scroll.offset += rect.bottom() - scroll.view.bottom() + 2;
        }
    }

    Widget find(String id) {
        if (id != null) for (Widget widget : widgets) if (widget.id.equals(id)) return widget;
        return null;
    }

    /** The topmost widget under a point. */
    Widget at(double x, double y) {
        for (int i = widgets.size() - 1; i >= 0; i--) if (widgets.get(i).rect.contains(x, y)) return widgets.get(i);
        return null;
    }

    boolean focused(String id) { return focusShown && id.equals(focus); }
    boolean hot(String id) { return focused(id) || id.equals(hover); }

    /** Moves focus to the nearest widget in a direction, preferring one straight ahead. */
    boolean move(int dx, int dy) {
        Widget from = find(focus);
        if (from == null) {
            for (Widget widget : widgets) if (widget.focusable && widget.enabled) { focus = widget.id; return true; }
            return false;
        }
        Widget best = null;
        double bestScore = Double.MAX_VALUE;
        Rect a = from.rect;
        for (Widget widget : widgets) {
            if (!widget.focusable || !widget.enabled || widget == from) continue;
            Rect b = widget.rect;
            double ahead = dx != 0 ? dx * (b.x() + b.w() / 2 - a.x() - a.w() / 2) : dy * (b.y() + b.h() / 2 - a.y() - a.h() / 2);
            double gap = dx != 0 ? dx > 0 ? b.x() - a.right() : a.x() - b.right() : dy > 0 ? b.y() - a.bottom() : a.y() - b.bottom();
            if (ahead <= .5 || gap < -Math.min(a.h(), b.h()) * .75) continue;
            double across = dx != 0 ? Math.max(0, Math.max(b.y() - a.bottom(), a.y() - b.bottom()))
                    : Math.max(0, Math.max(b.x() - a.right(), a.x() - b.right()));
            double centre = dx != 0 ? Math.abs(b.y() + b.h() / 2 - a.y() - a.h() / 2) : Math.abs(b.x() + b.w() / 2 - a.x() - a.w() / 2);
            double score = Math.max(0, gap) + across * 4 + centre * .3;
            if (score < bestScore) { bestScore = score; best = widget; }
        }
        if (best == null) return false;
        focus = best.id;
        return true;
    }

    // ------------------------------------------------------------------ scrolling

    /** A region whose content may be taller than its view. {@code content} draws from a y and returns its end. */
    void scroll(String id, Rect view, DoubleUnaryOperator content) {
        Scroll scroll = scrolls.computeIfAbsent(id, unused -> new Scroll());
        scroll.view = view;
        scroll.offset = Math.clamp(scroll.offset, 0, Math.max(0, scroll.height - view.h()));
        clip(view);
        float top = Math.round((view.y() - scroll.offset) * scale) / (float) scale;
        scroll.height = (float) content.applyAsDouble(top) - top;
        unclip();
        if (scroll.height > view.h() + .5f) {
            rect(view.right() + 1, view.y(), 2, view.h(), LINE, .8f);
            float thumb = Math.max(10, view.h() * view.h() / scroll.height);
            rect(view.right() + 1, view.y() + (view.h() - thumb) * Math.min(1, scroll.offset / (scroll.height - view.h())), 2, thumb, ACCENT, 1);
        }
    }

    /** Scrolls the region under a point; false when there is none that can move. */
    boolean wheel(double x, double y, int notches) {
        for (Scroll scroll : scrolls.values()) if (scroll.view != null && scroll.view.contains(x, y) && scroll.height > scroll.view.h()) {
            scroll.offset -= notches * 24;
            return true;
        }
        return false;
    }

    void scrollBy(String id, float units) { if (scrolls.containsKey(id)) scrolls.get(id).offset += units; }

    void forgetScrolls() { scrolls.values().forEach(scroll -> scroll.view = null); }

    // ------------------------------------------------------------------ drawing

    @Override public void rect(float x, float y, float w, float h, int rgb, float alpha) { if (canvas != null) canvas.rect(x, y, w, h, rgb, alpha); }
    void panel(Rect r, int rgb) { if (canvas != null) canvas.panel(r.x(), r.y(), r.w(), r.h(), rgb, 1); }
    @Override public void image(int texture, float x, float y, float w, float h, float u0, float vTop, float u1, float vBottom, float alpha) {
        if (canvas != null) canvas.image(texture, x, y, w, h, u0, vTop, u1, vBottom, alpha);
    }

    @Override public void clip(Rect rect) {
        if (!clips.isEmpty()) {
            Rect outer = clips.peek();
            float x = Math.max(rect.x(), outer.x()), y = Math.max(rect.y(), outer.y());
            rect = new Rect(x, y, Math.max(0, Math.min(rect.right(), outer.right()) - x), Math.max(0, Math.min(rect.bottom(), outer.bottom()) - y));
        }
        clips.push(rect);
        if (canvas != null) canvas.clip(rect);
    }

    @Override public void unclip() {
        clips.pop();
        if (canvas == null) return;
        if (clips.isEmpty()) canvas.unclip();
        else canvas.clip(clips.peek());
    }

    /** The breathing gold frame of the focused control. */
    void focusFrame(Rect r) {
        float pulse = .75f + .25f * (float) Math.sin(tick * .12);
        frame(new Rect(r.x() - 1, r.y() - 1, r.w() + 2, r.h() + 2), SHADOW, .7f);
        frame(r, GOLD, pulse);
    }

    void icon(Icon icon, float x, float y, float size, float alpha) {
        if (canvas == null) return;
        float u = SpriteStudioPictures.iconU(icon), v = SpriteStudioPictures.iconV(icon), span = SpriteStudioPictures.iconSpan();
        canvas.image(pictures.icons(), x, y, size, size, u, v, u + span, v + span, alpha);
    }

    // ------------------------------------------------------------------ text

    static int line() { return EditorHudCanvas.lineHeight(Size.SMALL); }
    static int width(String text) { return EditorHudCanvas.textWidth(text, Size.SMALL); }

    /** Text that starts at the reading edge of a box: its left, or its right in a right-to-left language. */
    void text(String text, float x, float y, float w, int rgb) { text(text, x, y, w, Size.SMALL, rgb, 1); }

    void text(String text, float x, float y, float w, Size size, int rgb, float alpha) {
        String shown = fit(text, w, size);
        if (canvas == null) return;
        canvas.text(shown, rightToLeft ? x + w - EditorHudCanvas.textWidth(shown, size) : x, y, size, rgb, alpha);
    }

    private String fit(String text, float w, Size size) {
        if (EditorHudCanvas.textWidth(text, size) <= Math.floor(w)) return text;
        cut.add(text);
        return EditorHudCanvas.fit(text, w, size);
    }

    /** A creator's own words, such as a sprite's name, may be shortened. */
    void name(String text, float x, float y, float w, Size size, int rgb) {
        if (canvas == null) return;
        String shown = EditorHudCanvas.fit(text, w, size);
        canvas.text(shown, rightToLeft ? x + w - EditorHudCanvas.textWidth(shown, size) : x, y, size, rgb, 1);
    }

    void centred(String text, float x, float y, float w, int rgb) {
        String shown = fit(text, w, Size.SMALL);
        if (canvas != null) canvas.text(shown, Math.round(x + (w - width(shown)) / 2), y, Size.SMALL, rgb, 1);
    }

    /** A short number centred in a box eight units tall, whatever the language's line height. */
    void digits(String text, float x, float y, float w, int rgb) {
        if (canvas != null) canvas.cellText(text, Math.round(x + (w - width(text)) / 2), y, Size.SMALL, rgb, 1);
    }

    /** Wrapped text; returns the y below it. */
    float wrapped(String text, float x, float y, float w, int rgb) {
        checkWords(text, w);
        for (String row : MenuStyle.wrap(text, Math.max(1, (int) w), Size.SMALL.scale)) {
            if (canvas != null) canvas.text(row, rightToLeft ? x + w - width(row) : x, y, Size.SMALL, rgb, 1);
            y += line() + 2;
        }
        return y;
    }

    float wrappedCentred(String text, float x, float y, float w, int rgb) {
        checkWords(text, w);
        for (String row : MenuStyle.wrap(text, Math.max(1, (int) w), Size.SMALL.scale)) {
            if (canvas != null) canvas.text(row, Math.round(x + (w - width(row)) / 2), y, Size.SMALL, rgb, 1);
            y += line() + 2;
        }
        return y;
    }

    /** Looks for words split across lines, which a layout should leave room for; the picture survey turns it on. */
    boolean strict;

    private void checkWords(String text, float w) {
        if (strict) for (String word : text.split(" ")) if (!fits(word, w)) cut.add(word);
    }

    static boolean wordsFit(String text, float w) {
        for (String word : text.split(" ")) if (!fits(word, w)) return false;
        return true;
    }

    /** Whether no part that belongs together is wider than a line. Hyphenated words, Thai, Chinese and Japanese may go on in the next one. */
    private static boolean fits(String word, float w) {
        if (width(word) <= w) return true;
        var breaks = java.text.BreakIterator.getLineInstance(com.openggf.i18n.UiMessages.locale());
        breaks.setText(word);
        for (int from = breaks.first(), to = breaks.next(); to != java.text.BreakIterator.DONE; from = to, to = breaks.next())
            if (width(word.substring(from, to)) > w) return false;
        return true;
    }

    static int rows(String text, float w) { return MenuStyle.wrap(text, Math.max(1, (int) w), Size.SMALL.scale).size(); }

    boolean rightToLeft() { return rightToLeft; }

    // ------------------------------------------------------------------ controls

    /** A square drawn button. */
    Widget iconButton(String id, Rect r, Icon icon, boolean selected, boolean enabled) {
        boolean hot = enabled && hot(id);
        pill(r, selected ? ACCENT_DARK : hot ? PANEL_HIGHLIGHT : PANEL_RAISED, 1);
        if (selected) frame(r, ACCENT, 1);
        float size = Math.min(r.w(), r.h()) >= 28 ? 24 : ICON_SIZE;
        icon(icon, snap(r.x() + (r.w() - size) / 2), snap(r.y() + (r.h() - size) / 2), size, enabled ? 1 : .3f);
        if (focused(id)) focusFrame(r);
        return add(id, r).enabled(enabled);
    }

    static final int ICON_SIZE = SpriteStudioPictures.ICON;

    static float buttonHeight() { return Math.max(18, line() + 8); }

    static float buttonWidth(String label, Icon icon) { return width(label) + (icon == null ? 14 : 14 + ICON_SIZE + 3); }

    /** A labelled button; the page's main action is gold. A label wider than the button wraps to a second line. */
    Widget button(String id, Rect r, String label, Icon icon, boolean primary, boolean enabled) {
        boolean hot = enabled && hot(id);
        int body = primary ? hot ? 0xFFE08A : GOLD : hot ? PANEL_HIGHLIGHT : PANEL_RAISED;
        if (canvas != null) canvas.panel(r.x(), r.y(), r.w(), r.h(), body, enabled ? 1 : .5f);
        float left = icon == null ? 0 : ICON_SIZE + (primary ? 8 : 4), room = r.w() - 8 - left;
        List<String> rows = MenuStyle.wrap(label, Math.max(1, (int) room), Size.SMALL.scale);
        checkWords(label, room);
        float widest = 0;
        for (String row : rows) widest = Math.max(widest, width(row));
        float start = r.x() + (r.w() - left - widest) / 2, iconX = rightToLeft ? start + widest + left - ICON_SIZE : start;
        if (icon != null) {
            float iconY = snap(r.y() + (r.h() - ICON_SIZE) / 2);
            // Icons are drawn for dark panels, so on gold they sit on a dark chip.
            if (primary) pill(new Rect(snap(iconX) - 2, iconY - 2, ICON_SIZE + 4, ICON_SIZE + 4), BACKDROP, .85f);
            icon(icon, snap(iconX), iconY, ICON_SIZE, enabled ? 1 : .4f);
        }
        float textX = rightToLeft ? start : start + left, pitch = line() + 1;
        float y = r.y() + (r.h() - rows.size() * pitch + 1) / 2;
        for (String row : rows) {
            if (canvas != null) canvas.text(row, Math.round(textX + (widest - width(row)) / 2), Math.round(y), Size.SMALL,
                    primary ? 0x1B1503 : TEXT, enabled ? 1 : .5f);
            y += pitch;
        }
        if (rows.size() * pitch > r.h() + 1) cut.add(label);
        if (focused(id)) focusFrame(r);
        return add(id, r).enabled(enabled);
    }

    /**
     * A row with its label at the reading edge and a value between two arrows at the other. A long
     * label or a narrow panel puts the value on its own line, and a long value wraps. Returns the y below the row.
     */
    float stepper(String id, float x, float y, float w, String label, String value, float fill, IntConsumer step) {
        boolean bare = label.isEmpty();
        float valueWidth = bare ? w - 8 : Math.min(w - 8, Math.max(64, width(value) + 36));
        boolean stacked = !bare && (rows(label, w - valueWidth - 14) > (w < 130 ? 1 : 2) || w - valueWidth - 14 < 24);
        float labelWidth = stacked ? w - 12 : w - valueWidth - 14;
        if (stacked) valueWidth = w - 8;
        int lines = rows(value, valueWidth - 28);
        float labelHeight = bare ? 0 : rows(label, labelWidth) * (line() + 2) - 2, box = Math.max(16, lines * (line() + 2) + 4);
        float height = stacked ? labelHeight + box + 7 : Math.max(18, Math.max(labelHeight + 6, box + 2));
        var r = new Rect(x, y, w, height);
        rowPlate(id, r);
        float valueX = stacked || rightToLeft ? x + 4 : r.right() - valueWidth - 4, labelX = !stacked && rightToLeft ? x + valueWidth + 8 : x + 6;
        if (!bare) wrapped(label, labelX, stacked ? y + 4 : Math.round(y + (height - labelHeight) / 2), labelWidth, TEXT);
        float boxY = stacked ? r.bottom() - box - 1 : y + (height - box) / 2;
        float textY = Math.round(boxY + (box - lines * (line() + 2) + 2) / 2) - (fill >= 0 ? 1 : 0);
        wrappedCentred(value, valueX + 14, textY, valueWidth - 28, GOLD);
        if (fill >= 0) {
            float bar = Math.min(60, valueWidth - 36), barX = valueX + (valueWidth - bar) / 2;
            rect(barX, boxY + box - 3, bar, 2, LINE, 1);
            rect(barX, boxY + box - 3, bar * fill, 2, ACCENT, 1);
        }
        if (focused(id)) focusFrame(r);
        add(id, r).adjust(step).run(() -> step.accept(1));
        chevrons(id, new Rect(valueX, boxY, valueWidth, box), step);
        return r.bottom() + 2;
    }

    /** The two arrows at the ends of a box that step through its values. */
    void chevrons(String id, Rect box, IntConsumer step) {
        Rect less = new Rect(box.x(), box.y(), 14, box.h()), more = new Rect(box.right() - 14, box.y(), 14, box.h());
        chevron(less, true, id + "<");
        chevron(more, false, id + ">");
        add(id + "<", less).run(() -> step.accept(-1)).pointerOnly();
        add(id + ">", more).run(() -> step.accept(1)).pointerOnly();
    }

    /** A switch row; returns the y below it. */
    float toggle(String id, float x, float y, float w, String label, boolean on, Runnable flip) {
        // Beside the switch when the words fit there, over it when they do not.
        boolean stacked = !wordsFit(label, w - 38) || w < 130 && rows(label, w - 38) > 2;
        float labelWidth = stacked ? w - 10 : w - 38, labelHeight = rows(label, labelWidth) * (line() + 2) - 2;
        var r = new Rect(x, y, w, stacked ? labelHeight + 21 : Math.max(18, labelHeight + 8));
        rowPlate(id, r);
        wrapped(label, rightToLeft && !stacked ? x + 32 : x + 6, stacked ? y + 4 : Math.round(y + (r.h() - labelHeight) / 2), labelWidth, TEXT);
        float switchX = rightToLeft ? x + 5 : r.right() - 27, switchY = stacked ? r.bottom() - 13 : Math.round(y + (r.h() - 10) / 2);
        pill(new Rect(switchX, switchY, 22, 10), on ? GOOD : LINE, 1);
        pill(new Rect(switchX + (on ? 12 : 1), switchY + 1, 9, 8), on ? TEXT : TEXT_DIM, 1);
        if (focused(id)) focusFrame(r);
        add(id, r).run(flip).adjust(direction -> flip.run());
        return r.bottom() + 2;
    }

    void rowPlate(String id, Rect r) { pill(r, hot(id) ? PANEL_HIGHLIGHT : PANEL_RAISED, 1); }

    private void chevron(Rect r, boolean left, String id) {
        if (id.equals(hover)) pill(r, ACCENT_DARK, 1);
        float x = Math.round(r.x() + r.w() / 2 - 2), y = Math.round(r.y() + r.h() / 2 - 3);
        for (int i = 0; i < 4; i++) {
            float dx = left ? 3 - i : i;
            rect(x + dx, y + i, 1, 1, TEXT, 1);
            if (i < 3) rect(x + dx, y + 6 - i, 1, 1, TEXT, 1);
        }
    }

    /** Draws one frame as large as whole screen pixels allow, centred in a box; returns whether it fits at all. */
    void thumbnail(SpriteStudioPictures.Strip strip, int frame, Rect box, float largest) {
        if (canvas == null || strip == null) return;
        float size = fitted(strip.width(), strip.height(), box, largest);
        sprite(strip, frame, box.x() + (box.w() - strip.width() * size) / 2, box.y() + (box.h() - strip.height() * size) / 2, size, false, 1);
    }

    /** The largest size of whole screen pixels per sprite pixel that fits, or a plain reduction for one too big. */
    float fitted(int width, int height, Rect box, float largest) {
        float room = Math.min(largest, Math.min(box.w() / width, box.h() / height)), whole = (float) Math.floor(room * scale) / scale;
        return whole > 0 ? whole : room;
    }

    /** The checkerboard that stands for clear pixels. */
    void checker(Rect r, float cell) {
        if (canvas == null) return;
        rect(r.x(), r.y(), r.w(), r.h(), SpriteStudioPictures.CHECK_A, 1);
        for (int row = 0; row * cell < r.h(); row++) for (int column = row & 1; column * cell < r.w(); column += 2)
            rect(r.x() + column * cell, r.y() + row * cell, Math.min(cell, r.w() - column * cell), Math.min(cell, r.h() - row * cell),
                    SpriteStudioPictures.CHECK_B, 1);
    }
}
