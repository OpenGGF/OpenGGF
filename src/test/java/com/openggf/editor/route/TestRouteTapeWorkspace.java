package com.openggf.editor.route;

import com.openggf.route.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

import static com.openggf.editor.route.RouteTapeWorkspace.Action.*;
import static com.openggf.editor.route.RouteTapeWorkspace.Qualification.*;
import static org.junit.jupiter.api.Assertions.*;

/** The editor can reuse a working hash while the evidence for it changes independently. */
class TestRouteTapeWorkspace {
    @TempDir Path directory;
    private RouteTapeJob.Update update;
    private final RouteTapeWorkspace workspace = new RouteTapeWorkspace(new RouteTapeWorkspace.Host() {
        @Override public void startJob(RouteTapeJob.Request request) {
            update = new RouteTapeJob.Update(1, RouteTapeJob.Phase.RUNNING, request.kind(), 1, 1, 0,
                    request.route().tape().size(), "", request.route().content().toString(), 0, null, null);
        }
        @Override public RouteTapeJob.Update pollJob() { return update; }
        @Override public void cancelJob() { update = null; }
    });

    @Test
    void sameLengthEditsAndGoalChangesHideOnlyStaleEvidence() throws Exception {
        workspace.open(RouteTapeFixtures.write(directory, "route", "6 R", GoalProgram.NONE, false,
                hash -> List.of(QualificationStamp.passed(ReplayScope.ENGINE, hash, "engine", 6),
                        QualificationStamp.diverged(ReplayScope.BIZHAWK, 3, "test", hash, "native", 4)),
                hash -> new NativeFacts(Optional.empty(), List.of(new NativeFacts.LagFact(2, "native", hash)))));
        String original = workspace.workingContent();
        String evidence = workspace.evidenceSummary();
        assertEquals(QUALIFIED, workspace.qualification());
        assertEquals(List.of(2, 3), workspace.factRows());

        workspace.setCursor(4);
        workspace.invoke(TOGGLE);
        assertNotEquals(original, workspace.workingContent());
        assertEquals(EDITED, workspace.qualification());
        assertTrue(workspace.needsNativeCheck());
        assertNotEquals(evidence, workspace.evidenceSummary());
        assertTrue(workspace.factRows().isEmpty());
        workspace.invoke(UNDO);
        assertEquals(original, workspace.workingContent());
        assertEquals(List.of(2, 3), workspace.factRows());

        workspace.setGoals(GoalProgram.of(Guard.safe()));
        assertNotEquals(original, workspace.workingContent());
        assertEquals(EDITED, workspace.qualification());
        workspace.invoke(UNDO);
        assertEquals(QUALIFIED, workspace.qualification());
        workspace.invoke(REDO);
        assertTrue(workspace.needsNativeCheck());
        workspace.open(RouteTapeFixtures.write(directory, "other", "6 L"));
        assertEquals(workspace.loaded().content().toString(), workspace.workingContent());
        assertEquals(UNCHECKED, workspace.qualification());
    }

    @Test
    void saveReloadCanChangeJustTheLaunchWhileKeepingTheLiveTapeAndGoals() throws Exception {
        Path file = RouteTapeFixtures.write(directory, "saved", "6 R");
        workspace.open(file);
        var before = workspace.working();
        String original = workspace.workingContent();
        workspace.invoke(SAVE);
        var changed = RouteArtifact.of(before.launch().withInitial(new InitialState(7, Seeds.NONE)),
                before.checks(), before.tape(), before.manifest().provenance());
        Files.writeString(file, RouteCodec.formatManifest(changed.manifest(), "saved.script"));
        update = new RouteTapeJob.Update(1, RouteTapeJob.Phase.PASSED, RouteTapeJob.Kind.SAVE,
                1, 1, 6, 6, "", original, 6, new RouteTapeOverlay(List.of(), List.of(), 1, -1), file);
        workspace.tick(null);
        assertSame(before.tape(), workspace.tape());
        assertSame(before.checks(), workspace.goals());
        assertEquals(changed.content().toString(), workspace.workingContent());
        assertNull(workspace.result());
        assertTrue(workspace.pathStale());
        assertEquals(UNCHECKED, workspace.qualification());
    }

    @Test
    void changingOnlyAnchorsStillInvalidatesAReplayAndBlocksExport() throws Exception {
        workspace.open(RouteTapeFixtures.write(directory, "route", "6 R"));
        String original = workspace.workingContent();
        changeAnchors();
        assertEquals(original, workspace.workingContent());
        assertFalse(workspace.exportBlocker().isEmpty());

        workspace.invoke(REPLAY);
        workspace.invoke(UNDO);
        var pass = new RouteTapeJob.Update(1, RouteTapeJob.Phase.PASSED, RouteTapeJob.Kind.REPLAY,
                1, 1, 6, 6, "", original, 6, null, null);
        update = pass;
        workspace.tick(null);
        assertTrue(workspace.exportBlocker().isEmpty());
        workspace.invoke(REDO);
        assertNull(workspace.result());
        assertFalse(workspace.exportBlocker().isEmpty());
        workspace.invoke(REPLAY);
        update = pass;
        workspace.tick(null);
        assertEquals(PASSES_UNSAVED, workspace.qualification());
        assertTrue(workspace.exportBlocker().isEmpty());
    }

    @Test
    void scanningAfterRedoCannotQualifyNewAnchorsWithAnEarlierReplay() throws Exception {
        workspace.open(RouteTapeFixtures.write(directory, "route", "6 R"));
        changeAnchors();
        workspace.invoke(UNDO);
        workspace.invoke(REPLAY);
        String content = workspace.workingContent();
        var pass = new RouteTapeJob.Update(1, RouteTapeJob.Phase.PASSED, RouteTapeJob.Kind.REPLAY,
                1, 1, 6, 6, "", content, 6, null, null);
        update = pass;
        workspace.tick(null);
        assertSame(pass, workspace.result());

        workspace.invoke(REDO);
        assertFalse(workspace.exportBlocker().isEmpty());
        workspace.invoke(SCAN);
        update = new RouteTapeJob.Update(2, RouteTapeJob.Phase.SCANNED, RouteTapeJob.Kind.SCAN,
                1, 1, 1, 1, "", content, 1, null, null);
        workspace.tick(null);
        assertThrows(java.io.IOException.class, () -> workspace.exportBk2(directory.resolve("stale.bk2")));
        assertNull(workspace.result());
        assertEquals(EDITED, workspace.qualification());
        workspace.invoke(UNDO);
        assertSame(pass, workspace.result());
    }

    private void changeAnchors() throws Exception {
        Files.writeString(directory.resolve("witness.script"), "2 -\n");
        workspace.invoke(NATIVE_FACTS);
        workspace.menu().setValue("movie", "witness.script");
        workspace.menu().setValue("nativeRows", "2");
        workspace.menu().setValue("engineRows", "1");
        workspace.menu().submit();
        assertNull(workspace.menu().error());
    }

    @Test
    void aSolvedRepairAppliesOnlyToItsOriginalContentAndCanBeUndone() throws Exception {
        workspace.open(RouteTapeFixtures.write(directory, "route", "6 R"));
        var bounds = new RouteTapeJob.RepairBounds(0, 6, 1, 0, -1);
        var repaired = RouteArtifact.of(workspace.loaded().launch(), RouteFiles.tapeFromScript("6 L"),
                workspace.loaded().manifest().provenance());
        var solved = new RouteTapeJob.Update(1, RouteTapeJob.Phase.SOLVED, RouteTapeJob.Kind.REPAIR,
                1, 1, 6, 6, "", repaired.content().toString(), 6, null, null,
                new RouteTapeJob.RepairOutcome(true, repaired.tape(), List.of(), 6, ""));
        workspace.startRepair(workspace.loaded(), bounds);
        workspace.invoke(TOGGLE);
        var edited = workspace.tape();
        update = solved;
        workspace.tick(null);
        assertSame(edited, workspace.tape());
        assertNull(workspace.repairOutcome());

        workspace.invoke(UNDO);
        workspace.startRepair(workspace.loaded(), bounds);
        update = solved;
        workspace.tick(null);
        assertTrue(workspace.repairCurrent());
        assertEquals(PASSES_UNSAVED, workspace.qualification());
        workspace.invoke(UNDO);
        assertFalse(workspace.repairCurrent());
        assertNull(workspace.result());
        workspace.invoke(REDO);
        assertEquals(PASSES_UNSAVED, workspace.qualification());
    }
}
