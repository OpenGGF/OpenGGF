package com.openggf.game.sonic3k.objects.bosses;

import com.openggf.game.PlayerCharacter;
import com.openggf.game.sonic3k.objects.AbstractS3kUprightEggCapsuleInstance;
import com.openggf.game.sonic3k.objects.S3kResultsScreenObjectInstance;
import com.openggf.level.objects.AbstractResultsScreen;
import com.openggf.level.objects.ObjectConstructionContext;
import com.openggf.level.objects.RewindRecreateContext;
import com.openggf.level.objects.SpawnCoordinateRewindRecreatable;

/**
 * Fixed-position ICZ2 post-boss egg capsule spawned by {@link IczEndBossInstance}.
 *
 * <p>ROM anchor: {@code Obj_EggCapsule} spawned by {@code Obj_ICZEndBoss} at
 * {@code x_pos=$4560, y_pos=$06A3}. ICZ uses the shared upright capsule route:
 * body solid {@code d1=$2B,d2=$18,d3=$18} plus top-button child
 * {@code d1=$1B,d2=4,d3=6}.
 */
public final class IczEndBossEggCapsuleInstance extends AbstractS3kUprightEggCapsuleInstance
        implements SpawnCoordinateRewindRecreatable {
    public IczEndBossEggCapsuleInstance(int x, int y) {
        super(x, y, "ICZEggCapsule");
    }

    private IczEndBossEggCapsuleInstance() {
        this(0, 0);
    }

    @Override
    protected S3kResultsScreenObjectInstance createResultsScreen(PlayerCharacter character, int act) {
        return new IczEndBossResultsScreenObjectInstance(character, act);
    }

    private static final class IczEndBossResultsScreenObjectInstance
            extends S3kResultsScreenObjectInstance {
        private IczEndBossResultsScreenObjectInstance(PlayerCharacter character, int act) {
            super(character, act);
        }

        private IczEndBossResultsScreenObjectInstance() {
            super(true);
        }

        @Override
        protected boolean shouldRestoreCameraBoundsOnExit(int zone, int act) {
            // loc_71DE2 restores only target max Y and starts Child6_IncLevX;
            // it does not copy the level's broad camera bounds directly.
            return false;
        }

        @Override
        protected boolean shouldRestorePlayerControlsOnExit() {
            // loc_71DE2 in the retained boss observes the results flag in its own slot.
            return false;
        }

        @Override
        public AbstractResultsScreen recreateForRewind(RewindRecreateContext ctx) {
            return ObjectConstructionContext.construct(ctx.objectServices(),
                    IczEndBossResultsScreenObjectInstance::new);
        }
    }
}
