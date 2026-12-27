package com.openggf.game.session;

import com.openggf.platform.HostModClasses;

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
    private static final ConcurrentHashMap<String, Class<?>> FRAME_TYPES = new ConcurrentHashMap<>();
    private static final MethodHandle ISOLATED_LOADER = isolatedLoader();

    private EngineCallerInspectionBootstrap() { }

    public static boolean allowsExternalCode() {
        // The player reads frame names only. Identity checks are valid for the APK's prelinked code
        // and for our own signed downloads, whose class names HostModClasses keeps unique.
        // A creator's JAR has neither guarantee. Only an isolated worker that links creator bytecode,
        // with exact frame classes from StackWalker, enables the checks which external code requires.
        return ISOLATED_LOADER != null && isolatedWorkerAdmitsCode() && Walker.INSTANCE != null;
    }

    private static boolean isolatedWorkerAdmitsCode() {
        try {
            return (boolean) ISOLATED_LOADER.invokeExact();
        } catch (Error error) {
            throw error;
        } catch (Throwable failure) {
            throw new SecurityException("Unable to establish the isolated code policy", failure);
        }
    }

    // Resolved by name so this bridge compiles without the engine. A missing engine policy
    // means no worker can admit external code.
    private static MethodHandle isolatedLoader() {
        try {
            Class<?> policy = Class.forName("com.openggf.mods.code.IsolatedModLoader", false, ENGINE);
            return MethodHandles.publicLookup().findStatic(policy, "externalCodeAdmitted",
                    MethodType.methodType(boolean.class));
        } catch (ClassNotFoundException absent) {
            return null;
        } catch (ReflectiveOperationException failure) {
            throw new ExceptionInInitializerError(failure);
        }
    }

    public static Optional<Class<?>> callerOutside(Class<?> access, Class<?> boundary) {
        Objects.requireNonNull(access);
        Objects.requireNonNull(boundary);
        // The player reads Throwable frames on every Android version. On API 34 ART, walking with
        // SHOW_HIDDEN_FRAMES past a java.lang.reflect.Proxy frame aborted the process in
        // nativeFetchStackFrameInfo ("Check failed: &proto_id >= proto_ids_ ... core-oj.jar").
        // The Throwable loop stops at the first caller, which is never a proxy frame: a proxy method
        // only reaches engine code through Proxy.invoke and its InvocationHandler, whose frame comes
        // first. Only an isolated worker that links creator bytecode needs exact frame classes.
        if (allowsExternalCode()) {
            Walker walker = Walker.INSTANCE;
            Function<Stream<?>, Class<?>> firstCaller = frames -> {
                var iterator = frames.iterator();
                // Caller-sensitive invocation can inject a hidden application-loader frame.
                // Start at our own frame, preserving hidden callers outside the boundary.
                boolean pastInvocation = false;
                while (iterator.hasNext()) {
                    Class<?> type = walker.declaringClass(iterator.next());
                    if (!pastInvocation) {
                        pastInvocation = type == EngineCallerInspectionBootstrap.class;
                        continue;
                    }
                    if (isCaller(type, access, boundary)) return type;
                }
                return null;
            };
            try {
                // ART 34 can abort while materialising a proxy frame in a later batch.
                // A bound, adapted MethodHandle adds seven frames ahead of the caller on
                // that runtime, forcing a second, larger fetch. Invoke the cached Method
                // directly here so an ordinary intake fits in the initial short batch.
                return Optional.ofNullable((Class<?>) walker.walk.invoke(walker.instance, firstCaller));
            } catch (java.lang.reflect.InvocationTargetException failed) {
                if (failed.getCause() instanceof Error error) throw error;
                throw new SecurityException("Unable to establish caller identity", failed.getCause());
            } catch (IllegalAccessException failure) {
                throw new SecurityException("Unable to establish caller identity", failure);
            }
        }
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

    // No API 34 types in DEX signatures. Resolve the two public methods once.
    private static final class Walker {
        /** Loaded only in an isolated worker. Null on API 29-33. */
        static final Walker INSTANCE = load();

        private final Object instance;
        private final java.lang.reflect.Method walk;
        private final MethodHandle declaringClass;

        private Walker(Class<?> walker) throws ReflectiveOperationException {
            Class<?> option = Class.forName("java.lang.StackWalker$Option");
            Class<?> frame = Class.forName("java.lang.StackWalker$StackFrame");
            instance = walker.getMethod("getInstance", Set.class, int.class).invoke(null, Set.of(
                    option.getField("RETAIN_CLASS_REFERENCE").get(null),
                    option.getField("SHOW_HIDDEN_FRAMES").get(null)), 8);
            var lookup = MethodHandles.lookup();
            walk = walker.getMethod("walk", Function.class);
            declaringClass = lookup.unreflect(frame.getMethod("getDeclaringClass"))
                    .asType(MethodType.methodType(Class.class, Object.class));
        }

        private static Walker load() {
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
