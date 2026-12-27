// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.skin;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Chooses a zone's picture for each of Doom's wall textures and flats, by what the original one is for. */
final class Scenery {
    private static final int HIGH = 128, FLAT = 64;
    private final RomPictures rom;
    private final Props props;
    final Zone zone;
    private final Map<String, Pic> cuts = new HashMap<>();

    Scenery(RomPictures rom, Props props, Zone zone) {
        this.rom = rom;
        this.props = props;
        this.zone = zone;
    }

    private Pic cut(String spec) { return cuts.computeIfAbsent(spec, s -> zone.cut(rom, s)); }

    /** Everything the zone can show, for choosing the palette. */
    List<Pic> pictures() {
        List<Pic> all = new ArrayList<>();
        for (String wall : zone.walls()) all.add(cut(wall));
        for (String floor : zone.floors()) all.add(cut(floor));
        for (String other : new String[] {zone.trim(), zone.door(), zone.ceiling(), zone.liquid(), zone.sky()}) all.add(cut(other));
        return all;
    }

    /** A wall {@code width} wide and always 128 high, as the column drawer wants it; null keeps the WAD's. */
    Pic wall(String name, int width, int height) {
        if (seeThrough(name)) return null;
        if (name.startsWith("SKY")) {
            Pic sky = cut(zone.sky());
            return sky.tile(0, 0, sky.width(), HIGH);
        }
        if (name.startsWith("SW1") || name.startsWith("SW2")) return withSwitch(name, width, height);
        if ((name.endsWith("BLU") || name.equals("DOORBLU2")) && name.startsWith("DOOR")) return key(width, "blue");
        if ((name.endsWith("RED") || name.equals("DOORRED2")) && name.startsWith("DOOR")) return key(width, "red");
        if ((name.endsWith("YEL") || name.equals("DOORYEL2")) && name.startsWith("DOOR")) return key(width, "yellow");
        if (starts(name, "STEP", "DOORSTOP", "DOORTRAK", "SUPPORT", "PLAT1", "METAL1")) return cut(zone.trim()).tile(0, 0, width, HIGH);
        if (starts(name, "BIGDOOR", "DOOR", "SPCDOOR", "EXITDOOR", "TEKBRON", "WOODMET", "WOODVERT")) return door(width, height);
        if (starts(name, "LITE")) return light(width);
        return cut(zone.walls()[wallKind(name)]).tile(0, 0, width, HIGH);
    }

    /** Room walls, outdoor and stone walls, and machinery each get their own look, the same one wherever they appear. */
    private static int wallKind(String name) {
        if (starts(name, "COMP", "TEKWALL", "SPACE", "SILVER", "SHAWN", "PIPE", "PLANET", "METAL", "TEKGREN", "CEMENT")) return 3;
        if (starts(name, "BROWN", "BRN", "NUKE", "SLAD", "BRICK", "STONE", "WOOD", "ASH", "ROCK", "BSTONE")) return 1;
        if (starts(name, "GRAY", "ICKWALL", "REDWALL", "MARB", "GST", "SKIN", "SP_", "ZIM", "BIGBRIK", "PANEL")) return 2;
        return 0;
    }

    /** Bars, grilles and railings: the player must still see through them. */
    static boolean seeThrough(String name) { return starts(name, "BRNBIG", "BRNSMAL", "MID", "EXITSIGN", "AASTINKY", "DBRAIN", "FIRE"); }

    private static boolean starts(String name, String... starts) {
        for (String s : starts) if (name.startsWith(s)) return true;
        return false;
    }

    /** A door shows its whole panel once, however tall it is. */
    private Pic door(int width, int height) {
        Pic panel = cut(zone.door());
        int[] out = new int[width * HIGH];
        int across = Math.max(1, Math.round((float) width / HIGH)), one = Math.max(1, width / across);
        for (int y = 0; y < HIGH; y++)
            for (int x = 0; x < width; x++)
                out[y * width + x] = panel.at(x % one * panel.width() / one, Math.min(y, height - 1) * panel.height() / height);
        // A dark frame, so that a door never looks like the wall beside it.
        for (int y = 0; y < height; y++)
            for (int x = 0; x < width; x++)
                if (x < 3 || y < 3 || x >= width - 3 || y >= height - 3 || (width > 64 && Math.abs(2 * x - width + 1) < 4))
                    out[y * width + x] = 0xff000000 | (out[y * width + x] >> 2 & 0x3f3f3f);
        return new Pic(width, HIGH, 0, 0, out);
    }

    /** Upright tubes of light. */
    private Pic light(int width) {
        int[] out = cut(zone.trim()).tile(0, 0, width, HIGH).argb().clone();
        for (int y = 0; y < HIGH; y++)
            for (int x = 0; x < width; x++) {
                int side = Math.abs(x % 16 * 2 - 15);
                if (side < 11) out[y * width + x] = y % 64 < 3 ? 0xff402000 : side < 5 ? 0xffffffff : side < 9 ? 0xffffff80 : 0xffe0a000;
            }
        return new Pic(width, HIGH, 0, 0, out);
    }

    /** A strip of one colour's emeralds beside a door that needs that key. */
    private Pic key(int width, String colour) {
        Pic wall = cut(zone.trim()).tile(0, 0, width, HIGH);
        int c = colour.equals("blue") ? 0x2040ff : colour.equals("red") ? 0xe00000 : 0xffe000;
        int[] out = wall.argb().clone();
        for (int y = 0; y < HIGH; y++)
            for (int x = 0; x < width; x++) {
                int edge = Math.abs(y % 16 - 8) + Math.abs(2 * x - width + 1) / 2;
                if (edge < 7) out[y * width + x] = 0xff000000 | (edge < 3 ? c | 0x606060 : edge < 6 ? c : c >> 1 & 0x7f7f7f);
            }
        return new Pic(width, HIGH, 0, 0, out);
    }

    /** The end-of-act sign is the switch: Robotnik until it is pressed, then Sonic. */
    private Pic withSwitch(String name, int width, int height) {
        Pic wall = cut(zone.walls()[wallKind(name.substring(3))]).tile(0, 0, width, HIGH);
        Pic sign = props.sign(name.startsWith("SW2"));
        if (sign == null) return wall;
        if (sign.width() > width) sign = sign.scaled((double) width / sign.width()).trimmed();
        int x = (width - sign.width()) / 2, y = (height - sign.height()) / 2 + (height >= HIGH ? 8 : 0);
        return new Pic(width, HIGH, 0, 0, wall.with(new Pic(sign.width(), sign.height(), 0, 0, sign.argb()), x, y)
                .tile(0, 0, width, HIGH).argb());
    }

    /** A 64x64 floor or ceiling; null keeps the WAD's. */
    Pic flat(String name) {
        if (name.equals("F_SKY1")) return null;
        if (starts(name, "NUKAGE", "FWATER", "LAVA", "BLOOD", "SLIME0")) return cut(zone.liquid()).tile(0, 0, FLAT, FLAT);
        if (starts(name, "TLITE", "GATE", "FLAT2", "FLAT17", "FLAT22", "CEIL1_2", "CEIL1_3", "CEIL3_4", "CONS1")) return lamp();
        if (starts(name, "CEIL", "COMP", "FLAT18", "FLAT19", "FLAT20", "FLAT23", "DEM1")) return cut(zone.ceiling()).tile(0, 0, FLAT, FLAT);
        boolean second = starts(name, "STEP", "FLAT1", "FLAT5", "FLOOR5", "FLOOR7", "FLOOR1", "FLOOR3");
        return cut(zone.floors()[second ? 1 : 0]).tile(0, 0, FLAT, FLAT);
    }

    /** The ceiling with a round lamp in each quarter. */
    private Pic lamp() {
        int[] out = cut(zone.ceiling()).tile(0, 0, FLAT, FLAT).argb().clone();
        for (int y = 0; y < FLAT; y++)
            for (int x = 0; x < FLAT; x++) {
                int dx = 2 * (x % 32) - 31, dy = 2 * (y % 32) - 31, r = dx * dx + dy * dy;
                if (r < 400) out[y * FLAT + x] = r < 120 ? 0xffffffff : r < 260 ? 0xffffff80 : r < 340 ? 0xffe0a000 : 0xff402000;
            }
        return new Pic(FLAT, FLAT, 0, 0, out);
    }
}
