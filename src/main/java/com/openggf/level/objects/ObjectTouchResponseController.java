package com.openggf.level.objects;

import com.openggf.sprites.playable.PlayableArchetype;

import com.openggf.game.mutators.PlayerFluidContextAccess;

import com.openggf.camera.Camera;
import com.openggf.game.CollisionModel;
import com.openggf.game.GameStateManager;
import com.openggf.game.rewind.snapshot.ObjectManagerSnapshot.AttractedRingTouchEntry;
import com.openggf.game.rules.GameRules;
import com.openggf.game.rules.ObjectInteractionRules;
import com.openggf.game.rules.PlayerCapabilityRules;
import com.openggf.game.solid.ContactKind;
import com.openggf.game.solid.ObjectSolidExecutionContext;
import com.openggf.game.solid.PlayerSolidContactResult;
import com.openggf.game.solid.PlayerStandingState;
import com.openggf.game.solid.PostContactState;
import com.openggf.game.solid.PreContactState;
import com.openggf.game.solid.SolidCheckpointBatch;
import com.openggf.game.solid.SolidExecutionRegistry;
import com.openggf.graphics.FadeManager;
import com.openggf.graphics.RenderPriority;
import com.openggf.level.rings.LostRingObjectInstance;
import com.openggf.level.rings.RingManagerInternalAccess;
import com.openggf.level.spawn.AbstractPlacementManager;
import com.openggf.physics.ObjectTerrainUtils;
import com.openggf.physics.TerrainCheckResult;
import com.openggf.game.PlayableEntity;
import com.openggf.game.DamageCause;
import com.openggf.game.ShieldType;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.sprites.playable.HostedPlayerBoost;
import com.openggf.sprites.playable.SecondaryAbility;
import com.openggf.sprites.NativePositionOps;
import com.openggf.sprites.playable.Knuckles;
import com.openggf.sprites.playable.SidekickCpuController;
import com.openggf.sprites.NativePositionOps;
import com.openggf.sprites.managers.SpriteManager;
import com.openggf.game.GroundMode;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.logging.Logger;

final class ObjectTouchResponseController {
    private static final Logger LOGGER = Logger.getLogger(ObjectTouchResponseController.class.getName());
    private final ObjectManager objectManager;
    private final ObjectCallbackRouter objectCallbacks;
    private final TouchResponseTable table;
    // Double-buffer pattern: swap buffers instead of allocating new sets each frame
    private final Set<ObjectInstance> bufferA = Collections.newSetFromMap(new IdentityHashMap<>());
    private final Set<ObjectInstance> bufferB = Collections.newSetFromMap(new IdentityHashMap<>());
    private Set<ObjectInstance> overlapping = bufferA;
    private Set<ObjectInstance> building = bufferB;
    // Per-sidekick overlap tracking (each sidekick needs independent edge detection)
    private static class OverlapBufferPair {
        final Set<ObjectInstance> bufferA = Collections.newSetFromMap(new IdentityHashMap<>());
        final Set<ObjectInstance> bufferB = Collections.newSetFromMap(new IdentityHashMap<>());
        Set<ObjectInstance> overlapping = bufferA;
        Set<ObjectInstance> building = bufferB;

        void swap() {
            Set<ObjectInstance> temp = overlapping;
            overlapping = building;
            building = temp;
        }

        void reset() {
            bufferA.clear();
            bufferB.clear();
            overlapping = bufferA;
            building = bufferB;
        }
    }

    private final Map<PlayableEntity, OverlapBufferPair> sidekickOverlaps = new IdentityHashMap<>();
    private final Map<PlayableEntity, Integer> lastSpecialTouchFrame = new IdentityHashMap<>();
    private final TouchResponseDebugState debugState = new TouchResponseDebugState();
    private static final int SHIELD_TOUCH_HALF_SIZE = 0x18;
    private static final int SHIELD_TOUCH_SIZE = SHIELD_TOUCH_HALF_SIZE * 2;
    private static final int SHIELD_REACTION_BOUNCE_BIT = 1 << 3;
    private static final int SHIELD_REACTION_LIGHTNING_BIT = 1 << 5;
    /**
     * ROM Touch_ChkValue lost-ring re-collection gate (s2.asm:85405-85428): a spilled ring
     * is only collected when {@code invulnerable_time < 90}.
     */
    private static final int LOST_RING_INVULNERABLE_THRESHOLD = 90;
    private int currentFrameCounter;
    private boolean instaShieldActive;
    private PlayableEntity currentPlayer;

    ObjectTouchResponseController(ObjectManager objectManager, TouchResponseTable table) {
        this.objectManager = objectManager;
        this.objectCallbacks = objectManager == null ? null : objectManager.objectCallbacks();
        this.table = table;
    }

    void reset() {
        bufferA.clear();
        bufferB.clear();
        overlapping = bufferA;
        building = bufferB;
        sidekickOverlaps.clear();
        lastSpecialTouchFrame.clear();
        currentFrameCounter = 0;
    }

    /** Drops a deleted object from both halves of every overlap buffer. */
    void forgetRemovedObject(ObjectInstance object) {
        bufferA.remove(object);
        bufferB.remove(object);
        for (OverlapBufferPair pair : sidekickOverlaps.values()) {
            pair.bufferA.remove(object);
            pair.bufferB.remove(object);
        }
    }

    /**
     * One live native touch box, as the main player's next touch pass would read it: the object,
     * its ROM-centre box (width/height radii from the game's touch table), the decoded category
     * and the collision property byte (nonzero on a multi-hit boss body).
     */
    record LiveTouchBox(ObjectInstance object, int x, int y, int widthRadius, int heightRadius,
            TouchCategory category, int property) { }

    /**
     * Read-only view of the main player's live touch boxes, with the scan's own admission gates
     * (suspension, contact policy, per-frame skip, actor profile, render bit). Objects whose
     * collision flags are zero (a boss in its post-hit invulnerability, an inactive part) are
     * absent. Nothing is dispatched or recorded.
     */
    List<LiveTouchBox> liveTouchBoxes(PlayableEntity player) {
        List<LiveTouchBox> out = new java.util.ArrayList<>();
        var host = objectManager.services().gameModule();
        boolean requiresObjectRenderBit = host == null || host.getPolicies() == null
                || host.getPolicies().rules().objectInteraction() == null
                || host.getPolicies().rules().objectInteraction().touchScanRequiresObjectRenderBit();
        var policies = com.openggf.game.mutators.NativeObjectPolicyAccess.port(objectManager.services());
        for (ObjectInstance instance : objectManager.getTouchResponseObjects()) {
            if (instance == null || objectCallbacks.call(instance, instance::isDestroyed)) continue;
            if (ObjectDirectionAccess.suspended(objectManager, instance)) continue;
            if (player != null && policies != null && !policies.permitsContact(instance, player)) continue;
            if (objectCallbacks.call(instance, instance::isSkipTouchThisFrame)) continue;
            TouchResponseProvider provider = (TouchResponseProvider) instance;
            TouchResponseProvider.TouchRegion[] regions = objectCallbacks.call(instance, provider::getMultiTouchRegions);
            TouchResponseProfile profile = regions != null
                    ? objectCallbacks.call(instance, () -> provider.getTouchResponseProfile(true))
                    : objectCallbacks.call(instance, provider::getTouchResponseProfile);
            if (!isCandidateForActor(false, profile)) continue;
            if (requiresObjectRenderBit && profile.requiresRenderFlagForTouch()
                    && instance instanceof AbstractObjectInstance aoi
                    && !objectCallbacks.call(instance, aoi::isOnScreenForTouch)) continue;
            int property = objectCallbacks.call(instance, provider::getCollisionProperty) & 0xFF;
            if (regions != null) {
                for (var region : regions) {
                    int flags = region.collisionFlags() & 0xFF;
                    if (flags == 0) continue;
                    out.add(new LiveTouchBox(instance, region.x(), region.y(),
                            table.getWidthRadius(flags & 0x3F), table.getHeightRadius(flags & 0x3F),
                            decodeCategory(flags, profile), property));
                }
                continue;
            }
            int flags = objectCallbacks.call(instance, provider::getCollisionFlags) & 0xFF;
            if (flags == 0) continue;
            out.add(new LiveTouchBox(instance, objectCallbacks.call(instance, instance::getCollisionX),
                    objectCallbacks.call(instance, instance::getCollisionY),
                    table.getWidthRadius(flags & 0x3F), table.getHeightRadius(flags & 0x3F),
                    decodeCategory(flags, profile), property));
        }
        return out;
    }

    boolean hadSpecialTouchThisFrame(PlayableEntity player) {
        return player != null
                && lastSpecialTouchFrame.getOrDefault(player, Integer.MIN_VALUE) == currentFrameCounter;
    }

    /**
     * ROM {@code HyperAttackTouchResponse}: applies the powered full-screen
     * attack to the already-frozen collision-response list.
     */
    void applyPoweredScreenAttack(PlayableEntity player) {
        if (player == null) {
            return;
        }
        var policies = com.openggf.game.mutators.NativeObjectPolicyAccess.port(objectManager.services());
        for (ObjectInstance instance : objectManager.initialCollisionResponseList().playerReadView()) {
            if (ObjectDirectionAccess.suspended(objectManager, instance)) continue;
            if (policies != null && !policies.permitsContact(instance, player)) continue;
            if (instance == null || objectCallbacks.call(instance, instance::isDestroyed)) {
                continue;
            }
            // HyperTouch_ChkValue (sonic3k.asm:21373-21379) reads the render bit
            // set by the completed sprite pass before dispatching any collision type.
            if (instance instanceof AbstractObjectInstance object
                    && !objectCallbacks.call(instance, object::wasVisibleInCompletedSpritePass)) {
                continue;
            }
            if (!(instance instanceof TouchResponseProvider provider)) {
                continue;
            }
            int flags = objectCallbacks.call(instance, provider::getCollisionFlags) & 0xFF;
            if (flags == 0) {
                continue;
            }
            TouchResponseProfile profile =
                    objectCallbacks.call(instance, provider::getTouchResponseProfile);
            TouchCategory category = decodeCategory(flags, profile);
            if (category == TouchCategory.ENEMY) {
                int property = objectCallbacks.call(instance, provider::getCollisionProperty) & 0xFF;
                if (property == 0 && instance instanceof PoweredScreenAttackable attackable) {
                    int slot = instance instanceof AbstractObjectInstance enemy
                            ? objectCallbacks.slotIndex(enemy) : -1;
                    objectCallbacks.run(instance, () -> attackable.onPoweredScreenAttack(player));
                    retainPoweredEnemyExplosionContact(instance, slot, flags);
                }
                continue;
            }
            if (category == TouchCategory.HURT) {
                int reaction = objectCallbacks.call(instance, provider::getShieldReactionFlags);
                if ((reaction & SHIELD_REACTION_BOUNCE_BIT) != 0) {
                    objectCallbacks.run(instance, () -> provider.onShieldDeflect(player));
                }
                continue;
            }
            if (category == TouchCategory.SPECIAL
                    && profile.categoryDecodeMode() == TouchCategoryDecodeMode.S3K_SPECIAL_PROPERTY) {
                if (instance instanceof PoweredScreenAttackSpecial special) {
                    objectCallbacks.run(instance, () -> special.orCollisionProperty(3));
                }
                PlayableEntity nativeP2 = objectManager.services().playerQuery().nativeP2OrNull();
                var coop = com.openggf.game.coop.CoopRoster.from(objectManager.services().worldSession());
                if (nativeP2 != null && (coop == null || coop.slotOf(nativeP2) < 0)) {
                    if (player instanceof Knuckles) {
                        int targetX = objectCallbacks.call(instance, instance::getX);
                        int targetY = objectCallbacks.call(instance, instance::getY);
                        NativePositionOps.writeXPosPreserveSubpixel(nativeP2, targetX);
                        NativePositionOps.writeYPosPreserveSubpixel(nativeP2, targetY);
                    }
                    nativeP2.setAir(true);
                    if (nativeP2 instanceof AbstractPlayableSprite sprite) {
                        sprite.setAnimationId(2);
                    }
                }
            }
        }
    }

    private int listedSstSlot(ObjectInstance instance) {
        return instance instanceof AbstractObjectInstance object && !objectCallbacks.isDestroyed(object)
                ? objectCallbacks.slotIndex(object) : -1;
    }

    private int listedSstCollisionFlags(ObjectInstance instance) {
        return instance instanceof TouchResponseProvider provider
                ? objectCallbacks.call(instance, provider::getCollisionFlags) & 0xFF : 0;
    }

    private void retainKilledEnemySst(ObjectInstance enemy, int slot, int flags) {
        // Touch_EnemyNormal (sonic3k.asm:20981-21006) installs Obj_Explosion over
        // the enemy's SST without clearing collision_flags; loc_1E626 clears them
        // only on the explosion's own dispatch (sonic3k.asm:42226-42237). A later
        // player's Touch_Loop this frame dereferences the listed word and still
        // tests the enemy's byte (sonic3k.asm:20694-20699).
        if (flags != 0 && objectManager.carriesSstWordCollisionListThisFrame()) {
            ObjectManagerInternalAccess.retainPoweredDestroyedEnemySst(objectManager, enemy, slot, flags);
        }
    }

    private void retainPoweredEnemyExplosionContact(ObjectInstance enemy, int slot, int flags) {
        // HyperTouch_DestroyEnemy (sonic3k.asm:21394-21424) keeps collision_flags
        // when it installs Obj_Explosion. The explosion initializer clears it.
        if (slot >= 0 && objectCallbacks.isDestroyed(enemy)
                && objectManager.currentNativeSstOwner(slot) instanceof ExplosionObjectInstance explosion) {
            objectCallbacks.run(explosion, () -> explosion.retainPendingEnemyContact(flags));
            objectManager.initialCollisionResponseList().rebindRetainedAddress(slot, explosion);
        }
    }

    /**
     * Heroes mode: the main double buffer belongs to the leader role. Moves the old leader's
     * overlaps into its own follower entry and the new leader's follower entry into the main
     * buffer, so neither body sees a fresh touch edge for an object it already overlaps.
     */
    void handOverMainRole(PlayableEntity oldLeader, PlayableEntity newLeader) {
        OverlapBufferPair former = new OverlapBufferPair();
        former.overlapping.addAll(overlapping);
        OverlapBufferPair incoming = sidekickOverlaps.remove(newLeader);
        bufferA.clear();
        bufferB.clear();
        overlapping = bufferA;
        building = bufferB;
        if (incoming != null) overlapping.addAll(incoming.overlapping);
        sidekickOverlaps.put(oldLeader, former);
    }

    /**
     * Captures the double-buffer overlap state for rewind. Encodes set
     * content as slot indices (object Java refs change identity on
     * restore). See
     * {@link com.openggf.game.rewind.snapshot.ObjectManagerSnapshot.TouchResponseOverlapState}
     * for the cross-frame-state rationale.
     *
     * <p>The capture is canonical: it records the LOGICAL overlapping and
     * building contents and always reports parity {@code false}. Which
     * physical buffer currently plays which role carries no behaviour --
     * update/updateSidekick only read {@code overlapping} and clear
     * {@code building} before filling it -- but it flips every frame, and an
     * empty sidekick pair (omitted from the capture) is recreated at default
     * parity, so a physical parity bit made equal state compare unequal.
     * Members no longer live in the object manager are omitted for the same
     * reason: their identity can never match a touch candidate again, while
     * their retained slot number would make restore bind whichever object
     * later reuses that slot.
     */
    com.openggf.game.rewind.snapshot.ObjectManagerSnapshot.TouchResponseOverlapState
            captureRewindState() {
        if (overlapping.isEmpty() && building.isEmpty() && sidekickOverlaps.isEmpty()) {
            return com.openggf.game.rewind.snapshot.ObjectManagerSnapshot.TouchResponseOverlapState.empty();
        }
        Set<ObjectInstance> live = liveObjects();
        int[] mainOver = collectSlotIndices(overlapping, live);
        int[] mainBuild = collectSlotIndices(building, live);
        List<com.openggf.game.rewind.snapshot.ObjectManagerSnapshot.SidekickOverlapEntry>
                sidekickEntries = new ArrayList<>(sidekickOverlaps.size());
        for (var entry : sidekickOverlaps.entrySet()) {
            PlayableEntity sk = entry.getKey();
            OverlapBufferPair pair = entry.getValue();
            String code = sk instanceof com.openggf.sprites.Sprite s ? s.getCode() : null;
            if (code == null) continue;
            int[] overlappingSlots = collectSlotIndices(pair.overlapping, live);
            int[] buildingSlots = collectSlotIndices(pair.building, live);
            if (overlappingSlots.length == 0 && buildingSlots.length == 0) {
                continue;
            }
            sidekickEntries.add(
                    new com.openggf.game.rewind.snapshot.ObjectManagerSnapshot.SidekickOverlapEntry(
                            code,
                            overlappingSlots,
                            buildingSlots,
                            false));
        }
        // The identity-keyed map and sets iterate in identity-hash/probe order,
        // which differs after a restore re-inserts the same members. Emit a
        // canonical order so equal overlap state captures equal snapshots.
        sidekickEntries.sort(java.util.Comparator.comparing(
                com.openggf.game.rewind.snapshot.ObjectManagerSnapshot.SidekickOverlapEntry::sidekickCode));
        return new com.openggf.game.rewind.snapshot.ObjectManagerSnapshot.TouchResponseOverlapState(
                mainOver, mainBuild, false, sidekickEntries);
    }

    /**
     * Restores the double-buffer overlap state. Must run AFTER
     * {@code ObjectManager}'s slot/dynamic-object restore so slot lookup
     * resolves to the post-restore live instances.
     */
    void restoreRewindState(
            com.openggf.game.rewind.snapshot.ObjectManagerSnapshot.TouchResponseOverlapState state) {
        bufferA.clear();
        bufferB.clear();
        overlapping = bufferA;
        building = bufferB;
        sidekickOverlaps.clear();
        if (state == null) return;
        populateBuffer(bufferA,
                state.mainParitySwapped() ? state.mainBuildingSlotIndices() : state.mainOverlappingSlotIndices());
        populateBuffer(bufferB,
                state.mainParitySwapped() ? state.mainOverlappingSlotIndices() : state.mainBuildingSlotIndices());
        if (state.mainParitySwapped()) {
            overlapping = bufferB;
            building = bufferA;
        }
        // Resolve sidekick PlayableEntity refs from the injected live SpriteManager.
        com.openggf.sprites.managers.SpriteManager sm = objectManager.services().spriteManager();
        for (var skEntry : state.sidekickEntries()) {
            com.openggf.sprites.Sprite sprite = sm.getSprite(skEntry.sidekickCode());
            if (!(sprite instanceof PlayableEntity pe)) continue;
            OverlapBufferPair pair = new OverlapBufferPair();
            populateBuffer(pair.bufferA,
                    skEntry.paritySwapped() ? skEntry.buildingSlotIndices() : skEntry.overlappingSlotIndices());
            populateBuffer(pair.bufferB,
                    skEntry.paritySwapped() ? skEntry.overlappingSlotIndices() : skEntry.buildingSlotIndices());
            if (skEntry.paritySwapped()) {
                pair.overlapping = pair.bufferB;
                pair.building = pair.bufferA;
            }
            sidekickOverlaps.put(pe, pair);
        }
    }

    private Set<ObjectInstance> liveObjects() {
        Set<ObjectInstance> live = Collections.newSetFromMap(new IdentityHashMap<>());
        if (objectManager != null) {
            live.addAll(objectManager.getActiveObjects());
        }
        return live;
    }

    private int[] collectSlotIndices(Set<ObjectInstance> set, Set<ObjectInstance> live) {
        int[] result = new int[set.size()];
        int n = 0;
        for (ObjectInstance inst : set) {
            // Restore resolves slots through the same active-objects view.
            if (live.contains(inst) && inst instanceof AbstractObjectInstance aoi
                    && objectCallbacks.call(inst, aoi::getSlotIndex) >= 0) {
                result[n++] = objectCallbacks.call(inst, aoi::getSlotIndex);
            }
        }
        int[] slots = n == result.length ? result : Arrays.copyOf(result, n);
        Arrays.sort(slots);
        return slots;
    }

    private void populateBuffer(Set<ObjectInstance> buffer, int[] slotIndices) {
        if (slotIndices == null || slotIndices.length == 0) return;
        // Build a slot -> instance lookup once, since each Set may have
        // multiple slots to resolve.
        Map<Integer, ObjectInstance> bySlot = new java.util.HashMap<>();
        for (ObjectInstance inst : objectManager.getActiveObjects()) {
            if (ObjectDirectionAccess.suspended(objectManager, inst)) continue;
            if (inst instanceof AbstractObjectInstance aoi
                    && objectCallbacks.call(inst, aoi::getSlotIndex) >= 0) {
                bySlot.put(objectCallbacks.call(inst, aoi::getSlotIndex), inst);
            }
        }
        for (int slot : slotIndices) {
            ObjectInstance inst = bySlot.get(slot);
            if (inst != null) {
                buffer.add(inst);
            }
        }
    }

    void update(PlayableEntity player, int frameCounter) {
        update(player, frameCounter, true);
    }

    void update(PlayableEntity player, int frameCounter, boolean usePreUpdateState) {
        updateHuman(player, frameCounter, usePreUpdateState, null);
    }

    void updateHumanPartner(PlayableEntity player, int frameCounter, boolean usePreUpdateState) {
        updateHuman(player, frameCounter, usePreUpdateState,
                sidekickOverlaps.computeIfAbsent(player, ignored -> new OverlapBufferPair()));
    }

    private void updateHuman(PlayableEntity player, int frameCounter, boolean usePreUpdateState,
                             OverlapBufferPair partner) {
        Set<ObjectInstance> previous = partner == null ? overlapping : partner.overlapping;
        Set<ObjectInstance> next = partner == null ? building : partner.building;
        currentFrameCounter = frameCounter;
        if (player == null || objectManager == null || player.getDead() || table == null) {
            previous.clear();
            debugState.clear();
            return;
        }

        if (com.openggf.game.LevelDebugPlacement.bypassesInteractions(player)) {
            previous.clear();
            debugState.clear();
            return;
        }

        // ROM loc_10C7E (sonic3k.asm:22054-22058) and S2/S1 equivalents
        // skip TouchResponse when object_control's bit 7 (or $A0 in S3K) is
        // set — i.e. flight/CATCH_UP_FLIGHT/FLIGHT_AUTO_RECOVERY/super/debug
        // states where the controlling object owns the sprite. Without this
        // gate, balloons and other touch objects fire false positives
        // against a sprite that ROM never collides during these states.
        // See PlayableEntity#isTouchResponseSuppressedByObjectControl() for
        // the cross-game ROM citations.
        if (player.isTouchResponseSuppressedByObjectControl()) {
            previous.clear();
            debugState.clear();
            return;
        }

        int playerX = player.getCentreX() - 8;
        int baseYRadius = Math.max(1, player.getYRadius() - 3);
        // ROM: playerY = y_pos - (y_radius - 3). Do NOT subtract 8 from Y (only X).
        int playerY = player.getCentreY() - baseYRadius;
        int playerHeight = baseYRadius * 2;
        // ASSEMBLY FLAG: fixBugs (docs/s2disasm/s2.asm:27) / FixBugs
        // (docs/s1disasm/sonic.asm:20), both 0 in the shipped ROMs. THE ENGINE
        // IMPLEMENTS THE SHIPPED (UN-FIXED) BRANCH: TouchResponse (s2.asm:85174)
        // and Touch_Boss (s2.asm:85327) test the mapping frame
        // (`cmpi.b #$4D,mapping_frame(a0)`; S1 uses fr_Duck = $39), so the
        // 12px-down / 20px-tall box applies on exactly one frame of the duck
        // animation, and never to Tails or Super Sonic whose duck frames are $5B
        // and $C1. With fixBugs = 1 the test would be the animation id
        // (AniIDSonAni_Duck) and the smaller box would cover the whole duck for
        // every character. S3K removed the adjustment outright
        // (sonic3k.asm:20685-20686). See ObjectInteractionRules#duckTouchBoxMappingFrame.
        ObjectInteractionRules duckRulesMain = objectInteractionRulesOrNull(player);
        boolean crouching = duckRulesMain != null
                && duckRulesMain.isDuckTouchBoxMappingFrame(player.getMappingFrame());
        if (crouching) {
            playerY += ObjectInteractionRules.DUCK_TOUCH_BOX_TOP_SHIFT;
            playerHeight = ObjectInteractionRules.DUCK_TOUCH_BOX_HEIGHT;
        }
        // ROM (sonic3k.asm:20656-20676): Insta-shield expands hitbox to 48x48
        instaShieldActive = false;
        currentPlayer = player;
        int playerWidth = 0x10; // Normal width
        PlayerCapabilityRules capabilityRules = playerCapabilityRulesOrNull(player);
        // TouchResponse (sonic3k.asm:20650-20667) requires Sonic and checks
        // Status_Invincible before the Insta-Shield attack flag. Both branches
        // of Sonic_Transform set that bit with a zero timer
        // (sonic3k.asm:23530-23546).
        if (capabilityRules != null && capabilityRules.instaShieldEnabled()
                && player instanceof AbstractPlayableSprite abilitySprite
                && abilitySprite.getSecondaryAbility() == SecondaryAbility.INSTA_SHIELD
                && player.getDoubleJumpFlag() == 1
                && player.getShieldType() == null
                && player.getInvincibleFrames() == 0
                && !player.isSuperSonic()) {
            instaShieldActive = true;
            playerX = player.getCentreX() - 0x18;
            playerY = player.getCentreY() - 0x18;
            playerHeight = 0x30;
            playerWidth = 0x30;
        }
        debugState.setPlayer(playerX, playerY, playerHeight, baseYRadius, crouching);
        debugState.clear();

        // Double-buffer pattern:
        // - 'overlapping' contains last frame's overlapping objects
        // - 'building' will be populated with this frame's overlapping objects
        // Clear building to prepare for this frame's data
        next.clear();

        processCollisionLoop(player, playerX, playerY, playerHeight, playerWidth,
                next, previous, false, usePreUpdateState);

        if (partner != null) partner.swap();
        else {
            overlapping = next;
            building = previous;
        }
        instaShieldActive = false;
        currentPlayer = null;
    }

    /**
     * Touch response check for the CPU sidekick (Tails).
     * Uses separate overlap tracking from the main player.
     * ROM: In 1P mode, CPU Tails interacts with objects but doesn't scatter
     * rings when hurt and can never die from enemy contact.
     */
    void updateSidekick(PlayableEntity sidekick, int frameCounter) {
        updateSidekick(sidekick, frameCounter, true);
    }

    void updateSidekick(PlayableEntity sidekick, int frameCounter, boolean usePreUpdateState) {
        currentPlayer = null; // Sidekick doesn't get insta-shield
        currentFrameCounter = frameCounter;
        if (sidekick == null || objectManager == null || sidekick.getDead() || table == null) {
            return;
        }
        OverlapBufferPair buffers = sidekickOverlaps.computeIfAbsent(sidekick, k -> new OverlapBufferPair());

        if (sidekick.isDebugMode()) {
            buffers.overlapping.clear();
            debugState.clear();
            return;
        }

        // ROM Tails_Display (sonic3k.asm:26318-26321) and S2/S1 equivalents
        // skip TouchResponse when object_control's bit 7 (or $A0 in S3K) is
        // set. For S3K this is critical for Tails_CPU_routine 2/4
        // (Tails_Catch_Up_Flying / Tails_FlySwim_Unknown) which ROM enters
        // with object_control=$81 (sonic3k.asm:26551, 26582) — both
        // routines run from Tails_CPU_Control, NOT from Tails_Display, so
        // ROM never reaches the TouchResponse call in those states. Engine
        // must mirror the skip to avoid balloon/spike/etc. false-positive
        // collisions during catch-up flight.
        if (sidekick.isTouchResponseSuppressedByObjectControl()) {
            buffers.overlapping.clear();
            debugState.clear();
            return;
        }

        int playerX = sidekick.getCentreX() - 8;
        int baseYRadius = Math.max(1, sidekick.getYRadius() - 3);
        int playerY = sidekick.getCentreY() - baseYRadius;
        int playerHeight = baseYRadius * 2;
        // ASSEMBLY FLAG: fixBugs / FixBugs, 0 in the shipped ROMs. Same shipped
        // mapping-frame test as the main-player path above; because it is a frame
        // compare rather than an animation-id compare, it structurally never fires
        // for Tails (TailsAni_Duck uses frame $5B, s2.asm:41575) even though the
        // ROM runs the identical instruction for whichever object is in a0. With
        // fixBugs = 1 (`cmpi.b #AniIDSonAni_Duck,anim(a0)`) the sidekick's duck
        // WOULD shrink the box. Kept as the shared predicate so the behaviour
        // follows the ROM data rather than a per-character carve-out.
        ObjectInteractionRules duckRules = objectInteractionRulesOrNull(sidekick);
        boolean crouching = duckRules != null
                && duckRules.isDuckTouchBoxMappingFrame(sidekick.getMappingFrame());
        if (crouching) {
            playerY += ObjectInteractionRules.DUCK_TOUCH_BOX_TOP_SHIFT;
            playerHeight = ObjectInteractionRules.DUCK_TOUCH_BOX_HEIGHT;
        }
        debugState.setPlayer(playerX, playerY, playerHeight, baseYRadius, crouching);
        debugState.clear();

        buffers.building.clear();

        var roster = com.openggf.game.competition.NativeCompetitionRoster.from(objectManager.services().worldSession());
        boolean nativeHuman = sidekick instanceof AbstractPlayableSprite sprite
                && roster != null && roster.slotOf(sprite) == 1;
        processCollisionLoop(sidekick, playerX, playerY, playerHeight, 0x10,
                buffers.building, buffers.overlapping, !nativeHuman, usePreUpdateState);

        buffers.swap();
    }

    /**
     * Shared collision loop for both main player and sidekick touch responses.
     * Iterates active objects, checks touch regions and overlap, dispatches to the
     * appropriate response handler. Behavioral differences are parameterized:
     * - Both actors record debug hits when the trace/debug overlay enables it
     * - Sidekick: uses Hurt_Sidekick handling
     * - Both players exit after the first overlapping object; the ROM's handler
     *   returns from ReactToItem after processing one touch response.
     *
     * @param player         the playable entity to check collisions for
     * @param playerX        hitbox left edge (centreX - 8, or insta-shield adjusted)
     * @param playerY        hitbox top edge (centreY - yRadius adjusted)
     * @param playerHeight   hitbox height
     * @param playerWidth    hitbox width (0x10 normal, 0x30 insta-shield)
     * @param buildingSet    the set being populated with this frame's overlapping objects
     * @param overlappingSet last frame's overlapping objects (for edge-trigger detection)
     * @param isSidekick     true for sidekick (no break-on-hit, sidekick response handler)
     */
    private void processCollisionLoop(PlayableEntity player,
            int playerX, int playerY, int playerHeight, int playerWidth,
            Set<ObjectInstance> buildingSet, Set<ObjectInstance> overlappingSet,
            boolean isSidekick, boolean usePreUpdateState) {
        boolean usePreviousCollisionResponseList =
                usePreUpdateState && objectManager.touchUsesPreviousCollisionResponseList();
        var rings = usePreviousCollisionResponseList
                ? objectManager.retainedAttractedRingTouchEntries()
                : List.<AttractedRingTouchEntry>of();
        // Keep the original positions of suspended entries for the merge. The
        // ordinary loop below still skips their contact.
        Collection<ObjectInstance> touchObjects = rings.isEmpty()
                ? objectManager.getTouchResponseObjects()
                : objectManager.initialCollisionResponseList().playerReadView();
        java.util.function.IntPredicate touchRing = rings.isEmpty() ? null
                : slot -> player instanceof AbstractPlayableSprite sprite
                    && RingManagerInternalAccess.touchRetainedAttractedRing(
                            objectManager.services().ringManager(), slot, sprite,
                            playerX, playerY, playerHeight, playerWidth,
                            lostRingCollectionInvulnerableFrames(sprite, isSidekick));
        int ringIndex = 0;
        int precedingObjects = 0;

        var host = objectManager.services().gameModule();
        // Preserve existing fixture/default and list-driven behavior when no host is bound.
        boolean requiresObjectRenderBit = host == null || host.getPolicies() == null
                || host.getPolicies().rules().objectInteraction() == null
                || host.getPolicies().rules().objectInteraction().touchScanRequiresObjectRenderBit();
        var policies = com.openggf.game.mutators.NativeObjectPolicyAccess.port(objectManager.services());
        for (ObjectInstance instance : touchObjects) {
            while (ringIndex < rings.size() && rings.get(ringIndex).precedingObjects() == precedingObjects) {
                if (touchRing.test(rings.get(ringIndex++).slot())) return;
            }
            precedingObjects++;
            if (ObjectDirectionAccess.suspended(objectManager, instance)) continue;
            if (policies != null && !policies.permitsContact(instance, player)) continue;
            TouchResponseProvider provider = (TouchResponseProvider) instance;
            if (objectCallbacks.test(instance, ObjectInstance::isSkipTouchThisFrame)) {
                continue;
            }

            // Multi-region providers (e.g., spiked pole helix) check each region independently
            TouchResponseProvider.TouchRegion[] regions = objectCallbacks.read(
                    instance, provider, TouchResponseProvider::getMultiTouchRegions);
            TouchResponseProfile touchProfile = regions != null
                    ? objectCallbacks.read(instance, provider, p -> p.getTouchResponseProfile(true))
                    : objectCallbacks.read(instance, provider, TouchResponseProvider::getTouchResponseProfile);
            if (!isCandidateForActor(isSidekick, touchProfile)) {
                continue;
            }

            // Host-wide scan policy precedes any object-local opt-out. A profile
            // cannot re-enable a gate absent from the host ROM's touch scan.
            // Previous collision-response-list admission remains its own mechanism.
            if (!usePreviousCollisionResponseList
                    && requiresObjectRenderBit
                    && touchProfile.requiresRenderFlagForTouch()
                    && instance instanceof AbstractObjectInstance aoi
                    && !objectCallbacks.test(aoi, AbstractObjectInstance::isOnScreenForTouch)) {
                continue;
            }
            if (regions != null) {
                boolean hit = processMultiRegionTouch(player, playerX, playerY, playerHeight,
                        instance, provider, touchProfile, regions, playerWidth,
                        buildingSet, overlappingSet, isSidekick);
                if (hit) {
                    return;
                }
                continue;
            }
            int flags;
            if (usePreUpdateState && !usePreviousCollisionResponseList) {
                int preFlags = objectCallbacks.readInt(instance, instance, ObjectInstance::getPreUpdateCollisionFlags);
                flags = (preFlags >= 0) ? preFlags
                        : objectCallbacks.readInt(instance, provider, TouchResponseProvider::getCollisionFlags);
            } else {
                flags = objectCallbacks.readInt(instance, provider, TouchResponseProvider::getCollisionFlags);
            }
            if (flags == 0) {
                continue; // Skip collision for objects with no collision flags
            }
            // Touch_Width (sonic3k.asm:20710-20715) and
            // ShieldTouch_Width (sonic3k.asm:21281-21289) replace the entire width input, even on a miss.
            objectManager.publishSineCosineInputFraction(0);
            int sizeIndex = flags & 0x3F;
            int width = instance instanceof com.openggf.level.objects.creation.CreationInstance sprite
                    ? sprite.touchWidth() : table.getWidthRadius(sizeIndex);
            int height = instance instanceof com.openggf.level.objects.creation.CreationInstance sprite
                    ? sprite.touchHeight() : table.getHeightRadius(sizeIndex);
            TouchCategory category = decodeCategory(flags, touchProfile);

            // ROM parity: ReactToItem/TouchResponse runs in the player slot
            // before dynamic objects update. S3K's previous collision-response
            // list stores object RAM pointers, but those pointers still hold
            // frame-start x/y at this phase.
            // Obj37's engine projection is already the preceding pass's
            // published state here; its generic pre-update cache is one pass
            // older than the live SST pointer consumed by Touch_Loop.
            boolean useCurrentTouchState = usesCurrentTouchState(instance)
                    || (usePreviousCollisionResponseList
                    && instance instanceof LostRingObjectInstance);
            boolean useFrameStartSnapshot = usePreUpdateState && !useCurrentTouchState;
            int objX = objectCallbacks.readInt(instance, instance,
                    useFrameStartSnapshot ? ObjectInstance::getPreUpdateCollisionX : ObjectInstance::getCollisionX);
            int objY = objectCallbacks.readInt(instance, instance,
                    useFrameStartSnapshot ? ObjectInstance::getPreUpdateCollisionY : ObjectInstance::getCollisionY);
            if (category == TouchCategory.HURT
                    && tryShieldDeflect(player, instance, provider, touchProfile,
                            objX, objY, width, height)) {
                continue;
            }
            boolean overlap = isOverlapping(playerX, playerY, playerHeight, objX, objY, width, height, playerWidth);
            int slotIndex = instance instanceof AbstractObjectInstance aoi
                    ? objectCallbacks.slotIndex(aoi)
                    : -1;
            if (debugState.isEnabled()) {
                debugState.addHit(
                        new TouchResponseDebugHit(slotIndex,
                                objectCallbacks.read(instance, instance, ObjectInstance::getSpawn), objX, objY, flags, sizeIndex,
                                 width, height, category, overlap,
                                instance instanceof AbstractObjectInstance aoi
                                        ? objectCallbacks.read(instance, aoi, AbstractObjectInstance::traceDebugDetails) : ""));
            }
            if (!overlap) {
                continue;
            }
            if (instance instanceof LostRingObjectInstance
                    && !com.openggf.game.mutators.LevelMutatorPolicyAccess.ringsAllowed(objectManager.services())) continue;
            buildingSet.add(instance);
            if (category == TouchCategory.HURT) {
                // S3K TouchResponse temporarily sets Status_Invincible during
                // the Insta-Shield 48x48 pass, so Touch_ChkHurt returns before
                // Touch_ChkHurt_Bounce_Projectile clears collision_flags
                // (sonic3k.asm:20656-20676, 21039-21083).
                if (instaShieldActive && player == currentPlayer) {
                    return;
                }
            }

            // loc_206950 (r8/player_object_collide.asm:85-93) sends $40 to the layer check.
            // An object with raw type $C0 can also decode to SPECIAL for dispatch.
            if (category == TouchCategory.SPECIAL && (flags & 0xC0) == 0x40
                    && !stageAdmitsSpecialTouch(player, instance)) {
                buildingSet.remove(instance);
                return;
            }

            // Type-keyed lost-ring collectible: ROM Touch_ChkValue ring branch
            // (docs/s2disasm/s2.asm:85196-85219). Evaluated EVERY frame on overlap
            // (NOT edge-triggered) so the ring collects the frame invulnerable_time
            // drops below 90 while the player is still continuously overlapping.
            // Keyed on the LostRingObjectInstance marker, NOT the 0x47 byte shape -
            // so other SPECIAL objects sharing $47 (e.g. S1 placed rings) keep their
            // own listener path. ROM tests MainCharacter+invulnerable_time in
            // ordinary play, but the actual actor in competition, then stores
            // the touching player in parent(a1) (Touch_ChkValue, s2.asm:85413-85436).
            // CollectRing_Tails falls through to the 1P shared counter/sound path
            // outside two-player mode (docs/s2disasm/s2.asm:85201-85219,
            // 25023-25075). This is now the sole lost-ring collection path - the
            // legacy RingManager scan is gone.
            if (instance instanceof LostRingObjectInstance lostRing && lostRing.isLostRingCollectible()) {
                if (player instanceof AbstractPlayableSprite aps) {
                    int invuln = lostRingCollectionInvulnerableFrames(aps, isSidekick);
                    if (invuln < LOST_RING_INVULNERABLE_THRESHOLD && !lostRing.isCollected()) {
                        lostRing.markCollected(currentFrameCounter, player);
                    }
                }
                return; // ROM: rts — first overlapping object ends the loop (both paths).
            }
            // ROM touch checks run every frame for BOSS/HURT/ENEMY. SPECIAL
            // (collision_flags 0x40-0x7F) objects in ROM are run every
            // frame too, but the object itself typically transitions to a
            // 'touched' routine on first contact and ignores subsequent
            // overlaps — so engine still edge-triggers SPECIAL callbacks
            // to keep tests asserting that the object only responds once
            // per overlap.
            //
            // ENEMY must be continuous so a ROM Touch_Enemy/Touch_KillEnemy
            // path fires when the player transitions from non-attacking to
            // attacking while still overlapping the badnik. E.g. S2 MCZ
            // Crawlton at trace frame 825: Sonic stood in overlap (Hurt
            // path gated by invulnerable_time → Touch_NoHurt), then
            // initiated Spindash. ROM `Touch_Enemy` re-checks anim each
            // frame; once it sees AniIDSonAni_Spindash it calls
            // Touch_KillEnemy and applies the -$100 side-bounce
            // (s2.asm:84807-84890). Without continuous re-check the
            // badnik stays alive and Sonic's y_vel stays at 0, diverging
            // from ROM.
            //
            // ROM citations: s2.asm:84502-84890 (`TouchResponse`,
            // `Touch_Loop`, `Touch_Enemy`, `Touch_KillEnemy`); same
            // every-frame loop in S1 (`docs/s1disasm/_incObj/sub ReactToItem.asm`)
            // and S3K (`docs/skdisasm/sonic3k.asm` `Collision_response_list`
            // dispatcher).
            boolean shouldTrigger = category == TouchCategory.BOSS
                    || category == TouchCategory.HURT
                    || category == TouchCategory.ENEMY
                    || touchProfile.continuousCallbacks()
                    || !overlappingSet.contains(instance);
            if (shouldTrigger) {
                TouchResponseResult result = new TouchResponseResult(
                        sizeIndex, width, height, category, touchProfile.shieldReactionFlags());
                TouchResponseListener listener = instance instanceof TouchResponseListener casted ? casted : null;
                if (isSidekick) {
                    handleTouchResponseSidekick(player, instance, listener, result, touchProfile, objY);
                } else {
                    handleTouchResponse(player, instance, listener, result, touchProfile, objY);
                }
            }
            // ROM parity: ReactToItem ALWAYS exits after the first overlapping
            // object, regardless of category, player slot, or whether a response
            // was triggered. The ROM's handler returns via rts which exits the
            // entire ReactToItem subroutine.
            //
            // This break is also what implements S1's FixBugs = 0 branch at
            // React_ChkHurt (docs/s1disasm/_incObj/"Sonic ReactToItem.asm":341-350).
            // S1 assembles with FixBugs = 0 (docs/s1disasm/sonic.asm:20) and the
            // traces record shipped-ROM behaviour, so the shipped branch is the
            // accurate one: when the player is invincible or still flashing, the
            // damaging object's handler does `moveq #-1,d0 / rts`, which returns
            // from ReactToItem ENTIRELY, so objects later in the RAM scan are never
            // examined that frame. That is the "can't pick up lost rings while
            // standing on Marble Zone lava" bug, and it is exactly this break: the
            // engine has already added the object to buildingSet and dispatched (or
            // suppressed) its response, and then stops scanning. Assembling with
            // FixBugs = 1 would instead `bra.w React_CheckNext` and keep walking the
            // RAM scan, so a lost ring behind the lava would still be collected.
            // Not a per-game divergence: S2's Touch_NoHurt (docs/s2disasm/s2.asm:
            // 85455-85457) and S3K's Touch_ChkHurt_Return
            // (docs/skdisasm/sonic3k.asm:21052-21054) both do the same
            // `moveq #-1,d0 / rts`, so all three games abandon the touch loop on a
            // suppressed damaging contact and no rules record is warranted.
            return;
        }
        while (ringIndex < rings.size()) {
            if (touchRing.test(rings.get(ringIndex++).slot())) return;
        }
    }

    private int lostRingCollectionInvulnerableFrames(AbstractPlayableSprite toucher, boolean isSidekick) {
        if (isSidekick) {
            PlayableEntity mainPlayer = objectManager.services().playerQuery().mainPlayerOrNull();
            if (mainPlayer instanceof AbstractPlayableSprite mainPlayable) {
                return mainPlayable.getInvulnerableFrames();
            }
        }
        return toucher.getInvulnerableFrames(); // AbstractPlayableSprite.java:2117
    }

    private boolean usesCurrentTouchState(ObjectInstance instance) {
        return objectCallbacks.test(instance, ObjectInstance::usesCurrentTouchResponseState);
    }

    /**
     * Unified multi-region touch check for both player and sidekick.
     * Regions are checked in order using their own collision flags. The first
     * ordinary overlap consumes the scan. Native supplemental hurt checks
     * return to the next region.
     */
    private boolean processMultiRegionTouch(PlayableEntity player,
            int playerX, int playerY, int playerHeight,
            ObjectInstance instance, TouchResponseProvider provider, TouchResponseProfile profile,
            TouchResponseProvider.TouchRegion[] regions, int playerWidth,
            Set<ObjectInstance> buildingSet, Set<ObjectInstance> overlappingSet,
            boolean isSidekick) {
        if (!isCandidateForActor(isSidekick, profile)) {
            return false;
        }
        // Touch_Boss is the multi-sprite path. KiS2 retains its shipped $4D
        // mapping test here although TouchResponse changes to Knuckles' $9C.
        // fixBugs=0 tests mapping_frame; the fixed branch would test anim.
        ObjectInteractionRules rules = objectInteractionRulesOrNull(player);
        if (!instaShieldActive && rules != null
                && rules.bossDuckTouchBoxMappingFrame() != rules.duckTouchBoxMappingFrame()) {
            int baseYRadius = Math.max(1, player.getYRadius() - 3);
            playerY = player.getCentreY() - baseYRadius;
            playerHeight = baseYRadius * 2;
            if (rules.isBossDuckTouchBoxMappingFrame(player.getMappingFrame())) {
                playerY += ObjectInteractionRules.DUCK_TOUCH_BOX_TOP_SHIFT;
                playerHeight = ObjectInteractionRules.DUCK_TOUCH_BOX_HEIGHT;
            }
        }
        for (TouchResponseProvider.TouchRegion region : regions) {
            int flags = region.collisionFlags();
            if (flags == 0) {
                continue;
            }
            // Touch_Width (sonic3k.asm:20710-20715) and
            // ShieldTouch_Width (sonic3k.asm:21281-21289) replace the entire width input, even on a miss.
            objectManager.publishSineCosineInputFraction(0);
            int sizeIndex = flags & 0x3F;
            int width = table.getWidthRadius(sizeIndex);
            int height = table.getHeightRadius(sizeIndex);
            TouchCategory category = decodeCategory(flags, profile);

            boolean overlap = isOverlapping(playerX, playerY, playerHeight,
                    region.x(), region.y(), width, height, playerWidth);
            if (debugState.isEnabled()) {
                int slotIndex = instance instanceof AbstractObjectInstance aoi
                        ? objectCallbacks.slotIndex(aoi)
                        : -1;
                debugState.addHit(
                        new TouchResponseDebugHit(slotIndex,
                                objectCallbacks.read(instance, instance, ObjectInstance::getSpawn), region.x(), region.y(),
                                 flags, sizeIndex, width, height, category, overlap,
                                instance instanceof AbstractObjectInstance aoi
                                        ? objectCallbacks.read(instance, aoi, AbstractObjectInstance::traceDebugDetails) : ""));
            }
            if (!overlap) {
                continue;
            }

            buildingSet.add(instance);
            // S3K's Insta-Shield pass temporarily sets Status_Invincible before
            // scanning the 48x48 box. Touch_ChkHurt therefore returns without
            // damaging Sonic, and TouchResponse exits without a second normal-
            // sized pass (sonic3k.asm:20656-20676, 21039-21083). Preserve that
            // control flow for child-region composites as well as ordinary
            // single-region objects.
            if (category == TouchCategory.HURT
                    && instaShieldActive
                    && player == currentPlayer) {
                return true;
            }
            // ROM: HURT is continuous (same as BOSS) — see processCollisionLoop comment
            boolean shouldTrigger = category == TouchCategory.BOSS
                    || category == TouchCategory.HURT
                    || category == TouchCategory.ENEMY
                    || profile.continuousCallbacks()
                    || !overlappingSet.contains(instance);
            if (shouldTrigger) {
                // Pass region.x() so applyHurt uses the matched spike's X for bounce direction,
                // matching ROM HurtSonic.checkDirection: cmp.w obX(a2),d0 where a2 = child slot
                // (docs/s1disasm/_incObj/Sonic ReactToItem.asm:402-405).
                TouchResponseResult result = new TouchResponseResult(
                        sizeIndex, width, height, category, region.shieldReactionFlags(), region.x());
                TouchResponseListener listener = instance instanceof TouchResponseListener casted ? casted : null;
                if (isSidekick) {
                    handleTouchResponseSidekick(player, instance, listener, result, profile, region.y());
                } else {
                    handleTouchResponse(player, instance, listener, result, profile, region.y());
                }
            }
            if (category == TouchCategory.HURT && instance instanceof SupplementalHurtTouchRegions) {
                continue;
            }
            // ROM parity: the ordinary region scan exits on first overlap, even
            // when the response is edge-trigger suppressed. Match the
            // single-region break-on-first-overlap behaviour.
            //
            // Same FixBugs = 0 branch as the single-region path — see the long
            // note at the corresponding `break` in processCollisionLoop
            // (React_ChkHurt, docs/s1disasm/_incObj/"Sonic ReactToItem.asm":341-350;
            // shipped `moveq #-1,d0 / rts` versus the FixBugs = 1
            // `bra.w React_CheckNext`).
            return true;
        }
        return false; // No region overlapped
    }

    private boolean isCandidateForActor(boolean isSidekick, TouchResponseProfile profile) {
        return !isSidekick
                || profile == null
                || profile.actorContextPolicy() != TouchActorContextPolicy.MAIN_ONLY;
    }

    private boolean tryShieldDeflect(PlayableEntity player, ObjectInstance instance,
            TouchResponseProvider provider, TouchResponseProfile profile,
            int objectX, int objectY, int objectWidth, int objectHeight) {
        if (player == null || !canDeflectShieldReactiveProjectile(player)) {
            return false;
        }
        if (profile.shieldDeflectCapability() != TouchShieldDeflectCapability.SHIELD_DEFLECT
                || (profile.shieldReactionFlags() & SHIELD_REACTION_BOUNCE_BIT) == 0) {
            return false;
        }

        int shieldLeft = player.getCentreX() - SHIELD_TOUCH_HALF_SIZE;
        int shieldTop = player.getCentreY() - SHIELD_TOUCH_HALF_SIZE;
        boolean overlap = isRectOverlapping(shieldLeft, shieldTop, SHIELD_TOUCH_SIZE, SHIELD_TOUCH_SIZE,
                objectX, objectY, objectWidth, objectHeight);
        if (!overlap) {
            return false;
        }
        boolean deflected = objectCallbacks.call(instance, () -> provider.onShieldDeflect(player));
        var policies = com.openggf.game.mutators.NativeObjectPolicyAccess.port(objectManager.services());
        if (deflected && policies != null) policies.projectileImpact(instance, player);
        return deflected;
    }

    private boolean canDeflectShieldReactiveProjectile(PlayableEntity player) {
        if (player.hasShield()) {
            return true;
        }
        return false;
    }

    /**
     * ROM: In 1P mode, CPU Tails interacts with objects but hurt handling differs:
     * - Can destroy badniks while rolling/invincible (same as Sonic)
     * - Gets knocked back when hurt but does NOT scatter rings or die
     * - Special category objects still interact normally
     */
    private void handleTouchResponseSidekick(PlayableEntity sidekick, ObjectInstance instance,
            TouchResponseListener listener, TouchResponseResult result, TouchResponseProfile profile,
            int resolvedTouchY) {
        if (sidekick == null) {
            return;
        }
        if (profile != null && profile.actorContextPolicy() == TouchActorContextPolicy.MAIN_ONLY) {
            return;
        }
        if (listener != null) {
            objectCallbacks.run(instance,
                    () -> listener.onTouchResponse(sidekick, result, currentFrameCounter));
        }
        com.openggf.level.objects.mod.ModTouchPolicy modPolicy =
                instance instanceof com.openggf.level.objects.mod.ModTouchPolicy casted ? casted : null;
        com.openggf.level.objects.mod.TouchContact modContact = null;
        if (modPolicy != null) {
            modContact = buildModTouchContact(sidekick, instance, result, resolvedTouchY, true);
            if (dispatchModTouchPolicyPreNative(modPolicy, modContact, sidekick, instance, result, profile, true)) {
                return;
            }
        }
        if (result.category() == TouchCategory.SPECIAL
                && profile.enablesPostSpecialTouchAirborneSideVelocityPreservation()) {
            lastSpecialTouchFrame.put(sidekick, currentFrameCounter);
        }

        switch (result.category()) {
            case HURT -> applySidekickHurt(sidekick, instance, result);
            case ENEMY -> {
                if (isPlayerAttacking(sidekick, instance, result, resolvedTouchY)) {
                    // ROM: Touch_Enemy_Part2 checks collision_property BEFORE decrementing HP.
                    int hpBeforeHit = 0;
                    if (instance instanceof TouchResponseProvider provider2) {
                        hpBeforeHit = objectCallbacks.call(
                                instance, provider2::getCollisionProperty);
                    }
                    // Touch_EnemyNormal (sonic3k.asm:20981-21026) rewrites the
                    // slot to Obj_Explosion WITHOUT clearing collision_flags.
                    // A later player can still touch it until loc_1E626
                    // (sonic3k.asm:42226-42243) initializes the explosion.
                    // This Java retired-owner guard only gates attack/bounce;
                    // it does not exclude the object from the later hurt pass.
                    boolean wasAlreadyDestroyed = instance instanceof AbstractObjectInstance preAoi
                            && preAoi.isDestroyed();
                    int killedSlot = listedSstSlot(instance);
                    int killedFlags = listedSstCollisionFlags(instance);
                    if (instance instanceof TouchResponseAttackable attackable) {
                        objectCallbacks.run(instance,
                                () -> attackable.onPlayerAttack(sidekick, result));
                    }
                    retainKilledEnemySst(instance, killedSlot, killedFlags);
                    // ROM byte zero-test gate, not signed compare (see player path
                    // above): S2 s2.asm:85282-85290 Touch_Enemy_Part2 tst.b
                    // collision_property/beq; S1 React_Enemy tst.b obColProp/beq;
                    // S3K sonic3k.asm:20947-20958 tst.b boss_hitcount2/beq. A NONZERO
                    // byte (incl. 0xFF/-1 always-bounce) negates both velocities.
                    if ((hpBeforeHit & 0xFF) != 0) {
                        // S3K boss-hit path also negates ground_vel; S1 also halves.
                        applyBossBounce(sidekick, profile);
                    } else if (!wasAlreadyDestroyed) {
                        // Touch_EnemyNormal bounce: fires when this player's pass kills
                        // the instance. Objects that handle their own bounce (like Crawl
                        // shield mode) without self-destructing are excluded.
                        boolean isNowDestroyed = instance instanceof AbstractObjectInstance postAoi
                                && postAoi.isDestroyed();
                        if (isNowDestroyed) {
                            applyEnemyBounce(sidekick, resolvedTouchY);
                        }
                    }
                } else {
                    applySidekickHurt(sidekick, instance, result);
                }
            }
            case SPECIAL -> {
                // Listener handles object-specific logic.
            }
            case BOSS -> {
                if (isPlayerAttacking(sidekick, instance, result, resolvedTouchY)) {
                    if (instance instanceof TouchResponseAttackable attackable) {
                        objectCallbacks.run(instance,
                                () -> attackable.onPlayerAttack(sidekick, result));
                    }
                    applyBossBounce(sidekick, profile);
                } else {
                    applySidekickHurt(sidekick, instance, result);
                }
            }
        }
        if (modPolicy != null) {
            dispatchModTouchPolicyPostNative(modPolicy, modContact, sidekick, instance, result, resolvedTouchY, true);
        }
    }

    /**
     * ROM: Hurt_Sidekick in 1P mode - just knockback, no ring scatter, no death.
     * From s2.asm HurtCharacter: in 1P mode, branches directly to Hurt_Sidekick
     * which applies hurt animation without checking rings.
     */
    private void applySidekickHurt(PlayableEntity sidekick, ObjectInstance instance,
            TouchResponseResult result) {
        int sourceX = (result != null && result.hasRegionX())
                ? result.regionX()
                : instance != null
                        ? objectCallbacks.call(instance, instance::getCollisionX)
                        : sidekick.getCentreX();
        // HurtCharacter's common tail loc_10320 (sonic3k.asm:21143-21146) always publishes $1A.
        // Where the ROM appears to keep the prior byte it is the solid
        // push-release tail erasing it later in the same frame, which
        // ObjectSolidContactController owns; the touch path has no say in it.
        sidekick.applyHurt(sourceX);
    }

    private static boolean isOverlapping(int playerX, int playerY, int playerHeight,
            int objectX, int objectY, int objectWidth, int objectHeight, int playerWidth) {
        return overlapsWordAxis(playerX, playerWidth, objectX, objectWidth)
                && overlapsWordAxis(playerY, playerHeight, objectY, objectHeight);
    }

    private static boolean overlapsWordAxis(int playerEdge, int playerSize, int objectCentre, int objectRadius) {
        // Touch_CheckCollision (s2.asm:85225-85266), React_CheckHitboxOverlap
        // (_incObj/Sonic ReactToItem.asm:136-176), and Touch_Width
        // (sonic3k.asm:20710-20747) branch on the unsigned WORD borrow.
        int distance = ((objectCentre - objectRadius) & 0xFFFF) - (playerEdge & 0xFFFF);
        return distance < 0
                ? (distance & 0xFFFF) + 2 * objectRadius > 0xFFFF
                : distance <= playerSize;
    }

    private boolean isRectOverlapping(int playerLeft, int playerTop, int playerWidth, int playerHeight,
            int objectX, int objectY, int objectWidth, int objectHeight) {
        int playerRight = playerLeft + playerWidth;
        int playerBottom = playerTop + playerHeight;
        int objectLeft = objectX - objectWidth;
        int objectRight = objectX + objectWidth;
        int objectTop = objectY - objectHeight;
        int objectBottom = objectY + objectHeight;
        return playerRight >= objectLeft
                && playerLeft <= objectRight
                && playerBottom >= objectTop
                && playerTop <= objectBottom;
    }

    /** The native touch category for {@code flags}, as this controller would dispatch them. */
    static TouchCategory nativeCategory(int flags, TouchResponseProfile profile) {
        return decodeCategory(flags, profile);
    }

    private static TouchCategory decodeCategory(int flags, TouchResponseProfile profile) {
        int categoryBits = flags & 0xC0;
        int sizeIndex = flags & 0x3F;
        if (profile != null && profile.categoryDecodeMode() == TouchCategoryDecodeMode.FORCE_ENEMY) {
            return TouchCategory.ENEMY;
        }
        if (categoryBits == 0xC0 && profile != null
                && profile.categoryDecodeMode() == TouchCategoryDecodeMode.S3K_SPECIAL_PROPERTY) {
            // S3K Touch_ChkValue (sonic3k.asm:20809-20814) sends every $C0 flag to Touch_Special.
            // Touch_Special (sonic3k.asm:21198-21230) increments collision_property for selected size indices.
            return TouchCategory.SPECIAL;
        }
        if (categoryBits == 0xC0 && profile != null) {
            boolean propertySpecial = switch (profile.categoryDecodeMode()) {
                case S1_SPECIAL_PROPERTY -> isSonic1TouchSpecialPropertyIndex(sizeIndex);
                case S3K_SPECIAL_PROPERTY -> isS3kTouchSpecialPropertyIndex(sizeIndex);
                case SONIC2_SPECIAL_PROPERTY -> isSonic2TouchSpecialPropertyIndex(sizeIndex);
                case NORMAL, FORCE_ENEMY -> false;
            };
            if (propertySpecial) {
                return TouchCategory.SPECIAL;
            }
        }
        return switch (categoryBits) {
            case 0x00 -> TouchCategory.ENEMY;
            case 0x40 -> TouchCategory.SPECIAL;
            case 0x80 -> TouchCategory.HURT;
            default -> TouchCategory.BOSS;
        };
    }

    private static boolean isSonic1TouchSpecialPropertyIndex(int sizeIndex) {
        return switch (sizeIndex) {
            // S1 React_Special (_incObj/Sonic ReactToItem.asm:510-521) routes $D7 and $E1 to property handlers.
            case 0x17, 0x21 -> true;
            default -> false;
        };
    }

    private static boolean isS3kTouchSpecialPropertyIndex(int sizeIndex) {
        return switch (sizeIndex) {
            case 0x06, 0x07, 0x0A, 0x0C, 0x15, 0x16, 0x17, 0x18, 0x21 -> true;
            default -> false;
        };
    }

    private static boolean isSonic2TouchSpecialPropertyIndex(int sizeIndex) {
        return switch (sizeIndex) {
            case 0x06, 0x07, 0x0A, 0x0B, 0x0C, 0x14, 0x15, 0x16,
                    0x17, 0x18, 0x1A, 0x21 -> true;
            default -> false;
        };
    }

    private void handleTouchResponse(PlayableEntity player, ObjectInstance instance,
            TouchResponseListener listener, TouchResponseResult result, TouchResponseProfile profile,
            int resolvedTouchY) {
        if (player == null || HostedPlayerBoost.breakSpikes(player, instance)) {
            return;
        }
        if (listener != null) {
            objectCallbacks.run(instance,
                    () -> listener.onTouchResponse(player, result, currentFrameCounter));
        }
        com.openggf.level.objects.mod.ModTouchPolicy modPolicy =
                instance instanceof com.openggf.level.objects.mod.ModTouchPolicy casted ? casted : null;
        com.openggf.level.objects.mod.TouchContact modContact = null;
        if (modPolicy != null) {
            modContact = buildModTouchContact(player, instance, result, resolvedTouchY, false);
            if (dispatchModTouchPolicyPreNative(modPolicy, modContact, player, instance, result, profile, false)) {
                return;
            }
        }
        if (result.category() == TouchCategory.SPECIAL
                && profile.enablesPostSpecialTouchAirborneSideVelocityPreservation()) {
            lastSpecialTouchFrame.put(player, currentFrameCounter);
        }

        switch (result.category()) {
            case HURT -> applyHurt(player, instance, result, profile);
            case ENEMY -> {
                if (isPlayerAttacking(player, instance, result, resolvedTouchY)) {
                    // ROM: Touch_Enemy_Part2 checks collision_property BEFORE decrementing HP.
                    // Capture HP before onPlayerAttack (which may decrement it).
                    int hpBeforeHit = 0;
                    if (instance instanceof TouchResponseProvider provider2) {
                        hpBeforeHit = objectCallbacks.call(
                                instance, provider2::getCollisionProperty);
                    }
                    // ROM parity (s2.asm:84842-84863): Touch_KillEnemy rewrites
                    // the badnik slot to ObjID_Explosion before applying the
                    // bounce at s2.asm:84865-84889. A later touch pass must not
                    // bounce from an engine instance that was already destroyed.
                    boolean wasAlreadyDestroyed = instance instanceof AbstractObjectInstance preAoi
                            && preAoi.isDestroyed();
                    var homing = homingAttack();
                    if (homing != null) homing.beforeAttack(player, instance);
                    int killedSlot = listedSstSlot(instance);
                    int killedFlags = listedSstCollisionFlags(instance);
                    if (instance instanceof TouchResponseAttackable attackable) {
                        objectCallbacks.run(instance,
                                () -> attackable.onPlayerAttack(player, result));
                    }
                    retainKilledEnemySst(instance, killedSlot, killedFlags);
                    // ROM gates the boss-rebound on a BYTE zero-test, not a signed
                    // compare. All three games tst.b the gated byte and beq to the
                    // kill path; a NONZERO byte (incl. the 0xFF "always-bounce" the
                    // S2 DEZ Death Egg Robot head writes, ObjC7_Head rtn 8
                    // s2.asm:83276-83277 move.b #-1,collision_property) runs
                    // neg.w x_vel / neg.w y_vel. References:
                    //   S2  s2.asm:85282-85290 Touch_Enemy_Part2:
                    //       tst.b collision_property(a1); beq Touch_KillEnemy;
                    //       neg.w x_vel(a0); neg.w y_vel(a0)
                    //   S1  s1disasm _incObj/sub ReactToItem.asm:181-191 React_Enemy:
                    //       tst.b obColProp(a1); beq .breakenemy; neg.w obVelX/obVelY
                    //   S3K sonic3k.asm:20947-20958 .checkhurtenemy:
                    //       tst.b boss_hitcount2(a1); beq Touch_EnemyNormal;
                    //       neg.w x_vel; neg.w y_vel; neg.w ground_vel
                    // A signed `> 0` test wrongly rejected 0xFF/-1. For S3K bosses
                    // getCollisionProperty() returns positive HP, so != 0 is
                    // behaviorally identical there; the only changed case is the
                    // 0xFF always-bounce value, treated as nonzero by all 3 ROMs.
                    if ((hpBeforeHit & 0xFF) != 0) {
                        // S3K boss-hit path also negates ground_vel; S1 also halves.
                        applyBossBounce(player, profile);
                        if (homing != null) homing.afterAttack(player, instance, true);
                    } else if (!wasAlreadyDestroyed) {
                        // Touch_KillEnemy: position-based bounce only when onPlayerAttack
                        // destroyed the instance. Objects like Crawl that handle their own
                        // custom bounce without self-destructing must not get a second bounce.
                        boolean isNowDestroyed = instance instanceof AbstractObjectInstance postAoi
                                && postAoi.isDestroyed();
                        if (isNowDestroyed) {
                            if (!HostedPlayerBoost.attacking(player)) applyEnemyBounce(player, resolvedTouchY);
                            if (homing != null) homing.afterAttack(player, instance, false);
                        }
                    }
                } else {
                    applyHurt(player, instance, result, profile);
                }
            }
            case SPECIAL -> {
                // Listener handles object-specific logic.
            }
            case BOSS -> {
                if (isPlayerAttacking(player, instance, result, resolvedTouchY)) {
                    var homing = homingAttack();
                    if (homing != null) homing.beforeAttack(player, instance);
                    if (instance instanceof TouchResponseAttackable attackable) {
                        objectCallbacks.run(instance,
                                () -> attackable.onPlayerAttack(player, result));
                    }
                    applyBossBounce(player, profile);
                    if (homing != null) homing.afterAttack(player, instance, true);
                } else {
                    applyHurt(player, instance, result, profile);
                }
            }
        }
        if (modPolicy != null) {
            dispatchModTouchPolicyPostNative(modPolicy, modContact, player, instance, result, resolvedTouchY, false);
        }
    }

    private com.openggf.level.objects.mod.TouchContact buildModTouchContact(
            PlayableEntity player, ObjectInstance instance, TouchResponseResult result,
            int resolvedTouchY, boolean isSidekick) {
        return new com.openggf.level.objects.mod.TouchContact(
                snapshotModTouchPlayer(player, instance, result, resolvedTouchY, isSidekick),
                result,
                currentFrameCounter);
    }

    private com.openggf.level.objects.mod.TouchPlayerFacts snapshotModTouchPlayer(
            PlayableEntity player, ObjectInstance instance, TouchResponseResult result,
            int resolvedTouchY, boolean isSidekick) {
        boolean attacking = isPlayerAttacking(player, instance, result, resolvedTouchY);
        boolean cpu = player.isCpuControlled();
        boolean debug = player.isDebugMode();
        boolean dead = player.getDead();
        boolean superForm = player instanceof AbstractPlayableSprite aps && aps.isSuperSonic();
        int recovery = player instanceof AbstractPlayableSprite aps ? aps.getInvulnerableFrames() : 0;
        boolean invulnerable = player instanceof AbstractPlayableSprite aps
                && (aps.getInvulnerable() || aps.getInvincibleFrames() > 0);
        boolean harmfulCategory = result.category() == TouchCategory.HURT
                || ((result.category() == TouchCategory.ENEMY || result.category() == TouchCategory.BOSS) && !attacking);
        boolean harmfulEligible = harmfulCategory && !dead && !debug && !invulnerable && !superForm;
        boolean specialEligible = result.category() == TouchCategory.SPECIAL && !dead && !debug;
        return new com.openggf.level.objects.mod.TouchPlayerFacts(
                isSidekick ? 1 : 0,
                player.getCentreX(),
                player.getCentreY(),
                player.getRingCount(),
                recovery,
                player.hasShield(),
                player.getAir(),
                attacking,
                cpu,
                debug,
                dead,
                superForm,
                harmfulEligible,
                specialEligible);
    }

    /**
     * Evaluates {@link com.openggf.level.objects.mod.ModTouchPolicy#resolve} before native
     * dispatch. Returns {@code true} when native dispatch is replaced/handled and should be skipped.
     */
    private boolean dispatchModTouchPolicyPreNative(
            com.openggf.level.objects.mod.ModTouchPolicy policy,
            com.openggf.level.objects.mod.TouchContact contact,
            PlayableEntity player, ObjectInstance instance, TouchResponseResult result,
            TouchResponseProfile profile, boolean isSidekick) {
        com.openggf.level.objects.mod.TouchResolution resolution = objectCallbacks.call(
                instance, () -> policy.resolve(contact));
        if (resolution == null || resolution instanceof com.openggf.level.objects.mod.TouchResolution.NativeTouch) {
            return false;
        }
        if (resolution instanceof com.openggf.level.objects.mod.TouchResolution.ReplacedHit replaced) {
            if (!contact.player().harmfulHitEligible()) {
                var after = snapshotModTouchPlayer(player, instance, result, 0, isSidekick);
                objectCallbacks.run(instance, () -> policy.resolved(
                        new com.openggf.level.objects.mod.TouchOutcome(
                                contact, com.openggf.level.objects.mod.TouchEffect.SUPPRESSED, after, false)));
                return true;
            }
            var edit = replaced.edit();
            if (edit.disposition() == com.openggf.level.objects.mod.HitDisposition.DIE) {
                if (player instanceof AbstractPlayableSprite aps) {
                    aps.setRingCount(0);
                    aps.applyForcedDeath(DamageCause.NORMAL);
                }
            } else {
                if (player instanceof AbstractPlayableSprite aps) {
                    aps.setRingCount(edit.ringsAfter());
                    applyModShieldChange(aps, edit.shield());
                    aps.setInvulnerableFrames(edit.recoveryFrames());
                    if (edit.knockback() == com.openggf.level.objects.mod.HitKnockback.NATIVE) {
                        int sourceX = (result != null && result.hasRegionX())
                                ? result.regionX()
                                : instance != null
                                        ? objectCallbacks.call(instance, instance::getCollisionX)
                                        : player.getCentreX();
                        aps.applyMotionOnlyHurtKnockback(sourceX, DamageCause.NORMAL);
                    }
                }
            }
            boolean consumed = false;
            if (replaced.consumeObject() && instance instanceof AbstractObjectInstance aoi) {
                ObjectLifetimeOps.deleteNoRespawn(aoi);
                consumed = true;
            }
            boolean finalConsumed = consumed;
            var after = snapshotModTouchPlayer(player, instance, result, 0, isSidekick);
            objectCallbacks.run(instance, () -> policy.resolved(
                    new com.openggf.level.objects.mod.TouchOutcome(
                            contact, com.openggf.level.objects.mod.TouchEffect.REPLACED_HIT, after, finalConsumed)));
            return true;
        }
        if (resolution instanceof com.openggf.level.objects.mod.TouchResolution.SpecialPickup pickup) {
            if (!contact.player().specialPickupEligible()) {
                var after = snapshotModTouchPlayer(player, instance, result, 0, isSidekick);
                objectCallbacks.run(instance, () -> policy.resolved(
                        new com.openggf.level.objects.mod.TouchOutcome(
                                contact, com.openggf.level.objects.mod.TouchEffect.SUPPRESSED, after, false)));
                return true;
            }
            if (result.category() == TouchCategory.SPECIAL
                    && profile.enablesPostSpecialTouchAirborneSideVelocityPreservation()) {
                lastSpecialTouchFrame.put(player, currentFrameCounter);
            }
            var reward = pickup.reward();
            if (player instanceof AbstractPlayableSprite aps) {
                if (reward.addRings() > 0) {
                    aps.addRings(reward.addRings());
                }
                applyModShieldChange(aps, reward.shield());
            }
            boolean consumed = false;
            if (pickup.consumeObject() && instance instanceof AbstractObjectInstance aoi) {
                ObjectLifetimeOps.deleteNoRespawn(aoi);
                consumed = true;
            }
            boolean finalConsumed = consumed;
            var after = snapshotModTouchPlayer(player, instance, result, 0, isSidekick);
            objectCallbacks.run(instance, () -> policy.resolved(
                    new com.openggf.level.objects.mod.TouchOutcome(
                            contact, com.openggf.level.objects.mod.TouchEffect.PICKUP, after, finalConsumed)));
            return true;
        }
        return false;
    }

    private void dispatchModTouchPolicyPostNative(
            com.openggf.level.objects.mod.ModTouchPolicy policy,
            com.openggf.level.objects.mod.TouchContact contact,
            PlayableEntity player, ObjectInstance instance, TouchResponseResult result,
            int resolvedTouchY, boolean isSidekick) {
        boolean consumed = instance instanceof AbstractObjectInstance aoi && aoi.isDestroyed();
        var after = snapshotModTouchPlayer(player, instance, result, resolvedTouchY, isSidekick);
        objectCallbacks.run(instance, () -> policy.resolved(
                new com.openggf.level.objects.mod.TouchOutcome(
                        contact, com.openggf.level.objects.mod.TouchEffect.NATIVE, after, consumed)));
    }

    private static void applyModShieldChange(
            AbstractPlayableSprite player, com.openggf.level.objects.mod.ShieldChange change) {
        if (change == com.openggf.level.objects.mod.ShieldChange.REMOVE) {
            player.removeShield();
        } else if (change == com.openggf.level.objects.mod.ShieldChange.GRANT_STANDARD) {
            player.giveShield(com.openggf.game.ShieldType.BASIC);
        }
    }

    /** The homing-attack mutator observes leader attacks; native touch results stay authoritative. */
    private com.openggf.game.mutators.HomingAttackRuntime homingAttack() {
        var services = objectManager.services();
        return services == null ? null : com.openggf.game.session.WorldSessionPolicyAccess.getService(
                services.worldSession(), com.openggf.game.mutators.HomingAttackRuntime.class);
    }

    private boolean isPlayerAttacking(PlayableEntity player, ObjectInstance target,
            TouchResponseResult result, int resolvedTouchY) {
        if (player == null) {
            return false;
        }
        if (result.category() == TouchCategory.ENEMY && HostedPlayerBoost.attacking(player)) return true;
        Boolean raw = com.openggf.sprites.playable.PlayableSpriteInternalAccess.nativeSecondaryInvincibility(player);
        if (raw != null) {
            // Touch_Enemy (s2.asm:85479-85486): global powered form and time are not this bit.
            if (raw || isSpinAttackAnimation(player) || (instaShieldActive && player == currentPlayer)) return true;
        } else {
            if (player.isSuperSonic()
                    || player.getInvincibleFrames() > 0
                    || stageTouchesAsInvincible(player)
                    || isSpinAttackAnimation(player)
                    || (instaShieldActive && player == currentPlayer)) {
                return true;
            }
        }

        PlayerCapabilityRules capabilityRules = playerCapabilityRulesOrNull(player);
        if (capabilityRules != null) {
            // KiS2 Touch_Enemy and S3K Touch_EnemyNormal accept glide/slide.
            // Elemental-shield availability does not own this character attack.
            if (player instanceof Knuckles && capabilityRules.glideAttacksEnabled()) {
                int flag = player.getDoubleJumpFlag();
                return flag == 1 || flag == 3;
            }
            if (capabilityRules.elementalShieldsEnabled()) {
                return isS3kAbilityAttack(player, target, result, resolvedTouchY);
            }
        }

        return false;
    }

    /**
     * The game's {@link com.openggf.game.internal.PlayerStageRoutines} touch state that counts as invincibility
     * (Sonic CD's {@code timeWarp}); false for a provider without stage routines.
     */
    private static boolean stageTouchesAsInvincible(PlayableEntity player) {
        if (!(player instanceof AbstractPlayableSprite sprite)) return false;
        var module = sprite.currentGameModule();
        var provider = module != null ? module.getPhysicsProvider() : null;
        return provider instanceof com.openggf.game.internal.PlayerStageRoutines routines
                && routines.touchesAsInvincible(sprite);
    }

    /** The game's {@link com.openggf.game.internal.PlayerStageRoutines} gate on a special touch; true without one. */
    private static boolean stageAdmitsSpecialTouch(PlayableEntity player, ObjectInstance instance) {
        if (!(player instanceof AbstractPlayableSprite sprite)) return true;
        var module = sprite.currentGameModule();
        var provider = module != null ? module.getPhysicsProvider() : null;
        return !(provider instanceof com.openggf.game.internal.PlayerStageRoutines routines)
                || routines.admitsSpecialTouch(sprite, instance);
    }

    private boolean isSpinAttackAnimation(PlayableEntity player) {
        int animation = player.getAnimationId();
        if (animation == ObjectManager.ANIM_SPINDASH) {
            return true;
        }
        if (animation != ObjectManager.ANIM_ROLL) {
            return false;
        }
        // ROM writes anim=Roll together with the rolling status for real roll/jump
        // attacks. Guarding on the status bit prevents stale engine roll anim bytes
        // from turning a standing CPU sidekick into an attacker for one touch pass.
        return player.getRolling();
    }

    private boolean isS3kAbilityAttack(PlayableEntity player, ObjectInstance target,
            TouchResponseResult result, int resolvedTouchY) {
        if (player instanceof AbstractPlayableSprite tails && PlayableArchetype.isTails(player)) {
            return player.getDoubleJumpFlag() != 0
                    && !PlayerFluidContextAccess.movementUnderwater(tails)
                    && isTailsFlightAttackAngle(player, target, result, resolvedTouchY);
        }
        return false;
    }

    private boolean isTailsFlightAttackAngle(PlayableEntity player, ObjectInstance target,
            TouchResponseResult result, int resolvedTouchY) {
        if (target == null) {
            return false;
        }
        // Touch_Enemy measures GetArcTan from x_pos/y_pos(a1), the touched
        // object's own position (sonic3k.asm:20936-20943). A matched child
        // region is that touched object, so use its centre, not the
        // composite parent's collision origin.
        boolean region = result != null && result.hasRegionX();
        int touchX = region ? result.regionX() : target.getCollisionX();
        int touchY = region ? resolvedTouchY : target.getCollisionY();
        int dx = (short) (player.getCentreX() - touchX);
        int dy = (short) (player.getCentreY() - touchY);
        int angle = segaAngle(dx, dy);
        return ((angle - 0x20) & 0xFF) < 0x40;
    }

    private int segaAngle(int dx, int dy) {
        if (dx == 0 && dy == 0) {
            return 0x40;
        }
        double radians = Math.atan2(dy, dx);
        int angle = (int) Math.round(radians * 128.0 / Math.PI);
        return angle & 0xFF;
    }

    private void applyEnemyBounce(PlayableEntity player, int enemyY) {
        // ROM-accurate: React_Enemy (s1.asm) only modifies obVelY, it does NOT
        // set the air flag. Letting the collision system handle air state naturally
        // preserves rolling through enemy bounces (ground roll into badnik).
        // Shared with the objects that call EnemyDefeated themselves off the
        // Touch_Special route — see EnemyDefeatBounce for the ROM listing.
        EnemyDefeatBounce.apply(player, enemyY, objectManager.services().worldSession());
    }

    /**
     * ROM-accurate boss bounce: negate both X and Y velocities.
     * S2 {@code Touch_Enemy_Part2} (s2.asm:85500-85501) and the multi-sprite boss
     * path (s2.asm:85343-85344) only negate x_vel/y_vel.
     * S1 {@code React_BossHit} (docs/s1disasm/_incObj/Sonic ReactToItem.asm:260-263)
     * negates THEN halves both via {@code asr.w} ({@code neg / neg / asr / asr}),
     * gated by {@code bossHitHalvesBounceVelocity}.
     * S3K additionally negates ground velocity ({@code bossHitNegatesGroundSpeed}).
     * S3K and KiS2 ordinary boss hits end active Knuckles glide.
     * None of these paths sets the air flag.
     */
    private void applyBossBounce(PlayableEntity player, TouchResponseProfile profile) {
        int negX = -player.getXSpeed();
        int negY = -player.getYSpeed();
        ObjectInteractionRules rules = objectInteractionRulesOrNull(player);
        if (rules != null && rules.bossHitHalvesBounceVelocity()) {
            // ROM asr.w: arithmetic (sign-preserving) shift right by 1.
            negX >>= 1;
            negY >>= 1;
        }
        player.setXSpeed((short) negX);
        player.setYSpeed((short) negY);
        if (rules != null && rules.bossHitNegatesGroundSpeed()) {
            player.setGSpeed((short) -player.getGSpeed());
        }
        if (rules != null && rules.bossHitEndsActiveGlide()
                && (profile == null || profile.attackBouncePolicy() != TouchAttackBouncePolicy.BOSS_REFLECT)
                && player instanceof Knuckles sprite
                && sprite.getDoubleJumpFlag() == 1) {
            // Touch_Enemy .bossnotdefeated (sonic3k.asm:20945-20977)
            // reaches this tail even when the hit defeats the boss.
            // KiS2 gameRevision=3 Touch_Enemy_Part2 has the same ordinary-hit
            // tail; its multi-sprite boss_hitcount2 branch returns earlier.
            sprite.setDoubleJumpFlag(2);
            int dropAnim = sprite.resolveAnimationId(com.openggf.game.CanonicalAnimation.GLIDE_DROP);
            int resolvedDrop = dropAnim >= 0 ? dropAnim : 0x21;
            sprite.setAnimationId(resolvedDrop);
            sprite.setForcedAnimationId(resolvedDrop);
            sprite.setObjectMappingFrameControl(false);
            // ROM clears x_flip, then sets it when the reflected x_vel is >= 0.
            sprite.setDirection((short) negX < 0
                    ? com.openggf.physics.Direction.RIGHT : com.openggf.physics.Direction.LEFT);
            sprite.restoreDefaultRadii();
        }
    }

    private PlayerCapabilityRules playerCapabilityRulesOrNull(PlayableEntity player) {
        if (player == null) {
            return null;
        }
        GameRules rules = player.getGameRules();
        if (rules != null && rules.playerCapability() != null) {
            return rules.playerCapability();
        }
        return null;
    }

    private ObjectInteractionRules objectInteractionRulesOrNull(PlayableEntity player) {
        if (player == null) {
            return null;
        }
        GameRules rules = player.getGameRules();
        if (rules != null && rules.objectInteraction() != null) {
            return rules.objectInteraction();
        }
        return null;
    }

    private boolean usesNativeP2HurtTail(PlayableEntity player, TouchResponseProfile profile) {
        var module = objectManager.services().gameModule();
        // Native companion gameplay currently has no competitive-mode state.
        // S3K HurtCharacter (sonic3k.asm:21101..21111), and S2's equivalent
        // (s2.asm:85604..85611), branch by player slot before checking rings.
        return profile != null
                && profile.actorContextPolicy() == TouchActorContextPolicy.MAIN_FULL_SIDEKICK_HURT_ONLY
                && com.openggf.game.coop.CoopRoster.from(objectManager.services().worldSession()) == null
                && module != null && module.supportsSidekick()
                && player == objectManager.services().playerQuery().nativeP2OrNull();
    }

    private void applyHurt(PlayableEntity player, ObjectInstance instance, TouchResponseResult result,
            TouchResponseProfile profile) {
        if (player.getInvulnerable() || stageTouchesAsInvincible(player)) {
            return;
        }

        // Touch_ChkHurt (sonic3k.asm:21039-21054) checks the selected
        // shield against the object's shield_reaction before damage.
        if (result != null && player.getShieldType() == ShieldType.LIGHTNING
                && (result.shieldReactionFlags() & SHIELD_REACTION_LIGHTNING_BIT) != 0) {
            return;
        }

        if (instance != null) {
            String className = instance.getClass().getSimpleName();
            int objectId = objectCallbacks.call(instance, instance::getSpawn).objectId();
            LOGGER.fine(() -> "Touch hurt by: " + className + " (ID: 0x" + Integer.toHexString(objectId) + ")");
        }

        // For multi-region providers (e.g., spiked pole helix), use the matched region's X
        // rather than the parent instance X. ROM uses the individual child slot's obX(a2)
        // for the hurt-direction comparison (docs/s1disasm/_incObj/Sonic ReactToItem.asm:402-405).
        int sourceX = (result != null && result.hasRegionX())
                ? result.regionX()
                : instance != null
                        ? objectCallbacks.call(instance, instance::getCollisionX)
                        : player.getCentreX();
        boolean spikeHit = instance != null
                && objectCallbacks.call(instance, instance::getSpawn).objectId() == 0x36;

        // S3K shield_reaction bit 4: fire shield blocks fire damage
        boolean fireHit = !spikeHit && result != null
                && (result.shieldReactionFlags() & 0x10) != 0;

        DamageCause cause = spikeHit
                ? DamageCause.SPIKE
                : fireHit ? DamageCause.FIRE
                : DamageCause.NORMAL;

        if (usesNativeP2HurtTail(player, profile)) {
            // Keep this pass's overlap, attack, listener and damage-cause handling.
            // Only the registered native P2 bypasses the ring-loss/death choice.
            player.applyHurt(sourceX, cause);
        } else {
            boolean hadRings = player.getRingCount() > 0;
            boolean suppressLostRingSpawn = player instanceof AbstractPlayableSprite aps
                    && aps.suppressesLostRingSpawnOnHurt();
            if (hadRings && !player.hasShield() && !suppressLostRingSpawn) {
                // Requires the concrete playable type, but still goes through ObjectServices.
                if (player instanceof AbstractPlayableSprite aps) {
                    var level = objectManager.services().levelManager();
                    // HurtPlayer takes one slot during the player's scan. Deferring the entire spill
                    // would miss its turn in this pass (Level/Palmtree Panic/Player Object Collision.asm:229-238).
                    var module = objectManager.services().gameModule();
                    boolean admitOwner = ObjectManagerInternalAccess.dispatchesPlainSpillOwner(objectManager)
                            || (module != null && module.getGameService(
                                    com.openggf.game.internal.LostRingSpillAtOwnerTurn.class) != null)
                            || (objectManager.touchUsesPreviousCollisionResponseList()
                                && objectManager.lostRingRemainderAllocatesAfterOwnerSlot());
                    if (level != null && admitOwner) {
                        com.openggf.level.LevelLostRingSpawnInternalAccess.admitPlayerTouchSpill(
                                level, aps, currentFrameCounter - 1);
                    } else {
                        objectManager.services().spawnLostRingsAfterCurrentFrame(aps, currentFrameCounter - 1);
                    }
                }
            }
            player.applyHurtOrDeath(sourceX, cause, hadRings);
        }
        var policies = com.openggf.game.mutators.NativeObjectPolicyAccess.port(objectManager.services());
        if (policies != null && instance != null) policies.projectileImpact(instance, player);
    }

    TouchResponseDebugState getDebugState() {
        return debugState;
    }
}
