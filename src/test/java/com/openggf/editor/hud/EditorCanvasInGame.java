package com.openggf.editor.hud;

import com.openggf.Engine;
import com.openggf.LiveEngineScript;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.editor.EditorHierarchyDepth;
import com.openggf.editor.LevelEditorController;
import com.openggf.editor.hud.EditorHud.Modal;
import com.openggf.game.GameMode;
import com.openggf.tests.RomTestUtils;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.File;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.lwjgl.glfw.GLFW.*;

/**
 * The level view in the live engine, as large and as small as a window gets: play Green Hill, open the
 * editor and go through its pages with the mouse alone. Run by name with {@code -Dtest=EditorCanvasInGame};
 * pictures for a person to look at go to {@code -Dopenggf.survey.dir} (default target/editor-canvas-in-game).
 */
@Isolated
class EditorCanvasInGame {
    @TempDir Path data;
    private final Path target = Path.of(System.getProperty("openggf.survey.dir", "target/editor-canvas-in-game"));
    private LiveEngineScript live;
    private String size;

    @ParameterizedTest @ValueSource(strings = {"320x224", "640x448", "1280x720", "1920x1080"})
    void theLevelViewIsUsedWithAMouseAlone(String window) {
        File rom = RomTestUtils.ensureSonic1RomAvailable();
        assumeTrue(rom != null, "Needs the Sonic 1 ROM");
        size = window;
        int by = window.indexOf('x');
        LiveEngineScript.play(data, Integer.parseInt(window.substring(0, by)), Integer.parseInt(window.substring(by + 1)), config -> {
            config.setConfigValue(SonicConfiguration.DEFAULT_ROM, "s1");
            config.setConfigValue(SonicConfiguration.SONIC_1_ROM, rom.getAbsolutePath());
            config.setConfigValue(SonicConfiguration.SHOW_LEGAL_DISCLAIMER_ON_STARTUP, false);
            config.setConfigValue(SonicConfiguration.MASTER_TITLE_SCREEN_ON_STARTUP, false);
            config.setConfigValue(SonicConfiguration.TITLE_SCREEN_ON_STARTUP, false);
            config.setConfigValue(SonicConfiguration.LEVEL_SELECT_ON_STARTUP, false);
            config.setConfigValue(SonicConfiguration.EDITOR_ENABLED, true);
            config.setConfigValue(SonicConfiguration.AUDIO_ENABLED, false);
        }, engine -> { live = engine; use(); });
    }

    private void use() {
        int[] playing = new int[1];
        live.until("the level after its title card", 1200, () -> {
            playing[0] = mode() == GameMode.LEVEL ? playing[0] + 1 : 0;
            return playing[0] > 200;
        });
        live.tap(GLFW_KEY_TAB, GLFW_KEY_LEFT_SHIFT);
        live.until("the editor", 120, () -> mode() == GameMode.EDITOR);
        live.frames(5);
        // Back in the middle of the level, away from the bars.
        live.point(layout().width() * scale() / 2., layout().height() * scale() / 2.);
        live.frames(10);
        picture("level");
        click(EditorHud.HIT_BAR, EditorHud.Bar.MENU.ordinal());
        assertEquals(Modal.MENU, hud().modal);
        picture("menu");
        outside();
        assertEquals(Modal.NONE, hud().modal);
        open("Library", Modal.LIBRARY, "library");
        open("Tools", Modal.WHEEL, "tools");
        hud().openPalette();
        live.frames(3);
        picture("palette");
        outside();
        assertEquals(Modal.NONE, hud().modal);
        prompt("Edit block");
        assertEquals(EditorHierarchyDepth.BLOCK, level().depth());
        picture("block");
        click(EditorHud.HIT_BAR, EditorHud.Bar.WORLD.ordinal());
        assertEquals(EditorHierarchyDepth.WORLD, level().depth());
        live.tap(GLFW_KEY_F);
        live.point(layout().width() * scale() / 2., 5);
        live.frames(3);
        picture("bars-hidden");
        click(EditorHud.HIT_BAR, EditorHud.Bar.SHOW_BARS.ordinal());
        assertFalse(hud().chromeHidden());
        // The tour points at the bars that are really there.
        click(EditorHud.HIT_BAR, EditorHud.Bar.MENU.ordinal());
        hud().menuItems.stream().filter(item -> item.label().equals("Restart guided tour")).findFirst().orElseThrow().action().run();
        hud().closeModal();
        live.frames(60);
        picture("tour");
    }

    private void open(String prompt, Modal page, String name) {
        prompt(prompt);
        assertEquals(page, hud().modal);
        picture(name);
        if (page == Modal.LIBRARY) {
            var card = find(EditorHud.HIT_LIBRARY, hud().libraryCursor).rect();
            live.point((card.x() + card.w() / 2) * scale(), (card.y() + card.h() / 2) * scale());
            live.frames(3);
            assertNotNull(find(EditorHud.HIT_FAVOURITE, 0), "The picture under the pointer has its star");
            picture(name + "-card");
        }
        outside();
        assertEquals(Modal.NONE, hud().modal, name);
    }

    // ------------------------------------------------------------------ the mouse

    private void prompt(String label) {
        // A bar too narrow for all its prompts shows them page by page.
        int index = hud().shownPrompts.stream().map(EditorHud.Prompt::label).toList().indexOf(label);
        assertTrue(index >= 0, label);
        live.until(label, 900, () -> find(EditorHud.HIT_PROMPT, index) != null);
        click(EditorHud.HIT_PROMPT, index);
    }

    private EditorHud.Hit find(int kind, int index) {
        return hud().hits.reversed().stream().filter(hit -> hit.modal() == hud().modal && hit.kind() == kind && hit.index() == index).findFirst().orElse(null);
    }

    private void click(int kind, int index) {
        live.frame();
        var hit = find(kind, index);
        assertNotNull(hit, () -> kind + "/" + index + " is not on screen at " + size);
        live.click((hit.rect().x() + hit.rect().w() / 2) * scale(), (hit.rect().y() + hit.rect().h() / 2) * scale());
        live.frames(3);
    }

    /** On the bar at the top, which no page covers. */
    private void outside() {
        live.click(layout().width() * scale() / 2., 1);
        live.frames(3);
    }

    // ------------------------------------------------------------------ what a test can see

    private void picture(String name) { live.picture(target.resolve(size + "-" + name + ".png")); }
    private GameMode mode() { return live.engine().getCurrentGameMode(); }
    private LevelEditorController level() { return live.engine().getLevelEditorController(); }
    private int scale() { return layout().uiScale(); }
    private EditorHud hud() { return (EditorHud) chrome("hud"); }
    private EditorHudLayout layout() { return (EditorHudLayout) chrome("layout"); }

    private Object chrome(String name) {
        try {
            var chrome = Engine.class.getDeclaredField("editorChrome");
            chrome.setAccessible(true);
            var field = EditorHudRuntime.class.getDeclaredField(name);
            field.setAccessible(true);
            return field.get(chrome.get(live.engine()));
        } catch (ReflectiveOperationException missing) { throw new AssertionError(missing); }
    }
}
