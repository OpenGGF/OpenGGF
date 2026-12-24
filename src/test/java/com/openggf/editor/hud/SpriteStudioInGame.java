package com.openggf.editor.hud;

import com.openggf.Engine;
import com.openggf.LiveEngineScript;
import com.openggf.camera.Camera;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.editor.EditorCommandPalette;
import com.openggf.editor.LevelEditorController;
import com.openggf.editor.sprite.SpriteStudioWorkspace;
import com.openggf.game.GameId;
import com.openggf.game.GameMode;
import com.openggf.game.GameServices;
import com.openggf.game.session.EditorCursorState;
import com.openggf.game.session.SessionManager;
import com.openggf.i18n.UiMessages;
import com.openggf.level.Level;
import com.openggf.level.objects.authored.AuthoredObjectProperties.Creation;
import com.openggf.level.objects.creation.CreationInstance;
import com.openggf.sprites.NativePositionOps;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.tests.RomTestUtils;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.io.File;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.lwjgl.glfw.GLFW.*;

/**
 * Makes sprites the way a player does, in the live engine with the real games: play a level, open the
 * editor and the studio, make a project from the level, draw, place, and meet the result while playing.
 * Run by name with {@code -Dtest=SpriteStudioInGame}; pictures for a person to look at go to
 * {@code -Dopenggf.survey.dir} (default target/sprite-studio-in-game).
 */
@Isolated
class SpriteStudioInGame {
    private static final int WIDTH = 1280, HEIGHT = 720;

    @TempDir Path data;
    private final Path target = Path.of(System.getProperty("openggf.survey.dir", "target/sprite-studio-in-game"));
    private LiveEngineScript live;
    private String game;
    private int shots;
    /** Where the player stood when the editor was opened. */
    private EditorCursorState start;

    @ParameterizedTest @EnumSource(value = GameId.class, names = {"S1", "S2", "S3K"})
    void aSpriteMadeInTheEditorIsMetInTheGame(GameId id) {
        File rom = switch (id) {
            case S1 -> RomTestUtils.ensureSonic1RomAvailable();
            case S2 -> RomTestUtils.ensureSonic2RomAvailable();
            default -> RomTestUtils.ensureSonic3kRomAvailable();
        };
        assumeTrue(rom != null, "Needs the " + id + " ROM");
        game = id.code();
        LiveEngineScript.play(data, WIDTH, HEIGHT, config -> {
            config.setConfigValue(SonicConfiguration.DEFAULT_ROM, id.code());
            config.setConfigValue(switch (id) {
                case S1 -> SonicConfiguration.SONIC_1_ROM;
                case S2 -> SonicConfiguration.SONIC_2_ROM;
                default -> SonicConfiguration.SONIC_3K_ROM;
            }, rom.getAbsolutePath());
            config.setConfigValue(SonicConfiguration.SHOW_LEGAL_DISCLAIMER_ON_STARTUP, false);
            config.setConfigValue(SonicConfiguration.MASTER_TITLE_SCREEN_ON_STARTUP, false);
            config.setConfigValue(SonicConfiguration.TITLE_SCREEN_ON_STARTUP, false);
            config.setConfigValue(SonicConfiguration.LEVEL_SELECT_ON_STARTUP, false);
            config.setConfigValue(SonicConfiguration.S3K_SKIP_INTROS, true);
            config.setConfigValue(SonicConfiguration.EDITOR_ENABLED, true);
            config.setConfigValue(SonicConfiguration.AUDIO_ENABLED, true);
            config.setConfigValue(SonicConfiguration.AUDIO_MUSIC_VOLUME, 0);
        }, this::play);
    }

    private void play(LiveEngineScript engine) {
        live = engine;
        int[] playing = new int[1];
        live.until("the level after its title card", 1200, () -> {
            playing[0] = mode() == GameMode.LEVEL && player() != null && !player().getAir() ? playing[0] + 1 : 0;
            return playing[0] > 60;
        });
        picture("level");
        start = new EditorCursorState(player().getCentreX(), player().getCentreY());
        live.tap(GLFW_KEY_TAB, GLFW_KEY_LEFT_SHIFT);
        live.until("the editor", 120, () -> mode() == GameMode.EDITOR);
        live.frames(5);
        picture("editor");
        openStudio();
        picture("offer");
        live.frames(90);
        live.loudest();
        live.frames(30);
        int before = live.loudest();
        click("offer.project");
        live.until("the project", 300, () -> project() && studio().active());
        live.frames(15);
        assertTrue(before == 0 && live.loudest() > 1000, "making a project sounds, with the music turned off");
        if (!game.equals("s2")) start = level().worldCursor(); // Green Hill and Angel Island cannot be copied, so these are fresh levels
        picture("new-project");
        click("starter.snail");
        live.frames(5);
        picture("starter");
        click("panel.color.5");
        stroke(4, 2, 12, 2);
        stroke(4, 3, 12, 3);
        picture("changed");
        click("top.place");
        live.frames(5);
        assertTrue(!studio().active() && mode() == GameMode.EDITOR);

        placeOnGround(start.x() + 60);
        picture("placed");
        for (String starter : new String[] {"crate", "frog", "robot", "gem"}) {
            openStudio();
            if (hud().page == SpriteStudioHud.Page.STUDIO) click("sprite.all");
            click("gallery.new");
            click("starter." + starter);
            click("top.place");
            live.frames(3);
            placeOnGround(start.x() + 60 + 70 * (int) placed());
        }
        picture("all-placed");
        assertEquals(5, placed());
        level().setWorldCursor(start);
        live.tap(GLFW_KEY_TAB, GLFW_KEY_LEFT_SHIFT);
        live.until("the playtest; the editor says: " + level().statusText(), 600, () -> mode() == GameMode.LEVEL && player() != null);
        live.frames(100);
        picture("playtest");
        live.hold(GLFW_KEY_RIGHT);
        for (int i = 0; i < 4; i++) {
            live.frames(12);
            picture("walk-" + i);
        }
        live.release(GLFW_KEY_RIGHT);
        // Meet each one in turn, from above as a jump would.
        for (String name : new String[] {"crate", "frog", "robot", "gem"}) {
            var sprite = GameServices.level().getObjectManager().activeObjectsOfType(CreationInstance.class).stream()
                    .filter(each -> each.getSpawn().authoredProperties() instanceof Creation creation && creation.creationId().equals(name)).findFirst().orElse(null);
            assertNotNull(sprite, name + " is in the level");
            NativePositionOps.writeXPosPreserveSubpixel(player(), sprite.getX());
            NativePositionOps.writeYPosPreserveSubpixel(player(), sprite.getY() - 60);
            player().setXSpeed((short) 0);
            player().setYSpeed((short) 0);
            player().setAir(true);
            for (int i = 0; i < 3; i++) {
                live.frames(14);
                picture(name + "-" + i);
            }
        }
    }

    // ------------------------------------------------------------------ what a player does

    private void openStudio() {
        String name = UiMessages.text("editor.host.sprite_studio_workspace");
        EditorCommandPalette.forController(level()).extraCommands().stream().filter(command -> command.label().equals(name))
                .findFirst().orElseThrow().action().run();
        live.frames(4);
        assertTrue(studio().active());
    }

    private void click(String id) {
        live.frame();
        var widget = hud().ui().find(id);
        assertNotNull(widget, () -> id + " is not on the page; it has " + hud().ui().widgets.stream().map(each -> each.id).toList());
        int scale = layout().uiScale();
        live.click((widget.rect.x() + widget.rect.w() / 2) * scale, (widget.rect.y() + widget.rect.h() / 2) * scale);
        live.frame();
    }

    private void stroke(int fromX, int fromY, int toX, int toY) {
        int scale = layout().uiScale();
        live.point(hud().view.x(fromX + .5) * scale, hud().view.y(fromY + .5) * scale);
        live.button(GLFW_MOUSE_BUTTON_LEFT, true);
        live.point(hud().view.x(toX + .5) * scale, hud().view.y(toY + .5) * scale);
        live.button(GLFW_MOUSE_BUTTON_LEFT, false);
    }

    /** Clicks where a creator would: the sprite's feet on the ground below the middle of the screen. */
    private void placeOnGround(int worldX) {
        var creation = Engine.getInstance().getEditorProjectWorkspace().document().creations().find(level().objectPalette().creationId());
        int ground = ground(level().currentLevel(), worldX, Math.max(0, start.y() - 24));
        int[] game = layout().gameViewport();
        Camera camera = SessionManager.getCurrentEditorMode().getCamera();
        // Drag the level with the middle button until the spot is in view.
        for (int i = 0; i < 20; i++) {
            int dx = Math.clamp(camera.getX() + 160 - worldX, -100, 100), dy = Math.clamp(camera.getY() + 140 - ground, -70, 70);
            if (Math.abs(dx) < 90 && Math.abs(dy) < 40) break;
            live.point(game[0] + (160 - dx / 2) * game[4], game[1] + (112 - dy / 2) * game[4]);
            live.button(GLFW_MOUSE_BUTTON_MIDDLE, true);
            live.point(game[0] + (160 + dx / 2) * game[4], game[1] + (112 + dy / 2) * game[4]);
            live.button(GLFW_MOUSE_BUTTON_MIDDLE, false);
        }
        double x = game[0] + (worldX - camera.getX() + .5) * game[4], y = game[1] + (ground - creation.height() / 2 - camera.getY() + .5) * game[4];
        live.click(x, y);
        live.frames(3);
    }

    private static int ground(Level level, int x, int from) {
        int size = level.getBlockPixelSize();
        for (int y = Math.max(0, from); y < level.getMap().getHeight() * size; y++) {
            int block = Byte.toUnsignedInt(level.getMap().getValue(0, x / size, y / size));
            var cell = level.getBlock(block).getChunkDesc(x % size / 16, y % size / 16);
            if (!cell.hasPrimarySolidity()) continue;
            var shape = level.getSolidTile(level.getChunk(cell.getChunkIndex()).getSolidTileIndex());
            int column = cell.getHFlip() ? 15 - x % 16 : x % 16, height = shape.getHeightAt((byte) column);
            if (cell.getVFlip() ? height != 0 : height >= 16 - y % 16) return y;
        }
        throw new AssertionError("No ground below " + x + "," + from);
    }

    // ------------------------------------------------------------------ what a test can see

    private void picture(String name) { live.picture(target.resolve(game + "-" + String.format("%02d", shots++) + "-" + name + ".png")); }

    private GameMode mode() { return live.engine().getCurrentGameMode(); }

    private LevelEditorController level() { return live.engine().getLevelEditorController(); }

    private boolean project() { return live.engine().getEditorProjectWorkspace().document() != null; }

    private long placed() {
        return level().currentLevel().getObjects().stream().filter(spawn -> spawn.authoredProperties() instanceof Creation).count();
    }

    private static AbstractPlayableSprite player() {
        var sprites = GameServices.spritesOrNull();
        return sprites != null && sprites.getSprite("sonic") instanceof AbstractPlayableSprite sprite ? sprite : null;
    }

    private SpriteStudioWorkspace studio() { return (SpriteStudioWorkspace) field(Engine.class, live.engine(), "spriteStudio"); }

    private SpriteStudioHud hud() { return (SpriteStudioHud) field(EditorHudRuntime.class, field(Engine.class, live.engine(), "editorChrome"), "sprites"); }

    private EditorHudLayout layout() { return (EditorHudLayout) field(EditorHudRuntime.class, field(Engine.class, live.engine(), "editorChrome"), "layout"); }

    private static Object field(Class<?> owner, Object of, String name) {
        try {
            var field = owner.getDeclaredField(name);
            field.setAccessible(true);
            return field.get(of);
        } catch (ReflectiveOperationException missing) { throw new AssertionError(missing); }
    }
}
