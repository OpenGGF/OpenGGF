package com.openggf.game.sonic3k.objects;

import com.openggf.game.GameServices;
import com.openggf.game.sonic3k.constants.Sonic3kAnimationIds;
import com.openggf.game.sonic3k.constants.Sonic3kObjectIds;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.tests.HeadlessTestFixture;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static com.openggf.game.sonic3k.constants.Sonic3kZoneIds.ZONE_MHZ;
import static org.junit.jupiter.api.Assertions.*;

@RequiresRom(SonicGame.SONIC_3K)
class TestMhzAnimationHandoffs {
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void verticalBarRestartsARollOnlyOnAutomaticRelease(boolean jump) throws Exception {
        var fixture = HeadlessTestFixture.builder().withZoneAndAct(ZONE_MHZ, 0)
                .withSkippedZoneIntro().build();
        var player = fixture.sprite();
        var objects = GameServices.level().getObjectManager();
        var bar = objects.createDynamicObjectAtSlot(() -> new MhzSwingBarVerticalObjectInstance(
                new ObjectSpawn(0x180, 0x500, Sonic3kObjectIds.MHZ_SWING_BAR_VERTICAL, 0, 0, false, 0x500)), 50);
        player.setCentreX((short) (bar.getX() + 0x12));
        player.setCentreY((short) bar.getY());
        player.setAir(false);
        player.setRolling(true);
        player.setXSpeed((short) 0x1000);
        player.setGSpeed((short) 0x1000);
        player.setAnimationId(Sonic3kAnimationIds.ROLL);
        var animation = player.getAnimationManager();
        for (int i = 0; i < 4; i++) {
            animation.update(i);
        }
        assertEquals(0x98, player.getMappingFrame());
        bar.update(0, player);
        assertTrue(bar.isPlayerHanging(player));
        player.setJumpInputPressed(jump, jump);
        for (int i = 1; i <= 32 && bar.isPlayerHanging(player); i++) {
            bar.update(i, player);
        }
        assertFalse(bar.isPlayerHanging(player));
        assertEquals(jump, player.getAir());
        if (!jump) {
            assertEquals(0x24, player.getMappingFrame());
            player.setRolling(true);
            player.setAnimationId(Sonic3kAnimationIds.ROLL);
        }
        // Exercise the same fast roll script after both releases.
        player.setGSpeed((short) 0x1000);
        animation.update(4);
        assertEquals(0x96, player.getMappingFrame());
        animation.update(5);
        assertEquals(jump ? 0x99 : 0x97, player.getMappingFrame());
    }

    @ParameterizedTest
    @ValueSource(ints = {-23, 0, 22})
    void capKeepsAnEdgeRiderStandingDuringCompression(int dx) throws Exception {
        var fixture = HeadlessTestFixture.builder().withZoneAndAct(ZONE_MHZ, 1)
                .withSkippedZoneIntro().startPosition((short) 0x480, (short) 0x310)
                .startPositionIsCentre().build();
        var objects = GameServices.level().getObjectManager();
        var cap = objects.createDynamicObjectAtSlot(() -> new MhzMushroomCapObjectInstance(
                new ObjectSpawn(0x480, 0x340, Sonic3kObjectIds.MHZ_MUSHROOM_CAP, 0, 0, false, 0x340)), 50);
        var player = fixture.sprite();
        player.setXSpeed((short) 0);
        player.setGSpeed((short) 0);
        player.setCentreX((short) (cap.getX() + dx));
        player.setCentreY((short) (cap.getY() - 0x12 - player.getYRadius() - 3));
        player.setYSpeed((short) 0x400);
        player.setAir(true);
        for (int i = 0; i < 4 && !objects.isRidingObject(player, cap); i++) {
            fixture.stepIdleFrames(1);
        }
        assertTrue(objects.isRidingObject(player, cap));
        assertEquals(dx, player.getCentreX() - cap.getX());
        fixture.stepIdleFrames(1);
        assertTrue(objects.isRidingObject(player, cap));
        assertEquals(0, player.getBalanceState());
        assertEquals(Sonic3kAnimationIds.WAIT.id(), player.getAnimationId());
    }
}
