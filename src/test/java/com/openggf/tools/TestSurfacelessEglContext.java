package com.openggf.tools;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.lwjgl.BufferUtils;
import com.openggf.platform.gl.GL;
import org.lwjgl.glfw.GLFW;
import com.openggf.game.session.EngineContext;
import com.openggf.game.session.EngineServices;

import java.nio.ByteBuffer;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static com.openggf.platform.gl.GL.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;

class TestSurfacelessEglContext {
    private static String incomingBackendProperty;
    private String previousBackendProperty;

    @BeforeAll
    static void captureIncomingBackendProperty() {
        incomingBackendProperty = System.getProperty(SurfacelessEglContext.PROPERTY);
    }

    @AfterAll
    static void fixtureLifecyclePreservesIncomingBackendProperty() {
        assertEquals(incomingBackendProperty, System.getProperty(SurfacelessEglContext.PROPERTY),
                "Fixture lifecycle must preserve the incoming headless backend selection");
    }

    @BeforeEach
    void capturePreviousBackendProperty() {
        previousBackendProperty = System.getProperty(SurfacelessEglContext.PROPERTY);
    }

    @AfterEach
    void restorePreviousBackendProperty() {
        if (previousBackendProperty == null) {
            System.clearProperty(SurfacelessEglContext.PROPERTY);
        } else {
            System.setProperty(SurfacelessEglContext.PROPERTY, previousBackendProperty);
        }
    }

    @Test
    void selectionIsOptInAndRejectsUnknownBackends() {
        System.clearProperty(SurfacelessEglContext.PROPERTY);
        assertFalse(SurfacelessEglContext.requested());
        System.setProperty(SurfacelessEglContext.PROPERTY, SurfacelessEglContext.SURFACELESS);
        assertTrue(SurfacelessEglContext.requested());
        System.setProperty(SurfacelessEglContext.PROPERTY, "x11");
        assertThrows(IllegalArgumentException.class, SurfacelessEglContext::requested);
    }

    @Test
    void failedBootReleasesTheNullPlatformHintBeforeAnotherOwnerInitializes() {
        System.setProperty(SurfacelessEglContext.PROPERTY, SurfacelessEglContext.SURFACELESS);
        // A failed initialization must not leave later native-window owners on the null platform.
        // Mock GLFW here: the regression never connects to a display or opens a window.
        try (var services = mockStatic(EngineServices.class);
             var glfw = mockStatic(GLFW.class)) {
            glfw.when(GLFW::glfwInit).thenReturn(false);
            assertThrows(IllegalStateException.class,
                    () -> new HeadlessGameBoot(64, 32, mock(EngineContext.class)));
            glfw.verify(() -> GLFW.glfwInitHint(GLFW.GLFW_PLATFORM, GLFW.GLFW_PLATFORM_NULL));
            glfw.verify(() -> GLFW.glfwInitHint(GLFW.GLFW_PLATFORM, GLFW.GLFW_ANY_PLATFORM));
        }
    }

    @Test
    void closingBeforeLoadingALevelReleasesGraphicsBeforeTheNextReset() {
        assumeTrue(SurfacelessEglContext.requested());
        var services = EngineContext.fromLegacySingletonsForBootstrap();
        try (var boot = new HeadlessGameBoot(320, 224, services)) {
            assertTrue(services.graphics().isGlInitialized());
        }
        assertFalse(services.graphics().isGlInitialized());
        services.graphics().resetState();
    }

    @Test
    void pbufferBackBufferReadsBackWithoutADisplayConnection() {
        var previous = GL.driver();
        SurfacelessEglContext context;
        try {
            context = SurfacelessEglContext.openRenderer(64, 32, false);
        } catch (RuntimeException | UnsatisfiedLinkError unavailable) {
            if (SurfacelessEglContext.requested()) throw unavailable;
            assumeTrue(false, "surfaceless EGL unavailable: " + unavailable.getMessage());
            return;
        }
        Object first;
        try (context) {
            assertEquals(SurfacelessEglContext.embeddedRequested(), GL.isEmbedded());
            first = GL.getCapabilities();
            glViewport(0, 0, 64, 32);
            glClearColor(0f, 1f, 0f, 1f);
            glClear(GL_COLOR_BUFFER_BIT);
            glReadBuffer(GL_BACK);
            ByteBuffer pixel = BufferUtils.createByteBuffer(4);
            glReadPixels(63, 31, 1, 1, GL_RGBA, GL_UNSIGNED_BYTE, pixel);
            assertEquals(0, pixel.get(0) & 0xFF);
            assertEquals(255, pixel.get(1) & 0xFF);
            assertEquals(GL_NO_ERROR, glGetError());
        }
        assertSame(previous, GL.driver());
        try (var reopened = SurfacelessEglContext.openRenderer(64, 32, false)) {
            assertNotSame(first, GL.getCapabilities());
        }
        assertSame(previous, GL.driver());
    }
}
