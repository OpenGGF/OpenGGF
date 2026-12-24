package com.openggf.editor.stageplay;

import com.openggf.platform.image.PixelImage;
import com.openggf.platform.image.PngCodec;
import com.openggf.stageplay.StageplayDocument;
import com.openggf.stageplay.StageplayStaging.HoldLayer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static com.openggf.editor.stageplay.StageplayWorkspace.Action.*;
import static org.junit.jupiter.api.Assertions.*;

/** Add a picture prop, hold it, hand it over and drop it through the editor's menu forms, then undo. */
class TestStageplayPropWorkspace {
    @TempDir Path directory;

    private StageplayWorkspace workspace() throws Exception {
        Files.createDirectories(directory.resolve("props"));
        int[] argb = new int[16 * 8];
        for (int i = 0; i < argb.length; i++) argb[i] = i % 16 < 8 ? 0xFFFF0000 : 0;
        PngCodec.write(directory.resolve("props/lamp.png"), new PixelImage(16, 8, argb));
        var workspace = new StageplayWorkspace(new StageplayWorkspace.Host() {
            public StageplayDocument initialDocument() { return StageplayDocument.empty("s2", 0, 0, 0, 0, 320, 224); }
            public Path initialAssetRoot() { return directory; }
        });
        workspace.activate();
        for (String name : new String[] {"Tails", "Sonic"}) {
            workspace.invoke(ADD_ACTOR);
            workspace.menu().setValue("name", name);
            workspace.menu().setValue("character", name.toLowerCase());
            workspace.menu().setValue("mode", "POSER");
            workspace.menu().submit();
            assertNull(workspace.menu().error());
        }
        return workspace;
    }

    private static int row(StageplayWorkspace workspace, String label) {
        var entries = workspace.menu().actionEntries();
        for (int i = 0; i < entries.size(); i++) if (entries.get(i).label().equals(label)) return i;
        throw new AssertionError(label + " not in " + entries.stream().map(e -> e.label()).toList());
    }

    private static void choose(StageplayWorkspace workspace, String label) {
        workspace.menu().runAction(row(workspace, label));
        assertNull(workspace.menu().error(), workspace.menu().error());
    }

    @Test void addHoldHandOverAndDropAreOneUndoStepEach() throws Exception {
        var workspace = workspace();
        var cast = workspace.controller().document().actors();
        String tails = cast.get(0).id(), sonic = cast.get(1).id();

        workspace.invoke(PROPS);
        choose(workspace, "Add picture prop");
        workspace.menu().setValue("name", "Lamp");
        workspace.menu().setValue("picture", directory.resolve("props/lamp.png").toString());
        workspace.menu().setValue("frameWidth", "8");
        workspace.menu().setValue("frameHeight", "8");
        workspace.menu().submit();
        assertNull(workspace.menu().error(), workspace.menu().error());
        var prop = workspace.controller().staging().props().getFirst();
        assertEquals("props/lamp.png", prop.picture(), "an absolute path inside the scene folder is stored relative");
        assertTrue(workspace.controller().dirty());

        workspace.seek(10);
        workspace.invoke(PROPS); choose(workspace, "Lamp"); choose(workspace, "Hold or hand over here");
        workspace.menu().setValue("holder", tails);
        workspace.menu().setValue("offsetX", "6");
        workspace.menu().setValue("layer", "BEHIND");
        workspace.menu().submit();
        assertNull(workspace.menu().error(), workspace.menu().error());

        workspace.seek(40);
        workspace.invoke(PROPS); choose(workspace, "Lamp"); choose(workspace, "Hold or hand over here");
        assertEquals(tails, workspace.menu().values().get("holder"), "the form starts from the hold in force");
        workspace.menu().setValue("holder", sonic);
        workspace.menu().submit();

        workspace.seek(70);
        workspace.invoke(PROPS); choose(workspace, "Lamp"); choose(workspace, "Drop here");

        var holds = workspace.controller().staging().holds();
        assertEquals(3, holds.size());
        assertEquals(tails, holds.get(0).holder()); assertEquals(6, holds.get(0).offsetX());
        assertEquals(HoldLayer.BEHIND, holds.get(0).layer());
        assertEquals(sonic, workspace.controller().staging().holdAt(prop.id(), 50).holder());
        assertEquals("", workspace.controller().staging().holdAt(prop.id(), 80).holder());

        workspace.invoke(UNDO);
        assertEquals(2, workspace.controller().staging().holds().size(), "the drop is one undo step");
        workspace.invoke(REDO);
        assertEquals(3, workspace.controller().staging().holds().size());

        // Holding at the same frame again replaces that hold rather than adding a second one.
        workspace.seek(40);
        workspace.invoke(PROPS); choose(workspace, "Lamp"); choose(workspace, "Hold or hand over here");
        workspace.menu().setValue("offsetY", "-3");
        workspace.menu().submit();
        assertEquals(3, workspace.controller().staging().holds().size());
        assertEquals(-3, workspace.controller().staging().holdAt(prop.id(), 40).offsetY());

        workspace.invoke(PROPS); choose(workspace, "Lamp"); choose(workspace, "Remove prop");
        assertTrue(workspace.controller().staging().isEmpty(), "removing a prop removes its holds");
    }

    @Test void aMissingOrOutsidePictureIsReportedInTheForm() throws Exception {
        var workspace = workspace();
        workspace.invoke(PROPS); choose(workspace, "Add picture prop");
        workspace.menu().setValue("picture", "props/none.png");
        workspace.menu().submit();
        assertTrue(workspace.menu().error().contains("props/none.png"), workspace.menu().error());
        workspace.menu().setValue("picture", directory.getParent().resolve("elsewhere.png").toString());
        workspace.menu().submit();
        assertNotNull(workspace.menu().error());
        assertTrue(workspace.controller().staging().isEmpty(), "a refused picture adds nothing");
    }

    /** A props-only edit leaves the document equal, so the preview must key on the staging too. */
    @Test void aPropsOnlyEditRefreshesThePreviewWithTheEditedStaging() throws Exception {
        Files.createDirectories(directory.resolve("props"));
        int[] argb = new int[8 * 8];
        java.util.Arrays.fill(argb, 0xFFFF0000);
        PngCodec.write(directory.resolve("props/lamp.png"), new PixelImage(8, 8, argb));
        var seen = new java.util.ArrayList<com.openggf.stageplay.StageplayStaging>();
        var current = new com.openggf.stageplay.StageplayStaging[] {com.openggf.stageplay.StageplayStaging.EMPTY};
        var workspace = new StageplayWorkspace(new StageplayWorkspace.Host() {
            public StageplayDocument initialDocument() { return StageplayDocument.empty("s2", 0, 0, 0, 0, 320, 224); }
            public Path initialAssetRoot() { return directory; }
            public void useStaging(com.openggf.stageplay.StageplayStaging staging) { current[0] = staging; }
            public com.openggf.stageplay.StageplayTimeline.Frame resolvePreview(StageplayDocument document, Path root, int frame) {
                seen.add(current[0]);
                return com.openggf.stageplay.StageplayTimeline.sample(document, frame);
            }
        });
        workspace.activate();
        workspace.previewFrame();
        int before = seen.size();
        workspace.previewFrame();
        assertEquals(before, seen.size(), "an unchanged scene reuses the resolved preview");
        var document = workspace.controller().document();

        workspace.invoke(PROPS); choose(workspace, "Add picture prop");
        workspace.menu().setValue("picture", "props/lamp.png");
        workspace.menu().setValue("frameWidth", "8"); workspace.menu().setValue("frameHeight", "8");
        workspace.menu().submit();
        assertNull(workspace.menu().error(), workspace.menu().error());
        assertEquals(document, workspace.controller().document(), "only the staging changed");
        workspace.previewFrame();
        assertEquals(before + 1, seen.size(), "the props-only edit resolves the preview again");
        assertEquals(workspace.controller().staging(), seen.getLast(), "with the edited props");
        assertEquals(1, seen.getLast().props().size());

        workspace.invoke(UNDO);
        workspace.previewFrame();
        assertEquals(before + 2, seen.size());
        assertTrue(seen.getLast().props().isEmpty(), "undo previews without the prop");
    }

    @Test void editingAPropKeepsItsPlaceAndDropShowsOnlyWhileHeld() throws Exception {
        var workspace = workspace();
        for (String name : new String[] {"First", "Second"}) {
            workspace.invoke(PROPS); choose(workspace, "Add picture prop");
            workspace.menu().setValue("name", name);
            workspace.menu().setValue("picture", "props/lamp.png");
            workspace.menu().submit();
            assertNull(workspace.menu().error(), workspace.menu().error());
        }
        workspace.invoke(PROPS); choose(workspace, "First");
        assertTrue(workspace.menu().actionEntries().stream().noneMatch(a -> a.label().equals("Drop here")),
                "nothing to let go while nobody holds it");
        choose(workspace, "Picture and position");
        workspace.menu().setValue("name", "Renamed");
        workspace.menu().setValue("x", "123");
        workspace.menu().submit();
        assertNull(workspace.menu().error(), workspace.menu().error());
        var props = workspace.controller().staging().props();
        assertEquals(java.util.List.of("Renamed", "Second"), props.stream().map(p -> p.name()).toList(),
                "an edit keeps the prop's place");
        assertEquals(123, props.getFirst().keys().getFirst().x());

        workspace.invoke(PROPS); choose(workspace, "Renamed"); choose(workspace, "Hold or hand over here");
        workspace.menu().submit();
        workspace.invoke(PROPS); choose(workspace, "Renamed");
        assertTrue(workspace.menu().actionEntries().stream().anyMatch(a -> a.label().equals("Drop here")));

        workspace.invoke(PROPS); choose(workspace, "Renamed"); choose(workspace, "Picture and position");
        workspace.menu().setValue("x", "left");
        workspace.menu().submit();
        assertEquals("Start X needs a number", workspace.menu().error(), "errors name the field as shown");
    }
}
