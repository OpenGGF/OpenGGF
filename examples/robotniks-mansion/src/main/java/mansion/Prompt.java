package mansion;

import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneDraw;

import static com.openggf.mods.ui.MenuTheme.*;
import static mansion.Tug.Phase.*;

/** The little speech bubble points at the player. Its pad shows both the
 * required direction and whether the player is already holding it. */
final class Prompt {
    enum Cue { HOLD, RELEASE, PULL, BRACE, SWITCH, TAP, LIFT, OPEN, SEARCH, STILL, DUCK, READY, PICK, NEXT }

    private final Art a;
    private final House h;
    private final SceneDraw dark, trim, cyan, gold, green;
    private int labelX, labelY;
    private Cue label;

    Prompt(Art art, House house) {
        a = art;
        h = house;
        dark = a.plain.withTint(INK);
        trim = a.plain.withTint(HEAD);
        cyan = a.plain.withTint(CYAN);
        gold = a.plain.withTint(GOLD);
        green = a.plain.withTint(GREEN);
    }

    static int direction(Tug t) {
        return switch (t.phase) {
            // Call the next side at take-off, well before the line crosses.
            case CROSS -> t.age < Tug.TURN ? t.side : -t.side;
            case PULL, FLASH, SLIP -> -t.side;
            default -> 0;
        };
    }

    static Cue cue(House h, int direction) {
        Tug t = h.tug;
        if (h.arrival.staged() || h.listening()) return null;
        if (t.lesson) return h.lesson.hint();
        return switch (t.phase) {
            case HIDDEN -> {
                if (h.missTime > 0) yield null;
                if (h.atSecret()) yield Cue.SEARCH;
                if (h.inReach()) yield Cue.HOLD;
                if (h.atLeft() || h.lit() && h.atRight()) yield Cue.OPEN;
                yield null;
            }
            case PEEK -> t.age < t.charge ? Cue.HOLD : Cue.RELEASE;
            case SHUSH -> Cue.STILL;
            case STEAM -> Cue.DUCK;
            case SNAG -> !t.canHeave() ? null : h.actionHeld ? Cue.LIFT : Cue.TAP;
            case CROSS -> h.lean == direction ? Cue.BRACE : Cue.SWITCH;
            case SLIP, PULL, FLASH -> {
                // A failed hush or duck retries that same action. A pull arrow
                // during the recoil would teach the opposite of the next move.
                if (t.phase == SLIP && (h.toast == House.Tip.STILL || h.toast == House.Tip.DUCK)) yield null;
                if (h.lean != direction) yield Cue.PULL;
                if (h.actionHeld) yield Cue.LIFT;
                yield t.canHeave() ? Cue.TAP : Cue.BRACE;
            }
            default -> null;
        };
    }

    /** Draw on the actor sheet, then print alongside the other HUD captions. */
    void draw(SceneCanvas c, int left, Lettering letters, boolean touch) {
        Tug t = h.tug;
        int dir = direction(t);
        label = cue(h, dir);
        if (label == null) return;
        boolean posture = label == Cue.DUCK || label == Cue.STILL;
        boolean good = posture ? t.steady > 0 : dir != 0 ? h.lean == dir : label == Cue.HOLD && t.phase == PEEK;
        boolean ready = label == Cue.RELEASE || label == Cue.TAP;
        int pad = dir != 0 || posture ? 26 : 0;
        int w = letters.width(label) + 14 + pad + (dir == 0 || ready || label == Cue.LIFT ? 13 : 0);
        int player = h.x - left;
        int anchor = t.phase == CROSS ? dir * Tug.ease(-23, 23, t.age - Tug.TURN + 10, 20) : -h.face * 23;
        int middle = Math.clamp(player + anchor, w / 2 + 3, c.width() - w / 2 - 3);
        int x = middle - w / 2;
        int pulse = h.clock / (ready ? 4 : 10) % 2;
        // The last few pixels by a door may leave no space between the
        // speech bubble and a peeking face. Lift it clear of the eyes.
        boolean close = t.phase == STEAM || (t.phase == PEEK || t.phase == HIDDEN && !h.lit())
                && Math.abs(middle - t.x + left) < w / 2 + 21;
        boolean byPad = touch && (x < 120 || x + w > c.width() - 120);
        int y = (close ? 47 : byPad ? 77 : 110) - (ready ? 2 * pulse : 0);
        int tip = Math.clamp(player, x + 7, x + w - 8);
        SceneDraw border = ready ? gold : good ? green : cyan;
        frame(c, x, y, w, tip, border);
        if (posture) a.small(c, label == Cue.DUCK ? (good ? 2 : 0) + pulse : 4 + pulse,
                x + 19, y + (label == Cue.DUCK ? 10 : 14), a.plain);
        else if (dir != 0) a.cue(c, (good ? 2 : 0) + pulse, x + 19, y + 12, dir);
        labelX = x + 7 + pad + letters.width(label) / 2;
        labelY = y + 12 + (t.phase == PEEK && good && !ready ? 1 : 0);
        if (label == Cue.RELEASE || label == Cue.LIFT) a.cue(c, 5, x + w - 11, y + 13 - 3 * pulse, 0);
        else if (ready || dir == 0) a.cue(c, good && !ready ? 6 : label == Cue.STILL ? 5 : 4, x + w - 11, y + 11 + 2 * pulse, 0);
        if (t.phase == PEEK || t.phase == PULL || t.phase == SNAG || posture) {
            int from = posture ? 32 : 5;
            int full = w - from - 5;
            int fill = switch (t.phase) {
                case STEAM -> t.steady * full / Tug.CROUCH;
                case SHUSH -> t.steady * full / Tug.SILENCE;
                case SNAG -> full - t.goldAge * full / Umbrella.WINDOW;
                case PEEK -> Math.min(full, t.age * full / t.charge);
                default -> t.tow.progress(full);
            };
            a.solid(c, x + from, y + 20, full, 2, trim);
            a.solid(c, x + from, y + 20, fill, 2, gold);
        }
        if (ready && pulse == 1) a.cue(c, 7, x + w - 2, y + 1, 0);
    }

    void caption(SceneCanvas c, Lettering letters) {
        if (label != null) letters.cue(c, label, labelX, labelY);
    }

    private void frame(SceneCanvas c, int x, int y, int w, int tip, SceneDraw colour) {
        a.solid(c, x + 3, y, w - 6, 25, dark);
        a.solid(c, x, y + 3, w, 19, dark);
        a.solid(c, x + 4, y + 1, w - 8, 1, colour);
        a.solid(c, x + 4, y + 23, w - 8, 1, colour);
        for (int d = 0; d <= 1; d++) {
            a.solid(c, x + 1 + d * (w - 3), y + 4, 1, 17, colour);
            int corner = x + 2 + d * (w - 6);
            a.solid(c, corner, y + 2, 2, 2, colour);
            a.solid(c, corner, y + 21, 2, 2, colour);
        }
        for (int i = 0; i < 5; i++) a.solid(c, tip - 4 + i, y + 24 + i, 9 - 2 * i, 1, colour);
    }
}
