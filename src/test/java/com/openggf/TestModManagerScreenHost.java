package com.openggf;

import com.openggf.control.InputHandler;
import com.openggf.control.*;
import com.openggf.graphics.PixelFont;
import com.openggf.graphics.MenuPixelFont;
import com.openggf.mods.EffectiveModCatalog;
import com.openggf.mods.ModCatalog;
import com.openggf.mods.ModRuntimeFindingStore;
import com.openggf.mods.ModState;
import com.openggf.mods.ModStateStore;
import com.openggf.mods.PendingModStateEditor;
import com.openggf.mods.ui.ModManagerScreen;
import com.openggf.mods.marketplace.ModShelf;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.Mockito.*;

class TestModManagerScreenHost {
    @TempDir Path temp;

    @Test
    void detailsKeyIsSnapshottedAsReadInputRatherThanConfirmation() {
        var input = new InputHandler();
        input.handleKeyEvent(org.lwjgl.glfw.GLFW.GLFW_KEY_F1, org.lwjgl.glfw.GLFW.GLFW_PRESS);
        var snapshot = ModManagerScreenHost.menuInput(input);
        assertTrue(snapshot.menuDetails());
        org.junit.jupiter.api.Assertions.assertFalse(snapshot.menuAccept());
        input.update();
        input.handleKeyEvent(org.lwjgl.glfw.GLFW.GLFW_KEY_F1, org.lwjgl.glfw.GLFW.GLFW_RELEASE);
        input.update();
        assertTrue(snapshot.menuDetails(), "Retained Details input must not close over mutable input");
        org.junit.jupiter.api.Assertions.assertFalse(ModManagerScreenHost.menuInput(input).menuDetails());
    }

    @Test
    void fixedKeysAndControllerBackReachNeutralModUi() {
        InputHandler input = new InputHandler();
        input.handleKeyEvent(org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER, org.lwjgl.glfw.GLFW.GLFW_PRESS);
        input.handleKeyEvent(org.lwjgl.glfw.GLFW.GLFW_KEY_RIGHT, org.lwjgl.glfw.GLFW.GLFW_PRESS);
        assertTrue(ModManagerScreenHost.menuInput(input).menuAccept());
        assertTrue(ModManagerScreenHost.menuInput(input).menuRight());
        var previous = ModManagerScreenHost.menuInput(input);
        input.setLogicalOverride(LogicalInputSnapshot.ofPlayers(
                PlayerInputState.of(0, 0, InputActionMasks.ACTION_C, InputActionMasks.ACTION_C, false, false),
                PlayerInputState.neutral()));
        assertTrue(ModManagerScreenHost.menuInput(input).menuBack());
        assertTrue(previous.menuAccept(), "Retained input must preserve the earlier confirm edge");
        org.junit.jupiter.api.Assertions.assertFalse(previous.menuBack(), "Retained input must not read the new back edge");
        org.junit.jupiter.api.Assertions.assertFalse(ModManagerScreenHost.menuInput(input).menuAccept());
    }

    @Test
    void hostMapsRealInputHandlerAndPixelFontAcrossTheNeutralModUiBoundary() {
        RecordingFont font = new RecordingFont();
        ModCatalog catalog = new ModCatalog(List.of(), EffectiveModCatalog.EMPTY, Map.of());
        PendingModStateEditor editor = new PendingModStateEditor(ModState.EMPTY, catalog.scanned(),
                new ModStateStore(temp.resolve("mods")));
        ModManagerScreen screen = new ModManagerScreen(catalog, editor,
                new ModRuntimeFindingStore(), ModManagerScreenHost.textSink(font));
        ModManagerScreenHost host = new ModManagerScreenHost(screen);
        InputHandler input = new InputHandler();

        host.update(input);
        host.render();

        assertTrue(font.drawn.contains("MOD MANAGER"));
        assertTrue(font.drawn.contains("No mods. Apply to rescan jars."));
        assertFalse(font.drawn.contains("Discover"));
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {false, true})
    void discoverReadsLocalShelfAndRefreshesOnEachVisitOffTheUiThread(boolean deferred) throws Exception {
        var font = new RecordingFont();
        var catalog = new ModCatalog(List.of(), EffectiveModCatalog.EMPTY, Map.of());
        var editor = new PendingModStateEditor(ModState.EMPTY, catalog.scanned(),
                new ModStateStore(temp.resolve("mods")));
        var screen = new ModManagerScreen(catalog, editor,
                new ModRuntimeFindingStore(), ModManagerScreenHost.textSink(font));
        var shelf = mock(ModShelf.class);
        var ui = Thread.currentThread();
        when(shelf.current()).thenAnswer(call -> {
            org.junit.jupiter.api.Assertions.assertNotSame(ui, Thread.currentThread());
            return new ModShelf.Snapshot(List.of(), true, false);
        });
        when(shelf.refresh(any())).thenAnswer(call -> {
            org.junit.jupiter.api.Assertions.assertNotSame(ui, Thread.currentThread());
            return new ModShelf.Snapshot(List.of(), true, false);
        });
        var host = deferred ? ModManagerScreenHost.loading(font,
                java.util.concurrent.CompletableFuture.completedFuture(null), () -> screen, shelf)
                : new ModManagerScreenHost(screen, font, shelf);
        try {
            host.render();
            assertTrue(font.drawn.contains("Discover"), font.drawn.toString());
            verify(shelf, org.mockito.Mockito.never()).refresh(any());
            screen.update(new ModManagerScreen.MenuInput() {
                @Override public boolean menuAccept() { return true; }
            });
            awaitOfflinePage(screen, host, font);
            screen.update(new ModManagerScreen.MenuInput() {
                @Override public boolean menuBack() { return true; }
            });
            screen.update(ModManagerScreen.MenuInput.NEUTRAL);
            screen.update(new ModManagerScreen.MenuInput() {
                @Override public boolean menuAccept() { return true; }
            });
            awaitOfflinePage(screen, host, font);
            verify(shelf, org.mockito.Mockito.timeout(5000).times(3)).current();
            verify(shelf, org.mockito.Mockito.timeout(5000).times(2)).refresh(any());
            verifyNoMoreInteractions(shelf);
            assertFalse(screen.consumeActivationRequested());
        } finally {
            host.close();
        }
    }

    private void awaitOfflinePage(ModManagerScreen screen, ModManagerScreenHost host, RecordingFont font)
            throws InterruptedException {
        long deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(5);
        do {
            screen.update(ModManagerScreen.MenuInput.NEUTRAL);
            font.drawn.clear();
            host.render();
            if (font.drawn.contains("Refresh")) break;
            Thread.sleep(5);
        } while (System.nanoTime() < deadline);
        assertTrue(String.join(" ", font.drawn).contains("Catalogue unavailable."), font.drawn.toString());
    }

    @Test
    void backDuringLoadingDoesNotBuildDiscoverOrCancelSharedPreparation() {
        var gate = new java.util.concurrent.CompletableFuture<Void>();
        var shelf = mock(ModShelf.class);
        var host = ModManagerScreenHost.loading(new RecordingFont(), gate,
                () -> { throw new AssertionError("Closed manager was built"); }, shelf);
        host.pointer(0, 0, false, false, true, 0);
        host.update(new InputHandler());
        assertTrue(host.consumeCloseRequested());
        host.close();
        assertTrue(gate.complete(null));
        org.junit.jupiter.api.Assertions.assertNull(host.screen());
        verifyNoInteractions(shelf);
    }

    @Test
    void loadingHostIsNullSafeAndForwardsTouchPresentationOnceScreenArrives() {
        RecordingFont font = new RecordingFont();
        var gate = new java.util.concurrent.CompletableFuture<Void>();
        ModCatalog catalog = new ModCatalog(List.of(), EffectiveModCatalog.EMPTY, Map.of());
        PendingModStateEditor editor = new PendingModStateEditor(ModState.EMPTY, catalog.scanned(),
                new ModStateStore(temp.resolve("mods-late")));
        ModManagerScreenHost host = ModManagerScreenHost.loading(font, gate, () ->
                new ModManagerScreen(catalog, editor, new ModRuntimeFindingStore(),
                        ModManagerScreenHost.textSink(font)), null);

        // Every ModManagerView query must be null-safe while the screen is still loading.
        org.junit.jupiter.api.Assertions.assertTrue(host.isLoading());
        org.junit.jupiter.api.Assertions.assertFalse(host.showingCover());
        org.junit.jupiter.api.Assertions.assertNull(host.screenshot());
        org.junit.jupiter.api.Assertions.assertNull(host.reloadSelection());
        org.junit.jupiter.api.Assertions.assertNull(host.consumeLocateRomRequest());
        org.junit.jupiter.api.Assertions.assertFalse(host.consumeActivationRequested());
        host.activationFailed("ignored while loading");

        InputHandler input = new InputHandler();
        InputHandlerInternalAccess.noteTouch(input);
        assertTrue(ModManagerScreenHost.menuInput(input).touch());
        host.update(input);
        host.render();

        // Once the worker completes, the host promotes and forwards touch input cleanly.
        gate.complete(null);
        font.drawn.clear();
        host.update(input);
        host.render();

        org.junit.jupiter.api.Assertions.assertFalse(host.isLoading());
        org.junit.jupiter.api.Assertions.assertFalse(host.showingCover());
        assertTrue(font.drawn.contains("MOD MANAGER"));
        assertTrue(font.drawn.contains("No mods. Apply to rescan jars."));
    }

    @Test
    void searchShortcutAndTextEditorFilterDiscoverEndToEnd() throws Exception {
        var font = new RecordingFont();
        var catalog = new ModCatalog(List.of(), EffectiveModCatalog.EMPTY, Map.of());
        var editor = new PendingModStateEditor(ModState.EMPTY, catalog.scanned(),
                new ModStateStore(temp.resolve("mods-search")));
        var screen = new ModManagerScreen(catalog, editor,
                new ModRuntimeFindingStore(), ModManagerScreenHost.textSink(font));
        var shelf = mock(ModShelf.class);
        var version = new ModShelf.Version("1.0", 1000, "a".repeat(64));
        var cover = new com.openggf.mods.catalogue.ModCatalogue.Screenshot("b".repeat(64), 200, 104, 60);
        var sitar = new ModShelf.Entry("sitar-hero", ModShelf.Source.OPENGGF, ModShelf.Kind.GAME,
                "Sitar Hero", "Rhythm action", List.of("OpenGGF"), "any", cover, List.of(),
                version, null, null, ModShelf.State.AVAILABLE, false, "");
        var golf = new ModShelf.Entry("putt-putt-paradise", ModShelf.Source.OPENGGF, ModShelf.Kind.GAME,
                "Putt Putt Paradise", "Mini golf", List.of("OpenGGF"), "s2", cover, List.of(),
                version, null, null, ModShelf.State.AVAILABLE, false, "");
        var snapshot = new ModShelf.Snapshot(List.of(sitar, golf), false, false);
        when(shelf.current()).thenReturn(snapshot);
        when(shelf.refresh(any())).thenReturn(snapshot);

        var host = new ModManagerScreenHost(screen, font, shelf);
        var input = new InputHandler();
        try {
            // Open Discover from empty Installed via Enter.
            input.handleKeyEvent(org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER, org.lwjgl.glfw.GLFW.GLFW_PRESS);
            host.update(input);
            input.update();
            input.handleKeyEvent(org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER, org.lwjgl.glfw.GLFW.GLFW_RELEASE);
            host.update(input);
            input.update();

            long deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(5);
            do {
                host.update(input);
                font.drawn.clear();
                host.render();
                if (font.drawn.contains("Sitar Hero")) break;
                Thread.sleep(5);
            } while (System.nanoTime() < deadline);
            assertTrue(font.drawn.contains("Sitar Hero"), font.drawn.toString());
            assertTrue(font.drawn.contains("Putt Putt Paradise"), font.drawn.toString());

            // Press / to open the Marketplace search editor.
            input.handleKeyEvent(org.lwjgl.glfw.GLFW.GLFW_KEY_SLASH, org.lwjgl.glfw.GLFW.GLFW_PRESS);
            host.update(input);
            input.update();
            input.handleKeyEvent(org.lwjgl.glfw.GLFW.GLFW_KEY_SLASH, org.lwjgl.glfw.GLFW.GLFW_RELEASE);
            host.update(input);
            input.update();
            font.drawn.clear();
            host.render();
            assertTrue(font.drawn.contains("SEARCH"), font.drawn.toString());
            assertFalse(host.showingCover());

            // Type "sitar" and press Enter to filter Discover immediately.
            for (char c : "sitar".toCharArray()) MenuInput.handleCharEvent(input, c);
            host.update(input);
            input.update();
            input.handleKeyEvent(org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER, org.lwjgl.glfw.GLFW.GLFW_PRESS);
            host.update(input);
            font.drawn.clear();
            host.render();
            assertTrue(font.drawn.contains("Sitar Hero"), font.drawn.toString());
            assertFalse(font.drawn.contains("Putt Putt Paradise"), font.drawn.toString());
            assertTrue(font.drawn.contains("1 / 2"), font.drawn.toString());
            assertTrue(font.drawn.contains("CLEAR"), font.drawn.toString());
            input.update();
            input.handleKeyEvent(org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER, org.lwjgl.glfw.GLFW.GLFW_RELEASE);
            host.update(input);
            input.update();

            // Ctrl+F reopens the search editor; Escape cancels and keeps the active filter.
            input.handleKeyEvent(org.lwjgl.glfw.GLFW.GLFW_KEY_LEFT_CONTROL, org.lwjgl.glfw.GLFW.GLFW_PRESS);
            input.handleKeyEvent(org.lwjgl.glfw.GLFW.GLFW_KEY_F, org.lwjgl.glfw.GLFW.GLFW_PRESS);
            host.update(input);
            input.update();
            input.handleKeyEvent(org.lwjgl.glfw.GLFW.GLFW_KEY_F, org.lwjgl.glfw.GLFW.GLFW_RELEASE);
            input.handleKeyEvent(org.lwjgl.glfw.GLFW.GLFW_KEY_LEFT_CONTROL, org.lwjgl.glfw.GLFW.GLFW_RELEASE);
            host.update(input);
            input.update();
            font.drawn.clear();
            host.render();
            assertTrue(font.drawn.contains("SEARCH"), font.drawn.toString());

            input.handleKeyEvent(org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE, org.lwjgl.glfw.GLFW.GLFW_PRESS);
            host.update(input);
            input.update();
            input.handleKeyEvent(org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE, org.lwjgl.glfw.GLFW.GLFW_RELEASE);
            host.update(input);
            input.update();
            font.drawn.clear();
            host.render();
            assertTrue(font.drawn.contains("Sitar Hero"), font.drawn.toString());
            assertFalse(font.drawn.contains("Putt Putt Paradise"), font.drawn.toString());

            // Escape on Discover clears the search and restores every mod.
            input.handleKeyEvent(org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE, org.lwjgl.glfw.GLFW.GLFW_PRESS);
            host.update(input);
            input.update();
            input.handleKeyEvent(org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE, org.lwjgl.glfw.GLFW.GLFW_RELEASE);
            host.update(input);
            input.update();
            font.drawn.clear();
            host.render();
            assertTrue(font.drawn.contains("Sitar Hero"), font.drawn.toString());
            assertTrue(font.drawn.contains("Putt Putt Paradise"), font.drawn.toString());
        } finally {
            host.close();
        }
    }

    private static final class RecordingFont extends PixelFont {
        private final List<String> drawn = new ArrayList<>();

        @Override public int measureWidth(String text, float scale) { return MenuPixelFont.textWidth(text, scale); }
        @Override public void beginMegaBatch() { }
        @Override public void endMegaBatch() { }
        @Override public void drawText(String text, int x, int y, float scale,
                                       float r, float g, float b, float a) {
            drawn.add(text);
        }
    }
}
