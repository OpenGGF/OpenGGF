package com.openggf.tools;

import com.openggf.debug.playback.Bk2FrameInput;
import com.openggf.editor.EditorStockObjectPalette;
import com.openggf.editor.render.EditorObjectPreviewCache;
import com.openggf.game.GameServices;
import com.openggf.game.LevelLoadMode;
import com.openggf.game.patch.DelegatingGameModule;
import com.openggf.game.sonic1.objects.badniks.Sonic1MotobugBadnikInstance;
import com.openggf.graphics.RgbaImage;
import com.openggf.level.Level;
import com.openggf.level.LevelObjectArt;
import com.openggf.level.MutableLevel;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;

import static com.openggf.game.sonic1.constants.Sonic1Constants.ZONE_MZ;
import static com.openggf.game.sonic1.constants.Sonic1ObjectIds.*;
import static org.junit.jupiter.api.Assertions.*;

@Isolated
@RequiresRom(SonicGame.SONIC_1)
class TestSonic1EditedObjectRendering {
    private static final GameplayCaptureSession.Settings SETTINGS =
            new GameplayCaptureSession.Settings(320, "sonic", "none", "off", null, null, null);
    private static final int MARBLE = 1; // Game order, distinct from the ROM zone ID.

    @Test
    void reopenedSourceLibrariesRenderCrossZoneObjectPreviews() throws Exception {
        try (var session = new GameplayCaptureSession(SETTINGS);
             var previews = new EditorObjectPreviewCache()) {
            session.boot(RomTestUtils.ensureSonic1RomAvailable().toPath(), MARBLE, 0, SETTINGS);
            assertTrue(session.usesNullAudioBackend());
            var manager = GameServices.level();
            // Reopen each stock source library, beginning with the reported Marble edit.
            for (int zone : new int[] {MARBLE, 0, 2, 3, 4, 5}) {
                manager.loadZoneAndAct(zone, 0, LevelLoadMode.PREVIEW_CAPTURE);
                var module = manager.getGameModule();
                var palette = new EditorStockObjectPalette(module.createObjectRegistry());
                var library = LevelObjectArt.authoringLibrary(manager.getCurrentLevel(), module.getObjectArtProvider());
                previews.refresh(library, palette);
                for (int id : new int[] {MONITOR, MOTOBUG, NEWTRON, CHOPPER, BATBRAIN, ROLLER, CATERKILLER,
                        YADRIN, SCENERY, BRIDGE, ROCK, BREAKABLE_WALL, EDGE_WALLS}) {
                    var spawn = palette.previewSpawn(palette.entries().get(id), id == SCENERY ? 3 : 0, 0);
                    assertNotNull(previews.sprite(spawn), "Missing preview for object " + id + " in zone " + zone);
                }
            }
        }
    }

    @Test
    void addedMotobugIsVisibleBeforeContactInAnEditedMarbleZone() throws Exception {
        var empty = marbleFrame(false);
        var placed = marbleFrame(true);
        int changed = 0;
        for (int y = placed.enemyY() - 16; y < placed.enemyY() + 16; y++) {
            for (int x = placed.enemyX() - 20; x < placed.enemyX() + 20; x++) {
                if (empty.image().argb(x, y) != placed.image().argb(x, y)) changed++;
            }
        }
        assertTrue(changed > 100, "The live Motobug must be visible before contact");
    }

    private record MarbleFrame(RgbaImage image, int enemyX, int enemyY) { }

    private static MarbleFrame marbleFrame(boolean withMotobug) throws Exception {
        try (var session = new GameplayCaptureSession(SETTINGS)) {
            session.decorateModule(module -> new DelegatingGameModule(module, "marble-placement") {
                @Override public Level transformDecodedLevel(Level source) {
                    var copy = MutableLevel.snapshot(base().transformDecodedLevel(source));
                    if (withMotobug) {
                        int next = copy.getObjects().stream().mapToInt(ObjectSpawn::layoutIndex).max().orElse(0) + 1;
                        copy.addObjectSpawn(base().getObjectPlacementEncoding().create(144, 600, MOTOBUG, 0, 0, true, next));
                    }
                    return copy;
                }
            });
            session.boot(RomTestUtils.ensureSonic1RomAvailable().toPath(), MARBLE, 0, SETTINGS);
            assertTrue(session.usesNullAudioBackend());
            assertEquals(ZONE_MZ, GameServices.level().getCurrentLevel().getZoneIndex());
            var right = new Bk2FrameInput(0, AbstractPlayableSprite.INPUT_RIGHT, 0, false, "");
            for (int i = 0; i < 18; i++) session.step(right);
            assertFalse(session.player().getDead());
            var enemy = GameServices.level().getObjectManager().getActiveObjects().stream()
                    .filter(Sonic1MotobugBadnikInstance.class::isInstance).findFirst();
            assertEquals(withMotobug, enemy.isPresent());
            var camera = GameServices.camera();
            var frame = new MarbleFrame(session.render(),
                    enemy.map(e -> e.getX() - camera.getX()).orElse(0),
                    enemy.map(e -> e.getY() - camera.getY()).orElse(0));
            for (int i = 0; i < 40; i++) session.step(right);
            assertEquals(withMotobug, session.player().getDead(), "The edited placement must be a live hazard");
            return frame;
        }
    }
}
