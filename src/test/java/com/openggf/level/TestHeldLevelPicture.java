package com.openggf.level;

import com.openggf.control.LogicalInputSnapshot;
import com.openggf.debug.playback.Bk2FrameInput;
import com.openggf.game.GameServices;
import com.openggf.game.PlayableEntity;
import com.openggf.game.mode.CourseControl;
import com.openggf.game.mode.GameplayFrameController;
import com.openggf.game.mode.GameplayFrameDisposition;
import com.openggf.game.patch.DelegatingGameModule;
import com.openggf.game.session.SessionManager;
import com.openggf.graphics.GLCommand;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.mods.ui.LevelOverlayCanvas;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.tools.GameplayCaptureSession;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** A mod that holds a running Sonic 2 level still shows what its objects draw, such as a menu. */
@RequiresRom(SonicGame.SONIC_2)
class TestHeldLevelPicture {
    private static final int X = 150, Y = 40, RED = 0xFFFF0000, GREEN = 0xFF00FF00;
    private boolean hold;
    private int menuColour;

    @Test
    void menusOpenedMidRunAreDrawnWhileTheLevelIsHeld() throws Exception {
        var controller = new GameplayFrameController() {
            @Override public boolean beforeTick(CourseControl course, LogicalInputSnapshot input) { return !hold; }
            @Override public void afterTick(CourseControl course, boolean advanced) { }
            @Override public GameplayFrameDisposition beforeFrame(CourseControl course, LogicalInputSnapshot input) {
                return hold ? GameplayFrameDisposition.HOLD : GameplayFrameDisposition.ADVANCE_NATIVE_INPUT;
            }
        };
        var settings = new GameplayCaptureSession.Settings(320, "sonic", "", "off", null, null, null);
        try (var session = new GameplayCaptureSession(settings)) {
            session.decorateModule(module -> new DelegatingGameModule(module, "held-picture") {
                @Override public GameplayFrameController gameplayFrameController() { return controller; }
            });
            session.boot(RomTestUtils.ensureSonic2RomAvailable().toPath(), 0, 0, settings);
            var level = GameServices.level();
            var tables = level.spritePresentationRenderer().spriteTables;
            level.getObjectManager().addDynamicObject(new Menu());
            for (int tick = 0; GameServices.camera().getX() < 32; tick++) {
                assertTrue(tick < 240, "Camera leaves the level start");
                right(session);
            }
            assertNotNull(tables.publishedScroll(), "Running play draws the published picture");
            int scenery = session.render().argb(X, Y);
            int x = session.player().getCentreX();
            int cameraX = GameServices.camera().getX();

            hold = true;
            menuColour = RED;
            right(session);
            assertEquals(RED, session.render().argb(X, Y), "The menu is drawn on the row that opens it");
            var registry = SessionManager.getCurrentGameplayMode().getRewindRegistry();
            var opened = registry.capture();
            menuColour = GREEN;
            for (int tick = 0; tick < 5; tick++) right(session);
            var green = session.render();
            assertEquals(GREEN, green.argb(X, Y), "Later held rows keep redrawing it");
            registry.restore(opened);
            // The test's menu has no rewind recipe, unlike a mod's registered objects.
            level.getObjectManager().addDynamicObject(new Menu());
            assertArrayEquals(green.pixels(), session.render().pixels(), "Rewinding to a held row still draws it live");
            assertEquals(x, session.player().getCentreX());
            assertEquals(cameraX, GameServices.camera().getX());

            hold = false;
            menuColour = 0;
            right(session);
            assertNotNull(tables.publishedScroll(), "The first running row publishes again");
            assertEquals(cameraX, tables.publishedScroll().registers().cameraX(), "with the scroll completed before the hold");
            assertEquals(scenery == GREEN, session.render().argb(X, Y) == GREEN, "The menu is gone");
        }
    }

    private static void right(GameplayCaptureSession session) {
        session.step(new Bk2FrameInput(GameServices.level().getFrameCounter(),
                AbstractPlayableSprite.INPUT_RIGHT, 0, false, "R"));
    }

    private final class Menu extends AbstractObjectInstance {
        private Menu() { super(new ObjectSpawn(0, 0, 0, 0, 0, false, 0), "Menu"); }
        @Override public void update(int vIntRunCount, PlayableEntity player) { }
        @Override public boolean isPersistent() { return true; }
        @Override public boolean isHighPriority() { return true; }
        @Override public int getPriorityBucket() { return 0; }
        @Override public void appendRenderCommands(List<GLCommand> commands) {
            if (menuColour != 0) new LevelOverlayCanvas(services().graphicsManager(), 320, 224)
                    .fill(X - 10, Y - 10, 20, 20, menuColour);
        }
    }
}
