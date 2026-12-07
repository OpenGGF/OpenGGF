package com.openggf.level.objects;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.WidescreenAspect;
import com.openggf.configuration.WidescreenDrawMode;
import com.openggf.game.competition.NativeCompetitionRoster;
import com.openggf.game.internal.NativeTimedRun;
import com.openggf.game.mutators.GameplayMutatorPolicySource;
import com.openggf.game.session.WorldSessionPolicyAccess;

/** Object capacity resolved once when a level installs its object manager. */
record ObjectSlotCapacityPolicy(int overflowSlots) {
    static final ObjectSlotCapacityPolicy ROM = new ObjectSlotCapacityPolicy(0);
    private static final int STANDARD_OVERFLOW_SLOTS = 128;
    // Add_SpriteToCollisionResponseList (sonic3k.asm:21236-21244): $7E bytes of SST words.
    static final int NATIVE_TOUCH_ENTRIES = 0x7E / 2;

    static ObjectSlotCapacityPolicy resolve(ObjectServices services, int simulationWidth) {
        var config = services == null ? null : services.configuration();
        if (config == null) return ROM;
        var world = services.worldSession();
        var run = services.runPolicy();
        var module = services.gameModule();
        var nativeTimedRun = module == null ? null : module.getGameService(NativeTimedRun.class);
        String mode = config.getString(SonicConfiguration.OBJECT_SLOT_CAPACITY);
        if ("ROM".equals(mode) || config.getBoolean(SonicConfiguration.TEST_MODE_ENABLED)
                || NativeCompetitionRoster.from(world) != null
                || (nativeTimedRun != null && nativeTimedRun.active())
                || (run != null && run.returnsToHostOnActCompletion()
                    && !run.liveRewind() && !run.editorEntry())) {
            return ROM;
        }
        var mutators = WorldSessionPolicyAccess.getService(world, GameplayMutatorPolicySource.class);
        int requested = mutators == null ? 0 : mutators.policy().requestedOverflowObjectSlots();
        boolean wideEdge = simulationWidth > WidescreenAspect.NATIVE_4_3.pixelWidth()
                && WidescreenDrawMode.parse(config.getString(SonicConfiguration.WIDESCREEN_DRAW_MODE))
                    == WidescreenDrawMode.EDGE;
        if ("EXTENDED".equals(mode) || wideEdge || requested > 0) {
            return new ObjectSlotCapacityPolicy(Math.max(STANDARD_OVERFLOW_SLOTS, requested));
        }
        return ROM;
    }

    int maxTouchEntries(int executionSlots) {
        return overflowSlots == 0 ? NATIVE_TOUCH_ENTRIES : executionSlots;
    }
}
