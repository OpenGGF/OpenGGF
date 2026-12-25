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
        // Android reads frame names only. Identity checks are valid for the APK's prelinked
        // code because the engine admits no dynamically loaded creator classes.
        return false;
    }

    public static Optional<Class<?>> callerOutside(Class<?> access, Class<?> boundary) {
        Objects.requireNonNull(access);
        Objects.requireNonNull(boundary);
        // Every Android version reads Throwable frames, never StackWalker. On API 34 ART, walking
        // with SHOW_HIDDEN_FRAMES past a java.lang.reflect.Proxy frame aborted the process in
        // nativeFetchStackFrameInfo ("Check failed: &proto_id >= proto_ids_ ... core-oj.jar").
        // This loop stops at the first caller, which is never a proxy frame: a proxy method only
        // reaches engine code through Proxy.invoke and its InvocationHandler, whose frame comes first.
        for (StackTraceElement frame : new Throwable().getStackTrace()) {
            Class<?> type = FRAME_TYPES.computeIfAbsent(frame.getClassName(),
                    EngineCallerInspectionBootstrap::resolveFrameType);
            if (isCaller(type, access, boundary)) return Optional.of(type);
        }
        return Optional.empty();
    }

    private static boolean isCaller(Class<?> type, Class<?> access, Class<?> boundary) {
        if (type == EngineCallerInspectionBootstrap.class || type == access || type == boundary) return false;
        ClassLoader loader = type.getClassLoader();
        return loader != BOOT && loader != null;
    }

    private static Class<?> resolveFrameType(String name) {
        try {
            return Class.forName(name, false, ENGINE);
        } catch (ClassNotFoundException failure) {
            throw new SecurityException("Unable to establish caller identity", failure);
        }
    }
}
