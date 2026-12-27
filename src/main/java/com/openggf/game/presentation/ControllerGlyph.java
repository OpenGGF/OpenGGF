package com.openggf.game.presentation;

import com.openggf.control.InputActionMasks;
import com.openggf.control.PlayerInputState;
import com.openggf.game.MenuChrome;
import com.openggf.graphics.PixelFont;

/** The three-button pad from the promo films, drawn as native pixel runs in a menu batch. */
public final class ControllerGlyph {
    private ControllerGlyph() { }

    private static final float[] SHELL = { .086f, .118f, .306f };
    private static final float[] RIM = { .322f, .424f, .808f };
    private static final float[] RELEASED = { .212f, .282f, .573f };

    // Lowercase letters are button faces, capitals are their contrasting legends.
    // The O and its quills are embossed in the shell.
    private static final String[] ROWS = {
            "                     oooooooooooooo",
            "                ooooo..............ooooo",
            "            oooo........................oooo",
            "         ooo...........ooooooo..............ooo",
            "       oo................ooOOOo................oo",
            "     oo................ooOO..OO..................oo",
            "    o.....ooooo.......oo.OO..OO..........###.......o",
            "   o....oo#####oo.......ooOOOo........###sss#.......o",
            "  o...oo#########oo....o..ooo........#ssss##.........o",
            "  o..oo###uuuuu###oo..................###.....#####..o",
            " o...o####uuuuu####o......................######ccc##.o",
            " o..o#####uuuuu#####o.................#########cCCCc#.o",
            " o..o#####uuuuu#####o.............######bbb###ccCcccc#o",
            "o..o##llll+++++rrrr##o..........#######bBBbb##ccCcccc#.o",
            "o..o##llll+++++rrrr##o........##aaa###bbBbBbb#ccCcccc#.o",
            "o..o##llll+++++rrrr##o........#aAAAa##bbBBbbb##cCCCc#..o",
            "o..o##llll+++++rrrr##o.......#aaAaAaa#bbBbBbb###ccc##..o",
            "o..o##llll+++++rrrr##o.......#aaAAAaa##bBBbb#######....o",
            "o...o#####ddddd#####o........#aaAaAaa###bbb#####.......o",
            "o...o#####ddddd#####o.........#aAaAa########...........o",
            " o...o####ddddd####o..........##aaa#####..............o",
            " o...oo###ddddd###oo...ooooooooo####..................o",
            "  o...oo#########oo.ooo          ooo.................o",
            "   o....oo#####oo.oo                oo..............o",
            "    o.....ooooo..o                    o............o",
            "     o..........o                      o..........o",
            "      oo......oo                        oo......oo",
            "        oooooo                            oooooo",
    };
    public static final int WIDTH = 56;
    public static final int HEIGHT = ROWS.length;

    /** Draw at the supplied top left. Ignore press edges and the combined jump bit. */
    public static void draw(PixelFont font, int x, int y, PlayerInputState pad) {
        int held = (pad.heldMask() & 0x0f) | InputActionMasks.toMegaDriveButtonBits(pad.actionHeldMask())
                | (pad.startHeld() ? 0x80 : 0);
        for (int row = 0; row < HEIGHT; row++) {
            String line = ROWS[row];
            for (int start = 0, end; start < line.length(); start = end) {
                char pixel = line.charAt(start);
                end = start + 1;
                while (end < line.length() && line.charAt(end) == pixel) end++;
                if (pixel != ' ') MenuChrome.fill(font, x + start, y + row, end - start, 1, colour(pixel, held));
            }
        }
    }

    private static float[] colour(char pixel, int held) {
        return switch (pixel) {
            case '.' -> SHELL;
            case 'o' -> RIM;
            case 'O' -> MenuChrome.DIM;
            case '#' -> MenuChrome.INK;
            case '+' -> RELEASED;
            default -> {
                // Mega Drive held byte, low to high: up, down, left, right, B, C, A, Start.
                int bit = "udlrbcas".indexOf(Character.toLowerCase(pixel));
                boolean on = (held & (1 << bit)) != 0;
                if (Character.isUpperCase(pixel)) yield on ? MenuChrome.INK : MenuChrome.MUTED;
                yield on ? MenuChrome.GOLD : RELEASED;
            }
        };
    }
}
