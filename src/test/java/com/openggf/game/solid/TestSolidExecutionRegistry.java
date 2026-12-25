package com.openggf.game.solid;

import com.openggf.game.PlayableEntity;
import com.openggf.graphics.GLCommand;
import com.openggf.level.objects.ObjectInstance;
import com.openggf.level.objects.ObjectSpawn;
import org.junit.jupiter.api.Test;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TestSolidExecutionRegistry {

    @Test
    void frameSwapKeepsOnlyTheLastBatchForEachObject() {
        var registry = new DefaultSolidExecutionRegistry();
        var player = playableEntity("leader");
        var partner = playableEntity("partner");
        var players = List.of(player, partner);
        var first = new RegistryTestObject();
        var second = new RegistryTestObject();
        var standing = new PlayerSolidContactResult(
                ContactKind.TOP, true, false, false, false, null, null, 0);
        var pushed = new PlayerSolidContactResult(
                ContactKind.SIDE, false, false, true, false, null, null, 0);

        registry.beginFrame(1, players);
        registry.publishCheckpoint(new SolidCheckpointBatch(first, Map.of(player, pushed, partner, pushed)));
        registry.publishNativeReceiver(new SolidCheckpointBatch(first, Map.of(player, standing)));
        registry.publishNativeReceiver(new SolidCheckpointBatch(second, Map.of(partner, pushed)));
        registry.publishCheckpoint(new SolidCheckpointBatch(second, Map.of(partner, standing)));
        assertSame(PlayerStandingState.NONE, registry.previousStanding(first, player));
        registry.finishFrame();

        var previous = registry.previousStanding(first, player);
        assertEquals(new PlayerStandingState(ContactKind.TOP, true, false), previous);
        assertSame(previous, registry.previousStanding(second, partner));
        assertSame(PlayerStandingState.NONE, registry.previousStanding(first, partner));

        registry.beginFrame(2, players);
        registry.publishCheckpoint(new SolidCheckpointBatch(first, Map.of(player, pushed)));
        assertSame(previous, registry.previousStanding(first, player));
        registry.finishFrame();

        assertEquals(new PlayerStandingState(ContactKind.SIDE, false, true),
                registry.previousStanding(first, player));
        assertSame(PlayerStandingState.NONE, registry.previousStanding(second, partner));

        registry.beginFrame(3, players);
        registry.finishFrame();
        assertSame(PlayerStandingState.NONE, registry.previousStanding(first, player));
    }

    @Test
    void standingInterningPreservesEveryKindAndFlagCombination() {
        for (ContactKind kind : ContactKind.values()) {
            for (boolean standing : new boolean[] {false, true}) {
                for (boolean pushing : new boolean[] {false, true}) {
                    var state = PlayerStandingStates.intern(kind, standing, pushing);
                    assertEquals(new PlayerStandingState(kind, standing, pushing), state);
                    assertSame(state, PlayerStandingStates.intern(kind, standing, pushing));
                }
            }
        }
        assertSame(PlayerStandingState.NONE, PlayerStandingStates.intern(ContactKind.NONE, false, false));
    }

    @Test
    void noContactResultIsExplicitAndPromotedAcrossFrames() {
        DefaultSolidExecutionRegistry registry = new DefaultSolidExecutionRegistry();
        PlayableEntity player = playableEntity("player");
        ObjectInstance object = new RegistryTestObject();

        registry.beginFrame(120, List.of(player));
        registry.beginObject(object, call -> new SolidCheckpointBatch(object, Map.of(
                player, new PlayerSolidContactResult(
                        ContactKind.TOP,
                        true,
                        false,
                        false,
                        false,
                        new PreContactState((short) 0x180, (short) 0x40, true, 0),
                        new PostContactState((short) 0, (short) 0, false, true, false),
                        0))));
        registry.currentObject().resolveSolidNowAll().perPlayer().get(player);
        registry.endObject(object);
        registry.finishFrame();

        PlayerStandingState previous = registry.previousStanding(object, player);
        assertEquals(ContactKind.TOP, previous.kind());
        assertTrue(previous.standing());

        registry.beginFrame(121, List.of(player));
        registry.beginObject(object, call -> new SolidCheckpointBatch(object, Map.of(
                player, PlayerSolidContactResult.noContact(
                        registry.previousStanding(object, player),
                        new PreContactState((short) 0x200, (short) 0, false, 0),
                        new PostContactState((short) 0x200, (short) 0, true, false, false)))));
        PlayerSolidContactResult result = registry.currentObject().resolveSolidNowAll().perPlayer().get(player);
        registry.endObject(object);
        registry.finishFrame();

        assertEquals(ContactKind.NONE, result.kind());
        assertTrue(result.standingLastFrame());
        assertEquals(ContactKind.NONE, registry.previousStanding(object, player).kind());
        assertFalse(registry.previousStanding(object, player).standing());
    }

    @Test
    void currentObjectContextAllowsMultipleRealCheckpointsInOneObjectExecutionWindow() {
        DefaultSolidExecutionRegistry registry = new DefaultSolidExecutionRegistry();
        PlayableEntity player = playableEntity("player");
        ObjectInstance object = new RegistryTestObject();
        AtomicInteger resolves = new AtomicInteger();

        assertTrue(registry.currentObject().isInert());
        registry.beginFrame(1, List.of(player));
        registry.beginObject(object, call -> {
            int pass = resolves.incrementAndGet();
            return new SolidCheckpointBatch(object, Map.of(
                    player, new PlayerSolidContactResult(
                            pass == 1 ? ContactKind.TOP : ContactKind.NONE,
                            pass == 1,
                            false,
                            false,
                            false,
                            new PreContactState((short) pass, (short) 0, false, 0),
                            new PostContactState((short) 0, (short) 0, false, pass == 1, false),
                            0)));
        });

        ObjectSolidExecutionContext context = registry.currentObject();
        assertSame(object, context.object());
        assertEquals(ContactKind.TOP, context.resolveSolidNowAll().perPlayer().get(player).kind());
        assertEquals(ContactKind.NONE, context.resolveSolidNowAll().perPlayer().get(player).kind());
        assertEquals(2, resolves.get());
        assertEquals(ContactKind.NONE, context.lastCheckpoint().perPlayer().get(player).kind());
        registry.endObject(object);
        assertTrue(registry.currentObject().isInert());
    }

    @Test
    void perPlayerCheckpointInterleavesAndAccumulatesOrderedResults() {
        DefaultSolidExecutionRegistry registry = new DefaultSolidExecutionRegistry();
        PlayableEntity p1 = playableEntity("p1");
        PlayableEntity p2 = playableEntity("p2");
        ObjectInstance object = new RegistryTestObject();
        java.util.ArrayList<PlayableEntity> order = new java.util.ArrayList<>();

        registry.beginFrame(2, List.of(p1, p2));
        registry.beginObject(object, new ObjectSolidExecutionContext.Resolver() {
            @Override
            public SolidCheckpointBatch resolve(com.openggf.game.solid.SolidCall call) {
                throw new AssertionError("ordered spring path must not resolve all participants at once");
            }

            @Override
            public SolidCheckpointBatch resolvePlayer(PlayableEntity player, com.openggf.game.solid.SolidCall call) {
                order.add(player);
                return new SolidCheckpointBatch(object, Map.of(player,
                        new PlayerSolidContactResult(ContactKind.SIDE, false, false,
                                true, false, PreContactState.ZERO, PostContactState.ZERO, -8)));
            }
        });

        assertEquals(ContactKind.SIDE, registry.currentObject().resolveSolidNowOnly(p1).kind());
        assertEquals(ContactKind.SIDE, registry.currentObject().resolveSolidNowOnly(p2).kind());

        assertEquals(List.of(p1, p2), order);
        assertTrue(registry.currentObject().lastCheckpoint().perPlayer().containsKey(p1));
        assertTrue(registry.currentObject().lastCheckpoint().perPlayer().containsKey(p2));
    }

    @Test
    void perPlayerCheckpointRejectsWrongOwnerAndAdditionalParticipants() {
        DefaultSolidExecutionRegistry registry = new DefaultSolidExecutionRegistry();
        PlayableEntity requested = playableEntity("requested");
        PlayableEntity extra = playableEntity("extra");
        ObjectInstance object = new RegistryTestObject();
        ObjectInstance other = new RegistryTestObject();
        PlayerSolidContactResult side = new PlayerSolidContactResult(
                ContactKind.SIDE, false, false, true, false,
                PreContactState.ZERO, PostContactState.ZERO, -8);

        registry.beginObject(object, resolverForPlayer(
                player -> new SolidCheckpointBatch(other, Map.of(player, side))));
        assertThrows(IllegalStateException.class,
                () -> registry.currentObject().resolveSolidNowOnly(requested));
        registry.endObject(object);

        registry.beginObject(object, resolverForPlayer(
                player -> new SolidCheckpointBatch(object, Map.of(player, side, extra, side))));
        assertThrows(IllegalStateException.class,
                () -> registry.currentObject().resolveSolidNowOnly(requested));
    }

    @Test
    void perPlayerCheckpointOmissionReplacesStaleResultWithFreshNoContact() {
        DefaultSolidExecutionRegistry registry = new DefaultSolidExecutionRegistry();
        PlayableEntity player = playableEntity("player");
        ObjectInstance object = new RegistryTestObject();
        AtomicInteger pass = new AtomicInteger();
        PlayerSolidContactResult side = new PlayerSolidContactResult(
                ContactKind.SIDE, false, false, true, false,
                PreContactState.ZERO, PostContactState.ZERO, -8);
        registry.beginObject(object, resolverForPlayer(requested ->
                new SolidCheckpointBatch(object,
                        pass.getAndIncrement() == 0 ? Map.of(requested, side) : Map.of())));

        assertEquals(ContactKind.SIDE, registry.currentObject().resolveSolidNowOnly(player).kind());
        assertEquals(ContactKind.NONE, registry.currentObject().resolveSolidNowOnly(player).kind());
        assertEquals(ContactKind.NONE,
                registry.currentObject().lastCheckpoint().perPlayer().get(player).kind());
    }

    @Test
    void lambdaResolverDoesNotSilentlyExpandParticipantCheckpointToAllPlayers() {
        DefaultSolidExecutionRegistry registry = new DefaultSolidExecutionRegistry();
        PlayableEntity player = playableEntity("player");
        ObjectInstance object = new RegistryTestObject();
        registry.beginObject(object, call -> new SolidCheckpointBatch(object, Map.of()));

        assertThrows(UnsupportedOperationException.class,
                () -> registry.currentObject().resolveSolidNowOnly(player));
    }

    @Test
    void resolveSolidNowAllPublishesLatestCheckpointAndOmitsAbsentPlayers() {
        DefaultSolidExecutionRegistry registry = new DefaultSolidExecutionRegistry();
        PlayableEntity player = playableEntity("player");
        ObjectInstance object = new RegistryTestObject();
        AtomicInteger resolves = new AtomicInteger();

        registry.beginFrame(7, List.of(player));
        registry.beginObject(object, call -> {
            int pass = resolves.incrementAndGet();
            return new SolidCheckpointBatch(object, Map.of());
        });

        ObjectSolidExecutionContext context = registry.currentObject();
        SolidCheckpointBatch first = context.resolveSolidNowAll();
        assertSame(first, context.lastCheckpoint());
        SolidCheckpointBatch second = context.resolveSolidNowAll();

        assertNotNull(first);
        assertEquals(2, resolves.get());
        assertSame(second, context.lastCheckpoint());
        assertFalse(second.perPlayer().containsKey(player),
                "an all-player call reports only the participants its helper resolved");
    }

    @Test
    void resolveSolidNowPreservesPreviousStandingAndPushingWhenPlayerIsOmittedFromFreshBatch() {
        DefaultSolidExecutionRegistry registry = new DefaultSolidExecutionRegistry();
        PlayableEntity player = playableEntity("player");
        ObjectInstance object = new RegistryTestObject();

        registry.beginFrame(10, List.of(player));
        registry.beginObject(object, call -> new SolidCheckpointBatch(object, Map.of(
                player, new PlayerSolidContactResult(
                        ContactKind.SIDE,
                        false,
                        false,
                        true,
                        false,
                        PreContactState.ZERO,
                        new PostContactState((short) 0, (short) 0, false, false, true),
                        0))));
        registry.currentObject().resolveSolidNowAll().perPlayer().get(player);
        registry.endObject(object);
        registry.finishFrame();

        registry.beginFrame(11, List.of(player));
        registry.beginObject(object, resolverForPlayer(
                requested -> new SolidCheckpointBatch(object, Map.of())));

        PlayerSolidContactResult result = registry.currentObject().resolveSolidNowOnly(player);

        assertEquals(ContactKind.NONE, result.kind());
        assertFalse(result.standingNow());
        assertFalse(result.standingLastFrame());
        assertFalse(result.pushingNow());
        assertTrue(result.pushingLastFrame());
    }

    @Test
    void resolveSolidNowPreservesSideDisplacementForManualCheckpointConsumers() {
        DefaultSolidExecutionRegistry registry = new DefaultSolidExecutionRegistry();
        PlayableEntity player = playableEntity("player");
        ObjectInstance object = new RegistryTestObject();

        registry.beginFrame(12, List.of(player));
        registry.beginObject(object, call -> new SolidCheckpointBatch(object, Map.of(
                player, new PlayerSolidContactResult(
                        ContactKind.SIDE,
                        false,
                        false,
                        true,
                        false,
                        new PreContactState((short) 0, (short) 0, false, 0),
                        new PostContactState((short) 0, (short) 0, false, false, true),
                        0))));

        PlayerSolidContactResult result = registry.currentObject().resolveSolidNowAll().perPlayer().get(player);

        assertEquals(ContactKind.SIDE, result.kind());
        assertEquals(0, result.sideDistX(),
                "Manual-checkpoint objects need the preserved Solid_ChkEnter displacement "
                        + "to distinguish real pushes from zero-displacement side contacts");
    }

    @Test
    void publishCheckpointRejectsBatchForDifferentObjectDuringActiveExecutionWindow() {
        DefaultSolidExecutionRegistry registry = new DefaultSolidExecutionRegistry();
        PlayableEntity player = playableEntity("player");
        ObjectInstance activeObject = new RegistryTestObject();
        ObjectInstance otherObject = new RegistryTestObject();

        registry.beginFrame(20, List.of(player));
        registry.beginObject(activeObject, call -> new SolidCheckpointBatch(otherObject, Map.of()));

        IllegalStateException error = assertThrows(IllegalStateException.class,
                () -> registry.currentObject().resolveSolidNowAll());

        assertEquals("Published checkpoint batch must match the currently executing object.", error.getMessage());
    }

    @Test
    void checkpointBatchUsesIdentitySemanticsForPlayableEntityKeys() {
        PlayableEntity first = equalButDistinctPlayableEntity("first");
        PlayableEntity second = equalButDistinctPlayableEntity("second");
        ObjectInstance object = new RegistryTestObject();
        PlayerSolidContactResult result = PlayerSolidContactResult.noContact(
                PlayerStandingState.NONE,
                PreContactState.ZERO,
                PostContactState.ZERO);

        SolidCheckpointBatch batch = new SolidCheckpointBatch(object, Map.of(first, result));

        assertSame(result, batch.perPlayer().get(first));
        assertNotSame(first, second);
        assertFalse(batch.perPlayer().containsKey(second));
    }

    @Test
    void inertRegistryAndContextProvideNoOpFallbacks() {
        SolidExecutionRegistry registry = SolidExecutionRegistry.inert();
        PlayableEntity player = playableEntity("player");
        ObjectInstance object = new RegistryTestObject();

        registry.beginFrame(1, List.of(player));
        registry.beginObject(object, call -> new SolidCheckpointBatch(object, Map.of(
                player, PlayerSolidContactResult.noContact(
                        PlayerStandingState.NONE,
                        PreContactState.ZERO,
                        PostContactState.ZERO))));

        ObjectSolidExecutionContext context = registry.currentObject();
        assertTrue(context.isInert());
        assertTrue(ObjectSolidExecutionContext.inert().isInert());
        assertEquals(ContactKind.NONE, context.resolveSolidNowOnly(player).kind());
        assertTrue(context.resolveSolidNowAll().perPlayer().isEmpty());
        assertTrue(context.lastCheckpoint().perPlayer().isEmpty());
        assertEquals(PlayerStandingState.NONE, registry.previousStanding(object, player));
    }

    private static final class RegistryTestObject implements ObjectInstance {
        private final ObjectSpawn spawn = new ObjectSpawn(0, 0, 0, 0, 0, false, 0);

        @Override
        public ObjectSpawn getSpawn() {
            return spawn;
        }

        @Override
        public void update(int vIntRunCount, PlayableEntity player) {
        }

        @Override
        public void appendRenderCommands(List<GLCommand> commands) {
        }

        @Override
        public boolean isHighPriority() {
            return false;
        }

        @Override
        public boolean isDestroyed() {
            return false;
        }
    }

    private static PlayableEntity playableEntity(String name) {
        return proxyPlayableEntity(name, false);
    }

    private static ObjectSolidExecutionContext.Resolver resolverForPlayer(
            Function<PlayableEntity, SolidCheckpointBatch> resolver) {
        return new ObjectSolidExecutionContext.Resolver() {
            @Override
            public SolidCheckpointBatch resolve(com.openggf.game.solid.SolidCall call) {
                throw new AssertionError("all-player resolution is not expected");
            }

            @Override
            public SolidCheckpointBatch resolvePlayer(PlayableEntity player, com.openggf.game.solid.SolidCall call) {
                return resolver.apply(player);
            }
        };
    }

    private static PlayableEntity equalButDistinctPlayableEntity(String name) {
        return proxyPlayableEntity(name, true);
    }

    private static PlayableEntity proxyPlayableEntity(String name, boolean equalToSameKind) {
        InvocationHandler handler = (proxy, method, args) -> {
            String methodName = method.getName();
            return switch (methodName) {
                case "toString" -> name;
                case "hashCode" -> equalToSameKind ? 1 : System.identityHashCode(proxy);
                case "equals" -> equalToSameKind
                        ? args != null && args.length == 1
                        && Proxy.isProxyClass(args[0].getClass())
                        && Proxy.getInvocationHandler(args[0]) instanceof PlayableEntityHandler other
                        && other.equalToSameKind
                        : proxy == args[0];
                default -> defaultValue(method.getReturnType());
            };
        };
        return (PlayableEntity) Proxy.newProxyInstance(
                TestSolidExecutionRegistry.class.getClassLoader(),
                new Class<?>[]{PlayableEntity.class},
                new PlayableEntityHandler(name, equalToSameKind, handler));
    }

    private static Object defaultValue(Class<?> returnType) {
        if (!returnType.isPrimitive()) {
            return null;
        }
        if (returnType == boolean.class) {
            return false;
        }
        if (returnType == byte.class) {
            return (byte) 0;
        }
        if (returnType == short.class) {
            return (short) 0;
        }
        if (returnType == int.class) {
            return 0;
        }
        if (returnType == long.class) {
            return 0L;
        }
        if (returnType == float.class) {
            return 0f;
        }
        if (returnType == double.class) {
            return 0d;
        }
        if (returnType == char.class) {
            return '\0';
        }
        return null;
    }

    private record PlayableEntityHandler(
            String name,
            boolean equalToSameKind,
            InvocationHandler delegate) implements InvocationHandler {

        @Override
        public Object invoke(Object proxy, java.lang.reflect.Method method, Object[] args) throws Throwable {
            return delegate.invoke(proxy, method, args);
        }
    }
}
