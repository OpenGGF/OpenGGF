package com.openggf.level.objects;

import com.openggf.game.rewind.RewindSnapshottable;
import com.openggf.game.competition.NativeCompetitionRoster;
import com.openggf.game.internal.DeferredLevelFixedObjectInstallation;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.Map;
import java.util.Objects;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.Predicate;
import java.util.function.Supplier;

/** Internal native gameplay seams; deliberately outside the creator API. */
public final class ObjectManagerInternalAccess {
    /**
     * Object-owned bits for the original placement, or zero if untracked.
     * Moving objects must pass their placement spawn, not a live position copy.
     */
    public static int readSpawnLowBits(ObjectManager manager, ObjectSpawn spawn) {
        return manager == null ? 0 : manager.placement.readSpawnLowBits(spawn);
    }

    /** Replace only selected object bits. The spawner owns bit 7. */
    public static void writeSpawnLowBits(ObjectManager manager, ObjectSpawn spawn, int mask, int value) {
        if (manager != null) manager.placement.writeSpawnLowBits(spawn, mask, value);
    }

    /** An admission whose animation starts without clearing a previous first step. */
    public interface AnimationStepReceiver {
        void inheritAnimationStep(int remainingTicks);
    }

    /** Only the departing owner can leave a completed first step for the next admission. */
    public static void leaveAnimationStep(ObjectManager manager, AbstractObjectInstance source, int remainingTicks) {
        if (manager != null) manager.leaveAnimationStep(source, remainingTicks);
    }

    /** A live native touch box: object, ROM-centre box radii, decoded category and property byte. */
    public record TouchBoxView(ObjectInstance object, int x, int y, int widthRadius, int heightRadius,
            TouchCategory category, int property) { }

    /** The main player's live touch boxes with the touch scan's own admission gates; read only. */
    public static List<TouchBoxView> liveTouchBoxes(ObjectManager manager, com.openggf.game.PlayableEntity player) {
        if (manager == null) return List.of();
        List<TouchBoxView> out = new ArrayList<>();
        for (var box : manager.liveTouchBoxes(player)) {
            out.add(new TouchBoxView(box.object(), box.x(), box.y(), box.widthRadius(), box.heightRadius(),
                    box.category(), box.property()));
        }
        return out;
    }

    /** Heroes mode: moves the leader-role touch-response overlap buffer to the new leader. */
    public static void handOverTouchResponseMainRole(ObjectManager manager, com.openggf.game.PlayableEntity oldLeader,
                                                     com.openggf.game.PlayableEntity newLeader) {
        if (manager != null) manager.handOverTouchResponseMainRole(oldLeader, newLeader);
    }

    /**
     * Lost-ring spill slot allocation, the single truncation seam for every spill
     * entry: stock Obj37 rings and Ringfall's full-inventory extras alike. A
     * return of {@code -1} ends the spill and the remaining rings are lost, as in
     * every ROM:
     * S1 RLoss_Count ({@code .resetcounter}, docs/s1disasm/_incObj/25, 37 Rings.asm:250-251,297),
     * S2 Obj37_Init ({@code bne.w +++}, docs/s2disasm/s2.asm:25125,25143-25144),
     * S3K loc_1A6AE (docs/skdisasm/sonic3k.asm:35614-35616), whose failed
     * after-current allocation branches to loc_1A738 (docs/skdisasm/sonic3k.asm:35655).
     * The game's {@link ObjectSlotLayout} picks after-current (S3K) or plain
     * free-slot allocation (S1/S2). With extended capacity, the same allocator
     * can supply an overflow address after the native search fails.
     */
    public static int allocateLostRingSpillSlot(ObjectManager manager, int previousSlot) {
        if (manager == null) {
            return -1;
        }
        return manager.allocateLostRingSpillSlot(previousSlot);
    }

    /**
     * HurtCharacter (s2.asm:85604-85622) claims one slot. Obj37_Init
     * (s2.asm:25125-25147) allocates the rest with plain AllocateObject during
     * RunObjects, before Level_MainLoop (s2.asm:5095-5112) loads placed objects.
     * The matching KiS2 c336fede routines are in docs/kis2disasm/s2.asm at
     * lines 88901-88923, 25725-25747 and 5418-5435 respectively.
     * Competition has its own processed range and native participant banks.
     */
    public static boolean dispatchesPlainSpillOwner(ObjectManager manager) {
        if (manager == null) return false;
        var slots = manager.population().slots;
        if (slots == ObjectSlotLayout.SONIC_2) return true;

        // HurtSonic (docs/s1disasm/_incObj/Sonic ReactToItem.asm:375-385)
        // writes one owner. ExecuteObjects (docs/s1disasm/_inc/ExecuteObjects.asm:10-30)
        // reaches RLoss_Count (docs/s1disasm/_incObj/25, 37 Rings.asm:234-254)
        // while higher slots still hold the objects due to retire on this pass.
        // The spawner-first counter layout has a separate damage/dispatch order.
        return slots == ObjectSlotLayout.SONIC_1
                && manager.placement.isCounterBasedRespawn()
                && !manager.placement.spawnerBeforeObjectPass();
    }

    public static void publishAttractedRingTouchSlot(ObjectManager manager, int slot) {
        if (manager != null) manager.publishAttractedRingTouchSlot(slot);
    }

    public static boolean usesRetainedTouchResponseList(ObjectManager manager) {
        return manager != null && manager.touchUsesPreviousCollisionResponseList();
    }
    /**
     * Rewrites a live SST's code owner in place: the replacement takes the
     * predecessor's slot and its retained {@code render_flags}, as a ROM
     * {@code move.l #Obj_X,(a0)} does. The caller then retires the predecessor.
     */
    public static void retypeSstInPlace(ObjectManager manager, AbstractObjectInstance predecessor,
            AbstractObjectInstance replacement) {
        java.util.Objects.requireNonNull(replacement, "replacement")
                .inheritRetainedRenderFlag(java.util.Objects.requireNonNull(predecessor, "predecessor"));
        ObjectLifetimeOps.addReplacementAtTransferredSlot(manager, replacement,
                ObjectLifetimeOps.detachSlotForTransfer(predecessor));
        // Not a fresh child in a passed slot: the SST already carries its render bit.
        replacement.clearAwaitingFirstTouchExecution();
    }

    /**
     * The retyping routine's own tail adds the SST it just retyped, as
     * {@code loc_42EBA}'s {@code Sprite_CheckDeleteTouch3} does after
     * {@code sub_42EC0} (sonic3k.asm:88388-88405).
     */
    public static void publishRetypedSstTail(ObjectManager manager, ObjectInstance replacement) {
        if (manager != null && replacement != null) manager.publishRetypedSstTail(replacement);
    }

    /** Mark the shell's own respawn entry, even after an in-place change of object type. */
    public static void rememberActiveShell(ObjectManager manager, AbstractObjectInstance shell) {
        if (manager != null) manager.rememberActiveShell(shell);
    }

    /**
     * The current pass's list entries as SST slots in native order, keeping
     * entries whose SST has since been cleared; attracted rings are {@code -1}.
     */
    public static List<Integer> currentCollisionResponseEntrySlots(ObjectManager manager) {
        return manager.initialCollisionResponseList().currentBuildEntrySlots();
    }

    /** Responses already published by earlier slots in the current object pass. */
    public static List<ObjectInstance> currentCollisionResponses(ObjectManager manager) {
        return manager.initialCollisionResponseList().currentBuildView();
    }

    /**
     * HyperTouch_DestroyEnemy (sonic3k.asm:21394-21424) and Touch_EnemyNormal
     * (sonic3k.asm:20981-21006) install Obj_Explosion over the enemy's SST without
     * touching collision_flags or render_flags. The explosion keeps
     * both, and every collision-list entry for that SST now dereferences it, until
     * loc_1E626 initializes it on its own dispatch.
     */
    public static void retainPoweredDestroyedEnemySst(ObjectManager manager, ObjectInstance enemy,
            int slot, int collisionFlags) {
        if (slot < 0 || !(enemy instanceof AbstractObjectInstance destroyed) || !destroyed.isDestroyed()
                || !(manager.currentNativeSstOwner(slot) instanceof ExplosionObjectInstance explosion)
                || explosion == enemy) {
            return;
        }
        explosion.retainPendingEnemyContact(collisionFlags);
        explosion.inheritRetainedRenderFlag(destroyed);
        explosion.clearAwaitingFirstTouchExecution();
        manager.initialCollisionResponseList().rebindRetainedAddress(slot, explosion);
    }

    /** Whether dynamic allocations can interleave with the current object-slot dispatch. */
    public static boolean isDispatchingObjectSlots(ObjectManager manager) {
        return manager.isDispatchingObjectSlots();
    }

    public static void swapNativePlaneSwitcherPlayers(ObjectManager manager, ObjectSpawn spawn,
            com.openggf.game.PlayableEntity first, com.openggf.game.PlayableEntity second) {
        var owner = manager.nativeTeleportPlaneSwitcherState();
        if (owner != null) owner.swapNativePlayerSides(spawn, first, second);
    }

    /** Recreate only the exact captured fixed owner; never mint a missing effect during rewind. */
    public static com.openggf.game.PowerUpObject restoreNativeTeleportFixedEffect(ObjectManager manager,
            int slot, com.openggf.sprites.playable.AbstractPlayableSprite player, boolean stars) {
        var restored = restoreCapturedNativeFixedEffect(manager, slot, player, stars);
        if (restored == null) throw new IllegalStateException("Missing captured fixed effect at " + slot);
        return restored;
    }

    /** Null means the captured native slot was empty; status bits never synthesize an owner. */
    public static com.openggf.game.PowerUpObject restoreCapturedNativeFixedEffect(ObjectManager manager,
            int slot, com.openggf.sprites.playable.AbstractPlayableSprite player, boolean stars) {
        Class<?> type = stars ? InvincibilityStarsObjectInstance.class : ShieldObjectInstance.class;
        var captured = manager.consumePendingPlayerBoundEntry(type, entry -> entry.slotIndex() == slot
                && entry.playerOwner() == player && entry.className().equals(type.getName()) && entry.objectId() != null);
        if (captured == null) return null;
        // The ordinary trusted spawner consumes this same snapshot, including identity, callback owner and scalars.
        manager.claimPendingPlayerBoundReturn(type, captured, player).returnPending();
        var spawner = java.util.Objects.requireNonNull(player.getPowerUpSpawner());
        var restored = stars ? spawner.spawnInvincibilityStars(player)
                : spawner.spawnShield(player, com.openggf.game.ShieldType.BASIC);
        if (manager.currentNativeSstOwner(slot) != restored)
            throw new IllegalStateException("Captured fixed effect lost its native slot " + slot);
        return restored;
    }

    public static void repairNativeTeleportStanding(ObjectManager manager,
            com.openggf.sprites.playable.AbstractPlayableSprite p1,
            com.openggf.sprites.playable.AbstractPlayableSprite p2) {
        manager.solidContacts().repairNativeTeleportStanding(p1, p2);
    }

    /** Debug placement reserves an ordinary runtime slot before calling the live factory. */
    public static boolean placeDebugObject(ObjectManager manager, ObjectSpawn spawn) {
        return placeDebugObject(manager, spawn, object -> { });
    }

    public static boolean placeDebugObject(ObjectManager manager, ObjectSpawn spawn,
                                           java.util.function.Consumer<ObjectInstance> initialize) {
        return manager.createDynamicObjectWithReservedSlot(() -> {
            ObjectInstance object = manager.objectCallbacks().construct(spawn, () -> manager.registry.create(spawn));
            if (object == null || object instanceof PlaceholderObjectInstance) return null;
            initialize.accept(object);
            return object;
        }) != null;
    }

    /** Preserve the object's registered callback/fault owner while applying a native field write. */
    public static void mutateNativeObject(ObjectManager manager, ObjectInstance object, Runnable write) {
        manager.objectCallbacks().run(object, write);
    }

    /** A processed-range extension retains the original allocation/placement semantics. */
    public interface AllocationSemantics { ObjectSlotLayout allocationLayout(); }

    /** World-owned semantic boundary; absent in ordinary gameplay. */
    public interface NativeExecution {
        void afterNativeWait();
        boolean objectsFrozen();
        /** The world explicitly completes placement after its camera/display work. */
        default boolean placementAtWorldTail() { return false; }
    }
    public static NativeExecution nativeExecution(com.openggf.LevelFrameContext context) {
        return com.openggf.game.session.WorldSessionPolicyAccess.getService(
                context.levelManager() == null ? null : context.levelManager().getWorldSession(),
                NativeExecution.class);
    }
    static boolean placementAtWorldTail(ObjectManager manager) {
        var execution = com.openggf.game.session.WorldSessionPolicyAccess.getService(
                manager.services().worldSession(), NativeExecution.class);
        return execution != null && execution.placementAtWorldTail();
    }

    /** Complete the admitted world's deferred placement without executing an object or clock. */
    public static void completeDeferredPlacement(ObjectManager manager) {
        Class<?> caller = com.openggf.util.EngineCallerAccess.callerOutside(ObjectManagerInternalAccess.class);
        if (caller.getClassLoader() != ObjectManagerInternalAccess.class.getClassLoader())
            throw new SecurityException("World-tail placement belongs to the engine host");
        manager.completeDeferredPlacement();
    }

    /** The two-axis load reserves its slots before any calls to AllocateObject by the players. */
    public static ObjectManager placeBeforePlayerSlots(ObjectManager manager, int cameraX) {
        if (manager == null || !manager.usesTwoAxisCursorPlacement()
                || manager.placement.isCounterBasedRespawn() || !manager.placement.usesExecThenLoadPlacement()) {
            return null;
        }
        manager.placeBeforePlayers(cameraX);
        return manager;
    }

    public static void runAfterPlayerSlots(ObjectManager manager, int cameraX,
            com.openggf.game.PlayableEntity player, List<? extends com.openggf.game.PlayableEntity> sidekicks,
            int touchFrameCounter, Runnable afterExec) {
        manager.advanceVblaCounter();
        manager.executeObjectPass(cameraX, player, sidekicks, touchFrameCounter, false, true, true, afterExec, true);
    }

    /** Run level objects after the owner has already counted the VBlank service. */
    public static void runObjectPassAfterVBlank(ObjectManager manager, int cameraX,
            com.openggf.game.PlayableEntity player, List<? extends com.openggf.game.PlayableEntity> sidekicks,
            int touchFrameCounter, boolean enableTouchResponses) {
        manager.executeObjectPass(cameraX, player, sidekicks, touchFrameCounter,
                enableTouchResponses, false, false, null);
    }

    /** Full-solid underside behaviour once the vertical collision axis has won. */
    public enum GroundedSquash { KILL_TO_EDGE }

    /** A wall whose bottom contact only stops upward motion, even for a grounded player. */
    public interface NonCrushingUnderside {}

    /** An ordinary world can replace the dynamic slots' routines with retained display. */
    @FunctionalInterface
    public interface DynamicDeathDisplay {
        boolean activeBeforePlayer(com.openggf.sprites.playable.AbstractPlayableSprite primary);
    }

    /** Preserve the normal frame envelope while suppressing the dynamic slots' routines. */
    public static void runDisplayOnlyDynamicSlots(ObjectManager manager, Runnable pass) {
        Class<?> caller = com.openggf.util.EngineCallerAccess.callerOutside(ObjectManagerInternalAccess.class);
        if (caller.getClassLoader() != ObjectManagerInternalAccess.class.getClassLoader())
            throw new SecurityException("Dynamic display-only admission belongs to the engine host");
        manager.runDisplayOnlyDynamicSlots(pass);
    }

    /** RunObjects was skipped; V-int and placement still belong to their actual owners. */
    public static void runFrozenPlacementPass(ObjectManager manager) {
        manager.advanceVblaCounter();
        if (!placementAtWorldTail(manager)) manager.nativeCompetitionStreaming().update();
    }

    public static void prepareInitialPlacementWindow(ObjectManager manager, List<ObjectSpawn> spawns,
                                                     int cameraX, PersistentRespawnState respawn) {
        manager.prepareInitialPlacementWindow(spawns, cameraX, respawn);
    }
    private ObjectManagerInternalAccess() { }

    /** One-based position within the looping script. Zero is the initial
     * setup tick, and -1 means there is no plain shield to carry. */
    public static int plainShieldTick(com.openggf.game.PowerUpObject power) {
        return power instanceof ShieldObjectInstance shield ? shield.scriptTick() : -1;
    }

    public static java.util.function.IntUnaryOperator plainShieldSequence(com.openggf.game.PowerUpObject power) {
        return power instanceof ShieldObjectInstance shield ? shield.detachedSequence() : null;
    }


    /** Rebuilds placement after camera relocation while retaining live carried player shields. */
    public static void resetRelocatedPlacement(ObjectManager manager, int cameraX,
            PersistentRespawnState respawnState, boolean positionedNativeStart, boolean deferPlacement,
            Set<ObjectInstance> carriedPlayerShields) {
        manager.resetRelocatedPlacement(cameraX, respawnState, positionedNativeStart, deferPlacement,
                carriedPlayerShields);
    }

    /** Rebuilds the object window and collision responses after the host repositions a loaded viewport. */
    public static void refreshPlacementAfterRelocation(ObjectManager manager) {
        manager.refreshPlacementAfterRelocation();
        manager.captureCollisionResponseListForNextFrame();
    }

    /**
     * A ROM write to the object loop counter made by the main player's slot, which the engine runs before the object
     * pass: this frame's pass walks only {@code remainingSlots} further slots (see
     * {@link ObjectLoopSlotBudget}). Callers cite the ROM's number.
     */
    public static void overrideRemainingObjectLoopSlotsAfterPlayerSlot(ObjectManager manager, int remainingSlots) {
        if (manager != null) manager.objectLoopBudget.overrideBeforePass(0, remainingSlots);
    }

    /** Sonic CD SpawnObjects; RunObjects order: see {@link ObjectPlacementController#enableSpawnerBeforeObjectPass()}. */
    public static void enableSpawnerBeforeObjectPass(ObjectManager manager) {
        manager.placement.enableSpawnerBeforeObjectPass();
    }

    /**
     * Selects the cursor input order before an initial load or a layout replacement. Only a retail
     * cartridge inventory carries the ROM's stored order. An edited inventory ({@link com.openggf.level.MutableLevel})
     * or a creator-authored zone ({@link com.openggf.game.ZoneKey.Mod}) has no ROM order to keep.
     */
    public static void configureStoredLayoutOrder(ObjectManager manager, com.openggf.game.GameModule module,
            com.openggf.level.Level level, int zone) {
        var zones = module.getZoneRegistry();
        boolean editedLayout = level instanceof com.openggf.level.MutableLevel
                || zones != null && zone >= 0 && zone < zones.getZoneCount()
                        && zones.zoneKey(zone) instanceof com.openggf.game.ZoneKey.Mod;
        var order = module.getGameService(com.openggf.game.internal.StoredOrderObjectLayout.class);
        manager.placement.setStoredLayoutOrder(order != null && (!editedLayout || order.includesEditedLayouts()));
        if (!editedLayout && order != null && manager.stageplayDirection == null && manager.stageplayActivation == null
                && module.getGameService(com.openggf.game.internal.UntrackedEntriesSpawnWhileLive.class) != null) {
            manager.placement.spawnUntrackedEntriesWhileLive();
        }
    }

    /**
     * The counter-based spawner's game rules: {@link com.openggf.game.internal.SpawnerBeforeObjectPass} (see
     * {@link ObjectPlacementController#enableSpawnerBeforeObjectPass()}) and
     * {@link com.openggf.game.internal.UntrackedEntriesSpawnWhileLive} (see
     * {@link ObjectPlacementController#spawnUntrackedEntriesWhileLive()}) and
     * {@link com.openggf.game.internal.FailedSpawnUnmarksEntry} (see {@link ObjectPlacementController#unmarkEntryOnFailedSpawn()}).
     */
    public static void configureCounterSpawner(ObjectManager manager, com.openggf.game.GameModule module) {
        if (module.getGameService(com.openggf.game.internal.SpawnerBeforeObjectPass.class) != null) {
            manager.placement.enableSpawnerBeforeObjectPass();
        }
        if (module.getGameService(com.openggf.game.internal.UntrackedEntriesSpawnWhileLive.class) != null) {
            manager.placement.spawnUntrackedEntriesWhileLive();
        }
        if (module.getGameService(com.openggf.game.internal.FailedSpawnUnmarksEntry.class) != null) {
            manager.placement.unmarkEntryOnFailedSpawn();
        }
    }

    /** The object's pushed bit for this player ({@code btst #5,oFlags(a0)}) in the re-evaluating solid family. */
    public static boolean objectPushedBy(ObjectManager manager, com.openggf.game.PlayableEntity player,
                                         ObjectInstance instance) {
        return manager.solidContacts().pushLatch(player, instance);
    }

    /** A support with a custom contact window can call StandOnObject after aligning the player. */
    public static void standOnReevaluatingSolid(ObjectManager manager, com.openggf.game.PlayableEntity player,
                                                ObjectInstance instance) {
        if (manager != null) manager.solidContacts().reevaluatingStandOnObject(player, instance);
    }

    /** An object's own {@code jsr GetOffObject} in the re-evaluating solid family. */
    public static void releaseFromReevaluatingSolid(ObjectManager manager, com.openggf.game.PlayableEntity player,
                                                    ObjectInstance instance) {
        if (manager != null) manager.solidContacts().reevaluatingGetOffObject(player, instance);
    }

    /** Frame-start spawner pass for games that place layout entries before the player slot. */
    public static void runSpawnerBeforeObjectPass(ObjectManager manager, int cameraX) {
        manager.placement.runSpawnerBeforeObjectPass(cameraX);
    }

    public static void retireRunwayObjects(ObjectManager manager, java.util.function.IntPredicate inStrip) {
        if (manager != null) manager.retireRunwayObjects(inStrip);
    }

    public static ObjectManager platformContacts(ObjectManager source, com.openggf.camera.Camera camera,
            com.openggf.physics.CollisionSystem collision, TouchResponseTable table,
            com.openggf.sprites.playable.AbstractPlayableSprite recipient, java.util.function.IntUnaryOperator mount) {
        return new PlatformServices((DefaultObjectServices) source.services(), source.registry,
                camera, collision, table, recipient, mount).objectManager();
    }

    public static AbstractMonitorObjectInstance placeMonitor(ObjectManager room, int x, int y,
            com.openggf.game.mutators.MonitorContent content) {
        ObjectSpawn spawn = placementClassifier(room).supplyMonitor(x, y, content);
        if (spawn == null) throw new IllegalArgumentException("No native monitor for " + content);
        var instance = room.createDynamicObjectWithReservedSlot(() ->
                room.objectCallbacks().construct(spawn, () -> room.registry.create(spawn)));
        if (!(instance instanceof AbstractMonitorObjectInstance monitor)
                || !(instance instanceof TouchResponseProvider) || !(instance instanceof SolidObjectProvider)) {
            throw new IllegalStateException("Missing registered monitor at " + spawn);
        }
        return monitor;
    }

    public static boolean waitingForMonitor(ObjectManager room) {
        for (var object : room.getActiveObjects()) {
            if (object instanceof AbstractMonitorObjectInstance item
                    && item.iconActive && !item.effectApplied && !item.isDestroyed()) return true;
        }
        return false;
    }

    /** A scenery wrap moves all of a room's shells, contents and puffs together. */
    public static void shiftRoom(ObjectManager room, int dx) {
        for (var object : room.getActiveObjects()) {
            if (object instanceof RomWorldPositionedObject nativeObject) {
                nativeObject.offsetNativePositionWordsPreserveSubpixel(dx, 0);
            } else {
                object.applyLevelRepeatOffset(dx, 0);
            }
        }
    }

    /** Only the registry selects the native object. It belongs to the room,
     * never to the held act's spawn set or the retiring arena's slot list. */
    public static StationaryPlatform placePlatform(ObjectManager source, ObjectManager contacts, ObjectSpawn spawn) {
        var services = contacts.services();
        ObjectInstance instance = ObjectConstructionContext.construct(services, () ->
                source.objectCallbacks().construct(spawn, () -> source.registry.create(spawn)));
        if (!(instance instanceof StationaryPlatform platform) || !(instance instanceof SolidObjectProvider)
                || !(instance instanceof AbstractObjectInstance object)) {
            throw new IllegalStateException("Missing registered platform at " + spawn);
        }
        object.setServices(services);
        return platform;
    }

    /** Run the ordinary execution checkpoint, including a native platform's
     * manual rider handoff. An intact held pose owns only its solid call. */
    public static void stepPlatform(ObjectManager objects, StationaryPlatform platform,
                                    com.openggf.sprites.playable.AbstractPlayableSprite player,
                                    boolean visible, boolean held) {
        var object = (AbstractObjectInstance) platform;
        object.captureNativeDisplayVisibility(visible);
        if (!visible && !objects.isRidingObject(player, platform)) return;
        object.snapshotPreUpdatePosition();
        if (held) objects.processImmediateInlineSolidCheckpoint(object, player, List.of());
        else objects.executeObjectWithSolidContext(object, player, List.of(), true, true);
    }

    /** The puppet has no ExecuteObjects pass to advance transient contact history. */
    public static void beginPuppetSolidFrame(ObjectManager objects, com.openggf.sprites.playable.AbstractPlayableSprite player) {
        var contacts = objects.solidContacts();
        contacts.clearSameFrameMonitorBreakBounces();
        contacts.beginInlineFrame(player, List.of(), true);
    }

    /** Release only the retiring support. A neighbouring shelf may already own the ride. */
    public static void retireSolid(ObjectManager objects, ObjectInstance solid,
            com.openggf.sprites.playable.AbstractPlayableSprite player) {
        Objects.requireNonNull(solid);
        var contacts = objects.solidContacts();
        boolean riding = objects.isRidingObject(player, solid);
        objects.releaseRidingObject(player, solid);
        if (riding) {
            player.setOnObject(false);
            player.setAir(true);
        }
        if (contacts.releaseObjectPushLatch(player, solid) && !contacts.hasPushingLatch(player)) {
            player.setPushing(false);
        }
        if (contacts.pushTarget(player) == solid) contacts.clearPushTarget(player);
        if (player.getLatchedSolidObjectInstance() == solid) player.setLatchedSolidObject(0, null);
    }

    public static MutatorPlacementClassifier placementClassifier(ObjectManager manager) {
        if (manager != null && manager.registry instanceof MutatorPlacementClassifier classifier) return classifier;
        throw new IllegalStateException("No native placement classifier for the supply stop");
    }

    public static void clearNativeScreen(ObjectManager manager) {
        manager.resyncSpawnList(java.util.List.of());
        manager.reset(0, null, false, false);
    }

    public static void installDeferredFixedLevelObjects(ObjectManager manager) {
        manager.installDeferredFixedLevelObjects();
    }

    /** Whether the native load continuation still owns fixed slot publication. */
    public static boolean defersFixedLevelObjects(ObjectManager manager) {
        return manager.registry instanceof DeferredLevelFixedObjectInstallation deferred
                && deferred.defersFixedLevelObjects();
    }

    /** The real pre-LevelLoop Process_Sprites pass owns the current object dispatch. */
    public static boolean isInitialObjectDispatchActive(ObjectManager manager) {
        return manager != null && manager.initialDispatch().isActive();
    }

    /** Native chain arithmetic input; internal gameplay state, outside the creator API. */
    public static int sineCosineInputFraction(ObjectManager manager) {
        return manager.sineCosineInputFraction();
    }

    public static void publishSineCosineInputFraction(ObjectManager manager, int fraction) {
        manager.publishSineCosineInputFraction(fraction);
    }

    public static void publishSineCosineInputFraction(ObjectManager manager,
            com.openggf.sprites.playable.AbstractPlayableSprite producer, int fraction) {
        manager.publishSineCosineInputFraction(producer, fraction);
    }

    public static InitialDispatch captureInitialDispatch(ObjectManager manager) {
        return new InitialDispatch(manager);
    }

    public static void retireInitialDispatch(ObjectManager manager) {
        if (manager != null) {
            var controller = manager.initialDispatch();
            if (controller != null) controller.retireState();
        }
    }

    public static final class InitialDispatch {
        private final ObjectManager manager;
        private final InitialObjectDispatchController.Reservation original;

        private InitialDispatch(ObjectManager manager) {
            this.manager = Objects.requireNonNull(manager);
            original = manager.initialDispatch().capture();
        }

        public void requireCurrent() { original.requireCurrent(); }

        public InitialObjectDispatchScope begin(int cameraX, com.openggf.game.PlayableEntity player,
                List<? extends com.openggf.game.PlayableEntity> sidekicks) {
            return manager.initialDispatch().begin(original, cameraX, player, sidekicks);
        }
    }

    private static final class SupersededInitialDispatch extends ObjectCallbackAbortException {
        private SupersededInitialDispatch() { super("Initial object dispatch was superseded", null); }
    }

    static ObjectCallbackAbortException supersededInitialDispatch() { return new SupersededInitialDispatch(); }

    public static boolean isInitialDispatchCancellation(Throwable failure) {
        return failure instanceof SupersededInitialDispatch;
    }

    public interface NativeTitleObjectPass extends AutoCloseable {
        NativeTitleCallback prepareNextCallback();
        void complete();
        @Override void close();
    }

    /** Only the selected live object's callback ID and execution lease leave its slot owner. */
    public record NativeTitleCallback(int objectId, Runnable execute) { }

    public static NativeTitleObjectPass prepareNativeTitleObjectPass(ObjectManager manager,
            int cameraX, com.openggf.game.PlayableEntity player,
            java.util.List<? extends com.openggf.game.PlayableEntity> sidekicks) {
        return manager.initialDispatch().prepareNativeTitleObjectPass(cameraX, player, sidekicks);
    }

    /** S2's locked title leave runs RunObjects without another placement pass. */
    public static void runNativeCompetitionTitleObjectPass(ObjectManager manager) {
        manager.runNativeCompetitionTitleObjectPass();
    }

    /** Bind before reset(), whose initial placement pass seeds both native cursors. */
    public static void enableNativeCompetitionStreaming(ObjectManager manager,
                                                         NativeCompetitionObjectStreaming streaming) {
        manager.nativeCompetitionStreaming().enableNativeCompetitionStreaming(streaming);
    }

    /** Bind an actual native full-delete memory writer; the callback is structural, not rewind state. */
    public static void enableNativeCompetitionStreaming(ObjectManager manager,
            NativeCompetitionObjectStreaming streaming, IntConsumer occupiedFullDeleteWriter) {
        Objects.requireNonNull(occupiedFullDeleteWriter, "occupied full-delete writer");
        var collaborator = manager.nativeCompetitionStreaming();
        collaborator.enableNativeCompetitionStreaming(streaming);
        collaborator.occupiedFullDeleteWriter = occupiedFullDeleteWriter;
    }

    /** Bind before reset. One source-order pass, independent of either camera. */
    public static void enableNativeCompetitionUpfrontPlacement(ObjectManager manager, int maxXExclusive) {
        manager.nativeCompetitionStreaming().enableNativeCompetitionUpfrontPlacement(maxXExclusive);
    }

    /** Register alongside the ordinary object snapshot, which owns actors and respawn bytes. */
    public static RewindSnapshottable<Object> nativeCompetitionUpfrontPlacementRewindAdapter(ObjectManager manager) {
        return new RewindSnapshottable<>() {
            @Override public String key() { return "native_competition_upfront_placement"; }
            @Override public Object capture() { return manager.nativeCompetitionStreaming().captureNativeCompetitionUpfrontPlacement(); }
            @Override public void restore(Object snapshot) { manager.nativeCompetitionStreaming().restoreNativeCompetitionUpfrontPlacement(snapshot); }
        };
    }

    /** -1 leaves ordinary allocation unchanged; the active policy supplies the exclusive bound. */
    public static int nativeCompetitionGeneralAllocationSlotLimitExclusive(ObjectManager manager) {
        return manager.nativeCompetitionStreaming().nativeCompetitionGeneralAllocationSlotLimitExclusive();
    }

    public static RewindSnapshottable<Object> nativeCompetitionStreamingRewindAdapter(ObjectManager manager) {
        return new RewindSnapshottable<>() {
            @Override public String key() { return "native_competition_object_streaming"; }
            @Override public Object capture() { return manager.nativeCompetitionStreaming().captureNativeCompetitionStreaming(); }
            @Override public void restore(Object snapshot) { manager.nativeCompetitionStreaming().restoreNativeCompetitionStreaming(snapshot); }
        };
    }

    public static void swapNativeCompetitionStreamingSlots(ObjectManager manager) {
        manager.nativeCompetitionStreaming().swapNativeCompetitionStreamingSlots();
    }

    /** Unconditional non-player prefix SST write in [2, firstDynamicSlot), without allocation or unloading. */
    public static <T extends AbstractObjectInstance> T replaceNativeCompetitionPrefixObject(
            ObjectManager manager, int absoluteSlot, Supplier<T> factory) {
        enableNativeCompetitionCollisionPointers(manager);
        // CheckGameOver writes Obj39 directly to shared SSTs 2/3, with no
        // allocation or occupancy branch (s2.asm:38274-38316,41157-41209).
        return ObjectNativeSstOverwrite.replacePrefix(manager.nativeSstSurface(),
                manager.initialCollisionResponseList(), absoluteSlot, factory);
    }

    /** Unconditional fixed-address write; does not delete, unload or allocate the previous owner. */
    public static <T extends AbstractObjectInstance> T replaceNativeCompetitionFixedObject(
            ObjectManager manager, int absoluteSlot, Supplier<T> factory) {
        enableNativeCompetitionCollisionPointers(manager);
        // Item 4 selects Breathing_bubbles directly, with no branch after its
        // occupancy test (loc_36612, sonic3k.asm:73550-73570). The factory owns
        // native field copying; replacement only changes the registered owner.
        return ObjectNativeSstOverwrite.replaceFixed(manager.nativeSstSurface(),
                manager.initialCollisionResponseList(), absoluteSlot, factory);
    }

    /**
     * Configures native pointer reads immediately. Register before initial dispatch
     * and restore AFTER the ordinary object adapter. Missing snapshots fail closed;
     * normal manager reset clears both pointer lists through its canonical owner.
     */
    public static RewindSnapshottable<Object> nativeCompetitionCollisionPointersRewindAdapter(ObjectManager manager) {
        enableNativeCompetitionCollisionPointers(manager);
        return new RewindSnapshottable<>() {
            @Override public String key() { return "native_competition_collision_pointers"; }
            @Override public Object capture() {
                enableNativeCompetitionCollisionPointers(manager);
                return manager.initialCollisionResponseList().captureNativePointers();
            }
            @Override public void restore(Object snapshot) {
                enableNativeCompetitionCollisionPointers(manager);
                manager.initialCollisionResponseList().restoreNativePointers(snapshot);
            }
        };
    }

    /** Immutable canonical previous-player list, resolving each captured physical SST to its live code owner. */
    public static List<ObjectInstance> previousCollisionResponseObjects(ObjectManager manager) {
        enableNativeCompetitionCollisionPointers(manager);
        return List.copyOf(manager.initialCollisionResponseList().playerReadView());
    }

    private static void enableNativeCompetitionCollisionPointers(ObjectManager manager) {
        if (NativeCompetitionRoster.from(manager.services().worldSession()) == null) {
            throw new IllegalStateException("Native collision pointers require an active explicit roster");
        }
        manager.initialCollisionResponseList().configureNativePointerProjection(slot ->
                slot >= 0 && slot < manager.getLastProcessSlotExclusive() ? manager.currentNativeSstOwner(slot) : null);
    }

    /** Placement streaming shares the manager's live collections and private callbacks. */
    static final class Streaming implements NativeCompetitionObjectStreaming.Loader {
        private final ObjectPlacementController placement;
        private final ObjectPlacementAdmission placementAdmission;
        private final ObjectRegistry registry;
        private final SlotAllocator slotAllocator;
        private final ObjectSlotLayout slotLayout;
        private final ObjectServices objectServices;
        private final ObjectCallbackRouter objectCallbacks;
        private final Map<ObjectSpawn, ObjectInstance> activeObjects;
        private final Map<ObjectInstance, ObjectSpawn> instanceToSpawn;
        private final List<ObjectInstance> dynamicObjects;
        private final BiConsumer<ObjectSpawn, ObjectInstance> registerActiveObject;
        private final Consumer<ObjectSpawn> removeActiveObject;
        private final Predicate<ObjectInstance> removeDynamicObjectInstance;
        private final IntConsumer releaseSlot;
        private final Runnable invalidateCaches;
        private IntConsumer occupiedFullDeleteWriter;

        Streaming(ObjectPlacementController placement, ObjectPlacementAdmission placementAdmission,
                ObjectRegistry registry, SlotAllocator slotAllocator, ObjectSlotLayout slotLayout,
                ObjectServices objectServices, ObjectCallbackRouter objectCallbacks,
                Map<ObjectSpawn, ObjectInstance> activeObjects, Map<ObjectInstance, ObjectSpawn> instanceToSpawn,
                List<ObjectInstance> dynamicObjects, BiConsumer<ObjectSpawn, ObjectInstance> registerActiveObject,
                Consumer<ObjectSpawn> removeActiveObject, Predicate<ObjectInstance> removeDynamicObjectInstance,
                IntConsumer releaseSlot, Runnable invalidateCaches) {
            this.placement = placement;
            this.placementAdmission = placementAdmission;
            this.registry = registry;
            this.slotAllocator = slotAllocator;
            this.slotLayout = slotLayout;
            this.objectServices = objectServices;
            this.objectCallbacks = objectCallbacks;
            this.activeObjects = activeObjects;
            this.instanceToSpawn = instanceToSpawn;
            this.dynamicObjects = dynamicObjects;
            this.registerActiveObject = registerActiveObject;
            this.removeActiveObject = removeActiveObject;
            this.removeDynamicObjectInstance = removeDynamicObjectInstance;
            this.releaseSlot = releaseSlot;
            this.invalidateCaches = invalidateCaches;
        }

        boolean hasFreeDynamicSlotForDeferredAllocation(int alreadyDeferred) {
            int limit = nativeCompetitionGeneralAllocationSlotLimitExclusive();
            if (limit < 0) return slotAllocator.freeSlotCount() > alreadyDeferred;
            int available = 0;
            for (int slot = slotLayout.firstDynamicSlot(); slot < limit; slot++) {
                if (slotAllocator.isEmpty(slot)) available++;
            }
            return available > alreadyDeferred;
        }

        int firstFreeDynamicSlot() {
            int slot = slotAllocator.firstFreeSlot();
            int limit = nativeCompetitionGeneralAllocationSlotLimitExclusive();
            return slot >= 0 && (limit < 0 || slot < limit) ? slot : -1;
        }

        private NativeCompetitionRoster nativeCompetitionRoster() {
            return NativeCompetitionRoster.from(objectServices.worldSession());
        }

        boolean active() {
            return placement.hasNativeCompetitionStreaming() && nativeCompetitionRoster() != null;
        }

        void enableNativeCompetitionStreaming(NativeCompetitionObjectStreaming streaming) {
            if (nativeCompetitionRoster() == null) {
                throw new IllegalStateException("Native object streaming requires an active explicit roster");
            }
            placement.configureNativeCompetitionStreaming(streaming);
            occupiedFullDeleteWriter = null;
        }

        boolean upfrontActive() {
            return placement.hasNativeCompetitionUpfrontPlacement() && nativeCompetitionRoster() != null;
        }

        void enableNativeCompetitionUpfrontPlacement(int maxXExclusive) {
            if (nativeCompetitionRoster() == null) {
                throw new IllegalStateException("Native upfront placement requires an active explicit roster");
            }
            placement.configureNativeCompetitionUpfrontPlacement(maxXExclusive);
        }

        Object captureNativeCompetitionUpfrontPlacement() {
            return placement.nativeCompetitionUpfrontPlacement().capture();
        }

        void restoreNativeCompetitionUpfrontPlacement(Object snapshot) {
            placement.nativeCompetitionUpfrontPlacement().restore(snapshot);
        }

        void releaseUpfrontPlacementSlots() {
            if (!upfrontActive()) return;
            // reset() clears the entire allocator separately. Editor resync instead
            // replaces only placement owners: retire their SST occupancy before
            // discarding their identities, preserving unrelated dynamic owners.
            for (ObjectInstance instance : activeObjects.values()) {
                if (instance instanceof AbstractObjectInstance aoi) {
                    releaseSlot.accept(objectCallbacks.call(aoi, aoi::getSlotIndex));
                }
            }
        }

        private int nextNativeCompetitionUpfrontSlot(int previousSlot) {
            // CreateNewSprite4 continues the original AllocateObject scan strictly
            // after the last actor; it never restarts at a newly freed earlier slot
            // (sonic3k.asm:37934-37944). No empty probe reserves SST memory.
            for (int slot = previousSlot + 1; slot < slotLayout.lastDynamicSlotExclusive(); slot++) {
                if (slotAllocator.isEmpty(slot)) return slot;
            }
            return -1;
        }

        private boolean loadNativeCompetitionUpfrontSpawn(ObjectSpawn spawn, int slot) {
            return placement.loadNativeCompetitionUpfrontSpawn(spawn,
                    () -> slotAllocator.reserve(slot)
                            && constructNativeCompetitionPlacement(spawn, placement.getCounterForSpawn(spawn), slot));
        }

        boolean initializeUpfrontPlacement() {
            if (!upfrontActive()) return false;
            placement.nativeCompetitionUpfrontPlacement().initialize(slotAllocator::firstFreeSlot,
                    this::loadNativeCompetitionUpfrontSpawn, this::nextNativeCompetitionUpfrontSlot);
            return true;
        }

        boolean isOutsideUpfrontUnloadWindow(int referenceX) {
            return placement.nativeCompetitionUpfrontPlacement().isOutsideUnloadWindow(referenceX);
        }

        int nativeCompetitionGeneralAllocationSlotLimitExclusive() {
            return active()
                    ? placement.nativeCompetitionGeneralAllocationSlotLimitExclusive() : -1;
        }

        Object captureNativeCompetitionStreaming() { return placement.captureNativeCompetitionStreaming(); }
        void restoreNativeCompetitionStreaming(Object snapshot) { placement.restoreNativeCompetitionStreaming(snapshot); }

        void swapNativeCompetitionStreamingSlots() {
            if (!active()) throw new IllegalStateException("Native object streaming is inactive");
            placement.swapNativeCompetitionStreamingSlots();
        }

        void update() {
            NativeCompetitionRoster roster = nativeCompetitionRoster();
            placement.updateNativeCompetitionStreaming(roster.camera(0).getX(), roster.camera(1).getX(),
                    this);
        }

        @Override public boolean load(ObjectSpawn spawn, int counter, int firstSlot, int count) {
            return placement.loadNativeCompetitionSpawn(spawn, counter,
                    () -> createNativeCompetitionPlacement(spawn, counter, firstSlot, count));
        }

        private boolean createNativeCompetitionPlacement(ObjectSpawn spawn, int counter, int firstSlot, int count) {
            if (!placementAdmission.allows(spawn)) return true;
            int selected = -1;
            // Placement-specific AllocateObject_2P scan. SlotAllocator remains the
            // single occupancy authority, including reservations made by other owners.
            for (int slot = firstSlot; slot < firstSlot + count; slot++) {
                if (slotAllocator.reserve(slot)) { selected = slot; break; }
            }
            if (selected < 0) return false;
            return constructNativeCompetitionPlacement(spawn, counter, selected);
        }

        private boolean constructNativeCompetitionPlacement(ObjectSpawn spawn, int counter, int preSlot) {
            ObjectInstance instance = ObjectConstructionContext.with(objectServices, preSlot,
                    () -> registry != null ? objectCallbacks.construct(spawn, () -> registry.create(spawn)) : null);
            if (instance == null) { releaseSlot.accept(preSlot); return false; }
            if (instance instanceof AbstractObjectInstance aoi) {
                objectCallbacks.run(aoi, () -> {
                    aoi.setServices(objectServices);
                    aoi.setSlotIndex(preSlot);
                    if (counter >= 0) aoi.setRespawnStateIndex(counter);
                });
            } else releaseSlot.accept(preSlot);
            // Native ChkLoadObj_2P consults only its respawn byte, never a Java
            // layout identity. An untracked general-pool owner can survive bank
            // eviction and be instantiated again on reentry. Keep both actual SST
            // owners; the older instance now has independent dynamic lifetime.
            ObjectInstance previous = activeObjects.remove(spawn);
            if (previous != null) {
                instanceToSpawn.remove(previous);
                dynamicObjects.add(previous);
            }
            registerActiveObject.accept(spawn, instance);
            invalidateCaches.run();
            return true;
        }

        @Override public void unload(int firstSlot, int count) {
            if (occupiedFullDeleteWriter != null) {
                unloadOccupiedNativeSlots(firstSlot, count);
                return;
            }
            // ObjectsManager_2P_UnloadObjectBlock deletes actual RAM occupants,
            // even when they have moved away from their original placement column.
            List<ObjectInstance> occupants = new ArrayList<>(activeObjects.values());
            occupants.addAll(dynamicObjects);
            occupants.sort(Comparator.comparingInt(o -> o instanceof AbstractObjectInstance a ? a.getSlotIndex() : -1));
            for (ObjectInstance instance : occupants) {
                if (!(instance instanceof AbstractObjectInstance aoi)) continue;
                int slot = objectCallbacks.call(aoi, aoi::getSlotIndex);
                if (slot < firstSlot || slot >= firstSlot + count) continue;
                int respawn = objectCallbacks.call(aoi, aoi::getRespawnStateIndex);
                placement.clearNativeCompetitionRespawnLatch(respawn);
                ObjectSpawn spawn = instanceToSpawn.get(instance);
                objectCallbacks.unloadAndUnregister(instance);
                releaseSlot.accept(slot);
                if (spawn != null) {
                    placement.removeFromActiveForUnload(spawn);
                    removeActiveObject.accept(spawn);
                } else removeDynamicObjectInstance.test(instance);
                invalidateCaches.run();
            }
        }

        private void unloadOccupiedNativeSlots(int firstSlot, int count) {
            int end = Math.addExact(firstSlot, count);
            if (firstSlot < 0 || count < 0 || end > slotLayout.lastProcessSlotExclusive())
                throw new IllegalArgumentException("Invalid native full-delete range");
            // ObjectsManager_2P_UnloadObjectBlock .deleteBlockLoop (s2.asm:33550-33577)
            // reads the current ID at each physical address, skips ID0 entirely,
            // then clears respawn before the full SST clear. Never preclear holes.
            for (int slot = firstSlot; slot < end; slot++) {
                AbstractObjectInstance owner = currentNativeOwner(slot);
                if (owner != null) fullDeleteNativeOwner(slot, owner);
            }
        }

        private AbstractObjectInstance currentNativeOwner(int slot) {
            return ObjectNativeSstOverwrite.currentOwner(activeObjects.values(), dynamicObjects, objectCallbacks, slot);
        }

        private void requireSelectedNativeOwner(int slot, AbstractObjectInstance owner) {
            if (currentNativeOwner(slot) != owner)
                throw new IllegalStateException("Native full-delete owner changed at slot " + slot);
        }

        private void fullDeleteNativeOwner(int slot, AbstractObjectInstance owner) {
            // Keep the selected receiver's router boundary active even when graph
            // retirement unregisters it before onRemoved/onUnload callbacks.
            objectCallbacks.run(owner, () -> {
                requireSelectedNativeOwner(slot, owner);
                int id = owner.getLiveObjectId();
                requireSelectedNativeOwner(slot, owner);
                if (id == 0) return;
                if (id < 0 || id > 0xFF)
                    throw new IllegalStateException("Unknown native full-delete ID at slot " + slot);
                int respawn = owner.getRespawnStateIndex();
                requireSelectedNativeOwner(slot, owner);
                ObjectSpawn spawn = instanceToSpawn.get(owner);
                if (spawn != null && activeObjects.get(spawn) != owner)
                    throw new IllegalStateException("Native full-delete placement owner changed at slot " + slot);
                placement.clearNativeCompetitionRespawnLatch(respawn);
                occupiedFullDeleteWriter.accept(slot);
                requireSelectedNativeOwner(slot, owner);
                if (spawn != null && activeObjects.get(spawn) != owner)
                    throw new IllegalStateException("Native full-delete placement owner changed at slot " + slot);
                boolean detached = false;
                try {
                    ObjectLifetimeOps.clearPreviousManagerSlot(owner);
                    detached = true;
                    releaseSlot.accept(slot);
                    if (spawn != null) {
                        placement.removeFromActiveForUnload(spawn);
                        removeActiveObject.accept(spawn);
                    } else if (!removeDynamicObjectInstance.test(owner)) {
                        throw new IllegalStateException("Native full-delete owner is not registered at slot " + slot);
                    }
                    invalidateCaches.run();
                    owner.onUnload();
                } finally {
                    if (detached) objectCallbacks.unregister(owner);
                }
                // No slot or spawn cleanup follows notification: a callback may
                // already have installed the next physical owner at this address.
            });
        }
    }
}
