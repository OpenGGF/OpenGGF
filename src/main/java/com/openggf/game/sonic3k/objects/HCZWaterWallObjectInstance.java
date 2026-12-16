package com.openggf.game.sonic3k.objects;

import com.openggf.level.objects.ObjectVisualFacing;

import com.openggf.game.sonic3k.resources.S3kRuntimeArtCoordinator;

import com.openggf.debug.DebugRenderContext;
import com.openggf.game.PlayableEntity;
import com.openggf.game.sonic3k.Sonic3kObjectArtKeys;
import com.openggf.game.sonic3k.Sonic3kObjectArtProvider;
import com.openggf.game.sonic3k.audio.Sonic3kSfx;
import com.openggf.game.sonic3k.audio.Sonic3kSmpsConstants;
import com.openggf.game.sonic3k.constants.Sonic3kAnimationIds;
import com.openggf.game.sonic3k.constants.Sonic3kConstants;
import com.openggf.game.sonic3k.resources.S3kKosModuleQueue;
import com.openggf.game.timing.HardwareWorkHandle;
import com.openggf.game.timing.HardwareWorkKind;
import com.openggf.graphics.GLCommand;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectLifetimeOps;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectPlayerParticipationPolicy;
import com.openggf.level.objects.ObjectPlayerQuery;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.SpawnRewindRecreatable;
import com.openggf.level.objects.SpritePassSubmission;
import com.openggf.level.objects.SubpixelMotion;
import com.openggf.level.render.PatternSpriteRenderer;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.sprites.playable.ObjectControlState;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.logging.Logger;

/**
 * Object 0x3B - HCZ Water Wall / Geyser (Sonic 3 &amp; Knuckles, Hydrocity Zone).
 *
 * <p>Two completely separate behaviours based on subtype:
 * <ul>
 *   <li><b>Subtype 0 (Horizontal geyser):</b> Endpoint of the Act 1 water rush sequence.
 *       A wall of water erupts when the player is swept past it. Spawns debris and spray
 *       particles that move right and fall into the water.</li>
 *   <li><b>Subtype != 0 (Vertical geyser):</b> Triggered when the player is nearby.
 *       Water erupts upward, captures and launches the player.</li>
 * </ul>
 *
 * <p>ROM references: sonic3k.asm lines 64875-65347 (Obj_HCZWaterWall).
 * Mappings: Map_HCZWaterWall, Map_HCZWaterWallDebris.
 * Art: ArtKosM_HCZGeyserHorz (0x390C02), ArtKosM_HCZGeyserVert (0x391394).
 */
public class HCZWaterWallObjectInstance extends AbstractObjectInstance implements SpawnRewindRecreatable, ObjectVisualFacing.NonDirectional {

    private static final Logger LOG = Logger.getLogger(HCZWaterWallObjectInstance.class.getName());

    // ===== Subtype 0: Horizontal Geyser Constants =====
    private static final int HORZ_Y_GUARD = 0x500;
    private static final int HORZ_INITIAL_TIMER = 0x20; // 32 frames
    private static final int HORZ_PLAYER_TRIGGER_OFFSET = 0x60;
    private static final int HORZ_SPRAY_MOVE_PX = 8;
    private static final int HORZ_CLEANUP_TIMER = 150;

    // Horizontal debris spawn table: {xOff, yOff, xVel, yVel} x 8
    // ROM: byte_3000C (sonic3k.asm line ~65036)
    private static final int[][] HORZ_DEBRIS_TABLE = {
            {0, -0x18, 0x400, -0x80},
            {0, -0x08, 0x600, -0x40},
            {0,  0x08, 0x600,  0x40},
            {0,  0x18, 0x400,  0x80},
            {0, -0x18, 0x300, -0x380},
            {0, -0x08, 0x400, -0x340},
            {0,  0x08, 0x300,  0x100},
            {0,  0x18, 0x500, -0x100},
    };

    // ===== Subtype != 0: Vertical Geyser Constants =====
    // ROM loc_30294 tests two *unsigned* windows, not symmetric ranges:
    //   (Player_1+x_pos - x_pos + $30) u< $60  ->  dx in [-$30, +$2F]
    //   (Player_1+y_pos - y_pos + $40) u< $10  ->  dy in [-$40, -$31]
    // The x window is only 0x60 wide *in total* and biased so the geyser fires
    // when the player is nearly on top of it (sonic3k.asm:65166-65174).
    private static final int VERT_X_TRIGGER_BIAS = 0x30;
    private static final int VERT_X_TRIGGER_WINDOW = 0x60;
    private static final int VERT_Y_TRIGGER_BIAS = 0x40;
    private static final int VERT_Y_TRIGGER_WINDOW = 0x10;
    private static final int VERT_ART_LOAD_PULL_PX = 8;
    private static final int VERT_RISE_TIMER = 0x60; // 96 frames
    private static final int VERT_ERUPTION_TRIGGER = 0x28;
    private static final int VERT_RISE_PX = 8;
    private static final int VERT_ERUPTION_Y_VEL = -0xA00;
    private static final int VERT_ERUPTION_PLAYER_Y_VEL = -0xC00;
    private static final int VERT_ERUPTION_MOVE_PX = 0x0A;
    private static final int VERT_FALLING_Y_VEL = -0x800;
    private static final int VERT_SPRAY_X_OFFSET = 0x10;
    private static final int VERT_SPRAY_Y_OFFSET = 0x50;
    private static final int VERT_SPRAY_Y_VEL = -0x700;
    private static final int VERT_FALLING_GRAVITY = 0x48;
    private static final int VERT_CLEANUP_TIMER = 0x1E; // 30 frames

    // Vertical debris spawn table: {xOff, yOff, xVel, yVel} x 8
    // ROM: byte_303EA (sonic3k.asm line ~65290)
    private static final int[][] VERT_DEBRIS_TABLE = {
            {-0x18, 0, -0x200, -0xB00},
            {-0x08, 0, -0x100, -0xC00},
            {-0x18, 0, -0x400, -0x800},
            {-0x08, 0, -0x300, -0xA00},
            { 0x08, 0,  0x300, -0xC00},
            { 0x18, 0,  0x400, -0xB00},
            { 0x08, 0,  0x100, -0xA00},
            { 0x18, 0,  0x200, -0x800},
    };

    // ===== State Machine =====
    private enum HorzPhase {
        Y_GUARD,        // Phase 1: Wait for player Y < 0x500 guard
        ART_LOAD,       // Phase 2: Load art (simulated instant)
        WAIT_PROXIMITY, // Phase 4: Wait for player proximity
        SPRAY_ANIM,     // Phase 5: Spray animation + move right
        CLEANUP         // Phase 6: Timer countdown before delete
    }

    private enum VertPhase {
        PROXIMITY_CHECK, // Phase 1: Wait for player proximity
        ART_LOAD,        // Phase 2: Load art + pull players up
        RISE,            // Phase 4: Rise phase (timer-driven)
        ERUPTION,        // Phase 5: Eruption (launch upward)
        FALLING,         // Phase 6: Falling water
        CLEANUP          // Phase 7: Timer countdown before delete
    }

    // Instance state
    private boolean isHorizontal;
    private int x;
    private int y;
    private int timer;
    private boolean artLoaded;

    // Horizontal state
    private HorzPhase horzPhase = HorzPhase.Y_GUARD;

    // Vertical state
    private VertPhase vertPhase = VertPhase.PROXIMITY_CHECK;
    private int yVel;
    private int ySub;
    private boolean playersControlled;
    private boolean debrisSpawned;
    private S3kKosModuleQueue artQueue;
    private HardwareWorkHandle artHandle;
    private long artOrdinal = -1;

    // Render_Sprites publishes bit 7 only for a wall queued through Draw_Sprite.
    private boolean drawQueued;
    private boolean drawnLastFrame;

    // Mapping frame for rendering
    private int mappingFrame;

    // Art key resolved at init based on subtype
    private final String artKey;

    public HCZWaterWallObjectInstance(ObjectSpawn spawn) {
        super(spawn, "HCZWaterWall");
        this.x = spawn.x();
        this.y = spawn.y();
        this.isHorizontal = (spawn.subtype() == 0);
        this.artKey = isHorizontal
                ? Sonic3kObjectArtKeys.HCZ_GEYSER_HORZ
                : Sonic3kObjectArtKeys.HCZ_GEYSER_VERT;
        this.mappingFrame = isHorizontal ? 0 : 1;
    }

    @Override
    public void releasePlayersForVisualDirection() {
        var main = services().playerQuery().mainPlayerOrNull();
        if (playersControlled && main instanceof AbstractPlayableSprite player) releasePlayers(player);
    }

    @Override
    public int getX() {
        return x;
    }

    @Override
    public int getY() {
        return y;
    }

    /**
     * The wall owns its range tails. Art waits, vertical rise and cleanup
     * retain their slots regardless of the placement manager's unload window.
     */
    @Override
    public boolean usesCustomOutOfRangeCheck() {
        return true;
    }

    @Override
    public boolean isCustomOutOfRange(int cameraX) {
        return false;
    }

    @Override
    public void update(int vIntRunCount, PlayableEntity playerEntity) {
        if (isDestroyed()) return;
        drawQueued = false;
        AbstractPlayableSprite player = (AbstractPlayableSprite) playerEntity;

        if (isHorizontal) {
            updateHorizontal(vIntRunCount, player);
        } else {
            updateVertical(vIntRunCount, player);
        }
    }

    // =====================================================================
    // HORIZONTAL GEYSER (Subtype 0)
    // =====================================================================

    private void updateHorizontal(int vIntRunCount, AbstractPlayableSprite player) {
        switch (horzPhase) {
            case Y_GUARD -> updateHorzYGuard(player);
            case ART_LOAD -> updateHorzArtLoad(player);
            case WAIT_PROXIMITY -> updateHorzWaitProximity(player);
            case SPRAY_ANIM -> updateHorzSprayAnim();
            case CLEANUP -> updateCleanup();
        }
    }

    /**
     * Phase 1: Y-check guard.
     * ROM: loc_2FF04 - If player 1 y_pos < 0x500, delete self.
     */
    private void updateHorzYGuard(AbstractPlayableSprite player) {
        if (player.getCentreY() < HORZ_Y_GUARD) {
            setDestroyed(true);
            return;
        }
        horzPhase = HorzPhase.ART_LOAD;
        // ROM: HCZWaterWall_Horizontal_CheckPlayerY falls through into
        // HCZWaterWall_Horizontal_QueueArt — the guard and the Queue_Kos_Module
        // call happen on the object's first execution frame.
        updateHorzArtLoad(player);
    }

    /**
     * Phase 2: Load art.
     * ROM: HCZWaterWall_Horizontal_QueueArt - Queue ArtKosM_HCZGeyserHorz,
     * then HCZWaterWall_Horizontal_WaitArt polls Kos_modules_left.
     */
    private void updateHorzArtLoad(AbstractPlayableSprite player) {
        if (!queueArtIfNeeded(
                Sonic3kConstants.ART_KOSM_HCZ_GEYSER_HORZ_ADDR)) {
            return;
        }
        artLoaded = true;
        // ROM setup (HCZWaterWall_Horizontal_Init): render_flags=4,
        // priority=$300, width=$80, height=$20, timer $30 = $20
        timer = HORZ_INITIAL_TIMER;
        horzPhase = HorzPhase.WAIT_PROXIMITY;
        // ROM: HCZWaterWall_Horizontal_Init falls through into
        // HCZWaterWall_Horizontal_WaitPlayer — the proximity check runs on the
        // same frame the art-wait completes.
        updateHorzWaitProximity(player);
    }

    /**
     * Phase 4: Wait for player proximity.
     * ROM: loc_2FF7C - Checks player1 x_pos - 0x60 >= object x_pos.
     * When triggered, plays SFX and spawns 8 debris children.
     */
    private void updateHorzWaitProximity(AbstractPlayableSprite player) {
        int playerX = player.getCentreX();
        if (playerX - HORZ_PLAYER_TRIGGER_OFFSET < x) {
            drawIfInRange();
            return;
        }

        // Triggered! Play geyser SFX
        try {
            services().playSfx(Sonic3kSfx.GEYSER.id);
        } catch (Exception e) {
            LOG.fine(() -> "HCZWaterWall: Failed to play SFX: " + e.getMessage());
        }

        // Spawn 8 debris children
        for (int i = 0; i < HORZ_DEBRIS_TABLE.length; i++) {
            int[] entry = HORZ_DEBRIS_TABLE[i];
            int debrisX = x + HORZ_PLAYER_TRIGGER_OFFSET + entry[0];
            int debrisY = y + entry[1];
            int debrisFrame = 7 - i; // mapping_frame = loop counter (7 down to 0)

            WaterWallDebrisChild debris = new WaterWallDebrisChild(
                    debrisX, debrisY, entry[2], entry[3],
                    debrisFrame, artKey);
            spawnDynamicObject(debris);
        }

        horzPhase = HorzPhase.SPRAY_ANIM;
        // HCZWaterWall_Horizontal_DrawWaiting also follows the debris loop
        // (sonic3k.asm:64921-64959).
        drawIfInRange();
    }

    /**
     * Phase 5: Spray animation.
     * ROM: loc_3003C - Moves right 8px/frame while the timer runs, spawns a
     * spray child every frame regardless, and only hands over to the cleanup
     * countdown once render_flags bit 7 is clear — i.e. when the wall has
     * scrolled off screen, not when the timer expires.
     */
    private void updateHorzSprayAnim() {
        // ROM: HCZWaterWall_Horizontal_Erupt — while $30 is non-zero the geyser
        // moves right 8px/frame; the move stopping does NOT end the phase.
        if (timer > 0) {
            timer--;
            x += HORZ_SPRAY_MOVE_PX;
        }

        // HCZWaterWall_Horizontal_SpawnSpray attempts a spray on every active pass.
        spawnHorzSprayChild();

        // HCZWaterWall_Horizontal_UpdateChildSprites uses the prior draw bit
        // to select DrawActive or CleanupDelay (sonic3k.asm:65016-65034).
        if (drawnLastFrame) {
            drawIfInRange();
        } else {
            // ROM: clr.b (Palette_cycle_counters+$00).w
            HCZWaterRushObjectInstance.HCZWaterRushPaletteCycleGate.setActive(false);
            // HCZWaterWall_Horizontal_UpdateChildSprites (sonic3k.asm:65016-65029).
            services().playSfx(Sonic3kSmpsConstants.CMD_PSG_SILENCE);
            services().playSfx(Sonic3kSmpsConstants.CMD_STOP_SFX);
            timer = HORZ_CLEANUP_TIMER;
            horzPhase = HorzPhase.CLEANUP;
        }
    }

    /**
     * HCZGeyser_CleanupDelay holds at zero. On underflow, reload the
     * act's enemy archives and delete the wall (sonic3k.asm:65036-65045).
     */
    private void updateCleanup() {
        if (--timer < 0) {
            reloadEnemyArt();
            ObjectLifetimeOps.deleteNoRespawn(this);
        }
    }

    /** ROM: jsr (LoadEnemyArt).l from HCZGeyser_ReloadEnemyArtAndDelete. */
    private void reloadEnemyArt() {
        var module = services().gameModule();
        if (module != null
                && Sonic3kObjectArtProvider.of(module.getObjectArtProvider())
                instanceof Sonic3kObjectArtProvider provider) {
            provider.reloadEnemyKosArt();
        }
    }

    /**
     * Spawns a horizontal spray child (ROM: loc_301DE routine).
     * Random x offset: (random & 0xF) * 8 - 0x50, y offset: +0x18.
     * 75% main art, 25% bubble art.
     */
    private void spawnHorzSprayChild() {
        ObjectManager manager = services().objectManager();
        int slot = reserveSpraySlot(manager);
        if (slot < 0) {
            return;
        }

        // HCZWaterWall_Horizontal_SpawnSpray draws one word after allocation
        // (sonic3k.asm:64986-65014). It supplies both the x offset
        // (((rand & $F) << 3) - $50) and the animation ((rand >> 4) & 3); the
        // bubble art is used exactly when that animation is 0.
        int random = services().rng().nextWord();
        int sprayX = x + (((random & 0xF) << 3) - 0x50);
        int sprayY = y + 0x18;
        int animId = (random >> 4) & 3;
        boolean useBubbleArt = (animId == 0);

        WaterWallSprayChild spray = new WaterWallSprayChild(
                sprayX, sprayY, 0x400, 0,
                useBubbleArt, animId, artKey, 0);
        spawnReservedSpray(spray, slot);
    }

    // =====================================================================
    // VERTICAL GEYSER (Subtype != 0)
    // =====================================================================

    private void updateVertical(int vIntRunCount, AbstractPlayableSprite player) {
        switch (vertPhase) {
            case PROXIMITY_CHECK -> updateVertProximityCheck(player);
            case ART_LOAD -> updateVertArtLoad(player);
            case RISE -> updateVertRise(player);
            case ERUPTION -> updateVertEruption(player);
            case FALLING -> updateVertFalling();
            case CLEANUP -> updateCleanup();
        }
    }

    /**
     * Phase 1: Player proximity check.
     * ROM: loc_30294 - both tests are 16-bit unsigned windows, so the geyser
     * only fires for dx in [-$30, +$2F] and dy in [-$40, -$31]. A symmetric
     * +/-$60 x test triggers the eruption roughly half a screen too early.
     */
    private void updateVertProximityCheck(AbstractPlayableSprite player) {
        int px = player.getCentreX();
        int py = player.getCentreY();

        int xWindow = (px + VERT_X_TRIGGER_BIAS - x) & 0xFFFF;
        int yWindow = (py + VERT_Y_TRIGGER_BIAS - y) & 0xFFFF;

        boolean xInRange = xWindow < VERT_X_TRIGGER_WINDOW;
        boolean yInRange = yWindow < VERT_Y_TRIGGER_WINDOW;

        if (xInRange && yInRange) {
            vertPhase = VertPhase.ART_LOAD;
            // Set object_control = $81 for player(s), then fall through into
            // loc_302E6 in the same tick while the queued art is pending.
            lockPlayers(player);
            updateVertArtLoad(player);
            return;
        }

        // HCZWaterWall_Vertical_DeleteIfFar reaches Delete_Sprite_If_Not_In_Range
        // (sonic3k.asm:65141-65154), the same test without a Draw_Sprite call.
        deleteIfOutsideCoarseWindow();
    }

    /**
     * Phase 2: Load art + pull players up.
     * ROM: loc_302BE queues ArtKosM_HCZGeyserVert, then loc_302E6 polls
     * Kos_modules_left. While nonzero it pulls players up 8px/frame; when zero,
     * loc_302FA falls through into the first loc_30338 rise tick.
     */
    private void updateVertArtLoad(AbstractPlayableSprite player) {
        if (!queueArtIfNeeded(
                Sonic3kConstants.ART_KOSM_HCZ_GEYSER_VERT_ADDR)) {
            pullPlayersUp(player, VERT_ART_LOAD_PULL_PX);
            return;
        }

        // ROM: loc_302FA - Visual setup
        // mapping_frame = 1, timer $30 = $60, player anim = BLANK (0x1C)
        artLoaded = true;
        mappingFrame = 1;
        timer = VERT_RISE_TIMER;
        setPlayerAnim(player, Sonic3kAnimationIds.BLANK);

        vertPhase = VertPhase.RISE;
        updateVertRise(player);
    }

    private boolean queueArtIfNeeded(int sourceAddress) {
        rebindArtAfterRestore();
        try {
            if (artHandle == null) {
                artQueue = S3kRuntimeArtCoordinator.from(services()).moduleQueue();
                artHandle = artQueue.queue(
                        services().rom(),
                        sourceAddress,
                        Sonic3kConstants.ARTTILE_HCZ_GEYSER);
                artOrdinal = artHandle.ordinal();
                return false;
            }
            if (!artQueue.isReady(artHandle)) {
                return false;
            }
            artQueue.claim(artHandle);
            artHandle = null;
            artQueue = null;
            artOrdinal = -1;
            return true;
        } catch (Exception e) {
            throw new IllegalStateException(
                    "Unable to queue HCZ geyser KosM art", e);
        }
    }

    private void rebindArtAfterRestore() {
        if (artOrdinal < 0 || artQueue != null) {
            return;
        }
        artHandle = services().hardwareTiming().pendingHandle(
                        HardwareWorkKind.KOS_MODULE_QUEUE, artOrdinal)
                .orElseThrow(() -> new IllegalStateException(
                        "Missing restored HCZ water-wall KosM job " + artOrdinal));
        artQueue = S3kRuntimeArtCoordinator.from(services()).moduleQueue();
    }

    /**
     * Phase 4: Rise phase.
     * ROM: loc_30338 - Object rises 8px/frame while timer > 0, players always
     * rise 8px/frame. When timer <= 0x28: transition to eruption, set player
     * anim to $1A (HURT), play SFX, spawn debris.
     */
    private void updateVertRise(AbstractPlayableSprite player) {
        // ROM: tst.w $30(a0) / beq loc_30346 / subq.w #1,$30(a0) / subq.w #8,y_pos
        // Object only moves up while timer > 0
        if (timer > 0) {
            timer--;
            y -= VERT_RISE_PX;
        }

        // ROM: subi.w #8,(Player_1+y_pos) — players ALWAYS move up
        pullPlayersUp(player, VERT_RISE_PX);

        // ROM: cmpi.w #$28,$30(a0) / bhi locret_303E8
        // Transition to eruption as soon as timer <= 0x28
        if (timer <= VERT_ERUPTION_TRIGGER && !debrisSpawned) {
            debrisSpawned = true;

            // ROM: move.b #$1A,(Player_1+anim).w — HURT animation, not SPRING
            setPlayerAnim(player, Sonic3kAnimationIds.HURT);

            // Play geyser SFX
            try {
                services().playSfx(Sonic3kSfx.GEYSER.id);
            } catch (Exception e) {
                LOG.fine(() -> "HCZWaterWall: Failed to play SFX: " + e.getMessage());
            }

            // ROM: move.b #1,(Palette_cycle_counters+$00).w
            HCZWaterRushObjectInstance.HCZWaterRushPaletteCycleGate.setActive(true);

            // HCZWaterWall_Vertical_SpawnDebrisLoop (sonic3k.asm:65209-65230)
            // stores the descending d1 before dbf, just like the horizontal loop.
            for (int i = 0; i < VERT_DEBRIS_TABLE.length; i++) {
                int[] entry = VERT_DEBRIS_TABLE[i];
                int debrisX = x + entry[0];
                int debrisY = y - 0x80 + entry[1];

                WaterWallDebrisChild debris = new WaterWallDebrisChild(
                        debrisX, debrisY, entry[2], entry[3],
                        7 - i, artKey);
                spawnDynamicObject(debris);
            }

            // Transition to eruption phase immediately
            yVel = VERT_ERUPTION_Y_VEL;
            vertPhase = VertPhase.ERUPTION;
        }
    }

    /**
     * Phase 5: Eruption.
     * ROM: loc_3041A - Object moves up with gravity, players move up 0xA px/frame.
     * When timer reaches 0: release players, set player y_vel = -$C00.
     */
    private void updateVertEruption(AbstractPlayableSprite player) {
        // ROM: tst.w $30(a0) / beq loc_30470 — while the timer runs, y_vel is
        // re-armed to -$A00 every frame, so the accumulated $48 gravity never
        // slows the column down. Only the release frame drops it to -$800.
        if (timer != 0) {
            yVel = VERT_ERUPTION_Y_VEL;
            timer--;
            if (timer == 0) {
                // Release players
                releasePlayers(player);

                // Set player velocities: x_vel=0, y_vel=-$C00, jumping=0
                launchPlayer(player);
                for (PlayableEntity sidekickEntity : sidekickParticipants(player)) {
                    if (sidekickEntity instanceof AbstractPlayableSprite sidekick) {
                        launchPlayer(sidekick);
                    }
                }

                // Object continues falling with reduced velocity
                yVel = VERT_FALLING_Y_VEL;
                vertPhase = VertPhase.FALLING;
            }
        }

        // ROM loc_30470 runs on the release frame too, before loc_3052A takes
        // over next frame.
        pullPlayersUp(player, VERT_ERUPTION_MOVE_PX);

        // Move object with gravity
        SubpixelMotion.State motionState = new SubpixelMotion.State(x, y, 0, ySub, 0, yVel);
        SubpixelMotion.moveSprite(motionState, VERT_FALLING_GRAVITY);
        y = motionState.y;
        ySub = motionState.ySub;
        yVel = motionState.yVel;

        spawnVertSprayPair();
        drawIfInRange();
    }

    /** ROM loc_3041A release: x_vel=0, y_vel=-$C00, jumping=0. */
    private void launchPlayer(AbstractPlayableSprite player) {
        player.setXSpeed((short) 0);
        player.setYSpeed((short) VERT_ERUPTION_PLAYER_Y_VEL);
        player.setJumping(false);
        player.setAir(true);
    }

    /**
     * Phase 6: Falling water.
     * ROM: loc_3052A - MoveSprite + gravity. Delete when off screen.
     */
    private void updateVertFalling() {
        // ROM: HCZWaterWall_Vertical_Fall tests render_flags bit 7 first —
        // the sprite falls only while Render_Sprites still drew it last frame
        // (width_pixels=$20 / height_pixels=$60, HCZWaterWall_Vertical_InitRise).
        if (!drawnLastFrame) {
            // HCZWaterWall_Vertical_Fall submits E4, E3, E4 (sonic3k.asm:65327-65335).
            // For an empty pair Play_SFX (sonic3k.asm:1515-1533) rejects the
            // final E4 as a duplicate of slot 0. Submit the two admitted effects
            // in order. Arbitration with other objects belongs to the sound service.
            services().playSfx(Sonic3kSmpsConstants.CMD_STOP_SFX);
            services().playSfx(Sonic3kSmpsConstants.CMD_PSG_SILENCE);
            // ROM: clr.b (Palette_cycle_counters+$00).w
            HCZWaterRushObjectInstance.HCZWaterRushPaletteCycleGate.setActive(false);
            // HCZWaterWall_Vertical_Fall clears the placement bit while the
            // current SST begins its cleanup wait (sonic3k.asm:65327-65345).
            ObjectLifetimeOps.releaseSpawnForRespawn(services().objectManager(), this, getSpawn());
            timer = VERT_CLEANUP_TIMER;
            vertPhase = VertPhase.CLEANUP;
            return;
        }

        SubpixelMotion.State motionState = new SubpixelMotion.State(x, y, 0, ySub, 0, yVel);
        SubpixelMotion.moveSprite(motionState, VERT_FALLING_GRAVITY);
        y = motionState.y;
        ySub = motionState.ySub;
        yVel = motionState.yVel;
        // HCZWaterWall_Vertical_FallMove (sonic3k.asm:65348-65351).
        drawIfInRange();
    }

    /**
     * Spawns a pair of vertical spray children.
     * ROM: sub_304DA - Random positioning, 75% main art / 25% bubble art.
     */
    private void spawnVertSprayPair() {
        ObjectManager manager = services().objectManager();
        int rightSlot = reserveSpraySlot(manager);
        if (rightSlot < 0) {
            return;
        }

        // HCZWaterWall_Vertical_MoveAndSpray (sonic3k.asm:65273-65301)
        // draws one word after the first allocation. Both sides share it.
        int random = services().rng().nextWord();
        int sprayXVel = (random & 0xF) << 6;
        int animId = (random >> 4) & 3;
        boolean useBubbleArt = (animId == 0);

        // sub_304DA: both children start at (x_pos, y_pos - $50).
        int sprayY = y - VERT_SPRAY_Y_OFFSET;

        WaterWallSprayChild right = new WaterWallSprayChild(
                x + VERT_SPRAY_X_OFFSET, sprayY, sprayXVel, VERT_SPRAY_Y_VEL,
                useBubbleArt, animId, artKey, 0);
        spawnReservedSpray(right, rightSlot);

        int leftSlot = reserveSpraySlot(manager);
        if (leftSlot < 0) {
            return;
        }
        WaterWallSprayChild left = new WaterWallSprayChild(
                x - VERT_SPRAY_X_OFFSET, sprayY, -sprayXVel, VERT_SPRAY_Y_VEL,
                useBubbleArt, animId, artKey, 0);
        spawnReservedSpray(left, leftSlot);
    }

    private int reserveSpraySlot(ObjectManager manager) {
        return manager == null ? -1
                : ObjectLifetimeOps.reserveFindNextFreeChildSlot(manager, getSlotIndex());
    }

    private void spawnReservedSpray(WaterWallSprayChild spray, int slot) {
        spray.setSlotIndex(slot);
        spawnDynamicObject(spray);
    }

    // ===== Player Control Helpers =====

    private void lockPlayers(AbstractPlayableSprite player) {
        if (playersControlled) return;
        playersControlled = true;

        ObjectControlState.nativeBit7FullControl().applyTo(player);
        player.setControlLocked(true);

        for (PlayableEntity sidekickEntity : sidekickParticipants(player)) {
            if (sidekickEntity instanceof AbstractPlayableSprite sidekick) {
                ObjectControlState.nativeBit7FullControl().applyTo(sidekick);
                sidekick.setControlLocked(true);
            }
        }
    }

    private void releasePlayers(AbstractPlayableSprite player) {
        if (!playersControlled) return;
        playersControlled = false;

        ObjectControlState.none().applyTo(player);
        player.setControlLocked(false);

        for (PlayableEntity sidekickEntity : sidekickParticipants(player)) {
            if (sidekickEntity instanceof AbstractPlayableSprite sidekick) {
                ObjectControlState.none().applyTo(sidekick);
                sidekick.setControlLocked(false);
            }
        }
    }

    private void pullPlayersUp(AbstractPlayableSprite player, int pixels) {
        player.setY((short) (player.getY() - pixels));

        for (PlayableEntity sidekickEntity : sidekickParticipants(player)) {
            if (sidekickEntity instanceof AbstractPlayableSprite sidekick) {
                sidekick.setY((short) (sidekick.getY() - pixels));
            }
        }
    }

    private void setPlayerAnim(AbstractPlayableSprite player, Sonic3kAnimationIds animId) {
        // Obj_HCZWaterWall owns the native anim byte after setting
        // object_control=$81. HCZ_WaterTunnels returns immediately when that
        // bit is set, so an earlier tunnel animation must no longer remain as
        // an engine-side forced override (sonic3k.asm:8880-8882, 65201-65208,
        // 65223-65230).
        player.setForcedAnimationId(-1);
        player.setAnimationId(animId);

        for (PlayableEntity sidekickEntity : sidekickParticipants(player)) {
            if (sidekickEntity instanceof AbstractPlayableSprite sidekick) {
                sidekick.setForcedAnimationId(-1);
                sidekick.setAnimationId(animId);
            }
        }
    }

    private List<PlayableEntity> sidekickParticipants(AbstractPlayableSprite player) {
        ObjectPlayerQuery query = new ObjectPlayerQuery(
                () -> player,
                () -> services().playerQuery().sidekicks());
        return query.playersFor(ObjectPlayerParticipationPolicy.ALL_ENGINE_PLAYERS).stream()
                .filter(candidate -> candidate != player)
                .toList();
    }

    // ===== Rendering =====

    private void drawIfInRange() {
        drawQueued = !deleteIfOutsideCoarseWindow();
    }

    private boolean deleteIfOutsideCoarseWindow() {
        // Sprite_OnScreen_Test / Delete_Sprite_If_Not_In_Range clear bit 7
        // before deleting (sonic3k.asm:37302-37318,37341-37357).
        // Load_Sprites latches the live pre-scroll camera before Process_Sprites
        // (loc_1B7F2, sonic3k.asm:37590-37598,7925-7929). The object pass
        // camera supplies that sample rather than the shaken render copy.
        // The bound is $280 at 320 px and grows with the simulation viewport.
        if (isCoarseXOutOfRange(x, cameraLeft(), coarseXCullRange())) {
            ObjectLifetimeOps.destroyRespawnableOffscreen(this);
            return true;
        }
        return false;
    }

    @Override
    public void refreshPostCameraRenderState() {
        if (drawQueued) {
            drawnLastFrame = isHorizontal
                    ? isWithinRenderSpriteBounds(0x80, 0x20)
                    : isWithinRenderSpriteBounds(0x20, 0x60);
        }
    }

    @Override
    public int getPriorityBucket() {
        // ROM loc_2FF32 / loc_302FA: priority $300 / $80 = 6.
        return 6;
    }

    @Override
    public void appendRenderCommands(List<GLCommand> commands) {
        if (!drawQueued) {
            return;
        }
        PatternSpriteRenderer renderer = getRenderer(artKey);
        if (renderer != null) {
            renderer.drawFrameIndex(mappingFrame, x, y, false, false);
        } else {
            // Debug fallback: draw coloured box
            float r = isHorizontal ? 0.2f : 0.3f;
            float g = 0.5f;
            float b = 0.9f;
            int hw = isHorizontal ? 0x40 : 0x10;
            int hh = isHorizontal ? 0x10 : 0x30;
            appendDebugBox(commands, x, y, hw, hh, r, g, b);
        }
    }

    @Override
    public void appendDebugRenderCommands(DebugRenderContext ctx) {
        // Draw trigger zone in debug mode
        if (isHorizontal) {
            if (horzPhase == HorzPhase.WAIT_PROXIMITY) {
                int triggerX = x + HORZ_PLAYER_TRIGGER_OFFSET;
                ctx.drawRect(triggerX, y, 4, 0x20, 0.0f, 0.8f, 1.0f);
            }
        } else {
            if (vertPhase == VertPhase.PROXIMITY_CHECK) {
                // ROM trigger box: dx in [-$30, +$2F], dy in [-$40, -$31].
                int boxCentreX = x - VERT_X_TRIGGER_BIAS + (VERT_X_TRIGGER_WINDOW / 2);
                int boxCentreY = y - VERT_Y_TRIGGER_BIAS + (VERT_Y_TRIGGER_WINDOW / 2);
                ctx.drawRect(boxCentreX, boxCentreY,
                        VERT_X_TRIGGER_WINDOW / 2, VERT_Y_TRIGGER_WINDOW / 2,
                        0.0f, 0.8f, 1.0f);
            }
        }
    }

    // ===== Utility =====

    private static ObjectSpawn createChildSpawn(int x, int y) {
        return new ObjectSpawn(x, y, 0x3B, 0, 0, false, y);
    }

    private static ObjectSpawn createDebrisSpawn(int x, int y, int xVel, int yVel, int initialFrame) {
        return new ObjectSpawn(x, y, 0x3B, debrisSubtype(xVel, yVel, initialFrame), 0, false, y);
    }

    private static int debrisSubtype(int xVel, int yVel, int initialFrame) {
        for (int i = 0; i < HORZ_DEBRIS_TABLE.length; i++) {
            int[] entry = HORZ_DEBRIS_TABLE[i];
            if (entry[2] == xVel && entry[3] == yVel && initialFrame == 7 - i) {
                return i;
            }
        }
        for (int i = 0; i < VERT_DEBRIS_TABLE.length; i++) {
            int[] entry = VERT_DEBRIS_TABLE[i];
            if (entry[2] == xVel && entry[3] == yVel && initialFrame == 7 - i) {
                return 0x80 | i;
            }
        }
        return initialFrame & 7;
    }

    private static ObjectSpawn createSpraySpawn(int x, int y, int xVel, int yVel,
            boolean useBubbleArt, int animId, int initialAnimTimer) {
        int subtype = (initialAnimTimer & 0x03)
                | ((animId & 0x03) << 2)
                | (useBubbleArt ? 0x40 : 0)
                | (yVel < 0 ? 0x80 : 0);
        return new ObjectSpawn(x, y, 0x3B, subtype, 0, false, xVel);
    }

    private static int signedRawYWord(ObjectSpawn spawn) {
        return (short) spawn.rawYWord();
    }

    private static void appendDebugBox(List<GLCommand> commands, int cx, int cy,
            int hw, int hh, float r, float g, float b) {
        int l = cx - hw, right = cx + hw, t = cy - hh, bot = cy + hh;
        commands.add(new GLCommand(GLCommand.CommandType.VERTEX2I, -1,
                GLCommand.BlendType.SOLID, r, g, b, l, t, 0, 0));
        commands.add(new GLCommand(GLCommand.CommandType.VERTEX2I, -1,
                GLCommand.BlendType.SOLID, r, g, b, right, t, 0, 0));
        commands.add(new GLCommand(GLCommand.CommandType.VERTEX2I, -1,
                GLCommand.BlendType.SOLID, r, g, b, right, t, 0, 0));
        commands.add(new GLCommand(GLCommand.CommandType.VERTEX2I, -1,
                GLCommand.BlendType.SOLID, r, g, b, right, bot, 0, 0));
        commands.add(new GLCommand(GLCommand.CommandType.VERTEX2I, -1,
                GLCommand.BlendType.SOLID, r, g, b, right, bot, 0, 0));
        commands.add(new GLCommand(GLCommand.CommandType.VERTEX2I, -1,
                GLCommand.BlendType.SOLID, r, g, b, l, bot, 0, 0));
        commands.add(new GLCommand(GLCommand.CommandType.VERTEX2I, -1,
                GLCommand.BlendType.SOLID, r, g, b, l, bot, 0, 0));
        commands.add(new GLCommand(GLCommand.CommandType.VERTEX2I, -1,
                GLCommand.BlendType.SOLID, r, g, b, l, t, 0, 0));
    }

    /**
     * Both walls seed their children with render_flags=$84 and radii $18.
     * See HCZWaterWall_Horizontal_SpawnDebrisLoop (sonic3k.asm:64935-64956),
     * HCZWaterWall_Vertical_SpawnDebrisLoop (sonic3k.asm:65209-65230),
     * HCZWaterWall_Horizontal_SpawnSpray (sonic3k.asm:64986-65014),
     * HCZWaterWall_SpawnVerticalSpray (sonic3k.asm:65304-65322) and
     * HCZGeyserDebris_MoveAndSplashCheck (sonic3k.asm:65054-65075).
     *
     * <p>Every surviving dispatch ends in Draw_Sprite. Until that first draw
     * the seeded bit is set, even after a pre-execution camera refresh. Then
     * use the manager's retained Render_Sprites (sonic3k.asm:36358-36410) bit.
     */
    private abstract static class GeyserChild extends AbstractObjectInstance
            implements SpawnRewindRecreatable, SpritePassSubmission {
        private boolean submitted;
        protected int mappingFrame;
        protected int animTimer;

        GeyserChild(ObjectSpawn spawn, String name) {
            super(spawn, name);
        }

        @Override public final int getOnScreenHalfWidth() { return 0x18; }
        @Override public final int getOnScreenHalfHeight() { return 0x18; }
        @Override public final boolean submitsToSpritePass() { return submitted; }

        @Override
        public final void update(int vIntRunCount, PlayableEntity player) {
            if (isDestroyed()) return;
            submitted = advance(!submitted || isWithinSolidContactBounds());
            if (!submitted) {
                ObjectLifetimeOps.expireDynamic(this);
            }
        }

        /** True for Draw_Sprite, false for HCZGeyser_Delete. */
        abstract boolean advance(boolean visibleOnLastDraw);

        final int waterLevel() {
            var water = services().waterSystem();
            return water == null ? 0 : water.getWaterLevelY(services().romZoneId(), services().currentAct());
        }
    }

    static class WaterWallDebrisChild extends GeyserChild {
        private final SubpixelMotion.State motion;
        private boolean sinking;

        WaterWallDebrisChild(int x, int y, int xVel, int yVel, int initialFrame, String parentArtKey) {
            this(createDebrisSpawn(x, y, xVel, yVel, initialFrame));
        }

        private WaterWallDebrisChild(ObjectSpawn spawn) {
            super(spawn, "WaterWallDebris");
            boolean vertical = (spawn.subtype() & 0x80) != 0;
            int index = spawn.subtype() & 7;
            int[] entry = vertical ? VERT_DEBRIS_TABLE[index] : HORZ_DEBRIS_TABLE[index];
            motion = new SubpixelMotion.State(spawn.x(), spawn.y(), 0, 0, entry[2], entry[3]);
            mappingFrame = 7 - index;
        }

        @Override
        public int getPriorityBucket() {
            // Horizontal priority $380, vertical $280 (sonic3k.asm:64950,65224).
            return (spawn.subtype() & 0x80) != 0 ? 5 : 7;
        }

        @Override public int getX() { return motion.x; }
        @Override public int getY() { return motion.y; }

        @Override
        boolean advance(boolean visibleOnLastDraw) {
            // HCZGeyserDebris_Fall (sonic3k.asm:65047-65063) starts with a zero
            // timer. HCZGeyserDebris_WaterDrag (sonic3k.asm:65081-65093) keeps
            // the remainder when the debris enters water.
            if (--animTimer < 0) {
                animTimer = sinking ? 9 : 2;
                mappingFrame = (mappingFrame + 1) & 7;
            }
            SubpixelMotion.moveSprite(motion, sinking ? 8 : 0x38);
            if (sinking) {
                return visibleOnLastDraw;
            }

            int water = waterLevel();
            if (water != 0 && (motion.y & 0xFFFF) > water) {
                // Only the velocity words change. Keep both subpixels and try
                // one forward allocation for the splash.
                motion.yVel = 0;
                motion.xVel >>= 2;
                sinking = true;
                spawnDynamicObject(new WaterWallSplashChild(motion.x, water));
            }
            return true;
        }

        @Override
        public void appendRenderCommands(List<GLCommand> commands) {
            PatternSpriteRenderer renderer = getRenderer(Sonic3kObjectArtKeys.HCZ_GEYSER_DEBRIS);
            if (renderer != null) {
                renderer.drawFrameIndex(mappingFrame, motion.x, motion.y, false, false);
            } else {
                appendDebugBox(commands, motion.x, motion.y, 8, 12, 0.3f, 0.6f, 1.0f);
            }
        }
    }

    /** Standard scripts 0-7 and the one irregular-delay splash script. */
    private abstract static class GeyserAnimation extends GeyserChild {
        // All three animation calls point to the S&K copy of
        // Ani_HCZWaterWall (sonic3k.asm:65137-65138).
        private static final int ANI_HCZ_WATER_WALL = 0x30260;
        private int animFrame;

        GeyserAnimation(ObjectSpawn spawn, String name) {
            super(spawn, name);
        }

        final void restartAnimation() {
            animTimer = 0;
            animFrame = 0;
        }

        /**
         * Animate_Sprite (sonic3k.asm:36197-36260) and
         * Animate_SpriteIrregularDelay (sonic3k.asm:36278-36347).
         * The wall uses only $FF (loop) and $FC
         * (advance routine). Return true on that routine change.
         */
        final boolean animate(int animation) {
            if (animTimer > 0) {
                animTimer--;
                return false;
            }
            try {
                var rom = services().romReader();
                int script = rom.readPointer16(ANI_HCZ_WATER_WALL, animation);
                boolean irregular = animation == 8;
                int offset = irregular ? animFrame * 2 : 1 + animFrame;
                int frame = rom.readU8(script + offset);
                if (frame == 0xFC) {
                    animFrame++;
                    return true;
                }
                if (frame == 0xFF) {
                    animFrame = 0;
                    frame = rom.readU8(script + 1);
                }
                animTimer = rom.readU8(irregular ? script + offset + 1 : script);
                mappingFrame = frame;
                animFrame++;
                return false;
            } catch (IOException e) {
                throw new UncheckedIOException("Cannot read Ani_HCZWaterWall", e);
            }
        }
    }

    static class WaterWallSprayChild extends GeyserAnimation {
        private final SubpixelMotion.State motion;
        private final boolean useBubbleArt;
        private int animId;
        private boolean routineChanged;

        WaterWallSprayChild(int x, int y, int xVel, int yVel,
                boolean useBubbleArt, int animId, String parentArtKey, int initialAnimTimer) {
            this(createSpraySpawn(x, y, xVel, yVel, useBubbleArt, animId, initialAnimTimer));
        }

        private WaterWallSprayChild(ObjectSpawn spawn) {
            super(spawn, "WaterWallSpray");
            int subtype = spawn.subtype();
            int yVel = (subtype & 0x80) != 0 ? -0x700 : 0;
            motion = new SubpixelMotion.State(spawn.x(), spawn.y(), 0, 0, signedRawYWord(spawn), yVel);
            useBubbleArt = (subtype & 0x40) != 0;
            animId = (subtype >> 2) & 3;
            animTimer = subtype & 3;
        }

        @Override public int getX() { return motion.x; }
        @Override public int getY() { return motion.y; }

        @Override
        public int getPriorityBucket() {
            // Both spray paths set priority $380 (sonic3k.asm:65010,65311).
            return 7;
        }

        @Override
        boolean advance(boolean visibleOnLastDraw) {
            // HCZGeyserSpray_Fall (sonic3k.asm:65100-65115) moves first and
            // runs the new surface animation on the crossing pass.
            boolean falling = animId < 4;
            if (falling) {
                SubpixelMotion.moveSprite(motion, 0x28);
                int water = waterLevel();
                if (water != 0 && (motion.y & 0xFFFF) > water) {
                    motion.y = water;
                    animId += 4;
                    restartAnimation();
                }
            }
            if (!visibleOnLastDraw) {
                return false;
            }
            // Only HCZGeyserSpray_OnWater tests routine (sonic3k.asm:65118-65125).
            // Bubble script 4 starts with $FC, so the crossing still draws and
            // the first OnWater pass retires it.
            routineChanged |= animate(animId);
            return falling || !routineChanged;
        }

        @Override
        public void appendRenderCommands(List<GLCommand> commands) {
            PatternSpriteRenderer renderer = getRenderer(useBubbleArt
                    ? Sonic3kObjectArtKeys.HCZ_BUBBLES : Sonic3kObjectArtKeys.HCZ_GEYSER_SPRAY);
            if (renderer != null) {
                renderer.drawFrameIndex(mappingFrame, motion.x, motion.y, false, false);
            }
        }
    }

    static class WaterWallSplashChild extends GeyserAnimation {
        WaterWallSplashChild(int x, int y) {
            this(createChildSpawn(x, y));
        }

        private WaterWallSplashChild(ObjectSpawn spawn) {
            super(spawn, "WaterWallSplash");
        }

        @Override public int getX() { return spawn.x(); }
        @Override public int getY() { return spawn.y(); }

        @Override
        public int getPriorityBucket() {
            // HCZGeyserDebris_MoveAndSplashCheck (sonic3k.asm:65054-65075) sets priority $200.
            return 4;
        }

        @Override
        boolean advance(boolean visibleOnLastDraw) {
            // HCZGeyserSplash_Animate (sonic3k.asm:65128-65135).
            return visibleOnLastDraw && !animate(8);
        }

        @Override
        public void appendRenderCommands(List<GLCommand> commands) {
            PatternSpriteRenderer renderer = getRenderer(Sonic3kObjectArtKeys.HCZ_GEYSER_SPRAY);
            if (renderer != null) {
                renderer.drawFrameIndex(mappingFrame, getX(), getY(), false, false);
            }
        }
    }
}
