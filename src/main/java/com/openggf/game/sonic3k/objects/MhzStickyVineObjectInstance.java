package com.openggf.game.sonic3k.objects;

import com.openggf.game.PlayableEntity;
import com.openggf.game.sonic3k.Sonic3kObjectArtKeys;
import com.openggf.graphics.GLCommand;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.NativeObjectQueries;
import com.openggf.level.objects.ObjectLifetimeOps;
import com.openggf.level.objects.ObjectPlayerParticipationPolicy;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.ObjectVisualFacing;
import com.openggf.level.objects.ObjectServices;
import com.openggf.level.objects.SpawnRewindRecreatable;
import com.openggf.physics.TrigLookupTable;
import com.openggf.sprites.NativePositionOps;
import com.openggf.sprites.managers.SpinDashState;
import com.openggf.sprites.playable.AbstractPlayableSprite;

import java.util.Arrays;
import java.util.List;

/**
 * S3K SKL object $0A - MHZ sticky vine.
 *
 * <p>ROM reference: {@code Obj_MHZStickyVine}. This ports the route-critical
 * overlap capture, child-chain deformation state, player pull, and spindash
 * release handoff into the retraction routine.
 */
public final class MhzStickyVineObjectInstance extends AbstractObjectInstance implements SpawnRewindRecreatable, ObjectVisualFacing.NonDirectional {

    private static final int GRAB_X_BIAS = 0x0C;
    private static final int GRAB_X_RANGE = 0x18;
    private static final int GRAB_Y_BIAS = 0x18;
    private static final int GRAB_Y_RANGE = 0x30;
    private static final int SPINDASH_RELEASE_DELAY = 0x10;

    private int displaySlot = -1;
    private AbstractPlayableSprite capturedPlayer;
    private boolean active;
    private boolean spindashReleaseArmed;
    private boolean retracting;
    private int spindashReleaseTimer;
    private int retractX;
    private int retractY;
    private int retractYSpeed;

    public MhzStickyVineObjectInstance(ObjectSpawn spawn) {
        super(spawn, "MHZStickyVine");
        // Only the display child receives render_flags.level_fg.
        setRomWorldPositioned(false);
    }

    @Override
    public void update(int vIntRunCount, PlayableEntity playerEntity) {
        if (displaySlot < 0) {
            // Obj_MHZStickyVine (sonic3k.asm:83049-83078) requires one later
            // SST. Both the successful init and the failed allocation return
            // before player capture and the ordinary range tail.
            var display = spawnChild(() -> new Display(
                    new ObjectSpawn(spawn.x(), spawn.y(), 0, 0, 0, false, 0)));
            displaySlot = display.getSlotIndex();
            if (displaySlot < 0) ObjectLifetimeOps.deleteNoRespawn(this);
            return;
        }

        var objects = services().objectManager();
        var display = NativeObjectQueries.atSlot(objects, displaySlot, Display.class);
        if (retracting) {
            updateRetraction(display);
        } else if (!active) {
            // loc_3EACA (sonic3k.asm:83081-83110) checks both players. A
            // capture installs the pull routine for the next dispatch.
            scanNativePlayers(playerEntity);
        } else if (capturedPlayer != null) {
            updateActivePlayer(capturedPlayer, display);
        }
        // loc_3EBF8 (sonic3k.asm:83193-83211) clears the placement latch
        // and deletes the referenced sprite before deleting the parent.
        // Intervening slots can reuse the child's slot on this same pass.
        if (!isInRange()) {
            if (display != null) objects.removeDynamicObject(display);
            ObjectLifetimeOps.destroyRespawnableOffscreen(this);
        }
    }

    @Override public boolean usesCustomOutOfRangeCheck() { return true; }
    @Override public void appendRenderCommands(List<GLCommand> commands) { }

    /** loc_3ED0A (sonic3k.asm:83322-83323) draws the eight pieces as one sprite. */
    static final class Display extends AbstractObjectInstance
            implements SpawnRewindRecreatable, ObjectVisualFacing.NonDirectional {
        private static final int PIECES = 8;
        private final int[] segmentX = new int[PIECES];
        private final int[] segmentY = new int[PIECES];

        Display(ObjectSpawn spawn) {
            super(spawn, "MHZStickyVineDisplay");
            Arrays.fill(segmentX, spawn.x());
            Arrays.fill(segmentY, spawn.y());
        }

        private void stretchTo(int targetX, int targetY) {
            // sub_3EC2A (sonic3k.asm:83216-83245) takes an arithmetic
            // eighth of each 16.16 delta, then writes from piece 7 down.
            int x = spawn.x() << 16;
            int y = spawn.y() << 16;
            int dx = (targetX - x) >> 3;
            int dy = (targetY - y) >> 3;
            for (int i = PIECES - 1; i >= 0; i--) {
                segmentX[i] = x >>> 16;
                segmentY[i] = y >>> 16;
                x += dx;
                y += dy;
            }
        }

        @Override public void update(int vIntRunCount, PlayableEntity player) { }
        @Override public boolean requiresSameFrameUpdate() { return true; }
        @Override public boolean usesCustomOutOfRangeCheck() { return true; }
        // Obj_MHZStickyVine (sonic3k.asm:83055-83063) sets $200 priority and $80 extents.
        @Override public int getPriorityBucket() { return 4; }
        @Override public int getOnScreenHalfWidth() { return 0x80; }
        @Override public int getOnScreenHalfHeight() { return 0x80; }

        @Override
        public void appendRenderCommands(List<GLCommand> commands) {
            var renderer = getRenderer(Sonic3kObjectArtKeys.MHZ_STICKY_VINE);
            if (renderer == null) return;
            for (int i = 0; i < PIECES; i++) {
                renderer.drawFrameIndex(0, segmentX[i], segmentY[i], false, false);
            }
        }
    }

    @Override
    public String traceDebugDetails() {
        return super.traceDebugDetails()
                + " active=" + active
                + " retracting=" + retracting
                + " armed=" + spindashReleaseArmed
                + " timer=" + spindashReleaseTimer;
    }

    private void updateActivePlayer(AbstractPlayableSprite player, Display display) {
        // The cartridge refreshes the delay while the rev-counter dash is charging.
        // Timed charge only arms on a full release. A cancelled charge leaves the vine attached.
        boolean cartridgeCharge = player.getSpindash();
        boolean escape = !SpinDashState.canCharge(player) && player.isJumpJustPressed()
                && (player.isLeftPressed() || player.isRightPressed());
        if (cartridgeCharge || !spindashReleaseArmed && (SpinDashState.releasedTimedDash(player) || escape)) {
            spindashReleaseArmed = true;
            spindashReleaseTimer = SPINDASH_RELEASE_DELAY;
        }

        if (display != null) display.stretchTo(fixedX(player), fixedY(player));
        applyStickyPull(player);

        if (spindashReleaseArmed && !cartridgeCharge) {
            spindashReleaseTimer--;
            if (spindashReleaseTimer <= 0) {
                beginRetraction(player);
            }
        }
    }

    private void updateRetraction(Display display) {
        // loc_3EB50 (sonic3k.asm:83128-83191) draws the previous endpoint
        // before stepping it. Word moves retain both fractional parts.
        if (display != null) display.stretchTo(retractX, retractY);
        int dx = (retractX >>> 16) - spawn.x();
        dx = dx < 0 ? Math.min(0, dx + 2) : Math.max(0, dx - 2);
        retractX = ((spawn.x() + dx) << 16) | (retractX & 0xFFFF);

        int dy = (retractY >>> 16) - spawn.y();
        if (dy != 0) {
            if (dy < 0 || retractYSpeed < 0) {
                retractY += retractYSpeed << 8;
                retractYSpeed = (short) (retractYSpeed + 0x38);
                if (dy < 0 && (retractY >>> 16) >= spawn.y()) clampRetractionY();
            } else {
                retractY -= 2 << 16;
                if ((retractY >>> 16) < spawn.y()) clampRetractionY();
            }
        }
        // loc_3EBEE tests the new X delta but the Y delta from entry.
        if (dx == 0 && dy == 0) retracting = false;
    }

    private void clampRetractionY() {
        retractY = (spawn.y() << 16) | (retractY & 0xFFFF);
        retractYSpeed = 0;
    }

    private void beginRetraction(AbstractPlayableSprite player) {
        // loc_3ECCC (sonic3k.asm:83301-83313) copies the post-pull longwords.
        retractX = fixedX(player);
        retractY = fixedY(player);
        retractYSpeed = -0x0600;
        spindashReleaseArmed = false;
        active = false;
        capturedPlayer = null;
        retracting = true;
    }

    private static int fixedX(AbstractPlayableSprite player) {
        return (player.getCentreX() << 16) | (player.getXSubpixelRaw() & 0xFFFF);
    }

    private static int fixedY(AbstractPlayableSprite player) {
        return (player.getCentreY() << 16) | (player.getYSubpixelRaw() & 0xFFFF);
    }

    private void scanNativePlayers(PlayableEntity playerEntity) {
        if (playerEntity instanceof AbstractPlayableSprite player) {
            tryCapture(player);
        }
        ObjectServices services = tryServices();
        if (services == null) {
            return;
        }
        for (PlayableEntity participant : services.playerQuery().playersFor(
                ObjectPlayerParticipationPolicy.NATIVE_P1_P2)) {
            if (participant != playerEntity && participant instanceof AbstractPlayableSprite sprite) {
                tryCapture(sprite);
            }
        }
    }

    private void tryCapture(AbstractPlayableSprite player) {
        if (isInStickyWindow(player)
                && !player.isObjectControlled()
                && !player.isHurt()
                && !player.getDead()
                && !player.isDebugMode()) {
            active = true;
            capturedPlayer = player;
        }
    }

    /**
     * ROM: {@code sub_3EC66} (sonic3k.asm:83251-83317). Computes the pull vector via
     * {@code GetArcTan}/{@code GetSineCosine} over the full ROM-precision (x_pos:x_sub)
     * delta to the vine anchor and subtracts it from the player's position, honouring
     * the distinct air vs ground branches.
     */
    private void applyStickyPull(AbstractPlayableSprite player) {
        // sub_3EC2A: full 32-bit (pixel:subpixel) delta between the player and the anchor,
        // in the same Q16.16 representation as the ROM's x_pos(a1)/y_pos(a1) longword.
        int vineXQ = spawn.x() << 16;
        int vineYQ = spawn.y() << 16;
        int playerXQ = fixedX(player);
        int playerYQ = fixedY(player);

        // sub_3EC66: "swap d1/d2" keeps only the integer pixel delta for the arctan input.
        short dxPixel = (short) ((playerXQ - vineXQ) >> 16);
        short dyPixel = (short) ((playerYQ - vineYQ) >> 16);
        short d3 = (short) ((Math.abs(dxPixel) + Math.abs(dyPixel)) * 2);

        int angle = TrigLookupTable.calcAngle(dxPixel, dyPixel);
        int sin = TrigLookupTable.sinHex(angle);
        int cos = TrigLookupTable.cosHex(angle);

        // muls.w d3,d1 / asl.l #2,d1 -- x_pos -= cos(angle)*d3*4 (full sub-pixel precision).
        int xPullQ = (cos * d3) << 2;
        // muls.w d3,d0 / asl.l #1,d0 -- y_pos -= sin(angle)*d3*2, applied only while airborne.
        int yPullQ = (sin * d3) << 1;

        int newXQ = playerXQ - xPullQ;
        player.setSubpixelRaw(newXQ & 0xFFFF, player.getYSubpixelRaw());
        NativePositionOps.writeXPosPreserveSubpixel(player, newXQ >> 16);

        if (player.getAir()) {
            int newYQ = playerYQ - yPullQ;
            player.setSubpixelRaw(player.getXSubpixelRaw(), newYQ & 0xFFFF);
            NativePositionOps.writeYPosPreserveSubpixel(player, newYQ >> 16);
            if (player.getYSpeed() >= 0) {
                player.setXSpeed((short) (player.getXSpeed() >> 1));
            }
        } else {
            // asr.l #8,d1 then tst.w/neg.w -- pullStrength is the low word of the x-pull
            // delta, scaled from Q16.16 down to the Q8.8 units ground_vel is stored in.
            int pullStrength = Math.abs((short) (xPullQ >> 8));
            int groundSpeedMagnitude = Math.abs(player.getGSpeed());
            if (groundSpeedMagnitude >= 0x200 && groundSpeedMagnitude - 0x10 < pullStrength) {
                player.setGSpeed((short) (player.getGSpeed() >> 1));
            }
        }
        player.setPushing(false);
    }

    private boolean isInStickyWindow(AbstractPlayableSprite player) {
        int relX = player.getCentreX() - spawn.x() + GRAB_X_BIAS;
        if (relX < 0 || relX >= GRAB_X_RANGE) {
            return false;
        }
        int relY = player.getCentreY() - spawn.y() + GRAB_Y_BIAS;
        return relY >= 0 && relY < GRAB_Y_RANGE;
    }
}
