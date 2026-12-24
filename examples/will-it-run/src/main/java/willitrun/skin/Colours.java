// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.skin;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * A 256-colour palette for one look. The game draws its map, menus and status bar with fixed colour numbers, so those
 * keep their colours; the rest make room for the ROM art's colours and darker shades of them. The light, tint and
 * night-vision tables are then worked out the way id's own tools made the originals (dcolors.c).
 */
final class Colours {
    private static final int SIZE = 256, LIGHTS = 32, PAGES = 14;
    private final int[] rgb = new int[SIZE];
    private final Map<Integer, Byte> nearest = new HashMap<>();
    /** What each of the WAD's colour numbers becomes. */
    final byte[] fromWad = new byte[SIZE];

    Colours(byte[] playpal, List<Pic> art) {
        int[] wad = new int[SIZE];
        List<Integer> free = new ArrayList<>();
        for (int i = 0; i < SIZE; i++) {
            wad[i] = (playpal[3 * i] & 255) << 16 | (playpal[3 * i + 1] & 255) << 8 | playpal[3 * i + 2] & 255;
            if (fixed(i)) rgb[i] = wad[i];
            else free.add(i);
        }
        List<Integer> wanted = wanted(art);
        for (int i = 0; i < free.size(); i++) rgb[free.get(i)] = i < wanted.size() ? wanted.get(i) : wad[free.get(i)];
        for (int i = 0; i < SIZE; i++) fromWad[i] = fixed(i) ? (byte) i : index(wad[i]);
    }

    /** Colour numbers the map, menus, text and player suits name directly. */
    private static boolean fixed(int i) {
        return i == 0 || i == 4 || i >= 64 && i < 80 || i >= 96 && i < 128 || i >= 176 && i < 192 || i == 209 || i >= 224 && i < 232;
    }

    /** The art's colours, most used first, with half and quarter brightness of each mixed in for the dark. */
    private static List<Integer> wanted(List<Pic> art) {
        Map<Integer, Long> used = new HashMap<>();
        for (Pic pic : art) {
            // Every picture counts the same, or the sky would crowd out the small sprites.
            long share = 1_000_000L / pic.argb().length + 1;
            for (int c : pic.argb()) if (Pic.opaque(c)) used.merge(c & 0xffffff, share, Long::sum);
        }
        Map<Integer, Long> all = new HashMap<>(used);
        used.forEach((c, n) -> {
            all.merge(dim(c, 5), n / 6, Long::sum);
            all.merge(dim(c, 3), n / 8, Long::sum);
        });
        List<Map.Entry<Integer, Long>> order = new ArrayList<>(all.entrySet());
        order.sort((a, b) -> a.getValue().equals(b.getValue()) ? a.getKey() - b.getKey() : Long.compare(b.getValue(), a.getValue()));
        List<Integer> chosen = new ArrayList<>();
        for (Map.Entry<Integer, Long> e : order) {
            int c = e.getKey();
            // Skip a shade that is as good as one already taken.
            if (chosen.stream().noneMatch(have -> distance(have, c) < 700)) chosen.add(c);
        }
        return chosen;
    }

    /** For each number in one palette, the nearest in another. */
    static byte[] between(int[] from, int[] to) {
        byte[] map = new byte[SIZE];
        for (int i = 0; i < SIZE; i++) {
            int best = 0;
            for (int j = 1; j < SIZE; j++) if (distance(from[i], to[j]) < distance(from[i], to[best])) best = j;
            map[i] = (byte) best;
        }
        return map;
    }

    private static int dim(int c, int eighths) {
        return (c >> 16 & 255) * eighths / 8 << 16 | (c >> 8 & 255) * eighths / 8 << 8 | (c & 255) * eighths / 8;
    }

    private static int distance(int a, int b) {
        int red = (a >> 16 & 255) - (b >> 16 & 255), green = (a >> 8 & 255) - (b >> 8 & 255), blue = (a & 255) - (b & 255);
        return 3 * red * red + 5 * green * green + 2 * blue * blue;
    }

    byte index(int argb) {
        return nearest.computeIfAbsent(argb & 0xffffff, c -> {
            int best = 0, error = Integer.MAX_VALUE;
            for (int i = 0; i < SIZE && error > 0; i++) {
                int d = distance(rgb[i], c);
                if (d < error) {
                    error = d;
                    best = i;
                }
            }
            return (byte) best;
        });
    }

    int argb(int index) { return 0xff000000 | rgb[index]; }

    /** COLORMAP: 32 light levels, the negative seen while invulnerable, and black. */
    byte[] colormap() {
        byte[] out = new byte[(LIGHTS + 2) * SIZE];
        for (int i = 0; i < SIZE; i++) {
            int red = rgb[i] >> 16, green = rgb[i] >> 8 & 255, blue = rgb[i] & 255;
            for (int light = 0; light < LIGHTS; light++) {
                int left = LIGHTS - light;
                out[light * SIZE + i] = index((red * left + 16) / LIGHTS << 16 | (green * left + 16) / LIGHTS << 8 | (blue * left + 16) / LIGHTS);
            }
            int grey = 255 - (int) (red * 0.299 + green * 0.587 + blue * 0.144);
            out[LIGHTS * SIZE + i] = index(Math.max(grey, 0) * 0x010101);
        }
        return out;
    }

    /** PLAYPAL: plain, eight steps of red for pain, four of gold for pickups, one of green for the suit. */
    byte[] playpal() {
        byte[] out = new byte[PAGES * 3 * SIZE];
        for (int page = 0; page < PAGES; page++) {
            int step = page == 0 ? 0 : page < 9 ? page : page < 13 ? page - 8 : 1, steps = page < 9 ? 9 : 8;
            int[] target = page < 9 ? new int[] {255, 0, 0} : page < 13 ? new int[] {215, 186, 69} : new int[] {0, 256, 0};
            for (int i = 0; i < 3 * SIZE; i++) {
                int c = rgb[i / 3] >> 16 - 8 * (i % 3) & 255;
                out[page * 3 * SIZE + i] = (byte) (c + (target[i % 3] - c) * step / steps);
            }
        }
        return out;
    }
}
