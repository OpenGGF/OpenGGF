package com.openggf.game.sonic3k.objects;

import com.openggf.sprites.playable.CutsceneControl;
import com.openggf.game.PlayableEntity;
import com.openggf.game.sonic3k.Sonic3kLevelEventManager;
import com.openggf.graphics.GLCommand;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.NativeSstSlotAccess;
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
        private boolean carrierStarted;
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
            // loc_6A22A (sonic3k.asm:139588-139593) installs only the routine
            // pointer. This controller never sets render_flags bit 2.
            setRomWorldPositioned(false);
        }

        @Override
        public boolean isPersistent() {
            return true;
        }

        @Override
        public void update(int vIntRunCount, PlayableEntity player) {
            if (waitingForRetirement) {
                if (retireTimer < 0) {
                    ObjectLifetimeOps.deleteNoRespawn(this);
                } else if (carrierStarted) {
                    // loc_6A2A0 (sonic3k.asm:139624-139629) allocates after
                    // this controller, then calls Obj_Wait. A negative timer
                    // installs Delete_Current_Sprite for the next dispatch.
                    spawnAfterCurrentSibling(HczTransitionBubbleInstance::new);
                    retireTimer--;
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
                    CutsceneControl.lockInput(main);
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
                    && services().levelEventProvider() instanceof Sonic3kLevelEventManager events) {
                events.startNativeHczPostTransitionCarriers();
                // ChildObjDat_6AD9E (sonic3k.asm:140749-140754) selects one or two children.
                // CreateChild6_Simple (sonic3k.asm:177210-177225) assigns subtypes 0 and 2.
                spawnAfterCurrentSibling(() -> new Carrier(getSlotIndex(), 0));
                if (services().playerQuery().nativeP2OrNull() != null) {
                    spawnAfterCurrentSibling(() -> new Carrier(getSlotIndex(), 2));
                }
                waitingForRetirement = true;
                retireTimer = 0x2F;
            }
        }

        @Override
        public void appendRenderCommands(List<GLCommand> commands) {
        }
    }

    /** A player carrier outlives the controller that spawns it. */
    static final class Carrier extends AbstractObjectInstance implements SpawnRewindRecreatable {
        private int controllerSlot;
        private boolean initialized;

        Carrier(int controllerSlot, int subtype) {
            this(new ObjectSpawn(0, 0, 0, subtype, 0, false, 0));
            this.controllerSlot = controllerSlot;
        }

        private Carrier(ObjectSpawn spawn) {
            super(spawn, "HCZCarrier");
        }

        @Override public boolean isPersistent() { return true; }

        @Override
        public void update(int vIntRunCount, PlayableEntity player) {
            if (!(services().levelEventProvider() instanceof Sonic3kLevelEventManager events)
                    || events.getHczEvents() == null) {
                ObjectLifetimeOps.deleteNoRespawn(this);
                return;
            }
            var hcz = events.getHczEvents();
            boolean primary = getSpawn().subtype() == 0;
            if (!initialized) {
                // loc_6A7C4 (sonic3k.asm:140068-140112) waits for P1 before
                // signalling the parent, even for the P2 child.
                if (!(player instanceof AbstractPlayableSprite main) || !main.isInWater()) return;
                if (NativeSstSlotAccess.currentOwner(services().objectManager(), controllerSlot)
                        instanceof PostResultsControl controller) {
                    controller.carrierStarted = true;
                }
            }
            var participant = primary ? player : services().playerQuery().nativeP2OrNull();
            if (!(participant instanceof AbstractPlayableSprite sprite)) {
                ObjectLifetimeOps.deleteNoRespawn(this);
                return;
            }
            if (!hcz.dispatchNativeCarrier(sprite, primary, !initialized)) {
                if (initialized && primary) {
                    // loc_6A8AE (sonic3k.asm:140141-140147) clears the stored
                    // minimum Y before Make_LevelSizeObj (sonic3k.asm:180693-180706).
                    spawnAfterCurrentSibling(() -> S3kCameraGradualObjectInstance.forActTwoLevelSizes(
                            S3kCameraGradualObjectInstance.INC_END_X));
                    spawnAfterCurrentSibling(() -> S3kCameraGradualObjectInstance.forStoredCutsceneBound(
                            S3kCameraGradualObjectInstance.DEC_START_Y, 0));
                    spawnAfterCurrentSibling(() -> S3kCameraGradualObjectInstance.forActTwoLevelSizes(
                            S3kCameraGradualObjectInstance.INC_END_Y));
                }
                ObjectLifetimeOps.deleteNoRespawn(this);
                return;
            }
            initialized = true;
            updateDynamicSpawn((primary ? hcz.getCarrierP1XFixed() : hcz.getCarrierP2XFixed()) >> 8,
                    (primary ? hcz.getCarrierP1YFixed() : hcz.getCarrierP2YFixed()) >> 8);
        }

        @Override public void appendRenderCommands(List<GLCommand> commands) { }
    }
}
