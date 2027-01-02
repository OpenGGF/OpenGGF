package com.openggf.tools;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import javax.tools.ToolProvider;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** The desktop builds compile this mod against engine internals, long after the tests have passed. */
class TestNativeStartupControl {
    @Test void compilesAgainstTheEngine(@TempDir Path classes) {
        assertEquals(0, ToolProvider.getSystemJavaCompiler().run(null, null, null, "--release", "25", "-proc:none",
                "-cp", System.getProperty("java.class.path"), "-d", classes.toString(),
                "tools/modding/native-linux/BootstrapControl.java"));
    }
}
