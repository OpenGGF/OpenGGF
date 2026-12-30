package com.openggf.game;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** Pure 60 Hz simulation. Roster indices and measured spans are the only text data it needs. */
final class CreditsFlight {
    static final int HZ = 60;
    static final int UPPER = 64, LOWER = 122;
    static final int SHOW_TICKS = 2 * HZ, SLIDE_TICKS = 18;
    private static final int ARRIVAL_TICKS = 132, CROSSING_TICKS = 210;
    private static final int MAX_SCROLL = CreditsPilot.STEER - 0x40;
    private static final int NAME_HALF_HEIGHT = 5;
    private static final int HISTORY = 5;

    static final class Name {
        final int index, width, y;
        private int leftFixed;
        private int direction, lit;

        Name(int index, int width, int x, int y) {
            this.index = index;
            this.width = width;
            leftFixed = x << 8;
            this.y = y;
        }

        int x() { return leftFixed >> 8; }
        int litWidth() { return lit; }
        int litStart() { return direction < 0 ? width - lit : 0; }

        /**
         * Start at an end, never in the middle. The leading rim sweeps a window
         * over the moving line, so even a reversal cannot bank detached letters.
         * Once engaged, ordinary steering can finish a long pass.
         */
        private boolean advance(int scroll, int previousX, CreditsPilot pilot) {
            int oldLeft = x();
            leftFixed -= scroll;
            int dy = Math.max(0, Math.abs(y - pilot.y()) - NAME_HALF_HEIGHT);
            if (dy > CreditsPilot.RADIUS) {
                direction = lit = 0;
                return false;
            }
            int left = x(), right = left + width;
            // At a glancing angle only the chord level with the text can light letters.
            int rim = (int) Math.sqrt(CreditsPilot.RADIUS * CreditsPilot.RADIUS - dy * dy);
            int dx = pilot.x() - previousX;
            if (direction == 0) {
                if (pilot.impulseX() > 0 && dx > 0 && previousX - rim <= oldLeft && pilot.x() + rim >= left) {
                    direction = 1;
                } else if (pilot.impulseX() < 0 && dx < 0 && previousX + rim >= oldLeft + width
                        && pilot.x() - rim <= right) {
                    direction = -1;
                } else {
                    return false;
                }
            }
            int swept = direction > 0 ? pilot.x() + rim - left : right - (pilot.x() - rim);
            if (swept < 0 || dx == 0 && pilot.impulseX() == 0) {
                direction = lit = 0;
                return false;
            }
            lit = Math.min(swept, width);
            return lit == width;
        }
    }

    private final int[] widths;
    private final ArrayDeque<Integer> incoming = new ArrayDeque<>();
    private final ArrayDeque<Integer> showcase = new ArrayDeque<>();
    private final List<Name> active = new ArrayList<>();
    private final List<Name> visible = Collections.unmodifiableList(active);
    private final CreditsPilot pilot;
    private final int[] historyX = new int[HISTORY], historyY = new int[HISTORY];
    private int width, scroll, nextLane = UPPER, untilArrival, showingTicks, stashed;
    private long tick;
    private int sparkle;

    CreditsFlight(int width, int[] widths) {
        if (widths.length == 0) throw new IllegalArgumentException("Credits need at least one name");
        this.widths = widths.clone();
        for (int i = 0; i < widths.length; i++) incoming.addLast(i);
        pilot = new CreditsPilot(width / 4, UPPER);
        Arrays.fill(historyX, pilot.x());
        Arrays.fill(historyY, pilot.y());
        resize(width);
        arrive();
    }

    void resize(int width) {
        if (width == this.width) return;
        this.width = width;
        // Equal crossing times at 320 and 528 pixels. At 32:9 leave at
        // least 1/4 pixel per tick for steering left against the scroll.
        scroll = Math.min(MAX_SCROLL, Math.round((width << 8) / (float) CROSSING_TICKS));
        pilot.resize(width);
    }

    void step(int held, boolean dash) {
        int previousX = pilot.x();
        pilot.step(held, dash, width);
        tick++;
        if (sparkle > 0) sparkle = (sparkle + 1) % 12;
        historyX[(int) (tick % HISTORY)] = pilot.x();
        historyY[(int) (tick % HISTORY)] = pilot.y();

        if (!showcase.isEmpty() && ++showingTicks == SHOW_TICKS + SLIDE_TICKS) {
            showcase.removeFirst();
            showingTicks = 0;
            stashed++;
        }
        for (var it = active.iterator(); it.hasNext();) {
            Name name = it.next();
            if (name.advance(scroll, previousX, pilot)) {
                showcase.addLast(name.index);
                sparkle = 1;
                it.remove();
            } else if (name.x() + name.width <= 0) {
                // A miss goes behind every unseen name, never behind itself twice.
                incoming.addLast(name.index);
                it.remove();
            }
        }
        if (--untilArrival <= 0 && !incoming.isEmpty()) arrive();
    }

    private void arrive() {
        int index = incoming.removeFirst();
        active.add(new Name(index, widths[index], width, nextLane));
        nextLane = nextLane == UPPER ? LOWER : UPPER;
        untilArrival = ARRIVAL_TICKS;
    }

    int width() { return width; }
    long tick() { return tick; }
    int sparkle() { return sparkle; }
    CreditsPilot pilot() { return pilot; }
    List<Name> names() { return visible; }
    int showing() { return showcase.isEmpty() ? -1 : showcase.getFirst(); }
    int stashed() { return stashed; }
    int total() { return widths.length; }
    boolean hyper() { return stashed == total(); }

    /** Positive distance travelled off to the left, accelerating from rest. */
    int slide() {
        int t = Math.max(0, showingTicks - SHOW_TICKS + 1);
        return Math.ceilDiv(width * t * t, SLIDE_TICKS * SLIDE_TICKS);
    }

    private int echoIndex() { return Math.floorMod(tick - ((tick & 1) == 0 ? 2 : 4), HISTORY); }
    int echoX() { return historyX[echoIndex()]; }
    int echoY() { return historyY[echoIndex()]; }
}
