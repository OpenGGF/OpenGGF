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
        long thread = Thread.currentThread().threadId();
        long arrivalBytes = Long.MAX_VALUE;
        for (int visit = 0; visit < 5; visit++) {
            var walk = new NightWalk();
            walk.press(START);
            walk.waitFor(24);
            walk.press(A);
            long start = threads.getThreadAllocatedBytes(thread);
            for (int tick = 0; tick < 1400 && walk.h.arrival.staged(); tick++) {
                walk.h.step(0, 0, 0);
                walk.h.tip();
                score.update(walk.h, audio);
            }
            arrivalBytes = Math.min(arrivalBytes, threads.getThreadAllocatedBytes(thread) - start);
            assertEquals(Arrival.Beat.FIRST_CATCH, walk.h.arrival.beat);
        }
        assertEquals(0, arrivalBytes, "bytes allocated between the invitation and first catch");
        p.enter();
        for (int stage = 0; stage < 2; stage++) {
            if (stage == 1) {
                p.walkTo(p.h.tug.home - 94);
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

    @Test void hintsWaitForTheMissingActionAndClearWhenItWorks() {
        var hints = new ArrayList<Prompt.Cue>();
        p.record = unused -> {
            Tug t = p.h.tug;
            if (p.h.arrival.beat != Arrival.Beat.FIRST_CATCH || p.h.page != ROOM) return;
            assertNotEquals(Tug.Phase.DODGE, t.phase);
            for (int i = 0; i < p.h.props.count; i++) {
                var piece = p.h.props.pieces[i];
                assertTrue(piece.shot == null && !piece.loose);
            }
            var cue = Prompt.cue(p.h, Prompt.direction(t));
            if (cue != null && (hints.isEmpty() || hints.getLast() != cue)) hints.add(cue);
            if (t.braced()) assertNotEquals(Prompt.Cue.PULL, cue);
            if (t.phase == Tug.Phase.HEAVE || t.phase == Tug.Phase.FLASH) assertNull(cue);
        };
        p.enter(true);
        p.fumble();
        assertEquals(List.of(Prompt.Cue.HOLD, Prompt.Cue.RELEASE, Prompt.Cue.PULL, Prompt.Cue.TAP), hints);
        assertEquals(3, p.h.journal.courage);
        assertEquals(Arrival.Beat.OFF, p.h.arrival.beat);
    }

    @Test void takingAllThreeHitsAndRepeatedlyTappingTooSoonCannotCostTheCatch() {
        p.press(START);
        p.waitFor(30);
        p.press(C);
        p.waitFor(Arrival.WAKE + Volley.FIRST + Volley.LIFT);
        House h = p.h;
        assertEquals(Arrival.Beat.BUILD, h.arrival.beat);
        int age = h.tug.age;
        p.press(START);
        p.waitFor(100);
        assertEquals(age, h.tug.age);
        p.press(B);
        for (int i = 0; h.arrival.beat == Arrival.Beat.BUILD && i < 450; i++) p.hold(DOWN | A, 1);
        assertEquals(Arrival.Beat.TOSS, h.arrival.beat);
        assertEquals(3, h.arrival.knocks);
        assertEquals(3, h.journal.courage);
        p.waitFor(102);
        p.press(A);
        assertNull(Prompt.cue(h, 0));
        p.press(C);
        assertEquals(Prompt.Cue.HOLD, Prompt.cue(h, 0));
        p.catchOne();
        assertEquals(1, h.journal.step());
        assertTrue(h.lit());
        p.waitFor(230);
        assertEquals(0, h.props.wind.breath);
        assertEquals(0, h.props.wind.strength);
        for (int i = 0; i < h.props.count; i++) {
            assertFalse(h.props.pieces[i].loose);
            assertEquals(h.props.pieces[i].homeY, h.props.pieces[i].y);
        }
    }

    @Test void skippingMidThrowAndContinuingTheSameSaveBothStartEquippedWithAClearCarpet() {
        p.press(START);
        p.waitFor(30);
        p.press(A);
        p.waitFor(Arrival.WAKE + Volley.FIRST + Volley.THROW);
        assertTrue(p.h.tug.volley.shots[0].flying());
        p.press(START);
        p.press(DOWN);
        p.press(C);
        assertEquals(Arrival.Beat.FIRST_CATCH, p.h.arrival.beat);
        assertEquals(0, p.h.tug.volley.count);
        for (int i = 0; i < p.h.props.count; i++) assertNull(p.h.props.pieces[i].shot);
        p.hold(A, 40);
        assertEquals(Tug.Phase.PEEK, p.h.tug.phase);
        p.h = new House(p.shelf);
        p.press(START);
        assertEquals(Arrival.Beat.FIRST_CATCH, p.h.arrival.beat);
        p.catchOne();
        assertEquals(1, p.h.journal.step());
    }

    @Test void clockMailAndDustReactToPlayAndFreezeWithTheRoom() {
        p.press(START);
        p.press(START); // direct to the equipped hall, under the clock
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
        int z = trail.z;
        p.press(B);
        p.waitFor(100);
        assertEquals(y, letter.y);
        assertEquals(x, trail.x);
        assertEquals(z, trail.z);
        p.press(B);
        p.waitFor(28);
        assertNotEquals(y, letter.y);
        assertNotEquals(x, trail.x);
        assertNotEquals(z, trail.z);
    }

    @Test void aTurnOfTheLampLeavesItsLightInTheAir() {
        p.press(START);
        p.press(START);
        var h = p.h;
        var air = h.props.dust;
        // Two specks in line with the lamp, one near the viewer and one
        // at the horn's depth. Only the second passes through the cone.
        Dust.Mote near = air.motes[0], middle = air.motes[1];
        int litX = h.x + Light.offset(h) + 58;
        near.x = middle.x = litX * 32;
        near.y = middle.y = (Light.height(h) - 19) * 32;
        near.z = 42 * 32;
        middle.z = 0;
        p.waitFor(1);
        assertEquals(Dust.GOLD, middle.hue);
        assertTrue(near.light < middle.light / 2);
        assertTrue(near.project(near.x, 160) > middle.project(middle.x, 160));
        int light = middle.light;
        p.hold(LEFT, 8);
        assertEquals(-1, h.face);
        assertEquals(0, Light.exposure(h, middle.x >> 5, middle.y >> 5, middle.z >> 5));
        assertEquals(Dust.GOLD, middle.hue);
        assertTrue(middle.light < light && middle.light > light / 2);
        assertTrue(Math.abs((middle.x >> 5) - litX) < 5);
        p.waitFor(65);
        assertTrue(middle.light < light / 2);
    }

    @Test void aNightFromTheTitleToTheLastStickerWithOneThumbButton() {
        p.record = ignored -> {
            score.update(p.h, audio);
            if (p.h.page == ROOM && p.h.journal.step() == 0) {
                assertNull(Prompt.cue(p.h, Prompt.direction(p.h.tug)));
                if (p.h.tug.phase != Tug.Phase.POP && p.h.tug.phase != Tug.Phase.SIP)
                    assertEquals(House.Tip.NONE, p.h.tip());
            }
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
        p.waitFor(16);
        p.press(B);
        assertEquals(LAB, p.h.page);
        p.press(A);
        p.readScene(START);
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
        assertEquals(House.Tip.LISTEN, p.h.tip());
        p.waitFor(p.h.whisper);
        assertEquals(House.Tip.HOLD, p.h.tip());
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
        assertEquals(House.Line.DOCTOR, p.h.line);
        p.waitFor(16);
        p.press(START);
        assertEquals(House.Line.BOAST, p.h.line);
        p.readScene(START);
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
        assertEquals(2, p.h.journal.step());
        assertEquals(348, p.h.tug.home);
        assertTrue(p.h.journal.found(Room.HALL));
        p.shelf.files.put("night.sav", "Mansion/1|torn");
        p.h = new House(p.shelf);
        assertEquals(RECOVERED, p.h.status);
        assertEquals(1, p.h.journal.step());
        assertTrue(p.h.journal.found(Room.HALL));
        p.press(A);
        p.catchOne();
        assertEquals(VALID, new House(p.shelf).status);
    }

    @Test void olderReadersNeverEraseNewerProgressAndFailedWritesCanBeRetried() {
        String future = "Mansion/4|" + "some day".repeat(40);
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
        assertEquals(CHALLENGE, p.h.page);
        p.press(A);
        assertEquals(ENCORE, p.h.page);
        p.catchOne();
        assertEquals(CHALLENGE, p.h.page);
        p.press(B);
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
        h.tap(small, 160, small.lab.y(2));
        assertEquals(BOOK, h.page);
        h.tap(small, 144, 101);
        assertEquals(6, h.cursor);
        h.tap(small, 116, 101);
        h.tap(small, 238, 90);
        assertEquals(5, h.cursor);
        p.press(B);
        assertEquals(LAB, h.page);
        h.tap(phone, 171, phone.lab.y(0));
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
        assertEquals(1, h.journal.step());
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
        assertEquals(6, h.journal.step());
    }

    private void letTheHatFly(int rings) {
        letTheHatFly(rings, false);
    }

    private void letTheHatFly(int rings, boolean fromRight) {
        p.shelf.files.put("night.sav", "Mansion/2|cloak|1|0|0|" + rings + "|0|0");
        p.h = new House(p.shelf);
        p.press(A);
        if (fromRight) p.walkTo(225);
        p.hold(A, 66);
        int lean = p.h.tug.side > 0 ? LEFT : RIGHT;
        for (int i = 0; i < 200 && !p.h.tug.canHeave(); i++) p.hold(lean, 1);
        p.press(lean | A);
        for (int i = 0; i < 100 && p.h.tug.phase != Tug.Phase.DODGE; i++) p.waitFor(1);
        assertEquals(Tug.Phase.DODGE, p.h.tug.phase);
        assertEquals(fromRight ? 1 : -1, Integer.signum(p.h.x - Umbrella.X));
    }

    private void aimAtStand() {
        House h = p.h;
        assertFalse(Umbrella.under(h.x));
        p.waitFor(36);
        p.hold(h.x < Umbrella.X ? RIGHT : LEFT, 11);
        p.waitFor(Umbrella.TRACK - 47);
        var hat = h.tug.volley.shots[0];
        assertTrue(hat.locked());
        assertEquals(h.x, hat.target);
        assertTrue(h.props.umbrella.linedUp);
        // A left-handed player has the C button at Swoosh's eye level.
        int left = RoomView.camera(h, 320, true);
        assertTrue(h.tug.x - left >= 75 && h.tug.x - left <= 245);
        assertTrue(hat.windup - left >= 64 && hat.windup - left <= 256);
    }

    @Test void baitFromEitherDoorAndEscapeEitherWayForAFreshTapToFinish() {
        for (boolean fromRight : new boolean[]{false, true}) for (int step : new int[]{LEFT, RIGHT}) {
            letTheHatFly(1, fromRight);
            aimAtStand();
            House h = p.h;
            int mark = h.x;
            p.waitFor(Volley.WARN);
            p.hold(step, Volley.FLIGHT);
            assertEquals(mark, h.tug.volley.shots[0].target);
            assertEquals(Tug.Phase.SNAG, h.tug.phase);
            assertEquals(House.SPRING, h.sound);
            assertEquals(1, h.tug.hits);
            p.waitFor(Umbrella.TAUT + 6);
            assertEquals(Prompt.Cue.TAP, Prompt.cue(h, 0));
            p.press(START);
            p.waitFor(120);
            p.press(B);
            assertEquals(1, new House(p.shelf).journal.step());
            p.press(step == LEFT ? A : C);
            assertEquals(Tug.Phase.HEAVE, h.tug.phase);
            assertEquals(h.tug.needed, h.tug.hits);
            p.waitFor(Tug.HEAVE + Tug.SIP + Tug.POP);
            var saved = new House(p.shelf).journal;
            assertEquals(2, saved.step());
            assertEquals(1, saved.courage);
            assertEquals(2, saved.bolts());
            assertEquals(2, saved.foil);
        }
    }

    @Test void campingOnTheStandStillHurtsAndAHeldButtonLetsTheOpeningPass() {
        letTheHatFly(1);
        aimAtStand();
        p.waitFor(Volley.WARN + Volley.FLIGHT);
        assertTrue(p.h.tug.volley.loose());
        assertEquals(House.Tip.RING, p.h.tip());
        letTheHatFly(1);
        aimAtStand();
        p.hold(LEFT, 18);
        p.hold(A, Volley.WARN + Volley.FLIGHT - 18 + Umbrella.TAUT);
        assertEquals(Tug.Phase.SNAG, p.h.tug.phase);
        assertEquals(Prompt.Cue.LIFT, Prompt.cue(p.h, 0));
        p.hold(A, Umbrella.WINDOW);
        assertEquals(Tug.Phase.PULL, p.h.tug.phase);
        assertEquals(1, p.h.tug.hits);
        assertEquals(0, p.h.tug.misses);
        assertEquals(1, p.h.journal.courage);
        assertTrue(p.h.tug.gold);
        // A missed opportunity is still a winnable two-pull fight.
        int pulls = 0;
        for (int i = 0; i < 750 && p.h.page == ROOM; i++) {
            var t = p.h.tug;
            assertNotEquals(Tug.Phase.DODGE, t.phase);
            int lean = t.side < 0 ? RIGHT : LEFT;
            if (t.canHeave() && t.goldAge == 13) {
                pulls++;
                p.press(lean | A);
            } else p.hold(lean, 1);
        }
        assertEquals(2, pulls);
        assertEquals(House.Line.SCARF, p.h.line);
        assertEquals(2, new House(p.shelf).journal.step());
    }

    @Test void aPlayerCanDiscoverTheShortcutInAScarfRematch() {
        p.shelf.files.put("night.sav", "Mansion/2|cloak|1|0|0|3|0|0");
        p.h = new House(p.shelf);
        p.press(A);
        p.catchOne(26); // ordinary dodge, no gold ribbon
        assertEquals(0, p.h.journal.foil);
        p.press(START);
        p.press(DOWN);
        p.press(DOWN);
        p.press(A);
        p.press(A);
        assertEquals(CHALLENGE, p.h.page);
        p.press(A);
        assertEquals(ENCORE, p.h.page);
        p.reelIn(66, true);
        assertEquals(CHALLENGE, p.h.page);
        assertEquals(3, p.h.journal.ribbons());
        var saved = new House(p.shelf).journal;
        assertEquals(2, saved.foil);
        assertEquals(2, saved.step());
        assertEquals(2, saved.bolts());
    }

    @Test void aMarkedHatLocksOntoTheRugAndAMovingPlayerCanSaveTheLastRing() {
        letTheHatFly(1);
        House h = p.h;
        var shot = h.tug.volley.shots[0];
        p.waitFor(Umbrella.TRACK);
        int mark = h.x;
        assertEquals(mark, shot.target);
        assertTrue(shot.locked());
        assertTrue(java.util.Arrays.stream(h.props.pieces).anyMatch(piece ->
                piece.kind == RoomProps.Kind.RED_HAT && piece.shot == shot));
        p.press(START);
        p.waitFor(120);
        assertEquals(0, shot.sinceLock());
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
        p.waitFor(Umbrella.TRACK + Volley.WARN + Volley.FLIGHT + Volley.BOUNCE);
        assertEquals(Tug.Phase.PULL, p.h.tug.phase);
        assertEquals(2, p.h.journal.courage);
        assertEquals(2, new House(p.shelf).journal.courage);
        letTheHatFly(1);
        p.waitFor(Umbrella.TRACK + Volley.WARN + Volley.FLIGHT + Volley.BOUNCE);
        assertEquals(House.Line.TEA, p.h.line);
        p.waitFor(20);
        p.press(A);
        assertEquals(LAB, p.h.page);
        assertEquals(3, p.h.journal.courage);
        assertEquals(1, p.h.journal.step());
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
        assertTrue(p.shelf.files.get("night.sav").startsWith("Mansion/3|"));
    }
}
