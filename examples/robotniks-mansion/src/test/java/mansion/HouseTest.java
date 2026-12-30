package mansion;

import com.openggf.mods.scene.SceneAudio;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import static com.openggf.mods.scene.SceneButtons.*;
import static com.openggf.mods.state.ModSaveLoadResult.Status.*;
import static mansion.House.Page.*;
import static org.junit.jupiter.api.Assertions.*;

class HouseTest {
    private final NightWalk p = new NightWalk();

    private static final class Speakers implements SceneAudio {
        final List<Integer> starts = new ArrayList<>();
        int tempo = 100, volume = 100;

        @Override public void playMusic(int id) { starts.add(id); }
        @Override public void setMusicTempoPercent(int percent) { tempo = percent; }
        @Override public void setMusicVolumePercent(int percent) { volume = percent; }
        @Override public void stopMusic() { }
        @Override public void fadeOutMusic() { }
        @Override public void playSfx(int id) { }
    }

    private final Soundtrack score = new Soundtrack();
    private final Speakers audio = new Speakers();

    private void listen() {
        p.record = ignored -> score.update(p.h, audio);
    }

    @Test void steadyTugAndWalkingDoNotAllocatePerTick() {
        var threads = (com.sun.management.ThreadMXBean) java.lang.management.ManagementFactory.getThreadMXBean();
        org.junit.jupiter.api.Assumptions.assumeTrue(threads.isThreadAllocatedMemorySupported());
        if (!threads.isThreadAllocatedMemoryEnabled()) threads.setThreadAllocatedMemoryEnabled(true);
        p.enter();
        long thread = Thread.currentThread().threadId();
        for (int stage = 0; stage < 2; stage++) {
            if (stage == 1) {
                p.walkTo(114);
                p.hold(A, 58);
                p.waitFor(35);
                assertEquals(Tug.Phase.PULL, p.h.tug.phase);
            }
            // Warm both paths. Ignore one-time JIT bookkeeping, never an object per tick.
            long least = Long.MAX_VALUE;
            for (int batch = 0; batch < 5; batch++) {
                long start = threads.getThreadAllocatedBytes(thread);
                for (int i = 0; i < 12000; i++) {
                    int held = (i & 63) < 32 ? LEFT : RIGHT;
                    p.h.step(held, 0, 0);
                    p.h.tip();
                    score.update(p.h, audio);
                }
                least = Math.min(least, threads.getThreadAllocatedBytes(thread) - start);
            }
            assertEquals(0, least, "bytes allocated during steady play");
        }
        assertEquals(Tug.Phase.PULL, p.h.tug.phase);
    }

    @Test void theLivePromptsAloneCanGuideTheFirstCatch() {
        p.enter();
        House h = p.h;
        for (int i = 0; i < 85 && h.journal.step == 0; i++) {
            int dir = Prompt.direction(h.tug);
            int lean = dir < 0 ? LEFT : dir > 0 ? RIGHT : 0;
            var cue = Prompt.cue(h, dir);
            int input = cue == null ? 0 : switch (cue) {
                case HOLD -> A;
                case PULL, BRACE, SWITCH -> lean;
                case TAP -> lean | A;
                case RELEASE, LIFT -> 0;
                default -> fail("Unexpected first lesson prompt " + cue);
            };
            // Deliberately read each instruction for a moment before reacting.
            p.waitFor(cue == Prompt.Cue.RELEASE ? 3 : 0);
            p.hold(input, 12);
        }
        assertEquals(1, h.journal.step);
        assertEquals(3, h.journal.courage);
        p.press(START);
        assertTrue(h.lit());
        p.waitFor(230);
        assertEquals(0, h.props.wind.breath);
        assertEquals(0, h.props.wind.strength);
        for (int i = 0; i < h.props.count; i++) {
            assertFalse(h.props.pieces[i].loose);
            assertEquals(h.props.pieces[i].homeY, h.props.pieces[i].y);
        }
    }

    @Test void clockMailAndDustReactToPlayAndFreezeWithTheRoom() {
        p.enter();
        var props = p.h.props;
        var letter = props.pieces[0];
        int shelf = letter.y;
        p.hold(LEFT, 20);
        p.waitFor(15);
        var trail = props.dust.motes[Dust.FLOATING];
        assertTrue(trail.life > 0, "Dust should linger on the rug after the player stops");
        p.walkTo(144);
        p.hold(A, 64);
        assertTrue(props.wind.strength > 0);
        assertTrue(letter.y < shelf && !letter.loose, "The guest levitates the mail before the first flash");
        p.waitFor(22);
        assertTrue(props.door > 0);
        assertTrue(letter.y < shelf);
        int y = letter.y;
        int x = trail.x;
        p.press(B);
        p.waitFor(100);
        assertEquals(y, letter.y);
        assertEquals(x, trail.x);
        p.press(B);
        p.waitFor(28);
        assertNotEquals(y, letter.y);
        assertNotEquals(x, trail.x);
    }

    @Test void aNightFromTheTitleToTheLastStickerWithOneThumbButton() {
        p.record = ignored -> {
            score.update(p.h, audio);
            if (p.h.tug.phase != Tug.Phase.DODGE) return;
            // The player must see the backswing at 4:3. On touch the
            // D-pad can be on either side of the marked landing strip.
            int left = RoomView.camera(p.h, 320, false);
            int glass = RoomView.camera(p.h, 320, true);
            Volley v = p.h.tug.volley;
            for (int i = 0; i < v.count; i++) {
                Volley.Shot shot = v.shots[i];
                if (!shot.active() || !shot.locked()) continue;
                assertTrue(shot.x - left >= 24 && shot.x - left <= 296);
                assertTrue(shot.target - glass >= 90 && shot.target - glass <= 230);
            }
        };
        p.finishNight();
        // One chase per wing and one song per boss, including multi-stage catches.
        // Each return to the hall, chase or kitchen enters on a different phrase.
        assertEquals(List.of(18, 24, 47, 25,
                             19, 22, 34, 26,
                             20, 23, 35, 48, 50), audio.starts);
        assertEquals(ROOM, p.h.page);
        assertEquals(3, p.h.journal.courage);
        p.press(START);
        p.press(DOWN);
        p.press(DOWN);
        p.press(A);
        assertEquals(BOOK, p.h.page);
        assertEquals(17, p.h.spreads[p.h.cursor]);
        p.press(UP);
        assertEquals(16, p.h.spreads[p.h.cursor]);
        assertEquals(Journal.STICKERS, p.h.journal.collected());
        assertEquals(255, p.h.journal.foil);
        var saved = new House(p.shelf);
        assertTrue(saved.journal.finished());
        assertEquals(Journal.STICKERS, saved.journal.collected());
        assertEquals(0, saved.journal.bolts());
        p.press(B);
        p.press(DOWN);
        p.press(A);
        assertEquals(LAB, p.h.page);
        p.press(DOWN);
        p.press(A);
        assertEquals(STORY, p.h.page);
        p.press(START);
        assertEquals(RESULTS, p.h.page);
        p.press(A);
        assertEquals(PHOTO, p.h.page);
    }

    @Test void searchingSoftensTheSameTuneUntilSonicTakesALongBreak() {
        listen();
        p.enter();
        p.catchOne();
        p.next();
        p.hold(A, 104); // Miss the flash, then have another go.
        p.waitFor(50);
        assertEquals(2, p.h.journal.courage);
        assertTrue(audio.tempo < 100);
        int soft = audio.volume;
        p.press(START);
        p.waitFor(60 * 30);
        p.press(B);
        p.hold(A, 63);
        p.waitFor(50);
        assertEquals(Tug.Phase.PULL, p.h.tug.phase);
        assertEquals(100, audio.tempo);
        assertTrue(audio.volume > soft);
        assertEquals(List.of(18, 24), audio.starts);
        p.waitFor(60 * 40);
        assertEquals(List.of(18, 24, 19), audio.starts);
        assertEquals(100, audio.tempo);
    }

    @Test void aMissedHushAndALateHeaveTeachDifferentRetries() {
        p.shelf.files.put("night.sav", "Mansion/2|gallery|7|0|0|3|1|0");
        p.h = new House(p.shelf);
        p.press(A);
        p.walkTo(164);
        p.hold(A, 66);
        p.hold(LEFT, 170);
        var t = p.h.tug;
        assertEquals(Tug.Phase.SLIP, t.phase);
        assertEquals(House.Tip.STILL, p.h.tip());
        assertNull(Prompt.cue(p.h, Prompt.direction(t)));
        p.waitFor(67);
        assertEquals(Tug.Phase.PULL, t.phase);
        assertNotEquals(House.Tip.STILL, p.h.tip());
        for (int i = 0; t.phase == Tug.Phase.PULL && i < 210; i++) p.hold(LEFT, 1);
        assertEquals(Tug.Phase.SLIP, t.phase);
        p.hold(LEFT, 29);
        assertEquals(Tug.Phase.PULL, t.phase);
        assertEquals(House.Tip.AGAIN, p.h.tip());
    }

    @Test void continueReplaysAnInterruptedEndingAndBackLetsYouReadItAgain() {
        p.shelf.files.put("night.sav", "Mansion/2|tower|17|511|127|2|3|0");
        p.h = new House(p.shelf);
        p.press(START);
        p.reelIn(102);
        assertEquals(STORY, p.h.page);
        p.press(A);
        assertEquals(House.Line.BOAST, p.h.line);
        p.h = new House(p.shelf);
        p.press(A);
        assertEquals(STORY, p.h.page);
        assertEquals(House.Line.DOCTOR, p.h.line);
        p.waitFor(20);
        p.press(A);
        p.waitFor(20);
        p.press(B);
        assertEquals(House.Line.DOCTOR, p.h.line);
        p.press(START);
        assertEquals(RESULTS, p.h.page);
        p.h = new House(p.shelf);
        p.press(A);
        assertEquals(LAB, p.h.page);
        assertEquals(17, p.h.journal.collected());
    }

    @Test void crashDuringPullPreservesTheLastGuestAndRecoverySkipsTheBrokenGeneration() {
        p.enter();
        p.catchOne();
        p.search();
        p.next();
        p.catchOne();
        p.walkTo(265);
        p.hold(A, 60);
        p.waitFor(29);
        assertEquals(Tug.Phase.PULL, p.h.tug.phase);
        p.press(B);
        int age = p.h.tug.age;
        p.waitFor(120);
        assertEquals(age, p.h.tug.age);
        p.h = new House(p.shelf);
        p.press(START);
        assertEquals(ROOM, p.h.page);
        assertEquals(Tug.Phase.HIDDEN, p.h.tug.phase);
        assertEquals(2, p.h.journal.step);
        assertEquals(348, p.h.tug.home);
        assertTrue(p.h.journal.found(Room.HALL));
        p.shelf.files.put("night.sav", "Mansion/1|torn");
        p.h = new House(p.shelf);
        assertEquals(RECOVERED, p.h.status);
        assertEquals(1, p.h.journal.step);
        assertTrue(p.h.journal.found(Room.HALL));
        p.press(A);
        p.catchOne();
        assertEquals(VALID, new House(p.shelf).status);
    }

    @Test void olderReadersNeverEraseNewerProgressAndFailedWritesCanBeRetried() {
        String future = "Mansion/3|" + "some day".repeat(40);
        p.shelf.files.put("night.bak", "Mansion/1|hall|0|0|0|3|0|0");
        p.shelf.files.put("night.sav", future);
        p.h = new House(p.shelf);
        assertEquals(INCOMPATIBLE, p.h.status);
        p.press(A);
        assertEquals(REPLACE, p.h.page);
        p.press(A);
        assertEquals(future, p.shelf.files.get("night.sav"));
        p.press(A);
        p.press(DOWN);
        p.shelf.full = true;
        p.press(A);
        assertEquals(SAVE_ERROR, p.h.page);
        assertEquals(future, p.shelf.files.get("night.sav"));
        p.shelf.full = false;
        p.press(A);
        assertEquals(STORY, p.h.page);
        assertEquals(VALID, new House(p.shelf).status);
        p.press(START);
        p.shelf.full = true;
        p.catchOne();
        assertEquals(SAVE_ERROR, p.h.page);
        p.shelf.full = false;
        p.press(A);
        assertEquals(1, new House(p.shelf).journal.bolts());
    }

    @Test void aStickerRematchCanEarnGoldWithoutMovingThePlayerOrPayingTwice() {
        p.enter();
        p.catchOne(26);
        assertEquals(0, p.h.journal.foil);
        p.next();
        p.hold(A, 63);
        p.waitFor(30);
        assertEquals(Tug.Phase.PULL, p.h.tug.phase);
        int x = p.h.x, age = p.h.tug.age;
        p.press(B);
        p.press(DOWN);
        p.press(DOWN);
        p.press(A);
        assertEquals(BOOK, p.h.page);
        p.press(A);
        assertEquals(ENCORE, p.h.page);
        p.catchOne();
        assertEquals(BOOK, p.h.page);
        assertEquals(1, p.h.journal.foil);
        assertEquals(1, p.h.journal.bolts());
        assertEquals(1, new House(p.shelf).journal.foil);
        p.press(B);
        assertEquals(PAUSE, p.h.page);
        assertEquals(x, p.h.x);
        assertEquals(age, p.h.tug.age);
        assertEquals(Room.CLOAK, p.h.journal.room);
    }

    @Test void aHeldThumbCanOnlyLoseOneRingAndDiagonalsDoNotOpenTheMap() {
        p.enter();
        p.catchOne();
        p.next();
        p.hold(A, 540);
        assertEquals(ROOM, p.h.page);
        assertEquals(2, p.h.journal.courage);
        assertEquals(Tug.Phase.HIDDEN, p.h.tug.phase);
        p.hold(RIGHT | DOWN, 12);
        assertEquals(ROOM, p.h.page);
        p.waitFor(15);
        p.press(DOWN);
        assertEquals(MAP, p.h.page);
    }

    @Test void aRestKeepsGuestsAndInsufficientFundsNeverOpenTheBossDoor() {
        p.enter();
        p.catchOne();
        p.next();
        for (int i = 0; i < 3; i++) {
            p.hold(A, 104);
            p.waitFor(45);
        }
        assertEquals(House.Line.TEA, p.h.line);
        p.press(A);
        assertEquals(LAB, p.h.page);
        assertEquals(3, p.h.journal.courage);
        assertEquals(1, p.h.journal.bolts());
        p.press(DOWN);
        p.press(A);
        assertFalse(p.h.journal.hose());
    }

    @Test void tapsAndTheStartShortcutBothTakeTheFirstGuestToTheWorkshopAndBack() {
        var phone = new MenuLayout(528, true);
        House h = p.h;
        h.tap(phone, 183, 136);
        assertEquals(HOW, h.page);
        p.press(B);
        h.tap(phone, 190, 118);
        p.press(START);
        p.catchOne();
        p.press(START);
        h.tap(phone, 259, 126);
        assertEquals(LAB, h.page);
        p.hold(START, 5);
        p.waitFor(91);
        assertEquals(MAP, h.page);
        p.press(A);
        assertEquals(ROOM, h.page);
        assertEquals(Room.CLOAK, h.place());
        assertTrue(h.x - RoomView.camera(h, 528, true) >= 135);
        assertEquals(91, h.x - RoomView.camera(h, 528, false));
        p.press(START);
        h.tap(phone, 260, 126);
        var small = new MenuLayout(320, true);
        h.tap(small, 160, 191);
        assertEquals(BOOK, h.page);
        h.tap(small, 144, 101);
        assertEquals(6, h.cursor);
        h.tap(small, 116, 101);
        h.tap(small, 238, 90);
        assertEquals(5, h.cursor);
        p.press(B);
        assertEquals(LAB, h.page);
        h.tap(phone, 171, 157);
        assertEquals(MAP, h.page);
        h.tap(phone, 389, 18);
        h.tap(phone, 192, 62);
        assertEquals(Room.GALLERY.ordinal(), h.cursor);
        assertEquals(MAP, h.page);
        assertEquals(House.CLUNK, h.sound);
        h.tap(phone, 139, 18);
        h.tap(phone, 228, 63);
        assertEquals(ROOM, h.page);
        assertEquals(Room.CLOAK, h.place());
        assertEquals(1, h.journal.step);
    }

    @Test void theCardCanPauseOrSkipWithoutStartingACatchOrReplayingAfterTheLid() {
        p.shelf.files.put("night.sav", "Mansion/2|banquet|5|0|0|3|1|0");
        p.h = new House(p.shelf);
        p.press(A);
        House h = p.h;
        assertTrue(h.card > 0);
        int left = h.card;
        p.press(START);
        p.waitFor(80);
        assertEquals(left, h.card);
        p.press(B);
        p.hold(C | RIGHT, 65);
        assertEquals(0, h.card);
        assertTrue(h.inReach());
        assertEquals(Tug.Phase.HIDDEN, h.tug.phase);
        p.waitFor(20);
        p.catchOne();
        assertFalse(h.tug.lid);
        assertEquals(0, h.card);
        assertEquals(6, h.journal.step);
    }

    private void letTheHatFly(int rings) {
        p.shelf.files.put("night.sav", "Mansion/2|cloak|1|0|0|" + rings + "|0|0");
        p.h = new House(p.shelf);
        p.press(A);
        p.hold(A, 66);
        for (int i = 0; i < 200 && !p.h.tug.canHeave(); i++) p.hold(LEFT, 1);
        p.press(LEFT | A);
        for (int i = 0; i < 100 && p.h.tug.phase != Tug.Phase.DODGE; i++) p.waitFor(1);
        assertEquals(Tug.Phase.DODGE, p.h.tug.phase);
    }

    @Test void aMarkedHatLocksOntoTheRugAndAMovingPlayerCanSaveTheLastRing() {
        letTheHatFly(1);
        House h = p.h;
        var shot = h.tug.volley.shots[0];
        p.waitFor(Volley.LIFT);
        int mark = h.x;
        assertEquals(mark, shot.target);
        assertTrue(shot.locked());
        assertTrue(java.util.Arrays.stream(h.props.pieces).anyMatch(piece ->
                piece.kind == RoomProps.Kind.RED_HAT && piece.shot == shot));
        p.press(START);
        p.waitFor(120);
        assertEquals(Volley.LIFT, shot.age);
        p.press(B);
        p.hold(RIGHT, 13);
        assertTrue(h.x > mark + Volley.RADIUS);
        assertEquals(mark, shot.target);
        // Reverse into the marked strip after the red hat has committed.
        for (int i = 0; i < 24 && h.x > mark + 5; i++) p.hold(LEFT, 1);
        assertTrue(Math.abs(h.x - mark) < Volley.RADIUS);
        for (int i = 0; i < Volley.FLIGHT + 6 && !h.tug.volley.loose(); i++) p.waitFor(1);
        assertEquals(House.RING_LOSS, h.sound);
        assertTrue(h.tug.volley.loose());
        assertEquals(House.Tip.RING, h.tip());
        p.waitFor(15);
        for (int i = 0; i < 92 && h.tug.phase == Tug.Phase.DODGE; i++)
            p.hold(h.x < h.tug.volley.ringX ? RIGHT : LEFT, 1);
        assertTrue(h.tug.volley.reclaimed > 0);
        assertEquals(Tug.Phase.PULL, h.tug.phase);
        assertEquals(1, h.tug.hits);
        assertEquals(1, h.journal.courage);
        assertFalse(h.tug.gold);
    }

    @Test void missingAThrownRingCostsOneAndTheLastOneTakesYouToTea() {
        letTheHatFly(3);
        p.waitFor(180);
        assertEquals(Tug.Phase.PULL, p.h.tug.phase);
        assertEquals(2, p.h.journal.courage);
        assertEquals(2, new House(p.shelf).journal.courage);
        letTheHatFly(1);
        p.waitFor(210);
        assertEquals(House.Line.TEA, p.h.line);
        p.press(A);
        assertEquals(LAB, p.h.page);
        assertEquals(3, p.h.journal.courage);
        assertEquals(1, p.h.journal.step);
    }

    @Test void thePreviewSaveKeepsItsFoilAndContinuesThroughTheGallery() {
        p.shelf.files.put("night.sav", "Mansion/1|banquet|7|15|7|3|1|0");
        p.h = new House(p.shelf);
        assertEquals(VALID, p.h.status);
        p.press(START);
        assertEquals(7, p.h.journal.collected());
        assertEquals(1, p.h.journal.bolts());
        assertEquals(7, p.h.journal.foil);
        p.next();
        assertEquals(Room.GALLERY, p.h.journal.room);
        p.catchOne();
        var loaded = new House(p.shelf);
        assertEquals(8, loaded.journal.collected());
        assertEquals(15, loaded.journal.foil);
        assertEquals(2, loaded.journal.bolts());
        assertTrue(p.shelf.files.get("night.sav").startsWith("Mansion/2|"));
    }
}
