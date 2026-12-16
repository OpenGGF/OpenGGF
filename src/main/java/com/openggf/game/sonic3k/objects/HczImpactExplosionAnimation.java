package com.openggf.game.sonic3k.objects;

import com.openggf.game.rewind.RewindStateful;
import com.openggf.level.objects.ObjectServices;

import java.io.IOException;
import java.io.UncheckedIOException;

/**
 * Jawz_CheckPlayerAttack (sonic3k.asm:183635-183642) and
 * HCZEndBossBomb_Explode (sonic3k.asm:141573-141580) both create
 * HCZEndBoss_ExplosionChild (sonic3k.asm:142279-142282).
 */
public final class HczImpactExplosionAnimation implements RewindStateful<HczImpactExplosionAnimation.Value> {
    public record Value(S3kRawAnimation.State.Value cursor, boolean deletePending) {}

    // HCZEndBossExplosion_Anim (sonic3k.asm:142446-142448), immediately before Pal_HCZEndBoss.
    private static final int SCRIPT = 0x6BF02;
    private final S3kRawAnimation.State cursor = new S3kRawAnimation.State();
    private S3kRawAnimation animation;
    private boolean deletePending;

    /** Returns false only on the dispatch that runs Delete_Current_Sprite. */
    public boolean advance(ObjectServices services) {
        if (deletePending) {
            return false;
        }
        if (cursor.script == 0) {
            // HCZEndBossExplosion_Init draws frame zero without advancing the script.
            // The first HCZEndBossExplosion_Main reads the second zero with a
            // cleared timer (sonic3k.asm:141596-141612,177424-177446).
            S3kRawAnimation.set(cursor, SCRIPT);
            return true;
        }
        if (animation == null) {
            try {
                animation = S3kRawAnimation.load(services.romReader(), SCRIPT, 8);
            } catch (IOException failure) {
                throw new UncheckedIOException("Reading the Hydrocity explosion animation", failure);
            }
        }
        // AnimateRaw_CustomCode returns through the draw tail with the last
        // mapping frame after Go_Delete_Sprite schedules deletion
        // (sonic3k.asm:177449-177479,179227-179230).
        animation.animateNoSst(cursor, cursor.script, () -> deletePending = true);
        return true;
    }

    public int mappingFrame() {
        return cursor.mappingFrame;
    }

    @Override
    public Value captureRewindStateValue() {
        return new Value(cursor.captureRewindStateValue(), deletePending);
    }

    @Override
    public void restoreRewindStateValue(Value value) {
        cursor.restoreRewindStateValue(value.cursor());
        deletePending = value.deletePending();
    }
}
