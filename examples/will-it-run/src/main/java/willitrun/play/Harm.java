// Derived from Doom: Copyright (C) 1993-1996 Id Software, Inc.; Copyright (C) 2005-2014 Simon Howard.
// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.play;

import static willitrun.core.Fixed.ANG180;
import static willitrun.core.Fixed.FRACUNIT;
import static willitrun.core.Fixed.mul;
import static willitrun.info.Things.*;
import static willitrun.world.Defs.*;

import willitrun.Doom;
import willitrun.api.Actors;
import willitrun.info.States;
import willitrun.world.GameState;
import willitrun.world.Mobj;
import willitrun.world.Player;

/** The hurting half of p_inter.c. */
final class Harm {
    private static final int BASETHRESHOLD = 100;

    private final Play play;
    private final Doom doom;
    private final GameState game;

    Harm(Play play) {
        this.play = play;
        doom = play.doom;
        game = doom.game;
    }

    /**
     * P_DamageMobj. {@code inflictor} is what hit (a missile, a monster, or null for slime); {@code source} is who to
     * blame, or null.
     */
    void damage(Mobj target, Mobj inflictor, Mobj source, int damage) {
        if ((target.flags & MF_SHOOTABLE) == 0 || target.health <= 0) return;
        if ((target.flags & MF_SKULLFLY) != 0) target.momx = target.momy = target.momz = 0;
        Player player = target.player;
        if (player != null && game.skill == 0) damage >>= 1;

        // A hit pushes, except from a chainsaw, which must keep its victim in reach.
        if (inflictor != null && (target.flags & MF_NOCLIP) == 0
                && (source == null || source.player == null || source.player.readyweapon != WP_CHAINSAW)) {
            int angle = doom.tables.pointToAngle(inflictor.x, inflictor.y, target.x, target.y);
            int thrust = damage * (FRACUNIT >> 3) * 100 / target.info.mass;
            // Sometimes a kill from below falls forwards.
            if (damage < 40 && damage > target.health && target.z - inflictor.z > 64 * FRACUNIT
                    && (doom.rng.play() & 1) != 0) {
                angle += ANG180;
                thrust *= 4;
            }
            target.momx += mul(thrust, doom.tables.cos(angle));
            target.momy += mul(thrust, doom.tables.sin(angle));
        }

        if (player != null) {
            // The last room of episode 1 hurts but does not kill.
            if (target.subsector.sector.special == 11 && damage >= target.health) damage = target.health - 1;
            if (damage < 1000 && ((player.cheats & CF_GODMODE) != 0 || player.powers[PW_INVULNERABILITY] != 0)) return;
            if (player.armortype != 0) {
                int saved = player.armortype == 1 ? damage / 3 : damage / 2;
                if (player.armorpoints <= saved) {
                    saved = player.armorpoints;
                    player.armortype = 0;
                }
                player.armorpoints -= saved;
                damage -= saved;
            }
            player.health = Math.max(0, player.health - damage);
            player.attacker = source;
            player.damagecount = Math.min(100, player.damagecount + damage);
        }

        target.health -= damage;
        if (target.health <= 0) {
            kill(source, target);
            return;
        }
        if (doom.rng.play() < target.info.painchance && (target.flags & MF_SKULLFLY) == 0) {
            target.flags |= MF_JUSTHIT; // fight back
            play.mobjs.setState(target, target.info.painstate);
        }
        target.reactiontime = 0;
        if ((target.threshold == 0 || target.type == MT_VILE) && source != null && source != target
                && source.type != MT_VILE) {
            target.target = source;
            target.threshold = BASETHRESHOLD;
            if (target.state == doom.info.states[target.info.spawnstate] && target.info.seestate != States.S_NULL)
                play.mobjs.setState(target, target.info.seestate);
        }
    }

    /** P_KillMobj. */
    private void kill(Mobj source, Mobj target) {
        target.flags &= ~(MF_SHOOTABLE | MF_FLOAT | MF_SKULLFLY);
        if (target.type != MT_SKULL) target.flags &= ~MF_NOGRAVITY;
        target.flags |= MF_CORPSE | MF_DROPOFF;
        target.height >>= 2;

        Player victim = target.player;
        boolean counts = (target.flags & MF_COUNTKILL) != 0;
        if (source != null && source.player != null) {
            if (counts) source.player.killcount++;
            if (victim != null) source.player.frags[victim.index]++;
        } else if (!game.netgame && counts) {
            game.players[0].killcount++; // monsters killed by other monsters count too
        }
        if (victim != null) {
            if (source == null) victim.frags[victim.index]++;
            target.flags &= ~MF_SOLID;
            victim.playerstate = PST_DEAD;
            play.weapons.drop(victim);
            if (victim == game.console()) game.automapActive = false; // nobody dies looking at the map
        }

        boolean gibbed = target.health < -target.info.spawnhealth && target.info.xdeathstate != 0;
        play.mobjs.setState(target, gibbed ? target.info.xdeathstate : target.info.deathstate);
        play.mobjs.shortenTics(target, 3);

        int item = switch (target.type) {
            case MT_WOLFSS, MT_POSSESSED -> MT_CLIP;
            case MT_SHOTGUY -> MT_SHOTGUN;
            case MT_CHAINGUY -> MT_CHAINGUN;
            default -> -1;
        };
        if (item >= 0) play.mobjs.spawn(target.x, target.y, Actors.ONFLOORZ, item).flags |= MF_DROPPED;
    }
}
