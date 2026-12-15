package com.openggf.game.resources;

import com.openggf.sprites.render.PlayerResidentBanks;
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
    private final PlayerBankDmaQueue.Bank queuedBank;

    public DynamicArtDecisionOwner(
            DynamicArtLifecycleService lifecycle,
            String owner,
            PlayerSpriteRenderer renderer) {
        this(lifecycle, owner, renderer, null);
    }

    public DynamicArtDecisionOwner(
            DynamicArtLifecycleService lifecycle,
            String owner,
            PlayerSpriteRenderer renderer,
            String queuedPlayerSlot) {
        this.lifecycle = Objects.requireNonNull(lifecycle, "lifecycle");
        this.owner = Objects.requireNonNull(owner, "owner");
        this.renderer = Objects.requireNonNull(renderer, "renderer");
        this.queuedBank = queuedPlayerSlot != null && PlayerResidentBanks.claimQueuedBank(renderer)
                ? lifecycle.bindResidentPlayerArt(queuedPlayerSlot, owner, renderer) : null;
    }

    private void queueResidentArt(int mappingFrame) {
        if (queuedBank != null) {
            lifecycle.queueResidentPlayerArt(queuedBank, mappingFrame);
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
        if (queuedBank == null) {
            renderer.applyRuntimeArtUpdate(mappingFrame, update);
        }
    }

    /** Prepare the resolved ROM DPLC for publication by the owned initial callback. */
    public Runnable prepareInitialSubmission(int mappingFrame) {
        if (!lifecycle.isRunActive() && queuedBank == null) return null;
        var selected = renderer.dplcFrame(mappingFrame);
        return new Runnable() {
            private boolean committed;

            @Override
            public void run() {
                if (committed) throw new IllegalStateException("Initial DMA publication already committed");
                committed = true;
                queueResidentArt(mappingFrame);
                if (lifecycle.isRunActive()) {
                    var update = lifecycle.observePlayerDplc(owner, mappingFrame, selected,
                            DynamicArtLifecycleService.DecisionKind.NORMAL_OBJECT);
                    if (queuedBank == null) renderer.applyRuntimeArtUpdate(mappingFrame, update);
                }
            }
        };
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
        if (queuedBank == null) {
            renderer.applyRuntimeArtUpdate(mappingFrame, update);
        }
    }
}
