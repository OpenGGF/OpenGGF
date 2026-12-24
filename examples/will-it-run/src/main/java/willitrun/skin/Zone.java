// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.skin;

import java.util.ArrayList;
import java.util.List;

/**
 * One zone's scenery as places to cut pictures from: "block:x:y:width:height", with "bg" for the background plane.
 * Pieces were picked by eye for edges that meet when repeated. Zone numbers follow each game's zone list.
 *
 * @param walls   the main wall first, then the ones for other wall textures
 * @param trim    steps and door frames; its top rows show, so grass comes first
 * @param floors  one or two floors
 * @param liquid  stands in for nukage, water and lava
 * @param sky     up to 1024x128 with the horizon near row 100: once round the player
 * @param song    the zone's music id in its own game
 */
public record Zone(String game, int number, String name, String[] walls, String trim, String door, String[] floors,
                   String ceiling, String liquid, String sky, int song) {

    /** In map order. A player with fewer ROMs gets the zones of the ones they have. */
    static List<Zone> all() {
        List<Zone> z = new ArrayList<>();
        z.add(new Zone("s1", 0, "Green Hill", w("14:0:14:256:128", "34:0:130:128:128", "8:128:128:128:128", "30:0:0:256:128"),
                "12:0:196:256:64", "8:128:128:128:128", w("5:0:176:64:64~14:0:16:256:8", "5:0:176:64:64~14:0:20:256:10"),
                "24:80:80:64:48", "bg:0:160:64:64", "bg:0:40:1024:128", 0x81));
        z.add(new Zone("s2", 1, "Chemical Plant", w("2:0:0:128:128", "104:0:0:128:128", "49:0:0:128:128", "110:0:0:128:128"),
                "106:0:64:128:64", "49:0:0:128:128", w("106:0:72:64:32", "110:0:64:128:64"),
                "110:0:64:128:64", "2:24:84:64:12", "bg:0:120:1024:128", 0x8C));
        z.add(new Zone("s3k", 0, "Angel Island", w("21:0:0:128:128", "98:0:0:128:128", "172:0:0:128:128", "135:0:0:128:128"),
                "21:0:8:128:40", "172:0:0:128:128", w("120:0:0:64:64", "66:32:32:64:64"),
                "66:32:32:64:64", "13:32:0:64:64", "bg:0:272:512:128", 0x01));
        z.add(new Zone("s1", 1, "Marble", w("32:0:0:128:128", "59:0:0:256:128", "70:0:64:128:128", "67:0:0:256:128"),
                "70:0:64:128:128", "31:80:48:128:128", w("32:0:0:64:64", "31:80:48:64:64"),
                "59:128:32:64:64", "18:0:0:64:64", "2/bg:0:80:1024:128", 0x83));
        z.add(new Zone("s3k", 1, "Hydrocity", w("67:0:0:128:128", "21:0:0:128:128", "4:0:0:128:128", "233:0:0:128:128"),
                "54:0:0:128:128", "4:0:0:128:128", w("35:0:0:64:64", "67:0:0:128:128"),
                "4:0:0:64:64", "153:0:0:64:64", "bg:0:90:512:128", 0x03));
        z.add(new Zone("s3k", 6, "Launch Base", w("184:0:0:128:128", "132:0:0:128:128", "193:0:0:128:128", "76:0:0:128:128"),
                "184:0:0:128:128", "176:0:0:64:64", w("193:0:0:64:64", "184:32:32:64:64"),
                "184:32:32:64:64", "bg:256:170:64:16", "bg:192:32:1024:128", 0x0D));
        z.add(new Zone("s3k", 9, "Lava Reef", w("34:0:0:128:128", "40:0:0:128:128", "49:0:0:128:128", "81:0:0:128:128"),
                "40:0:0:128:32", "40:0:0:128:32", w("49:0:0:128:128", "34:0:0:64:64"),
                "49:0:0:64:64", "1:0:0:64:64", "bg:0:0:1024:128", 0x13));
        z.add(new Zone("s3k", 11, "Death Egg", w("4:0:0:128:128", "1:0:0:128:128", "30:0:0:128:128", "116:0:0:128:128"),
                "160:0:0:128:32", "142:0:0:128:128", w("30:0:96:64:32", "122:32:32:64:64"),
                "122:32:32:64:64", "253:0:0:64:64", "bg:0:64:256:128", 0x16));
        z.add(new Zone("s2", 3, "Casino Night", w("59:0:0:128:128", "3:0:0:128:128", "33:0:0:128:128", "25:0:0:128:128"),
                "3:0:96:128:32", "25:0:0:128:128", w("22:0:80:64:48", "33:32:0:64:32"),
                "22:0:80:64:48", "165:0:0:64:64", "bg:0:0:1024:128", 0x83));
        z.add(new Zone("s2", 0, "Emerald Hill", w("123:0:0:128:128", "149:0:0:128:128", "141:0:0:128:128", "89:0:0:128:128"),
                "123:0:0:128:40", "141:0:0:128:128", w("254:0:32:64:64", "110:0:0:64:64"),
                "110:0:0:64:64", "38:0:0:64:64", "bg:0:8:1024:128", 0x81));
        z.add(new Zone("s3k", 7, "Mushroom Hill", w("85:0:0:128:128", "43:0:0:128:128", "58:0:0:128:128", "128:0:0:128:128"),
                "169:0:64:128:32", "128:0:0:128:128", w("169:0:66:64:16", "149:0:0:64:64"),
                "149:0:0:64:64", "58:0:0:64:64", "bg:0:330:512:128", 0x0F));
        z.add(new Zone("s1", 5, "Scrap Brain", w("3:0:0:256:128", "7:0:0:256:128", "16:0:0:256:128", "65:0:0:256:128"),
                "3:150:20:64:64", "3:150:20:64:64", w("7:0:0:64:64", "62:0:0:64:64"),
                "7:0:0:64:64", "18:0:0:64:64", "bg:0:60:1024:128", 0x86));
        z.add(new Zone("s3k", 5, "Ice Cap", w("22:0:0:128:128", "2:0:0:128:128", "1:0:0:128:128", "164:0:0:96:128"),
                "22:0:0:128:128", "164:0:0:96:96", w("2:0:32:64:64", "1:0:0:128:128"),
                "2:0:32:64:64", "207:0:0:64:64", "203+204+205+206:0:0:512:128", 0x0B));
        return z;
    }

    private static String[] w(String... cuts) { return cuts; }

    /**
     * Cuts a piece. "a~b" is a in the colours of b; "3/bg" is another zone's background; "1+2" is blocks side by side.
     * Holes are filled with the sky's top colour.
     */
    Pic cut(RomPictures rom, String spec) {
        int recolour = spec.indexOf('~');
        if (recolour > 0) return cut(rom, spec.substring(0, recolour)).inColoursOf(cut(rom, spec.substring(recolour + 1)));
        String[] s = spec.split(":");
        int slash = s[0].indexOf('/'), zone = slash < 0 ? number : Integer.parseInt(s[0].substring(0, slash));
        String source = s[0].substring(slash + 1);
        Pic whole = null;
        for (String block : source.split("\\+")) {
            Pic next = source.equals("bg") ? rom.backdrop(game, zone) : rom.block(game, zone, Integer.parseInt(block));
            if (next == null) throw new IllegalStateException(name + " has no piece " + spec);
            whole = whole == null ? next : whole.with(next, whole.width(), 0);
        }
        Pic piece = whole.tile(Integer.parseInt(s[1]), Integer.parseInt(s[2]), Integer.parseInt(s[3]), Integer.parseInt(s[4]));
        int back = 0xff000000 | rom.backdrop(game, zone).at(0, 0);
        int[] filled = piece.argb().clone();
        for (int i = 0; i < filled.length; i++) if (!Pic.opaque(filled[i])) filled[i] = back;
        return new Pic(piece.width(), piece.height(), 0, 0, filled);
    }
}
