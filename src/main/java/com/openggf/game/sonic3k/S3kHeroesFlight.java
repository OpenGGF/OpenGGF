package com.openggf.game.sonic3k;

import com.openggf.game.CharacterKey;
import com.openggf.game.sonic3k.ending.HeroesRescue;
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

    /** The campaign was already saved. Only the scene's rider changes. */
    public static void carryEmerald(SpriteManager sprites) {
        var sonic = sonic(team(sprites));
        if (sonic != null) select(sprites, sonic);
    }

    private static HeroesRescue admitWings(com.openggf.game.coop.CoopRoster roster) {
        // The seat driving the campaign body can change. Never rotate the
        // roster or detach a human from the session to change the pilot.
        CharacterKey grounded = null;
        boolean tails = false;
        for (var member : roster.members()) {
            if (roster.returning(member)) continue;
            var form = member.getSuperStateController();
            SuperStateInternalAccess.setTeamFormMember(form, true);
            if (roster.slotOf(member) > 0 && !CharacterKey.SONIC.equals(member.characterKey())
                    && !SuperStateInternalAccess.hasTeamForm(form)) {
                if (grounded == null) grounded = member.characterKey();
                roster.sitOutFlight(member);
            } else if (CharacterKey.TAILS.equals(member.characterKey())) {
                tails = true;
            }
        }
        return grounded == null ? new HeroesRescue(CharacterKey.TAILS, tails) : new HeroesRescue(grounded, false);
    }

    public static HeroesRescue enter(SpriteManager sprites) {
        var coop = SpriteManagerInternalAccess.coop(sprites);
        if (coop != null) return admitWings(coop);
        var team = team(sprites);
        var sonic = sonic(team);
        if (sonic == null) return null;
        // The initial object pass precedes Heroes' first frame boundary on a cold start.
        for (var member : team) SuperStateInternalAccess.setTeamFormMember(member.getSuperStateController(), true);
        var flyers = team.stream().filter(member -> member == sonic
                || SuperStateInternalAccess.hasTeamForm(member.getSuperStateController())).toList();
        if (!flyers.contains(sprites.getMainPlayable())) select(sprites, sonic);
        for (var follower : List.copyOf(sprites.getRegisteredSidekicks())) {
            if (!flyers.contains(follower)) SpriteManagerInternalAccess.retireSidekickForRewind(sprites, follower);
        }
        // The live follower order rotates when the player switches. Use the original
        // team and the actual flight admission, before a later load resets the forms.
        for (var member : team) {
            if (!flyers.contains(member)) return new HeroesRescue(member.characterKey(), false);
        }
        return new HeroesRescue(CharacterKey.TAILS,
                flyers.stream().anyMatch(member -> CharacterKey.TAILS.equals(member.characterKey())));
    }
}
