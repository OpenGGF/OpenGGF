package com.openggf.level.objects;

import com.openggf.game.PlayableEntity;
import com.openggf.game.rewind.identity.ObjectRefId;
import com.openggf.game.rewind.snapshot.ObjectManagerSnapshot;
import com.openggf.sprites.playable.AbstractPlayableSprite;

import java.lang.reflect.Constructor;
import java.lang.reflect.Modifier;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.IntPredicate;
import java.util.function.IntUnaryOperator;
import java.util.function.Supplier;
import java.util.logging.Logger;

/**
 * Shared dynamic-object rewind recreate helpers. Game-specific registries compose
 * these helpers with their concrete object classes.
 *
 * <p>The static {@link #genericRecreate(ObjectManagerSnapshot.DynamicObjectEntry, DynamicObjectRecreateContext)}
 * method reconstructs one actor for {@link ObjectRewindLifecycle}. It supports
 * classes that either:
 * <ul>
 *   <li>Can be reconstructed from the captured {@link ObjectSpawn} via
 *       {@link ObjectRegistry#create(ObjectSpawn)} (registry path), or</li>
 *   <li>Implement {@link RewindRecreatable} and supply their own creation hook
 *       ({@link RewindRecreatable} path).</li>
 * </ul>
 * The lifecycle adopts matching construction children before using this fallback.
 * Captured fields and references are restored only after reconstruction publishes
 * all identities.
 */
public final class ObjectRewindDynamicCodecs {
    private static final Logger LOG = Logger.getLogger(ObjectRewindDynamicCodecs.class.getName());
    private static final ObjectSpawn EMPTY_PROBE_SPAWN = new ObjectSpawn(0, 0, 0, 0, 0, false, 0);

    private static final ClassValue<RecreatePlan> RECREATE_PLANS = new ClassValue<>() {
        @Override
        protected RecreatePlan computeValue(Class<?> type) {
            if (!AbstractObjectInstance.class.isAssignableFrom(type)
                    || !RewindRecreatable.class.isAssignableFrom(type)) {
                return RecreatePlan.NONE;
            }
            @SuppressWarnings("unchecked")
            Class<? extends AbstractObjectInstance> cls = (Class<? extends AbstractObjectInstance>) type;
            return RecreatePlan.forClass(cls);
        }
    };

    private ObjectRewindDynamicCodecs() {
    }

    /**
     * Restore-time adoption surface for event-owned objects whose captured
     * {@link ObjectRefId} and SST slot must be retained exactly. This lives with
     * the rewind recreate machinery rather than growing the ObjectManager facade.
     */
    public static final class ExactAdoptionSurface {
        private final ObjectServices services;
        private final ObjectSlotLayout slots;
        private final SlotAllocator allocator;
        private final Map<ObjectInstance, ObjectRefId> identities;
        private final List<ObjectInstance> dynamicObjects;
        private final Set<ObjectInstance> auxiliaryObjects;
        private final ObjectInstance[] execOrder;
        private final IntUnaryOperator execIndexForSlot;
        private final IntPredicate occupied;
        private final Runnable markDirty;

        ExactAdoptionSurface(ObjectServices services, ObjectSlotLayout slots, SlotAllocator allocator,
                             Map<ObjectInstance, ObjectRefId> identities, List<ObjectInstance> dynamicObjects,
                             Set<ObjectInstance> auxiliaryObjects, ObjectInstance[] execOrder,
                             IntUnaryOperator execIndexForSlot, IntPredicate occupied, Runnable markDirty) {
            this.services = services;
            this.slots = slots;
            this.allocator = allocator;
            this.identities = identities;
            this.dynamicObjects = dynamicObjects;
            this.auxiliaryObjects = auxiliaryObjects;
            this.execOrder = execOrder;
            this.execIndexForSlot = execIndexForSlot;
            this.occupied = occupied;
            this.markDirty = markDirty;
        }

        public <T extends AbstractObjectInstance> T adopt(ObjectRefId stableId, Supplier<T> factory) {
            Objects.requireNonNull(stableId, "stableId");
            Objects.requireNonNull(factory, "factory");
            int slot = stableId.slotIndex();
            if (!slots.isDynamicSlot(slot) || occupied.test(slot)) return null;
            T object = ObjectConstructionContext.construct(services, factory);
            if (object == null) return null;
            object.setServices(services);
            object.setSlotIndex(slot);
            allocator.reserveOrMarkUsed(slot);
            identities.put(object, stableId);
            dynamicObjects.add(object);
            int execIndex = execIndexForSlot.applyAsInt(slot);
            if (execIndex >= 0 && execIndex < execOrder.length) execOrder[execIndex] = object;
            markDirty.run();
            return object;
        }

        /** Removes a failed batch member without releasing its snapshot-owned reservation. */
        public void rollback(AbstractObjectInstance object) {
            if (object == null) return;
            dynamicObjects.remove(object);
            auxiliaryObjects.remove(object);
            identities.remove(object);
            int execIndex = execIndexForSlot.applyAsInt(object.getSlotIndex());
            if (execIndex >= 0 && execIndex < execOrder.length && execOrder[execIndex] == object) {
                execOrder[execIndex] = null;
            }
            ObjectLifetimeOps.clearPreviousManagerSlot(object);
            markDirty.run();
        }
    }

    /**
     * Reconstructs one dynamic actor after construction-child adoption has failed.
     *
     * <p>Decision tree:
     * <ol>
     *   <li>Load the captured class name.</li>
     *   <li>If the effective hook is the default {@link SpawnRewindRecreatable}
     *       recipe or its compatibility wrapper, and its exact constructor exists:
     *       construct directly from the captured
     *       spawn, without a discarded probe graph.</li>
     *   <li>For other {@link RewindRecreatable} hooks: construct a minimal probe
     *       instance via {@link ObjectConstructionContext} (trying known harmless
     *       constructor signatures) and delegate to
     *       {@link RewindRecreatable#recreateForRewind(RewindRecreateContext)}.</li>
     *   <li>Else: rebuild via {@link ObjectRegistry#create(ObjectSpawn)} using the registry
     *       in {@link DynamicObjectRecreateContext#objectRegistry()}.</li>
     * </ol>
     *
     * <p><strong>Adoption safety:</strong> this method is called only AFTER
     * {@code ObjectRewindLifecycle.adoptRewindReconstructionChild} returns {@code null}, so it will
     * never be invoked for an entry already handled by child adoption. No additional
     * deduplication is needed here.
     *
     * @param entry the captured dynamic-object entry from the snapshot
     * @param ctx   restore-time context with services and registry
     * @return the recreated instance, or {@code null} if recreation is not possible
     */
    public static ObjectInstance genericRecreate(
            ObjectManagerSnapshot.DynamicObjectEntry entry,
            DynamicObjectRecreateContext ctx) {
        String className = entry.className();
        if (className == null) {
            return null;
        }
        Class<?> rawClass;
        rawClass = ctx.classResolver().resolve(entry.ownerModId(), className).orElse(null);
        if (rawClass == null) {
            LOG.fine("genericRecreate: class not found: " + className);
            return null;
        }
        if (!AbstractObjectInstance.class.isAssignableFrom(rawClass)) {
            LOG.fine("genericRecreate: not an AbstractObjectInstance subclass: " + className);
            return null;
        }
        @SuppressWarnings("unchecked")
        Class<? extends AbstractObjectInstance> cls =
                (Class<? extends AbstractObjectInstance>) rawClass;

        // Path 1: RewindRecreatable — class provides its own creation hook.
        if (RewindRecreatable.class.isAssignableFrom(cls)) {
            return recreateRewindRecreatable(cls, entry, ctx);
        }

        // Path 2: Registry — rebuild from spawn via the game registry factory.
        ObjectRegistry registry = ctx.objectRegistry();
        if (registry == null || entry.spawn() == null) {
            return null;
        }
        try {
            return registry.create(entry.spawn());
        } catch (ObjectCallbackAbortException aborted) {
            throw aborted;
        } catch (Exception e) {
            LOG.fine("genericRecreate: registry.create threw for " + className + ": " + e);
            return null;
        }
    }

    static ObjectInstance recreateRewindRecreatable(
            Class<? extends AbstractObjectInstance> cls,
            ObjectManagerSnapshot.DynamicObjectEntry entry,
            DynamicObjectRecreateContext ctx) {
        RecreatePlan plan = RECREATE_PLANS.get(cls);
        if (plan.directKind != DirectKind.NONE) {
            ObjectInstance direct = plan.invokeDirect(cls, entry, ctx);
            if (direct != RecreatePlan.FALLBACK_TO_PROBE) {
                return direct;
            }
        }
        AbstractObjectInstance probe = plan.constructProbe(cls, entry, ctx);
        if (probe instanceof RewindRecreatable rr) {
            RewindRecreateContext rewindCtx = new RewindRecreateContext(
                    entry.spawn(), entry.state(), ctx.objectServices(), ctx.objectManager(), entry);
            return ObjectConstructionContext.construct(ctx.objectServices(), () -> rr.recreateForRewind(rewindCtx));
        }
        LOG.fine("genericRecreate: RewindRecreatable probe construction failed for " + cls.getName());
        return null;
    }

    private enum DirectKind {
        NONE,
        SPAWN,
        ZERO_ARG,
        ZERO_SCALAR_ARGS,
        SPAWN_DEFAULT_ARGS,
        SPAWN_COORDINATE,
        SPAWN_COORDINATE_ZERO_SCALAR_ARGS,
        SPAWN_COORDINATE_DEFAULT_ARGS,
        SPAWN_SERVICES,
        SPAWN_SERVICES_DEFAULT_ARGS,
        PLAYER_BOUND_SHIELD,
        PLAYER_BOUND_INVINCIBILITY_STARS
    }

    private enum StaticProbeKind {
        NONE,
        SPAWN,
        SPAWN_STRING,
        SPAWN_INT,
        SPAWN_INT_INT,
        SPAWN_BOOLEAN,
        SPAWN_SERVICES,
        SPAWN_SERVICES_INT,
        INT_INT,
        INT_INT_INT,
        INT_INT_INT_INT,
        INT_INT_INT_BOOLEAN,
        NO_ARG
    }

    private static final class RecreatePlan {
        static final RecreatePlan NONE = new RecreatePlan(
                DirectKind.NONE, null, null, false,
                null, null, false, false, StaticProbeKind.NONE, null);
        static final ObjectInstance FALLBACK_TO_PROBE = new ObjectInstance() {
            @Override public ObjectSpawn getSpawn() { return null; }
            @Override public String getName() { return "FALLBACK_TO_PROBE"; }
            @Override public boolean isDestroyed() { return true; }
            @Override public boolean isHighPriority() { return false; }
            @Override public void update(int frameCounter, PlayableEntity player) {}
            @Override public void appendRenderCommands(List<com.openggf.graphics.GLCommand> commands) {}
        };

        final DirectKind directKind;
        final Constructor<?> directCtor;
        final Object[] directTemplateArgs;
        final boolean isSpawnRewindRecreatable;
        final Constructor<? extends AbstractObjectInstance> abstractPlayableCtor;
        final Constructor<? extends AbstractObjectInstance> playableEntityCtor;
        final boolean hasNonStaticEnclosing;
        final boolean hasParentCtor;
        final StaticProbeKind staticProbeKind;
        final Constructor<? extends AbstractObjectInstance> staticProbeCtor;

        private RecreatePlan(
                DirectKind directKind,
                Constructor<?> directCtor,
                Object[] directTemplateArgs,
                boolean isSpawnRewindRecreatable,
                Constructor<? extends AbstractObjectInstance> abstractPlayableCtor,
                Constructor<? extends AbstractObjectInstance> playableEntityCtor,
                boolean hasNonStaticEnclosing,
                boolean hasParentCtor,
                StaticProbeKind staticProbeKind,
                Constructor<? extends AbstractObjectInstance> staticProbeCtor) {
            this.directKind = directKind;
            this.directCtor = directCtor;
            this.directTemplateArgs = directTemplateArgs;
            this.isSpawnRewindRecreatable = isSpawnRewindRecreatable;
            this.abstractPlayableCtor = abstractPlayableCtor;
            this.playableEntityCtor = playableEntityCtor;
            this.hasNonStaticEnclosing = hasNonStaticEnclosing;
            this.hasParentCtor = hasParentCtor;
            this.staticProbeKind = staticProbeKind;
            this.staticProbeCtor = staticProbeCtor;
        }

        static RecreatePlan forClass(Class<? extends AbstractObjectInstance> cls) {
            Class<?> recipeOwner;
            try {
                recipeOwner = cls.getMethod("recreateForRewind", RewindRecreateContext.class)
                        .getDeclaringClass();
            } catch (NoSuchMethodException e) {
                throw new IllegalStateException(cls.getName() + " is missing its rewind recreation hook", e);
            }

            DirectKind directKind = DirectKind.NONE;
            Constructor<?> directCtor = null;
            Object[] directTemplateArgs = null;

            if (recipeOwner == SpawnRewindRecreatable.class
                    || recipeOwner == SpawnConstructionContextRewindRecreatable.class) {
                directCtor = findCtor(cls, ObjectSpawn.class);
                if (directCtor != null) {
                    directKind = DirectKind.SPAWN;
                }
            } else if (recipeOwner == ZeroArgRewindRecreatable.class) {
                directCtor = findCtor(cls);
                if (directCtor != null) {
                    directKind = DirectKind.ZERO_ARG;
                    directTemplateArgs = new Object[0];
                }
            } else if (recipeOwner == ZeroScalarArgsRewindRecreatable.class) {
                directCtor = findLongestOrNull(cls,
                        c -> c.getParameterCount() > 0
                                && RewindRecreateConstructors.allZeroScalars(c.getParameterTypes(), 0));
                if (directCtor != null) {
                    directKind = DirectKind.ZERO_SCALAR_ARGS;
                    directTemplateArgs = RewindRecreateConstructors.zeroScalarArgs(directCtor);
                }
            } else if (recipeOwner == SpawnDefaultArgsRewindRecreatable.class) {
                directCtor = findLongestOrNull(cls, c -> {
                    Class<?>[] params = c.getParameterTypes();
                    return params.length >= 2
                            && params[0] == ObjectSpawn.class
                            && RewindRecreateConstructors.allDefaultable(params, 1);
                });
                if (directCtor != null) {
                    directKind = DirectKind.SPAWN_DEFAULT_ARGS;
                    directTemplateArgs = RewindRecreateConstructors.defaultArgs(directCtor);
                }
            } else if (recipeOwner == SpawnCoordinateRewindRecreatable.class) {
                directCtor = findCtor(cls, int.class, int.class);
                if (directCtor != null) {
                    directKind = DirectKind.SPAWN_COORDINATE;
                }
            } else if (recipeOwner == SpawnCoordinateZeroScalarArgsRewindRecreatable.class) {
                directCtor = findLongestOrNull(cls, c -> {
                    Class<?>[] params = c.getParameterTypes();
                    return params.length >= 3
                            && params[0] == int.class
                            && params[1] == int.class
                            && RewindRecreateConstructors.allZeroScalars(params, 2);
                });
                if (directCtor != null) {
                    directKind = DirectKind.SPAWN_COORDINATE_ZERO_SCALAR_ARGS;
                    directTemplateArgs = RewindRecreateConstructors.zeroScalarArgs(directCtor);
                }
            } else if (recipeOwner == SpawnCoordinateDefaultArgsRewindRecreatable.class) {
                directCtor = findLongestOrNull(cls, c -> {
                    Class<?>[] params = c.getParameterTypes();
                    return params.length >= 3
                            && params[0] == int.class
                            && params[1] == int.class
                            && RewindRecreateConstructors.allDefaultable(params, 2);
                });
                if (directCtor != null) {
                    directKind = DirectKind.SPAWN_COORDINATE_DEFAULT_ARGS;
                    directTemplateArgs = RewindRecreateConstructors.defaultArgs(directCtor);
                }
            } else if (recipeOwner == SpawnServicesRewindRecreatable.class) {
                directCtor = findCtor(cls, ObjectSpawn.class, ObjectServices.class);
                if (directCtor != null) {
                    directKind = DirectKind.SPAWN_SERVICES;
                }
            } else if (recipeOwner == SpawnServicesDefaultArgsRewindRecreatable.class) {
                directCtor = findLongestOrNull(cls, c -> {
                    Class<?>[] params = c.getParameterTypes();
                    return params.length >= 3
                            && params[0] == ObjectSpawn.class
                            && params[1] == ObjectServices.class
                            && RewindRecreateConstructors.allDefaultable(params, 2);
                });
                if (directCtor != null) {
                    directKind = DirectKind.SPAWN_SERVICES_DEFAULT_ARGS;
                    directTemplateArgs = RewindRecreateConstructors.defaultArgs(directCtor);
                }
            } else if (recipeOwner == PlayerBoundShieldRewindRecreatable.class) {
                directKind = DirectKind.PLAYER_BOUND_SHIELD;
            } else if (recipeOwner == PlayerBoundInvincibilityStarsRewindRecreatable.class) {
                directKind = DirectKind.PLAYER_BOUND_INVINCIBILITY_STARS;
            }

            if (directCtor != null) {
                directCtor.setAccessible(true);
            }

            // Pre-resolve probe constructor metadata once per class for custom hooks
            // (or fallback cases such as null playerOwner on player-bound markers).
            Constructor<? extends AbstractObjectInstance> abstractPlayableCtor =
                    findCtor(cls, AbstractPlayableSprite.class);
            Constructor<? extends AbstractObjectInstance> playableEntityCtor =
                    findCtor(cls, PlayableEntity.class);
            boolean hasNonStaticEnclosing = cls.isMemberClass()
                    && !Modifier.isStatic(cls.getModifiers())
                    && cls.getEnclosingClass() != null
                    && AbstractObjectInstance.class.isAssignableFrom(cls.getEnclosingClass());

            StaticProbeKind staticProbeKind = StaticProbeKind.NONE;
            Constructor<? extends AbstractObjectInstance> staticProbeCtor = null;
            boolean hasParentCtor = false;

            if ((staticProbeCtor = findCtor(cls, ObjectSpawn.class)) != null) {
                staticProbeKind = StaticProbeKind.SPAWN;
            } else if ((staticProbeCtor = findCtor(cls, ObjectSpawn.class, String.class)) != null) {
                staticProbeKind = StaticProbeKind.SPAWN_STRING;
            } else if ((staticProbeCtor = findCtor(cls, ObjectSpawn.class, int.class)) != null) {
                staticProbeKind = StaticProbeKind.SPAWN_INT;
            } else if ((staticProbeCtor = findCtor(cls, ObjectSpawn.class, int.class, int.class)) != null) {
                staticProbeKind = StaticProbeKind.SPAWN_INT_INT;
            } else if ((staticProbeCtor = findCtor(cls, ObjectSpawn.class, boolean.class)) != null) {
                staticProbeKind = StaticProbeKind.SPAWN_BOOLEAN;
            } else if ((staticProbeCtor = findCtor(cls, ObjectSpawn.class, ObjectServices.class)) != null) {
                staticProbeKind = StaticProbeKind.SPAWN_SERVICES;
            } else if ((staticProbeCtor = findCtor(cls, ObjectSpawn.class, ObjectServices.class, int.class)) != null) {
                staticProbeKind = StaticProbeKind.SPAWN_SERVICES_INT;
            } else {
                hasParentCtor = hasAnyParentProbeConstructor(cls);
                if ((staticProbeCtor = findCtor(cls, int.class, int.class)) != null) {
                    staticProbeKind = StaticProbeKind.INT_INT;
                } else if ((staticProbeCtor = findCtor(cls, int.class, int.class, int.class)) != null) {
                    staticProbeKind = StaticProbeKind.INT_INT_INT;
                } else if ((staticProbeCtor = findCtor(cls, int.class, int.class, int.class, int.class)) != null) {
                    staticProbeKind = StaticProbeKind.INT_INT_INT_INT;
                } else if ((staticProbeCtor = findCtor(cls, int.class, int.class, int.class, boolean.class)) != null) {
                    staticProbeKind = StaticProbeKind.INT_INT_INT_BOOLEAN;
                } else if ((staticProbeCtor = findCtor(cls)) != null) {
                    staticProbeKind = StaticProbeKind.NO_ARG;
                }
            }

            return new RecreatePlan(
                    directKind,
                    directCtor,
                    directTemplateArgs,
                    SpawnRewindRecreatable.class.isAssignableFrom(cls),
                    abstractPlayableCtor,
                    playableEntityCtor,
                    hasNonStaticEnclosing,
                    hasParentCtor,
                    staticProbeKind,
                    staticProbeCtor);
        }

        private static Constructor<?> findLongestOrNull(
                Class<? extends AbstractObjectInstance> cls,
                java.util.function.Predicate<Constructor<?>> matcher) {
            try {
                return RewindRecreateConstructors.findLongest(cls, "", matcher, true);
            } catch (NoSuchMethodException unavailable) {
                return null;
            }
        }

        private static boolean hasAnyParentProbeConstructor(Class<? extends AbstractObjectInstance> cls) {
            for (Constructor<?> rawCtor : cls.getDeclaredConstructors()) {
                for (Class<?> param : rawCtor.getParameterTypes()) {
                    if (ObjectInstance.class.isAssignableFrom(param)) {
                        return true;
                    }
                }
            }
            return false;
        }

        ObjectInstance invokeDirect(
                Class<? extends AbstractObjectInstance> cls,
                ObjectManagerSnapshot.DynamicObjectEntry entry,
                DynamicObjectRecreateContext ctx) {
            switch (directKind) {
                case SPAWN -> {
                    return ObjectConstructionContext.construct(ctx.objectServices(),
                            () -> instantiateDirect(cls, directCtor, "spawn-based rewind recreate",
                                    new Object[] {entry.spawn()}));
                }
                case ZERO_ARG -> {
                    return ObjectConstructionContext.construct(ctx.objectServices(),
                            () -> instantiateDirect(cls, directCtor, "zero-arg rewind recreate", directTemplateArgs));
                }
                case ZERO_SCALAR_ARGS -> {
                    return ObjectConstructionContext.construct(ctx.objectServices(),
                            () -> instantiateDirect(cls, directCtor, "zero-scalar rewind recreate", directTemplateArgs));
                }
                case SPAWN_DEFAULT_ARGS -> {
                    Object[] args = directTemplateArgs.clone();
                    args[0] = entry.spawn();
                    return ObjectConstructionContext.construct(ctx.objectServices(),
                            () -> instantiateDirect(cls, directCtor, "spawn default-args rewind recreate", args));
                }
                case SPAWN_COORDINATE -> {
                    if (entry.spawn() == null) return FALLBACK_TO_PROBE;
                    return ObjectConstructionContext.construct(ctx.objectServices(),
                            () -> instantiateDirect(cls, directCtor, "spawn-coordinate rewind recreate",
                                    new Object[] {entry.spawn().x(), entry.spawn().y()}));
                }
                case SPAWN_COORDINATE_ZERO_SCALAR_ARGS -> {
                    if (entry.spawn() == null) return FALLBACK_TO_PROBE;
                    Object[] args = directTemplateArgs.clone();
                    args[0] = entry.spawn().x();
                    args[1] = entry.spawn().y();
                    return ObjectConstructionContext.construct(ctx.objectServices(),
                            () -> instantiateDirect(cls, directCtor, "spawn-coordinate zero-scalar rewind recreate", args));
                }
                case SPAWN_COORDINATE_DEFAULT_ARGS -> {
                    if (entry.spawn() == null) return FALLBACK_TO_PROBE;
                    Object[] args = directTemplateArgs.clone();
                    args[0] = entry.spawn().x();
                    args[1] = entry.spawn().y();
                    return ObjectConstructionContext.construct(ctx.objectServices(),
                            () -> instantiateDirect(cls, directCtor, "spawn-coordinate default-args rewind recreate", args));
                }
                case SPAWN_SERVICES -> {
                    return ObjectConstructionContext.construct(ctx.objectServices(),
                            () -> instantiateDirect(cls, directCtor, "spawn-services rewind recreate",
                                    new Object[] {entry.spawn(), ctx.objectServices()}));
                }
                case SPAWN_SERVICES_DEFAULT_ARGS -> {
                    Object[] args = directTemplateArgs.clone();
                    args[0] = entry.spawn();
                    args[1] = ctx.objectServices();
                    return ObjectConstructionContext.construct(ctx.objectServices(),
                            () -> instantiateDirect(cls, directCtor, "spawn-services default-args rewind recreate", args));
                }
                case PLAYER_BOUND_SHIELD -> {
                    if (entry.playerOwner() != null && ctx.objectManager() != null) {
                        ctx.objectManager().enqueuePendingPlayerBoundEntry(ShieldObjectInstance.class, entry);
                        return null;
                    }
                    return FALLBACK_TO_PROBE;
                }
                case PLAYER_BOUND_INVINCIBILITY_STARS -> {
                    if (entry.playerOwner() != null && ctx.objectManager() != null) {
                        ctx.objectManager().enqueuePendingPlayerBoundEntry(InvincibilityStarsObjectInstance.class, entry);
                        return null;
                    }
                    return FALLBACK_TO_PROBE;
                }
                default -> {
                    return FALLBACK_TO_PROBE;
                }
            }
        }

        private static AbstractObjectInstance instantiateDirect(
                Class<? extends AbstractObjectInstance> cls,
                Constructor<?> ctor,
                String failureDescription,
                Object[] args) {
            try {
                return cls.cast(ctor.newInstance(args));
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException(cls.getName() + " failed " + failureDescription, e);
            }
        }

        AbstractObjectInstance constructProbe(
                Class<? extends AbstractObjectInstance> cls,
                ObjectManagerSnapshot.DynamicObjectEntry entry,
                DynamicObjectRecreateContext ctx) {
            if (abstractPlayableCtor != null && entry.playerOwner() instanceof AbstractPlayableSprite player) {
                return invokeProbeCtor(cls, abstractPlayableCtor, ctx, player);
            }
            if (playableEntityCtor != null && entry.playerOwner() instanceof PlayableEntity player) {
                return invokeProbeCtor(cls, playableEntityCtor, ctx, player);
            }
            ObjectSpawn spawn = isSpawnRewindRecreatable && entry.spawn() != null
                    ? entry.spawn()
                    : EMPTY_PROBE_SPAWN;
            if (hasNonStaticEnclosing) {
                AbstractObjectInstance enclosingProbe = constructEnclosingProbe(cls, spawn, ctx);
                if (enclosingProbe != null) {
                    return enclosingProbe;
                }
            }
            if (!hasParentCtor) {
                return invokeStaticProbe(cls, spawn, ctx);
            }
            // Spawn-bearing static probes take precedence over parent probes.
            if (staticProbeKind != StaticProbeKind.NONE
                    && staticProbeKind.ordinal() <= StaticProbeKind.SPAWN_SERVICES_INT.ordinal()) {
                return invokeStaticProbe(cls, spawn, ctx);
            }
            AbstractObjectInstance parentProbe = constructParentProbes(cls, spawn, ctx);
            if (parentProbe != null) {
                return parentProbe;
            }
            return invokeStaticProbe(cls, spawn, ctx);
        }

        private AbstractObjectInstance invokeStaticProbe(
                Class<? extends AbstractObjectInstance> cls,
                ObjectSpawn spawn,
                DynamicObjectRecreateContext ctx) {
            return switch (staticProbeKind) {
                case NONE -> null;
                case SPAWN -> invokeProbeCtor(cls, staticProbeCtor, ctx, spawn);
                case SPAWN_STRING -> invokeProbeCtor(cls, staticProbeCtor, ctx, spawn, "RewindProbe");
                case SPAWN_INT -> invokeProbeCtor(cls, staticProbeCtor, ctx, spawn, 0);
                case SPAWN_INT_INT -> invokeProbeCtor(cls, staticProbeCtor, ctx, spawn, 0, 0);
                case SPAWN_BOOLEAN -> invokeProbeCtor(cls, staticProbeCtor, ctx, spawn, false);
                case SPAWN_SERVICES -> invokeProbeCtor(cls, staticProbeCtor, ctx, spawn, ctx.objectServices());
                case SPAWN_SERVICES_INT -> invokeProbeCtor(cls, staticProbeCtor, ctx, spawn, ctx.objectServices(), 0);
                case INT_INT -> invokeProbeCtor(cls, staticProbeCtor, ctx, 0, 0);
                case INT_INT_INT -> invokeProbeCtor(cls, staticProbeCtor, ctx, 0, 0, 0);
                case INT_INT_INT_INT -> invokeProbeCtor(cls, staticProbeCtor, ctx, 0, 0, 0, 0);
                case INT_INT_INT_BOOLEAN -> invokeProbeCtor(cls, staticProbeCtor, ctx, 0, 0, 0, false);
                case NO_ARG -> invokeProbeCtor(cls, staticProbeCtor, ctx);
            };
        }
    }

    private static AbstractObjectInstance constructEnclosingProbe(
            Class<? extends AbstractObjectInstance> cls,
            ObjectSpawn spawn,
            DynamicObjectRecreateContext ctx) {
        AbstractObjectInstance enclosingInstance = findLiveEnclosingInstanceForProbe(cls, ctx);
        if (enclosingInstance == null) {
            return null;
        }
        Class<?> enclosingType = cls.getEnclosingClass();
        Constructor<? extends AbstractObjectInstance> enclosingCtor = findCtor(cls, enclosingType);
        if (enclosingCtor != null) {
            return invokeProbeCtor(cls, enclosingCtor, ctx, enclosingInstance);
        }
        Constructor<? extends AbstractObjectInstance> enclosingSpawnCtor =
                findCtor(cls, enclosingType, ObjectSpawn.class);
        if (enclosingSpawnCtor != null) {
            return invokeProbeCtor(cls, enclosingSpawnCtor, ctx, enclosingInstance, spawn);
        }
        Constructor<? extends AbstractObjectInstance> enclosingIntIntIntCtor =
                findCtor(cls, enclosingType, int.class, int.class, int.class);
        if (enclosingIntIntIntCtor != null) {
            return invokeProbeCtor(cls, enclosingIntIntIntCtor, ctx, enclosingInstance, 0, 0, 0);
        }
        Constructor<? extends AbstractObjectInstance> enclosingIntIntIntIntCtor =
                findCtor(cls, enclosingType, int.class, int.class, int.class, int.class);
        if (enclosingIntIntIntIntCtor != null) {
            return invokeProbeCtor(cls, enclosingIntIntIntIntCtor, ctx, enclosingInstance, 0, 0, 0, 0);
        }
        Constructor<? extends AbstractObjectInstance> enclosingIntIntIntBooleanCtor =
                findCtor(cls, enclosingType, int.class, int.class, int.class, boolean.class);
        if (enclosingIntIntIntBooleanCtor != null) {
            return invokeProbeCtor(
                    cls, enclosingIntIntIntBooleanCtor, ctx, enclosingInstance, 0, 0, 0, false);
        }
        return null;
    }

    private static AbstractObjectInstance constructParentProbes(
            Class<? extends AbstractObjectInstance> cls,
            ObjectSpawn spawn,
            DynamicObjectRecreateContext ctx) {
        AbstractObjectInstance probe;
        if ((probe = constructSpawnParentProbe(cls, spawn, ctx)) != null) return probe;
        if ((probe = constructSpawnParentIntProbe(cls, spawn, ctx)) != null) return probe;
        if ((probe = constructSpawnParentIntIntProbe(cls, spawn, ctx)) != null) return probe;
        if ((probe = constructSpawnParentIntIntBooleanProbe(cls, spawn, ctx)) != null) return probe;
        if ((probe = constructSpawnParentIntIntIntProbe(cls, spawn, ctx)) != null) return probe;
        if ((probe = constructSpawnIntIntParentProbe(cls, spawn, ctx)) != null) return probe;
        if ((probe = constructIntIntParentProbe(cls, ctx)) != null) return probe;
        if ((probe = constructParentProbe(cls, ctx)) != null) return probe;
        if ((probe = constructParentIntIntProbe(cls, ctx)) != null) return probe;
        if ((probe = constructParentIntIntIntProbe(cls, ctx)) != null) return probe;
        if ((probe = constructParentIntIntIntIntProbe(cls, ctx)) != null) return probe;
        if ((probe = constructParentIntIntBooleanProbe(cls, ctx)) != null) return probe;
        return constructParentSiblingIntProbe(cls, ctx);
    }

    @SuppressWarnings("unchecked")
    private static AbstractObjectInstance constructSpawnParentProbe(
            Class<? extends AbstractObjectInstance> cls,
            ObjectSpawn spawn,
            DynamicObjectRecreateContext ctx) {
        for (Constructor<?> rawCtor : cls.getDeclaredConstructors()) {
            Class<?>[] params = rawCtor.getParameterTypes();
            if (params.length != 2
                    || params[0] != ObjectSpawn.class
                    || !ObjectInstance.class.isAssignableFrom(params[1])) {
                continue;
            }
            ObjectInstance parent = findLiveAssignableParentForProbe(params[1], ctx);
            if (parent == null) {
                return null;
            }
            Constructor<? extends AbstractObjectInstance> ctor =
                    (Constructor<? extends AbstractObjectInstance>) rawCtor;
            ctor.setAccessible(true);
            return invokeProbeCtor(cls, ctor, ctx, spawn, parent);
        }
        return null;
    }

    @SuppressWarnings("unchecked")
    private static AbstractObjectInstance constructSpawnParentIntProbe(
            Class<? extends AbstractObjectInstance> cls,
            ObjectSpawn spawn,
            DynamicObjectRecreateContext ctx) {
        for (Constructor<?> rawCtor : cls.getDeclaredConstructors()) {
            Class<?>[] params = rawCtor.getParameterTypes();
            if (params.length != 3
                    || params[0] != ObjectSpawn.class
                    || !ObjectInstance.class.isAssignableFrom(params[1])
                    || params[2] != int.class) {
                continue;
            }
            ObjectInstance parent = findLiveAssignableParentForProbe(params[1], ctx);
            if (parent == null) {
                return null;
            }
            Constructor<? extends AbstractObjectInstance> ctor =
                    (Constructor<? extends AbstractObjectInstance>) rawCtor;
            ctor.setAccessible(true);
            return invokeProbeCtor(cls, ctor, ctx, spawn, parent, 0);
        }
        return null;
    }

    @SuppressWarnings("unchecked")
    private static AbstractObjectInstance constructSpawnParentIntIntProbe(
            Class<? extends AbstractObjectInstance> cls,
            ObjectSpawn spawn,
            DynamicObjectRecreateContext ctx) {
        for (Constructor<?> rawCtor : cls.getDeclaredConstructors()) {
            Class<?>[] params = rawCtor.getParameterTypes();
            if (params.length != 4
                    || params[0] != ObjectSpawn.class
                    || !ObjectInstance.class.isAssignableFrom(params[1])
                    || params[2] != int.class
                    || params[3] != int.class) {
                continue;
            }
            ObjectInstance parent = findLiveAssignableParentForProbe(params[1], ctx);
            if (parent == null) {
                return null;
            }
            Constructor<? extends AbstractObjectInstance> ctor =
                    (Constructor<? extends AbstractObjectInstance>) rawCtor;
            ctor.setAccessible(true);
            return invokeProbeCtor(cls, ctor, ctx, spawn, parent, 0, 0);
        }
        return null;
    }

    @SuppressWarnings("unchecked")
    private static AbstractObjectInstance constructSpawnParentIntIntBooleanProbe(
            Class<? extends AbstractObjectInstance> cls,
            ObjectSpawn spawn,
            DynamicObjectRecreateContext ctx) {
        for (Constructor<?> rawCtor : cls.getDeclaredConstructors()) {
            Class<?>[] params = rawCtor.getParameterTypes();
            if (params.length != 5
                    || params[0] != ObjectSpawn.class
                    || !ObjectInstance.class.isAssignableFrom(params[1])
                    || params[2] != int.class
                    || params[3] != int.class
                    || params[4] != boolean.class) {
                continue;
            }
            ObjectInstance parent = findLiveAssignableParentForProbe(params[1], ctx);
            if (parent == null) {
                return null;
            }
            Constructor<? extends AbstractObjectInstance> ctor =
                    (Constructor<? extends AbstractObjectInstance>) rawCtor;
            ctor.setAccessible(true);
            return invokeProbeCtor(cls, ctor, ctx, spawn, parent, 0, 0, false);
        }
        return null;
    }

    @SuppressWarnings("unchecked")
    private static AbstractObjectInstance constructSpawnParentIntIntIntProbe(
            Class<? extends AbstractObjectInstance> cls,
            ObjectSpawn spawn,
            DynamicObjectRecreateContext ctx) {
        for (Constructor<?> rawCtor : cls.getDeclaredConstructors()) {
            Class<?>[] params = rawCtor.getParameterTypes();
            if (params.length != 5
                    || params[0] != ObjectSpawn.class
                    || !ObjectInstance.class.isAssignableFrom(params[1])
                    || params[2] != int.class
                    || params[3] != int.class
                    || params[4] != int.class) {
                continue;
            }
            ObjectInstance parent = findLiveAssignableParentForProbe(params[1], ctx);
            if (parent == null) {
                return null;
            }
            Constructor<? extends AbstractObjectInstance> ctor =
                    (Constructor<? extends AbstractObjectInstance>) rawCtor;
            ctor.setAccessible(true);
            return invokeProbeCtor(cls, ctor, ctx, spawn, parent, 0, 0, 0);
        }
        return null;
    }

    @SuppressWarnings("unchecked")
    private static AbstractObjectInstance constructSpawnIntIntParentProbe(
            Class<? extends AbstractObjectInstance> cls,
            ObjectSpawn spawn,
            DynamicObjectRecreateContext ctx) {
        for (Constructor<?> rawCtor : cls.getDeclaredConstructors()) {
            Class<?>[] params = rawCtor.getParameterTypes();
            if (params.length != 4
                    || params[0] != ObjectSpawn.class
                    || params[1] != int.class
                    || params[2] != int.class
                    || !AbstractObjectInstance.class.isAssignableFrom(params[3])) {
                continue;
            }
            Constructor<? extends AbstractObjectInstance> ctor =
                    (Constructor<? extends AbstractObjectInstance>) rawCtor;
            ctor.setAccessible(true);
            ObjectInstance parent = findLiveAssignableParentForProbe(params[3], ctx);
            if (parent == null) {
                return null;
            }
            return invokeProbeCtor(
                    cls, ctor, ctx, spawn, 0, 0, parent);
        }
        return null;
    }

    @SuppressWarnings("unchecked")
    private static AbstractObjectInstance constructIntIntParentProbe(
            Class<? extends AbstractObjectInstance> cls,
            DynamicObjectRecreateContext ctx) {
        for (Constructor<?> rawCtor : cls.getDeclaredConstructors()) {
            Class<?>[] params = rawCtor.getParameterTypes();
            if (params.length != 3
                    || params[0] != int.class
                    || params[1] != int.class
                    || !ObjectInstance.class.isAssignableFrom(params[2])) {
                continue;
            }
            ObjectInstance parent = findLiveAssignableParentForProbe(params[2], ctx);
            if (parent == null) {
                return null;
            }
            Constructor<? extends AbstractObjectInstance> ctor =
                    (Constructor<? extends AbstractObjectInstance>) rawCtor;
            ctor.setAccessible(true);
            return invokeProbeCtor(cls, ctor, ctx, 0, 0, parent);
        }
        return null;
    }

    private static ObjectInstance findLiveAssignableParentForProbe(
            Class<?> parentType,
            DynamicObjectRecreateContext ctx) {
        if (ctx == null || ctx.objectManager() == null) {
            return null;
        }
        for (ObjectInstance instance : ctx.objectManager().getActiveObjects()) {
            if (parentType.isInstance(instance) && !instance.isDestroyed()) {
                return instance;
            }
        }
        return null;
    }

    @SuppressWarnings("unchecked")
    private static AbstractObjectInstance constructParentProbe(
            Class<? extends AbstractObjectInstance> cls,
            DynamicObjectRecreateContext ctx) {
        for (Constructor<?> rawCtor : cls.getDeclaredConstructors()) {
            Class<?>[] params = rawCtor.getParameterTypes();
            if (params.length != 1
                    || !ObjectInstance.class.isAssignableFrom(params[0])) {
                continue;
            }
            ObjectInstance parent = findLiveAssignableParentForProbe(params[0], ctx);
            if (parent == null) {
                return null;
            }
            Constructor<? extends AbstractObjectInstance> ctor =
                    (Constructor<? extends AbstractObjectInstance>) rawCtor;
            ctor.setAccessible(true);
            return invokeProbeCtor(cls, ctor, ctx, parent);
        }
        return null;
    }

    @SuppressWarnings("unchecked")
    private static AbstractObjectInstance constructParentIntIntProbe(
            Class<? extends AbstractObjectInstance> cls,
            DynamicObjectRecreateContext ctx) {
        for (Constructor<?> rawCtor : cls.getDeclaredConstructors()) {
            Class<?>[] params = rawCtor.getParameterTypes();
            if (params.length != 3
                    || !ObjectInstance.class.isAssignableFrom(params[0])
                    || params[1] != int.class
                    || params[2] != int.class) {
                continue;
            }
            ObjectInstance parent = findLiveAssignableParentForProbe(params[0], ctx);
            if (parent == null) {
                return null;
            }
            Constructor<? extends AbstractObjectInstance> ctor =
                    (Constructor<? extends AbstractObjectInstance>) rawCtor;
            ctor.setAccessible(true);
            return invokeProbeCtor(cls, ctor, ctx, parent, 0, 0);
        }
        return null;
    }

    private static AbstractObjectInstance constructParentIntIntIntProbe(
            Class<? extends AbstractObjectInstance> cls,
            DynamicObjectRecreateContext ctx) {
        for (Constructor<?> rawCtor : cls.getDeclaredConstructors()) {
            Class<?>[] params = rawCtor.getParameterTypes();
            if (params.length != 4
                    || !ObjectInstance.class.isAssignableFrom(params[0])
                    || params[1] != int.class
                    || params[2] != int.class
                    || params[3] != int.class) {
                continue;
            }
            ObjectInstance parent = findLiveAssignableParentForProbe(params[0], ctx);
            if (parent == null) {
                return null;
            }
            Constructor<? extends AbstractObjectInstance> ctor =
                    (Constructor<? extends AbstractObjectInstance>) rawCtor;
            ctor.setAccessible(true);
            return invokeProbeCtor(cls, ctor, ctx, parent, 0, 0, 0);
        }
        return null;
    }

    @SuppressWarnings("unchecked")
    private static AbstractObjectInstance constructParentIntIntIntIntProbe(
            Class<? extends AbstractObjectInstance> cls,
            DynamicObjectRecreateContext ctx) {
        for (Constructor<?> rawCtor : cls.getDeclaredConstructors()) {
            Class<?>[] params = rawCtor.getParameterTypes();
            if (params.length != 5
                    || !ObjectInstance.class.isAssignableFrom(params[0])
                    || params[1] != int.class
                    || params[2] != int.class
                    || params[3] != int.class
                    || params[4] != int.class) {
                continue;
            }
            ObjectInstance parent = findLiveAssignableParentForProbe(params[0], ctx);
            if (parent == null) {
                return null;
            }
            Constructor<? extends AbstractObjectInstance> ctor =
                    (Constructor<? extends AbstractObjectInstance>) rawCtor;
            ctor.setAccessible(true);
            return invokeProbeCtor(cls, ctor, ctx, parent, 0, 0, 0, 0);
        }
        return null;
    }

    @SuppressWarnings("unchecked")
    private static AbstractObjectInstance constructParentIntIntBooleanProbe(
            Class<? extends AbstractObjectInstance> cls,
            DynamicObjectRecreateContext ctx) {
        for (Constructor<?> rawCtor : cls.getDeclaredConstructors()) {
            Class<?>[] params = rawCtor.getParameterTypes();
            if (params.length != 4
                    || !ObjectInstance.class.isAssignableFrom(params[0])
                    || params[1] != int.class
                    || params[2] != int.class
                    || params[3] != boolean.class) {
                continue;
            }
            ObjectInstance parent = findLiveAssignableParentForProbe(params[0], ctx);
            if (parent == null) {
                return null;
            }
            Constructor<? extends AbstractObjectInstance> ctor =
                    (Constructor<? extends AbstractObjectInstance>) rawCtor;
            ctor.setAccessible(true);
            return invokeProbeCtor(cls, ctor, ctx, parent, 0, 0, false);
        }
        return null;
    }

    private static AbstractObjectInstance constructParentSiblingIntProbe(
            Class<? extends AbstractObjectInstance> cls,
            DynamicObjectRecreateContext ctx) {
        for (Constructor<?> rawCtor : cls.getDeclaredConstructors()) {
            Class<?>[] params = rawCtor.getParameterTypes();
            if (params.length != 3
                    || !ObjectInstance.class.isAssignableFrom(params[0])
                    || !ObjectInstance.class.isAssignableFrom(params[1])
                    || params[2] != int.class) {
                continue;
            }
            ObjectInstance parent = findLiveAssignableParentForProbe(params[0], ctx);
            ObjectInstance sibling = findLiveAssignableParentForProbe(params[1], ctx);
            if (parent == null || sibling == null) {
                return null;
            }
            Constructor<? extends AbstractObjectInstance> ctor =
                    (Constructor<? extends AbstractObjectInstance>) rawCtor;
            ctor.setAccessible(true);
            return invokeProbeCtor(cls, ctor, ctx, parent, sibling, 0);
        }
        return null;
    }

    private static AbstractObjectInstance findLiveEnclosingInstanceForProbe(
            Class<? extends AbstractObjectInstance> cls,
            DynamicObjectRecreateContext ctx) {
        if (!cls.isMemberClass() || Modifier.isStatic(cls.getModifiers())) {
            return null;
        }
        Class<?> enclosingType = cls.getEnclosingClass();
        if (enclosingType == null || !AbstractObjectInstance.class.isAssignableFrom(enclosingType)
                || ctx == null || ctx.objectManager() == null) {
            return null;
        }
        for (ObjectInstance instance : ctx.objectManager().getActiveObjects()) {
            if (enclosingType.isInstance(instance) && instance instanceof AbstractObjectInstance aoi) {
                return aoi;
            }
        }
        return null;
    }

    /**
     * Looks up a declared constructor with the given parameter types, returning {@code null}
     * when no such signature exists (a benign "try the next strategy" condition).
     */
    private static Constructor<? extends AbstractObjectInstance> findCtor(
            Class<? extends AbstractObjectInstance> cls, Class<?>... paramTypes) {
        try {
            Constructor<? extends AbstractObjectInstance> ctor =
                    cls.getDeclaredConstructor(paramTypes);
            ctor.setAccessible(true);
            return ctor;
        } catch (NoSuchMethodException e) {
            return null;
        }
    }

    /**
     * Invokes a probe constructor that is known to exist. Any exception thrown while
     * constructing (the constructor body failing) is logged at {@code WARNING} and
     * re-thrown — it is never swallowed into a {@code null} recreate.
     */
    private static AbstractObjectInstance invokeProbeCtor(
            Class<? extends AbstractObjectInstance> cls,
            Constructor<? extends AbstractObjectInstance> ctor,
            DynamicObjectRecreateContext ctx,
            Object... args) {
        try {
            return ObjectConstructionContext.withProbeConstruction(() -> ObjectConstructionContext.construct(
                    ctx.objectServices(),
                    () -> {
                        try {
                            return ctor.newInstance(args);
                        } catch (ReflectiveOperationException e) {
                            throw new RuntimeException(e);
                        }
                    }));
        } catch (RuntimeException e) {
            LOG.log(java.util.logging.Level.WARNING,
                    "genericRecreate: RewindRecreatable probe constructor threw for "
                            + cls.getName() + "; recreate cannot proceed", e);
            throw e;
        }
    }

}
