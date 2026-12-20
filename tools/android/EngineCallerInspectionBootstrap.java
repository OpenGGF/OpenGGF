package com.openggf.game.session;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.stream.Stream;

/** APK counterpart of the desktop engine caller inspection bootstrap. */
public final class EngineCallerInspectionBootstrap {
    private static final ClassLoader ENGINE = EngineCallerInspectionBootstrap.class.getClassLoader();
    private static final ClassLoader BOOT = Object.class.getClassLoader();
    private static final Walker WALKER = Walker.load();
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
        if (WALKER != null) {
            Function<Stream<?>, Class<?>> firstCaller = frames -> {
                var iterator = frames.iterator();
                // Caller-sensitive invocation can inject a hidden application-loader frame.
                // Start at our own frame, preserving hidden callers outside the boundary.
                boolean pastInvocation = false;
                while (iterator.hasNext()) {
                    Class<?> type = WALKER.declaringClass(iterator.next());
                    if (!pastInvocation) {
                        pastInvocation = type == EngineCallerInspectionBootstrap.class;
                        continue;
                    }
                    if (isCaller(type, access, boundary)) return type;
                }
                return null;
            };
            try {
                // Invoke from the bootstrap itself so no helper becomes the apparent caller.
                return Optional.ofNullable((Class<?>) WALKER.walk.invokeExact(firstCaller));
            } catch (Error error) {
                throw error;
            } catch (Throwable failure) {
                throw new SecurityException("Unable to establish caller identity", failure);
            }
        }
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

    // No API 34 types in DEX signatures. Resolve the two public methods once.
    private static final class Walker {
        private final MethodHandle walk;
        private final MethodHandle declaringClass;

        private Walker(Class<?> walker) throws ReflectiveOperationException {
            Class<?> option = Class.forName("java.lang.StackWalker$Option");
            Class<?> frame = Class.forName("java.lang.StackWalker$StackFrame");
            Object instance = walker.getMethod("getInstance", Set.class).invoke(null, Set.of(
                    option.getField("RETAIN_CLASS_REFERENCE").get(null),
                    option.getField("SHOW_HIDDEN_FRAMES").get(null)));
            var lookup = MethodHandles.lookup();
            walk = lookup.unreflect(walker.getMethod("walk", Function.class)).bindTo(instance)
                    .asType(MethodType.methodType(Class.class, Function.class));
            declaringClass = lookup.unreflect(frame.getMethod("getDeclaringClass"))
                    .asType(MethodType.methodType(Class.class, Object.class));
        }

        static Walker load() {
            try {
                return new Walker(Class.forName("java.lang.StackWalker"));
            } catch (ClassNotFoundException unavailable) {
                return null; // API 29-33
            } catch (ReflectiveOperationException failure) {
                throw new ExceptionInInitializerError(failure);
            }
        }

        Class<?> declaringClass(Object frame) {
            try {
                return (Class<?>) declaringClass.invokeExact(frame);
            } catch (Error error) {
                throw error;
            } catch (Throwable failure) {
                throw new SecurityException("Unable to establish frame identity", failure);
            }
        }
    }

    private static Class<?> resolveFrameType(String name) {
        try {
            return Class.forName(name, false, ENGINE);
        } catch (ClassNotFoundException failure) {
            throw new SecurityException("Unable to establish caller identity", failure);
        }
    }
}
