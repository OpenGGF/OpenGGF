package com.openggf.game.session;

import com.openggf.platform.HostModClasses;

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
        // Android reads frame names only. Identity checks are valid for the APK's prelinked code
        // and for our own signed downloads, whose class names HostModClasses keeps unique.
        // A creator's JAR has neither guarantee.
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
            String name = frame.getClassName();
            Class<?> type = FRAME_TYPES.get(name);
            // Mod classes go away with their loader, so only the APK's own are kept here.
            if (type == null) type = HostModClasses.find(name);
            if (type == null) type = FRAME_TYPES.computeIfAbsent(name, EngineCallerInspectionBootstrap::resolveFrameType);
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
