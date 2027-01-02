package com.openggf.game.soniccd.objects.shared;

import com.openggf.game.GameServices;
import com.openggf.game.session.SessionManager;
import com.openggf.game.soniccd.CdDiscDataSource;
import com.openggf.game.soniccd.CdStagePayload;
import com.openggf.game.soniccd.CdTestMedia;
import com.openggf.game.soniccd.SonicCdGameModule;
import com.openggf.game.soniccd.SonicCdZoneRegistry;
import com.openggf.game.soniccd.level.CdLevel;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.physics.Direction;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.tests.HeadlessTestRunner;
import com.openggf.tools.HeadlessGameBoot;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Rewind and forced-reconstruction regression checks for {@link ObjDango}:
 * proves that {@code SharedBadnik.animator} survives forced reconstruction across
 * routine 8 ({@code DangoObject_0_Routine8}), mid-curl animation, and rolling bump contact.
 */
class TestObjDangoRewind {

    private record DangoFrame(
            int slot,
            int routine,
            int x,
            int y,
            int mapFrame,
            int spriteFlip,
            int colFlags,
            int colProp,
            int animId,
            int[] scriptState,
            int sonicX,
            int sonicY,
            int sonicXSpeed,
            int sonicYSpeed,
            boolean sonicAir) {
        @Override
        public boolean equals(Object o) {
            return o instanceof DangoFrame other
                    && slot == other.slot
                    && routine == other.routine
                    && x == other.x
                    && y == other.y
                    && mapFrame == other.mapFrame
                    && spriteFlip == other.spriteFlip
                    && colFlags == other.colFlags
                    && colProp == other.colProp
                    && animId == other.animId
                    && Arrays.equals(scriptState, other.scriptState)
                    && sonicX == other.sonicX
                    && sonicY == other.sonicY
                    && sonicXSpeed == other.sonicXSpeed
                    && sonicYSpeed == other.sonicYSpeed
                    && sonicAir == other.sonicAir;
        }

        @Override
        public int hashCode() {
            int result = Integer.hashCode(slot);
            result = 31 * result + routine;
            result = 31 * result + x;
            result = 31 * result + y;
            result = 31 * result + mapFrame;
            result = 31 * result + Arrays.hashCode(scriptState);
            return result;
        }
    }

    @Test
    void forcedReconstructionAcrossRoutine8CurlAnimationAndRollingBumpPreservesAnimatorAndContact() throws Exception {
        try (var disc = CdDiscDataSource.open(CdTestMedia.usaCue());
             var boot = new HeadlessGameBoot(320, 224)) {
            CdStagePayload payload = CdStagePayload.R71A;
            boot.boot(disc, new SonicCdGameModule(),
                    SonicCdZoneRegistry.zoneIndex(payload),
                    SonicCdZoneRegistry.actIndex(payload));

            var camera = GameServices.camera();
            var sonic = camera.getFocusedSprite();
            var level = assertInstanceOf(CdLevel.class, GameServices.level().getCurrentLevel());
            var objects = GameServices.level().getObjectManager();
            var runner = new HeadlessTestRunner(sonic);

            for (int i = 0; i < 240 && level.flags().ctrlLocked; i++) {
                runner.stepIdleFrames(1);
            }
            assertFalse(level.flags().ctrlLocked, "R71A intro did not release control");

            int dangoId = SharedObjectCatalogue.constant(payload, "dangoId");
            assertTrue(dangoId >= 0, "R71A must define dangoId");
            ObjectSpawn targetSpawn = level.getObjects().stream()
                    .filter(s -> s.objectId() == dangoId)
                    .findFirst()
                    .orElseThrow(() -> new AssertionError("No ObjDango spawn in R71A"));

            // Place Sonic to the left of Dango outside its $80 horizontal trigger range so Dango falls and walks in routine 6
            // (and keeps unrelated objects further right out of the camera spawn window).
            int waitX = targetSpawn.x() - 0xA0;
            sonic.setCentreX((short) waitX);
            sonic.setCentreY((short) targetSpawn.y());
            sonic.setAir(false);
            sonic.setXSpeed((short) 0);
            sonic.setYSpeed((short) 0);
            sonic.setGSpeed((short) 0);
            camera.updatePosition(true);
            objects.reset(camera.getX());

            ObjDango dango = null;
            for (int i = 0; i < 120; i++) {
                sonic.setCentreX((short) waitX);
                sonic.setXSpeed((short) 0);
                sonic.setGSpeed((short) 0);
                runner.stepIdleFrames(1);
                dango = findDango(objects, targetSpawn);
                if (dango != null && dango.routine() == 6) {
                    break;
                }
            }
            assertNotNull(dango, "ObjDango did not spawn");
            assertEquals(6, dango.routine(), "ObjDango did not reach walk routine 6");
            assertNotNull(dango.animator, "ObjDango must have an animator in routine 6");

            // Step a few walking frames so animator and position advance before triggering routine 8.
            int walkStartX = dango.getX();
            for (int i = 0; i < 12; i++) {
                sonic.setCentreX((short) (dango.getX() - 0xA0));
                sonic.setXSpeed((short) 0);
                sonic.setGSpeed((short) 0);
                runner.stepIdleFrames(1);
            }
            dango = findDango(objects, targetSpawn);
            assertNotNull(dango);
            assertEquals(6, dango.routine());
            assertNotEquals(walkStartX, dango.getX(), "ObjDango did not walk along floor");

            // Move Sonic in front of Dango within $80 on both axes to trigger routine 6 -> 8 on the next update.
            boolean facingRight = (dango.spriteFlip() & 1) != 0;
            int frontX = dango.getX() + (facingRight ? 0x38 : -0x38);
            sonic.setCentreX((short) frontX);
            sonic.setCentreY((short) dango.getY());
            sonic.setAir(false);
            sonic.setXSpeed((short) 0);
            sonic.setYSpeed((short) 0);
            sonic.setGSpeed((short) 0);
            camera.updatePosition(true);

            for (int i = 0; i < 16 && dango.routine() == 6; i++) {
                runner.stepIdleFrames(1);
                dango = findDango(objects, targetSpawn);
                assertNotNull(dango);
            }
            assertEquals(8, dango.routine(), "ObjDango did not enter routine 8 when Sonic stood in front");
            assertNotNull(dango.animator, "ObjDango animator must be live at routine 8");

            // Force fresh object reconstruction on every restore.
            objects.setRewindInPlaceRestoreEnabledForTest(false);
            var rewind = SessionManager.getCurrentGameplayMode().getRewindRegistry();
            ObjDango originalAt8 = dango;
            int expectedSlot = originalAt8.getSlotIndex();
            var snapRoutine8 = rewind.capture();
            DangoFrame stateAt8 = sample(originalAt8, sonic);

            // Unrewound reference run through routine 8 -> A -> C -> E -> 10 -> 12 (curled, colType=$ED).
            List<DangoFrame> curlReference = new ArrayList<>();
            int midCurlIndex = -1;
            for (int step = 0; step < 160; step++) {
                runner.stepIdleFrames(1);
                ObjDango live = findDango(objects, targetSpawn);
                assertNotNull(live, "Dango disappeared at step " + step);
                curlReference.add(sample(live, sonic));
                if (midCurlIndex < 0 && live.routine() == 0xA) {
                    midCurlIndex = step;
                }
                if (live.routine() == 0x12) {
                    break;
                }
            }
            assertTrue(midCurlIndex >= 0, "Dango never passed through routine 0xA animation");
            assertEquals(0x12, curlReference.getLast().routine(), "Dango did not finish curling into routine 0x12");
            assertEquals(0xED, curlReference.getLast().colFlags(), "Curled Dango must switch to bump collision $ED");

            // Repeated forced reconstruction from routine 8 must reproduce every frame without NPE.
            for (int pass = 0; pass < 2; pass++) {
                rewind.restore(snapRoutine8);
                ObjDango restored = findDango(objects, targetSpawn);
                assertNotNull(restored, "Restored Dango missing on pass " + pass);
                assertNotSame(originalAt8, restored, "Expected forced reconstruction on pass " + pass);
                assertEquals(expectedSlot, restored.getSlotIndex(), "Native slot changed on pass " + pass);
                assertNotNull(restored.animator, "Restored Dango animator was null on pass " + pass);
                assertEquals(stateAt8, sample(restored, sonic), "Restored routine-8 state mismatch on pass " + pass);

                for (int step = 0; step < curlReference.size(); step++) {
                    runner.stepIdleFrames(1);
                    ObjDango live = findDango(objects, targetSpawn);
                    assertNotNull(live);
                    assertEquals(curlReference.get(step), sample(live, sonic),
                            "Curl divergence at pass " + pass + " step " + step);
                }
            }

            // Also capture mid-curl animation (routine 0xA) and force-reconstruct repeatedly.
            rewind.restore(snapRoutine8);
            for (int step = 0; step <= midCurlIndex; step++) {
                runner.stepIdleFrames(1);
            }
            ObjDango midCurlOriginal = findDango(objects, targetSpawn);
            assertNotNull(midCurlOriginal);
            assertEquals(0xA, midCurlOriginal.routine());
            assertNotNull(midCurlOriginal.animator);
            var snapMidCurl = rewind.capture();
            List<DangoFrame> curlTail = curlReference.subList(midCurlIndex + 1, curlReference.size());
            for (int pass = 0; pass < 2; pass++) {
                rewind.restore(snapMidCurl);
                ObjDango restored = findDango(objects, targetSpawn);
                assertNotNull(restored);
                assertNotSame(midCurlOriginal, restored, "Expected forced reconstruction mid-curl pass " + pass);
                assertEquals(expectedSlot, restored.getSlotIndex());
                assertNotNull(restored.animator, "Restored Dango animator was null mid-curl on pass " + pass);
                for (int step = 0; step < curlTail.size(); step++) {
                    runner.stepIdleFrames(1);
                    ObjDango live = findDango(objects, targetSpawn);
                    assertNotNull(live);
                    assertEquals(curlTail.get(step), sample(live, sonic),
                            "Mid-curl divergence at pass " + pass + " step " + step);
                }
            }

            // Now at routine 0x12 (curled, colType=$ED): capture, then roll Sonic into Dango to test bump contact + fast roll.
            ObjDango curled = findDango(objects, targetSpawn);
            assertNotNull(curled);
            assertEquals(0x12, curled.routine());
            // Position rolling Sonic overlapping curled Dango so touch response increments hitCount and triggers bump().
            int approachSign = facingRight ? 1 : -1;
            sonic.setCentreX((short) (curled.getX() + approachSign * 10));
            sonic.setCentreY((short) curled.getY());
            sonic.setDirection(approachSign > 0 ? Direction.LEFT : Direction.RIGHT);
            sonic.setRolling(true);
            sonic.setAir(false);
            sonic.setXSpeed((short) (-approachSign * 0x200));
            sonic.setGSpeed((short) (-approachSign * 0x200));
            camera.updatePosition(true);

            var snapBeforeBump = rewind.capture();
            ObjDango originalBeforeBump = curled;
            List<DangoFrame> bumpReference = new ArrayList<>();
            boolean sawFastRoll = false;
            boolean sawSonicLaunched = false;
            for (int step = 0; step < 24; step++) {
                runner.stepIdleFrames(1);
                ObjDango live = findDango(objects, targetSpawn);
                assertNotNull(live, "Dango disappeared during bump at step " + step);
                DangoFrame frame = sample(live, sonic);
                bumpReference.add(frame);
                if (frame.routine() == 0x16 && frame.animId() == 4) {
                    sawFastRoll = true;
                }
                if (frame.sonicAir() && frame.sonicYSpeed() < 0) {
                    sawSonicLaunched = true;
                }
            }
            assertTrue(sawFastRoll, "Rolling contact did not bump Dango into routine 0x16 / anim 4");
            assertTrue(sawSonicLaunched, "Curled Dango bump did not launch rolling Sonic into the air");

            // Repeated forced reconstruction across rolling bump contact.
            for (int pass = 0; pass < 2; pass++) {
                rewind.restore(snapBeforeBump);
                ObjDango restored = findDango(objects, targetSpawn);
                assertNotNull(restored);
                assertNotSame(originalBeforeBump, restored, "Expected forced reconstruction before bump pass " + pass);
                assertEquals(expectedSlot, restored.getSlotIndex());
                assertNotNull(restored.animator);

                for (int step = 0; step < bumpReference.size(); step++) {
                    runner.stepIdleFrames(1);
                    ObjDango live = findDango(objects, targetSpawn);
                    assertNotNull(live);
                    assertEquals(bumpReference.get(step), sample(live, sonic),
                            "Bump divergence at pass " + pass + " step " + step);
                }
            }
        }
    }

    private static ObjDango findDango(ObjectManager objects, ObjectSpawn spawn) {
        return objects.getActiveObjects().stream()
                .filter(ObjDango.class::isInstance)
                .map(ObjDango.class::cast)
                .filter(d -> d.getSpawn().equals(spawn))
                .findFirst()
                .orElse(null);
    }

    private static DangoFrame sample(ObjDango dango, AbstractPlayableSprite sonic) {
        return new DangoFrame(
                dango.getSlotIndex(),
                dango.routine(),
                dango.getX(),
                dango.getY(),
                dango.mapFrame(),
                dango.spriteFlip(),
                dango.getCollisionFlags(),
                dango.getCollisionProperty(),
                dango.animator != null ? dango.animator.anim : -1,
                dango.animator != null ? dango.animator.scriptState() : null,
                sonic.getCentreX(),
                sonic.getCentreY(),
                sonic.getXSpeed(),
                sonic.getYSpeed(),
                sonic.getAir());
    }
}
