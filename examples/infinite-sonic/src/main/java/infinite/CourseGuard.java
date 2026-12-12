package infinite;

import com.openggf.audio.GameSound;
import com.openggf.level.objects.ObjectServices;
import com.openggf.level.objects.mod.PlayerHitEdit;
import com.openggf.level.objects.mod.ShieldChange;
import com.openggf.level.objects.mod.TouchContact;
import com.openggf.level.objects.mod.TouchEffect;
import com.openggf.level.objects.mod.TouchOutcome;
import com.openggf.level.objects.mod.TouchResolution;
import com.openggf.sprites.playable.AbstractPlayableSprite;

/**
 * Mod design: a shield, or else a 20-ring toll that spills from Sonic, absorbs an enemy hit
 * with no knockback.
 * Sonic keeps running and blinks for the stock post-hit time. With fewer than 20 rings and
 * no shield the stock hurt (losing every ring) or death applies.
 */
final class CourseGuard {
    static final int RING_TOLL = 20;
    // Stock post-hit invulnerability ($78), so one contact cannot be charged twice.
    static final int GUARD_INVULNERABLE_FRAMES = 0x78;

    /**
     * Evaluates whether a shield or 20-ring toll absorbs this harmful contact before native hurt dispatch.
     */
    static TouchResolution resolve(TouchContact contact) {
        var player = contact.player();
        if (player.cpu() || !player.harmfulHitEligible()) {
            return TouchResolution.nativeDispatch();
        }
        if (player.shield()) {
            return TouchResolution.replaceHit(
                    PlayerHitEdit.survive(player.rings(), ShieldChange.REMOVE, GUARD_INVULNERABLE_FRAMES),
                    false);
        }
        if (player.rings() >= RING_TOLL) {
            return TouchResolution.replaceHit(
                    PlayerHitEdit.survive(player.rings() - RING_TOLL, ShieldChange.KEEP, GUARD_INVULNERABLE_FRAMES),
                    false);
        }
        return TouchResolution.nativeDispatch();
    }

    /**
     * Emits the guard feedback (hurt sound for shield absorption, or 20-ring spill) after the
     * atomic hit replacement commits.
     */
    static void resolved(ObjectServices services, TouchOutcome outcome) {
        if (outcome.effect() != TouchEffect.REPLACED_HIT) {
            return;
        }
        if (outcome.contact().player().shield()) {
            services.audioManager().playSfx(GameSound.HURT);
            return;
        }
        var rings = services.ringManager();
        var focused = services.camera() != null ? services.camera().getFocusedSprite() : null;
        if (rings != null && focused instanceof AbstractPlayableSprite player) {
            // The stock spill (bouncing rings and its sound) for just the toll. It empties the
            // counter as a stock hit does, so the remaining count is restored afterwards.
            rings.spawnLostRings(player, RING_TOLL, outcome.contact().vIntRunCount());
            player.setRingCount(outcome.playerAfter().rings());
        } else {
            services.audioManager().playSfx(GameSound.RING_SPILL);
        }
    }

    private CourseGuard() { }
}
