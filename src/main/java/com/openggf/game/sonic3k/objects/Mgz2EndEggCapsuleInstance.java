package com.openggf.game.sonic3k.objects;

import com.openggf.sprites.playable.PlayableArchetype;

import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.sprites.playable.SidekickCpuController;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectPlayerParticipationPolicy;
import com.openggf.level.objects.ObjectPlayerQuery;
import com.openggf.level.objects.SpawnCoordinateRewindRecreatable;

/**
 * MGZ2 floating end capsule.
 *
 * <p>ROM: {@code Obj_EggCapsule} enters routine 8 when render flag bit 1 is
 * set. MGZ reuses that floating capsule path, then waits for level results to
 * finish before running {@code loc_6D104}, the MGZ-to-CNZ palette fade.
 */
public class Mgz2EndEggCapsuleInstance extends AbstractS3kFloatingEndEggCapsuleInstance
        implements SpawnCoordinateRewindRecreatable {

    public Mgz2EndEggCapsuleInstance(int initialX, int initialY) {
        super(initialX, initialY, "MGZ2EndEggCapsule");
    }

    private Mgz2EndEggCapsuleInstance(int x, int y, boolean routeInitPending) {
        super(x, y, "MGZ2EndEggCapsule", routeInitPending);
    }

    private Mgz2EndEggCapsuleInstance() {
        this(0, 0);
    }

    public static Mgz2EndEggCapsuleInstance createForCamera(int cameraX, int cameraY) {
        // loc_86592 initializes from the live camera before loc_8662A begins patrol
        // on the following dispatch (sonic3k.asm:181627-181641,181684-181708).
        return new Mgz2EndEggCapsuleInstance(cameraX + X_OFFSET, cameraY + Y_START_OFFSET, true);
    }

    @Override
    protected int targetYOffset() {
        // loc_8664E raises the shared route-8 hover target by $20 while
        // Current_zone is MGZ (sonic3k.asm:181717-181728).
        return 0x20;
    }

    @Override
    protected boolean shouldStartResults(AbstractPlayableSprite player) {
        if (player.getDead() || player.isDrowningPreDeath() || player.getDeathCountdown() > 0) {
            return false;
        }
        if (player.hasRenderFlagOnScreenState() && !player.isRenderFlagOnScreen()) {
            return false;
        }
        return isTails(player) || isSonicActivelyCarriedByTails();
    }

    private boolean isTails(AbstractPlayableSprite player) {
        return PlayableArchetype.isTails(player) || "tails".equalsIgnoreCase(player.getCode());
    }

    private boolean isSonicActivelyCarriedByTails() {
        ObjectPlayerQuery sidekickQuery = new ObjectPlayerQuery(
                () -> null,
                () -> services().playerQuery().sidekicks());
        for (var sidekickEntity : sidekickQuery.playersFor(ObjectPlayerParticipationPolicy.ALL_ENGINE_PLAYERS)) {
            if (sidekickEntity instanceof AbstractPlayableSprite sidekick && isTails(sidekick)) {
                SidekickCpuController controller = sidekick.getCpuController();
                if (controller != null && controller.isFlyingCarrying()) {
                    return true;
                }
            }
        }
        return false;
    }

    @Override
    protected boolean applyPostOpenRouteMovement() {
        // loc_869AA (sonic3k.asm:182055-182063) sets x_vel to -$100 before
        // allocating results. Both loc_866DA and the following loc_866CC
        // move the capsule on that same swing step (sonic3k.asm:181766-181776).
        if (hasStartedResults()) {
            setCapsuleX(capsuleX() - 1);
        }
        return true;
    }

    @Override
    protected boolean shouldLockPlayersForResults() {
        return false;
    }

    @Override
    protected boolean defersCollapsedButtonPastLaterSupportOwner() {
        // loc_86770 is a later button-child SST. If the triggering player is
        // supported by an owner after the capsule, that support dispatch must
        // publish before the button can observe it (sonic3k.asm:181830-181891).
        return true;
    }

    @Override
    protected AbstractObjectInstance createResultsScreen() {
        return new Mgz2ResultsScreenObjectInstance(
                getPlayerCharacter(), services().currentAct());
    }

    @Override
    protected void spawnResultsScreen() {
        // sub_86984 uses AllocateObject, so Obj_LevelResults takes the lowest
        // free SST slot rather than the slot after the capsule. Keep the
        // delayed child dispatch owned by Mgz2ResultsScreenObjectInstance.
        spawnFreeChild(this::createResultsScreen);
    }

    @Override
    protected void onResultsComplete() {
        // MGZ keeps the original boss-side waiter alive for the post-results
        // loc_6D104 fade. The capsule only opens and starts the results screen.
    }
}
