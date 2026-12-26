package com.openggf.isolation;

import com.openggf.control.InputHandler;
import com.openggf.data.RomManager;
import com.openggf.graphics.MenuPixelFont;
import com.openggf.graphics.PixelFont;
import com.openggf.isolation.catalog.SessionCatalog;
import com.openggf.platform.HostCapabilities;
import com.openggf.platform.StorageLocations;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.net.Proxy;
import java.net.ProxySelector;
import java.net.SocketAddress;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.glfw.GLFW.*;
import static org.mockito.Mockito.*;

/**
 * No build ships the isolated code-mod feed. Turning it on is the owner's decision, not a
 * resource that a build can pick up. These tests read the player's real classpath.
 */
@Timeout(30)
class TestIsolatedFeedNotPackaged {
    private static final String FEED = "META-INF/openggf/isolated-catalog.properties";

    @TempDir Path root;

    @Test void neitherTheEngineNorAnAndroidSourceSetHoldsTheFeed() throws Exception {
        assertNull(SessionCatalog.class.getClassLoader().getResource(FEED));
        for (String sources : List.of("src/main/resources", "android/app/src")) {
            try (var files = Files.walk(Path.of(sources))) {
                assertEquals(List.of(), files.filter(file -> file.endsWith("isolated-catalog.properties")).toList());
            }
        }
        try (var catalog = SessionCatalog.open(root, root.resolve("mods"))) {
            assertFalse(catalog.configured());
            assertEquals(List.of(), catalog.listings());
        }
    }

    @Test void marketplaceSaysThereIsNoFeedAndMakesNoRequest() throws Exception {
        var requests = new CopyOnWriteArrayList<URI>();
        var previous = ProxySelector.getDefault();
        ProxySelector.setDefault(new ProxySelector() {
            @Override public List<Proxy> select(URI uri) {
                requests.add(uri);
                throw new IllegalStateException("The player tried to contact " + uri);
            }
            @Override public void connectFailed(URI uri, SocketAddress address, IOException failure) { }
        });
        var player = mock(PlayerPlatform.class);
        when(player.storage()).thenReturn(StorageLocations.rootedAt(root));
        when(player.capabilities()).thenReturn(HostCapabilities.DESKTOP);
        when(player.sessionLauncher()).thenReturn(() -> { throw new AssertionError("Started a worker"); });
        when(player.acceptsExternalPackages()).thenReturn(true);
        when(player.acceptsCreatorCode()).thenReturn(true);
        when(player.catalogSignatures()).thenCallRealMethod();
        var drawn = new ArrayList<String>();
        var font = new PixelFont() {
            @Override public void beginMegaBatch() { }
            @Override public void endMegaBatch() { }
            @Override public int measureWidth(String text, float scale) { return MenuPixelFont.textWidth(text, scale); }
            @Override public void drawText(String text, int x, int y, float scale, float r, float g, float b, float a) {
                drawn.add(text);
            }
        };
        var input = new InputHandler();
        // No catalogue is supplied, so the library opens the one this build was packaged with.
        var screen = new SessionScreen(font, null, player, new SessionLibrary(player, mock(RomManager.class)));
        try {
            until(screen, input, drawn, "Discover");
            press(screen, input, GLFW_KEY_ENTER);
            press(screen, input, GLFW_KEY_ENTER);
            assertTrue(draw(screen, drawn).contains("Marketplace"), drawn::toString);
            press(screen, input, GLFW_KEY_DOWN);
            press(screen, input, GLFW_KEY_ENTER);
            assertTrue(draw(screen, drawn).contains("This build has no marketplace feed."), drawn::toString);
            assertFalse(drawn.contains("Catalogue unavailable or signature invalid."), drawn::toString);
            assertTrue(drawn.contains("Marketplace"), "stay on the page");
            assertEquals(List.of(), requests);
        } finally {
            screen.close();
            ProxySelector.setDefault(previous);
        }
    }

    private static List<String> draw(SessionScreen screen, List<String> drawn) {
        drawn.clear();
        screen.render();
        return drawn;
    }

    private static void until(SessionScreen screen, InputHandler input, List<String> drawn, String label)
            throws InterruptedException {
        for (int tries = 0; tries < 1000; tries++) {
            screen.update(input);
            if (draw(screen, drawn).contains(label)) {
                screen.update(input);
                return;
            }
            Thread.sleep(3);
        }
        fail("Waiting for " + label + " in " + drawn);
    }

    private static void press(SessionScreen screen, InputHandler input, int key) {
        input.handleKeyEvent(key, GLFW_PRESS);
        screen.update(input);
        input.update();
        input.handleKeyEvent(key, GLFW_RELEASE);
        input.update();
        screen.update(input);
    }
}
