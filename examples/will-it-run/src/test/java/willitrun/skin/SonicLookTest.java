// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.skin;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import willitrun.api.AudioOut;
import willitrun.core.Fixed;
import willitrun.core.Screen;
import willitrun.game.DoomApp;
import willitrun.game.Runs;
import willitrun.game.StateDump;
import willitrun.info.Music;
import willitrun.world.Defs;

/** The Sonic look must change what is seen and heard, and nothing else. Made-up pictures stand in for the ROMs'. */
class SonicLookTest {
    /** Every sprite is a striped disc and every block a chequered square, in colours that depend on the name. */
    private static final class FakePictures implements RomPictures {
        private final List<String> games;
        FakePictures(String... games) { this.games = List.of(games); }
        @Override public List<String> games() { return games; }
        @Override public Pic sprite(String game, String key, int frame) {
            if (!games.contains(game)) return null;
            int size = 24 + (key.hashCode() & 7), hue = (game + key).hashCode() * 31 + frame * 0x101010;
            int[] argb = new int[size * size];
            for (int y = 0; y < size; y++)
                for (int x = 0; x < size; x++)
                    if (Math.hypot(x - size / 2.0, y - size / 2.0) < size / 2.0) argb[y * size + x] = 0xff000000 | (y / 4 % 2 == 0 ? hue : hue >> 1 & 0x7f7f7f);
            return new Pic(size, size, size / 2, size / 2, argb);
        }
        @Override public Pic block(String game, int zone, int block) { return square(256, zone * 1000 + block); }
        @Override public Pic backdrop(String game, int zone) { return square(512, zone); }
        private static Pic square(int size, int seed) {
            int[] argb = new int[size * size];
            for (int i = 0; i < argb.length; i++) argb[i] = 0xff000000 | (i / size / 16 + i % size / 16) % 2 * 0x606060 + (seed * 0x9E3779 & 0x7f7f7f);
            return new Pic(size, size, 0, 0, argb);
        }
    }

    /** What the speakers play: one song at a time, whichever side started it. */
    private static final class FakeSounds implements RomSounds, AudioOut {
        final List<Integer> effects = new ArrayList<>();
        String song;
        @Override public Voice play(int sampleRate, short[] mono, float volume, float pan) { return null; }
        @Override public void song(Map<String, byte[]> smpsPackage) { song = "Doom's"; }
        @Override public void stopSong() { song = null; }
        int volume;
        @Override public void songVolume(int percent) { volume = percent; }
        @Override public void effect(String game, int id) { effects.add(id); }
        @Override public void sample(int sampleRate, short[] mono, float volume) { }
        @Override public boolean song(String game, int id) {
            song = game + ":" + Integer.toHexString(id);
            return true;
        }
    }

    private static DoomApp app(RomPictures pictures, FakeSounds sounds) {
        DoomApp app = Runs.app(Runs.wad(), new Runs.MemoryStore(), sounds == null ? new FakeSounds() : sounds);
        app.doom().options.smooth = false;
        if (pictures != null) SonicLook.install(app.doom(), pictures, sounds);
        return app;
    }

    private static byte[] picture(DoomApp app) {
        Screen screen = new Screen(400, 224);
        app.draw(screen, Fixed.FRACUNIT);
        return screen.pixels.clone();
    }

    @ParameterizedTest @ValueSource(strings = {"s1", "s2", "s3k"})
    void aDemoPlaysTheSameWhateverItLooksLike(String game) {
        DoomApp plain = app(null, null), sonic = app(new FakePictures(game), new FakeSounds());
        for (DoomApp app : List.of(plain, sonic)) app.doom().control.playDemo("DEMO1");
        int tics = 0;
        do {
            plain.tic();
            sonic.tic();
            if (tics % 97 == 0) {
                // Drawing can start a melt, which holds the game up: both have to be drawn.
                picture(plain);
                picture(sonic);
                sonic.doom().options.sonic = tics / 97 % 5 != 4;
            }
            assertEquals(StateDump.line(plain.doom()), StateDump.line(sonic.doom()), "tic " + tics);
            tics++;
        } while (plain.doom().game.demoPlayback);
        assertTrue(tics > 1000);
    }

    @Test void changingTheLookKeepsAPausedLevelSilent() {
        FakeSounds sounds = new FakeSounds();
        byte[] empty = {'I', 'W', 'A', 'D', 0, 0, 0, 0, 12, 0, 0, 0};
        var doom = new willitrun.Doom(empty, Runs.resource("tables.bin"), Runs.resource("info.bin"), null);
        doom.game.episode = doom.game.map = 1;
        doom.sound = new willitrun.sound.DoomSound(doom, sounds);
        doom.options.sonic = true;
        SonicLook.install(doom, new FakePictures("s2"), sounds);
        doom.sound.levelStarted();
        doom.game.paused = true;
        doom.sound.pause();
        for (boolean sonic : new boolean[] {false, true}) {
            doom.options.sonic = sonic;
            doom.sound.update(null);
            assertEquals(0, sounds.volume);
        }
        doom.game.paused = false;
        doom.sound.resume();
        assertTrue(sounds.volume > 0);
    }

    @Test void takingTheLookOffBringsDoomBackExactly() {
        FakeSounds sounds = new FakeSounds();
        DoomApp plain = app(null, null), sonic = app(new FakePictures("s1", "s2", "s3k"), sounds);
        for (DoomApp app : List.of(plain, sonic)) app.doom().control.newGame(2, 1, 1);
        for (int i = 0; i < 80; i++) {
            plain.tic();
            sonic.tic();
            // The melt has to run its course on both.
            picture(plain);
            picture(sonic);
        }
        assertNotNull(sonic.doom().wad.skin());
        assertEquals("s1:81", sounds.song);
        assertFalse(java.util.Arrays.equals(picture(plain), picture(sonic)));
        sonic.doom().options.sonic = false;
        sonic.doom().game.console().message = plain.doom().game.console().message = "";
        plain.tic();
        sonic.tic();
        assertNull(sonic.doom().wad.skin());
        assertEquals("Doom's", sounds.song);
        assertArrayEquals(picture(plain), picture(sonic));
        assertArrayEquals(plain.doom().video.argb(0, 0), sonic.doom().video.argb(0, 0));
        sonic.doom().options.sonic = true;
        sonic.tic();
        assertNotNull(sonic.doom().wad.skin());
        assertEquals("s1:81", sounds.song);
    }

    @Test void everyPictureOfTheWadHasAValidStandIn() {
        DoomApp app = app(new FakePictures("s2"), new FakeSounds());
        app.doom().control.newGame(2, 1, 1);
        app.tic();
        var wad = app.doom().wad;
        for (String lump : List.of("THINGS", "LINEDEFS", "BLOCKMAP", "PNAMES", "TEXTURE1", "DEMO1", "GENMIDI"))
            assertNull(wad.skin().lump(wad.num(lump)), lump);
        for (int i = 0; i < wad.count(); i++) {
            byte[] changed = wad.skin().lump(i);
            if (changed != null && !DoomPicture.valid(changed))
                assertTrue(List.of("PLAYPAL", "COLORMAP").contains(wad.name(i)) || changed.length >= 4096, wad.name(i));
        }
    }

    @Test void sonicGetsDirtierAsHealthRunsOut() {
        DoomApp app = app(new FakePictures("s2"), new FakeSounds());
        app.doom().control.newGame(2, 1, 1);
        for (int i = 0; i < 80; i++) {
            app.tic();
            picture(app);
        }
        var player = app.doom().game.console();
        var wad = app.doom().wad;
        byte[] cleanFace = wad.skin().lump(wad.num("STFST01")), cleanView = picture(app);
        int face = 0, view = 0;
        for (int pain = 1; pain <= 3; pain++) {
            int dirtyFace = differences(cleanFace, wad.skin().lump(wad.num("STFST" + pain + "1")), cleanFace.length);
            player.health = 100 - 21 * pain;
            int dirtyView = differences(cleanView, picture(app), 400 * 192);
            assertTrue(dirtyFace > face && dirtyView > view, pain + ": " + dirtyFace + " after " + face + ", " + dirtyView + " after " + view);
            face = dirtyFace;
            view = dirtyView;
        }
        player.health = 100;
        assertArrayEquals(cleanView, picture(app));
        // At the end every face is the hurt pose, also the fierce one that a fight shows all the time.
        assertFalse(java.util.Arrays.equals(wad.skin().lump(wad.num("STFST30")), wad.skin().lump(wad.num("STFST40"))));
        assertArrayEquals(wad.skin().lump(wad.num("STFST40")), wad.skin().lump(wad.num("STFKILL4")));
        // Like every picture, a face is made only once.
        assertSame(wad.skin().lump(wad.num("STFST40")), wad.skin().lump(wad.num("STFST40")));
    }

    /** The dead marines the first maps are strewn with: a fallen Egg Robo, and with no picture of one, nothing. */
    @Test void noSonicLiesOnTheFloor() {
        for (String game : List.of("s1", "s2", "s3k")) {
            Cast cast = new Cast(new Props(new FakePictures(game)));
            Pic whole = cast.sprite("PLAYN0").pic(), mess = cast.sprite("PLAYW0").pic();
            assertEquals(game.equals("s3k"), whole.width() > 1, game);
            assertEquals(1, mess.width() * mess.height(), game);
            assertFalse(Pic.opaque(mess.argb()[0]), game);
        }
    }

    private static int differences(byte[] a, byte[] b, int among) {
        int count = 0;
        for (int i = 0; i < among; i++) if (a[i] != b[i]) count++;
        return count;
    }

    @Test void withoutARomThereIsNoLookAndNoSwitch() {
        DoomApp app = app(new FakePictures(), new FakeSounds());
        app.doom().control.newGame(2, 1, 1);
        app.tic();
        assertEquals(Defs.GS_LEVEL, app.doom().game.state);
        assertNull(app.doom().wad.skin());
        assertFalse(app.doom().options.sonicOffered);
    }

    /** The recording goes through a real 4-bit decoder: loud at once, gone in half a second, then the pump. */
    @Test void theShotgunIsABurstOfDpcmNoise() {
        short[] shot = new Shotgun().samples();
        double[] loud = new double[7];
        for (int i = 0; i < shot.length; i++) loud[Math.min(6, i * 10 / Shotgun.RATE)] += Math.abs(shot[i]) / (Shotgun.RATE / 10.0);
        String heard = java.util.Arrays.toString(loud);
        assertTrue(loud[0] > 10_000 && loud[1] < loud[0] && loud[3] < loud[0] / 4 && loud[4] > loud[3] / 2, heard);
        assertArrayEquals(new Shotgun().recording(), new Shotgun().recording());
        assertTrue(Math.abs(shot[shot.length - 1]) < 1000, "ends without a click");
    }

    @Test void everyZoneSongAndPieceIsWellFormed() {
        RomPictures all = new FakePictures("s1", "s2", "s3k");
        Props props = new Props(all);
        for (Zone zone : Zone.all()) {
            for (Pic pic : new Scenery(all, props, zone).pictures()) for (int c : pic.argb()) assertTrue(Pic.opaque(c), zone.name());
            Pic sky = zone.cut(all, zone.sky());
            assertTrue(sky.height() == 128 && sky.width() <= 1024 && Integer.bitCount(sky.width()) == 1, zone.name());
        }
    }

    @Test void aFinalPostNeedsALengthByteUnlessItTerminatesTheColumn() {
        byte[] picture = {1,0,1,0,0,0,0,0,12,0,0,0,0};
        assertFalse(DoomPicture.valid(picture));
        picture[12] = -1;
        assertTrue(DoomPicture.valid(picture));
    }

    @Test void bothVariantsOfALockedDoorShowTheSameKey() {
        var pictures = new FakePictures("s1");
        var scenery = new Scenery(pictures, new Props(pictures), Zone.all().getFirst());
        int[] ordinary = scenery.wall("DOOR1", 128, 128).argb();
        for (String name : List.of("DOORBLU", "DOORRED", "DOORYEL")) {
            int[] expected = scenery.wall(name, 128, 128).argb();
            assertFalse(java.util.Arrays.equals(ordinary, expected));
            assertArrayEquals(expected, scenery.wall(name + "2", 128, 128).argb());
        }
    }

    @Test void levelMusicCheatsDoNotPlayTheCredits() {
        var sounds = new FakeSounds();
        var app = app(new FakePictures("s1"), sounds);
        app.doom().options.sonic = true;
        app.doom().control.newGame(2, 1, 1);
        app.tic();
        app.doom().sound.music(Music.mus_e1m2, true);
        assertEquals("Doom's", sounds.song);
        for (int cue : new int[]{Music.mus_victor, Music.mus_read_m, Music.mus_bunny, Music.mus_evil}) {
            app.doom().sound.music(cue, true);
            assertEquals("s1:91", sounds.song);
        }
    }
}
