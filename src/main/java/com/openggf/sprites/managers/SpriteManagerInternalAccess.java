package com.openggf.sprites.managers;

import com.openggf.sprites.playable.PlayableMutatorPolicySource;

/** Engine-only binding, deliberately outside the creator-facing Mod API. */
public final class SpriteManagerInternalAccess {
    private SpriteManagerInternalAccess() { }

    /** Read the completed BuildSprites admission before its transient hurt latch was consumed. */
    public static boolean nativeDisplayAdmission(SpriteManager manager,
            com.openggf.sprites.playable.AbstractPlayableSprite player) {
        return manager.nativeDisplayAdmission(player);
    }

    /** Real physics/history/animation within the initial scope; honors native forced controls. */
    public static void runNativeUncountedPlayablePass(SpriteManager manager) {
        requireEngineCaller();
        manager.runNativeUncountedPlayablePass();
    }

    /** Optional native credits input semantics wrap only the ending owner's gameplay callback. */
    public static void runCreditsDemoGameplay(SpriteManager manager, com.openggf.game.GameModule module,
            com.openggf.sprites.Sprite sprite, Runnable frame) {
        var profile = module.getGameService(com.openggf.game.internal.CreditsDemoInputProfile.class);
        if (sprite instanceof com.openggf.sprites.playable.AbstractPlayableSprite player && profile != null) {
            manager.withCreditsDemoInputPresses(player, profile.repeatsHeldPresses(), frame);
        } else frame.run();
    }

    /** The ending owner supplies one frame's native demo press mode, never persistent controller state. */
    public static void withCreditsDemoInputPresses(SpriteManager manager,
            com.openggf.sprites.playable.AbstractPlayableSprite player,
            boolean repeatHeldPresses, Runnable frame) {
        manager.withCreditsDemoInputPresses(player, repeatHeldPresses, frame);
    }

    /**
     * Register a native script's temporary actor independently of configured donor participants.
     * Its body, palette and auxiliary art come from the host ROM. The recreation
     * factory must use this same binding; retired same-world membership retains it.
     */
    public static void addNativeScriptedTemporarySidekick(SpriteManager manager,
            com.openggf.sprites.playable.AbstractPlayableSprite sprite, String characterName,
            java.util.function.Supplier<com.openggf.sprites.playable.AbstractPlayableSprite> recreator) {
        manager.addNativeScriptedTemporarySidekick(sprite, characterName, recreator);
    }

    public static boolean usesNativeScriptedArt(SpriteManager manager,
            com.openggf.sprites.playable.AbstractPlayableSprite sprite) {
        return manager.usesNativeScriptedArt(sprite);
    }

    /** Literal script mappings borrow only presentation resources, never gameplay RAM. */
    public static void borrowNativePlayerArt(SpriteManager manager, com.openggf.sprites.playable.AbstractPlayableSprite player) {
        manager.nativePlayerArtBindings.borrow(player);
    }

    public static void releaseNativePlayerArt(SpriteManager manager, com.openggf.sprites.playable.AbstractPlayableSprite player) {
        manager.nativePlayerArtBindings.release(player);
    }

    public static boolean hasBorrowedNativePlayerArt(SpriteManager manager, com.openggf.sprites.playable.AbstractPlayableSprite player) {
        return manager.nativePlayerArtBindings.isBorrowed(player);
    }

    public static void forgetNativePlayerArt(SpriteManager manager, com.openggf.sprites.playable.AbstractPlayableSprite player) {
        manager.forgetNativePlayerArt(player);
    }

    /** Registers only engine-owned fixed-Dust state; the creator-facing snapshots stay unchanged. */
    public static void registerDustEffectsRewind(SpriteManager manager,
            com.openggf.game.rewind.RewindRegistry registry) {
        requireEngineCaller();
        var owner = new PlayableDustRewind(manager);
        registry.deregister(owner.key());
        registry.deregisterPostRestoreCallback(owner.key());
        registry.register(owner);
        registry.registerPostRestoreCallback(owner.key(), owner::afterRestore);
    }

    public static com.openggf.game.rewind.RewindSnapshottable<?> nativePlayerArtAdapter(SpriteManager manager) {
        return manager.nativePlayerArtBindings.adapter();
    }

    public static void restoreNativePlayerArtAfterRoster(SpriteManager manager) {
        manager.nativePlayerArtBindings.afterRestore();
    }

    /** Retire a scene's follower roster while retaining reversible same-world membership. */
    public static void retireAllSidekicksForRewind(SpriteManager manager) {
        manager.retireAllSidekicksForRewind();
    }

    /**
     * Retire one follower whose object a script deleted, retaining reversible
     * same-world membership and its roster position.
     */
    public static void retireSidekickForRewind(SpriteManager manager,
            com.openggf.sprites.playable.AbstractPlayableSprite sidekick) {
        manager.retireSidekickForRewind(sidekick);
    }

    /** Re-admit retired followers on an ordinary return whose destination load recreates them. */
    public static void restoreRetiredSidekicksForReturn(SpriteManager manager) {
        manager.restoreRetiredSidekicksForReturn();
    }

    /**
     * Bind after gameplay-context creation. New/recreated roster members inherit
     * this source; a replacement gameplay context must be bound independently.
     */
    public static void bindMutatorPolicies(SpriteManager manager, PlayableMutatorPolicySource source) {
        manager.bindMutatorPolicies(source);
    }

    public static void bindMotionMutators(SpriteManager manager, com.openggf.game.mutators.MotionMutatorRuntime runtime) {
        requireEngineCaller();
        manager.bindMotionMutators(runtime);
    }

    public static com.openggf.game.mutators.MotionMutatorRuntime motionMutators(
            com.openggf.sprites.playable.AbstractPlayableSprite sprite) {
        requireEngineCaller();
        return sprite.getMovementManager() instanceof PlayableSpriteMovement movement ? movement.motionMutators : null;
    }

    /**
     * Whether a bound motion mutator holds this sprite in local fluid. Unchecked on purpose: it publishes
     * only the boolean that {@code PlayerFluidContextAccess} already answers to every caller, never the
     * runtime, and physics asks it several times per frame.
     */
    public static boolean motionFluidActive(com.openggf.sprites.playable.AbstractPlayableSprite sprite) {
        var motion = sprite.getMovementManager() instanceof PlayableSpriteMovement movement ? movement.motionMutators : null;
        return motion != null && motion.movementFluidActive(sprite);
    }

    public static void prepareMotionInputForNativeTick(SpriteManager manager) {
        requireEngineCaller();
        manager.prepareMotionInputForNativeTick();
    }

    public static void clearPreparedMotionInput(SpriteManager manager) {
        requireEngineCaller();
        manager.clearPreparedMotionInput();
    }

    private static void requireEngineCaller() {
        if (com.openggf.util.EngineCallerAccess.callerOutside(SpriteManagerInternalAccess.class).getClassLoader()
                != SpriteManagerInternalAccess.class.getClassLoader()) throw new SecurityException("Engine motion access only");
    }

    /** Current controller press byte from the playable dispatch preceding the object pass. */
    public static int objectControllerPressed(SpriteManager manager, boolean secondController) {
        return manager.objectControllerPressed(secondController);
    }

    public static com.openggf.control.LogicalInputSnapshot publishedInput(SpriteManager manager) {
        return manager.publishedLogicalInput();
    }

    /** Use current physical input at the level-load boundary, including title or menu fades. */
    public static void bindLevelEntryController(SpriteManager manager,
            java.util.function.Supplier<com.openggf.control.InputHandler> controller) {
        manager.bindLevelEntryController(controller);
    }

    public static com.openggf.control.PlayerInputState levelEntryPlayerOne(SpriteManager manager) {
        return manager.levelEntryPlayerOne();
    }

    /** S2's locked pre-main-loop player slots, without advancing the level clock. */
    public static void runNativeCompetitionTitlePlayablePass(SpriteManager manager) {
        manager.runNativeCompetitionTitlePlayablePass();
    }
    /** Suppress live debug actions while a movie or recording owns gameplay input. */
    public static void suppressLiveDebugInput(SpriteManager sprites, boolean suppressed) {
        requireEngineCaller();
        sprites.setLiveDebugInputSuppressed(suppressed);
    }
}
