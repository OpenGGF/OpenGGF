package com.openggf.graphics;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static com.openggf.platform.gl.GL.*;

/**
 * Read-only GPU sampling provenance for the FBZ completion investigation.
 * Call after drawing on the active GL thread. These are the last tilemap draw's
 * uploaded uniforms, not reconstructed camera state or a gameplay mutation.
 * Origin: FBZ remaining visual acceptance, base 51677cdd2 (2026-09-14).
 */
public final class TilemapSamplingDiagnostics {
    private TilemapSamplingDiagnostics() { }

    public static Map<String, byte[]> readTextures(TilemapGpuRenderer renderer, int atlasTexture, int paletteTexture,
                                                   TextureReader reader) {
        return Map.of(
                "foreground.rgba", readPlane(renderer.foregroundTextureForDiagnostics(), reader),
                "background.rgba", readPlane(renderer.backgroundTextureForDiagnostics(), reader),
                "lookup.rgba", reader.read(renderer.lookupTextureForDiagnostics(), false, 0, 0),
                "atlas.indexed", reader.read(atlasTexture, true, 0, 0),
                "palette.rgba", reader.read(paletteTexture, false, 0, 0));
    }

    static byte[] readPlane(TilemapTexture plane, TextureReader reader) {
        return reader.read(plane.getTextureId(), false, plane.getWidthTiles(), plane.getHeightTiles());
    }

    @FunctionalInterface
    public interface TextureReader {
        byte[] read(int texture, boolean indexed, int logicalWidth, int logicalHeight);
    }

    public static Map<String, Object> capture(TilemapGpuRenderer renderer) {
        TilemapShaderProgram shader = renderer.samplingShaderForDiagnostics();
        if (shader == null) throw new IllegalStateException("Tilemap shader is not initialized");
        int program = shader.getProgramId();
        Map<String, Object> result = new LinkedHashMap<>();
        int[] viewport = new int[4];
        glGetIntegerv(GL_VIEWPORT, viewport);
        result.put("framebuffer_viewport", List.of(viewport[0], viewport[1], viewport[2], viewport[3]));
        for (String name : List.of("WorldOffsetX", "WorldOffsetY", "WindowWidth", "WindowHeight",
                "ViewportOffsetX", "ViewportOffsetY", "ViewportWidth", "ViewportHeight",
                "TilemapWidth", "TilemapHeight", "TilemapRingBaseX", "TilemapRingBaseY",
                "AtlasWidth", "AtlasHeight", "LookupSize", "PerLineScrollSampleYOffsetPx")) {
            int location = glGetUniformLocation(program, name);
            if (location >= 0) result.put(name, glGetUniformf(program, location));
        }
        for (String name : List.of("PriorityPass", "WrapY", "PerLineScroll", "PerColumnVScroll")) {
            int location = glGetUniformLocation(program, name);
            if (location >= 0) result.put(name, glGetUniformi(program, location));
        }
        return Map.copyOf(result);
    }
}
