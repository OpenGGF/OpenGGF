package com.openggf.game.sonic3k.objects;

import com.openggf.game.PlayableEntity;
import com.openggf.game.sonic3k.Sonic3kLevelEventManager;
import com.openggf.graphics.GLCommand;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectLifetimeOps;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.PlayerControlOwners;
import com.openggf.level.objects.SpawnRewindRecreatable;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.sprites.playable.ObjectControlState;

import java.util.List;

/** HCZ's retained EndSignControl, installed in the outgoing miniboss's SST. */
public final class HczMinibossEndSignControl extends S3kBossDefeatSignpostFlow {
    HczMinibossEndSignControl(int x, int apparentAct, S3kChildDrawParentHeader header) {
        super(x, apparentAct, CleanupAction.NONE);
        if (header != null) {
            retainChildDrawHeader(header);
        }
    }

    // Probe for the generic rewind recreate path. Scalar state is restored
    // into the separately constructed owner using its captured spawn.
    private HczMinibossEndSignControl() {
        this(0, 0, null);
    }

    void allocatePostResultsControl() {
        spawnFreeChild(() -> new PostResultsControl(new ObjectSpawn(0, 0, 0, 0, 0, false, 0)));
    }

    public static boolean ownsPostResultsHandoff(ObjectManager objects) {
        return objects != null && (objects.activeObjectsOfType(HczMinibossEndSignControl.class)
                .stream().anyMatch(owner -> !owner.isDestroyed())
                || objects.activeObjectsOfType(PostResultsControl.class)
                        .stream().anyMatch(owner -> !owner.isDestroyed()));
    }

    @Override
    protected void resumeZoneMusic() {
        // loc_85674 allocates the separate music fade SST (sonic3k.asm:179747-179766).
    }

    @Override
    protected void onTitleComplete() {
        // Change_Act2Sizes (sonic3k.asm:180671-180689) writes HCZ2's target.
        // loc_6A8AE (sonic3k.asm:140141-140144) later starts the gradual workers.
        if (services().levelEventProvider() instanceof Sonic3kLevelEventManager events
                && events.getHczEvents() != null) {
            events.getHczEvents().publishPostTransitionMaxYTarget();
        }
    }

    /** The separately allocated loc_6A24C pad and carrier controller. */
    static final class PostResultsControl extends AbstractObjectInstance implements SpawnRewindRecreatable {
        private boolean padsLocked;
        private boolean waitingForRetirement;
        private int retireTimer;
        // Player-only control tail; directing must not advance the carrier handoff.
        private final PlayerControlOwners visualControlOwners = new PlayerControlOwners();

        @Override
        public void releasePlayersForVisualDirection() {
            for (var owned : visualControlOwners.players()) {
                ObjectControlState.none().applyTo(owned);
                owned.setControlLocked(false);
                if (owned.getCpuController() != null) owned.getCpuController().setController2SignedLocked(false);
            }
            visualControlOwners.clear();
        }

        PostResultsControl(ObjectSpawn spawn) {
            super(spawn, "HCZPostResultsControl");
        }

        @Override
        public boolean isPersistent() {
            return true;
        }

        @Override
        public void update(int vIntRunCount, PlayableEntity player) {
            if (waitingForRetirement) {
                if (--retireTimer < 0) {
                    ObjectLifetimeOps.deleteNoRespawn(this);
                }
                return;
            }
            if (!padsLocked) {
                if (services().gameState().isEndOfLevelActive()) {
                    return;
                }
                // loc_6A24C clears both logical pads, sets both signed locks,
                // and writes only P1's object_control (sonic3k.asm:139600-139608).
                if (player instanceof AbstractPlayableSprite main) {
                    visualControlOwners.acquire(main);
                    main.clearLogicalInputState();
                    main.setControlLocked(true);
                    ObjectControlState.engineScriptedTouchSuppressedMovementActive().applyTo(main);
                }
                if (services().playerQuery().nativeP2OrNull() instanceof AbstractPlayableSprite sidekick) {
                    visualControlOwners.acquire(sidekick);
                    sidekick.clearLogicalInputState();
                    S3kSignpostInstance.applySidekickInputLock(sidekick);
                    if (sidekick.getCpuController() != null) {
                        sidekick.getCpuController().clearController2LogicalLatch();
                    }
                }
                padsLocked = true;
            }
            // loc_6A270/loc_6A2A0 (sonic3k.asm:139610-139629) wait for the
            // title flag before handing off to the underwater carrier sequence.
            if (services().gameState().isEndOfLevelFlag()
                    && player instanceof AbstractPlayableSprite main && main.isInWater()
                    && services().levelEventProvider() instanceof Sonic3kLevelEventManager events) {
                events.startNativeHczPostTransitionCarriers();
                waitingForRetirement = true;
                retireTimer = 0x2F;
            }
        }

        @Override
        public void appendRenderCommands(List<GLCommand> commands) {
        }
    }
}
