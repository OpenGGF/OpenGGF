package mansion;

import static mansion.Prompt.Cue;
import static mansion.Tug.Phase.*;

/** Give the player a chance to discover each action independently.
 * Pause and reading a page spend none of these clocks. */
final class FirstCatch {
    private int searching, shortFlashes, leaning, slips, earlyTaps, ready;
    private boolean shading, gripping;
    private Cue hint;

    void reset() {
        searching = shortFlashes = leaning = slips = earlyTaps = ready = 0;
        shading = gripping = false;
        hint = null;
    }

    void observe(House h, boolean press) {
        Tug t = h.tug;
        hint = null;
        switch (t.phase) {
            case HIDDEN -> {
                if (shading) shortFlashes++;
                shading = false;
                searching++;
                if (h.inReach() && stuck()) hint = Cue.HOLD;
            }
            case PEEK -> {
                shading = true;
                if (t.age < Tug.FIRST_PEEK && stuck()) hint = Cue.HOLD;
                else if (t.age >= t.charge + 135) hint = Cue.RELEASE;
            }
            case PULL -> {
                if (gripping && !t.braced()) slips++;
                gripping = t.braced();
                if (press) earlyTaps++; // successful presses have already left PULL
                if (!gripping) {
                    ready = 0;
                    if (++leaning >= 150 || slips >= 2 || earlyTaps >= 2) hint = Cue.PULL;
                } else {
                    if (leaning > 0) earlyTaps = 0;
                    leaning = 0;
                    if (t.canHeave() && (++ready >= 135 || earlyTaps >= 2))
                        hint = h.actionHeld ? Cue.LIFT : Cue.TAP;
                }
            }
            case HEAVE -> {
                gripping = false;
                leaning = slips = earlyTaps = ready = 0;
            }
            default -> { }
        }
    }

    private boolean stuck() { return searching >= 195 || shortFlashes >= 2; }
    Cue hint() { return hint; }

    House.Tip tip(House h) {
        if (h.tug.phase == HIDDEN && !h.inReach() && stuck()) return House.Tip.LOOK;
        if (hint == null) return House.Tip.NONE;
        return switch (hint) {
            case HOLD -> House.Tip.HOLD;
            case RELEASE -> House.Tip.GOLD;
            case PULL -> h.tug.side > 0 ? House.Tip.LEFT : House.Tip.RIGHT;
            case TAP -> House.Tip.TAP;
            default -> House.Tip.NONE;
        };
    }
}
