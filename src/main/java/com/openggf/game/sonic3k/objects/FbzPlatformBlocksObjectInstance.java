package com.openggf.game.sonic3k.objects;

import com.openggf.level.objects.ObjectVisualFacing;
import com.openggf.game.PlayableEntity;
import com.openggf.game.sonic3k.Sonic3kObjectArtKeys;
import com.openggf.graphics.GLCommand;
import com.openggf.level.objects.*;
import com.openggf.level.render.PatternSpriteRenderer;
import java.util.List;
/** Locked-on Obj_FBZPlatformBlocks ($7E), sonic3k.asm $3C34C-$3C412. */
public final class FbzPlatformBlocksObjectInstance
    extends AbstractObjectInstance
    implements SolidObjectProvider, StationaryPlatform, SpawnRewindRecreatable, ObjectVisualFacing.NonDirectional {
  private static final int[] WIDTH = {0x10, 0x20, 0x30, 0x40};
  private final int frame, width, travel;
  private int offset;
  public FbzPlatformBlocksObjectInstance(ObjectSpawn s) {
    super(s, "FBZPlatformBlocks");
    frame = (s.subtype() >>> 4) & 7;
    width = WIDTH[Math.min(frame, 3)];
    travel = (s.subtype() & 0xF) << 4;
  }

  @Override
  public void placeStationaryX(int centreX) {
    updateDynamicSpawn(centreX, spawn.y());
  }

  public void update(int vIntRunCount, PlayableEntity p) {
    if (travel != 0 && p != null) {
      int dy = (short)(p.getCentreY() - spawn.y());
      if (dy >= 0x20 && offset < travel)
        offset = Math.min(travel, offset + 8);
      else if (dy < -0x28 && offset > 0)
        offset = Math.max(0, offset - 8);
    }
    coarseXCullViewport(getSpawn().x());
  }
  int mappingFrame() { return frame; }
  int nativeWidth() { return width; }
  @Override
  public int getBalanceWidthPixels() {
    // Obj_FBZPlatformBlocks writes width_pixels from byte_3C344
    // (sonic3k.asm:80079-80085); Tails_Move's balance test reads that byte
    // at loc_14A16 (sonic3k.asm:27847-27866), not the +$B solid width.
    return width;
  }
  int travel() { return travel; }
  @Override
  public int getOutOfRangeReferenceX() {
    // Obj_FBZPlatformBlocks saves its placed X in $44 (sonic3k.asm:80091) and
    // its loc_3C3EE tail culls on that anchor, not the slid x_pos
    // (move.w $44(a0),d0 / Sprite_OnScreen_Test2, 80144-80145).
    return getSpawn().x();
  }
  public int getX() {
    int d = (spawn.renderFlags() & 1) != 0 ? -offset : offset;
    return getSpawn().x() + d;
  }
  public int getPriorityBucket() { return 5; }
  public SolidObjectParams getSolidParams() {
    return SolidObjectParams.of(width + 0xB, 0x10, 0x11);
  }
  public SolidRoutineProfile getSolidRoutineProfile() {
    return SolidRoutineProfile.fullSolid(false);
  }
  public void appendRenderCommands(List<GLCommand> c) {
    PatternSpriteRenderer r =
        getRenderer(Sonic3kObjectArtKeys.FBZ_PLATFORM_BLOCKS);
    if (r != null && r.isReady())
      r.drawFrameIndex(frame, getX(), spawn.y(), false, false);
  }
}
