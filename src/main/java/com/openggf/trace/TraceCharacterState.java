package com.openggf.trace;

import com.openggf.game.GameServices;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectInstance;
import com.openggf.level.objects.ObjectManager;
import com.openggf.physics.Direction;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.sprites.playable.SidekickCpuController;

/**
 * Per-character trace state used for optional sidekick tracking in schema v5+.
 */
public record TraceCharacterState(
    boolean present,
    short x,
    short y,
    short xSpeed,
    short ySpeed,
    short gSpeed,
    byte angle,
    boolean air,
    boolean rolling,
    int groundMode,
    int xSub,
    int ySub,
    int routine,
    int statusByte,
    int standOnObj,
    int animationId,
    int mappingFrame
) {

    /** Backward-compatible constructor for pre-animation trace fixtures. */
    public TraceCharacterState(
            boolean present,
            short x,
            short y,
            short xSpeed,
            short ySpeed,
            short gSpeed,
            byte angle,
            boolean air,
            boolean rolling,
            int groundMode,
            int xSub,
            int ySub,
            int routine,
            int statusByte,
            int standOnObj) {
        this(present, x, y, xSpeed, ySpeed, gSpeed, angle, air, rolling, groundMode,
                xSub, ySub, routine, statusByte, standOnObj, -1, -1);
    }

    private static final TraceCharacterState ABSENT = new TraceCharacterState(false,
            (short) 0, (short) 0, (short) 0, (short) 0, (short) 0,
            (byte) 0, false, false, 0, 0, 0, -1, -1, -1, -1, -1);

    public static TraceCharacterState absent() {
        return ABSENT;
    }

    /**
     * Capture the current engine state of a playable sprite in the
     * same shape the recorded CSV uses. Shared by headless and live
     * replay paths so both compare apples-to-apples.
     */
    public static TraceCharacterState fromSprite(AbstractPlayableSprite sprite) {
        if (sprite == null || !sprite.isNativeSlotPresent()) {
            return absent();
        }
        var level = GameServices.levelOrNull();
        ObjectManager om = level != null ? level.getObjectManager() : null;
        int standOnSlot = -1;
        if (om != null) {
            ObjectInstance ridingObj = om.getRidingObject(sprite);
            if (ridingObj instanceof AbstractObjectInstance aoi && aoi.getSlotIndex() >= 0) {
                standOnSlot = aoi.getSlotIndex();
            }
        }
        int statusByte = statusByteFromSprite(sprite);
        int routine = routineFromSprite(sprite);
        return new TraceCharacterState(true,
                sprite.getCentreX(),
                sprite.getCentreY(),
                sprite.getXSpeed(),
                sprite.getYSpeed(),
                sprite.getGSpeed(),
                sprite.getAngle(),
                sprite.getAir(),
                sprite.getRolling(),
                sprite.getGroundMode().ordinal(),
                sprite.getXSubpixelRaw(),
                sprite.getYSubpixelRaw(),
                routine,
                statusByte,
                standOnSlot,
                sprite.getAnimationId(),
                sprite.getMappingFrame());
    }

    public static int routineFromSprite(AbstractPlayableSprite sprite) {
        if (sprite == null) {
            return -1;
        }
        Integer override = sprite.getObjectRoutineOverride();
        if (override != null) {
            // See AbstractPlayableSprite#objectRoutineOverride: a custom ROM object has
            // swapped out Player_1's dispatch and reuses routine(a0) for its own state
            // machine (e.g. Obj_Sonic_RotatingSlotBonus, sonic3k.asm:98746-98749). Report
            // that raw value verbatim rather than deriving one from hurt/dead/CPU state.
            return override;
        }
        if (sprite.getDead()) {
            // Once the corpse crosses the restart row the death routine advances its own
            // routine by 2 to the restart/gone routine 8: S1 Sonic_HandleDeath
            // (docs/s1disasm/_incObj/01 Sonic.asm:2013), S2 CheckGameOver
            // (docs/s2disasm/s2.asm:38281), S3K loc_12432/loc_12478
            // (docs/skdisasm/sonic3k.asm:24582,24599) and Sonic CD ObjSonic_DeadChkGone
            // (scddisasm src/Level/_Objects/Sonic/Main.asm:2417).
            return sprite.isInDeathRestartRoutine() ? 0x08 : 0x06;
        }
        if (sprite.isDrowningPreDeath()
                && sprite.getGameRules() != null
                && sprite.getGameRules().drowningBubble() != null
                && sprite.getGameRules().drowningBubble().drownInstallsDedicatedPlayerRoutine()) {
            // Between running out of air and dying, S3K's AirCountdown_ReduceAir
            // installs routine $C (sonic3k.asm:33539-33575); S1/S2 keep routine 2.
            return 0x0C;
        }
        boolean retainObjectLandingRoutine = sprite.getGameRules() != null
                && sprite.getGameRules().playerMovement() != null
                && sprite.getGameRules().playerMovement().objectSolidHurtLandingRetainsRoutine();
        if (sprite.isHurt()
                || (retainObjectLandingRoutine
                        && sprite.getHurtAtFrameStart()
                        && sprite.isOnObject()
                        && !sprite.getHurtRecoveryCompletedThisFrame())) {
            // S2 Obj02_Hurt owns object-solid landing samples until the next
            // Obj02_Control tick unless Tails_HurtStop already completed in
            // this sampled frame (docs/s2disasm/s2.asm:41063-41112). S3K's
            // sampled player routine is already normal on the corresponding
            // RideObject_SetRide closure, so it does not opt into this latch.
            return 0x04;
        }
        SidekickCpuController cpu = sprite.getCpuController();
        if (sprite.isCpuControlled()
                && cpu != null
                && cpu.getState() == SidekickCpuController.State.DEAD_FALLING) {
            return 0x06;
        }
        return 0x02;
    }

    public static int statusByteFromSprite(AbstractPlayableSprite sprite) {
        int statusByte = 0;
        if (sprite.getDirection() == Direction.LEFT) {
            statusByte |= 0x01;
        }
        if (sprite.getAir()) statusByte |= 0x02;
        if (sprite.getRolling()) statusByte |= 0x04;
        if (sprite.isOnObject()) statusByte |= 0x08;
        if (sprite.getRollingJump()) statusByte |= 0x10;
        if (sprite.getPushing()) statusByte |= 0x20;
        if (sprite.isInWater()) statusByte |= 0x40;
        return statusByte;
    }


    /** Parse the symmetric 17-column character block introduced by CSV v7. */
    public static TraceCharacterState parseV7CsvColumns(String[] parts, int offset) {
        return parseCharacter(new Columns() {
            private int next = offset;

            @Override public int number(int radix) {
                return Integer.parseInt(parts[next++].trim(), radix);
            }

            @Override public boolean flag() {
                return !parts[next++].trim().equals("0");
            }

            @Override public void skip(int count) {
                next += count;
            }
        });
    }

    interface Columns {
        int number(int radix);
        boolean flag();
        void skip(int count);

        default int hex() {
            return number(16);
        }
    }

    static TraceCharacterState parseCharacter(Columns fields) {
        if (!fields.flag()) {
            fields.skip(16);
            return absent();
        }
        // Narrowing the hexadecimal words also gives negative speeds their sign.
        return new TraceCharacterState(
                true,
                (short) fields.hex(), (short) fields.hex(),
                (short) fields.hex(), (short) fields.hex(), (short) fields.hex(),
                (byte) fields.hex(), fields.flag(), fields.flag(),
                fields.number(10), // ground mode is decimal
                fields.hex(), fields.hex(), fields.hex(), fields.hex(),
                fields.hex(), fields.hex(), fields.hex());
    }

    public String formatDiagnostics(String label) {
        if (!present) {
            return label + "=absent";
        }
        String diagnostics = String.format(
            "%s=sub=(%04X,%04X) rtn=%02X status=%02X onObj=%02X",
            label, xSub, ySub, routine, statusByte, standOnObj);
        if (animationId >= 0 && mappingFrame >= 0) {
            diagnostics += String.format(" anim=%02X map=%02X", animationId, mappingFrame);
        }
        return diagnostics;
    }

    /**
     * Equality used only by replay pacing/bootstrap heuristics.
     *
     * <p>Animation is deliberately excluded: selecting the physics-only gate
     * must not let new animation observations alter how trace frames are paced.
     */
    public boolean physicsStateEquals(TraceCharacterState other) {
        return other != null
                && present == other.present
                && x == other.x && y == other.y
                && xSpeed == other.xSpeed && ySpeed == other.ySpeed && gSpeed == other.gSpeed
                && angle == other.angle && air == other.air && rolling == other.rolling
                && groundMode == other.groundMode
                && xSub == other.xSub && ySub == other.ySub
                && routine == other.routine && statusByte == other.statusByte
                && standOnObj == other.standOnObj;
    }
}
