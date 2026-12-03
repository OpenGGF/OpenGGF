package com.openggf.game.sonic3k.objects;

import com.openggf.configuration.*;
import com.openggf.game.*;
import com.openggf.game.session.SessionManager;
import com.openggf.game.sonic3k.constants.Sonic3kConstants;
import com.openggf.game.sonic3k.resources.S3kRuntimeArtCoordinator;
import com.openggf.game.timing.HardwareWorkKind;
import com.openggf.game.rewind.*;
import com.openggf.level.objects.*;
import com.openggf.tests.*;
import com.openggf.tests.rules.*;
import org.junit.jupiter.api.Test;
import java.util.EnumMap;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

/** Positioned boss injection; arena-event admission is verified by the owning event tests. */
@RequiresRom(SonicGame.SONIC_3K)
class TestSozMinibossProduction {
    @Test void productionAwakeningArtJobsAndChildGraphReplayExactly(){
        var config=SonicConfigurationService.getInstance();var saved=new EnumMap<SonicConfiguration,Object>(SonicConfiguration.class);
        for(var key:SonicConfiguration.values())if(config.hasSessionOverride(key))saved.put(key,config.getConfigValue(key));
        try{
            config.clearSessionOverrides();config.setSessionOverride(SonicConfiguration.MAIN_CHARACTER_CODE,"sonic");
            config.setSessionOverride(SonicConfiguration.SIDEKICK_CHARACTER_CODE,"tails");
            config.setSessionOverride(SonicConfiguration.SCREEN_WIDTH_PIXELS,320);
            config.setSessionOverride(SonicConfiguration.CROSS_GAME_FEATURES_ENABLED,false);
            CrossGameFeatureProvider.getInstance().resetState();SessionManager.clear();TestEnvironment.activeGameplayMode();
            var fixture=HeadlessTestFixture.builder().withSkippedZoneIntro().withZoneAndAct(8,0).startPosition((short)0x4380,(short)0x980).startPositionIsCentre().withFreshLevelStartLifecycle().build();
            fixture.sprite().setRingCount(99);
            var manager=GameServices.level().getObjectManager();
            var placed=manager.createDynamicObject(()->new Sonic3kObjectRegistry().create(new ObjectSpawn(0x439D,0x9F7,0x97,0,0,false,0)));
            assertInstanceOf(SozMinibossInstance.class,placed,"locked-on $97 registry binding");
            assertNotNull(GameServices.level().getObjectRenderManager().getRenderer(com.openggf.game.sonic3k.Sonic3kObjectArtKeys.SOZ_MINIBOSS));
            var registry=fixture.gameplayMode().getRewindRegistry();boolean parts=false;
            for(int tick=0;tick<650;tick++){
                var before=registry.capture();fixture.stepFrame(false,false,false,false,false);
                parts|=manager.getActiveObjects().stream().filter(SozMinibossChild.class::isInstance).count()>=10;
                if(tick==30 || tick==130 || tick==250 || tick==480){
                    var after=registry.capture();manager.setRewindInPlaceRestoreEnabledForTest(false);registry.restore(before);
                    same(before,registry.capture(),"restore "+tick);fixture.stepFrame(false,false,false,false,false);same(after,registry.capture(),"replay "+tick);
                }
            }
            assertTrue(parts,"placed production scene reaches articulated eight-part body");
        }finally{CrossGameFeatureProvider.getInstance().resetState();config.clearSessionOverrides();saved.forEach(config::setSessionOverride);config.resolveDisplayAspect();SessionManager.clear();TestEnvironment.activeGameplayMode();}
    }
    @Test void saturatedFifoKeepsTheBossInInitUntilBothArchivesFit() throws Exception {
        var fixture = HeadlessTestFixture.builder()
                .withZoneAndAct(8, 0)
                .withSkippedZoneIntro()
                .build();
        var services = TestEnvironment.objectServices();
        var queue = S3kRuntimeArtCoordinator.from(services).moduleQueue();
        var physical = services.kosinskiModuleQueue();

        for (int i = 0; i < 120 && (!physical.isIdle() || !queue.hasCapacityFor(4)); i++) {
            fixture.stepIdleFrames(1);
        }
        assertTrue(physical.isIdle());
        assertTrue(queue.hasCapacityFor(4));
        for (int i = 0; i < 3; i++) {
            assertTrue(S3kRuntimeArtCoordinator.queueGlobalPatternModule(
                    services, Sonic3kConstants.ART_KOSM_STARPOST_STARS1_ADDR,
                    (Sonic3kConstants.ARTTILE_STARPOST + 8) * 32));
        }

        var boss = new SozMinibossInstance(new ObjectSpawn(0x439D, 0x9F7, 0x97, 0, 0, false, 0));
        boss.setServices(services);
        var queuedBefore = physical.queuedArchives();
        var pendingBefore = services.hardwareTiming().pendingHandles();
        boss.update(0, fixture.sprite());
        assertEquals(0, boss.phase(), "The wake-up timer starts with both submissions");
        assertEquals(queuedBefore, physical.queuedArchives());
        assertEquals(pendingBefore, services.hardwareTiming().pendingHandles());

        for (int i = 0; i < 30 && !queue.hasCapacityFor(2); i++) {
            fixture.stepIdleFrames(1);
        }
        assertTrue(queue.hasCapacityFor(2));
        boss.update(1, fixture.sprite());
        assertEquals(1, boss.phase());

        var sources = List.of(
                Sonic3kConstants.ART_KOSM_SOZ_MINIBOSS_ADDR,
                Sonic3kConstants.ART_KOSM_SOZ_MINIBOSS_SAND_ADDR);
        assertEquals(sources, physical.queuedArchives().stream()
                .map(archive -> archive.archiveAddress())
                .filter(sources::contains)
                .toList());
        var admitted = services.hardwareTiming().pendingHandles().stream()
                .filter(handle -> handle.kind() == HardwareWorkKind.KOS_MODULE_QUEUE)
                .map(queue::descriptor)
                .filter(descriptor -> sources.contains(descriptor.sourceAddress()))
                .toList();
        assertEquals(sources, admitted.stream().map(descriptor -> descriptor.sourceAddress()).toList());
        assertEquals(List.of(0x3B5 * 32, 0x4F3 * 32),
                admitted.stream().map(descriptor -> descriptor.destinationAddress()).toList());
        boss.update(2, fixture.sprite());
        assertEquals(admitted, services.hardwareTiming().pendingHandles().stream()
                .filter(handle -> handle.kind() == HardwareWorkKind.KOS_MODULE_QUEUE)
                .map(queue::descriptor)
                .filter(descriptor -> sources.contains(descriptor.sourceAddress()))
                .toList());
    }

    private static void same(CompositeSnapshot expected,CompositeSnapshot actual,String label){
        assertEquals(expected.entries().keySet(),actual.entries().keySet());
        for(String key:expected.entries().keySet()){var diff=RewindSnapshotDiff.diffKey(key,expected.get(key),actual.get(key));assertTrue(diff.isEmpty(),label+" "+key+": "+diff);}
    }
}
