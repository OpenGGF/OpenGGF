// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.skin;

import java.util.ArrayList;
import java.util.List;
import willitrun.api.Skin;
import willitrun.core.Screen;
import willitrun.core.Wad;
import willitrun.world.Player;

/**
 * One zone's look, drawn from the player's Sonic ROMs: badniks for monsters, rings and monitors for pickups, the zone's
 * terrain for walls and floors, and Sonic himself in front of the camera. Whatever it has no picture for keeps the
 * WAD's, in the nearest colours this look has.
 */
public final class SonicSkin implements Skin {
    private static final int FLAT = 64 * 64;
    private static final byte[] NONE = {};
    private static final List<String> SCREENS = List.of("ST", "M_", "WI", "AMMNUM", "BRDR", "HELP", "CREDIT", "TITLEPIC",
            "VICTORY2", "ENDPIC", "PFUB", "END", "INTERPIC", "BOSSBACK", "CWILV", "BRDR");

    private final Wad wad;
    private final Scenery scenery;
    private final Cast cast;
    private final Colours colours;
    private final Faces faces;
    private final Chaser chaser;
    private final byte[][] made;
    private final int sprites, spritesEnd, flats, flatsEnd, patches, patchesEnd;

    /** @param level counts maps from 0 through the episodes, or through Doom II's 32 */
    public SonicSkin(Wad wad, RomPictures rom, int level) {
        this.wad = wad;
        List<Zone> zones = zones(rom);
        Props props = new Props(rom);
        cast = new Cast(props);
        scenery = new Scenery(rom, props, zones.get(level % zones.size()));
        List<Pic> art = new ArrayList<>(scenery.pictures());
        art.addAll(cast.pictures());
        colours = new Colours(wad.original(wad.num("PLAYPAL")), art);
        faces = new Faces(props);
        chaser = new Chaser(props, colours);
        made = new byte[wad.count()][];
        sprites = section("S_START", "SS_START");
        spritesEnd = section("S_END", "SS_END");
        flats = wad.num("F_START");
        flatsEnd = wad.num("F_END");
        patches = section("P_START", "PP_START");
        patchesEnd = section("P_END", "PP_END");
    }

    private int section(String name, String other) { return wad.check(name) >= 0 ? wad.check(name) : wad.num(other); }

    /** The zones this player's ROMs hold; empty when there is no Sonic ROM and so no Sonic look. */
    public static List<Zone> zones(RomPictures rom) {
        List<String> games = rom.games();
        return Zone.all().stream().filter(z -> games.contains(z.game())).toList();
    }

    public Zone zone() { return scenery.zone; }

    @Override public byte[] lump(int lump) {
        if (made[lump] == null) made[lump] = make(lump);
        return made[lump] == NONE ? null : made[lump];
    }

    private byte[] make(int lump) {
        String name = wad.name(lump);
        if (name.equals("PLAYPAL")) return colours.playpal();
        if (name.equals("COLORMAP")) return colours.colormap();
        byte[] original = wad.original(lump);
        if (lump > sprites && lump < spritesEnd) {
            if (Chaser.weapon(name)) return DoomPicture.encode(Pic.blank(1, 1), 0, 0, colours);
            Cast.Placed p = cast.sprite(name);
            if (p != null) return DoomPicture.encode(p.pic(), p.left(), p.top(), colours);
        } else if (lump > flats && lump < flatsEnd) {
            return original.length < FLAT ? NONE : flat(name, original);
        } else if (lump <= patches || lump >= patchesEnd) {
            if (SCREENS.stream().noneMatch(name::startsWith)) return NONE;
            Cast.Placed face = faces.face(name);
            if (face != null) return DoomPicture.encode(face.pic(), face.left(), face.top(), colours);
        }
        return DoomPicture.valid(original) ? DoomPicture.recolour(original, colours.fromWad) : NONE;
    }

    private byte[] flat(String name, byte[] original) {
        byte[] out = original.clone();
        Pic pic = scenery.flat(name);
        for (int i = 0; i < out.length; i++)
            out[i] = pic != null && i < FLAT ? colours.index(pic.argb()[i]) : colours.fromWad[out[i] & 255];
        return out;
    }

    @Override public Wall wall(String texture, int width, int height) {
        Pic pic = scenery.wall(texture, width, height);
        if (pic == null) return null;
        byte[] columns = new byte[pic.width() * pic.height()];
        for (int x = 0, at = 0; x < pic.width(); x++)
            for (int y = 0; y < pic.height(); y++) columns[at++] = colours.index(pic.argb()[y * pic.width() + x]);
        return new Wall(pic.width(), columns);
    }

    @Override public void overView(Screen to, int left, int top, int width, int height, Player player, int light, int tic) {
        chaser.draw(to, left, top, width, height, player, lump(wad.num("COLORMAP")), light, tic);
    }
}
