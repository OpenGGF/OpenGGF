package openggf.timeattack;

import openggf.timeattack.ghost.GhostFileCodec;
import openggf.timeattack.ghost.GhostHeader;
import openggf.timeattack.ghost.GhostRecording;
import openggf.timeattack.ui.FakeViewInput;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/** A host whose working directory is not writable (Android) still saves ghosts; its Settings page is solo-only. */
class TestTimeAttackSoloHost {

    @Test
    void withoutTheDataDirPropertyPathsStayRelativeAsOnDesktop() {
        withDataDir(null, () -> {
            assertEquals(Path.of("ghosts"), TimeAttackScene.dataPath("ghosts"));
            assertEquals(Path.of("identity"), TimeAttackScene.dataPath("identity"));
        });
    }

    @Test
    void aRootedHostSavesAndReloadsAGhostUnderItsOwnFolder(@TempDir Path files) throws Exception {
        boolean relativeGhostsBefore = Files.exists(Path.of("ghosts"));
        withDataDir(files.toString(), () -> {
            assertEquals(files.resolve("identity"), TimeAttackScene.dataPath("identity"));
            Path ghosts = TimeAttackScene.dataPath("ghosts");
            assertEquals(files.resolve("ghosts"), ghosts);
            GhostStore store = new GhostStore(ghosts);
            AttemptInputRecording inputs = inputs();
            assertTrue(store.saveBest(ghost(inputs, 3600), inputs).saved());
            // A fresh store on the same folder stands in for the app after a restart.
            assertEquals(3600, new GhostStore(TimeAttackScene.dataPath("ghosts"))
                    .loadBest("s2", 0, 0, "sonic").orElseThrow().header().finalTimeFrames());
        });
        List<Path> written = new ArrayList<>();
        try (Stream<Path> paths = Files.walk(files)) { paths.filter(Files::isRegularFile).forEach(written::add); }
        assertFalse(written.isEmpty());
        for (Path file : written) assertTrue(file.startsWith(files.resolve("ghosts")), file.toString());
        assertEquals(relativeGhostsBefore, Files.exists(Path.of("ghosts")), "nothing written to the working directory");
    }

    @Test
    void anOnlineHostShowsEverySettingsRow() {
        SettingsView view = new SettingsView(new TimeAttackSettings(), () -> { }, cue -> { },
                null, null, null, null, true);
        assertArrayEquals(SettingsView.Row.values(), view.rows());
        assertEquals(SettingsView.Row.DISPLAY_NAME, view.focusedRow());
        assertArrayEquals(ProfileView.Row.values(), new ProfileView(new TimeAttackSettings(), null, null, null,
                () -> { }, cue -> { }, null, true).rows());
    }

    @Test
    void aSoloHostLeavesOutTheRowsOnlyOtherRacersUse() {
        SettingsView view = new SettingsView(new TimeAttackSettings(), () -> { }, cue -> { },
                null, null, null, null, false);
        SettingsView.Row[] solo = { SettingsView.Row.LOOK, SettingsView.Row.MINIMAP,
                SettingsView.Row.RETRY_KEY, SettingsView.Row.BACK };
        assertArrayEquals(solo, view.rows());
        FakeViewInput input = new FakeViewInput();
        List<SettingsView.Row> visited = new ArrayList<>();
        for (int i = 0; i < solo.length; i++) {
            visited.add(view.focusedRow());
            input.tapDown(view::update);
        }
        assertEquals(List.of(solo), visited, "down walks only the solo rows");
        assertEquals(SettingsView.Row.LOOK, view.focusedRow(), "and wraps");
        input.tapUp(view::update);
        assertEquals(SettingsView.Row.BACK, view.focusedRow());
        assertFalse(view.isEditingText());

        ProfileView profile = new ProfileView(new TimeAttackSettings(), null, null, null,
                () -> { }, cue -> { }, null, false);
        assertFalse(List.of(profile.rows()).contains(ProfileView.Row.NAME));
        for (int i = 0; i < ProfileView.Row.values().length * 2; i++) {
            input.tapDown(profile::update);
            assertNotEquals(ProfileView.Row.NAME, profile.focusedRow());
        }
    }

    private static AttemptInputRecording inputs() {
        AttemptInputRecording rec = new AttemptInputRecording(new AttemptStartDescriptor("s2", 0, 0, "sonic", "fp"));
        rec.appendFrame(0x08, false);
        return rec;
    }

    private static GhostRecording ghost(AttemptInputRecording inputs, int finish) {
        return new GhostRecording(new GhostHeader(GhostFileCodec.FORMAT_VERSION, "s2", 0, 0, "sonic", "p",
                0, finish, new int[0], inputs.sha256()), new byte[7]);
    }

    private interface Body { void run() throws Exception; }

    /** Test JVMs are reused, so the property is always put back as it was. */
    private static void withDataDir(String value, Body body) {
        String previous = System.getProperty(TimeAttackScene.DATA_DIR_PROPERTY);
        try {
            if (value == null) System.clearProperty(TimeAttackScene.DATA_DIR_PROPERTY);
            else System.setProperty(TimeAttackScene.DATA_DIR_PROPERTY, value);
            body.run();
        } catch (Exception failed) {
            throw new AssertionError(failed);
        } finally {
            if (previous == null) System.clearProperty(TimeAttackScene.DATA_DIR_PROPERTY);
            else System.setProperty(TimeAttackScene.DATA_DIR_PROPERTY, previous);
        }
    }
}
