package tractor;

import com.openggf.mods.scene.SceneImage;
import com.openggf.mods.scene.SceneSprite;

import java.util.Arrays;

/** The workshop's one 15-colour line. Coordinates are relative to the centre. */
final class Pixels {
    static final int INK = 0xff100e26, TYRE = 0xff35354d, STEEL = 0xff777995, SILVER = 0xffb8d5dc,
            WHITE = 0xfffffcef, WINE = 0xff881941, RED = 0xffee303e, ORANGE = 0xffff852f,
            GOLD = 0xffffdf45, PEACH = 0xffffba86, GREEN = 0xff5ad653, CYAN = 0xff3ee2ee,
            NAVY = 0xff191f72, BLUE = 0xff1449ce, SKY = 0xff379bff;
    private final int size, mid;
    private final int[] data;

    Pixels(int size) {
        this.size = size;
        mid = size / 2;
        data = new int[size * size];
    }

    void clear() { Arrays.fill(data, 0); }
    SceneSprite sprite() { return new SceneSprite(new SceneImage(size, size, data), mid, mid); }
    SceneSprite sprite(int width, int height) {
        return crop(0, 0, width, height);
    }
    SceneSprite crop(int x, int y, int width, int height) {
        int[] cropped = new int[width * height];
        for (int i = 0; i < height; i++) {
            System.arraycopy(data, (mid + y - height / 2 + i) * size + mid + x - width / 2, cropped, width * i, width);
        }
        return new SceneSprite(new SceneImage(width, height, cropped), width / 2, height / 2);
    }
    void pixel(int x, int y, int colour) {
        if (x >= -mid && x < mid && y >= -mid && y < mid) data[(y + mid) * size + x + mid] = colour;
    }

    void rect(int x, int y, int w, int h, int colour) {
        for (int j = 0; j < h; j++) for (int i = 0; i < w; i++) pixel(x + i, y + j, colour);
    }

    void disc(int x, int y, int radius, int colour) {
        for (int j = -radius; j <= radius; j++) {
            int half = (int) Math.sqrt(radius * radius + radius / 2 - j * j);
            rect(x - half, y + j, 2 * half + 1, 1, colour);
        }
    }

    void line(int x, int y, int ex, int ey, int colour) {
        int steps = Math.max(Math.abs(ex - x), Math.abs(ey - y));
        if (steps == 0) pixel(x, y, colour);
        for (int i = 0; i <= steps && steps > 0; i++) {
            pixel(x + Math.round((ex - x) * i / (float) steps),
                    y + Math.round((ey - y) * i / (float) steps), colour);
        }
    }

    void stamp(int x, int y, String... rows) {
        for (int j = 0; j < rows.length; j++) {
            String row = rows[j];
            for (int i = 0; i < row.length(); i++) {
                int c = switch (row.charAt(i)) {
                    case '#' -> INK;
                    case 'd' -> TYRE;
                    case 's' -> STEEL;
                    case 'l' -> SILVER;
                    case 'w' -> WHITE;
                    case 'b' -> WINE;
                    case 'r' -> RED;
                    case 'o' -> ORANGE;
                    case 'y' -> GOLD;
                    case 'p' -> PEACH;
                    case 'g' -> GREEN;
                    case 'c' -> CYAN;
                    case 'n' -> NAVY;
                    case 'u' -> BLUE;
                    case 'a' -> SKY;
                    case '.' -> 0;
                    default -> throw new IllegalArgumentException(row);
                };
                if (c != 0) pixel(x + i, y + j, c);
            }
        }
    }

    /** Inverse nearest-pixel rotation about the native centre. Mirror facing in local
     * coordinates and gravity in screen coordinates. Both tyres end at the floor radius. */
    void turnInto(SceneImage image, int[] out, int angle, boolean left, boolean inverted, int radius) {
        double radians = angle * (Math.PI / 128);
        int cos = (int) Math.round(Math.cos(radians) * 4096);
        int sin = (int) Math.round(Math.sin(radians) * 4096);
        int at = 0;
        for (int y = -mid; y < mid; y++) {
            int dy = inverted ? -1 - y : y;
            int xx = (-mid * cos + dy * sin) + 2048;
            int yy = (mid * sin + dy * cos) + 2048;
            for (int x = -mid; x < mid; x++, xx += cos, yy -= sin) {
                int sx = xx >> 12, sy = (yy >> 12) + 19 - radius;
                if (left) sx = -1 - sx;
                out[at++] = sx >= -mid && sx < mid && sy >= -mid && sy < mid
                        ? data[(sy + mid) * size + sx + mid] : 0;
            }
        }
        image.update(out);
    }

    /** Reserve the last three cab colours for the donor's blue ramp. Otherwise the
     * muted periwinkle highlights in the first game and CD turn into grey metal. */
    static int[] cabPalette(int[] sonic) {
        int[] line = {INK, TYRE, STEEL, SILVER, WHITE, WINE, RED, ORANGE, GOLD, PEACH, GREEN, CYAN, NAVY, BLUE, SKY};
        int[] blues = Arrays.stream(sonic)
                .filter(c -> (c & 255) - Math.max(c >> 16 & 255, c >> 8 & 255) > 80).sorted().toArray();
        if (blues.length >= 3) {
            line[12] = blues[0];
            line[13] = blues[1];
            line[14] = blues[blues.length - 1];
        }
        return line;
    }

    record Rider(SceneSprite normal, SceneSprite powered) {
        SceneSprite pose(boolean transformed) { return transformed ? powered : normal; }
    }

    /** Adapt a supplied stock frame to the workshop palette once, keeping its native origin. */
    static Rider driver(SceneSprite frame, int[] palette) {
        int[] pixels = frame.image().pixels();
        for (int i = 0; i < pixels.length; i++) {
            int c = pixels[i];
            if ((c >>> 24) == 0) continue;
            int best = Integer.MAX_VALUE;
            for (int p : palette) {
                int r = ((p >> 16) & 255) - ((c >> 16) & 255);
                int g = ((p >> 8) & 255) - ((c >> 8) & 255);
                int b = (p & 255) - (c & 255);
                int distance = r * r + g * g + b * b;
                if (distance < best) {
                    best = distance;
                    pixels[i] = p;
                }
            }
        }
        var normal = new SceneSprite(new SceneImage(frame.width(), frame.height(), pixels),
                frame.originX(), frame.originY());
        // Only swap the quill ramp. The cab and its blue accessories keep their paint.
        for (int i = 0; i < pixels.length; i++) {
            if (pixels[i] == palette[12]) pixels[i] = ORANGE;
            else if (pixels[i] == palette[13]) pixels[i] = GOLD;
            else if (pixels[i] == palette[14]) pixels[i] = WHITE;
        }
        return new Rider(normal, new SceneSprite(new SceneImage(frame.width(), frame.height(), pixels),
                frame.originX(), frame.originY()));
    }

    void ride(SceneSprite driver, int x, int y) {
        for (int j = 0; j < driver.height() && j - driver.originY() <= 4; j++) {
            for (int i = 0; i < driver.width(); i++) {
                int c = driver.image().pixel(i, j);
                if ((c >>> 24) != 0) pixel(x + i - driver.originX(), y + j - driver.originY(), c);
            }
        }
    }
}
