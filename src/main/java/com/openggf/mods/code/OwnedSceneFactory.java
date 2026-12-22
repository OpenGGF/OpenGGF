package com.openggf.mods.code;

import com.openggf.mods.scene.ModScene;
import com.openggf.mods.scene.ModSceneFactory;
import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneContext;
import java.util.Objects;

/**
 * A registered startup scene as the engine runs it: the owning mod's id and its
 * {@link ModSceneFactory}, with every creator callback (including {@code create()}) routed
 * through that mod's {@link ModFaultBoundary}. Engine-internal and not part of the creator API.
 *
 * <p>This type is also the lookup key: the engine asks the effective module for
 * {@code getGameService(OwnedSceneFactory.class)}, which {@link ModBackedGamePatch} answers for
 * the mod that registered the scene. Only this package can construct one, so a game patch
 * cannot forge an owner or run a scene outside the fault boundary, and a creator
 * {@code ModSceneFactory} served under its own type is never opened.
 */
public final class OwnedSceneFactory {
    private final String ownerModId;
    private final ModSceneFactory delegate;
    private final ModFaultBoundary boundary;
    private final com.openggf.mods.ModMessageCatalog messages;

    OwnedSceneFactory(String ownerModId, ModSceneFactory delegate, ModFaultBoundary boundary) {
        this(ownerModId, delegate, boundary, null);
    }

    OwnedSceneFactory(String ownerModId, ModSceneFactory delegate, ModFaultBoundary boundary,
                      com.openggf.mods.ModMessageCatalog messages) {
        this.ownerModId = Objects.requireNonNull(ownerModId, "ownerModId");
        this.delegate = Objects.requireNonNull(delegate, "delegate");
        this.boundary = Objects.requireNonNull(boundary, "boundary");
        if (messages != null && !messages.ownerModId().equals(ownerModId))
            throw new IllegalArgumentException("Catalog belongs to another mod");
        this.messages = messages == null ? com.openggf.mods.ModMessageCatalog.none(ownerModId) : messages;
    }

    /** The owner's text catalog, which the scene context hands to the scene. */
    public com.openggf.mods.ModMessageCatalog messages() {
        return messages;
    }

    /** The mod that registered the scene (its storage and findings use this id). */
    public String ownerModId() {
        return ownerModId;
    }

    /** Engine-internal authority check for visit-owned capabilities during creator callbacks. */
    public boolean isCallbackActive() {
        return ownerModId.equals(OwnerCallbackScope.current());
    }

    /** A fresh scene from the creator's factory; every call into it runs inside the fault boundary. */
    public ModScene create() {
        ModScene scene = boundary.call(ownerModId,
                () -> Objects.requireNonNull(delegate.create(), "Scene factory returned null"));
        return new Owned(scene);
    }

    /**
     * The creator's own scene object inside a scene returned by {@link #create}, for engine tests
     * and tools; {@code scene} itself when it is not such a wrapper.
     */
    public static ModScene unwrap(ModScene scene) {
        return scene instanceof Owned owned ? owned.scene : scene;
    }

    /**
     * Sends {@code command} to a scene from {@link #create} that implements
     * {@link com.openggf.mods.scene.DebuggableScene}, inside the fault boundary; false when the
     * scene has no debug entry point or did not understand the command.
     */
    public static boolean debugJump(ModScene scene, String command) {
        return scene instanceof Owned owned && owned.scene instanceof com.openggf.mods.scene.DebuggableScene debuggable
                && owned.boundary().call(owned.owner(), () -> debuggable.debugJump(command));
    }

    /** Runs each lifecycle call on the creator's scene inside the owner's fault boundary. */
    private final class Owned implements ModScene {
        private final ModScene scene;

        Owned(ModScene scene) {
            this.scene = scene;
        }

        ModFaultBoundary boundary() {
            return boundary;
        }

        String owner() {
            return ownerModId;
        }

        @Override
        public void enter(SceneContext ctx) {
            boundary.run(ownerModId, () -> scene.enter(ctx));
        }

        @Override
        public void update(SceneContext ctx) {
            boundary.run(ownerModId, () -> scene.update(ctx));
        }

        @Override
        public void draw(SceneContext ctx, SceneCanvas canvas) {
            boundary.run(ownerModId, () -> scene.draw(ctx, canvas));
        }

        @Override
        public void resume(SceneContext ctx, com.openggf.mods.scene.ActResult result) {
            boundary.run(ownerModId, () -> scene.resume(ctx, result));
        }

        @Override
        public boolean capturesTextInput() {
            return boundary.call(ownerModId, scene::capturesTextInput);
        }

        @Override
        public void stageplayEnded(SceneContext ctx, com.openggf.stageplay.StageplayCutscene.Result result) {
            boundary.run(ownerModId, () -> scene.stageplayEnded(ctx, result));
        }

        @Override
        public void resumed(SceneContext ctx, com.openggf.mods.run.RunEndReason reason) {
            boundary.run(ownerModId, () -> scene.resumed(ctx, reason));
        }

        @Override
        public void focusLost(SceneContext ctx) {
            boundary.run(ownerModId, () -> scene.focusLost(ctx));
        }

        @Override
        public void exit(SceneContext ctx) {
            boundary.run(ownerModId, () -> scene.exit(ctx));
        }
    }

    /**
     * {@code host} with every callback routed through this scene owner's fault boundary, for a
     * run the owner's scene launched. A creator failure disables the owner and surfaces as the
     * boundary's abort, which the engine treats as an aborted run.
     */
    public com.openggf.mods.run.RunHost guard(com.openggf.mods.run.RunHost host) {
        Objects.requireNonNull(host, "host");
        return new com.openggf.mods.run.RunHost() {
            @Override
            public java.util.List<com.openggf.mods.run.RunHandle.Destination> routeEntries() {
                return boundary.call(ownerModId, () -> java.util.List.copyOf(host.routeEntries()));
            }

            @Override
            public void onLevelReady(com.openggf.mods.run.RunLevelStart start) {
                boundary.run(ownerModId, () -> host.onLevelReady(start));
            }

            @Override
            public boolean admitStep(com.openggf.mods.run.RunInput input) {
                return boundary.call(ownerModId, () -> host.admitStep(input));
            }

            @Override
            public boolean holdsPlayerInput() {
                return boundary.call(ownerModId, host::holdsPlayerInput);
            }

            @Override
            public void onSpikeBreak(int centreX, int centreY) {
                boundary.run(ownerModId, () -> host.onSpikeBreak(centreX, centreY));
            }

            @Override
            public void afterStep(com.openggf.mods.run.RunStep step) {
                boundary.run(ownerModId, () -> host.afterStep(step));
            }

            @Override
            public boolean retryOnActCompletion() {
                return boundary.call(ownerModId, host::retryOnActCompletion);
            }

            @Override
            public java.util.List<com.openggf.mods.run.GhostPose> ghosts() {
                return boundary.call(ownerModId, () -> {
                    java.util.List<com.openggf.mods.run.GhostPose> poses = host.ghosts();
                    // Iterating a creator list and rejecting null elements are part of
                    // the creator callback, so failures retain the registering owner.
                    return poses == null ? java.util.List.of() : java.util.List.copyOf(poses);
                });
            }

            @Override
            public void drawRunwayJoin(com.openggf.mods.ui.LevelOverlayCanvas canvas,
                                       com.openggf.mods.run.RunHandle.RunwayJoin join) {
                boundary.run(ownerModId, () -> host.drawRunwayJoin(canvas, join));
            }

            @Override
            public void drawOverlay(com.openggf.mods.ui.LevelOverlayCanvas canvas) {
                boundary.run(ownerModId, () -> host.drawOverlay(canvas));
            }

            @Override
            public void onRunEnded(com.openggf.mods.run.RunEndReason reason) {
                boundary.run(ownerModId, () -> host.onRunEnded(reason));
            }
        };
    }
}
