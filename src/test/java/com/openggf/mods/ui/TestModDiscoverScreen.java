package com.openggf.mods.ui;

import com.openggf.ModManagerScreenHost;
import com.openggf.control.InputHandler;
import com.openggf.control.TouchMenuPointer;
import com.openggf.game.session.PatternWindowState;
import com.openggf.platform.HostWindow.TouchAction;
import com.openggf.graphics.MenuPixelFont;
import com.openggf.graphics.PixelFont;
import com.openggf.mods.EffectiveCatalogBuilder;
import com.openggf.mods.ModDescriptor;
import com.openggf.mods.ModFinding;
import com.openggf.mods.ModFindingSeverity;
import com.openggf.mods.ModManifest;
import com.openggf.mods.ModRuntimeFindingStore;
import com.openggf.mods.ModState;
import com.openggf.mods.ModStateStore;
import com.openggf.mods.ModType;
import com.openggf.mods.PendingModStateEditor;
import com.openggf.mods.SemanticVersion;
import com.openggf.mods.VersionRange;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

class TestModDiscoverScreen {
    @TempDir Path root;
    private final List<Ink> drawn = new ArrayList<>();
    private ModManagerScreen screen;

    @Test void browsingDoesNotChangeTheDraftAndShowInModsSelectsTheExactInstalledRow() {
        var local = mod("local", "Sky", "s2", "Local version");
        var sky = mod("eggmans-sky", "Sky", "s3k", "Visit other planets");
        var game = mod("flappy-tails", "Flight", "s3k", "Fly through the sky");
        open(List.of(local, sky, game), Set.of(sky, game), true);
        press(Key.ACCEPT); // Dirty draft on the unbundled row.
        var draft = screen.pendingState();
        assertTrue(draft.entries().getFirst().enabled());
        press(Key.RIGHT, Key.LEFT, Key.LEFT, Key.ACCEPT);
        assertTrue(render().containsAll(List.of("Bundled with OpenGGF", "1 / 2", "Flight", "Sky")));
        assertFalse(render().contains("Local version"));
        press(Key.LEFT); // Last populated category.
        assertTrue(render().containsAll(List.of("Adventures", "Visit other planets", "1 / 1",
                "Once enabled, start S3K from the shelf.")));
        press(Key.DETAILS);
        assertTrue(render().containsAll(List.of("Show in Mods", "Visit other planets", "By Alice, Bob  v1.2.3")));
        press(Key.BACK, Key.BACK);
        assertTrue(render().contains("MOD MANAGER"));
        assertEquals(0, screen.selectedIndex());
        assertEquals(draft, screen.pendingState());
        assertFalse(screen.closeRequested());

        press(Key.ACCEPT);
        assertTrue(render().containsAll(List.of("2 / 2", "Visit other planets")));
        press(Key.ACCEPT);
        screen.update(Key.ACCEPT); // Show in Mods.
        screen.update(Key.ACCEPT); // Holding confirm must not toggle the highlighted mod.
        assertTrue(render().contains("MOD MANAGER"));
        assertEquals(1, screen.selectedIndex());
        assertEquals(draft, screen.pendingState());
        assertFalse(screen.consumeActivationRequested());
        assertFalse(Files.exists(root.resolve("modstate.json")));
    }

    @Test void theCurrentGameAndTheBundleSourceBothLimitWhatAppears() {
        var shared = mod("time-attack", "Race", "any", "Against a ghost");
        var game = mod("emerald-remix", "Remix", "s2", "A new zone");
        var local = mod("boss-rush", "Local", "s2", "Locally installed");
        var damaged = new ModDescriptor(Path.of("broken.jar"), mod("broken", "Broken", "s2", "Broken").manifest(),
                "b".repeat(64), false, List.of(new ModFinding(ModFindingSeverity.ERROR, "BROKEN", "Invalid", null)));
        open(List.of(shared, game, local, damaged), Set.of(shared, game, damaged), false);
        screen.setGameFilter("s1");
        click("Discover");
        assertTrue(render().containsAll(List.of("1 / 1", "Race", "Against a ghost")));
        assertFalse(render().contains("Remix"));
        assertFalse(render().contains("All categories"));
        press(Key.ACCEPT, Key.ACCEPT, Key.ACCEPT);
        assertTrue(render().contains("MOD DETAILS"), "A fixed launch remains read-only after the handoff");
        press(Key.BACK);
        screen.setGameFilter("s2");
        click("Discover");
        assertTrue(render().containsAll(List.of("1 / 2", "Race", "Remix")));
        assertFalse(render().contains("Local"));
        assertFalse(render().contains("Broken"));
        screen.setGameFilter("s3k");
        assertTrue(render().contains("MOD MANAGER"), "Changing scope invalidates old row indices");

        open(List.of(local, damaged), Set.of(damaged), true);
        assertFalse(render().contains("Discover"));
        assertTrue(render().containsAll(List.of("Details", "Order", "Notices", "Apply")));
    }

    @Test void aHorizontalSwipeChangesCategoryWithoutChangingTheLoadOrder() {
        var flight = mod("flappy-tails", "Flight", "s3k", "Fly through the sky");
        var sky = mod("eggmans-sky", "Sky", "s3k", "Visit other planets");
        open(List.of(sky, flight), Set.of(sky, flight), true);
        var draft = screen.pendingState();
        click("Discover");
        assertTrue(render().containsAll(List.of("1 / 2", "Fly through the sky")), "Browse starts in name order");
        var host = new ModManagerScreenHost(screen);
        var input = new InputHandler();
        var pointer = new TouchMenuPointer();
        pointer.touch(input, 1, TouchAction.DOWN, 270, 80, 1);
        pointer.touch(input, 1, TouchAction.UP, 70, 80, 1);
        host.update(input);
        input.update();
        host.update(input);
        assertTrue(render().containsAll(List.of("Arcade", "Flight", "1 / 1")));
        assertFalse(render().contains("Sky"));
        press(Key.BACK);
        assertEquals(draft, screen.pendingState());
        assertEquals(0, screen.selectedIndex());
    }

    @Test void pointerAndWheelCanReachTheEndOfLongTextAndReturnToTheSameListing() {
        List<ModDescriptor> mods = new ArrayList<>();
        for (int i = 0; i < 8; i++) mods.add(mod("pack-" + i, "Game " + i, "s2",
                "A long description with a grapheme e\u0301. ".repeat(40) + "Last line"));
        open(mods, Set.copyOf(mods), true);
        screen.setCartridgeAvailability(Map.of("s2", false));
        click("Discover");
        wheel(-7);
        assertTrue(render().containsAll(List.of("8 / 8", "Game 7", "NO ROM")));
        click("Game 7");
        assertTrue(render().containsAll(List.of("S2 ROM missing", "Locate ROM", "Show in Mods")));
        assertFalse(render().contains("Last line"));
        wheel(-100);
        assertTrue(String.join(" ", render()).contains("Last line"));
        click("Locate ROM");
        assertEquals("s2", screen.consumeLocateRomRequest());
        assertNull(screen.consumeLocateRomRequest());
        screen.setCartridgeAvailability(Map.of("s2", true));
        assertFalse(render().contains("Locate ROM"));
        assertTrue(render().contains("S2 ROM found"));
        click("Back");
        assertTrue(render().containsAll(List.of("8 / 8", "Game 7")));
        click("Game 7");
        click("Show in Mods");
        assertEquals(7, screen.selectedIndex());
        assertTrue(screen.visibleRows().stream().anyMatch(row -> row.identity().equals("pack-7")));
        assertFalse(screen.restartRequired());
    }

    private static ModDescriptor mod(String id, String name, String game, String description) {
        boolean code = "any".equals(game);
        var manifest = new ModManifest(1, id, name, SemanticVersion.parse("1.2.3"), List.of("Alice", "Bob"),
                description, VersionRange.parse("*"), ModType.PATCH, game, code ? "sample.Mod" : null,
                List.of(), Map.of(), Map.of(), null, OptionalInt.empty());
        return new ModDescriptor(Path.of(id + ".jar"), manifest, "a".repeat(64), code, List.of());
    }

    private void open(List<ModDescriptor> mods, Set<ModDescriptor> bundled, boolean editable) {
        var catalog = new EffectiveCatalogBuilder().build(mods, ModState.EMPTY);
        var editor = editable ? new PendingModStateEditor(ModState.EMPTY, catalog.scanned(), new ModStateStore(root))
                : PendingModStateEditor.readOnly(ModState.EMPTY, catalog.scanned());
        var font = new PixelFont() {
            @Override public void beginMegaBatch() { }
            @Override public void endMegaBatch() { }
            @Override public int measureWidth(String text, float scale) { return MenuPixelFont.textWidth(text, scale); }
            @Override public void drawText(String value, int x, int y, float scale, float r, float g, float b, float a) {
                assertTrue(x >= 0 && x + measureWidth(value, scale) <= 320, value);
                assertTrue(y >= 0 && y + MenuPixelFont.glyphLineHeight(scale) <= 224, value);
                drawn.add(new Ink(value, x, y));
            }
        };
        screen = new ModManagerScreen(catalog, editor, new ModRuntimeFindingStore(), ModManagerScreenHost.textSink(font),
                PatternWindowState.EMPTY, bundled.stream().map(ModDescriptor::sourcePath).collect(Collectors.toSet()));
    }

    private record Ink(String value, int x, int y) { }

    private List<String> render() {
        drawn.clear();
        screen.render();
        return drawn.stream().map(Ink::value).toList();
    }

    private void click(String label) {
        render();
        var target = drawn.stream().filter(ink -> ink.value().equals(label)).findFirst()
                .orElseThrow(() -> new AssertionError("Missing " + label + " in " + drawn));
        press(new ModManagerScreen.MenuInput() {
            @Override public int pointerX() { return target.x() + 1; }
            @Override public int pointerY() { return target.y() + 1; }
            @Override public boolean pointerClick() { return true; }
        });
    }

    private void wheel(int delta) {
        press(new ModManagerScreen.MenuInput() { @Override public int wheel() { return delta; } });
    }

    private enum Key implements ModManagerScreen.MenuInput {
        RIGHT, LEFT, DETAILS, ACCEPT, BACK;
        @Override public boolean menuRight() { return this == RIGHT; }
        @Override public boolean menuLeft() { return this == LEFT; }
        @Override public boolean menuDetails() { return this == DETAILS; }
        @Override public boolean menuAccept() { return this == ACCEPT; }
        @Override public boolean menuBack() { return this == BACK; }
    }

    private void press(ModManagerScreen.MenuInput... keys) {
        for (var key : keys) {
            screen.update(key);
            screen.update(ModManagerScreen.MenuInput.NEUTRAL);
        }
    }
}
