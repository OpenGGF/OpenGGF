package slaytherobotnik.scene;

import com.openggf.mods.scene.SceneCanvas;
import java.util.ArrayList;
import java.util.List;
import slaytherobotnik.core.Card;
import slaytherobotnik.core.Cards;
import slaytherobotnik.ui.Colors;
import slaytherobotnik.ui.Gfx;
import slaytherobotnik.ui.SmallFont;

/**
 * The explanations of a focused card's gold terms (Exhaust, Combo, Vulnerable, Ring Bomb...),
 * stacked beside it as in Slay the Spire. Views call {@link #show} while drawing the card they
 * show at full size; the shell draws the tips over everything else at the end of the frame.
 * Term identity comes from {@link Cards#termRefs}, never from parsing translated text.
 */
public final class CardTips {
    private static final int ASCII_WIDTH = 108;
    private static final int HOST_WIDTH = 144;
    private static final int GAP = 3;

    private final List<String> titles = new ArrayList<>();
    private final List<String> bodies = new ArrayList<>();
    private int anchorX;
    private int anchorY;
    private int anchorW;

    /**
     * Shows the tips for {@code card}, which is drawn at {@code x, y} and {@code w} wide (or a
     * row of cards that wide, for a before/after pair). Calling again in the same frame adds the
     * new card's terms to the same stack.
     */
    public void show(Shell shell, Card card, int x, int y, int w) {
        if (card == null) {
            return;
        }
        if (titles.isEmpty()) {
            anchorX = x;
            anchorY = y;
            anchorW = w;
        }
        for (Cards.TermRef ref : Cards.termRefs(shell.catalog, card)) {
            String title = Cards.termName(shell.messages(), shell.catalog, ref);
            String body = Cards.explainTerm(shell.messages(), shell.catalog, ref);
            if (!body.isEmpty() && !titles.contains(title)) {
                titles.add(title);
                bodies.add(body);
            }
        }
    }

    /** Draws this frame's tips, if any, and clears them for the next frame. */
    void draw(Shell shell, SceneCanvas c) {
        if (titles.isEmpty()) {
            return;
        }
        SmallFont f = shell.font;
        boolean hostText = false;
        for (int i = 0; i < titles.size(); i++) {
            if (!f.ownFont(titles.get(i)) || !f.ownFont(bodies.get(i))) {
                hostText = true;
                break;
            }
        }
        int tipW = hostText ? HOST_WIDTH : ASCII_WIDTH;
        List<List<String>> lines = new ArrayList<>();
        boolean[] tipHost = new boolean[titles.size()];
        int[] heights = new int[titles.size()];
        int total = 0;
        int fitCount = 0;
        int maxStackH = shell.height() - 4;
        for (int i = 0; i < titles.size(); i++) {
            boolean th = f.needsHost(titles.get(i), bodies.get(i));
            tipHost[i] = th;
            List<String> wrapped = f.wrap(c, bodies.get(i), tipW - 10, th);
            int titleH = f.height(c, titles.get(i), 1, th);
            int h = 6 + titleH + 3 + f.linesHeight(c, wrapped, th) + 4;
            lines.add(wrapped);
            heights[i] = h;
            if (fitCount == 0 || total + h + GAP <= maxStackH) {
                total += h + GAP;
                fitCount++;
            }
        }
        int[] at = place(shell, tipW, Math.min(total, maxStackH));
        int x = at[0];
        int y = at[1];
        for (int i = 0; i < fitCount; i++) {
            int h = Math.min(heights[i], shell.height() - 2 - y);
            if (h < 14) {
                break;
            }
            boolean th = tipHost[i];
            Gfx.panel(c, x, y, tipW, h, 0xF0081028, Colors.PANEL_EDGE);
            String title = f.ellipsis(c, titles.get(i), tipW - 10, th);
            f.drawShadowed(c, title, x + 5, y + 4, Colors.TEXT_KEYWORD, 1, th);
            int ly = y + 4 + f.height(c, title, 1, th) + 3;
            c.clip(x + 3, ly, tipW - 6, Math.max(0, y + h - 3 - ly));
            f.drawParagraph(c, lines.get(i), x + 5, ly, Colors.TEXT, th);
            c.unclip();
            y += h + GAP;
        }
        titles.clear();
        bodies.clear();
    }

    /**
     * Where the stack goes: beside the card (top- or bottom-aligned, right then left), or below
     * or above it, whichever covers least of what this frame drew (card titles and headings cost
     * most). The card itself is never covered.
     */
    private int[] place(Shell shell, int tipW, int total) {
        int w = shell.width();
        int h = shell.height();
        int cardH = CardRenderer.BIG_H;
        int[][] candidates = {
                {anchorX + anchorW + GAP, anchorY},
                {anchorX - GAP - tipW, anchorY},
                {anchorX + anchorW + GAP, anchorY + cardH - total},
                {anchorX - GAP - tipW, anchorY + cardH - total},
                {anchorX + (anchorW - tipW) / 2, anchorY + cardH + GAP},
                {anchorX + (anchorW - tipW) / 2, anchorY - GAP - total},
        };
        int[] best = null;
        long bestCost = Long.MAX_VALUE;
        for (int[] cand : candidates) {
            int x = Math.max(2, Math.min(w - tipW - 2, cand[0]));
            int y = Math.max(2, Math.min(h - total - 2, cand[1]));
            long cost = overlap(x, y, tipW, total, anchorX, anchorY, anchorW, cardH) > 0 ? 1_000_000_000L : 0;
            for (int[] r : shell.keepClearRects()) {
                if (r[0] == anchorX && r[1] <= anchorY && r[1] + r[3] >= anchorY) {
                    continue;
                }
                cost += (long) overlap(x, y, tipW, total, r[0], r[1], r[2], r[3]) * r[4];
            }
            if (cost < bestCost) {
                bestCost = cost;
                best = new int[] {x, y};
            }
        }
        return best;
    }

    private static int overlap(int ax, int ay, int aw, int ah, int bx, int by, int bw, int bh) {
        int ow = Math.min(ax + aw, bx + bw) - Math.max(ax, bx);
        int oh = Math.min(ay + ah, by + bh) - Math.max(ay, by);
        return ow > 0 && oh > 0 ? ow * oh : 0;
    }
}
