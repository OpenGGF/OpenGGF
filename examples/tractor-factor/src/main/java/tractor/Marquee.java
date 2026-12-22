package tractor;

import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneDraw;
import com.openggf.mods.scene.SceneSprite;

import static tractor.Pixels.*;

/** A chunky, two-deck enamel badge. Eight-bit rows describe our own italic display lettering. */
final class Marquee {
    private final SceneSprite badge;
    private final SceneSprite glint;

    Marquee() {
        var p = new Pixels(320);
        // One rear tyre, with a pair of speed stripes behind the type.
        for (int side : new int[]{-1, 1}) {
            for (int i = 0; i < 3; i++) {
                for (int v = 0; v < 12; v++) {
                    int end = 151 - v - 13 * i;
                    int y = -23 + i * 14 + v;
                    int x = side > 0 ? 22 : -end;
                    p.rect(x, y, end - 21, 1, INK);
                    if (v > 0 && v < 10) p.rect(x + 2, y, end - 25, 1,
                            v == 1 ? WHITE : v == 2 ? GOLD : v < 7 ? RED : WINE);
                }
            }
        }
        p.disc(0, 0, 47, INK);
        p.disc(0, -1, 44, TYRE);
        for (int i = 0; i < 36; i++) {
            double a = i * Math.PI / 18;
            int x = (int) Math.round(44 * Math.cos(a)), y = (int) Math.round(44 * Math.sin(a));
            p.disc(x, y, 4, INK);
            p.line(x - 2, y - 2, x + 1, y - 2, STEEL);
        }
        p.disc(0, 0, 39, INK);
        p.disc(0, 0, 37, ORANGE);
        p.disc(0, -1, 35, GOLD);
        p.disc(0, -1, 32, WINE);
        p.disc(0, 0, 28, RED);
        word(p, "TRACTOR", -32, 3, false);
        word(p, "FACTOR", 0, 4, true);
        badge = p.sprite(312, 100);
        var s = new Pixels(22);
        s.stamp(-7, -7, ".......w.......", ".......w.......", ".......w.......",
                ".......w.......", "......www......", "......www......", "....wwwwwww....",
                "wwwwwwwwwwwwwww", "....wwwwwww....", "......www......", "......www......",
                ".......w.......", ".......w.......", ".......w.......", ".......w.......");
        glint = s.sprite();
    }

    void draw(SceneCanvas c, int tick) {
        int mid = c.width() / 2;
        int drop = Math.max(0, 21 - tick);
        int y = 54 - drop * drop / 3 + (tick > 21 && tick < 34 ? (int) (4 * Math.sin((tick - 21) * .5)) : 0);
        c.draw(badge, mid, y, SceneDraw.plain());
        int shine = tick % 240 - 46;
        if (shine >= 0 && shine < 39) {
            int x = mid - 152 + shine * 8;
            c.clip(x, 0, 13, 110);
            c.draw(badge, mid, y, SceneDraw.plain().withFlash(0x65fffde1));
            c.unclip();
        }
        for (int i = 0; i < 3; i++) {
            int t = (tick + 130 - 32 * i) % 180;
            int size = t < 10 ? t : 20 - t;
            if (size > 0) c.draw(glint, mid + (i == 0 ? -82 : i == 1 ? 64 : 112),
                    y + (i == 0 ? -33 : i == 1 ? 0 : -20), SceneDraw.plain().withScale(size / 8f));
        }
    }

    private static void word(Pixels p, String label, int top, int scale, boolean icy) {
        int width = (label.length() * 9 - 1) * scale;
        int[] inks = icy
                ? new int[]{WHITE, 0xffabffff, CYAN, 0xff71cfff, SKY, BLUE, NAVY}
                : new int[]{WHITE, 0xfffff891, GOLD, 0xffffb627, ORANGE, 0xffdc3c19, WINE};
        for (int layer = 0; layer < 4; layer++) {
            for (int i = 0; i < label.length(); i++) {
                int[] rows = letter(label.charAt(i));
                for (int j = 0; j < 30; j++) {
                    int row = j / 3;
                    int rowBits = rows[row];
                    for (int k = 0; k < 8; k++) {
                        int bit = 128 >> k;
                        if ((rowBits & bit) == 0) continue;
                        int x = (i * 9 + k) * scale - width / 2 + (29 - j) / 4 - 3;
                        int y = top + j;
                        switch (layer) {
                            case 0 -> p.rect(x - 4, y + 1, scale + 7, 9, INK);
                            case 1 -> p.rect(x - 3, y - 3, scale + 6, 8, NAVY);
                            case 2 -> p.rect(x - 1, y - 1, scale + 2, 5, inks[6]);
                            case 3 -> {
                                int band = j < 3 ? 0 : j < 7 ? 1 : j < 14 ? 2 : j < 17 ? 4 : j < 27 ? 3 : 4;
                                boolean upperEdge = j % 3 < 2 && (row == 0 || (rows[row - 1] & bit) == 0);
                                boolean lowerEdge = j % 3 == 2 && (row == 9 || (rows[row + 1] & bit) == 0);
                                p.rect(x, y, scale, 1, inks[upperEdge ? 0 : lowerEdge ? 5 : band]);
                                if (k == 0 || (rowBits & bit * 2) == 0) p.pixel(x, y, inks[0]);
                                if ((rowBits & (bit >> 1)) == 0) p.pixel(x + scale - 1, y, inks[5]);
                            }
                        }
                    }
                }
            }
        }
    }

    private static int[] letter(char value) {
        return switch (value) {
            case 'T' -> new int[]{255, 255, 255, 60, 60, 60, 60, 60, 60, 60};
            case 'R' -> new int[]{252, 254, 231, 231, 254, 252, 238, 231, 231, 231};
            case 'A' -> new int[]{60, 126, 231, 231, 231, 255, 255, 231, 231, 231};
            case 'C' -> new int[]{62, 127, 231, 224, 224, 224, 224, 231, 127, 62};
            case 'O' -> new int[]{60, 126, 231, 231, 231, 231, 231, 231, 126, 60};
            case 'F' -> new int[]{255, 255, 224, 224, 254, 254, 224, 224, 224, 224};
            default -> throw new IllegalArgumentException("Unknown badge letter");
        };
    }
}
