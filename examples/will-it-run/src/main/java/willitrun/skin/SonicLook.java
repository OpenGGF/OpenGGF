// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.skin;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import willitrun.Doom;
import willitrun.api.Renderer;
import willitrun.api.Sound;
import willitrun.core.Screen;
import willitrun.core.Tables;
import willitrun.info.Music;
import willitrun.info.Sfx;
import willitrun.world.Defs;
import willitrun.world.Mobj;
import willitrun.world.Player;
import willitrun.world.Sector;

/**
 * Puts the Sonic look on and takes it off again, while the game runs if need be. It stands in front of the renderer and
 * the sound: a level gets its zone's pictures before it is first drawn, and songs and effects go to the ROM's instead.
 * Title pages, the tally and the finale keep the WAD's own colours. The simulation is never told.
 */
public final class SonicLook implements Renderer, Sound {
    /** Effects have one volume, so distant ones are left out rather than heard as if they were near. */
    private static final int EARSHOT = 800 << 16;
    private static final int APART = 3;

    private final Doom doom;
    private final RomPictures pictures;
    private final RomSounds sounds;
    private final Renderer renderer;
    private final Sound sound;
    private final List<Zone> zones;
    private final Cast cast;
    private final Props props;
    private final Effects effects = new Effects();
    /** The last level's skin; the next level is usually another zone. */
    private SonicSkin skin;
    /** The song asked for last: a Doom song number, or LEVEL for the level's own. */
    private static final int NONE = 0, LEVEL = -1;
    private int song = NONE;
    private boolean loop, on;
    /** The shotgun's own sound, made when it is first fired. */
    private short[] shot;
    private final Map<Integer, Integer> lastPlayed = new HashMap<>();
    private int tic;

    /** Takes over the renderer and sound of a finished game. Does nothing when the player has no Sonic ROM. */
    public static void install(Doom doom, RomPictures pictures, RomSounds sounds) {
        if (Zone.all().stream().noneMatch(z -> pictures.games().contains(z.game()))) return;
        SonicLook look = new SonicLook(doom, pictures, sounds);
        doom.renderer = look;
        doom.sound = look;
        doom.options.sonicOffered = true;
    }

    private SonicLook(Doom doom, RomPictures pictures, RomSounds sounds) {
        this.doom = doom;
        this.pictures = pictures;
        this.sounds = sounds;
        renderer = doom.renderer;
        sound = doom.sound;
        List<String> games = pictures.games();
        zones = Zone.all().stream().filter(z -> games.contains(z.game())).toList();
        props = new Props(pictures);
        cast = new Cast(props);
        on = doom.options.sonic;
    }

    // ---- Pictures

    private Zone zone() {
        int map = doom.game.mode == Defs.COMMERCIAL ? doom.game.map - 1 : (doom.game.episode - 1) * 9 + doom.game.map - 1;
        return zones.get(map % zones.size());
    }

    private void wear(boolean sonic) {
        if (sonic && (skin == null || skin.zone() != zone())) skin = new SonicSkin(doom.wad, props, cast, new Scenery(pictures, props, zone()));
        SonicSkin wanted = sonic ? skin : null;
        if (doom.wad.skin() == wanted) return;
        int[] before = doom.video.argb(0, 0);
        doom.wad.skin(wanted);
        doom.materials.reload();
        doom.video.reload();
        doom.ui.recolour(Colours.between(before, doom.video.argb(0, 0)));
    }

    @Override public void levelLoaded() {
        wear(doom.options.sonic);
        if (doom.options.sonic && !doom.game.demoPlayback) doom.game.console().message = skin.zone().name() + " Zone";
        renderer.levelLoaded();
    }

    @Override public void view(Player player, Screen to, int blocks, int frac) { renderer.view(player, to, blocks, frac); }
    @Override public void border(Screen to, int blocks) { renderer.border(to, blocks); }

    // ---- Songs

    @Override public void levelStarted() {
        song = LEVEL;
        if (!on) sound.levelStarted();
        else {
            sound.quiet();
            romSong();
        }
    }

    @Override public void music(int song, boolean loop) {
        if (this.song == song) return;
        this.song = song;
        this.loop = loop;
        if (on) romSong();
        else sound.music(song, loop);
    }

    /** Plays the ROM's counterpart of the current song, or Doom's when it has none. */
    private void romSong() {
        String from = zone().game();
        // Title, act clear and ending of the game the level comes from.
        int game = from.equals("s1") ? 0 : from.equals("s2") ? 1 : 2;
        int id = switch (song) {
            case LEVEL -> zone().song();
            case Music.mus_intro, Music.mus_introa, Music.mus_dm2ttl -> new int[] {0x8A, 0x96, 0x25}[game];
            case Music.mus_inter, Music.mus_dm2int -> new int[] {0x8E, 0x97, 0x29}[game];
            case Music.mus_victor, Music.mus_read_m, Music.mus_bunny, Music.mus_evil -> new int[] {0x91, 0xBD, 0x33}[game];
            default -> -1;
        };
        // Doom's side has to forget its own song, or it would think that it still plays when it is asked for again.
        sound.stopMusic();
        if (id < 0) { doomSong(); return; }
        if (!sounds.song(from, id)) doomSong();
    }

    private void doomSong() {
        if (song == LEVEL) sound.levelStarted();
        else if (song != NONE) sound.music(song, loop);
    }

    @Override public void stopMusic() {
        song = NONE;
        sound.stopMusic();
    }

    @Override public void quiet() { sound.quiet(); }
    @Override public void pause() { sound.pause(); }
    @Override public void resume() { sound.resume(); }

    // ---- Effects

    @Override public void start(Mobj origin, int sfx) {
        boolean monster = origin != null && origin.player == null;
        if (!on) sound.start(origin, sfx);
        else if (monster) play((sfx == Sfx.sfx_pistol || sfx == Sfx.sfx_shotgn) ? Sfx.sfx_firsht : sfx, origin.x, origin.y);
        else if (sfx == Sfx.sfx_shotgn || sfx == Sfx.sfx_dshtgn) {
            if (shot == null) shot = new Shotgun().samples();
            sounds.sample(Shotgun.RATE, shot, doom.options.sfxVolume / 15f);
        } else {
            Player player = doom.game.console();
            effect(sfx == Sfx.sfx_pistol && player.readyweapon == Defs.WP_CHAINGUN ? Sfx.sfx_chgun : sfx);
        }
    }

    @Override public void start(Sector origin, int sfx) {
        if (!on) sound.start(origin, sfx);
        else play(sfx, origin.soundX, origin.soundY);
    }

    private void play(int sfx, int x, int y) {
        Mobj listener = doom.game.console().mo;
        if (listener == null || Tables.approxDistance(listener.x - x, listener.y - y) <= EARSHOT) effect(sfx);
    }

    private void effect(int sfx) {
        String game = zone().game();
        int id = effects.id(sfx, game);
        if (id == 0 || doom.options.sfxVolume == 0 || tic - lastPlayed.getOrDefault(id, -APART) < APART) return;
        lastPlayed.put(id, tic);
        sounds.effect(game, id);
    }

    @Override public void stop(Object origin) { sound.stop(origin); }

    /** Every tic, after the game's own: follows the menu's switch and the change between levels and other screens. */
    @Override public void update(Mobj listener) {
        tic++;
        boolean sonic = doom.options.sonic;
        if (sonic != on) {
            on = sonic;
            if (on) romSong();
            else doomSong();
            if (doom.game.paused) sound.pause();
        }
        wear(on && doom.game.state == Defs.GS_LEVEL && doom.game.level != null);
        sound.update(listener);
    }
}
