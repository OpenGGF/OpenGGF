package com.openggf.game.session;

import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/** APK counterpart of the desktop engine caller inspection bootstrap. */
public final class EngineCallerInspectionBootstrap {
    private static final ClassLoader ENGINE = EngineCallerInspectionBootstrap.class.getClassLoader();
    private static final ClassLoader BOOT = Object.class.getClassLoader();
    private static final ConcurrentHashMap<String, Class<?>> FRAME_TYPES = new ConcurrentHashMap<>();

    private EngineCallerInspectionBootstrap() { }

    public static boolean allowsExternalCode() {
        // API 29 exposes stack frame names only. Identity checks are valid for the APK's
        // prelinked code because the engine admits no dynamically loaded creator classes.
        return false;
    }

    public static Optional<Class<?>> callerOutside(Class<?> access, Class<?> boundary) {
        Objects.requireNonNull(access);
        Objects.requireNonNull(boundary);
        for (StackTraceElement frame : new Throwable().getStackTrace()) {
            Class<?> type = FRAME_TYPES.computeIfAbsent(frame.getClassName(),
                    EngineCallerInspectionBootstrap::resolveFrameType);
            ClassLoader loader = type.getClassLoader();
            if (loader == BOOT || loader == null || type == EngineCallerInspectionBootstrap.class
                    || type == access || type == boundary) {
                continue;
            }
            return Optional.of(type);
        }
        return Optional.empty();
    }

    private static Class<?> resolveFrameType(String name) {
        try {
            return Class.forName(name, false, ENGINE);
        } catch (ClassNotFoundException failure) {
            throw new SecurityException("Unable to establish caller identity", failure);
        }
    }
}
