package com.openggf.sprites.playable;

import com.openggf.configuration.*;
import com.openggf.game.GameServices;
import com.openggf.game.session.SessionManager;
import com.openggf.game.sonic3k.objects.SozPushableRockObjectInstance;
import com.openggf.game.sonic3k.objects.Sonic3kSpringObjectInstance;
import com.openggf.game.sonic3k.objects.SszSolidCloudObjectInstance;
import com.openggf.game.sonic3k.objects.SszSwingingCarrierBarObjectInstance;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.tests.*;
import com.openggf.tests.rules.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

@RequiresRom(SonicGame.SONIC_3K)
class TestS3kLiveInteractSlotProduction {
    @AfterEach void reset(){SonicConfigurationService.getInstance().clearSessionOverrides();SessionManager.clear();}

    @Test
    void vanishedSandwormWarningStillSuppliesThePreviousInteractWord() {
        var config = SonicConfigurationService.getInstance();
        config.clearSessionOverrides();
        config.setSessionOverride(SonicConfiguration.MAIN_CHARACTER_CODE, "sonic");
        config.setSessionOverride(SonicConfiguration.SIDEKICK_CHARACTER_CODE, "tails");
        SessionManager.clear();
        TestEnvironment.activeGameplayMode();
        var fixture = HeadlessTestFixture.builder().withSkippedZoneIntro().withZoneAndAct(8, 1)
                .startPosition((short) 0x550, (short) 0x3DC).startPositionIsCentre()
                .withFreshLevelStartLifecycle().build();
        fixture.stepIdleFrames(8);
        var manager = GameServices.level().getObjectManager();
        var warning = manager.getActiveObjects().stream()
                .filter(object -> object.getName().equals("SandwormSand"))
                .map(AbstractObjectInstance.class::cast)
                .findFirst().orElseThrow();
        var tails = GameServices.sprites().getSidekicks().getFirst();
        var cpu = tails.getCpuController();
        cpu.setInitialState(SidekickCpuController.State.NORMAL);
        // A previous ride left interact pointing at the slot now used by the warning.
        int slot = warning.getSlotIndex();
        tails.setInteractSlotIndex(slot);
        tails.setOnObject(true);
        tails.setRenderFlagOnScreen(true);
        cpu.update(1);
        assertEquals(8, cpu.getDiagnosticInteractId(),
                "sub_13EFC latches the warning's live code word through the retained slot");

        tails.setOnObject(false);
        manager.removeDynamicObject(warning);
        cpu.update(2);
        assertEquals(slot, tails.getInteractSlotIndex());
        assertEquals(8, cpu.getDiagnosticInteractId(), "off-object CPU passes preserve the word");

        // A later non-solid controller raises OnObj without replacing interact.
        tails.setOnObject(true);
        tails.setAir(true);
        tails.setRenderFlagOnScreen(false);
        cpu.update(3);
        assertEquals(SidekickCpuController.State.CATCH_UP_FLIGHT, cpu.getState());
        assertEquals(0x7F00, tails.getCentreX() & 0xFFFF);
    }

    @Test
    void offscreenCloudLandingComparesAgainstThePreviousCarrierWord() {
        var config = SonicConfigurationService.getInstance();
        config.clearSessionOverrides();
        config.setSessionOverride(SonicConfiguration.MAIN_CHARACTER_CODE, "sonic");
        config.setSessionOverride(SonicConfiguration.SIDEKICK_CHARACTER_CODE, "tails");
        SessionManager.clear();
        TestEnvironment.activeGameplayMode();
        HeadlessTestFixture.builder().withZoneAndAct(10, 0).build();

        var manager = GameServices.level().getObjectManager();
        var bar = new SszSwingingCarrierBarObjectInstance(new ObjectSpawn(0x400, 0x400, 0, 0, 0, false, 0));
        var cloud = SszSolidCloudObjectInstance.forRow(0);
        manager.addDynamicObject(bar);
        manager.addDynamicObject(cloud);
        var tails = GameServices.sprites().getRegisteredSidekicks().getFirst();
        var cpu = tails.getCpuController();
        cpu.setInitialState(SidekickCpuController.State.NORMAL);
        tails.setLatchedSolidObject(0, bar);
        tails.setOnObject(true);
        tails.setRenderFlagOnScreen(true);
        cpu.update(1);
        assertEquals(4, cpu.getDiagnosticInteractId());

        tails.setLatchedSolidObject(0, cloud);
        tails.setRenderFlagOnScreen(false);
        cpu.update(2);

        assertEquals(2, cpu.getDiagnosticRomCpuRoutine());
        assertEquals(0x7F00, tails.getCentreX() & 0xFFFF);
        assertEquals(4, cpu.getDiagnosticInteractId());
    }

    @ParameterizedTest @ValueSource(ints={4,2,0,-1})
    void nativeWordComparisonUsesCurrentOccupantAfterSlotReuse(int replacementWord) {
        var config=SonicConfigurationService.getInstance();config.clearSessionOverrides();
        config.setSessionOverride(SonicConfiguration.MAIN_CHARACTER_CODE,"sonic");
        config.setSessionOverride(SonicConfiguration.SIDEKICK_CHARACTER_CODE,"tails");
        SessionManager.clear();TestEnvironment.activeGameplayMode();
        var f=HeadlessTestFixture.builder().withZoneAndAct(8,0).build();
        // Initialize the ordinary player-owned shield graph before graph snapshots.
        f.stepFrame(false,false,false,false,false);
        var tails=GameServices.sprites().getSidekicks().getFirst();
        var manager=GameServices.level().getObjectManager();
        var original=new SozPushableRockObjectInstance(new ObjectSpawn(0x400,0x400,0x3E,0,0,false,0));
        manager.addDynamicObject(original);
        // Native interact survives after solid cleanup; a non-solid controller
        // (such as SOZ quicksand) can subsequently set Status_OnObj again.
        tails.setLatchedSolidObject(0x3E,original);tails.setOnObject(true);
        int slot=tails.getInteractSlotIndex();var cpu=tails.getCpuController();
        cpu.setInitialState(SidekickCpuController.State.NORMAL);
        tails.setRenderFlagOnScreen(true);cpu.update(1);
        assertEquals(4,cpu.getDiagnosticInteractId());
        manager.removeDynamicObject(original);
        if(replacementWord==4)manager.addDynamicObjectAtSlot(new SozPushableRockObjectInstance(new ObjectSpawn(0x500,0x400,0x3E,0,0,false,0)),slot);
        if(replacementWord==2)manager.addDynamicObjectAtSlot(new Sonic3kSpringObjectInstance(new ObjectSpawn(0x500,0x400,0x07,0,0,false,0)),slot);
        tails.setOnObject(true);tails.setAir(true);
        if(replacementWord==-1) {
            tails.setRenderFlagOnScreen(true);cpu.update(2);
            assertEquals(0,cpu.getDiagnosticInteractId(),"onscreen refresh observes empty SST word zero");
        }
        tails.setRenderFlagOnScreen(false);
        assertTrue(tails.isLatchedSolidObjectReleased());
        var registry=f.gameplayMode().getRewindRegistry();var before=registry.capture();
        cpu.update(2);
        assertEquals((replacementWord==4||replacementWord==-1)?SidekickCpuController.State.NORMAL:SidekickCpuController.State.CATCH_UP_FLIGHT,cpu.getState());
        var after=registry.capture();manager.setRewindInPlaceRestoreEnabledForTest(false);
        registry.restore(before);tails.getCpuController().update(2);var replay=registry.capture();
        assertEquals(after.entries().keySet(),replay.entries().keySet());
        for(var key:after.entries().keySet()) {
            var diff=com.openggf.game.rewind.RewindSnapshotDiff.diffKey(key,after.get(key),replay.get(key));
            assertTrue(diff.isEmpty(),key+": "+diff);
        }
    }
}
