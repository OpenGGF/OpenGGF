package com.openggf.game.resources;

import com.openggf.level.render.SpriteDplcFrame;
import com.openggf.sprites.render.PlayerSpriteRenderer;

import java.util.Objects;

/**
 * Explicit production capability for one authoritative playable-art owner.
 *
 * <p>Render-only sprites, including trace ghosts, are never given this
 * capability.
 */
public final class DynamicArtDecisionOwner {
    private final DynamicArtLifecycleService lifecycle;
    private final String owner;
    private final PlayerSpriteRenderer renderer;

    public DynamicArtDecisionOwner(
            DynamicArtLifecycleService lifecycle,
            String owner,
            PlayerSpriteRenderer renderer) {
        this.lifecycle = Objects.requireNonNull(lifecycle, "lifecycle");
        this.owner = Objects.requireNonNull(owner, "owner");
        this.renderer = Objects.requireNonNull(renderer, "renderer");
    }

    public void observe(int mappingFrame) {
        if (!lifecycle.isRunActive()) return;
        publish(mappingFrame, renderer.dplcFrame(mappingFrame));
    }

    /** Prepare the native art publication from the current live animation and its ROM art. */
    public Runnable prepareInitialSubmission(int mappingFrame) {
        if (!lifecycle.isRunActive()) return null;
        var selected = renderer.dplcFrame(mappingFrame);
        return new Runnable() {
            private boolean committed;

            @Override
            public void run() {
                if (committed || !lifecycle.isRunActive()) {
                    throw new IllegalStateException("The native art submission is no longer prepared");
                }
                committed = true;
                publish(mappingFrame, selected);
            }
        };
    }

    private void publish(int mappingFrame, SpriteDplcFrame selected) {
        DynamicArtLifecycleService.ArtUpdate update =
                lifecycle.observePlayerDplc(owner, mappingFrame, selected,
                        DynamicArtLifecycleService.DecisionKind.NORMAL_OBJECT);
        renderer.applyRuntimeArtUpdate(mappingFrame, update);
    }

    public void prime(int mappingFrame) {
        if (!lifecycle.isRunActive()) {
            return;
        }
        DynamicArtLifecycleService.ArtUpdate update =
                lifecycle.primePlayerDplc(
                        owner, mappingFrame,
                        renderer.dplcFrame(mappingFrame));
        renderer.applyRuntimeArtUpdate(mappingFrame, update);
    }
}
