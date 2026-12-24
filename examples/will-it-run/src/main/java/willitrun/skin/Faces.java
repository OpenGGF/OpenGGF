// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.skin;

/** Sonic's head for the status bar, in the moods the marine had. */
final class Faces {
    /** The hole in the bar, from the point faces are placed by. */
    private static final int WIDTH = 34, HEIGHT = 31;
    private final Props props;

    Faces(Props props) { this.props = props; }

    /** The key boxes hold emeralds; null for any other lump. */
    Cast.Placed key(String lump) {
        if (!lump.startsWith("STKEYS")) return null;
        String[] emerald = new String[][] {{"s3k:emeralds:3", "s1:emeralds:2", "s2:starpole:2"}, {"s3k:emeralds:1", "s1:emeralds:5", "s2:starpole:3"},
                {"s3k:emeralds:5", "s1:emeralds:3", "s2:starpole:2"}}[(lump.charAt(6) - '0') % 3];
        Pic pic = props.first(emerald);
        return new Cast.Placed(pic, pic.width() / 2 - 4, pic.height() / 2 - 3);
    }

    /** For a lump such as STFST21: pain 2, looking to the side. Null when the name is no face. */
    Cast.Placed face(String lump) {
        if (!lump.startsWith("STF") || lump.startsWith("STFB")) return null;
        Pic head;
        if (lump.startsWith("STFDEAD")) head = head("s3k:sonic:169", "s2:sonic:87", "s1:sonic:62");
        else if (lump.startsWith("STFGOD")) head = gold(head("s3k:sonic:88", "s2:sonic:1", "s1:sonic:1"));
        else if (lump.startsWith("STFTR")) head = head("!s3k:sonic:87", "!s2:sonic:1", "!s1:sonic:1");
        else if (lump.startsWith("STFTL")) head = head("s3k:sonic:87", "s2:sonic:1", "s1:sonic:1");
        else if (lump.startsWith("STFOUCH")) head = head("s3k:sonic:213", "s2:sonic:78", "s1:sonic:85");
        else if (lump.startsWith("STFEVL") || lump.startsWith("STFKILL")) head = head("s3k:sonic:182", "s2:sonic:5", "s1:sonic:5");
        else if (lump.endsWith("1") || lump.charAt(5) >= '3') head = head("s3k:sonic:88", "s2:sonic:1", "s1:sonic:1");
        else head = head((lump.endsWith("0") ? "" : "!") + "s3k:sonic:87", "s2:sonic:1", "s1:sonic:1");
        return new Cast.Placed(head, -(WIDTH - head.width()) / 2, -(HEIGHT - head.height()));
    }

    /** The top of the figure, filling the hole. */
    private Pic head(String... choices) {
        Pic figure = props.first(choices);
        return figure.tile(0, 0, figure.width(), Math.min(figure.height(), HEIGHT)).trimmed();
    }

    /** Blue turns gold, as it does with seven emeralds. */
    static Pic gold(Pic pic) {
        int[] out = pic.argb().clone();
        for (int i = 0; i < out.length; i++) {
            int red = out[i] >> 16 & 255, green = out[i] >> 8 & 255, blue = out[i] & 255;
            if (Pic.opaque(out[i]) && blue > red + 30 && blue > green) out[i] = 0xff000000 | blue << 16 | blue * 7 / 8 << 8 | Math.max(red, green) / 2;
        }
        return new Pic(pic.width(), pic.height(), pic.originX(), pic.originY(), out);
    }
}
