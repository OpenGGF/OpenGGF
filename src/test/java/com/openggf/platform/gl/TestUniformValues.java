package com.openggf.platform.gl;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class TestUniformValues {
    @Test void repeatedPassesKeepValuesUntilAnOverlappingWriteOrRelink() {
        var uniforms = new UniformValues();
        uniforms.use(7);
        assertTrue(uniforms.changed(0, 0));
        assertFalse(uniforms.changed(0, 0));
        uniforms.use(11);
        assertTrue(uniforms.changed(0, 0));
        uniforms.use(7);
        assertFalse(uniforms.changed(0, 0));
        assertTrue(uniforms.changed(0, Float.floatToRawIntBits(-0f)));
        uniforms.invalidate();
        assertTrue(uniforms.changed(0, Float.floatToRawIntBits(-0f)));
    }

    @Test void alternatingPlanesKeepTheirDenseInputs() {
        var uniforms = new UniformValues();
        for (int pass = 0; pass < 2; pass++) {
            for (int program = 1; program <= 8; program++) {
                uniforms.use(program);
                for (int location = 0; location < 48; location++) {
                    assertEquals(pass == 0, uniforms.changed(location, program));
                }
            }
        }
    }

    @Test void sparseLocationsAndReusedNamesCanOnlyCauseExtraUploads() {
        var uniforms = new UniformValues();
        uniforms.use(1);
        assertTrue(uniforms.changed(5, 15));
        assertTrue(uniforms.changed(1029, 15));
        assertTrue(uniforms.changed(5, 15));
        assertTrue(uniforms.changed(Integer.MAX_VALUE, 0));
        uniforms.invalidate();
        uniforms.use(1);
        assertTrue(uniforms.changed(Integer.MAX_VALUE, 0));
    }

    @Test void matrixWritesSnapshotTheCallerArrayAndRespectRelink() {
        var uniforms = new UniformValues();
        float[] projection = new float[16];
        uniforms.use(5);
        assertTrue(uniforms.matrixChanged(3, false, projection));
        projection[0] = 1;
        assertTrue(uniforms.matrixChanged(3, false, projection));
        assertFalse(uniforms.matrixChanged(3, false, projection.clone()));
        uniforms.invalidate();
        assertTrue(uniforms.matrixChanged(3, false, projection));
    }
}
