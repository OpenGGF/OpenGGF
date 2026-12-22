package com.openggf.stageplay.runtime;

import com.openggf.game.GameServices;
import com.openggf.game.sonic3k.Sonic3kGameModule;
import com.openggf.mods.scene.host.SceneRomArtFactory;
import com.openggf.mods.scene.host.SceneSurface;
import com.openggf.stageplay.StageplayDialogue;
import com.openggf.stageplay.StageplayDocument;
import com.openggf.stageplay.StageplayTimeline;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.Test;

import java.util.List;

import static com.openggf.stageplay.StageplayDocument.*;
import static org.junit.jupiter.api.Assertions.*;

/** A dialogue skin's S3K menu font draws the ROM's level-select lettering, falling back per grapheme. */
@RequiresRom(SonicGame.SONIC_3K)
class TestStageplayDialogueFontRom {
    private static final int NAME = 0xffffd36a, TEXT = 0xfffff0cf;

    @Test void s3kMenuFontDrawsRomLetteringInsideTheBoxAndFallsBackForMissingGraphemes() throws Exception {
        var art = SceneRomArtFactory.forModule(new Sonic3kGameModule(), GameServices.rom().getRom());
        var skin = new DialogueSkin("menu", TEXT, NAME, 0xff101522, 0xffc7cbd1, 6, "", 0, false, "s3k-menu");
        var cue = new DialogueCue("line", 0, 100, "", "Knuckles", "Hi, you!\nOne more lap now", "menu", "",
                12, 130, 120, 60, "", List.of());
        var document = StageplayDocument.empty("s3k", 0, 0, 0, 0, 320, 224)
                .withDialogueSkins(List.of(skin)).withDialogue(List.of(cue));
        try (var resources = new StageplayResources(game -> "s3k".equals(game) ? art : null, List.of("s3k"));
             var surface = new SceneSurface()) {
            resources.prepareDialogue(document);
            var layout = resources.dialogueLayout("line");
            assertEquals(List.of("Hi, you!", "One more lap", "now"), layout.rows().stream().map(StageplayDialogue.Row::text).toList());
            surface.record(320, 224, canvas -> StageplayDialogueRenderer.draw(document,
                    StageplayTimeline.sample(document, 99), canvas, resources));
            var ops = surface.recordedFrame();
            var name = ops.stream().filter(op -> op.image() == null && op.tint() == NAME).toList();
            var body = ops.stream().filter(op -> op.image() == null && op.tint() == TEXT).toList();
            assertFalse(name.isEmpty(), "the speaker name draws in ROM lettering");
            for (var op : name) {
                assertTrue(op.y0() >= layout.nameY() && op.y1() <= layout.nameY() + 8, "name row " + op);
                assertTrue(op.x0() >= layout.nameX() && op.x1() <= layout.nameX() + 8 * "KNUCKLES".length(), "name " + op);
            }
            int shadow = 0xff000000 | (TEXT >>> 2) & 0x3f3f3f;
            assertTrue(ops.stream().anyMatch(op -> op.image() == null && op.tint() == shadow), "the face keeps its drop shadow");
            for (int row = 0; row < 3; row++) {
                int top = layout.textY() + row * 10;
                assertTrue(body.stream().anyMatch(op -> op.y0() >= top && op.y1() <= top + 8), "row " + row + " draws at a 10 px pitch");
            }
            for (var op : body) {
                assertTrue(op.x0() >= layout.textX() && op.x1() <= layout.textX() + layout.textWidth(), "inside the box " + op);
                assertTrue(op.y0() >= layout.textY() && op.y1() <= layout.textY() + 28, "inside the rows " + op);
            }
            // ',' and '!' have no level-select glyph: they draw from the scene font in their own 10 px cells.
            var fallback = ops.stream().filter(op -> op.image() != null && op.tint() == TEXT).toList();
            assertEquals(2, fallback.size());
            assertEquals(layout.textX() + 16, (int) fallback.get(0).x0());
            assertEquals(layout.textX() + 16 + 10 + 8 * 4, (int) fallback.get(1).x0());
            assertTrue(ops.stream().noneMatch(op -> op.image() != null && op.tint() == NAME), "the name needs no fallback");
        }
    }
}
