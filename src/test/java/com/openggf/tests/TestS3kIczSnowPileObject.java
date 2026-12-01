package com.openggf.tests;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.game.CrossGameFeatureProvider;
import com.openggf.game.GameServices;
import com.openggf.game.rules.GameRules;
import com.openggf.game.sonic3k.constants.Sonic3kZoneIds;
import com.openggf.game.sonic3k.objects.IczSnowPileObjectInstance;
import com.openggf.game.sonic3k.objects.Sonic3kObjectRegistry;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectInstance;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectPlayerQuery;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.StubObjectServices;
import com.openggf.sprites.animation.ScriptedVelocityAnimationProfile;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.tools.Sonic3kObjectProfile;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

class TestS3kIczSnowPileObject {
    private static final int ICZ_SNOW_PILE_ID = 0xB9;

    // Clear any gameplay session leaked by a prior test in this fork so the registry
    // resolves the S3KL zone set (not a leaked SKL zone). Parallel-suite flake fix.
    @BeforeEach
    void clearLeakedGameplaySession() {
        com.openggf.game.session.SessionManager.clear();
    }

    @Test
    void registryCreatesSnowPileAndProfileMarksS3klSlotImplemented() {
        ObjectInstance instance = new Sonic3kObjectRegistry().create(spawn(0x1000, 0x1000, 0));

        assertNotEquals("PlaceholderObjectInstance", instance.getClass().getSimpleName());
        assertTrue(new Sonic3kObjectProfile().getImplementedIds().contains(ICZ_SNOW_PILE_ID));
    }

    @Test
    void subtypeZeroSlowsGroundedMainPlayerBelowBreakSpeed() {
        ObjectInstance instance = new Sonic3kObjectRegistry().create(spawn(0x1000, 0x1000, 0));
        TestablePlayableSprite player = playerAt(0x1000, 0x1000);
        player.setXSpeed((short) 0x0400);
        player.setGSpeed((short) 0x0400);

        instance.update(1, player);

        assertEquals(0x0200, player.getGSpeed() & 0xFFFF);
    }

    @Test
    void subtypeZeroBreaksIntoSixPiecesWhenGroundedPlayerIsFastEnough() {
        ObjectManager objectManager = mock(ObjectManager.class);
        ObjectInstance instance = new Sonic3kObjectRegistry().create(spawn(0x1000, 0x1000, 0));
        setServices(instance, new ObjectManagerServices(objectManager));
        TestablePlayableSprite player = playerAt(0x1000, 0x1000);
        player.setXSpeed((short) 0x0600);

        instance.update(1, player);

        assertTrue(((AbstractObjectInstance) instance).isDestroyed());
        verify(objectManager, times(6)).addDynamicObjectAfterCurrent(any(AbstractObjectInstance.class));
    }

    @Test
    void nativeChargeByteBreaksPileWithoutAbilityState() {
        var pile = new IczSnowPileObjectInstance(spawn(0x1000, 0x1000, 0));
        pile.setServices(new StubObjectServices());
        var player = playerAt(0x1000, 0x1000);
        player.setAnimationId(9);

        pile.update(1, player);

        assertTrue(pile.isDestroyed());
    }

    @Test
    void foreignPoseNineAndSlowRollDoNotBreakPileButChargeDoes() {
        var pile = new IczSnowPileObjectInstance(spawn(0x1000, 0x1000, 0));
        pile.setServices(new StubObjectServices());
        var player = playerAt(0x1000, 0x1000);
        player.setGameRulesForTest(GameRules.SONIC_3K);
        player.setAnimationProfile(new ScriptedVelocityAnimationProfile().setSpindashAnimId(2));
        player.setAnimationId(9);
        player.setXSpeed((short) 0x200);
        pile.update(1, player);
        assertFalse(pile.isDestroyed());

        player.setRollingFlagPreserveRadii(true);
        pile.update(2, player);
        assertFalse(pile.isDestroyed());

        player.setSpindash(true);
        pile.update(3, player);
        assertTrue(pile.isDestroyed());
    }

    @Test
    void donorWithoutChargeNeedsHorizontalGroundRollForLowSpeedBreak() {
        var pile = new IczSnowPileObjectInstance(spawn(0x1000, 0x1000, 0));
        pile.setServices(new StubObjectServices());
        var player = playerAt(0x1000, 0x1000);
        player.setGameRulesForTest(GameRules.SONIC_1);
        player.setAnimationProfile(new ScriptedVelocityAnimationProfile().setSpindashAnimId(8));
        player.setRollingFlagPreserveRadii(true);
        pile.update(1, player);
        assertFalse(pile.isDestroyed());

        player.setXSpeed((short) 0x100);
        player.setAirForTest(true);
        pile.update(2, player);
        assertFalse(pile.isDestroyed());

        player.setAirForTest(false);
        pile.update(3, player);
        assertTrue(pile.isDestroyed());
    }

    @Test
    @RequiresRom(SonicGame.SONIC_3K)
    void sonic1DonorGroundRollBreaksPlacedSnowPileWithShortRunUp() {
        int pileX = 0x131D;
        int pileY = 0x05DE;
        var donorRom = RomTestUtils.ensureSonic1RomAvailable();
        assertNotNull(donorRom, "The Sonic 1 donor requires its cartridge ROM");
        var config = GameServices.configuration();
        config.setSessionOverride(SonicConfiguration.SONIC_1_ROM, donorRom.getAbsolutePath());
        config.setSessionOverride(SonicConfiguration.MAIN_CHARACTER_CODE, "sonic");
        config.setSessionOverride(SonicConfiguration.SIDEKICK_CHARACTER_CODE, "");
        config.setSessionOverride(SonicConfiguration.CROSS_GAME_FEATURES_ENABLED, true);
        config.setSessionOverride(SonicConfiguration.CROSS_GAME_SOURCE, "s1");
        try {
            var fixture = HeadlessTestFixture.builder()
                    .withZoneAndAct(Sonic3kZoneIds.ZONE_ICZ, 1)
                    .withCrossGameDonation("s1")
                    .withSkippedZoneIntro()
                    .startPosition((short) (pileX - 80), (short) (pileY - 22))
                    .startPositionIsCentre()
                    .build();
            var player = fixture.sprite();
            var manager = GameServices.level().getObjectManager();
            assertFalse(player.getGameRules().playerCapability().spindashEnabled());
            assertFalse(player.getGameRules().playerCapability().timedChargeMoves());
            assertTrue(GameServices.level().getCurrentLevel().getObjects().stream().anyMatch(spawn ->
                    spawn.objectId() == ICZ_SNOW_PILE_ID && spawn.subtype() == 0
                            && spawn.x() == pileX && spawn.y() == pileY));
            IczSnowPileObjectInstance pile = null;
            boolean rollRequested = false;
            for (int frame = 0; frame < 90 && (pile == null || !pile.isDestroyed()); frame++) {
                // Build up roll-entry speed before the pile can slow an upright player.
                boolean pressDown = !rollRequested && !player.getAir() && player.getCentreX() >= pileX - 43;
                rollRequested |= pressDown;
                fixture.stepFrame(false, pressDown, false, !pressDown, false);
                if (pressDown) {
                    assertTrue(player.getRolling(),
                            () -> "Down must start the roll before pile contact at ground speed " + player.getGSpeed());
                }
                if (pile == null) {
                    pile = manager.activeObjectsOfType(IczSnowPileObjectInstance.class).stream()
                            .filter(candidate -> candidate.getSpawn().x() == pileX).findFirst().orElse(null);
                }
                assertFalse(player.getDead());
            }
            assertTrue(pile != null && pile.isDestroyed(), "a short ground roll must clear the placed pile");
            assertTrue(player.getRolling());
            assertFalse(player.getAir());
            assertTrue(player.getXSpeed() > 0 && player.getXSpeed() < 0x600);
        } finally {
            CrossGameFeatureProvider.getInstance().resetState();
            config.clearSessionOverrides();
        }
    }

    @Test
    void subtypeZeroBreaksForThirdGroundedPlayerAtRomSpeedThreshold() {
        ObjectManager objectManager = mock(ObjectManager.class);
        ObjectInstance instance = new Sonic3kObjectRegistry().create(spawn(0x1000, 0x1000, 0));
        TestablePlayableSprite main = playerAt(0x1200, 0x1000);
        TestablePlayableSprite nativeP2 = playerAt(0x1200, 0x1000);
        TestablePlayableSprite extension = playerAt(0x1000, 0x1000);
        extension.setXSpeed((short) 0x0600);
        ObjectManagerServices services = new ObjectManagerServices(objectManager);
        services.withPlayerQuery(new ObjectPlayerQuery(() -> main, () -> List.of(nativeP2, extension)));
        setServices(instance, services);

        instance.update(1, main);

        assertTrue(((AbstractObjectInstance) instance).isDestroyed());
        verify(objectManager, times(6)).addDynamicObjectAfterCurrent(any(AbstractObjectInstance.class));
    }

    @Test
    void subtypeEightLaunchesMainPlayerRightAndSpawnsTwoPieces() {
        ObjectManager objectManager = mock(ObjectManager.class);
        ObjectInstance instance = new Sonic3kObjectRegistry().create(spawn(0x1000, 0x1000, 0x08));
        setServices(instance, new ObjectManagerServices(objectManager));
        TestablePlayableSprite player = playerAt(0x1000, 0x1000);

        instance.update(1, player);

        assertEquals(0x0800, player.getXSpeed() & 0xFFFF);
        assertEquals(0x0800, player.getGSpeed() & 0xFFFF);
        assertTrue(((AbstractObjectInstance) instance).isDestroyed());

        ArgumentCaptor<AbstractObjectInstance> childCaptor = ArgumentCaptor.forClass(AbstractObjectInstance.class);
        verify(objectManager, times(2)).addDynamicObjectAfterCurrent(childCaptor.capture());
        List<AbstractObjectInstance> children = childCaptor.getAllValues();
        assertEquals(0x1000, children.get(0).getX());
        assertEquals(0x0FF8, children.get(0).getY());
        assertEquals(0x1000, children.get(1).getX());
        assertEquals(0x1008, children.get(1).getY());
    }

    @Test
    void subtypeSixteenWithBitSevenRequestsLaunchBaseTransition() {
        TransitionServices services = new TransitionServices(mock(ObjectManager.class));
        ObjectInstance instance = new Sonic3kObjectRegistry().create(spawn(0x1000, 0x1000, 0x90));
        setServices(instance, services);
        TestablePlayableSprite player = playerAt(0x1000, 0x1000);

        instance.update(1, player);

        assertEquals(6, services.requestedZone);
        assertEquals(0, services.requestedAct);
        assertTrue(services.deactivateLevelNow);
        verify(services.objectManager, times(4)).addDynamicObjectAfterCurrent(any(AbstractObjectInstance.class));
    }

    private static ObjectSpawn spawn(int x, int y, int subtype) {
        return new ObjectSpawn(x, y, ICZ_SNOW_PILE_ID, subtype, 0, false, 0);
    }

    private static TestablePlayableSprite playerAt(int x, int y) {
        return new TestablePlayableSprite("sonic", (short) x, (short) y);
    }

    private static void setServices(ObjectInstance instance, StubObjectServices services) {
        assertInstanceOf(AbstractObjectInstance.class, instance);
        ((AbstractObjectInstance) instance).setServices(services);
    }

    private static class ObjectManagerServices extends StubObjectServices {
        final ObjectManager objectManager;

        ObjectManagerServices(ObjectManager objectManager) {
            this.objectManager = objectManager;
        }

        @Override
        public ObjectManager objectManager() {
            return objectManager;
        }
    }

    private static final class TransitionServices extends ObjectManagerServices {
        private int requestedZone = -1;
        private int requestedAct = -1;
        private boolean deactivateLevelNow;

        TransitionServices(ObjectManager objectManager) {
            super(objectManager);
        }

        @Override
        public void requestZoneAndAct(int zone, int act, boolean deactivateLevelNow) {
            this.requestedZone = zone;
            this.requestedAct = act;
            this.deactivateLevelNow = deactivateLevelNow;
        }
    }
}
