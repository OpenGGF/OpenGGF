package com.openggf.sprites.playable;

import com.openggf.audio.AudioManager;
import com.openggf.audio.AudioManagerInternalAccess;
import com.openggf.audio.GameSound;
import com.openggf.game.PhysicsModifiers;
import com.openggf.game.PhysicsProfile;
import com.openggf.game.ShieldType;
import com.openggf.game.rules.CrossGamePolicyComposer;
import com.openggf.game.rules.GameRules;

import java.util.Map;
import java.util.Objects;

/**
 * The abilities and physics of the game one character is still standing in,
 * while the next game already owns the world. The bar at {@code bar} separates
 * the two. Every character has its own copy, so a partner behind the leader
 * changes games at its own crossing, in either direction.
 *
 * <p>Only immutable values leave the departing world. They survive a rewind as they are.
 *
 * @param shield an elemental shield the next game replaced with a plain one
 * @param sounds the departing game's own numbers for moves the next game has no sound for
 * @param owned whether these moves apply now, rather than the next game's
 * @param released the bar has gone, so a return to its left changes nothing
 */
public record CrossingMoves(GameRules rules, PhysicsProfile profile, PhysicsModifiers modifiers, ShieldType shield,
                            Map<GameSound, Integer> sounds, int bar, boolean owned, boolean released) {

    /** Sample a departing character before its world closes. */
    public static CrossingMoves of(AbstractPlayableSprite departing, Map<GameSound, Integer> sounds) {
        var shield = departing.getShieldType();
        return new CrossingMoves(departing.getGameRules(),
                departing.getPhysicsProfile(), departing.getPhysicsModifiers(),
                shield == ShieldType.BASIC ? null : shield, Map.copyOf(sounds), 0, true, false);
    }

    /** Hand the moves to the same character in the next world, to the left of its bar. */
    public void give(AbstractPlayableSprite arriving, int bar) {
        bind(arriving, new CrossingMoves(rules, profile, modifiers, shield, sounds, bar,
                arriving.getCentreX() < bar, false));
    }

    /** The bar has left the level for good. A move already under way still finishes. */
    public static void release(AbstractPlayableSprite player) {
        var moves = player.crossingMoves;
        if (moves != null && !moves.released) player.crossingMoves = moves.with(moves.owned, true);
    }

    CrossingMoves with(boolean owned, boolean released) {
        return new CrossingMoves(rules, profile, modifiers, shield, sounds, bar, owned, released);
    }

    static void bind(AbstractPlayableSprite player, CrossingMoves moves) {
        player.crossingMoves = moves;
        player.resolvePhysicsProfile(player.currentGameModule());
    }

    /** Lay the departing game's moves over the rules just resolved for the world. */
    static void overlay(AbstractPlayableSprite player) {
        if (!apply(player)) return;
        var moves = player.crossingMoves;
        player.gameRules = CrossGamePolicyComposer.carryMoves(player.gameRules, moves.rules);
        player.physicsModifiers = moves.modifiers;
        player.applyNativePhysicsProfile(moves.profile);
    }

    static boolean apply(AbstractPlayableSprite player) {
        return player.crossingMoves != null && player.crossingMoves.owned;
    }

    /** The shield whose move this character can use. A plain shield can still stand in for the one it replaced. */
    public static ShieldType shieldMove(AbstractPlayableSprite player) {
        var held = player.getShieldType();
        return held == ShieldType.BASIC && apply(player) && player.crossingMoves.shield != null
                ? player.crossingMoves.shield : held;
    }

    static boolean playSound(AbstractPlayableSprite player, AudioManager audio, GameSound sound) {
        var id = apply(player) ? player.crossingMoves.sounds.get(sound) : null;
        if (id == null || audio == null) return false;
        AudioManagerInternalAccess.playDepartingEffect(audio, id);
        return true;
    }

    /** Follow the character after each of its steps. */
    static void follow(AbstractPlayableSprite player) {
        player.refreshRuntimeBoundStateIfNeeded();
        var moves = player.crossingMoves;
        if (moves == null) return;
        boolean owned = !moves.released && player.getCentreX() < moves.bar;
        if (owned != moves.owned) {
            // A charge, flight, glide, double jump or powered form belongs to
            // the game it started in. Change only once it has finished.
            if (com.openggf.sprites.managers.SpinDashState.chargeUnderWay(player)
                    || player.getDoubleJumpFlag() != 0 || player.isSuperSonic()) return;
            bind(player, moves.released ? null : moves.with(owned, false));
        } else if (moves.released) {
            player.crossingMoves = null;
        }
    }

    static void restore(AbstractPlayableSprite player, CrossingMoves saved) {
        if (Objects.equals(player.crossingMoves, saved)) return;
        var profile = player.getPhysicsProfile();
        bind(player, saved);
        // The restored powered form has already put its own speeds back.
        if (player.isSuperSonic()) player.applyNativePhysicsProfile(profile);
    }
}
