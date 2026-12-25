// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.skin;

import java.util.HashMap;
import java.util.Map;

/**
 * Builds pictures from ROM sprites named in one line of text: "s3k:monitor:6" is a game, a catalogue key and a frame.
 * "a+b@4,-8" draws b over a, moved by (4, -8); a leading "!" mirrors that one sprite.
 */
final class Props {
    private final RomPictures rom;
    private final Map<String, Pic> made = new HashMap<>();

    Props(RomPictures rom) { this.rom = rom; }

    /** The picture, or null when the player has not supplied that ROM. */
    Pic get(String spec) {
        if (made.containsKey(spec)) return made.get(spec);
        Pic all = null;
        for (String layer : spec.split("\\+")) {
            String[] placed = layer.split("@"), at = placed.length > 1 ? placed[1].split(",") : new String[] {"0", "0"};
            boolean flip = placed[0].startsWith("!");
            String[] s = placed[0].substring(flip ? 1 : 0).split(":");
            Pic one = rom.sprite(s[0], s[1], Integer.parseInt(s[2]));
            if (one == null) {
                all = null;
                break;
            }
            if (flip) one = one.flipped();
            int dx = Integer.parseInt(at[0]), dy = Integer.parseInt(at[1]);
            all = all == null ? Pic.blank(1, 1).with(one, dx, dy) : all.with(one, dx, dy);
        }
        if (all != null) all = all.trimmed();
        made.put(spec, all);
        return all;
    }

    /** The first of several that this player's ROMs can show. */
    Pic first(String... specs) {
        for (String spec : specs) {
            Pic found = get(spec);
            if (found != null) return found;
        }
        return null;
    }

    /** The end-of-act sign without its post: Sonic when passed, Robotnik before. */
    Pic sign(boolean passed) {
        Pic sign = passed ? first("s3k:signs:0", "s1:signpost:4", "s2:signpost:0") : first("s3k:signs:3", "s1:signpost:0", "s2:signpost:2");
        return sign == null ? null : sign.tile(0, 0, sign.width(), Math.min(sign.height(), 32));
    }
}
