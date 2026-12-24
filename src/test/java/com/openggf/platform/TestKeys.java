package com.openggf.platform;

import org.junit.jupiter.api.Test;
import org.lwjgl.glfw.GLFW;

import java.lang.reflect.Modifier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TestKeys {
    @Test
    void everyCodeMatchesGlfw() throws ReflectiveOperationException {
        int checked = 0;
        for (var field : Keys.class.getFields()) {
            if (!Modifier.isStatic(field.getModifiers())) continue;
            assertEquals(GLFW.class.getField(field.getName()).getInt(null), field.getInt(null), field.getName());
            checked++;
        }
        assertTrue(checked > 100, "checked " + checked);
    }
}
