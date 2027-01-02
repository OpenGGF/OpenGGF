package com.openggf.game.rules;

import com.openggf.game.DonorCapabilities;

/**
 * The only public cross-game policy composer.
 *
 * <p>It accepts whole host and donor policies plus the donor's capability
 * declaration, and never a category record, so a caller cannot build a mixture
 * the donation contract does not list (for example a donor's collision or camera
 * rules under a host game). A preset can bring its charge move's ground speed
 * rule. Custom teams can also select speed and roll-jump steering separately.
 */
public final class CrossGamePolicyComposer {

    private CrossGamePolicyComposer() {
    }

    /** Only the named choices cross this boundary. Even the source of a move supplies no collision or CPU rules. */
    public static GamePolicies donateSelected(GamePolicies host, GamePolicies moves, GamePolicies charge,
                                               GamePolicies shield, GamePolicies speed, GamePolicies steering) {
        if (host == moves && host == charge && host == shield && host == speed && host == steering) return host;
        return new GamePolicies(CrossGameRuleComposer.composeSelected(host.rules(), moves.rules(), charge.rules(),
                shield.rules(), speed.rules(), speed.rules(), steering.rules()), host.audio());
    }

    /** Carry the charge move's ground rule without changing air control. Also used by old ground-only settings. */
    public static GamePolicies donateGroundSpeed(GamePolicies base, GamePolicies speed) {
        var rules = base.rules();
        if (rules.playerMovement().inputAlwaysCapsGroundSpeed()
                == speed.rules().playerMovement().inputAlwaysCapsGroundSpeed()) return base;
        return new GamePolicies(CrossGameRuleComposer.composeSelected(rules, rules, rules, rules,
                speed.rules(), rules, rules), base.audio());
    }

    /**
     * The moves of a game a character has not left yet, in the world of the next.
     * Terrain, camera, objects and the level's own edges stay with the host.
     */
    public static GameRules carryMoves(GameRules host, GameRules moves) {
        return CrossGameRuleComposer.carryMoves(host, moves);
    }

    /**
     * Returns {@code host} with only the {@code capabilities}-listed player
     * capabilities taken from {@code donor}; returns {@code host} unchanged when
     * the donor declares no capabilities.
     */
    public static GamePolicies donatePlayerCapabilities(GamePolicies host, GamePolicies donor,
            DonorCapabilities capabilities) {
        if (host == null) {
            throw new IllegalArgumentException("Host GamePolicies are required");
        }
        if (donor == null) {
            throw new IllegalArgumentException("Donor GamePolicies are required");
        }
        if (capabilities == null) {
            return host;
        }
        return new GamePolicies(CrossGameRuleComposer.compose(host.rules(), donor.rules(), capabilities), host.audio());
    }
}
