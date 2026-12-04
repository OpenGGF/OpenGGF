package com.openggf.game.solid;

import com.openggf.game.PlayableEntity;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The compact per-player checkpoint map keeps identity keys and the batch's immutability. */
class TestSolidContactResultMap {

    private static final PlayerSolidContactResult TOP = new PlayerSolidContactResult(
            ContactKind.TOP, true, false, false, false, null, null, 0);
    private static final PlayerSolidContactResult SIDE = new PlayerSolidContactResult(
            ContactKind.SIDE, false, false, true, false, null, null, 0);

    @Test
    void keysCompareByIdentityAndIterateInResolutionOrder() {
        List<PlayableEntity> team = new ArrayList<>();
        var map = new SolidContactResultMap();
        for (int i = 0; i < 5; i++) {
            PlayableEntity player = equalPlayer();
            team.add(player);
            assertNull(map.put(player, i % 2 == 0 ? TOP : SIDE));
        }
        assertEquals(5, map.size());
        assertSame(TOP, map.put(team.get(0), SIDE));
        assertEquals(5, map.size());
        assertFalse(map.containsKey(equalPlayer()), "equal but distinct keys are different players");
        List<PlayableEntity> order = new ArrayList<>();
        map.forEach((player, result) -> order.add(player));
        assertEquals(team, order);
        List<PlayableEntity> iterated = new ArrayList<>(map.keySet());
        assertEquals(team, iterated);
        assertSame(SIDE, map.get(team.get(0)));
        assertSame(TOP, map.get(team.get(4)));
    }

    @Test
    void batchSealsTheResolverMapInPlace() {
        PlayableEntity leader = equalPlayer();
        PlayableEntity partner = equalPlayer();
        var map = new SolidContactResultMap();
        map.put(leader, TOP);
        map.put(partner, SIDE);

        var batch = new SolidCheckpointBatch(null, map);

        assertSame(map, batch.perPlayer(), "the resolver map is sealed, not copied");
        assertThrows(UnsupportedOperationException.class, () -> map.put(leader, SIDE));
        assertThrows(UnsupportedOperationException.class, () -> batch.perPlayer().remove(leader));
        assertThrows(UnsupportedOperationException.class, () -> batch.perPlayer().clear());
        assertThrows(UnsupportedOperationException.class,
                () -> batch.perPlayer().entrySet().iterator().next().setValue(SIDE));
        assertSame(TOP, batch.perPlayer().get(leader));
    }

    @Test
    void foreignMapsAreCopiedByIdentityAndMatchIdentityHashMapEquality() {
        PlayableEntity leader = equalPlayer();
        PlayableEntity partner = equalPlayer();
        var source = new IdentityHashMap<PlayableEntity, PlayerSolidContactResult>();
        source.put(leader, TOP);
        source.put(partner, SIDE);

        var batch = new SolidCheckpointBatch(null, source);
        source.put(leader, SIDE);

        assertSame(TOP, batch.perPlayer().get(leader), "the batch keeps its own copy");
        assertEquals(2, batch.perPlayer().size());
        assertThrows(UnsupportedOperationException.class, () -> batch.perPlayer().put(leader, SIDE));

        var expected = new IdentityHashMap<PlayableEntity, PlayerSolidContactResult>();
        expected.put(leader, TOP);
        expected.put(partner, SIDE);
        assertEquals(expected, batch.perPlayer());
        assertEquals(batch.perPlayer(), expected);
        assertEquals(expected.hashCode(), batch.perPlayer().hashCode());
        assertTrue(new SolidCheckpointBatch(null, java.util.Map.of()).perPlayer().isEmpty());
    }

    /** Every instance equals every other and shares a hash, so only identity tells them apart. */
    private static PlayableEntity equalPlayer() {
        return (PlayableEntity) Proxy.newProxyInstance(
                TestSolidContactResultMap.class.getClassLoader(),
                new Class<?>[]{PlayableEntity.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "equals" -> args[0] instanceof PlayableEntity;
                    case "hashCode" -> 1;
                    case "toString" -> "player";
                    default -> throw new UnsupportedOperationException(method.getName());
                });
    }
}
