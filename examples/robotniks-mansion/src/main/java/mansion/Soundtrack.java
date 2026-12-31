package mansion;

import com.openggf.mods.scene.SceneAudio;

import static mansion.Tug.Phase.*;

/** Starting a driver song rewinds it. Let one chase run across rooms, then
 * use a different phrase when the tune is next needed. */
final class Soundtrack {
    // Each slot is a portable Deck export in the mod manifest. The music
    // room opens with the duet, the tower with the octave reprise.
    private final Tune hall = new Tune(18, 19, 20), chase = new Tune(24, 22, 23),
            kitchen = new Tune(47, 34, 35), dinner = new Tune(25), organ = new Tune(26),
            tower = new Tune(48), supper = new Tune(50);

    private static final class Tune {
        private final int[] songs;
        private int entry;

        Tune(int... songs) { this.songs = songs; }

        int nextSong() {
            int song = songs[entry];
            entry = (entry + 1) % songs.length;
            return song;
        }
    }

    private static final int SETTLE = 16 * 60, FADE = 36, POP_TAIL = 34;
    private Tune track;
    private int quiet, volume = 100, tempo = 100;

    void update(House h, SceneAudio audio) {
        Tug t = h.tug;
        boolean pulling = switch (t.phase) {
            case HIDDEN, PEEK, CAUGHT, ESCAPED -> false;
            case POP -> t.age < POP_TAIL;
            default -> true;
        };
        if (h.playing()) {
            boolean searching = h.page == House.Page.ROOM && track == chase && t.phase == HIDDEN;
            quiet = searching ? quiet + 1 : 0;
        }

        Tune next = switch (h.page) {
            case TITLE, REPLACE, LEAVE -> hall;
            case LAB -> track == supper && h.journal.finished() ? supper : kitchen;
            case PHOTO, POSTCARD, RESULTS, BELL -> supper;
            case STORY -> h.journal.finished() ? supper : h.journal.inLab() ? kitchen : track;
            case EXTRAS, LONG_INTRO -> hall;
            case CABINET, SEEK -> kitchen;
            case SCORE -> h.after.games.won ? supper : hall;
            case DOORS -> h.after.games.finale() ? tower : chase;
            case RUN -> h.place().boss() ? boss(h.place()) : chase;
            case ENCORE -> h.place().boss() ? boss(h.place()) : pulling ? chase : track;
            case ROOM -> room(h, pulling);
            default -> track; // Pause, the book and the map can interrupt any bar.
        };
        // Ease off while searching, without changing the pitch or stopping the drums.
        int pace = 100;
        if (next == chase && !h.playing()) pace = tempo;
        else if (next == chase && !pulling) pace = 80;
        if (tempo != pace) audio.setMusicTempoPercent(tempo = pace);
        if (next != track) {
            quiet = 0;
            track = next;
            audio.playMusic(track.nextSong());
        }

        int target = switch (h.page) {
            case ROOM, ENCORE, RUN -> level(h, pulling);
            case SEEK -> h.after.seek.beat == HideAndSeek.Beat.DARK ? 16 : 78;
            case BREAK, DOORS -> 51;
            case STORY -> h.line == House.Line.INVITATION ? 0 : 62;
            case BELL -> h.chimes.supper() ? 55 : 8;
            case PAUSE, HOW, BOOK, CHALLENGE, FITTINGS, MAP, SAVE_ERROR -> 62;
            default -> 92;
        };
        // Leave room for the shutter and the catch sound without a hard mute.
        if (target != volume) {
            volume += Math.clamp(target - volume, -3, 3);
            audio.setMusicVolumePercent(volume);
        }
    }

    private int level(House h, boolean pulling) {
        Tug t = h.tug;
        if (h.listening()) return 22;
        if (h.arrival.beat == Arrival.Beat.WALK) return 0;
        if (h.arrival.beat == Arrival.Beat.BUILD) return 66;
        if (h.arrival.beat == Arrival.Beat.TOSS) return h.arrival.time < Arrival.RECEIVE ? 15 : 48;
        if (h.arrival.beat == Arrival.Beat.EXIT) return 53;
        if (t.phase == PEEK) return h.place().boss() ? 74 : 48;
        if (t.phase == POP && pulling) {
            // A first-stage catch is a breath in the middle of the march.
            return 94 - t.age * (t.obstacle() ? 1 : 2);
        }
        if (track == chase && !pulling) return quiet > SETTLE - FADE ? 12 : 59;
        return 94;
    }

    private Tune room(House h, boolean pulling) {
        Room room = h.place();
        if (room.boss()) {
            // Both stages are one fight, including the dialogue in between.
            boolean lastPop = h.tug.phase == POP && !pulling && !h.tug.obstacle();
            if (!h.lit() && !lastPop) return boss(room);
            return room == Room.TOWER ? supper : hall;
        }
        if (pulling || track == chase && quiet < SETTLE) return chase;
        return hall;
    }

    private Tune boss(Room room) {
        return switch (room) {
            case DINING -> dinner;
            case MUSIC -> organ;
            case TOWER -> tower;
            default -> throw new IllegalArgumentException(room.name());
        };
    }

    void stop(SceneAudio audio) {
        audio.stopMusic();
        if (tempo != 100) audio.setMusicTempoPercent(100);
        audio.setMusicVolumePercent(100);
    }
}
