package com.openggf.game.soniccd.objects;

import com.openggf.editor.EditorNativeLevelView;
import com.openggf.game.GameServices;
import com.openggf.game.session.EditorCursorState;
import com.openggf.game.session.SessionManager;
import com.openggf.game.soniccd.CdDiscDataSource;
import com.openggf.game.soniccd.CdStagePayload;
import com.openggf.game.soniccd.CdTestMedia;
import com.openggf.game.soniccd.SonicCdZoneRegistry;
import com.openggf.game.soniccd.level.CdLevel;
import com.openggf.game.soniccd.objects.art.CdObjectArtProvider;
import com.openggf.level.metadata.ObjectPreviewProvider;
import com.openggf.level.objects.ObjectRegistryCatalog;
import com.openggf.tools.HeadlessGameBoot;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.*;

/** The editor's Sonic CD pictures, names and enemy roles against the objects the disc's stages really run. */
class TestCdObjectPreviews {
    /** One stage of every zone, one of each period, and an act 3 of either future. */
    private static final List<CdStagePayload> STAGES = List.of(CdStagePayload.R11A, CdStagePayload.R31B, CdStagePayload.R42C,
            CdStagePayload.R51D, CdStagePayload.R62A, CdStagePayload.R71B, CdStagePayload.R81C, CdStagePayload.R13D, CdStagePayload.R73C);

    @Test
    void aPlacementIsShownWithTheArtItsObjectDraws() throws Exception {
        var wrong = new ArrayList<String>();
        try (var disc = CdDiscDataSource.open(CdTestMedia.usaCue()); var boot = new HeadlessGameBoot(320, 224)) {
            // -Dopenggf.cd.stages=.* walks all 70 after a new recording of the pictures.
            String stages = System.getProperty("openggf.cd.stages");
            for (var payload : stages == null ? STAGES : Arrays.stream(CdStagePayload.values()).filter(p -> p.name().matches(stages)).toList()) {
                var placed = CdObjectPictureSurvey.stage(boot, disc, payload);
                var registry = GameServices.module().createObjectRegistry();
                var art = GameServices.module().getGameService(CdObjectArtProvider.class);
                for (var seen : placed) {
                    if (seen.drawn().equals("-")) continue;
                    var drawn = Arrays.stream(seen.drawn().split(" ")).map(part -> sheet(part.split("#(?=\\d+@)")[0])).toList();
                    var preview = ((ObjectPreviewProvider) registry).objectPreview(seen.spawn());
                    // The rings of a line are drawn by the object that owns them, with the stage's ring art.
                    boolean same = preview.parts().size() == 1 && (drawn.contains(sheet(preview.parts().getFirst().artKey()))
                            || seen.name().equals("Ring") && preview.parts().getFirst().artKey().equals("ring"));
                    if (!same) wrong.add(payload + " " + seen.name() + " " + Integer.toHexString(seen.spawn().subtype()) + ": " + preview.parts() + " for " + seen.drawn());
                    else if (!preview.parts().getFirst().artKey().equals("ring"))
                        assertTrue(preview.parts().getFirst().frame() < art.getSheet(preview.parts().getFirst().artKey()).getFrameCount());
                }
                assertTrue(stages != null || placed.size() > 5, payload + " places objects");
            }
        }
        assertEquals(List.of(), wrong);
    }

    /** Without the camera section: beside a boundary the recorded player may stand in the next one. */
    private static String sheet(String key) { return key.replaceFirst("[#.@]\\d$", ""); }

    @Test
    void enemiesAndNamesFollowTheLoadedStage() throws Exception {
        try (var disc = CdDiscDataSource.open(CdTestMedia.usaCue()); var boot = new HeadlessGameBoot(320, 224)) {
            assertEquals(Set.of("Anton", "Mosqui", "Pata-Bata", "Tamabboh"), enemies(boot, disc, CdStagePayload.R11A));
            assertEquals(Set.of("Stardust Speedway boss"), enemies(boot, disc, CdStagePayload.R73C));
            enemies(boot, disc, CdStagePayload.R42B);
            var registry = GameServices.module().createObjectRegistry();
            assertEquals("Unused $28", registry.getPrimaryName(0x28), "Another zone's springboard is not in Tidal Tempest");
            assertEquals("Player bubbles", registry.getPrimaryName(0x21));

            // The editor shows a plain copy of the stage; pictures, names and roles stay the stage's own.
            var stage = (CdLevel) GameServices.level().getCurrentLevel();
            var spring = stage.getObjects().stream().filter(o -> registry.getPrimaryName(o.objectId()).equals("Spring")).findFirst().orElseThrow();
            var picture = ((ObjectPreviewProvider) registry).objectPreview(spring);
            assertFalse(picture.parts().isEmpty());
            GameServices.level().setLevel(EditorNativeLevelView.prepare(stage, GameServices.module().getObjectArtProvider()));
            assertFalse(GameServices.level().getCurrentLevel() instanceof CdLevel);
            assertEquals("Player bubbles", registry.getPrimaryName(0x21));
            assertEquals(picture, ((ObjectPreviewProvider) registry).objectPreview(spring));
            // Nor does the editor keep the game's level manager.
            SessionManager.enterEditorMode(new EditorCursorState(0, 0));
            assertNull(GameServices.levelOrNull());
            assertEquals("Player bubbles", registry.getPrimaryName(0x21));
            assertEquals(picture, ((ObjectPreviewProvider) registry).objectPreview(spring));
        }
    }

    private static Set<String> enemies(HeadlessGameBoot boot, CdDiscDataSource disc, CdStagePayload payload) throws Exception {
        boot.boot(disc, new com.openggf.game.soniccd.SonicCdGameModule(), SonicCdZoneRegistry.zoneIndex(payload), SonicCdZoneRegistry.actIndex(payload));
        var registry = GameServices.module().createObjectRegistry();
        var context = new ObjectRegistryCatalog.Context(SonicCdZoneRegistry.zoneIndex(payload), SonicCdZoneRegistry.actIndex(payload));
        var names = new TreeSet<String>();
        for (var spawn : ((CdLevel) GameServices.level().getCurrentLevel()).getObjects()) {
            var role = ObjectRegistryCatalog.entry(registry, context, spawn.objectId()).semantics().role();
            if (role == ObjectRegistryCatalog.Role.BADNIK || role == ObjectRegistryCatalog.Role.BOSS) names.add(registry.getPrimaryName(spawn.objectId()));
        }
        return names;
    }
}
