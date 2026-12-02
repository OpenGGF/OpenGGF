package com.openggf.tests;

import com.openggf.configuration.*;
import com.openggf.game.*;
import com.openggf.game.session.SessionManager;
import com.openggf.game.rewind.*;
import com.openggf.game.sonic3k.objects.Sonic3kInvisibleBlockObjectInstance;
import com.openggf.game.sonic3k.objects.badniks.*;
import com.openggf.level.objects.*;
import com.openggf.tests.rules.*;
import com.openggf.sprites.NativePositionOps;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import java.util.EnumMap;
import static org.junit.jupiter.api.Assertions.*;

/** Short independent placed-family runs through the production object and rewind owners. */
@RequiresRom(SonicGame.SONIC_3K)
class TestSozBadnikProduction {
    @ParameterizedTest
    @CsvSource({"0,0x330,0x5D4,SkorpBadnikInstance,320,sonic,tails,off",
        "0,0xA30,0xBDC,SandwormBadnikInstance,320,sonic,tails,off",
        "0,0xE50,0xF0,RocknBadnikInstance,320,sonic,tails,off",
        "1,0x180,0x674,SkorpBadnikInstance,320,sonic,tails,off",
        "1,0x550,0x3DC,SandwormBadnikInstance,320,sonic,tails,off",
        "0,0x330,0x5D4,SkorpBadnikInstance,352,tails,none,off",
        "0,0xE50,0xF0,RocknBadnikInstance,400,knuckles,none,off",
        "1,0x180,0x674,SkorpBadnikInstance,528,sonic,'tails,knuckles',off",
        "0,0xA30,0xBDC,SandwormBadnikInstance,800,sonic,sonic,s1",
        "1,0x550,0x3DC,SandwormBadnikInstance,320,sonic,tails,s2",
        "0,0x330,0x5D4,SkorpBadnikInstance,512,knuckles,none,off",
        "1,0x550,0x3DC,SandwormBadnikInstance,640,tails,sonic,off"})
    void placedFamilyBindsAndReplaysThroughChildLifecycle(int act,int x,int y,String family,int width,String character,String followers,String donor) {
        var config=SonicConfigurationService.getInstance();
        var saved=new EnumMap<SonicConfiguration,Object>(SonicConfiguration.class);
        for(var key:SonicConfiguration.values()) if(config.hasSessionOverride(key)) saved.put(key,config.getConfigValue(key));
        try {
            config.clearSessionOverrides();config.setSessionOverride(SonicConfiguration.MAIN_CHARACTER_CODE,character);
            config.setSessionOverride(SonicConfiguration.SIDEKICK_CHARACTER_CODE,followers.equals("none")?"":followers);
            config.setSessionOverride(SonicConfiguration.SCREEN_WIDTH_PIXELS,width);
            config.setSessionOverride(SonicConfiguration.CROSS_GAME_FEATURES_ENABLED,false);
            CrossGameFeatureProvider.getInstance().resetState();SessionManager.clear();TestEnvironment.activeGameplayMode();
            if (!donor.equals("off")) {
                var rom = donor.equals("s1") ? RomTestUtils.ensureSonic1RomAvailable() : RomTestUtils.ensureSonic2RomAvailable();
                assertNotNull(rom);
                config.setSessionOverride(donor.equals("s1") ? SonicConfiguration.SONIC_1_ROM : SonicConfiguration.SONIC_2_ROM,rom.getAbsolutePath());
                config.setSessionOverride(SonicConfiguration.CROSS_GAME_FEATURES_ENABLED,true);
                config.setSessionOverride(SonicConfiguration.CROSS_GAME_SOURCE,donor);
            }
            var builder=HeadlessTestFixture.builder().withSkippedZoneIntro().withZoneAndAct(8,act)
                    .startPosition((short)x,(short)y).startPositionIsCentre().withFreshLevelStartLifecycle();
            if(!donor.equals("off")) builder.withCrossGameDonation(donor);
            var fixture=builder.build();
            SozAcceptanceConfigurations.assertUsableTeam(donor);
            assertEquals(width,fixture.camera().getWidth() & 65535);
            var manager=GameServices.level().getObjectManager();
            boolean bound=false,child=false;
            var recreatedChildren = new java.util.HashSet<String>();
            var registry=fixture.gameplayMode().getRewindRegistry();
            for(int frame=0;frame<180;frame++) {
                var before=registry.capture();fixture.stepFrame(false,false,false,false,false);
                bound |= manager.getActiveObjects().stream().anyMatch(o -> o.getClass().getSimpleName().equals(family));
                child |= manager.getActiveObjects().stream().anyMatch(o -> o.getClass().getEnclosingClass()!=null && o.getClass().getEnclosingClass().getSimpleName().equals(family));
                if(frame==8 || frame==24 || frame==140) {
                    manager.getActiveObjects().stream()
                            .filter(o -> o.getClass().getEnclosingClass()!=null
                                    && o.getClass().getEnclosingClass().getSimpleName().equals(family))
                            .forEach(o -> recreatedChildren.add(o.getClass().getSimpleName()));
                    var after=registry.capture(); manager.setRewindInPlaceRestoreEnabledForTest(false); registry.restore(before); same(before,registry.capture(),family+" restore "+frame);
                    fixture.stepFrame(false,false,false,false,false);same(after,registry.capture(),family+" replay "+frame);
                }
            }
            assertTrue(bound,"production registry binds "+family);assertTrue(child,"production allocates children "+family);
            if (family.equals("RocknBadnikInstance"))
                assertTrue(recreatedChildren.containsAll(java.util.Set.of("Shell", "Legs")),
                        "both levels of the Rockn graph must undergo recreation: " + recreatedChildren);
            if (family.equals("SandwormBadnikInstance"))
                assertTrue(recreatedChildren.contains("Segment"), "segment owner graph must undergo recreation");
        } finally {
            CrossGameFeatureProvider.getInstance().resetState();config.clearSessionOverrides();saved.forEach(config::setSessionOverride);
            config.resolveDisplayAspect();SessionManager.clear();TestEnvironment.activeGameplayMode();
        }
    }
    @ParameterizedTest
    @CsvSource({"SkorpBadnikInstance,0x350,0x5D4", "SandwormBadnikInstance,0xA50,0xBDC",
            "RocknBadnikInstance,0xE60,0xF0"})
    void managerRetirementDetachesChildrenBeforeTheirNextDispatch(String family,int x,int y) {
        var fixture=HeadlessTestFixture.builder().withSkippedZoneIntro().withZoneAndAct(8,0)
                .startPosition((short)x,(short)y).startPositionIsCentre()
                .withFreshLevelStartLifecycle().build();
        var manager=GameServices.level().getObjectManager();
        var spawn=new ObjectSpawn(x,y,0x94,0xFE,0,false,0);
        AbstractObjectInstance owner=switch(family) {
            case "SkorpBadnikInstance" -> new SkorpBadnikInstance(spawn);
            case "SandwormBadnikInstance" -> new SandwormBadnikInstance(spawn);
            default -> new RocknBadnikInstance(spawn);
        };
        manager.addDynamicObject(owner);
        for(int i=0;i<30;i++) fixture.stepFrame(false,false,false,false,false);
        final int slot=owner.getSlotIndex();
        var registry=fixture.gameplayMode().getRewindRegistry();
        var before=registry.capture();
        // Retire between object passes, as post-object touch conversion can do.
        manager.removeDynamicObject(owner);
        manager.validateRewindReferenceClosure();
        fixture.stepFrame(false,false,false,false,false);
        var after=registry.capture();
        manager.setRewindInPlaceRestoreEnabledForTest(false);
        registry.restore(before);
        owner=manager.getActiveObjects().stream().filter(AbstractObjectInstance.class::isInstance)
                .map(AbstractObjectInstance.class::cast).filter(o -> o.getSlotIndex()==slot)
                .findFirst().orElseThrow();
        manager.removeDynamicObject(owner);
        manager.validateRewindReferenceClosure();
        fixture.stepFrame(false,false,false,false,false);
        same(after,registry.capture(),family+" retirement forward replay");
    }

    @Test
    void sandwormBodyKeepsItsSlotThroughTheOffscreenDeleteMarker() {
        var fixture = HeadlessTestFixture.builder().withSkippedZoneIntro().withZoneAndAct(8, 0)
                .startPosition((short) 0xA30, (short) 0xBDC).startPositionIsCentre()
                .withFreshLevelStartLifecycle().build();
        fixture.stepIdleFrames(12);
        var manager = GameServices.level().getObjectManager();
        var body = manager.getActiveObjects().stream()
                .filter(object -> object.getName().equals("SandwormSegment"))
                .map(AbstractObjectInstance.class::cast)
                .findFirst().orElseThrow();
        AbstractObjectInstance parent = manager.activeObjectsOfType(SandwormBadnikInstance.class).stream()
                .filter(object -> object.getX() == body.getX())
                .findFirst().orElseThrow();
        int parentSlot = parent.getSlotIndex();
        int slot = body.getSlotIndex();
        int y = body.getY();
        int cameraX = body.getX() + 0x180;
        fixture.camera().setX((short) cameraX);

        manager.update(cameraX, fixture.sprite(), java.util.List.of(), 12, false);
        assertEquals(0x95, manager.objectIdInSlot(slot), "the parent retirement installs flicker in place");
        assertEquals(y, body.getY(), "the newly installed routine moves on its next dispatch");
        assertEquals(0x0008, ((RomObjectCodePointerProvider) body).romObjectCodePointerHighWord());
        assertEquals(0x95, manager.objectIdInSlot(parentSlot));
        assertEquals(0x0001, ((RomObjectCodePointerProvider) parent).romObjectCodePointerHighWord());

        manager.update(cameraX, fixture.sprite(), java.util.List.of(), 13, false);
        assertEquals(y - 1, body.getY(), "Obj_FlickerMove moves before testing its range");
        assertEquals(0x95, manager.objectIdInSlot(slot), "Go_Delete_Sprite_3 leaves the slot occupied");
        assertEquals(0x0001, ((RomObjectCodePointerProvider) body).romObjectCodePointerHighWord());
        assertFalse(manager.occupiedDynamicSlotIds().containsKey(parentSlot), "the parent delete ran");

        var registry = fixture.gameplayMode().getRewindRegistry();
        var pending = registry.capture();
        manager.update(cameraX, fixture.sprite(), java.util.List.of(), 14, false);
        assertFalse(manager.occupiedDynamicSlotIds().containsKey(slot), "Delete_Current_Sprite clears the slot");

        manager.setRewindInPlaceRestoreEnabledForTest(false);
        registry.restore(pending);
        var restored = manager.getActiveObjects().stream()
                .filter(AbstractObjectInstance.class::isInstance)
                .map(AbstractObjectInstance.class::cast)
                .filter(object -> object.getSlotIndex() == slot)
                .findFirst().orElseThrow();
        assertNotSame(body, restored);
        assertEquals(0x0001, ((RomObjectCodePointerProvider) restored).romObjectCodePointerHighWord());
        manager.update(cameraX, fixture.sprite(), java.util.List.of(), 14, false);
        assertFalse(manager.occupiedDynamicSlotIds().containsKey(slot), "restored marker clears on the same dispatch");
    }

    @Test
    void shellRiderKeepsPushAfterMovingAwayFromInvisibleBlock() {
        var fixture = HeadlessTestFixture.builder().withSkippedZoneIntro().withZoneAndAct(8, 0)
                .startPosition((short) 0xE50, (short) 0xF0).startPositionIsCentre()
                .withFreshLevelStartLifecycle().build();
        fixture.stepIdleFrames(8);
        var manager = GameServices.level().getObjectManager();
        var shell = manager.getActiveObjects().stream()
                .filter(object -> object.getName().equals("RocknShell"))
                .findFirst().orElseThrow();
        var player = fixture.sprite();
        int centreY = shell.getY() - 0x11 - player.getYRadius();
        var block = manager.createDynamicObject(() -> new Sonic3kInvisibleBlockObjectInstance(
                new ObjectSpawn(shell.getX() + 13, centreY - 22, 0x28, 0x10, 0, false, 0)));
        manager.forceRidingObjectForBootstrap(player, shell);
        NativePositionOps.writeXPosResetSubpixel(player, shell.getX());
        NativePositionOps.writeYPosResetSubpixel(player, centreY);
        player.setAir(false);
        player.setPushing(false);
        player.setXSpeed((short) -0x280);
        player.setGSpeed((short) -0x280);
        player.setYSpeed((short) 0);

        block.snapshotPreUpdatePosition();
        manager.processImmediateInlineSolidCheckpoint(block, player, java.util.List.of());
        assertEquals(block.getX() - 27, player.getCentreX(), "the underside edge separates sideways");
        assertEquals(-0x280, player.getXSpeed(), "moving away preserves velocity");
        assertTrue(player.getPushing(), "loc_1E06E sets push after the grounded squash-edge escape");

        shell.snapshotPreUpdatePosition();
        manager.processImmediateInlineSolidCheckpoint(shell, player, java.util.List.of());
        assertSame(shell, manager.getRidingObject(player));
        assertTrue(player.getPushing(), "the later shell ride preserves the earlier block's push");
    }

    @ParameterizedTest
    @CsvSource({"3,0", "0,56"})
    void rocknShellLeftContactStopsInertiaOnlyDuringSeparation(int penetration, int expectedGroundSpeed) {
        var fixture = HeadlessTestFixture.builder().withSkippedZoneIntro().withZoneAndAct(8, 0)
                .startPosition((short) 0xE50, (short) 0xF0).startPositionIsCentre()
                .withFreshLevelStartLifecycle().build();
        fixture.stepIdleFrames(8);
        var manager = GameServices.level().getObjectManager();
        var shell = manager.getActiveObjects().stream()
                .filter(object -> object.getName().equals("RocknShell"))
                .findFirst().orElseThrow();
        var player = fixture.sprite();
        player.setAir(true);
        player.setOnObject(false);
        int leftEdge = shell.getX() - 0x23;
        int centreY = shell.getY() - 0x10 - player.getYRadius() + 1;
        NativePositionOps.writeXPosResetSubpixel(player, leftEdge + penetration);
        NativePositionOps.writeYPosResetSubpixel(player, centreY);
        player.setXSpeed((short) 0);
        player.setGSpeed((short) 0x38);
        player.setYSpeed((short) 0xA8);

        shell.snapshotPreUpdatePosition();
        manager.processImmediateInlineSolidCheckpoint(shell, player, java.util.List.of());

        assertEquals(leftEdge, player.getCentreX());
        assertEquals(centreY, player.getCentreY());
        assertEquals(0xA8, player.getYSpeed());
        assertEquals(expectedGroundSpeed, player.getGSpeed());
        assertTrue(player.getAir());
        assertFalse(player.getPushing());
    }

    @Test
    void poweredSkorpExplosionKeepsContactUntilItsSlotExecutes() {
        var fixture = HeadlessTestFixture.builder().withSkippedZoneIntro().withZoneAndAct(8, 0)
                .startPosition((short) 0x330, (short) 0x5A4).startPositionIsCentre()
                .withFreshLevelStartLifecycle().build();
        fixture.stepIdleFrames(6);
        var manager = GameServices.level().getObjectManager();
        var skorp = manager.activeObjectsOfType(SkorpBadnikInstance.class).getFirst();
        var player = fixture.sprite();
        NativePositionOps.writeXPosResetSubpixel(player, skorp.getX());
        NativePositionOps.writeYPosResetSubpixel(player, skorp.getY() - 18);
        player.setAir(true);
        player.setRolling(true);
        player.setAnimationId(2);
        player.setYSpeed((short) 0x38);
        player.resetBadnikChain();
        int score = GameServices.gameState().getScore();
        int slot = skorp.getSlotIndex();

        manager.snapshotTouchResponseState(true);
        manager.poweredAttacks().apply(player);
        assertTrue(skorp.isDestroyed());
        assertEquals(0x38, player.getYSpeed());
        assertEquals(score + 100, GameServices.gameState().getScore());
        var explosion = manager.activeObjectsOfType(ExplosionObjectInstance.class).stream()
                .filter(object -> object.getSlotIndex() == slot).findFirst().orElseThrow();


        var registry = fixture.gameplayMode().getRewindRegistry();
        var pending = registry.capture();
        manager.runTouchResponsesForPlayer(player, 7, true);
        assertEquals(-0x38, player.getYSpeed());
        assertEquals(score + 300, GameServices.gameState().getScore());


        manager.setRewindInPlaceRestoreEnabledForTest(false);
        registry.restore(pending);
        var restored = manager.activeObjectsOfType(ExplosionObjectInstance.class).stream()
                .filter(object -> object.getSlotIndex() == slot).findFirst().orElseThrow();
        assertNotSame(explosion, restored);
        manager.runTouchResponsesForPlayer(player, 7, true);
        assertEquals(-0x38, player.getYSpeed());
        assertEquals(score + 300, GameServices.gameState().getScore());

        restored.update(7, player);
        player.setYSpeed((short) 0x38);
        manager.runTouchResponsesForPlayer(player, 8, true);
        assertEquals(0x38, player.getYSpeed());
        assertEquals(score + 300, GameServices.gameState().getScore());
    }

    private static void same(CompositeSnapshot expected,CompositeSnapshot actual,String label) {
        assertEquals(expected.entries().keySet(),actual.entries().keySet(),label);
        for(String key:expected.entries().keySet()) {
            var diff=RewindSnapshotDiff.diffKey(key,expected.get(key),actual.get(key));
            assertTrue(diff.isEmpty(),label+" "+key+": "+diff);
        }
    }
}
