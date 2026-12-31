package com.openggf.mods.runtime;

import com.openggf.game.CharacterDefinition;
import com.openggf.game.CharacterKey;
import com.openggf.game.GameModule;
import com.openggf.game.ModKeySyntax;
import com.openggf.game.internal.NativeFixedLevelObjectPass;
import com.openggf.game.patch.DelegatingGameModule;
import com.openggf.game.patch.GamePatch;
import com.openggf.game.patch.GameplayLaunchRequest;
import com.openggf.game.patch.LogicalRom;
import com.openggf.game.patch.PatchContext;
import com.openggf.game.rewind.NativeRewindAdapterPublication;
import com.openggf.game.rewind.RewindSnapshottable;
import com.openggf.mods.code.ModFaultBoundary;
import com.openggf.mods.runtime.OwnerBoundCallbacks.InterfaceKind;

import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** Engine-owned callback ownership for explicit patches; owner comes from the published runtime plan. */
public final class OwnerBoundGamePatch {
    private OwnerBoundGamePatch() { }

    public static GamePatch wrap(String owner, GamePatch patch, ModFaultBoundary boundary) {
        requireEngineCaller();
        String trustedOwner = ModKeySyntax.requireManifestId(owner);
        Objects.requireNonNull(patch, "patch");
        if (boundary == null) return patch; // Registration-only callers may intentionally have no runtime callback boundary.
        // ART 34 can abort in StackWalker when it reaches a generated java.lang.reflect.Proxy
        // method. Keep the registration callbacks on ordinary frames, including the ownership
        // and rewind checks made while the callback is still on the stack.
        return new GamePatch() {
            private final IdentityHashMap<Object, CharacterMetadata> metadata = new IdentityHashMap<>();

            @Override public String id() { return boundary.call(trustedOwner, patch::id); }
            @Override public String displayName() { return boundary.call(trustedOwner, patch::displayName); }
            @Override public String baseGameId() { return boundary.call(trustedOwner, patch::baseGameId); }
            @Override public boolean activatesFor(GameplayLaunchRequest request) {
                return boundary.call(trustedOwner, () -> patch.activatesFor(request));
            }
            @Override public Set<LogicalRom> romPrerequisites() {
                return boundary.call(trustedOwner, patch::romPrerequisites);
            }
            @Override public Set<LogicalRom> optionalRomPrerequisites() {
                return boundary.call(trustedOwner, patch::optionalRomPrerequisites);
            }
            @Override public List<String> providedMainCharacters() {
                return boundary.call(trustedOwner, patch::providedMainCharacters);
            }
            @Override public Map<CharacterKey, CharacterDefinition> providedCharacterDefinitions() {
                return boundary.call(trustedOwner, () ->
                        characterMetadata(trustedOwner, patch.providedCharacterDefinitions(), boundary, metadata));
            }
            @Override public GameModule apply(GameModule base, PatchContext context) {
                NativeRewindAdapterPublication.reserve(base);
                return boundary.call(trustedOwner, () -> {
                    GameModule result = patch.apply(base, context);
                    NativeRewindAdapterPublication.reserve(base);
                    Objects.requireNonNull(result, "Patch apply returned null");
                    return result == base ? base : module(trustedOwner, result, base, boundary, false);
                });
            }
            @Override public String toString() { return "OwnerBoundGamePatch[" + trustedOwner + "]"; }
        };
    }

    /** Existing standalone wrappers already guard providers; this adds the missing adapter-list element boundary. */
    public static GameModule wrapStandaloneRewinds(String owner, GameModule delegate, ModFaultBoundary boundary) {
        requireEngineCaller();
        return module(ModKeySyntax.requireManifestId(owner), Objects.requireNonNull(delegate, "delegate"), null,
                Objects.requireNonNull(boundary, "boundary"), true);
    }

    /** Engine-only access to the verified inherited module behind one patch projection. */
    public static GameModule inheritedModule(GameModule module) {
        requireEngineCaller();
        if (!Proxy.isProxyClass(module.getClass())) return null;
        var handler = Proxy.getInvocationHandler(module);
        return handler instanceof Handler owned && owned.base instanceof GameModule inherited ? inherited : null;
    }

    /** Find the innermost patch that returned this exact level. Outer patches may delegate
     * an override unchanged. Never reload a level or ask a patch about its ownership. */
    public static String levelOwner(GameModule module, com.openggf.level.Level level) {
        if (level == null) return null;
        String owner = null;
        while (module != null) {
            if (module instanceof DelegatingGameModule decorator) {
                module = decorator.base();
            } else if (Proxy.isProxyClass(module.getClass())
                    && Proxy.getInvocationHandler(module) instanceof Handler handler) {
                if (handler.override != null && handler.override.get() == level) owner = handler.owner;
                module = handler.inheritedModule();
            } else break;
        }
        return owner;
    }

    /** Engine-only BOOL proof for the fixed native title operation, never delegate access. */
    public static boolean hasNativeTitleWorldUpdate(Object provider) {
        requireEngineCaller();
        return com.openggf.game.sonic3k.titlecard.S3kTitleCardWorldAccess.isNativeWorldUpdate(provider);
    }

    /** Engine-only BOOL proof for the fixed native results operation, never delegate access. */
    public static boolean hasNativeSpecialResultsWorldCreation(Object provider) {
        requireEngineCaller();
        return com.openggf.game.sonic3k.specialstage.S3kSpecialStageWorldAccess.isNativeWorldCreation(provider);
    }

    private static void requireEngineCaller() {
        ClassLoader caller = com.openggf.util.EngineCallerAccess
                .callerOutside(OwnerBoundGamePatch.class).getClassLoader();
        if (caller != OwnerBoundGamePatch.class.getClassLoader())
            throw new SecurityException("Creator patch ownership belongs to its engine registration");
    }

    private static GameModule module(String owner, GameModule delegate, GameModule base,
                                     ModFaultBoundary boundary, boolean rewindOnly) {
        var handler = new Handler(owner, delegate, base, boundary, new IdentityHashMap<>(), rewindOnly);
        return (GameModule)Proxy.newProxyInstance(GameModule.class.getClassLoader(), new Class<?>[]{GameModule.class}, handler);
    }

    private static final class Handler implements InvocationHandler, com.openggf.game.internal.InheritedGameModuleProvider {
        final String owner;
        final Object delegate;
        final Object base;
        final ModFaultBoundary boundary;
        final IdentityHashMap<Object, Object> wrappers;
        final boolean rewindOnly;
        // The delegate/base class pair is fixed for this handler and dies with the projection.
        private final Map<Method, Boolean> inheritedMethods;
        String rewindKey;
        private java.lang.ref.WeakReference<com.openggf.level.Level> override;

        Handler(String owner, Object delegate, Object base, ModFaultBoundary boundary,
                IdentityHashMap<Object, Object> wrappers, boolean rewindOnly) {
            this.owner = owner; this.delegate = delegate; this.base = base;
            this.boundary = boundary; this.wrappers = wrappers; this.rewindOnly = rewindOnly;
            inheritedMethods = delegate instanceof GameModule && base instanceof GameModule
                    ? new ConcurrentHashMap<>() : null;
        }

        @Override public GameModule inheritedModule() {
            return base instanceof GameModule inherited ? inherited : null;
        }

        @Override public Object invoke(Object proxy, Method method, Object[] args) throws Throwable {
            if (method.getDeclaringClass() == Object.class) return objectMethod(proxy, method, args, owner);
            if (rewindKey != null && method.getName().equals("key") && method.getParameterCount() == 0) return rewindKey;
            if (delegate instanceof com.openggf.game.AbstractLevelEventManager manager
                    && method.getDeclaringClass() == com.openggf.game.LevelEventRewindResolver.class) {
                return boundary.call(owner, () -> switch (method.getName()) {
                    case "resolveLevelEventRewindManager" -> null; // Concrete mutable manager stays behind its owner projection.
                    case "resolveLevelEventRewindAdapters" -> {
                        var result = new ArrayList<RewindSnapshottable<?>>();
                        result.add((RewindSnapshottable<?>)proxy);
                        for (RewindSnapshottable<?> extra : manager.extraRewindAdapters())
                            result.add((RewindSnapshottable<?>)callback(Objects.requireNonNull(extra),RewindSnapshottable.class,null));
                        yield List.copyOf(result);
                    }
                    case "reconcileLevelEventAfterRewindRestore" -> { manager.reconcileAfterRewindRestore(); yield null; }
                    default -> throw new IllegalArgumentException("Unknown level event resolver method: " + method);
                });
            }
            boolean adapters = delegate instanceof GameModule && method.getName().equals("rewindAdapters");
            if (rewindOnly && !adapters || !rewindOnly && inheritedModuleMethod(method)) return directInvoke(delegate, method, args);
            // Only the host can own the fixed object pass. Android can allocate a fresh
            // lambda on each lookup, so comparing two answers would wrap the host's own
            // pass as a mod callback and NativeFixedLevelObjectPass would reject it.
            if (args != null && args.length == 1 && args[0] == NativeFixedLevelObjectPass.class
                    && method.getName().equals("getGameService") && base instanceof GameModule host) {
                return host.getGameService(NativeFixedLevelObjectPass.class);
            }
            // Getter identity is compared outside this owner's boundary: a native or earlier owner's failure stays theirs.
            Object inherited = base != null && !method.getName().startsWith("create")
                    && (adapters || (queryInterface(method, args) != null || characterRegistryQuery(method, args))
                        && (method.getParameterCount() == 0 || method.getName().equals("getGameService")))
                    ? directInvoke(base, method, args) : null;
            return boundary.call(owner, () -> returned(method, args,
                    OwnerBoundDifficultyPolicies.invoke(delegate,method,args,
                            offeredArgs -> ownedInvoke(delegate,method,offeredArgs)), inherited, adapters));
        }
        private boolean inheritedModuleMethod(Method method) throws NoSuchMethodException {
            if (inheritedMethods == null) return false;
            Boolean cached = inheritedMethods.get(method);
            if (cached != null) return cached;
            boolean inherited = resolveInheritedMethod(method);
            inheritedMethods.put(method, inherited);
            return inherited;
        }
        private boolean resolveInheritedMethod(Method method) throws NoSuchMethodException {
            Method implementation = delegate.getClass().getMethod(method.getName(), method.getParameterTypes());
            Class<?> declaring = implementation.getDeclaringClass();
            if (declaring == DelegatingGameModule.class || declaring == GameModule.class) return true;
            // A native subclass that only overrides one seam must not claim its other inherited native callbacks.
            return !Proxy.isProxyClass(delegate.getClass()) && !Proxy.isProxyClass(base.getClass())
                    && declaring == base.getClass().getMethod(method.getName(), method.getParameterTypes()).getDeclaringClass();
        }
        private Object returned(Method method, Object[] args, Object value, Object inherited, boolean adapters) {
            if (delegate instanceof GameModule && method.getName().equals("loadLevelOverride")
                    && value instanceof com.openggf.level.Level level) {
                // An override can replace a stock act without registering a new zone.
                override = new java.lang.ref.WeakReference<>(level);
            }
            if (method.getName().equals("freshLevelStartPosition")
                    && (!(value instanceof Optional<?> position)
                    || position.isPresent() && !(position.orElseThrow() instanceof com.openggf.game.LevelStartPosition))) {
                throw new IllegalArgumentException("freshLevelStartPosition must return Optional<LevelStartPosition>");
            }
            // ControlledFrameRuntime requires both values. Reject a missing result
            // here while the callback is still attributed to its registered owner.
            if (value == null && delegate instanceof com.openggf.game.mode.GameplayFrameController
                    && (method.getName().equals("beforeFrame") || method.getName().equals("nativeInput"))) {
                throw new IllegalArgumentException(method.getName() + " returned null");
            }
            value = OwnerBoundInitialization.returned(owner,boundary,com.openggf.io.ModInputLimits.DEFAULT_MAX_COLLECTION_ENTRIES,
                    delegate,method,value);
            if (delegate instanceof RewindSnapshottable<?> && method.getName().equals("capture")
                    && method.getParameterCount() == 0)
                value = Objects.requireNonNull(value,"Owned rewind snapshot");
            if (delegate instanceof com.openggf.game.zone.ZoneRuntimeState && method.getName().equals("captureBytes"))
                value = Objects.requireNonNull(value,"Owned zone runtime snapshot");
            if (delegate instanceof com.openggf.game.render.SpecialRenderEffect && method.getName().equals("stage"))
                value = Objects.requireNonNull(value,"Owned render effect stage");
            if (delegate instanceof com.openggf.game.save.SaveSnapshotProvider && method.getName().equals("captureSaveFields"))
                return com.openggf.game.save.RuntimeSaveCapture.freezeFields(saveFields(value));
            boolean eventAdapters = delegate instanceof com.openggf.game.LevelEventRewindResolver
                    && method.getName().equals("resolveLevelEventRewindAdapters");
            if (adapters || eventAdapters) {
                if (!(value instanceof List<?> list)) throw new IllegalArgumentException("rewindAdapters must return a list");
                if (value == inherited) return value;
                Set<Object> nativeAdapters = Collections.newSetFromMap(new IdentityHashMap<>());
                if (inherited instanceof List<?> inheritedList) nativeAdapters.addAll(inheritedList);
                var result = new ArrayList<RewindSnapshottable<?>>(list.size());
                for (Object entry : list) {
                    if (!(entry instanceof RewindSnapshottable<?> adapter)) throw new IllegalArgumentException("Invalid rewind adapter");
                    result.add(nativeAdapters.contains(adapter) ? adapter
                            : (RewindSnapshottable<?>)callback(adapter, RewindSnapshottable.class, null));
                }
                return List.copyOf(result);
            }
            if (characterRegistryQuery(method, args) || value instanceof com.openggf.game.PlayableCharacterRegistry) {
                if (value == inherited && value != null) return value;
                synchronized (wrappers) {
                    Object cached = wrappers.get(value);
                    if (cached != null) return cached;
                    requireCacheRoom();
                    var registry = com.openggf.mods.code.OwnedCharacterRegistry.bind(owner,
                            (com.openggf.game.PlayableCharacterRegistry)value,
                            (com.openggf.game.PlayableCharacterRegistry)inherited,boundary);
                    wrappers.put(value,registry);
                    return registry;
                }
            }
            if (value == null || value == inherited) return value;
            Class<?> contract = queryInterface(method, args);
            if (contract == null) return value;
            return callback(value, contract, inherited);
        }
        private Object callback(Object value, Class<?> contract, Object inherited) {
            if (!callbackInterface(contract)) return value;
            if (value instanceof RewindSnapshottable<?>
                    && com.openggf.game.rewind.RewindAdapterOwnership.isBound(value)) return value;
            synchronized (wrappers) {
                Object cached = wrappers.get(value);
                if (cached != null) return cached;
                requireCacheRoom();
                var interfaces = new LinkedHashSet<Class<?>>(); interfaces.add(contract);
                // A controller can also be a rewind adapter. One stable proxy must preserve all its public engine contracts.
                collectInterfaces(value.getClass(), interfaces);
                if (value instanceof com.openggf.game.AbstractLevelEventManager)
                    interfaces.add(com.openggf.game.LevelEventRewindResolver.class);
                Handler handler = new Handler(owner, value, inherited, boundary, wrappers, false);
                ClassLoader loader = contract.getClassLoader() == null ? GameModule.class.getClassLoader() : contract.getClassLoader();
                Object wrapped = Proxy.newProxyInstance(loader, interfaces.toArray(Class<?>[]::new),
                        com.openggf.game.internal.NativeProviderDispatch.authenticate(handler, value, owner));
                if (value instanceof RewindSnapshottable<?> adapter) {
                    handler.rewindKey = com.openggf.game.rewind.RewindAdapterOwnership.bindDelegate(wrapped, value, owner,
                            boundary.call(owner, adapter::key));
                }
                wrappers.put(value, wrapped); return wrapped;
            }
        }
        private void requireCacheRoom() {
            if (wrappers.size() >= com.openggf.io.ModInputLimits.DEFAULT_MAX_COLLECTION_ENTRIES)
                throw new IllegalArgumentException("Too many owned callback and character registry identities");
        }
    }

    private static boolean characterRegistryQuery(Method method, Object[] args) {
        return method.getReturnType() == com.openggf.game.PlayableCharacterRegistry.class
                || method.getName().equals("getGameService") && args != null && args.length == 1
                    && args[0] == com.openggf.game.PlayableCharacterRegistry.class;
    }
    private record CharacterMetadata(Map<com.openggf.game.CharacterKey,com.openggf.game.CharacterDefinition> source,
            Map<com.openggf.game.CharacterKey,com.openggf.game.CharacterDefinition> bound) { }

    private static Map<CharacterKey, CharacterDefinition> characterMetadata(
            String owner, Object value, ModFaultBoundary boundary,
            IdentityHashMap<Object,CharacterMetadata> cache) {
        int limit=com.openggf.io.ModInputLimits.DEFAULT_MAX_COLLECTION_ENTRIES;
        if (!(value instanceof Map<?,?> definitions) || definitions.size()>limit)
            throw new IllegalArgumentException("Provided character metadata requires a bounded map");
        var snapshot=new LinkedHashMap<com.openggf.game.CharacterKey,com.openggf.game.CharacterDefinition>();
        for (var entry:definitions.entrySet()) {
            if (snapshot.size()>=limit) throw new IllegalArgumentException("Too many provided character definitions");
            if (!(entry.getKey() instanceof com.openggf.game.CharacterKey key)
                    || !(entry.getValue() instanceof com.openggf.game.CharacterDefinition definition))
                throw new IllegalArgumentException("Invalid provided character metadata");
            snapshot.put(key,definition);
        }
        synchronized (cache) {
            CharacterMetadata earlier=cache.get(value);
            if (earlier!=null && earlier.source().equals(snapshot)) return earlier.bound();
            if (earlier==null && cache.size()>=limit) throw new IllegalArgumentException("Too many provided character metadata identities");
            var registry=com.openggf.game.PlayableCharacterRegistry.empty();
            for (var entry:snapshot.entrySet()) registry=registry.register(entry.getKey(),entry.getValue());
            var mapped=com.openggf.mods.code.OwnedCharacterRegistry.bind(owner,registry,null,boundary).definitions();
            cache.put(value,new CharacterMetadata(Collections.unmodifiableMap(snapshot),mapped));
            return mapped;
        }
    }
    private static Class<?> queryInterface(Method method, Object[] args) {
        if (method.getName().equals("getGameService") && args != null && args.length == 1 && args[0] instanceof Class<?> requested)
            return callbackInterface(requested) ? requested : null;
        Class<?> type = method.getReturnType();
        InterfaceKind kind = InterfaceKind.of(type);
        if (!kind.patchCallback()) return null;
        // Factory methods may create native state. Do not invoke the base factory a second time just to compare its output.
        if (method.getParameterCount() == 0 && !method.getName().startsWith("create")) return type;
        return kind == InterfaceKind.FUNCTION || OwnerBoundCallbacks.functionalInterface(type) ? type : null;
    }
    private static boolean callbackInterface(Class<?> type) {
        return InterfaceKind.of(type).patchCallback();
    }
    private static void collectInterfaces(Class<?> type, Set<Class<?>> interfaces) {
        if (type == null) return;
        for (Class<?> contract : type.getInterfaces()) {
            if (callbackInterface(contract)) interfaces.add(contract);
            collectInterfaces(contract, interfaces);
        }
        collectInterfaces(type.getSuperclass(), interfaces);
    }
    private static Object objectMethod(Object proxy, Method method, Object[] args, String owner) {
        return switch (method.getName()) {
            case "toString" -> "OwnerBoundGamePatch[" + owner + "]";
            case "hashCode" -> System.identityHashCode(proxy);
            case "equals" -> proxy == (args == null ? null : args[0]);
            default -> throw new UnsupportedOperationException(method.toString());
        };
    }
    @SuppressWarnings("unchecked")
    private static java.util.Map<String,Object> saveFields(Object value) {
        return (java.util.Map<String,Object>)value;
    }
    private static Object directInvoke(Object target, Method method, Object[] args) throws Throwable {
        try { return method.invoke(target, args); }
        catch (InvocationTargetException failure) { throw failure.getCause(); }
    }
    private static Object ownedInvoke(Object target, Method method, Object[] args) {
        try { return directInvoke(target, method, args); }
        catch (RuntimeException failure) { throw failure; }
        catch (Error failure) { throw failure; }
        catch (Throwable failure) { throw new CheckedCallbackFailure(failure); }
    }
    private static final class CheckedCallbackFailure extends RuntimeException {
        CheckedCallbackFailure(Throwable cause) { super(cause); }
    }
}
