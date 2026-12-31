package com.openggf.game.soniccd.player;

import com.openggf.game.GameServices;
import com.openggf.game.rewind.CompositeSnapshot;
import com.openggf.game.rewind.RewindRegistry;
import com.openggf.game.session.SessionManager;
import com.openggf.game.soniccd.CdStagePayload;
import com.openggf.game.soniccd.SonicCdGameModule;
import com.openggf.game.soniccd.SonicCdZoneRegistry;
import com.openggf.game.soniccd.level.CdLevel;
import com.openggf.game.soniccd.media.CdTestDisc;
import com.openggf.game.soniccd.objects.common.CdBigRing;
import com.openggf.physics.Direction;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.tests.HeadlessTestRunner;
import com.openggf.tools.HeadlessGameBoot;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Check real stage control changes across the title card, signpost and big ring in Stardust Speedway. */
class TestCdStageControlRewind {
    @RegisterExtension
    static final CdTestDisc DISC = new CdTestDisc();

    /** Frames played past each change before the restore. */
    private static final int AHEAD = 61;

    private record Frame(int x, int y, boolean held, boolean ctrlLocked, boolean scrollLock, int hold) { }

    @Test
    void restoreAcrossControlLockChangesInBothDirectionsResumesLivePlay() throws Exception {
        var disc = DISC.borrow();
        try (var boot = new HeadlessGameBoot(320, 224)) {
            var payload = CdStagePayload.R71A;
            boot.boot(disc, new SonicCdGameModule(), SonicCdZoneRegistry.zoneIndex(payload),
                    SonicCdZoneRegistry.actIndex(payload));
            var camera = GameServices.camera();
            AbstractPlayableSprite sonic = camera.getFocusedSprite();
            var level = (CdLevel) GameServices.level().getCurrentLevel();
            var flags = level.flags();
            var runner = new HeadlessTestRunner(sonic);
            RewindRegistry rewind = SessionManager.getCurrentGameplayMode().getRewindRegistry();

            // Locked -> free: the title card holds the player, then releases it.
            // The card holds the controls from the load and sets scrollLock once slid in (.DidSlide, :144-148).
            runner.stepIdleFrames(1);
            for (int f = 0; f < 200 && flags.ctrlLocked && !flags.scrollLock; f++) runner.stepIdleFrames(1);
            assertTrue(flags.ctrlLocked && flags.scrollLock, "the title card locks the stage");
            assertTrue(sonic.isControlLocked());
            CompositeSnapshot locked = rewind.capture();
            List<Frame> forward = new ArrayList<>();
            int release = -1;
            for (int f = 0; f < 400 && (release < 0 || f <= release + AHEAD); f++) {
                runner.stepIdleFrames(1);
                forward.add(frame(sonic, level));
                if (release < 0 && !sonic.isControlLocked()) release = f;
            }
            assertTrue(release > 0, "the title card releases the player");
            assertFalse(flags.ctrlLocked || flags.scrollLock);

            rewind.restore(locked);
            assertTrue(flags.ctrlLocked, "ctrlLocked restored");
            assertTrue(flags.scrollLock, "scrollLock restored");
            assertTrue(sonic.isControlLocked());
            assertEquals(forward, play(runner, sonic, level, forward.size()), "release after restore");
            assertJumps(runner, sonic, "after the title-card release");

            // Free -> locked: StartResults holds the player right past the signpost.
            var post = level.getObjects().stream().filter(o -> o.objectId() == 0x17).findFirst().orElseThrow();
            sonic.setCentreX((short) (post.x() - 0x40));
            sonic.setCentreY((short) post.y());
            sonic.setDirection(Direction.RIGHT);
            camera.updatePosition(true);
            GameServices.level().getObjectManager().reset(camera.getX());
            for (int f = 0; f < 60 && sonic.getAir(); f++) runner.stepIdleFrames(1);
            assertFalse(sonic.getAir(), "the player lands before the signpost");
            CompositeSnapshot free = rewind.capture();
            for (int f = 0; f < 600 && !flags.ctrlLocked; f++) runner.stepFrame(false, false, false, true, false);
            assertTrue(flags.ctrlLocked, "StartResults locks the controls");
            runner.stepIdleFrames(AHEAD);
            assertEquals(0x808, flags.playerCtrlHold);
            assertTrue(sonic.isControlLocked());

            rewind.restore(free);
            assertFalse(flags.ctrlLocked, "ctrlLocked restored clear");
            assertFalse(flags.scrollLock);
            assertEquals(0, flags.playerCtrlHold, "no forced hold");
            assertFalse(sonic.isControlLocked());
            runner.stepIdleFrames(2);
            assertFalse(sonic.isControlLocked(), "the stale lock is not re-applied");
            assertJumps(runner, sonic, "after restoring before the results lock");

            // An unrelated owner's lock survives a restore from a held stage: the snapshot holds nothing, so the
            // stage releases nothing.
            rewind.restore(locked);
            runner.stepIdleFrames(1);
            rewind.restore(free);
            sonic.setControlLocked(true);
            runner.stepIdleFrames(1);
            assertTrue(sonic.isControlLocked(), "the stage does not release a lock it does not hold");
            sonic.setControlLocked(false);

            // Boundary: the object pass clears ctrlLocked before the after-scroll release.
            rewind.restore(locked);
            runner.stepIdleFrames(1);
            flags.ctrlLocked = false;  // clr.b ctrlLocked.w (Title Card/Main.asm:185)
            CompositeSnapshot clearedNotReleased = rewind.capture();
            runner.stepIdleFrames(1);
            assertFalse(sonic.isControlLocked(), "the after-scroll call releases the player");
            runner.stepIdleFrames(AHEAD);
            rewind.restore(clearedNotReleased);
            assertFalse(flags.ctrlLocked);
            assertTrue(sonic.isControlLocked(), "the captured player is still held");
            runner.stepIdleFrames(1);
            assertFalse(sonic.isControlLocked(), "the restored hold is released");

            // Inverse boundary: the object pass sets ctrlLocked before the after-scroll hold.
            rewind.restore(free);
            flags.ctrlLocked = true;  // bset #0,ctrlLocked.w (Level End/Main.asm:830)
            flags.playerCtrlHold = 0x808;  // move.w #$808,playerCtrlHold.w (:831)
            CompositeSnapshot setNotHeld = rewind.capture();
            var held = play(runner, sonic, level, AHEAD);
            flags.ctrlLocked = false;
            flags.playerCtrlHold = 0;
            runner.stepIdleFrames(AHEAD);
            assertFalse(sonic.isControlLocked());
            rewind.restore(setNotHeld);
            assertTrue(flags.ctrlLocked);
            assertEquals(0x808, flags.playerCtrlHold);
            assertFalse(sonic.isControlLocked(), "the captured player is not yet held");
            var heldReplay = play(runner, sonic, level, AHEAD);
            assertEquals(held, heldReplay, "resume from the pending hold forces right again");
            assertTrue(heldReplay.getLast().held());
            assertTrue(heldReplay.getLast().x() > held.getFirst().x(), "the forced hold walks the player right");
        }
    }

    @Test
    void restoringAcrossBigRingContactRestoresTheStageRequestAndFlash() throws Exception {
        var disc = DISC.borrow();
        try (var boot = new HeadlessGameBoot(320, 224)) {
            var payload = CdStagePayload.R71A;
            boot.boot(disc, new SonicCdGameModule(), SonicCdZoneRegistry.zoneIndex(payload),
                    SonicCdZoneRegistry.actIndex(payload));
            var camera = GameServices.camera();
            var sonic = camera.getFocusedSprite();
            var level = (CdLevel) GameServices.level().getCurrentLevel();
            var runner = new HeadlessTestRunner(sonic);
            var flags = level.flags();
            var rewind = SessionManager.getCurrentGameplayMode().getRewindRegistry();
            for (int i = 0; i < 300 && flags.ctrlLocked; i++) runner.stepIdleFrames(1);
            sonic.addRings(50);
            var ring = level.getObjects().stream().filter(o -> o.objectId() == 0x14).findFirst().orElseThrow();
            sonic.setCentreX((short) (ring.x() - 40));
            sonic.setCentreY((short) ring.y());
            camera.updatePosition(true);
            var objects = GameServices.level().getObjectManager();
            objects.reset(camera.getX());
            objects.setRewindInPlaceRestoreEnabledForTest(false);
            runner.stepIdleFrames(1);
            assertFalse(flags.specialStage || flags.ctrlLocked || flags.scrollLock);
            var before = rewind.capture();

            var requests = new ArrayList<Integer>();
            GameServices.audio().setRequestObserver((kind, id) -> requests.add(id));
            try {
                sonic.setCentreX((short) ring.x());
                runner.stepIdleFrames(1);
                assertTrue(flags.specialStage && flags.ctrlLocked && flags.scrollLock);
                assertEquals(1L, requests.stream().filter(id -> id == 0xAF).count());
                runner.stepIdleFrames(3);
                assertEquals(1L, requests.stream().filter(id -> id == 0xAF).count());
            } finally {
                GameServices.audio().setRequestObserver(null);
            }
            var during = rewind.capture();
            var expected = flashSlots(runner);
            assertTrue(expected.getFirst() >= 0, "the contact created a flash");
            assertEquals(-1, expected.getLast(), "the animation ended");
            rewind.restore(before);
            assertFalse(flags.specialStage, "rewinding the pickup cancels the special stage");
            assertFalse(flags.ctrlLocked || flags.scrollLock);
            assertEquals(0, flags.playerCtrlHold);

            rewind.restore(during);
            assertTrue(flags.specialStage && flags.ctrlLocked && flags.scrollLock);
            assertEquals(0x808, flags.playerCtrlHold);
            assertEquals(expected, flashSlots(runner), "same slot and retirement frame");
        }
    }

    private static List<Integer> flashSlots(HeadlessTestRunner runner) {
        var objects = GameServices.level().getObjectManager();
        List<Integer> slots = new ArrayList<>();
        for (int i = 0; i < AHEAD; i++) {
            slots.add(objects.getActiveObjects().stream()
                    .filter(o -> o instanceof CdBigRing && o.getSpawn().subtype() != 0)
                    .mapToInt(o -> ((CdBigRing) o).getSlotIndex()).findFirst().orElse(-1));
            runner.stepIdleFrames(1);
        }
        return slots;
    }

    private static List<Frame> play(HeadlessTestRunner runner, AbstractPlayableSprite sonic, CdLevel level, int count) {
        List<Frame> played = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            runner.stepIdleFrames(1);
            played.add(frame(sonic, level));
        }
        return played;
    }

    private static Frame frame(AbstractPlayableSprite sonic, CdLevel level) {
        var flags = level.flags();
        return new Frame(sonic.getCentreX(), sonic.getCentreY(), sonic.isControlLocked(), flags.ctrlLocked,
                flags.scrollLock, flags.playerCtrlHold);
    }

    /** Lets the player settle, then a jump press leaves the ground. */
    private static void assertJumps(HeadlessTestRunner runner, AbstractPlayableSprite sonic, String when) {
        for (int f = 0; f < 120 && sonic.getAir(); f++) runner.stepIdleFrames(1);
        assertFalse(sonic.getAir(), "on the ground " + when);
        runner.stepFrame(false, false, false, false, true);
        runner.stepFrame(false, false, false, false, true);
        assertTrue(sonic.getAir() && sonic.getYSpeed() < 0, "the jump leaves the ground " + when);
    }
}
