package com.openggf.level.objects;

/**
 * An object whose routine calls {@code Add_SpriteToCollisionResponseList}
 * ahead of its own off-screen delete tail, so the entry stays in the list even
 * when that tail deletes the object in the same dispatch. Most S3K routines end
 * in {@code Sprite_CheckDeleteTouch*}, which tests range first (loc_1B666);
 * a routine such as {@code Obj_MonitorMain} adds itself and then branches to
 * {@code Sprite_OnScreen_Test}.
 */
public interface TouchListedBeforeRangeTail {

    /** Whether the just-finished routine listed the SST before its range tail. */
    boolean publishesTouchResponseBeforeRangeTail();
}
