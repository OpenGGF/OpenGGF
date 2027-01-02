package com.openggf.mods.code;

import com.openggf.control.LogicalInputSnapshot;
import com.openggf.game.GameModule;
import com.openggf.game.GameServiceBundle;
import com.openggf.game.mode.CourseControl;
import com.openggf.game.mode.GameplayFrameController;
import com.openggf.game.patch.*;
import com.openggf.game.rewind.RewindRegistry;
import com.openggf.game.rewind.RewindSnapshottable;
import com.openggf.game.sonic2.Sonic2GameModule;
import com.openggf.io.ModAssetRoot;
import com.openggf.io.ModInputLimits;
import com.openggf.level.objects.authored.AuthoredStageplayService;
import com.openggf.mods.ModRuntimeFindingStore;
import com.openggf.mods.ModStateSaveResult;
import com.openggf.stageplay.StageplayControl;
import com.openggf.stageplay.StageplayDocument;
import com.openggf.stageplay.StageplayPlayback;
import com.openggf.stageplay.StageplayStore;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.*;

import static com.openggf.game.mode.GameplayFrameDisposition.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TestStageplayControllerSharing {
    private final List<Set<String>> disabled = new ArrayList<>();
    private final ModFaultBoundary boundary = new ModFaultBoundary(Map.of(), new ModRuntimeFindingStore(),
            owners -> { disabled.add(owners); return new ModStateSaveResult.Saved(); }, disabled::add);
    private final StageplayPlayback scene = new StageplayPlayback(StageplayDocument.empty("s2", 0, 0, 0, 0, 320, 224));
    private final Mode mode = new Mode();

    private static final class Mode implements GameplayFrameController, RewindSnapshottable<Integer> {
        int ticks, completed, overlays;
        boolean closed, exclusive, fail, failAdmission;
        LogicalInputSnapshot input;

        public String key() { return "mode"; }
        public Integer capture() { return ticks; }
        public void restore(Integer state) { ticks = state; }
        public boolean requiresExclusiveControl() {
            if (failAdmission) throw new IllegalStateException("admission fault");
            return exclusive;
        }
        public boolean beforeTick(CourseControl course, LogicalInputSnapshot live) {
            assertEquals("mode", OwnerCallbackScope.current());
            if (fail) throw new IllegalStateException("mode fault");
            input = live;
            ticks++;
            return true;
        }
        public LogicalInputSnapshot nativeInput(CourseControl course) { return input; }
        public void afterTick(CourseControl course, boolean advanced) { completed++; }
        public boolean capturesKeyboardText() { return true; }
        public boolean presentationPaused() { return true; }
        public boolean allowsDebugRewind() { return false; }
        public void drawOverlay() { overlays++; }
        public void close() { closed = true; }
    }

    private static <T extends GameplayFrameController & RewindSnapshottable<?>> ModRegistrationPlan plan(
            String owner, T controller) {
        var context = new ModContext(owner, "s2", ModAssetRoot.forTests(owner));
        context.registerServiceBundle("session", () ->
                GameServiceBundle.builder().frameController("controller", controller).build());
        return context.freeze();
    }

    private GameModule pair(boolean sceneFirst) {
        GameModule base = mock(GameModule.class, CALLS_REAL_METHODS);
        var first = plan("scene", scene);
        var second = plan("mode", mode);
        return OwnedModServices.decorate(OwnedModServices.decorate(base, sceneFirst ? first : second, boundary),
                sceneFirst ? second : first, boundary);
    }

    @ParameterizedTest @ValueSource(booleans = {true, false})
    void sceneWaitsForEntryThenHandsBackTheNextRowAndBothRewind(boolean sceneFirst) {
        var module = pair(sceneFirst);
        var controller = module.gameplayFrameController();
        var course = mock(CourseControl.class, RETURNS_DEEP_STUBS);
        var live = LogicalInputSnapshot.neutral();
        var registry = new RewindRegistry(null, controller);
        module.rewindAdapters().forEach(registry::register);
        scene.play();
        assertEquals(ADVANCE_NATIVE_INPUT, controller.beforeFrame(course, live));
        controller.afterTick(course, false);
        assertFalse(controller.capturesKeyboardText());
        assertFalse(controller.presentationPaused());
        assertFalse(controller.allowsDebugRewind(), "rewind could cross back into the mode that forbids it");
        controller.drawOverlay();
        var pending = registry.capture();
        scene.cancel();
        assertEquals(HOLD, controller.beforeFrame(course, live));
        assertFalse(controller.capturesKeyboardText(), "the scene owns the entire cancellation row");
        controller.drawOverlay();
        controller.afterTick(course, false);
        assertEquals(0, mode.completed);
        assertEquals(0, mode.overlays);
        assertTrue(controller.capturesKeyboardText());
        assertTrue(controller.presentationPaused());
        assertFalse(controller.allowsDebugRewind());
        assertEquals(ADVANCE_CONTROLLED, controller.beforeFrame(course, live));
        assertSame(live, controller.nativeInput(course));
        controller.afterTick(course, true);
        controller.drawOverlay();
        assertEquals(1, mode.ticks);
        assertEquals(1, mode.completed);
        assertEquals(1, mode.overlays);
        assertFalse(registry.captureCourse().containsKey("mod:mode:services/session/controller"));
        registry.restore(pending);
        assertEquals(0, mode.ticks);
        assertEquals(StageplayControl.Status.REQUESTED, scene.status());
        assertFalse(controller.capturesKeyboardText());
        when(course.objectServices().levelManager().getCompletedProductionLoadGeneration()).thenReturn(1L);
        assertEquals(ADVANCE_CONTROLLED, controller.beforeFrame(course, live));
        controller.afterTick(course, true);
        assertEquals(StageplayControl.Status.CANCELLED, scene.status());
        controller.close();
        assertTrue(mode.closed);
        assertThrows(IllegalStateException.class, scene::play);
        assertTrue(disabled.isEmpty());
    }

    @Test void anIdleSceneObservesTheNewVisitBeforeTheNextRequest() {
        var controller = pair(true).gameplayFrameController();
        var course = mock(CourseControl.class, RETURNS_DEEP_STUBS);
        var level = course.objectServices().levelManager();
        var live = LogicalInputSnapshot.neutral();
        scene.play();
        scene.cancel();
        assertEquals(HOLD, controller.beforeFrame(course, live));
        controller.afterTick(course, false);

        when(level.getCompletedProductionLoadGeneration()).thenReturn(1L);
        assertEquals(ADVANCE_CONTROLLED, controller.beforeFrame(course, live));
        controller.afterTick(course, true);
        scene.play();
        assertEquals(ADVANCE_NATIVE_INPUT, controller.beforeFrame(course, live));
        controller.afterTick(course, false);
        assertEquals(StageplayControl.Status.REQUESTED, scene.status());
        controller.close();
    }

    @Test void authoredTriggerDuringGameplayTakesOverAtTheNextBoundary() throws Exception {
        var document = StageplayDocument.empty("s2", 0, 0, 0, 0, 320, 224);
        try (var assets = ModAssetRoot.inMemory("campaign", Map.of("intro.stageplay",
                StageplayStore.encode(document)), ModInputLimits.production())) {
            var context = new ModContext("campaign", "s2", assets);
            AuthoredStageplayServices.register(context, List.of("intro.stageplay"));
            var base = OwnedModServices.decorate(new Sonic2GameModule(), context.freeze(), boundary);
            var module = OwnedModServices.decorate(base, plan("mode", mode), boundary);
            var controller = module.gameplayFrameController();
            var course = mock(CourseControl.class, RETURNS_DEEP_STUBS);
            var live = LogicalInputSnapshot.neutral();
            assertEquals(ADVANCE_CONTROLLED, controller.beforeFrame(course, live));
            assertTrue(module.getGameService(AuthoredStageplayService.class).play("intro.stageplay", true));
            assertTrue(controller.capturesKeyboardText(), "the trigger cannot change owner mid-frame");
            controller.drawOverlay();
            assertEquals(1, mode.overlays);
            assertSame(live, controller.nativeInput(course));
            controller.afterTick(course, true);
            assertEquals(1, mode.completed);
            assertFalse(controller.capturesKeyboardText());
            assertEquals(ADVANCE_NATIVE_INPUT, controller.beforeFrame(course, live));
            controller.afterTick(course, false);
            assertEquals(1, mode.ticks);
            controller.close();
        }
    }

    @Test void onlyTheThrowingControllerIsQuarantined() {
        var controller = pair(false).gameplayFrameController();
        mode.fail = true;
        var failure = assertThrows(ModFaultBoundary.CallbackAborted.class,
                () -> controller.beforeFrame(mock(CourseControl.class, RETURNS_DEEP_STUBS), LogicalInputSnapshot.neutral()));
        assertEquals("mode", failure.owner());
        assertTrue(boundary.isOwnerAvailable("scene"));
        assertEquals(List.of(Set.of("mode"), Set.of("mode")), disabled);
    }

    private ResolutionResult.LaunchAborted resolvePair() {
        var patches = new ArrayList<RegisteredPatch>();
        for (var plan : List.of(plan("mode", mode), plan("scene", scene))) {
            patches.addAll(ModPatchPlanAssembler.backingFirst(new PatchOwner.Mod(plan.ownerModId()),
                    new ModBackedGamePatch(plan, boundary), List.of()));
        }
        var context = ResolutionContext.forTests(PatchEnablement.ALL_ENABLED, patches, Map.of());
        var result = ModuleResolutionService.forTests(PatchEnablement.ALL_ENABLED).resolve(context,
                new Sonic2GameModule(), new GameplayLaunchRequest("s2", "sonic", List.of()));
        var abort = assertInstanceOf(ResolutionResult.LaunchAborted.class, result);
        if (!mode.failAdmission) assertTrue(context.failures().isEmpty());
        return abort;
    }

    @Test void failureCheckingAnEarlierControllerDoesNotBlameTheIncomingOwner() {
        mode.failAdmission = true;
        var abort = resolvePair();
        assertEquals(Set.of(new PatchOwner.Mod("mode")), abort.failedOwners());
        assertTrue(boundary.isOwnerAvailable("scene"));
    }

    @Test void aRealConflictStopsEvenSkippableBackingPatchesWithoutDisablingEitherOwner() {
        mode.exclusive = true;
        var abort = resolvePair();
        var clash = assertInstanceOf(ControllerConflict.class, abort.cause());
        assertEquals(Set.of("mode", "scene"), Set.of(clash.existing(), clash.incoming()));
        assertTrue(disabled.isEmpty());
    }
}
