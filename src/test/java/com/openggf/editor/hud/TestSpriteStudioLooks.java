package com.openggf.editor.hud;

import com.openggf.debug.playback.Bk2FrameInput;
import com.openggf.editor.EditorStockObjectPalette;
import com.openggf.editor.project.SpriteStudioProjects;
import com.openggf.editor.sprite.SpriteStudioLook;
import com.openggf.editor.sprite.SpriteStudioStarters;
import com.openggf.game.GameId;
import com.openggf.game.GameServices;
import com.openggf.i18n.UiMessages;
import com.openggf.level.AbstractLevel;
import com.openggf.level.LevelObjectArt;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.creation.LookSet;
import com.openggf.tests.RomTestUtils;
import com.openggf.tools.GameplayCaptureSession;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.lwjgl.glfw.GLFW.*;

/** Redraws the game's own characters and objects through the studio's controls, with the real pictures. */
@Isolated
class TestSpriteStudioLooks {
    private static final GameplayCaptureSession.Settings SETTINGS =
            new GameplayCaptureSession.Settings(320, "sonic", "none", "off", null, null, null);
    private SpriteStudioBench bench;

    @ParameterizedTest @EnumSource(value = GameId.class, names = {"S1", "S2", "S3K"})
    void aLookIsOneSetOfPicturesWithOneHistory(GameId game) throws Exception {
        var rom = switch (game) {
            case S1 -> RomTestUtils.ensureSonic1RomAvailable();
            case S2 -> RomTestUtils.ensureSonic2RomAvailable();
            default -> RomTestUtils.ensureSonic3kRomAvailable();
        };
        assumeTrue(rom != null, "Needs the " + game + " ROM");
        try (var session = new GameplayCaptureSession(SETTINGS)) {
            session.boot(rom.toPath(), 0, 0, SETTINGS);
            session.step(new Bk2FrameInput(0, 0, 0, false, ""));
            var document = SpriteStudioProjects.open(game);
            LevelObjectArt.inherit(document.level(), (AbstractLevel) GameServices.level().getCurrentLevel());
            bench = new SpriteStudioBench(document, 1280, 720);
            bench.stockObjects = new EditorStockObjectPalette(GameServices.level().getGameModule().createObjectRegistry());

            bench.key(GLFW_KEY_L, GLFW_KEY_LEFT_CONTROL);
            assertEquals(SpriteStudioHud.Page.LOOKS, bench.hud.page);
            bench.ticks(3);
            bench.click("subject.playable:sonic");
            assertEquals(SpriteStudioHud.Page.GALLERY, bench.hud.page);
            var look = bench.workspace.look();
            assertEquals("Sonic", look.title());
            var first = look.pictures().getFirst();
            var last = look.pictures().getLast();
            assertNotEquals(first.id(), last.id());

            // Two poses and then the colours; every step comes back in the order it was made.
            draw(first.id(), 3);
            LookSet one = document.looks();
            assertTrue(look.changed(bench.session().creation(), 0) && !look.changed(last));
            assertTrue(bench.hud.command("look.restore").enabled().getAsBoolean());
            draw(last.id(), 4);
            LookSet two = document.looks();
            assertNotEquals(one, two);
            bench.click("tab.colors");
            assertTrue(bench.session().editColor(2, 0x0E0, "Green"));
            LookSet three = document.looks();
            assertTrue(look.pictures().stream().allMatch(each -> each.usesCustomPalette()), "all poses share the colours");
            assertEquals(2, look.pictures().stream().filter(look::changed).count());
            for (LookSet before : new LookSet[] {two, one, LookSet.EMPTY}) {
                bench.key(GLFW_KEY_Z, GLFW_KEY_LEFT_CONTROL);
                assertEquals(before, document.looks());
            }
            assertEquals(first.id(), bench.session().creation().id());
            for (LookSet after : new LookSet[] {one, two, three}) {
                bench.key(GLFW_KEY_Y, GLFW_KEY_LEFT_CONTROL);
                assertEquals(after, document.looks());
            }

            // The game's own colours, one pose, and then everything back; each can be undone.
            bench.click("panel.level_colors");
            assertEquals(two, document.looks());
            bench.key(GLFW_KEY_Z, GLFW_KEY_LEFT_CONTROL);
            bench.workspace.open(first.id());
            bench.key(GLFW_KEY_A, GLFW_KEY_LEFT_SHIFT);
            assertFalse(look.changed(bench.session().creation()));
            assertTrue(look.changed());
            bench.key(GLFW_KEY_A, GLFW_KEY_LEFT_CONTROL, GLFW_KEY_LEFT_SHIFT);
            assertEquals(LookSet.EMPTY, document.looks());
            assertEquals(look.pictures().stream().map(each -> look.original(each.id()).frames()).toList(), look.pictures().stream().map(each -> each.frames()).toList());
            bench.key(GLFW_KEY_Z, GLFW_KEY_LEFT_CONTROL);
            bench.key(GLFW_KEY_Z, GLFW_KEY_LEFT_CONTROL);
            assertEquals(three, document.looks());

            onlyTheLookIsOffered();
            tooMuchPictureIsRefusedInPlainWords(document.looks());

            onlyWhatWasDrawnLeavesTheLook(look, look.pictures().stream().filter(each -> !look.changed(each)).findFirst().orElseThrow().id());

            // From the level, straight to the thing that was chosen and straight back.
            bench.workspace.deactivate();
            bench.chosen = new ObjectSpawn(40, 64, game == GameId.S3K ? 1 : 0x26, 4, 0, false, 64, 0);
            bench.workspace.activateLooks();
            bench.tick();
            assertEquals("Monitor", bench.workspace.look().title());
            assertEquals(SpriteStudioHud.Page.GALLERY, bench.hud.page);
            assertTrue(bench.workspace.hasLook(bench.chosen));
            assertFalse(bench.workspace.hasLook(null));
            bench.key(GLFW_KEY_ESCAPE);
            assertFalse(bench.workspace.active());
            assertNull(bench.workspace.look(), "the level's sprite list never shows the poses of a look that was left open");
        }
    }

    private void draw(String id, int color) {
        bench.workspace.open(id);
        bench.hud.open(SpriteStudioHud.Page.STUDIO);
        bench.tick();
        bench.session().color(color);
        SpriteStudioLook look = bench.workspace.look();
        int middle = look.original(id).width() / 2, y = look.original(id).height() / 2;
        bench.stroke(GLFW_MOUSE_BUTTON_LEFT, middle - 3, y, middle + 3, y);
    }

    private void onlyTheLookIsOffered() {
        bench.hud.tab(SpriteStudioCommands.Tab.DRAW);
        bench.tick();
        for (String id : new String[] {"tool.hitbox", "sprite.size", "frame.add", "frame.delete", "tab.animate", "tab.behaviour"})
            assertNull(bench.hud.ui().find(id), id);
        int frames = bench.hud.frames();
        var size = bench.session().creation().width();
        bench.key(GLFW_KEY_N);
        bench.key(GLFW_KEY_D);
        bench.key(GLFW_KEY_Z);
        bench.key(GLFW_KEY_4, GLFW_KEY_LEFT_SHIFT);
        assertEquals(frames, bench.hud.frames());
        assertEquals(size, bench.session().creation().width());
        assertEquals(SpriteStudioHud.Page.STUDIO, bench.hud.page);
        assertEquals(SpriteStudioCommands.Tab.DRAW, bench.hud.tab);
        bench.input.handleKeyEvent(GLFW_KEY_A, GLFW_PRESS);
        bench.tick();
        assertTrue(bench.hud.original());
        bench.input.handleKeyEvent(GLFW_KEY_A, GLFW_RELEASE);
        bench.tick();
        assertFalse(bench.hud.original());
    }

    private void tooMuchPictureIsRefusedInPlainWords(LookSet before) {
        bench.session().tool(com.openggf.editor.sprite.SpriteStudioSession.Tool.FILL);
        var picture = bench.session().creation();
        for (var each : bench.workspace.look().pictures()) {
            if (each.width() * each.height() < 48 * 48) continue;
            bench.workspace.open(each.id());
            bench.hud.open(SpriteStudioHud.Page.STUDIO);
            bench.tick();
            picture = bench.session().creation();
            bench.stroke(GLFW_MOUSE_BUTTON_LEFT, 0, 0);
            if (!document().equals(before)) { bench.hud.undo(); continue; }
            break;
        }
        assertEquals(before, document());
        assertEquals(picture, bench.session().creation());
        assertEquals(UiMessages.text("editor.sprite_studio.refusal.pose_full"), bench.hud.toast());
    }

    /** Copies go anywhere, but without the game's own drawings, which no shared file may hold. */
    private void onlyWhatWasDrawnLeavesTheLook(SpriteStudioLook look, String id) {
        bench.workspace.open(id);
        bench.session().copy();
        assertTrue(bench.session().canPaste(), "within the look all of it can be copied");
        bench.workspace.openSprites();
        SpriteStudioStarters.create(bench.session(), SpriteStudioStarters.Kind.BLOCK, 16, 16);
        bench.hud.open(SpriteStudioHud.Page.STUDIO);
        bench.key(GLFW_KEY_V, GLFW_KEY_LEFT_CONTROL);
        assertFalse(bench.session().floating());
        assertEquals(UiMessages.text("editor.sprite_studio.refusal.game_art"), bench.hud.toast());

        bench.workspace.openLook(look.key());
        draw(id, 3);
        var original = bench.workspace.look().original(id);
        var pose = bench.session().creation();
        int own = 0;
        for (int i = 0; i < pose.width() * pose.height(); i++) if (pose.frames().getFirst().pixels()[i] != original.frames().getFirst().pixels()[i]) own++;
        assertTrue(own > 0);
        bench.key(GLFW_KEY_C, GLFW_KEY_LEFT_CONTROL);
        bench.workspace.openSprites();
        bench.hud.open(SpriteStudioHud.Page.STUDIO);
        bench.key(GLFW_KEY_V, GLFW_KEY_LEFT_CONTROL);
        assertTrue(bench.session().floating());
        assertEquals(UiMessages.text("editor.sprite_studio.toast.only_drawn"), bench.hud.toast());
        bench.session().nudge(-bench.session().carriedArea().x(), -bench.session().carriedArea().y());
        var carried = bench.session().carriedArea();
        assertEquals(pose.width(), carried.width());
        int arrived = 0;
        for (int y = 0; y < carried.height(); y += 8) for (int x = 0; x < carried.width(); x += 8) {
            // The block is smaller than the pose, so the piece is looked at through it.
            bench.session().nudge(-x, -y);
            for (int i = 0; i < 64; i++) if (x + i % 8 < carried.width() && y + i / 8 < carried.height() && bench.session().pixel(i % 8, i / 8) != 0) arrived++;
            bench.session().nudge(x, y);
        }
        assertEquals(own, arrived);
        bench.session().undo();
        bench.session().delete();
        assertTrue(bench.document.creations().creations().isEmpty());
    }

    private LookSet document() { return bench.document.looks(); }
}
