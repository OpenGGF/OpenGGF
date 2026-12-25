package com.openggf.game.sonic3k.objects;

import com.openggf.game.PlayableEntity;
import com.openggf.game.sonic3k.Sonic3kObjectArtKeys;
import com.openggf.graphics.GLCommand;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectRenderManager;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.ObjectLifetimeOps;
import com.openggf.level.objects.SubpixelMotion;
import com.openggf.level.objects.SpawnCoordinateZeroScalarArgsRewindRecreatable;
import com.openggf.level.render.PatternSpriteRenderer;

import java.util.List;

/** One of the six AIZEndBossDebris_Init children (sonic3k.asm:138805-138816). */
public class AizEndBossDebrisChild extends AbstractObjectInstance
        implements SpawnCoordinateZeroScalarArgsRewindRecreatable {

    // ROM: Obj_VelocityIndex entries 0-5, used with Set_IndexedVelocity d0=0
    // Each child's subtype (0,2,4,6,8,$A) indexes as subtype*2 bytes
    private static final int[][] DEBRIS_VELOCITIES = {
            {-0x100, -0x100},  // subtype 0: entry 0
            { 0x100, -0x100},  // subtype 2: entry 1
            {-0x200, -0x200},  // subtype 4: entry 2
            { 0x200, -0x200},  // subtype 6: entry 3
            {-0x300, -0x200},  // subtype 8: entry 4
            { 0x300, -0x200},  // subtype $A: entry 5
    };

    // ChildObjDat_AIZEndBossDebris (sonic3k.asm:139139-139152).
    static final int[][] DEBRIS_OFFSETS = {
            {-0x10, -0x10},
            { 0x10, -0x10},
            {-0x10,  0x08},
            { 0x10,  0x08},
            {-0x0C,  0x18},
            { 0x0C,  0x18},
    };

    // ROM: mapping_frame = $32 + (subtype / 2) = frames $32-$37
    private static final int FRAME_BASE = 0x32;

    // Captured on rewind after reconstruction with the placeholder child index.
    private int mappingFrame;
    private final SubpixelMotion.State motion;
    private boolean initialized;
    private boolean flicker;
    private boolean pendingDelete;

    AizEndBossDebrisChild(int x, int y, int index) {
        super(new ObjectSpawn(x, y, 0, 0, 0, false, 0), "AIZEndBossDebris");
        mappingFrame = FRAME_BASE + index;
        motion = new SubpixelMotion.State(x, y, 0, 0,
                DEBRIS_VELOCITIES[index][0], DEBRIS_VELOCITIES[index][1]);
    }

    @Override public int getX() { return motion.x; }
    @Override public int getY() { return motion.y; }
    @Override public boolean isPersistent() { return true; }

    @Override
    public void update(int vIntRunCount, PlayableEntity playerEntity) {
        if (pendingDelete) {
            ObjectLifetimeOps.expireDynamic(this);
        } else if (!initialized) {
            // The first dispatch installs Obj_FlickerMove and draws at rest.
            initialized = true;
        } else {
            pendingDelete = moveOutsideWindow(motion, services().camera().getX(), services().camera().getY());
            flicker = !flicker;
        }
    }

    // Obj_FlickerMove (sonic3k.asm:179086-179100) is shared by the
    // fragments and both arms. Go_Delete_Sprite_3 (179245-179249) changes
    // the routine in place. The slot remains occupied until the next pass.
    static boolean moveOutsideWindow(SubpixelMotion.State motion, int cameraX, int cameraY) {
        SubpixelMotion.moveSprite(motion, SubpixelMotion.S3K_GRAVITY);
        return isCoarseXOutOfRange(motion.x, cameraX, 0x280)
                || ((motion.y - cameraY + 0x80) & 0xFFFF) > 0x200;
    }

    @Override
    public void appendRenderCommands(List<GLCommand> commands) {
        if (!initialized || isDestroyed() || pendingDelete || flicker) return;
        ObjectRenderManager rm = services().renderManager();
        if (rm == null) return;
        PatternSpriteRenderer renderer = rm.getRenderer(Sonic3kObjectArtKeys.AIZ_END_BOSS);
        if (renderer == null || !renderer.isReady()) return;
        renderer.drawFrameIndex(mappingFrame, motion.x, motion.y, false, false);
    }

    @Override
    public boolean isHighPriority() {
        // ROM: Inherits art_tile from parent — make_art_tile(ArtTile_AIZEndBoss,0,1), priority=1
        return true;
    }

    @Override
    public int getPriorityBucket() {
        // ObjDat_AIZEndBossDebris uses $180 (bucket 3).
        return 3;
    }
}
