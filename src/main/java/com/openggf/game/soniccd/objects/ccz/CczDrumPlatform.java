package com.openggf.game.soniccd.objects.ccz;

import com.openggf.game.PlayableEntity;
import com.openggf.game.soniccd.objects.art.CdObjectArtProvider;
import com.openggf.graphics.GLCommand;
import com.openggf.level.objects.ObjectManagerInternalAccess;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.ObjectVisualFacing;
import com.openggf.level.objects.ReevaluatingSolidObject;

import java.util.List;

/**
 * Drum platform ($28). The shipped stages use the legacy branch of
 * ObjDrumPlatform (Level/Collision Chaos/Objects/Drum Platform/Main.asm:19-45),
 * which checks the base X against the camera chunk even when the drum is on screen.
 * The subtype selects the starting step in ObjDrumPlatform_MotionData (:221-240).
 * Only steps 2–5 are solid. Each step lasts four calls with {@code aniArtTimers}
 * at zero outside the past. CheckTopSolid (:57-85) requires the last draw's
 * on-screen flag and chooses its past-only radius by mapping frame.
 */
@com.openggf.level.objects.CameraRelativeDraw(com.openggf.level.objects.CameraRelativeDraw.Use.CULL_ONLY)
public final class CczDrumPlatform extends CczObject implements ReevaluatingSolidObject,
        ObjectVisualFacing.NonDirectional {
    /** ObjDrumPlatform_MotionData: velocity (whole pixels), Y radius, mapping frame (:221-240). */
    private static final int[][] MOTION = {
            {1, 8, 0}, {5, 8, 1}, {6, 0xC, 2}, {8, 0xB, 3}, {8, 0xB, 4}, {8, 0xB, 5}, {6, 0xB, 6}, {5, 8, 7},
            {1, 8, 8}, {0xFF, 4, 9}, {0xFB, 4, 0xA}, {0xFA, 8, 0xA}, {0xF8, 8, 0xA}, {0xF8, 8, 0xA},
            {0xF8, 8, 0xA}, {0xFA, 8, 0xA}, {0xFB, 8, 0xA}, {0xFF, 4, 0xB}};
    /** ObjDrumPlatform_Priorities (:251-253). */
    private static final int[] PRIORITIES = {5, 4, 3, 2, 2, 2, 3, 4, 5, 6, 6, 6};

    private int baseX;               // oVar32
    private int velocity;            // oVar36: byte at $36, so a whole-pixel 8.8 velocity
    private int stepTimer;           // oVar3A
    private int step;                // oVar3B
    private int yVel;

    public CczDrumPlatform(ObjectSpawn spawn) {
        super(spawn, "Drum platform");
    }

    @Override
    public void update(int vIntRunCount, PlayableEntity player) {
        switch (routine) {
            case 0 -> init();
            case 2 -> early(player);
            case 4 -> solidCycle();
            default -> late(player);
        }
    }

    /** ObjDrumPlatform_Init (:89-108): ends with an rts, so the first cycle runs next frame. */
    private void init() {
        tileWord = CczObjectArt.DRUM_PLATFORM_TILE;
        priority = 3;
        width = 0x18;
        baseX = x;
        routine = 2;
        step = spawn.subtype() & 0xFF;
        if (step < 2) return;
        routine += 2;
        if (step < 6) return;
        routine += 2;
    }

    private boolean eligible() {
        if (timeZone() == 0) return false;                                 // tst.b timeZone; beq .End
        return aniArtTimer() == 0;                                         // tst.b aniArtTimers; bne .End
    }

    private int aniArtTimer() {
        var levels = services().levelManager();
        var manager = levels == null ? null : levels.getAnimatedPatternManager();
        return manager instanceof CczAnimationTimer timer ? timer.aniArtTimer() & 0xFF : 0;
    }

    /** ObjDrumPlatform_EarlyNonSolidCycle (:112-136). */
    private void early(PlayableEntity player) {
        while (true) {
            if (stepTimer == 0) {
                getOffObject(player);
                loadMotionStep();
                return;
            }
            if (!eligible()) return;
            applyVelocity();
            stepTimer = (stepTimer - 1) & 0xFF;
            if (stepTimer != 0) return;
            step = (step + 1) & 0xFF;
            if (step >= 2) {
                routine += 2;
                return;
            }
        }
    }

    /** ObjDrumPlatform_SolidCycle (:140-163). */
    private void solidCycle() {
        while (true) {
            checkTopSolid();
            if (stepTimer == 0) {
                loadMotionStep();
                return;
            }
            if (!eligible()) return;
            applyVelocity();
            stepTimer = (stepTimer - 1) & 0xFF;
            if (stepTimer != 0) return;
            step = (step + 1) & 0xFF;
            if (step >= 6) {
                routine += 2;
                return;
            }
        }
    }

    /** ObjDrumPlatform_LateNonSolidCycle (:167-193). */
    private void late(PlayableEntity player) {
        while (true) {
            if (stepTimer == 0) {
                getOffObject(player);
                loadMotionStep();
                return;
            }
            if (!eligible()) return;
            applyVelocity();
            stepTimer = (stepTimer - 1) & 0xFF;
            if (stepTimer != 0) return;
            step = (step + 1) & 0xFF;
            if (step >= 0x12) {
                stepTimer = 0;                                             // clr.w oDrumPlatformStepTimer: timer and step
                step = 0;
                routine = 2;
                return;
            }
        }
    }

    private void getOffObject(PlayableEntity player) {
        var objects = services().objectManager();
        if (objects != null && player != null) ObjectManagerInternalAccess.releaseFromReevaluatingSolid(objects, player, this);
    }

    /** ObjDrumPlatform_CheckTopSolid (:57-85). */
    private void checkTopSolid() {
        if (!renderFlagOnScreen()) return;                                 // btst #7,oSprFlags; beq .End
        if (timeZone() == 0) {
            int radius = -1;
            if (mapFrame == 2) radius = 8;
            else if (mapFrame >= 3 && mapFrame <= 6) radius = 5;
            if (radius >= 0) yRadius = radius;                             // .SetHeight
        }
        solidObject(Entry.TOP);
    }

    /** ObjDrumPlatform_ApplyVelocity (:197-203). */
    private void applyVelocity() {
        yVel = (short) (velocity << 8);
        addToY(yVel << 8);
    }

    /** ObjDrumPlatform_LoadMotionStep and _SetPriority (:207-217, 245-249). */
    private void loadMotionStep() {
        int[] record = MOTION[Math.min(step, MOTION.length - 1)];
        velocity = (byte) record[0];
        yRadius = record[1];
        mapFrame = record[2];
        stepTimer = 4;
        priority = PRIORITIES[mapFrame];
    }

    @Override public int solidWidth() { return width; }
    @Override public int solidYRadius() { return yRadius; }
    @Override public int solidYVelocity() { return yVel; }

    @Override protected boolean despawnsByCheckObjDespawn() { return true; }
    @Override protected int despawnX() { return baseX; }

    @Override
    public boolean isCustomOutOfRange(int cameraX) {
        return routine != 0 && outsideChunkRange(baseX, cameraX);
    }

    @Override
    public void appendRenderCommands(List<GLCommand> commands) {
        if (routine == 0) return;
        CdObjectArtProvider provider = provider();
        if (provider == null) return;
        String key = CczObjectArt.key(provider, CczObjectArt.DRUM_PLATFORM, tileWord, services().camera().getX());
        if (key != null) drawFrame(key, mapFrame, false, false);
    }

    public int step() { return step; }
    public int stepTimer() { return stepTimer; }
}
