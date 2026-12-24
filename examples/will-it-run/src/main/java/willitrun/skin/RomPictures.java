// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.skin;

import java.util.List;

/** Pictures decoded from the player's own Sonic ROMs. Every method returns null when that ROM or picture is missing. */
public interface RomPictures {
    /** Supplied games: "s1", "s2", "s3k". */
    List<String> games();
    /** One frame of a sprite from the host's catalogue. */
    Pic sprite(String game, String key, int frame);
    /** One terrain block of an act 1 (zone ids as in the game's zone list). */
    Pic block(String game, int zone, int block);
    /** The zone's background plane. */
    Pic backdrop(String game, int zone);
}
