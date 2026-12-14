package com.openggf.graphics;

import com.openggf.platform.gl.GL;
import com.openggf.platform.gl.GlDriver;

import java.lang.reflect.Proxy;

/** Keeps native GL calls out of teardown after the host reports context loss. */
public final class LostGraphicsContext {
    private LostGraphicsContext() { }

    public static void releaseResources(Runnable cleanup) {
        GlDriver previous = GL.driver();
        // Resource owners still need their normal close paths to free native staging
        // buffers, retire sessions and drop names that belonged to the lost context.
        // Only the engine thread owns GL, and the lost context cannot be used again.
        GlDriver retired = (GlDriver) Proxy.newProxyInstance(
                GlDriver.class.getClassLoader(), new Class<?>[]{GlDriver.class},
                (driver, method, args) -> {
                    if (method.getDeclaringClass() == Object.class) {
                        return switch (method.getName()) {
                            case "toString" -> "LostGraphicsContext";
                            case "hashCode" -> System.identityHashCode(driver);
                            case "equals" -> args != null && args.length == 1 && driver == args[0];
                            default -> null;
                        };
                    }
                    return switch (method.getReturnType().getName()) {
                        case "boolean" -> false;
                        case "int" -> 0;
                        case "long" -> 0L;
                        case "float" -> 0f;
                        default -> null;
                    };
                });
        GL.install(retired);
        try {
            cleanup.run();
        } finally {
            GL.install(previous);
        }
    }
}
