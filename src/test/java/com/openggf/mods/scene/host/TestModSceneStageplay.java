package com.openggf.mods.scene.host;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.openggf.control.InputHandler;
import com.openggf.control.LogicalInputSnapshot;
import com.openggf.control.PhysicalInput;
import com.openggf.control.PlayerInputState;
import com.openggf.io.ModAssetRoot;
import com.openggf.io.DirectoryAccess;
import com.openggf.io.ModInputLimits;
import com.openggf.mods.ModRuntimeFindingStore;
import com.openggf.mods.ModStateSaveResult;
import com.openggf.mods.code.ModContextTestAccess;
import com.openggf.mods.code.ModFaultBoundary;
import com.openggf.mods.scene.ModScene;
import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneContext;
import com.openggf.stageplay.StageplayCutscene;
import com.openggf.stageplay.StageplayCutsceneRun;
import com.openggf.stageplay.StageplayDocument;
import com.openggf.stageplay.StageplayStore;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * A full-screen mod scene plays an owned Stageplay cutscene through the real scene host and gets
 * control back on the same scene instance, with one result per request.
 */
class TestModSceneStageplay {
    private static final int DURATION = 30;

    @TempDir
    Path temp;

    /** A scene that asks for the cutscene on its first update and records everything the host does. */
    private static class StoryScene implements ModScene {
        final StageplayCutscene cutscene;
        final boolean skippable;
        final List<String> calls = new ArrayList<>();
        final List<StageplayCutscene.Result> results = new ArrayList<>();
        final List<SceneContext> contexts = new ArrayList<>();
        final List<ModScene> receivers = new ArrayList<>();
        boolean requested;

        StoryScene(StageplayCutscene cutscene, boolean skippable) {
            this.cutscene = cutscene;
            this.skippable = skippable;
        }

        @Override public void enter(SceneContext ctx) { contexts.add(ctx); }
        @Override public void update(SceneContext ctx) {
            calls.add("update");
            if (!requested) { requested = true; ctx.playStageplay(cutscene, skippable); }
        }
        @Override public void draw(SceneContext ctx, SceneCanvas canvas) { calls.add("draw"); }
        @Override public void stageplayEnded(SceneContext ctx, StageplayCutscene.Result result) {
            calls.add("ended");
            contexts.add(ctx);
            receivers.add(this);
            results.add(result);
            assertEquals(0, ctx.input().player1().heldMask());
        }
    }

    /** Records the stage lifecycle the run drives. */
    private static final class FakeStage implements StageplayCutsceneRun.Stage {
        final List<Integer> frames = new ArrayList<>();
        int prepared, stopped, closed;

        @Override public void prepare() { prepared++; }
        @Override public void frame(int frame) { frames.add(frame); }
        @Override public void draw(int frame, float[] projection, int[] viewport) { }
        @Override public void stop() { stopped++; }
        @Override public void close() { closed++; }
    }

    @Test
    void completedCutsceneResumesTheSameSceneOnceAfterEveryFrame() throws Exception {
        var cutscene = load("islands");
        var stage = new FakeStage();
        var scene = new StoryScene(cutscene, true);
        var host = host(scene, stage);

        host.update(input(false));                 // scene update requests the cutscene
        for (int tick = 0; tick < DURATION; tick++) {
            host.update(input(false));
            host.draw(null, null);
            assertTrue(scene.results.isEmpty(), "result before the last frame");
        }
        assertEquals(List.of("update"), scene.calls, "scene must not update or draw while the cutscene plays");
        host.update(input(false));                 // the tick after the last frame ends it

        assertEquals(1, scene.results.size());
        var result = scene.results.getFirst();
        assertEquals(new StageplayCutscene.Result("stageplay/intro.stageplay", StageplayCutscene.Outcome.COMPLETED, DURATION, ""), result);
        assertSame(scene.contexts.getFirst(), scene.contexts.get(1), "same scene context");
        assertSame(scene, scene.receivers.getFirst(), "same scene instance");
        assertEquals(1, stage.prepared);
        assertEquals(1, stage.stopped, "driver music restored once");
        assertEquals(1, stage.closed);
        assertEquals(DURATION, stage.frames.size());

        host.update(input(false));
        host.draw(null, null);
        assertEquals(List.of("update", "ended", "update", "draw"), scene.calls, "scene resumes; result delivered once");
        assertNull(host.stageplayDialogue());
        host.close();
        assertEquals(1, stage.closed, "closing after the result does not release the stage twice");
    }

    @Test
    void startSkipsASkippableCutsceneAndInputDoesNotLeakIntoTheScene() throws Exception {
        var stage = new FakeStage();
        var scene = new StoryScene(load("islands"), true);
        var host = host(scene, stage);
        host.update(input(false));
        for (int tick = 0; tick < 5; tick++) host.update(input(false));
        host.update(input(true));

        assertEquals(1, scene.results.size());
        var result = scene.results.getFirst();
        assertEquals(StageplayCutscene.Outcome.SKIPPED, result.outcome());
        assertEquals(5, result.frames());
        assertEquals(1, stage.stopped);
        assertEquals(1, stage.closed);
        assertSame(scene.contexts.getFirst(), scene.contexts.get(1));

        // Start is ignored when the scene asked for an unskippable cutscene.
        var locked = new StoryScene(load("islands"), false);
        var lockedHost = host(locked, new FakeStage());
        lockedHost.update(input(false));
        for (int tick = 0; tick <= DURATION; tick++) lockedHost.update(input(true));
        assertEquals(StageplayCutscene.Outcome.COMPLETED, locked.results.getFirst().outcome());
    }

    @Test
    void cutsceneNeedingAnUnsuppliedRomReturnsFailedToTheSameScene() throws Exception {
        var stage = new FakeStage();
        var scene = new StoryScene(load("islands"), true);
        var host = host(scene, stage, List.of("s1", "s2"));    // the scene's set is Sonic 3 & Knuckles
        host.update(input(false));
        host.update(input(false));

        assertEquals(1, scene.results.size());
        var result = scene.results.getFirst();
        assertEquals(StageplayCutscene.Outcome.FAILED, result.outcome());
        assertEquals(0, result.frames());
        assertEquals("Supply the s3k ROM to play stageplay/intro.stageplay", result.failure());
        assertEquals(0, stage.prepared, "no stage starts without its ROM");
        assertSame(scene.contexts.getFirst(), scene.contexts.get(1));
        assertTrue(host.isOpen(), "a cutscene failure does not close the scene");
        host.update(input(false));
        assertEquals(List.of("update", "ended", "update"), scene.calls);

        // The live stage with no ROM library to draw the set fails the same way, through production code.
        var live = new StoryScene(load("islands"), true);
        var liveHost = new ModSceneHost();
        liveHost.open(ModContextTestAccess.ownedScene("islands", () -> live, boundary()),
                new SceneServices(null, null, temp, null, () -> { }, () -> { }), 320, 224);
        liveHost.update(input(false));
        liveHost.update(input(false));
        assertEquals(StageplayCutscene.Outcome.FAILED, live.results.getFirst().outcome());
        assertEquals(0, live.results.getFirst().frames());
        assertEquals("This scene has no ROM library or audio for Stageplay", live.results.getFirst().failure());
    }

    @Test
    void malformedSceneFailsAtRegistrationAndAnotherModsCutsceneIsRejected() throws Exception {
        Path dir = Files.createDirectories(temp.resolve("mods/broken/stageplay"));
        Files.writeString(dir.resolve("intro.stageplay"), "{\"version\":");
        try (ModAssetRoot assets = ModAssetRoot.snapshotDirectory(temp.resolve("mods"), dir.getParent(),
                ModInputLimits.production(), DirectoryAccess.TEST)) {
            var context = ModContextTestAccess.openContext("broken", "s3k", assets);
            assertThrows(IOException.class, () -> StageplayCutscene.load(context, "stageplay/intro.stageplay"));
            assertThrows(IOException.class, () -> StageplayCutscene.load(context, "stageplay/missing.stageplay"));
        }

        var foreign = new StoryScene(load("someone-else"), true);
        var host = host(foreign, new FakeStage());
        assertThrows(ModFaultBoundary.CallbackAborted.class, () -> host.update(input(false)));
        assertTrue(!host.isOpen(), "a creator fault closes the scene");
    }

    @Test
    void cutsceneCannotStartWhileARunPlaysBehindTheScene() throws Exception {
        var cutscene = load("islands");
        var launches = new ArrayList<String>();
        var gameplay = new com.openggf.mods.scene.SceneGameplay() {
            @Override public List<String> availableGames() { return List.of("s2"); }
            @Override public com.openggf.mods.run.RunHandle launch(com.openggf.mods.run.RunSpec spec,
                    com.openggf.mods.run.RunHost runHost) { throw new AssertionError("not used"); }
            @Override public com.openggf.mods.run.RunHandle launchBehind(com.openggf.mods.run.RunSpec spec,
                    com.openggf.mods.run.RunHost runHost) {
                launches.add("behind");
                return mock(com.openggf.mods.run.RunHandle.class);
            }
        };
        var failures = new ArrayList<RuntimeException>();
        var phase = new int[] {0};
        var scene = new StoryScene(cutscene, true) {
            @Override public void update(SceneContext ctx) {
                calls.add("update");
                if (phase[0] == 0) {
                    ctx.gameplay().launchBehind(null, null);
                    try { ctx.playStageplay(cutscene, true); }
                    catch (IllegalStateException expected) { failures.add(expected); }
                } else if (phase[0] == 1) {
                    ctx.playStageplay(cutscene, true);
                    try { ctx.gameplay().launchBehind(null, null); }
                    catch (IllegalStateException expected) { failures.add(expected); }
                }
                phase[0]++;
            }
        };
        var stage = new FakeStage();
        var host = new ModSceneHost();
        host.useStageplayRuns((handle, skippable, services) ->
                new StageplayCutsceneRun(handle, skippable, List.of("s3k"), () -> stage));
        host.open(ModContextTestAccess.ownedScene("islands", () -> scene, boundary()),
                new SceneServices(null, null, temp, null, () -> { }, () -> { }, null, gameplay), 320, 224);

        host.update(input(false));                 // run launched behind; cutscene refused
        assertEquals(1, failures.size());
        assertEquals("A run is playing behind this scene", failures.getFirst().getMessage());
        assertNull(host.stageplayDialogue());

        host.resume(com.openggf.mods.run.RunEndReason.values()[0]);   // the run ends; the scene is resumed
        host.update(input(false));                 // cutscene accepted; a new run behind it is refused
        assertEquals(2, failures.size());
        assertEquals("A cutscene is pending or playing", failures.get(1).getMessage());
        assertEquals(List.of("behind"), launches);
        for (int tick = 0; tick <= DURATION; tick++) host.update(input(false));
        assertEquals(StageplayCutscene.Outcome.COMPLETED, scene.results.getFirst().outcome());
        assertEquals(1, stage.closed);
    }

    @Test
    void dialogueStateReportsTheActiveLineForCaptureTooling() throws Exception {
        var scene = new StoryScene(load("islands"), true);
        var host = host(scene, new FakeStage());
        host.update(input(false));
        var seen = new ArrayList<StageplayCutsceneRun.DialogueState>();
        for (int tick = 0; tick < DURATION; tick++) {
            host.update(input(false));
            seen.add(host.stageplayDialogue());
        }
        // The line runs over frames 5..19 and reveals "Hi" over frames 5 and 6.
        assertEquals(-1, seen.get(4).line());
        assertEquals(0, seen.get(5).line());
        assertEquals("stageplay/intro.stageplay", seen.get(5).asset());
        assertTrue(!seen.get(5).ready());
        assertTrue(seen.get(18).ready());
        assertTrue(!seen.get(18).end());
        assertTrue(seen.get(19).end());
        assertEquals(-1, seen.get(20).line());
        assertNotNull(seen.get(29));
    }

    private StageplayCutscene load(String owner) throws IOException {
        var line = new StageplayDocument.DialogueCue("hello", 5, 20, "", "Narrator", "Hi", "", "",
                8, 140, 304, 76, "", List.of());
        var document = StageplayDocument.empty("s3k", 0, 0, 0, 0, 320, 224)
                .withDurationFrames(DURATION).withDialogue(List.of(line));
        Path dir = Files.createDirectories(temp.resolve("mods/" + owner + "/stageplay"));
        Files.write(dir.resolve("intro.stageplay"), StageplayStore.encode(document));
        try (ModAssetRoot assets = ModAssetRoot.snapshotDirectory(temp.resolve("mods"), dir.getParent(),
                ModInputLimits.production(), DirectoryAccess.TEST)) {
            return StageplayCutscene.load(ModContextTestAccess.openContext(owner, "s3k", assets),
                    "stageplay/intro.stageplay");
        }
    }

    private ModSceneHost host(StoryScene scene, FakeStage stage) {
        return host(scene, stage, List.of("s1", "s2", "s3k"));
    }

    private ModSceneHost host(StoryScene scene, FakeStage stage, List<String> roms) {
        var host = new ModSceneHost();
        host.useStageplayRuns((cutscene, skippable, services) ->
                new StageplayCutsceneRun(cutscene, skippable, roms, () -> stage));
        host.open(ModContextTestAccess.ownedScene("islands", () -> scene, boundary()),
                new SceneServices(null, null, temp, null, () -> { }, () -> { }), 320, 224);
        return host;
    }

    private static ModFaultBoundary boundary() {
        return new ModFaultBoundary(Map.of(), new ModRuntimeFindingStore(),
                owners -> new ModStateSaveResult.Saved(), owners -> { });
    }

    private static InputHandler input(boolean startPressed) {
        InputHandler input = mock(InputHandler.class);
        when(input.capturePhysicalInput()).thenReturn(PhysicalInput.neutral());
        PlayerInputState pad = PlayerInputState.of(0, 0, 0, 0, startPressed, startPressed);
        when(input.logical()).thenReturn(LogicalInputSnapshot.ofPlayers(pad, PlayerInputState.neutral()));
        return input;
    }
}
