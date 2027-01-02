package com.openggf.sprites.managers;

import com.openggf.control.InputHandler;
import com.openggf.game.session.EngineCallerInspectionBootstrap;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.sprites.playable.PlayableMutatorPolicySource;

/** Engine-only binding, deliberately outside the creator-facing Mod API. */
public final class SpriteManagerInternalAccess {
    private SpriteManagerInternalAccess() { }

    public static void bindCoop(SpriteManager manager, com.openggf.game.coop.CoopRoster roster) {
        manager.coop = roster;
    }

    public static com.openggf.game.coop.CoopRoster coop(SpriteManager manager) {
        return manager.coop;
    }

    /** A scripted carrier can borrow a CPU sidekick, never a human seat. */
    public static boolean isCoopPlayer(SpriteManager manager, AbstractPlayableSprite player) {
        return manager.coop != null && manager.coop.slotOf(player) >= 0;
    }

    public static com.openggf.control.CoopInputFrame coopInput(SpriteManager manager) {
        return manager.coopInput();
    }

    public static com.openggf.control.CoopInputFrame previousCoopInput(SpriteManager manager) {
        return manager.previousCoopInput();
    }

    public static void publishCoopInput(SpriteManager manager) {
        manager.publishCoopInput();
    }

    /** A single slot of the native locked title pass, before its art is submitted. */
    public static void runInitialTitlePlayer(SpriteManager manager, AbstractPlayableSprite player) {
        requireEngineCaller();
        manager.runInitialTitlePlayer(player);
    }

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
        if (!EngineCallerInspectionBootstrap.allowsExternalCode()) return;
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
    /** A detached runner skips the normal player pass that handles this shortcut. */
    public static boolean superShortcutPressed(SpriteManager sprites, InputHandler input) {
        requireEngineCaller();
        return sprites.superShortcutPressed(input);
    }

    /** Suppress live debug actions while a movie or recording owns gameplay input. */
    public static void suppressLiveDebugInput(SpriteManager sprites, boolean suppressed) {
        requireEngineCaller();
        sprites.setLiveDebugInputSuppressed(suppressed);
    }

    // ---- Heroes mode: controlled-leader authority (engine-internal, no Mod API surface) ----

    /** The switched controlled leader, or {@code null} while the roster's built-in main leads. */
    public static com.openggf.sprites.playable.AbstractPlayableSprite controlledLeaderOverride(SpriteManager manager) {
        return manager == null ? null : manager.controlledLeaderOverride();
    }

    /** Code-keyed main consumers resolve the controlled leader through this one owner. */
    public static com.openggf.sprites.Sprite mainRoleSprite(SpriteManager manager, String mainCode) {
        if (manager == null) {
            return null;
        }
        var leader = manager.controlledLeaderOverride();
        return leader != null ? leader : manager.getSprite(mainCode);
    }

    /** The body the session team made the main, whoever leads now. */
    public static com.openggf.sprites.playable.AbstractPlayableSprite builtInMainBody(SpriteManager manager) {
        return manager == null ? null : manager.builtInMainBody();
    }

    /**
     * The sidekicks as the session team placed them (chain-slot order), whoever leads now.
     * Level art and palette banks bind to bodies, not roles, so load-time art uses this list.
     */
    public static java.util.List<com.openggf.sprites.playable.AbstractPlayableSprite> sidekicksInTeamOrder(
            SpriteManager manager) {
        if (manager.controlledLeaderOverride() == null) return manager.getSidekicks();
        if (manager.isCpuSidekickSuppressed()) return java.util.List.of();
        TeamLeaderRoles roles = manager.teamRoles();
        com.openggf.sprites.playable.AbstractPlayableSprite main = manager.builtInMainBody();
        return roles.followersFor(main, roles.teamOrder(main));
    }

    /** The configured team in cycle order (built-in main first, then sidekicks by chain slot). */
    public static java.util.List<com.openggf.sprites.playable.AbstractPlayableSprite> teamOrder(SpriteManager manager) {
        return manager.teamRoles().teamOrder(manager.builtInMainBody());
    }

    /** Moves the leader role to {@code newLeader}; the old leader becomes a NORMAL follower. */
    public static void commitLeaderRole(SpriteManager manager,
            com.openggf.sprites.playable.AbstractPlayableSprite oldLeader,
            com.openggf.sprites.playable.AbstractPlayableSprite newLeader) {
        requireEngineCaller();
        manager.teamRoles().commit(oldLeader, newLeader, manager.builtInMainBody());
    }

    /** Keep co-op controllers and the configured story team attached to their own bodies. */
    public static void commitPartyLeader(SpriteManager manager, AbstractPlayableSprite next) {
        requireEngineCaller();
        if (manager.coop == null || manager.coop.slotOf(next) != manager.coop.pilot()) {
            throw new IllegalArgumentException("Expected the remaining co-op pilot");
        }
        manager.teamRoles().commitHuman(next, manager.coop.members().getFirst());
    }

    /** Buffered switch request (direction -1/0/+1 and frames left), rewind-captured with the roles. */
    public static int pendingSwitchDirection(SpriteManager manager) {
        return manager.teamRoles().pendingDirection();
    }

    public static int pendingSwitchFrames(SpriteManager manager) {
        return manager.teamRoles().pendingFrames();
    }

    public static void setPendingSwitch(SpriteManager manager, int direction, int frames) {
        requireEngineCaller();
        manager.teamRoles().setPending(direction, frames);
    }

    /** Whether a trace, playback, recording or demo session owns input this frame (no live switching). */
    public static boolean liveInputProtected(SpriteManager manager) {
        return manager.isLiveDebugInputSuppressed();
    }

    /** Installs the Heroes-mode owner run at each level frame boundary, before held input publication. */
    public static void setFrameBoundaryHook(SpriteManager manager,
            java.util.function.Consumer<com.openggf.control.InputHandler> hook) {
        requireEngineCaller();
        manager.setFrameBoundaryHook(hook);
    }

    /** Heroes mode: the owner that draws each playable's body and any team effect around it. */
    public static void setPlayableDrawHook(SpriteManager manager,
            java.util.function.BiConsumer<AbstractPlayableSprite, Runnable> hook) {
        requireEngineCaller();
        manager.setPlayableDrawHook(hook);
    }

    /** Heroes mode: installs the session's answers to {@link #teamSwitchEnabled} and {@link #leaderCanSwitch}. */
    public static void setTeamSwitchSource(SpriteManager manager, java.util.function.BooleanSupplier enabled,
            java.util.function.BooleanSupplier active) {
        requireEngineCaller();
        manager.setTeamSwitchSource(enabled, active);
    }

    /**
     * Who receives an item that {@code breaker} earned earlier, such as a monitor's contents. In
     * Heroes mode items belong to the leader role: a breaker that has since become a CPU follower
     * passes them to the current leader. Otherwise, and for a human Player 2, it is the breaker.
     */
    public static com.openggf.game.PlayableEntity itemRecipient(SpriteManager manager,
            com.openggf.game.PlayableEntity breaker) {
        if (breaker == null || !breaker.isCpuControlled() || !teamSwitchEnabled(manager)) return breaker;
        var leader = manager.getMainPlayable();
        return leader != null ? leader : breaker;
    }

    /**
     * Whether this session plays Heroes mode, so the shield and the human role can move between
     * team members. Team-art admission counts shield owner banks for that case.
     */
    public static boolean teamSwitchEnabled(SpriteManager manager) {
        return manager != null && manager.teamSwitchEnabled();
    }

    /** Whether the leader can switch now: the setting, the run, the moment and the team all allow it. */
    public static boolean leaderCanSwitch(SpriteManager manager) {
        return manager != null && manager.leaderCanSwitch();
    }
}
