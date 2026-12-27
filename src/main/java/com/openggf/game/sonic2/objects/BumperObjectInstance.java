package com.openggf.game.sonic2.objects;

import com.openggf.level.objects.ObjectVisualFacing;

import com.openggf.game.PlayableEntity;

import com.openggf.audio.GameSound;
import com.openggf.game.sonic2.Sonic2ObjectArtKeys;
import com.openggf.level.objects.ObjectManagerInternalAccess;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.graphics.GLCommand;
import com.openggf.graphics.RenderPriority;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.RewindRecreateContext;
import com.openggf.level.objects.RewindRecreatable;
import com.openggf.level.objects.TouchActorContextPolicy;
import com.openggf.level.objects.TouchAttackBouncePolicy;
import com.openggf.level.objects.TouchCategoryDecodeMode;
import com.openggf.level.objects.TouchOverlapStopPolicy;
import com.openggf.level.objects.TouchResponseListener;
import com.openggf.level.objects.TouchResponseProvider;
import com.openggf.level.objects.TouchResponseProfile;
import com.openggf.level.objects.TouchResponseResult;
import com.openggf.level.objects.TouchShieldDeflectCapability;
import com.openggf.level.render.PatternSpriteRenderer;
import com.openggf.physics.TrigLookupTable;
import com.openggf.sprites.playable.AbstractPlayableSprite;

import java.util.List;

/**
 * CNZ Round Bumper Object (Obj44).
 * <p>
 * Bounces the player radially away from the bumper center when contacted.
 * Uses omnidirectional radial bounce physics with a slight wobble effect.
 * <p>
 * <b>Disassembly Reference:</b> s2.asm lines 44604-44706
 * <ul>
 *   <li>Obj44_Init: line 44616</li>
 *   <li>Obj44_Main: line 44632</li>
 *   <li>Obj44_BumpCharacter: line 44649</li>
 * </ul>
 *
 * <h3>ROM Constants</h3>
 * <table border="1">
 *   <tr><th>Property</th><th>Value</th><th>ROM Reference</th></tr>
 *   <tr><td>Object ID</td><td>0x44</td><td>ObjPtr_RoundBumper</td></tr>
 *   <tr><td>Bounce Velocity</td><td>$700 (1792)</td><td>line 44689</td></tr>
 *   <tr><td>Collision Flags</td><td>$D7</td><td>line 44624</td></tr>
 *   <tr><td>Collision Box</td><td>16x16 pixels</td><td>Touch_Sizes[0x17]</td></tr>
 *   <tr><td>width_pixels</td><td>$10 (16 px)</td><td>line 44622</td></tr>
 *   <tr><td>Sound</td><td>SndID_Bumper (0xB4)</td><td>line 44665</td></tr>
 *   <tr><td>Points</td><td>10</td><td>AddPoints2 with d0=1</td></tr>
 * </table>
 *
 * <h3>Art Data</h3>
 * <ul>
 *   <li>Art: ArtNem_CNZRoundBumper (art/nemesis/Round bumper from CNZ.nem)</li>
 *   <li>Mappings: Obj44_MapUnc_1F85A (mappings/sprite/obj44.asm)</li>
 *   <li>Frame 0: 2 pieces, 32x32 px (idle)</li>
 *   <li>Frame 1: 4 pieces, 48x52 px (hit animation)</li>
 * </ul>
 *
 * <h3>Physics (Obj44_BumpCharacter, line 44669)</h3>
 * <pre>
 * ; Calculate angle from bumper to player
 * angle = CalcAngle(bumper_x - player_x, bumper_y - player_y)
 *
 * ; Add wobble based on frame counter
 * angle += (Timer_frames &amp; 3)
 *
 * ; Apply velocity in calculated direction
 * x_vel = -sin(angle) * $700 >> 8
 * y_vel = -cos(angle) * $700 >> 8
 * </pre>
 *
 * <h3>Note on CNZ Map Bumpers</h3>
 * This object is distinct from the CNZ map-level bumper system (Check_CNZ_bumpers
 * at s2.asm line 32146) which uses $A00 velocity and SndID_LargeBumper sound.
 * The map bumpers are baked into level data files, not placed as objects.
 *
 * @see HexBumperObjectInstance Hex bumper with 4-direction quantized physics
 * @see BonusBlockObjectInstance Drop target with hit tracking
 */
public class BumperObjectInstance extends AbstractObjectInstance
        implements TouchResponseProvider, TouchResponseListener, RewindRecreatable, ObjectVisualFacing.NonDirectional {
    // Obj44 is a radial bumper; bounce direction belongs to the contact, not the bumper.

    // ========================================================================
    // ROM Constants
    // ========================================================================

    /**
     * Bounce velocity magnitude = $700 (1792 in 8.8 fixed point).
     * <p>
     * ROM Reference: s2.asm line 44689
     * <p>
     * Note: This differs from CNZ map bumpers which use $A00 (2560).
     */
    private static final int BOUNCE_VELOCITY = 0x700;

    /**
     * Collision box half-width = 8 pixels.
     * <p>
     * ROM Reference: Touch_Sizes[0x17] at s2.asm line 85271
     * (collision_flags $D7 -> index 0x17 -> 8,8 = 16x16 total box)
     */
    private static final int COLLISION_HALF_WIDTH = 8;

    /**
     * Collision box half-height = 8 pixels.
     * <p>
     * ROM Reference: Touch_Sizes[0x17] at s2.asm line 85271
     */
    private static final int COLLISION_HALF_HEIGHT = 8;

    private static final TouchResponseProfile TOUCH_RESPONSE_PROFILE = new TouchResponseProfile(
            TouchCategoryDecodeMode.SONIC2_SPECIAL_PROPERTY,
            true,
            false,
            false,
            TouchShieldDeflectCapability.NONE,
            0,
            TouchAttackBouncePolicy.STANDARD_ENEMY_KILL,
            TouchActorContextPolicy.MAIN_FULL_SIDEKICK_HURT_ONLY,
            TouchOverlapStopPolicy.STOP_AFTER_FIRST_OVERLAP_FOR_ALL_ACTORS);

    // ========================================================================
    // Animation Constants
    // ========================================================================

    /** Frame 0: Idle state */
    private static final int FRAME_IDLE = 0;

    /** Frame 1: Hit/compressed state */
    private static final int FRAME_HIT = 1;

    // ========================================================================
    // Instance State
    // ========================================================================

    private int animFrame = FRAME_IDLE;
    private int animTimer = 0;
    private int collisionProperty = 0;

    public BumperObjectInstance(ObjectSpawn spawn, String name) {
        super(spawn, name);
    }

    @Override
    public BumperObjectInstance recreateForRewind(RewindRecreateContext ctx) {
        return new BumperObjectInstance(ctx.spawn(), getName());
    }

    @Override
    public void update(int vIntRunCount, PlayableEntity playerEntity) {
        processPendingBounce(playerEntity, vIntRunCount);

        animFrame = CnzHitAnimation.frame(animTimer, FRAME_IDLE, FRAME_HIT);
        if (animTimer > 0) animTimer--;
    }

    private void processPendingBounce(PlayableEntity playerEntity, int vIntRunCount) {
        int pending = collisionProperty;
        if (pending == 0) {
            return;
        }

        if ((pending & 0x01) != 0 && playerEntity instanceof AbstractPlayableSprite player) {
            applyBounce(player, vIntRunCount);
        }
        if ((pending & 0x02) != 0) {
            if (services().playerQuery().nativeP2OrNull() instanceof AbstractPlayableSprite sidekick) {
                applyBounce(sidekick, vIntRunCount);
            }
        }
        collisionProperty = 0;
    }

    /**
     * Apply radial bounce to player with wobble effect.
     * <p>
     * ROM Reference: Obj44_BumpCharacter at s2.asm line 44669
     * <p>
     * Physics:
     * <ol>
     *   <li>Calculate angle from bumper center to player center</li>
     *   <li>Add (vIntRunCount &amp; 3) for wobble variation</li>
     *   <li>Apply velocity in that direction with magnitude $700</li>
     *   <li>Set player to airborne state</li>
     * </ol>
     *
     * @param player The player sprite to bounce
     * @param vIntRunCount object-visible V-int run count for wobble calculation
     */
    private void applyBounce(AbstractPlayableSprite player, int vIntRunCount) {
        // ROM: CalcAngle(x_pos(a0) - x_pos(a1), y_pos(a0) - y_pos(a1))
        // ROM x_pos is the center position. Use getCentreX()/getCentreY() to match.
        int dx = spawn.x() - player.getCentreX();
        int dy = spawn.y() - player.getCentreY();

        // CalcAngle using ROM lookup table (handles dx=dy=0 → returns 0x40 = down)
        int angle = TrigLookupTable.calcAngle((short) dx, (short) dy);

        // ROM: move.b (Level_frame_counter).w,d1 reads the high byte of the
        // big-endian word on 68k, then masks it with 3 (s2.asm:44675-44677).
        int levelFrameCounter = services().levelManager() != null
                ? services().levelManager().getFrameCounter()
                : vIntRunCount;
        angle = (angle + ((levelFrameCounter >> 8) & 3)) & 0xFF;

        // CalcSine + apply -$700 velocity
        // ROM: muls.w #-$700,d1; asr.l #8,d1 → x_vel = cos * -$700 / 256
        // ROM: muls.w #-$700,d0; asr.l #8,d0 → y_vel = sin * -$700 / 256
        int cosVal = TrigLookupTable.cosHex(angle);
        int sinVal = TrigLookupTable.sinHex(angle);
        int xVel = cosVal * -BOUNCE_VELOCITY >> 8;
        int yVel = sinVal * -BOUNCE_VELOCITY >> 8;

        player.setXSpeed((short) xVel);
        player.setYSpeed((short) yVel);

        // ROM: Set player state
        // bset #status.player.in_air,status(a0)
        // bclr #status.player.rolljumping,status(a0)
        // bclr #status.player.pushing,status(a0)
        // clr.b jumping(a0)
        player.setAir(true);
        player.setRollingJump(false);
        player.setJumping(false);
        player.setPushing(false);
        // Obj44 writes only x_vel/y_vel and state bits here; inertia is
        // preserved by the ROM routine (s2.asm:44669-44689).

        // AnimateSprite only restarts when the animation changes.
        if (animTimer == 0) animTimer = CnzHitAnimation.PASSES;

        // Play sound
        services().playSfx(GameSound.BUMPER);

        // Obj44_BumpCharacter (s2.asm:45139-45155) skips the limit on
        // untracked entries. The eleventh hit still bounces and plays sound.
        if (spawn.respawnTracked()) {
            var manager = services().objectManager();
            int hits = ObjectManagerInternalAccess.readSpawnLowBits(manager, spawn);
            if (hits >= 10) return;
            ObjectManagerInternalAccess.writeSpawnLowBits(manager, spawn, 0x7F, hits + 1);
        }
        Sonic2ObjectScore.award(services(), player, 10);
        spawnFreeChild(() -> new PointsObjectInstance(
                new ObjectSpawn(spawn.x(), spawn.y(), 0x29, 0, 0, false, 0),
                services(), 10));
    }

    @Override
    public int getCollisionFlags() {
        return 0xD7;
    }

    @Override
    public int getCollisionProperty() {
        return collisionProperty;
    }

    @Override
    public TouchResponseProfile getTouchResponseProfile() {
        return TOUCH_RESPONSE_PROFILE;
    }

    @Override
    public TouchResponseProfile getTouchResponseProfile(boolean multiRegionSource) {
        return TOUCH_RESPONSE_PROFILE;
    }

    @Override
    public boolean usesSonic2TouchSpecialPropertyResponse() {
        return true;
    }

    @Override
    public boolean requiresContinuousTouchCallbacks() {
        return true;
    }

    @Override
    public boolean requiresRenderFlagForTouch() {
        // S2 TouchResponse iterates collision_flags directly with no
        // render_flags.on_screen gate (s2.asm:84537-84551). Obj44 depends on
        // that path: Touch_Special increments collision_property, then
        // Obj44_Main consumes it for P1/P2 bounce bits (s2.asm:45093-45107).
        return false;
    }

    @Override
    public void onTouchResponse(PlayableEntity playerEntity, TouchResponseResult result, int frameCounter) {
        // loc_3FA00 (s2.asm:85758-85765) compares the actor with MainCharacter:
        // P1 adds one, native P2 adds two. CPU control does not identify the slot;
        // the second human must set the same Obj44 pending bit as CPU Tails.
        if (playerEntity != null && playerEntity == services().playerQuery().nativeP2OrNull()) {
            collisionProperty += 2;
        } else {
            collisionProperty += 1;
        }
    }

    // Obj44_Init move.b #1,priority(a0): docs/s2disasm/s2.asm:45095.
    private static final int PRIORITY_BUCKET = RenderPriority.bucket(1);

    @Override
    public int getPriorityBucket() {
        return PRIORITY_BUCKET;
    }

    @Override
    public void appendRenderCommands(List<GLCommand> commands) {
        PatternSpriteRenderer renderer = getRenderer(Sonic2ObjectArtKeys.BUMPER);
        if (renderer != null) {
            boolean hFlip = (spawn.renderFlags() & 0x1) != 0;
            boolean vFlip = (spawn.renderFlags() & 0x2) != 0;
            renderer.drawFrameIndex(animFrame, spawn.x(), spawn.y(), hFlip, vFlip);
        }
    }
}
