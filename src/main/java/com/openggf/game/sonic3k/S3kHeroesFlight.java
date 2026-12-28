package com.openggf.game.sonic3k;

import com.openggf.game.CharacterKey;
import com.openggf.game.session.SessionManager;
import com.openggf.sprites.managers.SpriteManager;
import com.openggf.sprites.managers.SpriteManagerInternalAccess;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.sprites.playable.SuperStateInternalAccess;

import java.util.List;

/** Heroes extension to loc_803D6 and loc_81554. The campaign still belongs to the original team. */
public final class S3kHeroesFlight {
    private S3kHeroesFlight() { }

    private static List<AbstractPlayableSprite> team(SpriteManager sprites) {
        if (!SpriteManagerInternalAccess.teamSwitchEnabled(sprites)) return List.of();
        var mode = SessionManager.getCurrentGameplayMode();
        if (mode == null || mode.getSpriteManager() != sprites || !mode.getHeroesMode().active()) return List.of();
        return mode.getHeroesMode().team();
    }

    private static AbstractPlayableSprite sonic(List<AbstractPlayableSprite> team) {
        for (var body : team) if (CharacterKey.SONIC.equals(body.characterKey())) return body;
        return null;
    }

    public static boolean admitted(SpriteManager sprites) {
        return sonic(team(sprites)) != null;
    }

    /** Return the campaign to its original lead before an ordinary ending or a save. */
    public static void restoreCampaign(SpriteManager sprites) {
        var team = team(sprites);
        if (!team.isEmpty()) select(sprites, team.getFirst());
    }

    private static void select(SpriteManager sprites, AbstractPlayableSprite next) {
        var previous = sprites.getMainPlayable();
        if (previous != next) {
            SpriteManagerInternalAccess.commitLeaderRole(sprites, previous, next);
            SessionManager.getCurrentGameplayMode().getCamera().setFocusedSprite(next);
        }
    }

    public static boolean enter(SpriteManager sprites) {
        var team = team(sprites);
        var sonic = sonic(team);
        if (sonic == null) return false;
        // The initial object pass precedes Heroes' first frame boundary on a cold start.
        for (var member : team) SuperStateInternalAccess.setTeamFormMember(member.getSuperStateController(), true);
        if (!SuperStateInternalAccess.hasTeamForm(sprites.getMainPlayable().getSuperStateController())) {
            select(sprites, sonic);
        }
        for (var follower : List.copyOf(sprites.getRegisteredSidekicks())) {
            if (!team.contains(follower) || !SuperStateInternalAccess.hasTeamForm(follower.getSuperStateController())) {
                SpriteManagerInternalAccess.retireSidekickForRewind(sprites, follower);
            }
        }
        return true;
    }
}
