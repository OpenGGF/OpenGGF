package com.openggf.editor.project;

import com.openggf.audio.AudioManager;
import com.openggf.audio.NullAudioBackend;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.data.Rom;
import com.openggf.data.RomManager;
import com.openggf.game.session.EditorCursorState;
import com.openggf.editor.EditorCommand;
import com.openggf.editor.EditorPlacementIdAllocator;
import com.openggf.editor.EditorSpawnEditMode;
import com.openggf.editor.EditorSpawnFactory;
import com.openggf.editor.LevelEditorController;
import com.openggf.editor.project.EditorProjectWorkspace.Adoption;
import com.openggf.game.GameId;
import com.openggf.game.GameModule;
import com.openggf.game.GameModuleRegistry;
import com.openggf.game.session.EngineServices;
import com.openggf.game.session.GameplaySessionFactory;
import com.openggf.game.session.SessionManager;
import com.openggf.game.StockGameDataSources;
import com.openggf.game.sonic3k.constants.Sonic3kObjectIds;
import com.openggf.graphics.GraphicsManager;
import com.openggf.level.Level;
import com.openggf.game.LevelLoadMode;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.TestEnvironment;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.io.File;
import java.nio.file.Path;
import java.util.EnumMap;
import java.util.List;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** Whatever stage is on screen, "Make a project" gives a level that can be played at once. */
class TestLevelOnScreenBecomesAProject {
    @TempDir Path temp;
    private Rom rom;

    @AfterEach
    void tearDown() throws Exception {
        SessionManager.clear();
        if (rom != null) rom.close();
        RomManager.getInstance().setRom(null);
        TestEnvironment.resetAll();
        SonicConfigurationService.getInstance().resetToDefaults();
        GameModuleRegistry.reset();
    }

    @ParameterizedTest
    @EnumSource(value = GameId.class, names = {"S1", "S2", "S3K"})
    void everyStageGivesAPlayableProject(GameId game) throws Exception {
        File file = switch (game) {
            case S1 -> RomTestUtils.ensureSonic1RomAvailable();
            case S2 -> RomTestUtils.ensureSonic2RomAvailable();
            default -> RomTestUtils.ensureSonic3kRomAvailable();
        };
        assumeTrue(file != null, "needs the " + game.code() + " ROM");
        rom = new Rom();
        assertTrue(rom.open(file.getAbsolutePath()));
        TestEnvironment.configureRomFixture(rom);
        AudioManager.getInstance().setBackend(new NullAudioBackend());
        GraphicsManager.getInstance().initHeadless();
        GameModule module = GameModuleRegistry.getCurrent();
        var session = SessionManager.openGameplaySession(module, module, StockGameDataSources.pinned(rom, module), null);
        GameplaySessionFactory.attachManagers(session, EngineServices.current());
        var levels = session.getLevelManager();
        var made = new EnumMap<Adoption, Integer>(Adoption.class);
        int bonusStages = game == GameId.S3K ? 13 : module.getZoneRegistry().getZoneCount();
        for (int zone = 0; zone < bonusStages; zone++)
            for (int act = 0; act < module.getZoneRegistry().getActCount(zone); act++) {
                levels.loadZoneAndAct(zone, act, LevelLoadMode.PREVIEW_CAPTURE);
                var host = new OnScreen(module, levels.getCurrentLevel(), zone, act);
                var workspace = host.workspace = new EditorProjectWorkspace(host, temp.resolve(zone + "-" + act));
                String stage = module.getZoneRegistry().getZoneName(zone) + " " + (act + 1);
                var heard = new java.util.ArrayList<Adoption>();
                workspace.adoptLevelOnScreen(heard::add);
                Adoption adoption = heard.getFirst();
                assertNotEquals(Adoption.NONE, adoption, () -> stage + ": " + host.said);
                var project = workspace.document();
                EditorProjectRuntimeModule.prepare(module, project, project.metadata().startX(), project.metadata().startY());
                made.merge(adoption, 1, Integer::sum);
                holdsOnlyWhatWorks(module, workspace);
                workspace.close();
            }
        assertTrue(made.keySet().stream().anyMatch(kind -> kind != Adoption.FRESH), "no stage could be copied");
    }

    /** A copy holds nothing that needs another stage. When something of that kind is put in all the same, the level check names it and no more of it can be placed. */
    private static void holdsOnlyWhatWorks(GameModule module, EditorProjectWorkspace workspace) {
        var project = workspace.document();
        assertEquals(List.of(), needingTheirStage(project, module));
        var factory = new EditorSpawnFactory(module.getObjectPlacementEncoding(), new EditorPlacementIdAllocator(project.level()));
        int foreign = IntStream.range(1, 256).filter(id -> factory.canCreateObject(id)
                && !SourceStages.works(module, project.metadata().objectZoneSet(), SourceStages.of(project), id)).findFirst().orElseThrow();
        project.level().addObjectSpawn(factory.createObjectSpawn(40, 40, foreign, 0, 0, false));
        var said = needingTheirStage(project, module);
        assertEquals(1, said.size());
        assertTrue(said.getFirst().affectsSharing());
        assertEquals(40, said.getFirst().jumpX());

        var controller = new LevelEditorController();
        controller.attachLevel(project.level());
        controller.setProjects(workspace);
        controller.configureSpawnEditing(module.createObjectRegistry(), module.getObjectPlacementEncoding());
        controller.setSpawnEditMode(EditorSpawnEditMode.OBJECTS);
        int held = project.level().getObjects().size();
        controller.objectPalette().setObjectId(foreign);
        assertFalse(controller.isPlaceableObject(controller.objectPalette().entries().get(controller.objectPalette().selectedIndex())));
        controller.placeObjectSpawnAtCursor();
        assertEquals(held, project.level().getObjects().size(), "it is not placed again");
        controller.objectPalette().setObjectId(module.getGameId() == GameId.S3K ? Sonic3kObjectIds.SPRING : 0x41);
        controller.placeObjectSpawnAtCursor();
        assertEquals(held + 1, project.level().getObjects().size(), "a spring still is");
    }

    private static List<EditorLevelCheck.Finding> needingTheirStage(EditorProjectDocument project, GameModule module) {
        return EditorLevelCheck.check(project, module).findings().stream()
                .filter(finding -> finding.code() == EditorLevelCheck.Code.OBJECT_NEEDS_ITS_STAGE).toList();
    }

    private static final class OnScreen implements EditorProjectWorkspace.Host {
        private final GameModule module;
        private final Level level;
        private final int zone, act;
        private EditorProjectWorkspace workspace;
        private String said = "";

        OnScreen(GameModule module, Level level, int zone, int act) {
            this.module = module; this.level = level; this.zone = zone; this.act = act;
        }
        @Override public GameModule selectGame(GameId game) { return module; }
        @Override public GameModule currentModule() { return module; }
        @Override public Level loadLibrary(int zone, int act) { return level; }
        @Override public String sourceFingerprint() { return "rom-test"; }
        @Override public EditorCursorState cursor() { return new EditorCursorState(0, 0); }
        @Override public void finishPendingEdits() { }
        @Override public void showDocument(EditorProjectDocument document) { }
        @Override public void playtest(EditorProjectDocument document, boolean fromCursor) { }
        @Override public void closeDocument() { }
        @Override public void menuClosed(EditorProjectDocument document) { }
        @Override public void execute(EditorCommand command) { command.apply(); }
        @Override public void status(String message) { said = message; }
        @Override public boolean nativeLayoutAvailable() { return true; }
        @Override public void cloneNativeLayout() throws java.io.IOException { workspace.adoptLoadedLevel(module, level, zone, act); }
    }
}
