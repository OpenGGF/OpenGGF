package com.openggf.game.sonic3k.objects;

import com.openggf.game.PlayableEntity;
import com.openggf.game.PowerUpObject;
import com.openggf.game.sonic3k.BorrowedSuperTails;
import com.openggf.game.sonic3k.Sonic3kObjectArtKeys;
import com.openggf.game.sonic3k.Sonic3kObjectArtProvider;
import com.openggf.game.sonic3k.constants.Sonic3kConstants;
import com.openggf.game.sonic3k.resources.S3kRuntimeArtCoordinator;
import com.openggf.graphics.GLCommand;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectDrawInternalAccess;
import com.openggf.level.objects.ObjectInstance;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectManagerInternalAccess;
import com.openggf.level.objects.ObjectLifetimeOps;
import com.openggf.level.objects.NativeSstSlotAccess;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.PoweredScreenAttackSpecial;
import com.openggf.level.objects.PoweredScreenAttackable;
import com.openggf.level.objects.RewindRecreatable;
import com.openggf.level.objects.RewindRecreateContext;
import com.openggf.level.objects.TouchCategory;
import com.openggf.level.objects.TouchResponseAttackable;
import com.openggf.level.objects.TouchResponseProvider;
import com.openggf.level.objects.TouchResponseResult;
import com.openggf.level.objects.RomWorldPositionedObject;
import com.openggf.level.render.PatternSpriteRenderer;
import com.openggf.physics.TrigLookupTable;
import com.openggf.sprites.NativePositionOps;
import com.openggf.sprites.playable.AbstractPlayableSprite;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;

/**
 * ROM {@code Obj_SuperTailsBirds}: the four Super Tails attack Flickies.
 *
 * <p>The ROM allocates four consecutive objects. Keeping the four slots in one
 * auxiliary effect preserves their shared round-robin target cursor and makes
 * their reservation graph atomic under rewind.
 */
public final class SuperTailsFlickyFlockObjectInstance extends AbstractObjectInstance
        implements PowerUpObject, RewindRecreatable, RomWorldPositionedObject {
    private static final int COUNT = 4;
    private static final int BIRD_ART_VRAM_BYTES = 0xD000;
    private static final int SUBPIXEL_SHIFT = 8;
    private static final int SEARCH_DELAY = 120;
    private static final int HIT_BOX_BIAS = 0x0C;
    private static final int HIT_BOX_SIZE = 0x18;
    private static final int OFFSCREEN_MARGIN = 0x20;

    private AbstractPlayableSprite owner;
    private boolean visible = true;
    private boolean flyingAway;
    private boolean artQueued;
    private boolean initialized;
    /** ROM {@code _unkF66C}, stored here as a collision-list entry index. */
    private int targetCursor;

    private int x0, y0, xv0, yv0, angle0, delay0, anim0, animTimer0 = 1;
    private int x1, y1, xv1, yv1, angle1 = 0x40, delay1, anim1, animTimer1 = 1;
    private int x2, y2, xv2, yv2, angle2 = 0x80, delay2, anim2, animTimer2 = 1;
    private int x3, y3, xv3, yv3, angle3 = 0xC0, delay3, anim3, animTimer3 = 1;
    /**
     * {@code superTailsBirds_target_found} / {@code superTailsBirds_target_address}:
     * the reserved target's SST slot, or -1. Its {@code $2D} lock is a byte of
     * that SST, so the reservation belongs to the slot.
     */
    private int targetSlot0 = -1, targetSlot1 = -1, targetSlot2 = -1, targetSlot3 = -1;

    public SuperTailsFlickyFlockObjectInstance(AbstractPlayableSprite owner) {
        this(new ObjectSpawn(owner == null ? 0 : owner.getCentreX() - 0xC0,
                owner == null ? 0 : owner.getCentreY() - 0xC0,
                0, 0, 0, false, 0), owner);
    }

    /** Generic rewind constructs a probe before restoring the captured player reference. */
    private SuperTailsFlickyFlockObjectInstance(ObjectSpawn spawn) {
        this(spawn, null);
    }

    private SuperTailsFlickyFlockObjectInstance(ObjectSpawn spawn, AbstractPlayableSprite owner) {
        super(spawn, "SuperTailsFlickies");
        this.owner = owner;
        int fx = spawn.x() << SUBPIXEL_SHIFT;
        int fy = spawn.y() << SUBPIXEL_SHIFT;
        x0 = x1 = x2 = x3 = fx;
        y0 = y1 = y2 = y3 = fy;
    }

    @Override
    public SuperTailsFlickyFlockObjectInstance recreateForRewind(RewindRecreateContext context) {
        return new SuperTailsFlickyFlockObjectInstance(context.spawn(), null);
    }

    public boolean isBoundTo(AbstractPlayableSprite player) {
        return owner == player;
    }

    @Override
    public void update(int vIntRunCount, PlayableEntity ignored) {
        if (owner == null) {
            ObjectLifetimeOps.expireDynamic(this);
            return;
        }
        boolean borrowed = BorrowedFormArt.usesDonor(owner);
        if (!initializeWhenArtReady(borrowed)) {
            return;
        }
        // Obj_SuperTailsBirds_Main (sonic3k.asm:35085-35107) selects FlyAway
        // for the next dispatch, then takes one last orbit step with the
        // freshly reset search delay. The new destination starts next pass.
        boolean leaving = !flyingAway && !isSuperTailsActive();
        if (leaving) {
            releaseAllTargets();
        }

        if (!borrowed) ensureRomArtLoaded();
        ObjectManager manager = services().objectManager();
        // FindTarget reads the list being built after the fixed reset slot
        // (sonic3k.asm:35333-35360), ahead of the Flickies' late slots.
        // Its byte count includes entries whose SST a later slot has already
        // cleared; their collision_flags read zero (sonic3k.asm:35335-35360).
        List<Integer> responders = borrowed ? hostTargetSlots(manager)
                : ObjectManagerInternalAccess.currentCollisionResponseEntrySlots(manager);
        boolean reverseGravity = services().gameState() != null
                && services().gameState().isReverseGravityActive();

        boolean anyOnScreen = false;
        for (int bird = 0; bird < COUNT; bird++) {
            boolean found = !flyingAway && targetSlot(bird) >= 0;
            if (!found && !flyingAway && decrementSearchDelay(bird)
                    && reserveNextTarget(bird, manager, responders, borrowed) != null) {
                found = true;
            }
            // superTailsBirds_target_address holds the SST address, so a bird
            // follows whatever now runs in that slot, or its cleared RAM
            // (sonic3k.asm:35150-35153,35178-35181).
            ObjectInstance target = found ? NativeSstSlotAccess.currentOwner(manager, targetSlot(bird)) : null;

            int destinationX;
            int destinationY;
            if (flyingAway) {
                destinationX = flyAwayDestinationXForTest(owner);
                destinationY = owner.getCentreY() - 0xC0;
            } else if (found) {
                destinationX = target == null ? 0 : target.getX();
                destinationY = target == null ? 0 : target.getY();
                // Obj_SuperTailsBirds_GetDestination reads target x_pos/y_pos
                // before the render-flag release test (sonic3k.asm:35182-35203).
                if (target == null || (borrowed ? !responders.contains(targetSlot(bird)) : !targetIsOnScreen(target))) {
                    releaseTarget(bird);
                    target = null;
                }
            } else {
                int angle = angle(bird);
                destinationX = owner.getCentreX() + (TrigLookupTable.sinHex(angle) >> 3);
                destinationY = orbitDestinationYForTest(
                        owner.getCentreY(), angle, reverseGravity);
            }

            // GetDestination checks contact before Obj_SuperTailsBirds_Move
            // (sonic3k.asm:35100-35105,35182-35198).
            if (!flyingAway && target != null && overlapsTarget(bird, target)) {
                hitTarget(bird, target, borrowed);
                releaseTarget(bird);
            }
            moveToward(bird, destinationX, destinationY);
            setAngle(bird, (angle(bird) + 2) & 0xFF);
            tickAnimation(bird);
            anyOnScreen |= birdIsOnScreen(bird);
        }
        if (flyingAway && !anyOnScreen) {
            ObjectLifetimeOps.expireDynamic(this);
        }
        if (leaving) flyingAway = true;
    }

    private boolean initializeWhenArtReady(boolean borrowed) {
        if (initialized) {
            return true;
        }
        var queue = borrowed ? null : services().kosinskiModuleQueue();
        if (queue != null) {
            if (!artQueued) {
                // Obj_SuperTailsBirds (sonic3k.asm:35045-35048) owns the
                // global archive submission to ArtTile_Player_1.
                try {
                    if (!S3kRuntimeArtCoordinator.queueGlobalPatternModule(services(),
                            Sonic3kConstants.ART_KOSM_SUPER_TAILS_BIRDS_ADDR, BIRD_ART_VRAM_BYTES)) {
                        throw new IllegalStateException("No KosM slot for Super Tails Flicky art");
                    }
                } catch (IOException failure) {
                    throw new UncheckedIOException("Super Tails Flicky art", failure);
                }
                artQueued = true;
                return false;
            }
            // Obj_SuperTailsBirds_Init (sonic3k.asm:35060-35079) polls
            // Kos_modules_left before latching the player's current position.
            if (!queue.isIdle()) {
                return false;
            }
        }
        if (borrowed || queue != null) {
            // ObjectSpawn stores unsigned words. Latch a negative start at the left edge as signed.
            x0 = x1 = x2 = x3 = (owner.getCentreX() - 0xC0) << SUBPIXEL_SHIFT;
            y0 = y1 = y2 = y3 = (owner.getCentreY() - 0xC0) << SUBPIXEL_SHIFT;
        }
        initialized = true;
        return true;
    }

    @Override
    public boolean participatesInRomWorldTransitionOffset() {
        // Obj_SuperTailsBirds_Init sets render_flags = 4 only after KosM drains
        // (sonic3k.asm:35060-35080). Pending birds still latch the new player position.
        return initialized;
    }

    @Override
    public void offsetNativePositionWordsPreserveSubpixel(int offsetX, int offsetY) {
        // loc_4F3B6 (sonic3k.asm:104216-104227) edits just x_pos/y_pos in each
        // slot. GetDestination rereads the reserved target by address next pass
        // (sonic3k.asm:35182-35203). Keep its slot and the low eight bits intact.
        for (int bird = 0; bird < COUNT; bird++) {
            setXFixed(bird, offsetWord(xFixed(bird), offsetX));
            setYFixed(bird, offsetWord(yFixed(bird), offsetY));
        }
    }

    private static int offsetWord(int fixed, int delta) {
        int word = (short) ((fixed >> SUBPIXEL_SHIFT) + delta);
        return (word << SUBPIXEL_SHIFT) | (fixed & 0xFF);
    }

    private boolean isSuperTailsActive() {
        return owner.getSuperStateController() != null
                && owner.getSuperStateController().isSuperTailsFormActive();
    }

    // Earlier games scan live touch boxes instead of building S3K's response list.
    // Keep the host's admission rules, including invulnerable boss frames.
    private List<Integer> hostTargetSlots(ObjectManager manager) {
        var slots = new java.util.ArrayList<Integer>();
        for (var box : ObjectManagerInternalAccess.liveTouchBoxes(manager, owner)) {
            if ((box.category() == TouchCategory.ENEMY || box.category() == TouchCategory.BOSS)
                    && box.object() instanceof AbstractObjectInstance object
                    && object instanceof TouchResponseAttackable && object.isOnScreenForTouch()) {
                slots.add(object.getSlotIndex());
            }
        }
        return slots;
    }

    private ObjectInstance reserveNextTarget(int bird, ObjectManager manager, List<Integer> entries, boolean borrowed) {
        if (entries == null || entries.isEmpty()) return null;
        targetCursor++;
        if (targetCursor >= entries.size()) {
            targetCursor = 0;
        }
        for (int index = targetCursor; index < entries.size(); index++) {
            int slot = entries.get(index);
            if (slot < 0 || isReserved(slot)) {
                continue;
            }
            ObjectInstance candidate = NativeSstSlotAccess.currentOwner(manager, slot);
            if (borrowed ? candidate != null && !candidate.isDestroyed() : isTargetEligible(candidate)) {
                setTargetSlot(bird, slot);
                return candidate;
            }
        }
        return null;
    }

    private boolean isTargetEligible(ObjectInstance candidate) {
        if (candidate == null || candidate.isDestroyed() || !targetIsOnScreen(candidate)
                || !(candidate instanceof TouchResponseProvider provider)) {
            return false;
        }
        int flags = provider.getCollisionFlags() & 0xFF;
        if (flags == 0) return false;
        int category = flags & 0xC0;
        return category == 0 || category == 0xC0;
    }

    /**
     * check_if_object_valid and GetDestination test the target's render_flags
     * bit 7 (sonic3k.asm:35182-35184,35365-35367), as the previous
     * Render_Sprites pass left it.
     */
    private static boolean targetIsOnScreen(ObjectInstance target) {
        return !(target instanceof AbstractObjectInstance object)
                || ObjectDrawInternalAccess.completedSpritePassOnScreen(object);
    }

    private void hitTarget(int bird, ObjectInstance target, boolean borrowed) {
        if (!(target instanceof TouchResponseProvider provider)) return;
        int flags = provider.getCollisionFlags() & 0xFF;
        int category = flags & 0xC0;
        // Obj_SuperTailsBirds_GetDestination tests the target's live collision
        // category at contact (sonic3k.asm:35213-35228).
        if (flags == 0 || (category != 0 && category != 0xC0)) {
            return;
        }
        if (borrowed) {
            // The native dummy P2 slot may be a real partner in the host game.
            if (target instanceof TouchResponseAttackable attackable) {
                attackable.onPlayerAttack(owner, new TouchResponseResult(flags & 0x3F,
                        HIT_BOX_SIZE, HIT_BOX_SIZE, category == 0 ? TouchCategory.ENEMY : TouchCategory.BOSS));
            }
            return;
        }
        int property = provider.getCollisionProperty() & 0xFF;
        PlayableEntity p2 = services().playerQuery().nativeP2OrNull();
        PlayableEntity attacker = p2 != null ? p2 : owner;

        if (category == 0) {
            if (property == 0 && target instanceof PoweredScreenAttackable attackable) {
                int slot = target instanceof AbstractObjectInstance object ? object.getSlotIndex() : -1;
                attackable.onPoweredScreenAttack(attacker);
                ObjectManagerInternalAccess.retainPoweredDestroyedEnemySst(
                        services().objectManager(), target, slot, flags);
            } else if (property != 0 && target instanceof FlickyAttackTarget boss) {
                boss.onFlickyAttack();
            } else if (property != 0 && target instanceof TouchResponseAttackable attackable) {
                attackable.onPlayerAttack(attacker,
                        new TouchResponseResult(flags & 0x3F, HIT_BOX_SIZE, HIT_BOX_SIZE,
                                TouchCategory.BOSS));
            }
        } else if (category == 0xC0) {
            if (provider.getTouchResponseProfile().categoryDecodeMode()
                    == com.openggf.level.objects.TouchCategoryDecodeMode.S3K_SPECIAL_PROPERTY) {
                if (target instanceof PoweredScreenAttackSpecial special) {
                    special.orCollisionProperty(2);
                }
            } else if (target instanceof TouchResponseAttackable attackable) {
                attackable.onPlayerAttack(attacker,
                        new TouchResponseResult(flags & 0x3F, HIT_BOX_SIZE, HIT_BOX_SIZE,
                                TouchCategory.BOSS));
            }
        }

        if (p2 != null) {
            NativePositionOps.writeXPosPreserveSubpixel(p2, x(bird));
            NativePositionOps.writeYPosPreserveSubpixel(p2, y(bird));
            p2.setAir(true);
            if (p2 instanceof AbstractPlayableSprite sprite) sprite.setAnimationId(2);
        }
    }

    private boolean overlapsTarget(int bird, ObjectInstance target) {
        int dx = x(bird) - target.getX() + HIT_BOX_BIAS;
        int dy = y(bird) - target.getY() + HIT_BOX_BIAS;
        return Integer.compareUnsigned(dx, HIT_BOX_SIZE) < 0
                && Integer.compareUnsigned(dy, HIT_BOX_SIZE) < 0;
    }

    private void moveToward(int bird, int destinationX, int destinationY) {
        int xVelocity = xv(bird);
        int dx = destinationX - x(bird);
        int xAcceleration = dx < 0 ? -0x20 : 0x20;
        // Obj_SuperTailsBirds_Move (sonic3k.asm:35259-35281) also takes the
        // faster leftward turn from rest.
        if ((dx < 0 && xVelocity >= 0) || (dx >= 0 && xVelocity < 0)) {
            xAcceleration *= 4;
        }
        xVelocity += xAcceleration;

        int yVelocity = yv(bird);
        // Obj_SuperTailsBirds_Move masks the destination before subtracting
        // the current Y (sonic3k.asm:35283-35288). An orbit target above
        // the seam must take the long-distance wrap branch.
        // ScreenInit installs $FFF even on stages with a bounded camera
        // (sonic3k.asm:102251-102253). A smaller level mask still wins.
        int screenYWrap = services().camera() == null
                ? 0xFFF : services().camera().screenYWrapValue() & 0xFFF;
        int destinationWord = destinationY & screenYWrap;
        int currentWord = y(bird) & 0xFFFF;
        int dy = (short) (destinationWord - currentWord);
        boolean subtractionBorrowed = Integer.compareUnsigned(destinationWord, currentWord) < 0;
        int yAcceleration = verticalAcceleration(dy, subtractionBorrowed, yVelocity);
        yVelocity += yAcceleration;

        setXv(bird, xVelocity);
        setYv(bird, yVelocity);
        int repeatOffset = services().zoneRuntimeState() == null
                ? 0 : services().zoneRuntimeState().levelRepeatOffset();
        int nextX = ((xFixed(bird) + xVelocity) >> SUBPIXEL_SHIFT) - repeatOffset;
        int nextY = ((yFixed(bird) + yVelocity) >> SUBPIXEL_SHIFT) & screenYWrap;
        setXFixed(bird, (nextX << SUBPIXEL_SHIFT)
                | ((xFixed(bird) + xVelocity) & 0xFF));
        setYFixed(bird, (nextY << SUBPIXEL_SHIFT)
                | ((yFixed(bird) + yVelocity) & 0xFF));
    }

    /** Exact branch graph of ROM {@code Obj_SuperTailsBirds_Move}. */
    static int verticalAcceleration(int delta, boolean subtractionBorrowed, int velocity) {
        boolean farWrapDirection = subtractionBorrowed ? delta > -0x500 : delta >= 0x500;
        if (farWrapDirection) {
            if (velocity <= -0x1000) {
                return velocity < 0 ? 0x80 : 0x20;
            }
            int acceleration = -0x20;
            return velocity >= 0 ? acceleration * 4 : acceleration;
        }
        if (velocity >= 0x1000) {
            // loc_1A3D0 branches to loc_1A3BC for the full turn
            // (sonic3k.asm:35293-35312).
            return -0x80;
        }
        return velocity < 0 ? 0x80 : 0x20;
    }

    static int orbitDestinationYForTest(int ownerY, int angle, boolean reverseGravity) {
        int yOffset = TrigLookupTable.cosHex(angle) >> 4;
        return ownerY + (reverseGravity ? 0x20 : -0x20) + yOffset;
    }

    static int flyAwayDestinationXForTest(AbstractPlayableSprite owner) {
        return owner.getCentreX() - 0xC0;
    }

    private void tickAnimation(int bird) {
        int timer = animTimer(bird) - 1;
        if (timer < 0) {
            timer = 1;
            setAnim(bird, (anim(bird) + 1) & 1);
        }
        setAnimTimer(bird, timer);
    }

    private boolean decrementSearchDelay(int bird) {
        int delay = delay(bird);
        if (delay == 0) return true;
        setDelay(bird, delay - 1);
        return false;
    }

    private void releaseAllTargets() {
        for (int bird = 0; bird < COUNT; bird++) releaseTarget(bird);
    }

    private void releaseTarget(int bird) {
        setTargetSlot(bird, -1);
        setDelay(bird, SEARCH_DELAY);
    }

    private boolean isReserved(int slot) {
        return slot == targetSlot0 || slot == targetSlot1 || slot == targetSlot2 || slot == targetSlot3;
    }

    private boolean birdIsOnScreen(int bird) {
        int cameraX = services().camera().getX();
        int cameraY = services().camera().getY();
        return x(bird) >= cameraX - OFFSCREEN_MARGIN
                && x(bird) <= cameraX + viewportWidth() + OFFSCREEN_MARGIN
                && y(bird) >= cameraY - OFFSCREEN_MARGIN
                && y(bird) <= cameraY + viewportHeight() + OFFSCREEN_MARGIN;
    }

    @Override public int getX() { return x(0); }
    @Override public int getY() { return y(0); }
    @Override public int getPriorityBucket() { return 1; }
    @Override public boolean isPersistent() { return true; }

    @Override
    public void appendRenderCommands(List<GLCommand> commands) {
        com.openggf.sprites.playable.PlayableMutatorPresentation.drawCommands(owner,
                com.openggf.graphics.SpritePresentation.Part.ATTACHED_EFFECT, commands, this::appendNativeRenderCommands);
    }

    private void appendNativeRenderCommands(List<GLCommand> commands) {
        if (!visible) return;
        var objectServices = tryServices();
        boolean borrowed = BorrowedFormArt.usesDonor(owner);
        if (!initialized && (borrowed || objectServices != null && objectServices.kosinskiModuleQueue() != null)) return;
        PatternSpriteRenderer renderer;
        int palette = -1;
        if (borrowed) {
            renderer = BorrowedFormArt.renderer(services(), owner,
                    Sonic3kObjectArtKeys.SUPER_TAILS_BIRDS, BorrowedFormArt.FLICKIES);
            palette = BorrowedFormArt.palette(owner);
        } else {
            ensureRomArtLoaded();
            renderer = getRenderer(Sonic3kObjectArtKeys.SUPER_TAILS_BIRDS);
        }
        if (renderer == null) return;
        palette = BorrowedSuperTails.flickyLine(owner, palette);
        boolean reverseGravity = services().gameState() != null
                && services().gameState().isReverseGravityActive();
        for (int bird = 0; bird < COUNT; bird++) {
            renderer.drawFrameIndex(anim(bird), x(bird), y(bird), xv(bird) < 0, reverseGravity, palette);
        }
    }

    @Override public void destroy() { ObjectLifetimeOps.expireDynamic(this); }
    @Override public void setVisible(boolean visible) { this.visible = visible; }
    @Override public PlayableEntity boundPlayer() { return owner; }

    private void ensureRomArtLoaded() {
        if (getRenderManager() != null
                && Sonic3kObjectArtProvider.of(getRenderManager().getArtProvider()) instanceof Sonic3kObjectArtProvider provider) {
            provider.ensureStandaloneArtLoaded(Sonic3kObjectArtKeys.SUPER_TAILS_BIRDS);
        }
    }

    /** Package-visible deterministic state used by focused ROM-order tests. */
    record BirdRuntimeState(int x, int y, int xVelocity, int yVelocity,
            int angle, int searchDelay, int targetSlot) {}


    private int x(int i) { return xFixed(i) >> SUBPIXEL_SHIFT; }
    private int y(int i) { return yFixed(i) >> SUBPIXEL_SHIFT; }
    private int xFixed(int i) { return switch (i) { case 0 -> x0; case 1 -> x1; case 2 -> x2; default -> x3; }; }
    private int yFixed(int i) { return switch (i) { case 0 -> y0; case 1 -> y1; case 2 -> y2; default -> y3; }; }
    private int xv(int i) { return switch (i) { case 0 -> xv0; case 1 -> xv1; case 2 -> xv2; default -> xv3; }; }
    private int yv(int i) { return switch (i) { case 0 -> yv0; case 1 -> yv1; case 2 -> yv2; default -> yv3; }; }
    private int angle(int i) { return switch (i) { case 0 -> angle0; case 1 -> angle1; case 2 -> angle2; default -> angle3; }; }
    private int delay(int i) { return switch (i) { case 0 -> delay0; case 1 -> delay1; case 2 -> delay2; default -> delay3; }; }
    private int anim(int i) { return switch (i) { case 0 -> anim0; case 1 -> anim1; case 2 -> anim2; default -> anim3; }; }
    private int animTimer(int i) { return switch (i) { case 0 -> animTimer0; case 1 -> animTimer1; case 2 -> animTimer2; default -> animTimer3; }; }

    private void setXFixed(int i, int v) { switch (i) { case 0 -> x0=v; case 1 -> x1=v; case 2 -> x2=v; default -> x3=v; } }
    private void setYFixed(int i, int v) { switch (i) { case 0 -> y0=v; case 1 -> y1=v; case 2 -> y2=v; default -> y3=v; } }
    private void setXv(int i, int v) { switch (i) { case 0 -> xv0=v; case 1 -> xv1=v; case 2 -> xv2=v; default -> xv3=v; } }
    private void setYv(int i, int v) { switch (i) { case 0 -> yv0=v; case 1 -> yv1=v; case 2 -> yv2=v; default -> yv3=v; } }
    private void setAngle(int i, int v) { switch (i) { case 0 -> angle0=v; case 1 -> angle1=v; case 2 -> angle2=v; default -> angle3=v; } }
    private void setDelay(int i, int v) { switch (i) { case 0 -> delay0=v; case 1 -> delay1=v; case 2 -> delay2=v; default -> delay3=v; } }
    private void setAnim(int i, int v) { switch (i) { case 0 -> anim0=v; case 1 -> anim1=v; case 2 -> anim2=v; default -> anim3=v; } }
    private void setAnimTimer(int i, int v) { switch (i) { case 0 -> animTimer0=v; case 1 -> animTimer1=v; case 2 -> animTimer2=v; default -> animTimer3=v; } }
    private int targetSlot(int i) { return switch (i) { case 0 -> targetSlot0; case 1 -> targetSlot1; case 2 -> targetSlot2; default -> targetSlot3; }; }
    private void setTargetSlot(int i, int v) { switch (i) { case 0 -> targetSlot0=v; case 1 -> targetSlot1=v; case 2 -> targetSlot2=v; default -> targetSlot3=v; } }
}
