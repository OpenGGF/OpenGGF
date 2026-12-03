package com.openggf.game.resources;

import com.openggf.sprites.render.PlayerSpriteRenderer;
import com.openggf.sprites.render.PlayerResidentBanks;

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
    private final boolean queuedBank;

    public DynamicArtDecisionOwner(
            DynamicArtLifecycleService lifecycle,
            String owner,
            PlayerSpriteRenderer renderer) {
        this(lifecycle, owner, renderer, false);
    }

    public DynamicArtDecisionOwner(
            DynamicArtLifecycleService lifecycle,
            String owner,
            PlayerSpriteRenderer renderer,
            boolean useQueuedBank) {
        this.lifecycle = Objects.requireNonNull(lifecycle, "lifecycle");
        this.owner = Objects.requireNonNull(owner, "owner");
        this.renderer = Objects.requireNonNull(renderer, "renderer");
        this.queuedBank = useQueuedBank && PlayerResidentBanks.claimQueuedBank(renderer);
    }

    private void queueResidentArt(int mappingFrame) {
        if (queuedBank) {
            lifecycle.queueResidentPlayerArt(renderer, mappingFrame);
        }
    }

    public void observe(int mappingFrame) {
        queueResidentArt(mappingFrame);
        if (!lifecycle.isRunActive()) {
            return;
        }
        DynamicArtLifecycleService.ArtUpdate update =
                lifecycle.observePlayerDplc(
                        owner, mappingFrame,
                        renderer.dplcFrame(mappingFrame),
                        DynamicArtLifecycleService.DecisionKind.NORMAL_OBJECT);
        if (!queuedBank) {
            renderer.applyRuntimeArtUpdate(mappingFrame, update);
        }
    }

    public void prime(int mappingFrame) {
        queueResidentArt(mappingFrame);
        if (!lifecycle.isRunActive()) {
            return;
        }
        DynamicArtLifecycleService.ArtUpdate update =
                lifecycle.primePlayerDplc(
                        owner, mappingFrame,
                        renderer.dplcFrame(mappingFrame));
        if (!queuedBank) {
            renderer.applyRuntimeArtUpdate(mappingFrame, update);
        }
    }
}
