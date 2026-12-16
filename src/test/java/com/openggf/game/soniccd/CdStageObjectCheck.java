package com.openggf.game.soniccd;

import com.openggf.game.GameServices;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.trace.TraceEvent;
import com.openggf.trace.replay.CdStageReplaySession;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertTrue;

/** Compare dynamic slots and nearby positions at the same completed pass as the player. */
final class CdStageObjectCheck {
    private static final int FIRST_DYNAMIC = 32; // dynObjects (Level/_Definitions.inc:131-166)
    private static final int END = 128;
    private final CdStagePayload payload;
    private final int[] expected = new int[END];
    private final AbstractObjectInstance[] actual = new AbstractObjectInstance[END];
    private final Set<Class<?>> seen = new HashSet<>();
    private CdStageReplaySession current;
    private int nextRow;

    CdStageObjectCheck(CdStagePayload payload) {
        this.payload = payload;
    }

    String mismatch(CdStageReplaySession stage, CdStageReplaySession.Row row) {
        if (stage.payload() != payload) return null;
        if (current != stage) {
            current = stage;
            Arrays.fill(expected, 0);
            nextRow = 0;
        }
        // An interrupted pass can contain both a removal and a replacement.
        // Apply changes from every physical row before comparing the final state.
        while (nextRow <= row.comparisonIndex()) {
            var changes = stage.trace().getEventsForFrame(nextRow++);
            for (var event : changes) {
                if (event instanceof TraceEvent.ObjectRemoved gone) expected[gone.slot()] = 0;
            }
            for (var event : changes) {
                if (event instanceof TraceEvent.ObjectAppeared born) {
                    expected[born.slot()] = Integer.decode(born.objectType());
                }
            }
        }
        Arrays.fill(actual, null);
        for (var object : GameServices.level().getObjectManager().getActiveObjects()) {
            if (!(object instanceof AbstractObjectInstance live) || live.isDestroyed()) continue;
            int slot = live.getSlotIndex();
            if (slot < FIRST_DYNAMIC) continue;
            if (actual[slot] != null) return location(row, slot) + " has two active objects";
            actual[slot] = live;
        }
        for (int slot = FIRST_DYNAMIC; slot < END; slot++) {
            int id = actual[slot] == null ? 0 : actual[slot].getLiveObjectId();
            if (expected[slot] != id) {
                return location(row, slot) + " expected $%02X, observed $%02X".formatted(expected[slot], id);
            }
        }
        for (var event : stage.trace().getEventsForFrame(row.comparisonIndex())) {
            if (!(event instanceof TraceEvent.ObjectNear near) || near.slot() < FIRST_DYNAMIC) continue;
            var live = actual[near.slot()];
            if (live == null || live.getLiveObjectId() != Integer.decode(near.objectType())
                    || (short) live.getX() != near.x() || (short) live.getY() != near.y()) {
                return location(row, near.slot()) + " expected %s (%d,%d), observed %s".formatted(
                        near.objectType(), near.x(), near.y(), live == null ? "empty"
                                : "$%02X (%d,%d)".formatted(live.getLiveObjectId(), live.getX(), live.getY()));
            }
            seen.add(live.getClass());
        }
        return null;
    }

    private String location(CdStageReplaySession.Row row, int slot) {
        return "%s at BK2 row %d, completed row %d, slot %d".formatted(
                payload, row.input().frameIndex(), row.comparisonIndex(), slot);
    }

    @SafeVarargs
    final void requireSeen(Class<? extends AbstractObjectInstance>... types) {
        for (var type : types) {
            assertTrue(seen.contains(type), () -> payload + " had no native near samples for " + type.getSimpleName());
        }
    }
}
