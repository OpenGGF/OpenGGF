package com.openggf.game.sonic2.objects;

import com.openggf.game.PlayableEntity;
import com.openggf.game.sonic2.scroll.Sonic2ZoneConstants;
import com.openggf.graphics.GLCommand;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.SpawnRewindRecreatable;
import java.util.List;

/** One of Level_ChkWater's two permanent Obj04 slots. Both share the staged surface renderer. */
public final class WaterSurfaceObjectInstance extends AbstractObjectInstance implements SpawnRewindRecreatable,
        com.openggf.game.internal.HostedEncounterEntry.CarriedEffect {
    // Anim_obj04 (s2.asm:46356-46361): every 16-pass section alternates two frames.
    private static final int[] CHEMICAL_FRAMES = {0, 1, 1, 2, 2, 1, 1, 0};

    private int x;
    private int y;
    private int animationIndex;
    private int animationDuration;
    private int mappingFrame;

    public WaterSurfaceObjectInstance(ObjectSpawn spawn) {
        super(spawn, "WaterSurface");
        x = spawn.x();
        y = spawn.y();
    }

    @Override
    public void update(int vIntRunCount, PlayableEntity player) {
        var level = services().levelManager();
        int zone = level.getFeatureZoneId();
        // Obj04_Init/Action/Action2 (s2.asm:46294-46401) sample Water_Level_1
        // and advance the selected animation on each executed object callback.
        y = services().waterSystem().getVisualWaterLevelY(zone, level.getFeatureActId());
        if (zone == Sonic2ZoneConstants.ROM_ZONE_ARZ) {
            if (--animationDuration < 0) {
                animationDuration = 5;
                mappingFrame = (mappingFrame + 1) & 1;
            }
        } else {
            mappingFrame = CHEMICAL_FRAMES[(animationIndex / 16) * 2 + (animationIndex & 1)];
            animationIndex = (animationIndex + 1) & 0x3F;
        }
    }

    /** UpdateWaterSurface (s2.asm:5229-5255) runs after camera deformation. */
    public void positionForNextFrame(int cameraX, int levelFrame) {
        // With the shipped fixBugs=0 path the odd-frame shift is unconditional.
        x = (short) (cameraX + getSpawn().x() + ((levelFrame & 1) << 5));
    }

    /** Both halves follow the camera, and the runway keeps the level's water. */
    @Override public void rebaseWorldX(int delta) {
        x = (short) (x + delta);
    }

    public int mappingFrame() {
        return mappingFrame;
    }

    @Override public int getX() { return x; }
    @Override public int getY() { return y; }
    @Override public boolean usesCustomOutOfRangeCheck() { return true; }

    @Override
    public void appendRenderCommands(List<GLCommand> commands) {
        // The zone's staged water-surface renderer draws the two halves together.
    }
}
