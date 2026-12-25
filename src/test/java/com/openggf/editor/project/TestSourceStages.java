package com.openggf.editor.project;

import com.openggf.editor.EditorStockObjectPalette;
import com.openggf.game.GameId;
import com.openggf.game.GameModuleRegistry;
import com.openggf.game.modzone.ModLevelSettings;
import com.openggf.game.modzone.ModLevelSettings.SourceStage;
import com.openggf.game.sonic1.constants.Sonic1ObjectIds;
import com.openggf.level.objects.ObjectSpawn;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** What the level check says about things of the game that need the stage they come from. */
class TestSourceStages {
    @Test
    void theLevelCheckNamesAThingThatOnlyWorksInItsOwnStage() {
        var module = GameModuleRegistry.createStockModule(GameId.S1);
        var source = new TestEditorProjects.Fixture(GameId.S1);
        var document = EditorProjectDocument.create(TestEditorProjects.metadata(GameId.S1, source)
                .withSettings(ModLevelSettings.DEFAULT.withSource(new SourceStage(0, 0, true))), source);
        var boss = thing(Sonic1ObjectIds.GHZ_BOSS, 96);
        document.level().replaceSpawnsPersisted(List.of(thing(Sonic1ObjectIds.MONITOR, 64), boss), List.of(), Map.of());
        var found = EditorLevelCheck.check(document, module).findings().stream()
                .filter(finding -> finding.code() == EditorLevelCheck.Code.OBJECT_NEEDS_ITS_STAGE).toList();
        assertEquals(1, found.size());
        assertEquals(EditorLevelCheck.Severity.BLOCKER, found.getFirst().severity());
        assertEquals(boss.x(), found.getFirst().jumpX());
        String name = EditorStockObjectPalette.displayName(module.createObjectRegistry().getPrimaryName(Sonic1ObjectIds.GHZ_BOSS));
        assertTrue(found.getFirst().title().contains(name), found.getFirst().title());
    }

    private static ObjectSpawn thing(int id, int x) { return new ObjectSpawn(x, 96, id, 0, 0, false, 96, x); }
}
