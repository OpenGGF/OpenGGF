package com.openggf.game;

import com.openggf.game.AnimationFamilies.Binding;

import java.util.EnumMap;
import java.util.Map;
import java.util.TreeMap;

/**
 * Built once per built-in character profile. Only the fixed bindings and compatibility
 * rules belong here. The active donor and availability of bound scripts can change.
 */
public final class AnimationVocabulary {
    private final int[] nativeIds;
    private final Map<CanonicalAnimation, CanonicalAnimation> fallbacks;

    public AnimationVocabulary(Map<Integer, Binding> bindings, Map<CanonicalAnimation, CanonicalAnimation> compatibility) {
        var ordered = new TreeMap<>(bindings);
        var animations = CanonicalAnimation.values();
        nativeIds = new int[animations.length];
        var result = new EnumMap<CanonicalAnimation, CanonicalAnimation>(CanonicalAnimation.class);
        result.putAll(compatibility);
        // Family equivalence precedes approximate compatibility fallbacks.
        for (var animation : animations) {
            int id = AnimationFamilies.resolveOrdered(ordered, animation);
            nativeIds[animation.ordinal()] = id;
            if (id >= 0 && bindings.get(id).animation() != null)
                result.put(animation, bindings.get(id).animation());
        }
        fallbacks = Map.copyOf(result);
    }

    public int resolve(CanonicalAnimation animation) {
        return animation == null ? -1 : nativeIds[animation.ordinal()];
    }

    public Map<CanonicalAnimation, CanonicalAnimation> fallbacks() {
        return fallbacks;
    }
}
