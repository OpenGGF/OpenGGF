package com.openggf.game.sonic3k.objects;

import com.openggf.camera.Camera;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.GameRng;
import com.openggf.game.GameStateManager;
import com.openggf.game.sonic3k.Sonic3kGameModule;
import com.openggf.game.sonic3k.constants.Sonic3kAnimationIds;
import com.openggf.level.objects.ObjectRenderManager;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.NativeSstSlotAccess;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.TestObjectServices;
import com.openggf.level.rings.RingManager;
import com.openggf.tests.TestablePlayableSprite;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TestS3kDefeatChildDispatch {
    private final TestablePlayableSprite lead = new TestablePlayableSprite("sonic", (short) 16, (short) 16);
    private final GameRng rng = new GameRng(GameRng.Flavour.S3K);
    private final GameRng reference = new GameRng(GameRng.Flavour.S3K);
    private final RingManager rings = mock(RingManager.class);
    private final GameStateManager state = new GameStateManager();
    private final ObjectManager objects;

    TestS3kDefeatChildDispatch() {
        var configuration = SonicConfigurationService.createStandalone();
        var camera = new Camera(configuration);
        camera.setFocusedSprite(lead);
        var services = new TestObjectServices() {
            private final ObjectRenderManager render = mock(ObjectRenderManager.class);

            @Override public RingManager ringManager() { return rings; }
            @Override public ObjectRenderManager renderManager() { return render; }
        }.withCamera(camera).withGameState(state).withRng(rng)
                .withConfiguration(configuration).withGameModule(new Sonic3kGameModule());
        objects = new ObjectManager(List.of(), new Sonic3kObjectRegistry(), 0,
                null, null, null, camera, services);
        services.withDirectObjectManager(objects);
        objects.reset(0);
    }

    @AfterEach void restoreBounds() {
        AbstractObjectInstance.resetCameraBoundsForTests();
    }

    private void tick() {
        objects.update(0, lead, List.of(), 0, false);
    }

    @Test
    @RequiresRom(SonicGame.SONIC_3K)
    void explosionControllerRetiresOneDispatchAfterTheLastWait() {
        // The allocated children read their animation delays from the cartridge.
        checkExplosionRetirement(true);
    }

    @Test
    void fullTableKeepsExplosionTimingWithoutAdvancingTheRandomSequence() {
        checkExplosionRetirement(false);
    }

    private void checkExplosionRetirement(boolean room) {
        int slot = room ? 14 : objects.getLastDynamicSlotExclusive() - 1;
        var control = new SozEndBossExplosion(160, 112, slot);
        objects.addDynamicObjectAtSlot(control, slot);
        for (int elapsed = 0; elapsed <= 93; elapsed++) {
            tick();
            if (room && elapsed < 93 && elapsed % 3 == 0) reference.nextRaw();
            assertEquals(reference.getSeed(), rng.getSeed(), "explosion request " + elapsed);
            assertSame(control, NativeSstSlotAccess.currentOwner(objects, slot), "turn " + elapsed);
        }
        tick();
        assertNull(NativeSstSlotAccess.currentOwner(objects, slot));
        assertEquals(reference.getSeed(), rng.getSeed());
    }

    @Test
    void noRoomAfterTheSignLeavesBothTheLowerHoleAndTheRandomSequenceAlone() {
        int last = objects.getLastDynamicSlotExclusive() - 1;
        var sign = objects.createDynamicObjectAtSlot(() -> new S3kSignpostInstance(160, 0), last - 1);
        sign.update(3, lead);
        sign.update(4, lead);
        assertInstanceOf(S3kSignpostStubChild.class, NativeSstSlotAccess.currentOwner(objects, last));
        assertTrue(objects.activeObjectsOfType(S3kSignpostSparkleChild.class).isEmpty());
        assertEquals(0, rng.getSeed());
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void signBumpAwardsPointsEvenIfOnlyALowerSlotIsFree(boolean room) {
        int slot = room ? 14 : objects.getLastDynamicSlotExclusive() - 2;
        var sign = objects.createDynamicObjectAtSlot(() -> new S3kSignpostInstance(160, 0), slot);
        sign.update(1, lead);
        sign.offsetNativePositionWordsPreserveSubpixel(0, 128);
        int contactY = sign.getY();
        lead.setCentreX((short) 160);
        lead.setCentreY((short) 100);
        lead.setAnimationId(Sonic3kAnimationIds.ROLL.id());
        lead.setYSpeed((short) -0x200);
        sign.update(2, lead);
        assertEquals(100, state.getScore());
        var labels = objects.activeObjectsOfType(Sonic3kPointsObjectInstance.class);
        assertEquals(room ? 1 : 0, labels.size());
        if (room) {
            var points = labels.getFirst();
            assertEquals(slot + 2, points.getSlotIndex());
            assertEquals(160, points.getX());
            assertEquals(contactY, points.getY());
            assertTrue(sign.getY() < points.getY());
            points.update(2, lead);
            assertEquals(contactY - 3, points.getY());
        }
    }

    @Test
    void movingChildUsesOneDrawOnItsOwnTurnAndKeepsTheLastOrbitVisible() {
        when(rings.getSparkleStartIndex()).thenReturn(4);
        var child = new S3kSignpostSparkleChild(160, 112);
        objects.addDynamicObjectAtSlot(child, 20);
        assertEquals(0, rng.getSeed());
        lead.setHighPriority(true);
        int y = 112 + (reference.nextRaw() & 31) - 16;
        int[] offsets = {12, 20, 24, 24, 20, 12, 0, -16, -28, -36, -40, -40, -36, -28, -16, 0};
        for (int pass = 0; pass <= 32; pass++) {
            tick();
            lead.setHighPriority(false);
            assertSame(child, NativeSstSlotAccess.currentOwner(objects, 20), "turn " + pass);
            int phase = pass % 16;
            assertEquals(160 + offsets[phase], child.getX(), "orbit " + pass);
            assertEquals(y, child.getY());
            assertEquals(reference.getSeed(), rng.getSeed());
            assertEquals(phase >= 4 && phase < 11 ? 7 : 5, child.getPriorityBucket());
            assertTrue(child.isHighPriority());
            child.appendRenderCommands(List.of());
            verify(rings).drawFrameIndex(4 + (1 + pass / 2) % 4, child.getX(), y);
            clearInvocations(rings);
        }
        tick();
        assertNull(NativeSstSlotAccess.currentOwner(objects, 20));
        assertEquals(reference.getSeed(), rng.getSeed());
    }
}
