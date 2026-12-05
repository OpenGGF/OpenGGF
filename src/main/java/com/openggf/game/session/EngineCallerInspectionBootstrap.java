package com.openggf.game.session;

import java.util.Optional;
import java.util.Set;

/** Caller identity for engine intake boundaries. The Android packager supplies the ART implementation. */
public final class EngineCallerInspectionBootstrap {
    private static final StackWalker CALLERS = java.lang.StackWalker.getInstance(
            Set.of(StackWalker.Option.RETAIN_CLASS_REFERENCE, StackWalker.Option.SHOW_HIDDEN_FRAMES));

    private EngineCallerInspectionBootstrap() { }

    public static boolean allowsExternalCode() {
        return true;
    }

    public static Optional<Class<?>> callerOutside(Class<?> access, Class<?> boundary) {
        return CALLERS.walk(frames -> frames.map(StackWalker.StackFrame::getDeclaringClass)
                .filter(type -> type != EngineCallerInspectionBootstrap.class
                        && type != access && type != boundary && type.getClassLoader() != null)
                .findFirst());
    }
}
