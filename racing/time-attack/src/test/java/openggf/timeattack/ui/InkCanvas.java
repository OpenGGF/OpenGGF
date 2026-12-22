package openggf.timeattack.ui;

import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneDraw;
import com.openggf.mods.scene.SceneImage;
import com.openggf.mods.scene.SceneSprite;
import com.openggf.mods.scene.host.SceneText;
import com.openggf.mods.ui.PixelCanvas;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Draws text with the game's own fonts and remembers what put ink on each pixel, so a test can tell
 * when a translation leaves the screen, runs into other text or slips under a panel. Every
 * {@link #text} call is one text. The bitmap fonts draw rows of pixels, letter by letter, so there
 * a new text starts where the letters go back to the left, up or down a line, across a gap or to
 * another colour.
 */
public final class InkCanvas implements SceneCanvas {
    private static final int HEIGHT = 224;
    /** Pixels two texts may share before it is a fault: an accent or a tail may touch its neighbour. */
    private static final int TOUCH = 5;
    /** The widest row of pixels in a bitmap letter; a wider one is the edge of a box. */
    private static final int LETTER = 10;
    /** Rows the letters of one bitmap line keep to, and the widest gap between two of its words. */
    private static final int LINE = 13;
    private static final int WORDS = 24;
    /** Letters darker than this, of all three colours together, are a shadow or stand on a light key. */
    private static final int DARK = 250;

    private static final class Text {
        final String text;
        int outside;
        int covered;
        final Map<Text, Integer> shared = new HashMap<>();

        Text(String text) { this.text = text; }
    }

    private final int width;
    private final Text[] owner;
    private final List<Text> texts = new ArrayList<>();
    /** The bitmap line being drawn: its rows so far, the left edge of its last letter, its last row of pixels and its colour. */
    private Text letters;
    private int top;
    private int bottom;
    private int letterX;
    private int lastX;
    private int lastY;
    private int colour;
    private final Set<Integer> boxes = new HashSet<>();
    /** Left, top, right and bottom of where drawing shows; the whole screen without a clip. */
    private int[] clip;

    public InkCanvas(int width) {
        this.width = width;
        owner = new Text[width * HEIGHT];
        clear(0);
        unclip();
    }

    @Override public int width() { return width; }
    @Override public int height() { return HEIGHT; }

    @Override
    public void clear(int rgb) {
        Arrays.fill(owner, null);
        texts.clear();
        boxes.clear();
        letters = null;
    }

    @Override
    public void fill(int x, int y, int w, int h, int argb) {
        if (argb >>> 24 < 0xA0) return;
        if (h == 1) {
            if (w <= LETTER) letter(x, y, w, argb);
            return;
        }
        if (x >= 0 && y >= 0 && x + w <= width && y + h <= HEIGHT) boxes.add(argb);
        for (int py = Math.max(clip[1], y); py < Math.min(clip[3], y + h); py++) {
            for (int px = Math.max(clip[0], x); px < Math.min(clip[2], x + w); px++) {
                Text under = owner[py * width + px];
                if (under != null) under.covered++;
                owner[py * width + px] = null;
            }
        }
    }

    @Override
    public void text(String text, int x, int y, int argb) {
        Text drawn = new Text(text);
        texts.add(drawn);
        SceneText.fill(new PixelCanvas() {
            @Override public int width() { return width; }
            @Override public int height() { return HEIGHT; }
            @Override public void fill(int rx, int ry, int w, int h, int pixel) {
                // The dark outline of one letter may lie under or over another letter.
                if ((pixel >> 16 & 0xFF) + (pixel >> 8 & 0xFF) + (pixel & 0xFF) > 380) ink(drawn, rx, ry, w);
            }
        }, text, x, y, 0xFFFFFFFF);
    }

    private void letter(int x, int y, int w, int argb) {
        if ((argb >> 16 & 0xFF) + (argb >> 8 & 0xFF) + (argb & 0xFF) < DARK) return;
        boolean nextLetter = letters == null || y < lastY || y == lastY && x < lastX;
        if (letters == null || argb != colour || Math.max(bottom, y) - Math.min(top, y) >= LINE
                || x < letterX - LETTER || nextLetter && x < letterX || x > lastX + WORDS) {
            letters = new Text("bitmap text from " + x + "," + y);
            texts.add(letters);
            top = y;
            bottom = y;
            letterX = x;
            colour = argb;
        } else if (nextLetter) {
            letterX = x;
        }
        top = Math.min(top, y);
        bottom = Math.max(bottom, y);
        lastX = x;
        lastY = y;
        ink(letters, x, y, w);
    }

    private void ink(Text text, int x, int y, int w) {
        for (int px = x; px < x + w; px++) {
            if (px < clip[0] || px >= clip[2] || y < clip[1] || y >= clip[3]) {
                text.outside++;
                continue;
            }
            Text under = owner[y * width + px];
            if (under != null && under != text) text.shared.merge(under, 1, Integer::sum);
            owner[y * width + px] = text;
        }
    }

    /** What is wrong with the text drawn since the last {@link #clear}, empty when nothing is. */
    public List<String> faults() {
        List<String> faults = new ArrayList<>();
        for (Text text : texts) {
            if (text.outside > 0) faults.add("\"" + text.text + "\" is cut off at the edge");
            if (text.covered > TOUCH) faults.add("\"" + text.text + "\" is partly covered");
            text.shared.forEach((under, pixels) -> {
                if (pixels > TOUCH) faults.add("\"" + text.text + "\" runs into \"" + under.text + "\"");
            });
        }
        return faults;
    }

    /** Whether a box of this colour was drawn, whole, since the last {@link #clear}. */
    public boolean showsBox(int argb) {
        return boxes.contains(argb);
    }

    @Override public void draw(SceneImage image, float x, float y) { }
    @Override public void draw(SceneImage image, float x, float y, SceneDraw style) { }
    @Override public void draw(SceneSprite sprite, float x, float y, SceneDraw style) { }
    @Override public void drawRegion(SceneImage image, int sx, int sy, int sw, int sh, float dx, float dy,
                                     float dw, float dh, SceneDraw style) { }
    @Override public int textWidth(String text) { return SceneText.width(text); }

    @Override
    public void clip(int x, int y, int w, int h) {
        clip = new int[] {Math.max(0, x), Math.max(0, y), Math.min(width, x + w), Math.min(HEIGHT, y + h)};
    }

    @Override
    public void unclip() {
        clip = new int[] {0, 0, width, HEIGHT};
    }
}
