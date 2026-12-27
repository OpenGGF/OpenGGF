package com.openggf.game.internal;

import com.openggf.util.EngineCallerAccess;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.IdentityHashMap;
import java.util.Objects;

/**
 * Game-owned provenance for a provider projected by an engine callback host.
 * The final envelope forwards the original host dispatch exactly once. Its
 * immutable source is inspected without invoking provider getters or callbacks.
 */
public final class NativeProviderDispatch {
    private NativeProviderDispatch() { }

    /** Called at host composition, with that host's actual final source/handler. */
    public static InvocationHandler authenticate(InvocationHandler dispatch, Object source, String owner) {
        Class<?> caller = requireEngineCaller();
        Objects.requireNonNull(dispatch, "dispatch");
        Objects.requireNonNull(source, "source");
        if (dispatch.getClass().getClassLoader() != NativeProviderDispatch.class.getClassLoader()
                || (dispatch.getClass() != caller && dispatch.getClass().getDeclaringClass() != caller))
            throw new SecurityException("Provider projection belongs to its actual engine callback host");
        return new PublishedHandler(dispatch, source, owner);
    }

    /** Read the registration behind the selected controller without calling any creator method. */
    public static String controllerOwner(com.openggf.game.mode.GameplayFrameController controller) {
        if (controller == null || !Proxy.isProxyClass(controller.getClass())) return null;
        return Proxy.getInvocationHandler(controller) instanceof PublishedHandler published ? published.owner : null;
    }

    /** Metadata-only proof; callers still invoke the selected provider/proxy. */
    public static boolean matchesNative(Object provider, Class<?> nativeType,
            String methodName, Class<?>... parameters) {
        requireEngineCaller();
        var source = source(provider);
        if (source == null || source.getClass() != nativeType
                || nativeType.getClassLoader() != NativeProviderDispatch.class.getClassLoader()) return false;
        try {
            return nativeType.getMethod(methodName, parameters).getDeclaringClass() == nativeType;
        } catch (NoSuchMethodException missing) {
            return false;
        }
    }

    /** Prove that the selected provider projects a source the engine already owns. */
    public static boolean hasSource(Object provider, Object expected) {
        requireEngineCaller();
        return expected != null && source(provider) == expected;
    }

    private static Object source(Object provider) {
        if (provider == null || !Proxy.isProxyClass(provider.getClass())) return provider;
        var visited = new IdentityHashMap<Object, Boolean>();
        for (int depth = 0; provider != null && depth < 32; depth++) {
            if (visited.put(provider, Boolean.TRUE) != null) return null;
            if (!Proxy.isProxyClass(provider.getClass())) return provider;
            InvocationHandler handler = Proxy.getInvocationHandler(provider);
            if (handler.getClass() != PublishedHandler.class) return null;
            provider = ((PublishedHandler) handler).source;
        }
        return null;
    }

    private static Class<?> requireEngineCaller() {
        Class<?> caller = EngineCallerAccess.callerOutside(NativeProviderDispatch.class);
        if (caller.getClassLoader() != NativeProviderDispatch.class.getClassLoader())
            throw new SecurityException("Native provider projection belongs to engine composition");
        return caller;
    }

    private static final class PublishedHandler implements InvocationHandler {
        private final InvocationHandler dispatch;
        private final Object source;
        private final String owner;

        private PublishedHandler(InvocationHandler dispatch, Object source, String owner) {
            this.owner = owner;
            this.dispatch = dispatch;
            this.source = source;
        }

        @Override public Object invoke(Object proxy, Method method, Object[] args) throws Throwable {
            return dispatch.invoke(proxy, method, args);
        }
    }
}
