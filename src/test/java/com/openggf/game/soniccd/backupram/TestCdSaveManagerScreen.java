package com.openggf.game.soniccd.backupram;

import com.openggf.graphics.OrthoMatrix;
import com.openggf.game.GameServices;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;

class TestCdSaveManagerScreen {
    @Test
    void drawAndClearColorWorkWithoutAnOpenGlContext() {
        var graphics = GameServices.graphics();
        graphics.initHeadless();
        graphics.setProjectionMatrixBuffer(OrthoMatrix.identity());
        var screen = new CdSaveManagerScreen(null);
        screen.initialize();

        assertAll(
                () -> assertDoesNotThrow(screen::draw),
                () -> assertDoesNotThrow(screen::setClearColor));
    }
}
