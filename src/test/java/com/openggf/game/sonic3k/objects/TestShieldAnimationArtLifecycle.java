package com.openggf.game.sonic3k.objects;

import com.openggf.sprites.animation.SpriteAnimationEndAction;
import com.openggf.sprites.animation.SpriteAnimationScript;
import com.openggf.sprites.animation.SpriteAnimationSet;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TestShieldAnimationArtLifecycle {
    @Test
    void rewindingBeforeTheFirstAttackLeavesTheIdleCursorUnbound() {
        var shield = new ShieldAnimationArtLifecycle(0);
        var cold = shield.captureRewindStateValue();
        var scripts = new SpriteAnimationSet();
        scripts.addScript(1, new SpriteAnimationScript(0, List.of(2, 3), SpriteAnimationEndAction.LOOP, 0));
        var art = new ShieldAnimationArtLifecycle.Art(null, scripts);
        shield.ensureArtLoaded(() -> art);
        shield.restartAnimation(1);
        shield.stepAnimation();
        var attack = shield.captureRewindStateValue();

        shield.restoreRewindStateValue(cold);
        shield.stepAnimation();
        assertEquals(cold, shield.captureRewindStateValue());
        shield.ensureArtLoaded(() -> art);
        shield.restartAnimation(1);
        shield.stepAnimation();
        assertEquals(attack, shield.captureRewindStateValue());
    }
}
