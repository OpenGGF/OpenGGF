package com.openggf.graphics;

import org.junit.jupiter.api.Test;

import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertFalse;

class TestFullscreenVertexShaderPortability {
    @Test
    void fullscreenCornersAvoidTheVertexIdArrayLookupThatFailsOnSwiftShader() throws Exception {
        String source = ShaderLoader.loadShaderSource(ShaderProgram.FULLSCREEN_VERTEX_SHADER);
        assertFalse(Pattern.compile("\\[\\s*gl_VertexID\\s*]").matcher(source).find(),
                "SwiftShader ES 3.0 compiles this lookup but fails to rasterize the fullscreen quad");
    }
}
