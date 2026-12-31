package com.openggf.game.sonic3k.objects;

import com.openggf.audio.GameAudioProfile;
import com.openggf.audio.GameMusic;
import com.openggf.audio.GameSound;
import com.openggf.game.PlayableEntity;
import com.openggf.level.objects.ExplosionObjectInstance;
import com.openggf.level.objects.ObjectAnimationState;
import com.openggf.game.sonic3k.audio.Sonic3kSfx;
import com.openggf.game.sonic3k.constants.Sonic3kAnimationIds;
import com.openggf.graphics.GLCommand;
import com.openggf.graphics.RenderPriority;
import com.openggf.level.objects.AbstractMonitorObjectInstance;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectManagerInternalAccess;
import com.openggf.level.objects.ObjectLifetimeOps;
import com.openggf.level.objects.ObjectRenderManager;
import com.openggf.level.objects.ObjectServices;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.ObjectVisualFacing;
import com.openggf.level.objects.ObjectSpriteSheet;
import com.openggf.level.objects.RewindRecreateContext;
import com.openggf.level.objects.RewindRecreatable;
import com.openggf.level.objects.RomObjectCodePointerProvider;
import com.openggf.level.objects.RomWorldPositionedObject;
import com.openggf.level.objects.SolidContact;
import com.openggf.level.objects.SolidObjectListener;
import com.openggf.level.objects.SolidObjectParams;
import com.openggf.level.objects.TouchListedBeforeRangeTail;
import com.openggf.level.objects.SolidObjectProvider;
import com.openggf.level.objects.SolidRoutineProfile;
import com.openggf.level.objects.SpawnNullableReferenceRewindRecreatable;
import com.openggf.level.objects.SubpixelMotion;
import com.openggf.level.objects.TouchResponseListener;
import com.openggf.level.objects.TouchResponseProfile;
import com.openggf.level.objects.TouchResponseProvider;
import com.openggf.level.objects.TouchResponseResult;
import com.openggf.level.render.PatternSpriteRenderer;
import com.openggf.level.render.SpriteMappingFrame;
import com.openggf.level.render.SpriteMappingPiece;
import com.openggf.physics.ObjectTerrainUtils;
import com.openggf.physics.TerrainCheckResult;
import com.openggf.sprites.NativePositionOps;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.sprites.playable.SecondaryAbility;
import com.openggf.sprites.playable.SuperStateController;
import com.openggf.game.ShieldType;

import java.util.List;
import java.util.logging.Logger;

/**
 * Sonic 3&K Monitor (item box) object.
 * <p>
 * Object ID 0x01. Contains power-ups awarded when broken by the player.
 * Upright S&K monitors break directly when hit by a rolling or gliding/sliding
 * player. Upside-down monitors retain the native knock-loose branch.
 * <p>
 * Subtypes: 0=Eggman, 1=1-Up, 2=Eggman, 3=Rings, 4=SpeedShoes,
 * 5=FireShield, 6=LightningShield, 7=BubbleShield, 8=Invincibility, 9=Super.
 * <p>
 * Reference: docs/skdisasm/sonic3k.asm lines 40482-41035
 */
public class Sonic3kMonitorObjectInstance extends AbstractMonitorObjectInstance
        implements TouchResponseProvider, TouchResponseListener, TouchListedBeforeRangeTail,
        SolidObjectProvider, SolidObjectListener, RomObjectCodePointerProvider, RewindRecreatable,
        RomWorldPositionedObject, ObjectVisualFacing.NonDirectional, com.openggf.level.objects.homing.HomingTargetSource {

    // Obj_Monitor draws box/icon frames and explosion effects without a native horizontal-facing owner.
    private static final Logger LOGGER = Logger.getLogger(Sonic3kMonitorObjectInstance.class.getName());

    // From disassembly: solid params d1=$19, d2=$10, d3=$11
    private static final int SOLID_WIDTH = 0x19;
    private static final int SOLID_D2 = 0x10;
    private static final int SOLID_D3 = 0x11;

    // Map_Monitor frame 11 = broken shell
    private static final int BROKEN_FRAME = 0x0B;

    // Monitor gives 10 rings
    private static final int RING_MONITOR_REWARD = 10;

    // Super monitor gives 50 rings
    private static final int SUPER_RING_REWARD = 50;

    // Icon frame offset: icon mapping frame = type.animId + 1
    // ROM: addq.b #1,d0 (sonic3k.asm line 40739)
    // (Mapping frames: 0=box, 1=eggman, 2=1up, 3=eggman2, 4=rings, ...)
    private static final int ICON_FRAME_OFFSET = 1;

    // Obj_MonitorInit y_radius; distinct from SolidObject d2=$10.
    private static final int Y_RADIUS = 0x0F;

    // Obj_Monitor = 0x0001D566 in the S&K-side ROM.
    private static final int ROM_CODE_POINTER_HIGH_WORD = 0x0001;

    // docs/skdisasm/sonic3k.constants.asm:131-148 define object status bits 3-6
    // as p1/p2 standing and pushing. Obj_MonitorBreak consumes these at
    // docs/skdisasm/sonic3k.asm:40664-40678 to release touching players.
    private static final int P1_STANDING = 1 << 3;
    private static final int P2_STANDING = 1 << 4;
    private static final int P1_PUSHING = 1 << 5;
    private static final int P2_PUSHING = 1 << 6;
    private static final int P1_CONTACT_MASK = P1_STANDING | P1_PUSHING;
    private static final int P2_CONTACT_MASK = P2_STANDING | P2_PUSHING;
    private static final int PLAYER_CONTACT_MASK = P1_CONTACT_MASK | P2_CONTACT_MASK;

    private MonitorType type;
    private ObjectAnimationState animationState;
    private boolean broken;
    private int mappingFrame;
    private boolean encounterRingDisguise;
    private boolean initialized;

    // "Revealed from hidden monitor" mode: pop up with velocity, fall with gravity
    private boolean revealed;
    private boolean fallingFromTouch;
    private final SubpixelMotion.State motion;
    private int solidStatusBits;
    private PlayableEntity p1SolidContact;
    private PlayableEntity p2SolidContact;
    private int p2SolidContactFrame = Integer.MIN_VALUE;
    private PlayableEntity p2RecentlyClearedSolidContact;
    private int p2SolidContactClearedFrame = Integer.MIN_VALUE;
    private boolean pendingBreakContactRelease;

    // Obj_MonitorContents is an independent SST object (MonitorContentsSlot).
    // The inherited icon state runs on the shell only without an object pool.

    public Sonic3kMonitorObjectInstance(ObjectSpawn spawn) {
        this(spawn, spawn.subtype());
    }

    /**
     * Chooses native contents while retaining the canonical immutable placement.
     * Placement persistence compares the whole spawn record, so a content layer
     * must not synthesize another subtype/identity for the shell or its children.
     */
    protected Sonic3kMonitorObjectInstance(ObjectSpawn spawn, int contentSubtype) {
        super(spawn, "Monitor");
        this.type = MonitorType.fromSubtype(contentSubtype);
        this.animationState = new ObjectAnimationState(currentMonitorAnimations(), type.animId, 0);
        this.motion = new SubpixelMotion.State(spawn.x(), spawn.y(), 0, 0, 0, 0);
    }

    /** Internal implementation bridge for the bounded creator factory; native class stays outside the API. */
    public static Sonic3kMonitorObjectInstance withEggmanContents(ObjectSpawn spawn) {
        return new Sonic3kMonitorObjectInstance(java.util.Objects.requireNonNull(spawn, "spawn"), 0);
    }

    @Override
    public Sonic3kMonitorObjectInstance recreateForRewind(RewindRecreateContext ctx) {
        return new Sonic3kMonitorObjectInstance(ctx.spawn());
    }

    /**
     * Activate "revealed from hidden monitor" mode.
     * ROM: loc_83760 — sets y_vel = -$500, transforms to Obj_Monitor routine 2.
     * The monitor pops upward and falls with standard gravity until landing.
     */
    void revealFromHidden(S3kHiddenMonitorInstance marker) {
        // loc_83760 (sonic3k.asm:176171-176183) replaces the routine in
        // the same slot. The new sprite keeps the marker's respawn_addr
        // even as its position changes. Rewind captures this index.
        setRespawnStateIndex(marker.getRespawnStateIndex());
        revealed = true;
        motion.yVel = -0x500;
    }

    @Override
    public int getX() {
        return motion.x;
    }

    @Override
    public int getY() {
        return motion.y;
    }

    @Override
    public void offsetNativePositionWordsPreserveSubpixel(int offsetX, int offsetY) {
        motion.x = (motion.x + offsetX) & 0xFFFF;
        motion.y = (motion.y + offsetY) & 0xFFFF;
    }

    /** Current X position (uses motion state, which tracks spawn for static monitors). */
    private int posX() {
        return motion.x;
    }

    /** Current Y position (uses motion state, which tracks spawn for static monitors). */
    private int posY() {
        return motion.y;
    }

    @Override
    public boolean isPersistent() {
        return revealed || super.isPersistent();
    }

    /**
     * {@code Obj_MonitorMain} calls {@code Add_SpriteToCollisionResponseList}
     * and only then reaches {@code Sprite_OnScreen_Test} through loc_1D61A
     * (sonic3k.asm:40540-40545), so a monitor that leaves range keeps its
     * list entry for the frame it is deleted. A broken shell runs loc_1D61A
     * alone and is never listed.
     */
    @Override
    public boolean publishesTouchResponseBeforeRangeTail() {
        return initialized && !broken;
    }

    @Override
    public boolean shouldStayActiveWhenRemembered() {
        return true;
    }

    @Override
    public int romObjectCodePointerHighWord() {
        // Tails_CPU_interact stores word 0 of the stood-on object SST
        // (docs/skdisasm/sonic3k.asm:26856-26883).
        return ROM_CODE_POINTER_HIGH_WORD;
    }

    @Override
    protected boolean isIconRiseInverted() {
        // Obj_MonitorSpawnIcon copies render_flags; loc_1D7CE/loc_1D83C
        // invert contents velocity and acceleration from bit 1, not world gravity.
        return (spawn.renderFlags() & 2) != 0;
    }

    @Override
    protected boolean delayFirstIconUpdateAfterBreak() {
        // ROM Obj_MonitorBreak allocates Obj_MonitorContents after the current
        // slot, then Obj_MonitorContents init falls through into sub_1D820 on
        // its first execution (docs/skdisasm/sonic3k.asm:40685-40758). Engine
        // touch responses break the shell before the post-physics object pass,
        // so this embedded content must consume that pass rather than skipping it.
        return false;
    }

    private void ensureInitialized() {
        if (initialized) {
            return;
        }
        initialized = true;
        if (services().runPolicy().monitors() == com.openggf.game.arena.MonitorRule.OFF) {
            // Hosted policy: omit the placement without setting its persistent break bit.
            // Content zero cannot implement OFF: its native reward is Robotnik/Eggman.
            ObjectLifetimeOps.deleteNoRespawn(this);
            return;
        }


        // Check persistence: if previously broken, spawn as broken shell
        ObjectManager objectManager = services().objectManager();
        boolean previouslyBroken = objectManager != null && objectManager.isRemembered(spawn);
        this.broken = previouslyBroken;

        // Initialize animation: animId = subtype
        int initialAnim = encounterRingDisguise ? 3 : type.animId;
        int initialFrame = broken ? BROKEN_FRAME : 0;
        this.animationState = new ObjectAnimationState(currentMonitorAnimations(), initialAnim, initialFrame);
        this.mappingFrame = initialFrame;
        if (broken) {
            effectApplied = true;
        }
    }

    @Override public com.openggf.level.objects.ObjectPresentationMetadata presentationMetadata() {
        return broken ? com.openggf.level.objects.ObjectPresentationMetadata.NONE
                : new com.openggf.level.objects.ObjectPresentationMetadata(
                        com.openggf.level.objects.ObjectPresentationMetadata.Role.PICKUP, posX(), posY());
    }

    /** Encounter presentation only: the native Eggman payload and break lifecycle remain intact. */
    public void disguiseEncounterAsRingMonitor() { encounterRingDisguise = true; }

    private com.openggf.sprites.animation.SpriteAnimationSet currentMonitorAnimations() {
        var ctx = tryServices();
        ObjectRenderManager renderManager = ctx != null ? ctx.renderManager() : null;
        return renderManager != null ? renderManager.getMonitorAnimations() : null;
    }

    @Override
    public void update(int vIntRunCount, PlayableEntity playerEntity) {
        ensureInitialized();
        if (isDestroyed()) return;
        expireRecentlyClearedP2Contact(vIntRunCount);
        AbstractPlayableSprite player = (AbstractPlayableSprite) playerEntity;
        if ((revealed || fallingFromTouch) && !broken) {
            updateRevealed();
        } else {
            motion.y = mountedY(motion.y);
        }
        if (!broken) {
            // Obj_MonitorMain (sonic3k.asm:40525-40542) animates after both
            // solid checks. Only a new frame at loc_1AC00 (sonic3k.asm:36206-36216)
            // clears the fraction inherited by a later GetSineCosine.
            animationState.updateNativeSprite(() -> {
                var objects = services().objectManager();
                if (objects != null) ObjectManagerInternalAccess.publishSineCosineInputFraction(objects, 0);
            });
            mappingFrame = animationState.getMappingFrame();
            return;
        }
        if (pendingBreakContactRelease) {
            pendingBreakContactRelease = false;
            releaseTouchingPlayersOnBreak(player, vIntRunCount);
        }
        updateIcon();
    }

    /** Obj_MonitorFall / Obj_MonitorFallUpsideDown: render Y-flip owns gravity. */
    private void updateRevealed() {
        boolean upsideDown = (spawn.renderFlags() & 2) != 0;
        SubpixelMotion.moveSprite(motion, upsideDown ? -0x38 : 0x38);
        motion.yVel = (short) motion.yVel;
        motion.y &= 0xFFFF;
        // The upright path includes zero velocity; the inverted path excludes it.
        if (upsideDown ? motion.yVel < 0 : motion.yVel >= 0) {
            TerrainCheckResult surface = upsideDown
                    ? ObjectTerrainUtils.checkCeilingDist(motion.x, motion.y, Y_RADIUS)
                    : ObjectTerrainUtils.checkFloorDist(motion.x, motion.y, Y_RADIUS);
            if (surface.distance() <= 0) {
                motion.y = (motion.y + (upsideDown ? -surface.distance() : surface.distance())) & 0xFFFF;
                motion.yVel = 0;
                revealed = false;
                fallingFromTouch = false;
            }
        }
    }

    /** Touch_Monitor: the knock-loose branch precedes the break/player-slot gates. */
    @Override
    public void onTouchResponse(PlayableEntity playerEntity, TouchResponseResult result, int frameCounter) {
        ensureInitialized();
        if (isDestroyed()) return;
        AbstractPlayableSprite player = (AbstractPlayableSprite) playerEntity;
        if (broken || player == null) {
            return;
        }

        // Touch_Monitor.normalgravity/.checkfall (sonic3k.asm:20836-20887).
        // Layout Y-flip initializes both status and render_flags bit 1. Unlike
        // upright S&K monitors, flipped monitors can still be knocked loose.
        // Reverse gravity mirrors only the direction test, not the stored speed.
        int worldYVelocity = player.getYSpeed();
        if (services().gameState() != null && services().gameState().isReverseGravityActive()) {
            worldYVelocity = (short) -worldYVelocity;
        }
        if ((spawn.renderFlags() & 2) != 0 && worldYVelocity > 0) {
            // addi.w #$10 followed by unsigned cmp/bhs, including word wrap.
            if (((player.getCentreY() + 0x10) & 0xFFFF) < (posY() & 0xFFFF)) {
                player.setYSpeed((short) -player.getYSpeed());
                motion.yVel = -0x180;
                fallingFromTouch = true;
            }
            return;
        }

        // Touch_Monitor.checkdestroy rejects Player_2 outside competition mode.
        if (player.isCpuControlled()) {
            return;
        }

        if (!breaksUprightMonitor(player)) {
            return;
        }

        // Negate player's Y-speed: neg.w y_vel(a0)
        player.setYSpeed((short) -player.getYSpeed());

        breakMonitor(player, frameCounter);
    }

    /**
     * Break the monitor: spawn explosion, start icon rising, mark persistence.
     * ROM: Obj_MonitorSpawnIcon (sonic3k.asm:40685-40710).
     */
    private void breakMonitor(AbstractPlayableSprite player, int frameCounter) {
        broken = true;

        // Touch_Monitor selects Obj_MonitorBreak during the player slot; the
        // contact-bit release runs later when the monitor's own SST slot is
        // dispatched. Deferring prevents an earlier HCZ block slot from
        // re-landing a released sidekick in the same frame.
        pendingBreakContactRelease = true;

        // Obj_MonitorSpawnIcon (sonic3k.asm:40707-40711) only remembers
        // the shell if it has a respawn address. A dynamically allocated
        // monitor without a layout owner cannot break a nearby placement.
        ObjectManager objectManager = services().objectManager();
        ObjectManagerInternalAccess.rememberActiveShell(objectManager, this);

        mappingFrame = BROKEN_FRAME;

        spawnMonitorContents(objectManager, player);

        // Spawn explosion
        ObjectRenderManager renderManager = services().renderManager();
        if (renderManager != null && objectManager != null
                && renderManager.getExplosionRenderer() != null) {
            // ROM Obj_MonitorSpawnIcon creates Obj_MonitorContents, then
            // Obj_Explosion, with AllocateObjectAfterCurrent both times
            // Obj_MonitorSpawnIcon (sonic3k.asm:40685-40710), allocator
            // AllocateObjectAfterCurrent (sonic3k.asm:37957-37972).
            objectManager.addDynamicObjectAfterSlot(
                    new ExplosionObjectInstance(0x27, posX(), posY(), renderManager),
                    getSlotIndex());
        }
        // ROM: Obj_Explosion loc_1E61A plays sfx_Break ($3D)
        services().playSfx(Sonic3kSfx.BREAK.id);
    }

    private void spawnMonitorContents(ObjectManager objectManager, AbstractPlayableSprite player) {
        if (objectManager == null) {
            // Unmanaged harnesses have no SST pool to allocate from; the shell
            // runs the same contents routine through its inherited icon state.
            startIconRise(posY(), player);
            return;
        }
        // Obj_MonitorSpawnIcon: AllocateObjectAfterCurrent creates an independent
        // Obj_MonitorContents copying x/y, anim, render_flags and the breaking
        // player (docs/skdisasm/sonic3k.asm:40645-40657). The shell can be broken
        // by TouchResponse before ObjectManager executes its slot, so the sibling
        // allocation anchors to this monitor's SST slot. The contents do not
        // belong to the shell: its offscreen delete (loc_1D61A) leaves them running.
        MonitorType contentsType = type;
        spawnAfterCurrentSibling(() -> {
            MonitorContentsSlot contents = new MonitorContentsSlot(buildSpawnAt(posX(), posY()), player);
            // Obj_MonitorSpawnIcon copies the shell's anim, which may differ from
            // the placement subtype when a content override chose it.
            contents.type = contentsType;
            return contents;
        });
    }

    /**
     * Apply the monitor's power-up effect.
     * ROM: off_1D87C branch table (docs/skdisasm/sonic3k.asm:40794-40805)
     */
    @Override
    protected void applyPowerup(PlayableEntity playerEntity) {
        awardContents(type, playerEntity, services(), posX());
    }

    private static void awardContents(MonitorType type, PlayableEntity playerEntity, ObjectServices services,
                                      int sourceX) {
        AbstractPlayableSprite player = (AbstractPlayableSprite) playerEntity;
        switch (type) {
            case EGGMAN, EGGMAN_2 -> {
                // Monitor_Give_Eggman (sonic3k.asm:40808-40810) dispatches this effect.
                // sub_24280 (sonic3k.asm:49245-49262) gates damage before subtracting
                // the current 8:8 y_vel from the full 16:16 y_pos.
                if (!player.getInvulnerable()) {
                    NativePositionOps.addYPos16_16(player, -(player.getYSpeed() << 8));
                    if (player.isCpuControlled()) {
                        player.applyHurt(sourceX);
                    } else {
                        player.applyHurtOrDeath(sourceX, false, player.getRingCount() > 0);
                    }
                }
            }
            case ONE_UP -> {
                services.gameState().addLife();
                services.playMusic(GameMusic.EXTRA_LIFE);
            }
            case RINGS -> {
                if (!com.openggf.game.mutators.LevelMutatorPolicyAccess.ringsAllowed(services)) return;
                player.addRings(RING_MONITOR_REWARD);
                services.playSfx(GameSound.RING);
            }
            case SPEED_SHOES -> {
                player.giveSpeedShoes();
                GameAudioProfile audioProfile = services.audioManager().getAudioProfile();
                if (audioProfile != null) {
                    // S3K monitor code writes 8 directly to zTempoSpeedup;
                    // E2/E3 are unrelated driver commands.
                    services.audioManager().setSpeedMultiplier(
                            services.audioManager().getAudioRules().speedShoesMultiplier());
                }
            }
            case FIRE_SHIELD -> {
                player.giveShield(ShieldType.FIRE);
                services.playSfx(GameSound.FIRE_SHIELD);
            }
            case LIGHTNING_SHIELD -> {
                player.giveShield(ShieldType.LIGHTNING);
                services.playSfx(GameSound.LIGHTNING_SHIELD);
            }
            case BUBBLE_SHIELD -> {
                player.giveShield(ShieldType.BUBBLE);
                services.playSfx(GameSound.BUBBLE_SHIELD);
            }
            case INVINCIBILITY -> {
                // Native Super_Sonic_Knux_flag / Super_Tails_flag belong to the active
                // primary character, even when the monitor recipient is a sidekick.
                var primary = services.playerQuery().mainPlayerOrNull();
                boolean primaryPowered = primary instanceof AbstractPlayableSprite sprite
                        ? sprite.isSuperSonic() : player.isSuperSonic();
                if (!primaryPowered) {
                    player.giveInvincibility();
                    // Monitor_Give_Invincibility preserves boss/countdown music (air_left <= 12).
                    var gameState = services.gameState();
                    var drowning = player.getDrowningController();
                    boolean locked = gameState != null && gameState.getCurrentBossId() != 0;
                    if (services.levelEventProvider() instanceof com.openggf.game.sonic3k.Sonic3kLevelEventManager events) {
                        locked = events.bossLocksPowerUpMusic(locked);
                    }
                    if (!locked && !com.openggf.level.AuthoredRules.bossFight(services.levelManager())
                            && (drowning == null || drowning.getRemainingAir() > 12)) {
                        services.playMusic(GameMusic.INVINCIBILITY);
                    }
                }
            }
            case SUPER -> {
                if (com.openggf.game.mutators.LevelMutatorPolicyAccess.ringsAllowed(services)) player.addRings(SUPER_RING_REWARD);
                SuperStateController superState = player.getSuperStateController();
                if (superState != null && superState.activateFromMonitor()) {
                    LOGGER.info("Super monitor collected - transformation started");
                } else {
                    LOGGER.info("Super monitor collected");
                }
            }
        }
    }

    @Override
    public void appendRenderCommands(List<GLCommand> commands) {
        ObjectRenderManager renderManager = services().renderManager();
        PatternSpriteRenderer renderer = renderManager != null ? renderManager.getMonitorRenderer() : null;
        boolean hasRenderer = renderer != null && renderer.isReady();

        if (hasRenderer) {
            // Draw monitor body (broken shell or animated frame)
            int frameIndex = broken ? BROKEN_FRAME : mappingFrame;
            renderer.drawFrameIndex(frameIndex, posX(), posY(),
                    (spawn.renderFlags() & 1) != 0, (spawn.renderFlags() & 2) != 0);
        } else {
            // Fallback: full box when intact, half-height shell when broken
            appendFallbackBox(commands, broken);
        }

        // Unmanaged shells draw the contents they run in place.
        if (iconActive) {
            appendContentsIcon(commands, renderManager, type, posX(), iconSubY >> 8, spawn.renderFlags());
        }
    }

    /**
     * Draws the rising contents: loc_1D7FC selects Map_Monitor frame anim+1
     * and points mappings at its first piece (docs/skdisasm/sonic3k.asm:40742-40751).
     */
    private static void appendContentsIcon(List<GLCommand> commands, ObjectRenderManager renderManager,
            MonitorType type, int x, int y, int renderFlags) {
        PatternSpriteRenderer renderer = renderManager != null ? renderManager.getMonitorRenderer() : null;
        if (renderer == null || !renderer.isReady()) {
            // Fallback: small box for rising icon
            appendFallbackIcon(commands, x, y);
            return;
        }
        int iconFrame = type.animId + ICON_FRAME_OFFSET;
        ObjectSpriteSheet sheet = renderManager.getMonitorSheet();
        if (iconFrame >= 0 && sheet != null && iconFrame < sheet.getFrameCount()) {
            SpriteMappingFrame frame = sheet.getFrame(iconFrame);
            if (frame != null && !frame.pieces().isEmpty()) {
                // Draw only the first piece (the icon overlay, not the box base)
                SpriteMappingPiece iconPiece = frame.pieces().get(0);
                renderer.drawPieces(List.of(iconPiece), x, y,
                        (renderFlags & 1) != 0, (renderFlags & 2) != 0);
            }
        }
    }

    private void appendFallbackBox(List<GLCommand> commands, boolean isBroken) {
        int cx = posX();
        int cy = posY();
        int half = 0x0E;
        int left = cx - half;
        int right = cx + half;
        // Broken shell: bottom half only (y to y+half)
        int top = isBroken && !isIconRiseInverted() ? cy : cy - half;
        int bottom = isBroken && isIconRiseInverted() ? cy : cy + half;
        float r = isBroken ? 0.6f : 0.4f;
        float g = isBroken ? 0.6f : 0.9f;
        float b = isBroken ? 0.6f : 1.0f;
        appendWireRect(commands, left, top, right, bottom, r, g, b);
    }

    private static void appendFallbackIcon(List<GLCommand> commands, int cx, int cy) {
        int half = 6;
        appendWireRect(commands, cx - half, cy - half, cx + half, cy + half,
                1.0f, 1.0f, 0.4f);
    }

    private static void appendWireRect(List<GLCommand> commands,
            int left, int top, int right, int bottom,
            float r, float g, float b) {
        commands.add(new GLCommand(GLCommand.CommandType.VERTEX2I, -1, GLCommand.BlendType.SOLID, r, g, b, left, top, 0, 0));
        commands.add(new GLCommand(GLCommand.CommandType.VERTEX2I, -1, GLCommand.BlendType.SOLID, r, g, b, right, top, 0, 0));
        commands.add(new GLCommand(GLCommand.CommandType.VERTEX2I, -1, GLCommand.BlendType.SOLID, r, g, b, right, top, 0, 0));
        commands.add(new GLCommand(GLCommand.CommandType.VERTEX2I, -1, GLCommand.BlendType.SOLID, r, g, b, right, bottom, 0, 0));
        commands.add(new GLCommand(GLCommand.CommandType.VERTEX2I, -1, GLCommand.BlendType.SOLID, r, g, b, right, bottom, 0, 0));
        commands.add(new GLCommand(GLCommand.CommandType.VERTEX2I, -1, GLCommand.BlendType.SOLID, r, g, b, left, bottom, 0, 0));
        commands.add(new GLCommand(GLCommand.CommandType.VERTEX2I, -1, GLCommand.BlendType.SOLID, r, g, b, left, bottom, 0, 0));
        commands.add(new GLCommand(GLCommand.CommandType.VERTEX2I, -1, GLCommand.BlendType.SOLID, r, g, b, left, top, 0, 0));
    }

    // -- Collision interfaces --

    // From disassembly: obColType = $46; cleared to 0 when broken (line 40642)
    @Override
    public int getCollisionFlags() {
        return broken ? 0 : 0x46;
    }

    @Override
    public boolean publishesTouchResponseListEntryThisFrame() {
        // Obj_MonitorMain (sonic3k.asm:40525-40545) registers the live monitor.
        // Obj_MonitorAnimate (sonic3k.asm:40548-40556) draws the broken shell.
        return !broken;
    }

    @Override
    public int getCollisionProperty() {
        return 0;
    }

    @Override
    public TouchResponseProfile getTouchResponseProfile() {
        return TouchResponseProfile.fromProvider(this);
    }

    @Override
    public TouchResponseProfile getTouchResponseProfile(boolean multiRegionSource) {
        return TouchResponseProfile.fromProvider(this, multiRegionSource);
    }

    @Override
    public boolean requiresContinuousTouchCallbacks() {
        // ROM TouchResponse polls Obj_Monitor every frame. The first overlap can
        // see status.player.rolling before anim reaches AniIDSonAni_Roll, so keep
        // rechecking while the player remains inside the monitor touch box.
        return true;
    }

    // Obj_MonitorInit sets width_pixels=$0E independently of the $19
    // horizontal extent passed to the solid routine (sonic3k.asm:40499-40510).
    @Override
    public int getOnScreenHalfWidth() {
        return 0x0E;
    }

    // SolidObject_Monitor_SetValues uses d1=$19, d2=$10 and d3=$11.
    @Override
    public SolidObjectParams getSolidParams() {
        return uprightBounds();
    }

    static SolidObjectParams uprightBounds() {
        return SolidObjectParams.of(SOLID_WIDTH, SOLID_D2, SOLID_D3);
    }

    @Override
    public boolean preservesObjectManagedRideWhileNotSolidFor(PlayableEntity player) {
        // Monitor_ChkOverEdge (sonic3k.asm:40640-40660) keeps a grounded
        // rider inside the span. loc_1E1CA (sonic3k.asm:41712-41726) then
        // skips position writes while the rider has signed object control.
        return !broken && player instanceof AbstractPlayableSprite sprite
                && sprite.isObjectControlled() && !sprite.isObjectControlAllowsCpu();
    }

    @Override
    public boolean isSolidFor(PlayableEntity playerEntity) {
        AbstractPlayableSprite player = (AbstractPlayableSprite) playerEntity;
        if (broken) {
            return false;
        }
        if (player == null) {
            return true;
        }
        // ROM: SolidObject_Monitor_SonicKnux and SolidObject_Monitor_Tails both
        // open with `btst d6,status(a0) / bne Monitor_ChkOverEdge`
        // (docs/skdisasm/sonic3k.asm:40599-40602,40623-40625). When the monitor's
        // own p1/p2 standing bit is already set, the ROM jumps straight to the
        // continued-ride edge test and NEVER evaluates the roll-anim, Knuckles
        // glide or competition-mode exemptions below. A rider who starts rolling
        // while standing on a monitor therefore keeps the ride: Monitor_ChkOverEdge
        // (sonic3k.asm:40634-40652) releases them only on Status_InAir or on
        // leaving the horizontal span. Re-testing the acquire-time exemptions on
        // every frame unseats the rider on the roll-entry frame, which the ROM
        // does not do.
        // The object-side bit is mirrored by the rider's own Status_OnObj: both are
        // set together in RideObject_SetRide (sonic3k.asm:42067-42081) and cleared
        // together in Monitor_ChkOverEdge (:40653-40657), so require both.
        ObjectManager solidObjectManager = services().objectManager();
        if (player.isOnObject() && solidObjectManager != null
                && solidObjectManager.getRidingObject(player) == this) {
            return true;
        }
        if (player.isCpuControlled()) {
            // ROM: SolidObject_Monitor_Tails branches directly to SolidObject_cont
            // outside competition mode before testing the roll anim
            // (docs/skdisasm/sonic3k.asm:40623-40630).
            return true;
        }
        // ROM: SolidObject_Monitor_SonicKnux (docs/skdisasm/sonic3k.asm:40607-40613)
        // also returns non-solid for Knuckles gliding (double_jump_flag==1) or
        // sliding after gliding (==3), after the roll-anim check.
        if (isKnucklesGlidingOrSliding(player)) {
            return false;
        }
        // ROM: SolidObject_Monitor_SonicKnux tests anim(a1) == AniIDSonAni_Roll,
        // not the broader rolling status bit (docs/skdisasm/sonic3k.asm:40599-40612).
        return player.getAnimationId() != Sonic3kAnimationIds.ROLL.id();
    }

    // Touch_Monitor (sonic3k.asm:20836-20910) checks vertical direction
    // only for inverted boxes. Upright boxes accept Roll (the animation,
    // which can lag the status bit), a glide or a slide from either side.
    static boolean breaksUprightMonitor(AbstractPlayableSprite player) {
        return player.getAnimationId() == Sonic3kAnimationIds.ROLL.id() || isKnucklesGlidingOrSliding(player);
    }

    /**
     * ROM parity for the monitor's Knuckles glide/slide exemptions, shared by
     * the solid gate ({@code SolidObject_Monitor_SonicKnux},
     * docs/skdisasm/sonic3k.asm:40607-40613) and the break gate
     * ({@code Touch_Monitor.checkdestroy}, docs/skdisasm/sonic3k.asm:20894-20902)
     * -- both test {@code character_id==2} then {@code double_jump_flag} 1
     * (gliding) or 3 (sliding after gliding). Gated on the GLIDE secondary
     * ability so Sonic's insta-shield {@code double_jump_flag==1}
     * (InstaShieldObjectInstance) never qualifies.
     */
    private static boolean isKnucklesGlidingOrSliding(AbstractPlayableSprite player) {
        if (player.getSecondaryAbility() != SecondaryAbility.GLIDE) {
            return false;
        }
        int djf = player.getDoubleJumpFlag();
        return djf == 1 || djf == 3;
    }

    @Override
    public boolean hasMonitorSolidity() {
        return false;
    }

    @Override
    public int getMonitorSolidObjectVerticalOffset() {
        // ROM: SolidObject_Monitor_SonicKnux falls through to SolidObject_cont
        // (docs/skdisasm/sonic3k.asm:40599-40616), whose normal-gravity path
        // adds +4 before the d2/y_radius overlap check (lines 41429-41432).
        return 4;
    }

    @Override
    public boolean usesInclusiveRightEdge() {
        // ROM SolidObject_cont rejects with bhi after comparing relX against
        // width*2, so the exact right edge remains a zero-distance side contact.
        // HCZ1 trace frame 97 depends on that contact setting Status_Push while
        // Sonic is pinned against the monitor.
        return true;
    }

    @Override
    public boolean zeroXSpeedStopsOnLeftSideContact() {
        // S3K SolidObject_cont's player-left branch reaches loc_1E056 when
        // x_vel is zero: only a negative velocity takes the skip branch
        // (docs/skdisasm/sonic3k.asm:41513-41531). This also publishes the
        // wall-cling status_tertiary flag used by later controller slots.
        return true;
    }

    @Override
    public SolidRoutineProfile getSolidRoutineProfile() {
        // S3K monitor wrappers gate roll-animation hits, then branch into the
        // shared SolidObject_cont side/top classifier (docs/skdisasm/sonic3k.asm:
        // 40559-40590, 41394-41632). That normal classifier is required for
        // P2 side contact to win over top landing when horizontal penetration is
        // smaller, e.g. CNZ f11061 against the monitor at $1A50,$00D0.
        return SolidRoutineProfile.fullSolid(false, usesInclusiveRightEdge(), bypassesOffscreenSolidGate());
    }

    @Override
    public boolean bypassesOffscreenSolidGate() {
        // Obj_MonitorMain calls SolidObject_Monitor_Tails for Player_2, which branches
        // straight to SolidObject_cont without SolidObjectFull's Player_2 render_flags
        // test (sonic3k.asm:40526-40540, 40628-40636). An off-screen CPU Tails still
        // lands on the monitor (soz_completerun row 18642).
        return true;
    }

    @Override
    public boolean usesStickyContactBuffer() {
        // Monitors are static objects — the sticky buffer is only needed for
        // moving platforms to compensate for execution-order jitter. Using it
        // here would extend riding bounds 16px beyond the ROM's ExitPlatform width.
        return false;
    }

    @Override
    public void setPlayerPushing(PlayableEntity player, boolean pushing) {
        if (player == null) {
            return;
        }
        int bit = player.isCpuControlled() ? P2_PUSHING : P1_PUSHING;
        if (pushing) {
            solidStatusBits |= bit;
            rememberSolidContactPlayer(player, Integer.MIN_VALUE);
        } else {
            solidStatusBits &= ~bit;
        }
    }

    @Override
    public void onSolidContact(PlayableEntity playerEntity, SolidContact contact, int frameCounter) {
        if (playerEntity == null || contact == null) {
            return;
        }
        int standingBit = playerEntity.isCpuControlled() ? P2_STANDING : P1_STANDING;
        if (contact.standing()) {
            solidStatusBits |= standingBit;
            rememberSolidContactPlayer(playerEntity, frameCounter);
        } else {
            solidStatusBits &= ~standingBit;
        }
    }

    @Override
    public void onSolidContactCleared(PlayableEntity playerEntity, int frameCounter) {
        if (playerEntity == null) {
            return;
        }
        if (!playerEntity.isCpuControlled()) {
            // ROM: Monitor_ChkOverEdge's .notonmonitor arm does
            // `bclr d6,status(a0)` (docs/skdisasm/sonic3k.asm:40653-40657), so a
            // rider who leaves the monitor clears the object's OWN p1_standing
            // bit immediately. Leaving it latched makes a later Obj_MonitorBreak
            // (:40668-40674) force Status_InAir on a player who is nowhere near
            // the monitor. Only the standing bit is cleared here; p1_pushing is
            // maintained separately by setPlayerPushing, matching the ROM's
            // independent pushing_mask.
            solidStatusBits &= ~P1_STANDING;
            return;
        }

        // ROM: the sidekick monitor path uses p2_standing_bit (sonic3k.asm:
        // 40492-40494), and Obj_MonitorBreak releases P2 only if p2_standing or
        // p2_pushing is still set (40624-40638). MGZ aux at F342 has the monitor
        // status clear while Tails remains grounded, so clear stale engine-side P2
        // bookkeeping on no-contact without disturbing the P1 break-release path.
        solidStatusBits &= ~P2_CONTACT_MASK;
        if (p2SolidContact == playerEntity) {
            if (p2SolidContactFrame == frameCounter) {
                p2RecentlyClearedSolidContact = p2SolidContact;
                p2SolidContactClearedFrame = frameCounter;
            }
            p2SolidContact = null;
            p2SolidContactFrame = Integer.MIN_VALUE;
        }
    }

    @Override
    public int getPriorityBucket() {
        return RenderPriority.clamp(3);
    }

    private void rememberSolidContactPlayer(PlayableEntity player, int frameCounter) {
        if (player.isCpuControlled()) {
            p2SolidContact = player;
            p2SolidContactFrame = frameCounter;
            p2RecentlyClearedSolidContact = null;
            p2SolidContactClearedFrame = Integer.MIN_VALUE;
        } else {
            p1SolidContact = player;
        }
    }

    private void releaseTouchingPlayersOnBreak(AbstractPlayableSprite breaker, int vIntRunCount) {
        int contactBits = solidStatusBits & PLAYER_CONTACT_MASK;
        PlayableEntity sameFrameClearedP2Contact = p2SolidContactClearedFrame == vIntRunCount
                ? p2RecentlyClearedSolidContact
                : null;
        PlayableEntity inferredP2Contact = inferSidekickMonitorStandingBitOnBreak();
        if (contactBits == 0 && sameFrameClearedP2Contact == null && inferredP2Contact == null) {
            return;
        }

        // ROM: Obj_MonitorBreak checks standing_mask|pushing_mask, then applies
        // andi.b #$D7 plus Status_InAir for P1/P2 before spawning the icon/explosion
        // (docs/skdisasm/sonic3k.asm:40664-40678). This covers MGZ F239 where
        // Touch_Monitor sets routine=4 while the monitor still has p1_pushing set.
        if ((contactBits & P1_CONTACT_MASK) != 0) {
            releasePlayerFromBrokenMonitor(p1SolidContact != null ? p1SolidContact : breaker);
        }
        if ((contactBits & P2_CONTACT_MASK) != 0 && p2SolidContact != null) {
            releasePlayerFromBrokenMonitor(p2SolidContact);
        } else if (sameFrameClearedP2Contact != null) {
            releasePlayerFromBrokenMonitor(sameFrameClearedP2Contact);
        } else if (inferredP2Contact != null) {
            releasePlayerFromBrokenMonitor(inferredP2Contact);
        }
        solidStatusBits &= ~PLAYER_CONTACT_MASK;
        p2RecentlyClearedSolidContact = null;
        p2SolidContactClearedFrame = Integer.MIN_VALUE;
    }

    private PlayableEntity inferSidekickMonitorStandingBitOnBreak() {
        List<PlayableEntity> sidekicks = services().playerQuery().sidekicks();
        if (sidekicks == null || sidekicks.isEmpty()) {
            return null;
        }
        for (PlayableEntity sidekick : sidekicks) {
            if (sidekick != null && sidekick.isCpuControlled() && isWithinMonitorStandingBitBounds(sidekick)) {
                return sidekick;
            }
        }
        return null;
    }

    private boolean isWithinMonitorStandingBitBounds(PlayableEntity sidekick) {
        int relX = sidekick.getCentreX() - posX() + SOLID_WIDTH;
        int maxRelXInclusive = SOLID_WIDTH * 2;
        if (relX < 0 || relX > maxRelXInclusive) {
            return false;
        }
        return Math.abs(sidekick.getCentreY() - posY()) <= SOLID_D3;
    }

    private void expireRecentlyClearedP2Contact(int vIntRunCount) {
        if (p2RecentlyClearedSolidContact != null && p2SolidContactClearedFrame != vIntRunCount) {
            p2RecentlyClearedSolidContact = null;
            p2SolidContactClearedFrame = Integer.MIN_VALUE;
        }
    }

    private void releasePlayerFromBrokenMonitor(PlayableEntity player) {
        if (player == null) {
            return;
        }
        player.setOnObject(false);
        player.setPushing(false);
        player.setAir(true);
    }

    /**
     * Obj_MonitorContents (docs/skdisasm/sonic3k.asm:40672-40782, 41032-41035).
     * Obj_MonitorSpawnIcon allocates it as an independent object, so the broken
     * shell's offscreen delete does not reach it. loc_1D7CE falls through into
     * sub_1D820 on its first execution; loc_1D850 awards the breaking player and
     * loc_1DB2E deletes it only when anim_frame_timer goes negative.
     */
    private static final class MonitorContentsSlot extends AbstractMonitorObjectInstance
            implements SpawnNullableReferenceRewindRecreatable, RomWorldPositionedObject {
        // loc_1D7CE: move.w #$180,priority(a0).
        private static final int PRIORITY_BUCKET = RenderPriority.fromS3kWord(0x180);

        private MonitorType type;

        /** Rewind recreates with a null breaker; scalar restore replaces type, rise and timer. */
        private MonitorContentsSlot(ObjectSpawn spawn, PlayableEntity breaker) {
            super(spawn, "MonitorContents");
            this.type = MonitorType.fromSubtype(spawn.subtype());
            startIconRise(spawn.y(), breaker);
        }

        /** Rewind probe constructor. */
        private MonitorContentsSlot(ObjectSpawn spawn) {
            this(spawn, null);
        }

        @Override
        public void setDestroyed(boolean destroyed) {
            super.setDestroyed(destroyed);
            if (destroyed) {
                // Obj_MonitorSpawnIcon skips contents initialization when
                // AllocateObjectAfterCurrent fails (sonic3k.asm:40680-40691).
                // A rejected Java construction must retain neither a routine
                // nor the breaking player, even before the next object pass.
                iconActive = false;
                effectTarget = null;
            }
        }

        @Override
        public boolean isPersistent() {
            // loc_1D81A/loc_1DB2E only draw; nothing in Obj_MonitorContents
            // deletes it offscreen, only the award timer.
            return true;
        }

        @Override
        protected boolean isIconRiseInverted() {
            // loc_1D7CE/sub_1D820 test render_flags bit 1 copied from the shell.
            return (spawn.renderFlags() & 2) != 0;
        }

        @Override
        public void update(int vIntRunCount, PlayableEntity player) {
            updateIcon();
            updateDynamicSpawn(getX(), getY());
        }

        @Override
        protected void applyPowerup(PlayableEntity player) {
            awardContents(type, player, services(), getX());
        }

        @Override
        protected void onIconDeactivated() {
            ObjectLifetimeOps.expireDynamic(this);
        }

        @Override
        public int getY() {
            return iconSubY >> 8;
        }

        @Override
        public void offsetNativePositionWordsPreserveSubpixel(int offsetX, int offsetY) {
            // loc_1D7CE sets render_flags bit 2, so transitions move x_pos/y_pos;
            // the rise keeps its y subpixel byte in iconSubY.
            iconSubY = ((((iconSubY >> 8) + offsetY) & 0xFFFF) << 8) | (iconSubY & 0xFF);
            updateDynamicSpawn((getX() + offsetX) & 0xFFFF, getY());
        }

        @Override
        public int getPriorityBucket() {
            return PRIORITY_BUCKET;
        }

        @Override
        public boolean isHighPriority() {
            // loc_1D7CE: make_art_tile(ArtTile_Monitors,0,1) sets the art-word priority bit.
            return true;
        }

        @Override
        public void appendRenderCommands(List<GLCommand> commands) {
            if (isDestroyed() || !iconActive) {
                return;
            }
            ObjectServices ctx = tryServices();
            appendContentsIcon(commands, ctx != null ? ctx.renderManager() : null,
                    type, getX(), getY(), spawn.renderFlags());
        }
    }

    /**
     * S3K Monitor subtypes.
     * Mapping: 0=Eggman, 1=1-Up, 2=Eggman, 3=Rings, 4=SpeedShoes,
     * 5=FireShield, 6=LightningShield, 7=BubbleShield, 8=Invincibility, 9=Super.
     */
    private enum MonitorType {
        EGGMAN(0),
        ONE_UP(1),
        EGGMAN_2(2),
        RINGS(3),
        SPEED_SHOES(4),
        FIRE_SHIELD(5),
        LIGHTNING_SHIELD(6),
        BUBBLE_SHIELD(7),
        INVINCIBILITY(8),
        SUPER(9);

        /** Animation ID (also used for subtype matching). */
        private final int animId;

        MonitorType(int animId) {
            this.animId = animId;
        }

        static MonitorType fromSubtype(int subtype) {
            int value = subtype & 0xF;
            for (MonitorType t : values()) {
                if (t.animId == value) {
                    return t;
                }
            }
            return EGGMAN;
        }
    }
    /** Homing: an intact monitor; the native roll contact breaks it. */
    @Override public com.openggf.level.objects.homing.HomingTarget homingTarget(com.openggf.game.PlayableEntity player) {
        return broken ? null : com.openggf.level.objects.HomingTargets.at(this, com.openggf.level.objects.homing.HomingTargetKind.BREAKABLE);
    }
}
