package com.openggf.game.soniccd;

import com.openggf.game.soniccd.level.CdStageLoader;
import com.openggf.game.soniccd.objects.art.CdObjectArtProvider;
import com.openggf.level.objects.ObjectSpriteSheet;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Disc-backed mapping-table frame counts and tile windows, checked against the disassembly's
 * tables rather than engine output: sibling tables placed back to back must not read each
 * other's words as frames, and the frames DrawObjects skips must stay empty.
 */
class TestCdMappingFrameCount {

    @Test
    void siblingSpringTablesStopAtTheirOwnFrames() throws Exception {
        CdObjectArtProvider art = load(CdStagePayload.R11A);
        // MapSpr_Spring1/2: three frames each; vertical tiles 0-$11, horizontal $12-$23
        // (Level/_Objects/Spring/Data/Mappings.asm:1-9,11-44).
        assertSheet(art, CdObjectArtProvider.SPRING_UP, 3, 18);
        assertSheet(art, CdObjectArtProvider.SPRING_SIDE, 3, 36);
        // MapSpr_GameOver then MapSpr_TimeOver: two frames each (Level/_Objects/Game Over/Data/Mappings.asm:1-6).
        assertSheet(art, "cd.timeOver", 2, 30);
        // The powerup's empty frame 0 is a zero byte inside frame 1; the table keeps all
        // thirteen entries (Level/_Objects/Powerup/Data/Mappings.asm:1-14).
        assertEquals(13, sheet(art, com.openggf.game.soniccd.objects.common.CommonObjectArt.POWERUP).getFrameCount());
        assertTrue(sheet(art, com.openggf.game.soniccd.objects.common.CommonObjectArt.POWERUP).getFrame(0).pieces().isEmpty());
    }

    @Test
    void blinkFramesWithCountFfDrawNothing() throws Exception {
        CdObjectArtProvider art = load(CdStagePayload.R61A);
        // Twelve freezer frames; entry 7 is dc.b $FF,0, which DrawObjects skips
        // (Level/Wacky Workbench/Objects/Freezer/Data/Mappings.asm:1-13,153-155).
        ObjectSpriteSheet freezer = sheet(art, "cd.wwz.freezer");
        assertEquals(12, freezer.getFrameCount());
        assertTrue(freezer.getFrame(7).pieces().isEmpty());
        assertEquals(47, freezer.getPatterns().length);
        ObjectSpriteSheet launcher = sheet(art, "cd.wwz.launcher");
        assertEquals(2, launcher.getFrameCount());
        assertTrue(launcher.getFrame(1).pieces().isEmpty());
        assertEquals(13, launcher.getPatterns().length);
    }

    @Test
    void selfPointingEmptyEntriesStayInTheTable() throws Exception {
        CdObjectArtProvider art = load(CdStagePayload.R83C);
        // BossPanelSprites4: sixteen entries, twelve of them .Sprites-.Sprites (sprites/r8/boss_panel_4.asm:5-21).
        ObjectSpriteSheet panel = sheet(art, "cd.boss.mmz.panel4");
        assertEquals(16, panel.getFrameCount());
        assertTrue(panel.getFrame(1).pieces().isEmpty());
        assertEquals(64, panel.getPatterns().length);
    }

    private static CdObjectArtProvider load(CdStagePayload payload) throws Exception {
        try (var disc = CdDiscDataSource.open(CdTestMedia.usaCue())) {
            var loader = new CdStageLoader(disc);
            var image = loader.readStage(payload);
            var level = loader.load(payload, image, SonicCdZoneRegistry.zoneIndex(payload), false);
            var art = new CdObjectArtProvider(() -> level, () -> image);
            art.loadArtForZone(SonicCdZoneRegistry.zoneIndex(payload));
            return art;
        }
    }

    private static ObjectSpriteSheet sheet(CdObjectArtProvider art, String key) {
        ObjectSpriteSheet sheet = art.getSheet(key);
        assertNotNull(sheet, key);
        return sheet;
    }

    private static void assertSheet(CdObjectArtProvider art, String key, int frames, int tiles) {
        ObjectSpriteSheet sheet = sheet(art, key);
        assertEquals(frames, sheet.getFrameCount(), key + " frames");
        assertEquals(tiles, sheet.getPatterns().length, key + " tiles");
    }
}
