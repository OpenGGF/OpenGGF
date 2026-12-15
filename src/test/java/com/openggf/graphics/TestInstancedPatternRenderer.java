package com.openggf.graphics;

import com.openggf.platform.gl.GL;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;

class TestInstancedPatternRenderer {
    @Test
    void embeddedDriverUsesCoreInstancingWithoutQueryingVersion() {
        try (var gl = mockStatic(GL.class)) {
            gl.when(GL::isEmbedded).thenReturn(true);
            assertTrue(InstancedPatternRenderer.isInstancingSupported());
            gl.verify(() -> GL.glGetString(GL.GL_VERSION), never());
        }
    }

    @ParameterizedTest
    @CsvSource({
            "4.6 Mesa 25.0, true",
            "3.3.0 NVIDIA, true",
            "3.2 Intel, false",
            "OpenGL ES 3.0 vendor 4.6, false",
            "OpenGL ES 3.x, true"
    })
    void desktopGateParsesFirstNumericVersionOrKeepsTheExistingFallback(String version, boolean supported) {
        assertEquals(supported, InstancedPatternRenderer.atLeastGl33(version));
    }
}
