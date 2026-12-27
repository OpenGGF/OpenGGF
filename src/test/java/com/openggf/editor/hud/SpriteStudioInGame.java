package com.openggf.editor.hud;

import com.openggf.Engine;
import com.openggf.LiveEngineScript;
import com.openggf.camera.Camera;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.editor.EditorCommandPalette;
import com.openggf.editor.LevelEditorController;
import com.openggf.editor.ground.GroundWalk;
import com.openggf.editor.project.EditorProjectStore;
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
import java.util.List;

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
    private static final int WIDTH = Integer.getInteger("openggf.survey.width", 1280), HEIGHT = Integer.getInteger("openggf.survey.height", 720);

    @TempDir Path data;
    private final Path target = Path.of(System.getProperty("openggf.survey.dir", "target/sprite-studio-in-game"));
    private LiveEngineScript live;
    private String game;
    private int shots;
    /** Where the player stood when the editor was opened. */
    private EditorCursorState start;

    @ParameterizedTest @EnumSource(value = GameId.class, names = {"S1", "S2", "S3K"})
    void aSpriteMadeInTheEditorIsMetInTheGame(GameId id) { run(id, this::play); }

    @ParameterizedTest @EnumSource(value = GameId.class, names = {"S1", "S2", "S3K"})
    void aSonicOfYourOwnRunsInTheGame(GameId id) { run(id, this::restyle); }

    @ParameterizedTest @EnumSource(value = GameId.class, names = {"S1", "S2", "S3K"})
    void aHillOfYourOwnCarriesSonic(GameId id) { run(id, this::raise); }

    private void run(GameId id, LiveEngineScript.Script script) {
        File rom = rom(id);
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
        }, engine -> { live = engine; script.play(engine); });
    }

    private static File rom(GameId id) {
        return switch (id) {
            case S1 -> RomTestUtils.ensureSonic1RomAvailable();
            case S2 -> RomTestUtils.ensureSonic2RomAvailable();
            default -> RomTestUtils.ensureSonic3kRomAvailable();
        };
    }

    /** Where the hill begins in the level. */
    private int hill;

    /** Puts a ready hill in the way, paints on it, and walks over it; then saves, reopens and walks again. */
    private void raise(LiveEngineScript engine) throws Exception {
        enterTheEditor();
        command("editor.sprite_studio.ground.title");
        picture("ground-offer");
        click("offer.project");
        live.until("the project", 300, () -> project() && studio().active());
        live.frames(10);
        start = level().worldCursor();
        picture("ground");
        click("ground.shape");
        click("piece.HILL");
        var ground = studio().ground();
        int worldX = ((start.x() + 48 >> 4) + 4) * 16, surface = ground(level().currentLevel(), start.x() + 96, Math.max(0, start.y() - 24));
        int worldY = (Math.round(surface / 16f) - 1) * 16 + 8;
        bringIntoView(worldX, worldY);
        int x = worldX - ground.originX(), y = worldY - ground.originY();
        aim(x, y);
        live.frames(40);
        picture("ground-hill");
        hill = ground.originX() + ground.pieceColumn(x) * 16;
        press(x, y);
        live.frames(60);
        picture("ground-shaped");
        click("ground.picture");
        click("panel.paint." + (2 * 16 + 3));
        ground.brush(3);
        for (int i = 0; i < 3; i++) stroke(hill - ground.originX() + 46 + i * 12, y - 8, hill - ground.originX() + 52 + i * 12, y - 2);
        live.frames(3);
        picture("ground-painted");
        assertEquals(List.of(), hud().ui().cut, "interface text was cut");
        live.tap(GLFW_KEY_ESCAPE);
        live.frames(3);
        assertTrue(!studio().active() && mode() == GameMode.EDITOR);
        picture("ground-back");
        playtest("ground-playtest");

        // What was saved opens as the same level, and plays the same.
        var workspace = live.engine().getEditorProjectWorkspace();
        var store = new EditorProjectStore();
        var file = data.resolve("hill.ogfproject");
        store.save(file, workspace.document());
        var reopened = store.open(file);
        GroundWalk.same(workspace.document().level(), reopened.level());
        live.tap(GLFW_KEY_TAB, GLFW_KEY_LEFT_SHIFT);
        live.until("the editor", 300, () -> mode() == GameMode.EDITOR);
        live.inEngine(() -> workspace.openProject(reopened));
        live.frames(5);
        playtest("ground-reopened");
    }

    private void playtest(String name) {
        level().setWorldCursor(start);
        live.tap(GLFW_KEY_TAB, GLFW_KEY_LEFT_SHIFT);
        live.until("the playtest; the editor says: " + level().statusText(), 600, () -> mode() == GameMode.LEVEL && player() != null);
        live.until("Sonic on the ground", 300, () -> !player().getAir());
        live.frames(60);
        var walk = new GroundWalk(hill);
        live.hold(GLFW_KEY_RIGHT);
        live.until("Sonic on the hill", 400, () -> { walk.note(player()); return player().getCentreX() >= hill + 64; });
        picture(name);
        live.until("Sonic beyond the hill", 400, () -> { walk.note(player()); return player().getCentreX() >= hill + 140; });
        live.release(GLFW_KEY_RIGHT);
        walk.check(game + " " + name);
    }

    /** Draws on Sonic and an object of the game, and sees both while playing. */
    private void restyle(LiveEngineScript engine) throws Exception {
        enterTheEditor();
        openStudio();
        click("offer.project");
        live.until("the project", 300, () -> project() && studio().active());
        String language = System.getProperty("openggf.survey.language", ""), drafts = System.getProperty("openggf.survey.drafts", "");
        if (!language.isEmpty()) com.openggf.i18n.DraftTranslations.select(language, drafts.isEmpty() ? null : Path.of(drafts, language + ".json"));
        game += language + WIDTH;
        hud().ui().strict = true;
        live.frames(4);
        picture("new");
        live.tap(GLFW_KEY_L, GLFW_KEY_LEFT_CONTROL);
        live.frames(2);
        assertEquals(SpriteStudioHud.Page.LOOKS, hud().page);
        live.frames(studio().lookables().size());
        live.frames(5);
        picture("looks");
        click("subject.playable:sonic");
        live.frames(20);
        picture("sonic");
        click("gallery.draw");
        live.frames(5);
        picture("sonic-pose");
        click("panel.color.8");
        stroke(16, 12, 30, 12);
        stroke(16, 13, 30, 13);
        assertTrue(studio().look().changed());
        picture("sonic-drawn");
        var button = hud().ui().find("panel.original").rect;
        int scale = layout().uiScale();
        live.point((button.x() + 5) * scale, (button.y() + 5) * scale);
        live.button(GLFW_MOUSE_BUTTON_LEFT, true);
        picture("sonic-original");
        live.button(GLFW_MOUSE_BUTTON_LEFT, false);
        click("panel.restore");
        assertTrue(!studio().look().changed());
        picture("sonic-restored");
        live.tap(GLFW_KEY_Z, GLFW_KEY_LEFT_CONTROL);
        assertTrue(studio().look().changed());
        click("tab.colors");
        picture("sonic-colours");
        // Sonic goes green: the brightest blues of the palette become greens, in every pose.
        for (int color = 1; color < 8; color++) {
            int word = studio().session().colors()[color], blue = word >> 9 & 7, red = word >> 1 & 7;
            if (blue > red + 1) studio().session().editColor(color, blue << 5 | red << 1, "Green");
        }
        live.frames(2);
        picture("sonic-green");
        live.tap(GLFW_KEY_ESCAPE);
        live.tap(GLFW_KEY_ESCAPE);
        live.frames(20);
        picture("sonic-changed");
        click(hud().ui().find("gallery.looks") != null ? "gallery.looks" : "page.back"); // a small window has only the back arrow
        while (hud().ui().find("subject.monitor").rect.h() < 60) { hud().ui().scrollBy("looks", 24); live.frame(); }
        click("subject.monitor");
        live.frames(4);
        picture("monitor");
        click("gallery.draw");
        click("panel.color.6");
        stroke(8, 8, 30, 8);
        stroke(8, 9, 30, 9);
        live.frames(2);
        picture("monitor-drawn");
        click("sprite.all");
        live.tap(GLFW_KEY_ESCAPE);
        live.frames(3);
        picture("looks-changed");
        assertEquals(List.of(), hud().ui().cut, "interface text was cut");
        live.tap(GLFW_KEY_ESCAPE);
        live.tap(GLFW_KEY_ESCAPE);
        assertTrue(!studio().active());
        live.frames(3);
        picture("back");
        live.tap(GLFW_KEY_TAB, GLFW_KEY_LEFT_SHIFT);
        live.until("the playtest; the editor says: " + level().statusText(), 600, () -> mode() == GameMode.LEVEL && player() != null);
        live.frames(110);
        picture("playtest");
        live.hold(GLFW_KEY_RIGHT);
        for (int i = 0; i < 3; i++) { live.frames(16); picture("run-" + i); }
        live.release(GLFW_KEY_RIGHT);
    }

    private void enterTheEditor() {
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
    }

    private void play(LiveEngineScript engine) {
        enterTheEditor();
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

        // A click on a ring would take hold of it instead of placing something.
        level().currentLevel().replaceRingSpawnsPersisted(java.util.List.of());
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

    private void openStudio() { command("editor.host.sprite_studio_workspace"); }

    /** Chooses an entry of the level editor's command list. */
    private void command(String label) {
        String name = UiMessages.text(label);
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

    /** Drags the ground with the middle button until a spot and a little around it can be seen, as a small window needs. */
    private void bringIntoView(int worldX, int worldY) {
        var view = hud().view;
        var ground = studio().ground();
        for (int i = 0; i < 20; i++) {
            var area = view.area();
            // The ground is a window on the level: its origin moves along with the view.
            double x = view.x(worldX - ground.originX()), y = view.y(worldY - ground.originY());
            if (area.contains(x - 40, y - 24) && area.contains(x + 40, y + 24)) return;
            double middleX = area.x() + area.w() / 2, middleY = area.y() + area.h() / 2;
            double dx = Math.clamp(middleX - x, -area.w() / 3, area.w() / 3), dy = Math.clamp(middleY - y, -area.h() / 3, area.h() / 3);
            int scale = layout().uiScale();
            live.point((middleX - dx / 2) * scale, (middleY - dy / 2) * scale);
            live.button(GLFW_MOUSE_BUTTON_MIDDLE, true);
            live.point((middleX + dx / 2) * scale, (middleY + dy / 2) * scale);
            live.button(GLFW_MOUSE_BUTTON_MIDDLE, false);
            live.frame();
        }
        throw new AssertionError(worldX + "," + worldY + " cannot be dragged into view");
    }

    /** Points at a pixel of the picture. */
    private void aim(int x, int y) { live.point(hud().view.x(x + .5) * layout().uiScale(), hud().view.y(y + .5) * layout().uiScale()); }

    private void press(int x, int y) {
        aim(x, y);
        live.button(GLFW_MOUSE_BUTTON_LEFT, true);
        live.button(GLFW_MOUSE_BUTTON_LEFT, false);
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
