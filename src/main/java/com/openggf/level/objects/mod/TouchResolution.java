package com.openggf.level.objects.mod;

import java.util.Objects;

/** Decision returned by {@link ModTouchPolicy#resolve(TouchContact)} before native dispatch. */
@com.openggf.game.ModApi
public sealed interface TouchResolution
        permits TouchResolution.NativeTouch, TouchResolution.ReplacedHit, TouchResolution.SpecialPickup {

    static TouchResolution nativeDispatch() {
        return NativeTouch.INSTANCE;
    }

    static TouchResolution replaceHit(PlayerHitEdit edit, boolean consumeObject) {
        return new ReplacedHit(edit, consumeObject);
    }

    static TouchResolution pickup(PickupReward reward, boolean consumeObject) {
        return new SpecialPickup(reward, consumeObject);
    }

    @com.openggf.game.ModApi
    record NativeTouch() implements TouchResolution {
        static final NativeTouch INSTANCE = new NativeTouch();
    }

    @com.openggf.game.ModApi
    record ReplacedHit(PlayerHitEdit edit, boolean consumeObject) implements TouchResolution {
        public ReplacedHit {
            Objects.requireNonNull(edit, "edit");
        }
    }

    @com.openggf.game.ModApi
    record SpecialPickup(PickupReward reward, boolean consumeObject) implements TouchResolution {
        public SpecialPickup {
            Objects.requireNonNull(reward, "reward");
        }
    }
}
