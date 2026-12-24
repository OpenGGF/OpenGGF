// Derived from Doom: Copyright (C) 1993-1996 Id Software, Inc.; Copyright (C) 2005-2014 Simon Howard.
// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.play;

import static willitrun.info.Actions.*;
import static willitrun.info.Things.*;

import willitrun.Doom;
import willitrun.api.Actors;
import willitrun.core.Fixed;
import willitrun.info.Info;
import willitrun.info.Sfx;
import willitrun.info.States;
import willitrun.world.MapThing;
import willitrun.world.Mobj;
import willitrun.world.Player;
import willitrun.world.PspDef;
import willitrun.world.Sector;

/** Things and players. Owns the parts, and turns a state's action number into the code that runs. */
public final class Play implements Actors {
    final Doom doom;
    final BlockMap blocks;
    final Sight sight;
    final Mobjs mobjs;
    final Movement movement;
    final Gunfire gunfire;
    final Items items;
    final Harm harm;
    final Weapons weapons;
    final Players players;
    final Monsters monsters;
    final MonsterAttacks attacks;
    final Bosses bosses;
    /** Stands at the origin for a shooter that is gone, as when a saved game was loaded with a shot in the air. */
    private final Mobj nobody = new Mobj(this);
    private final int[] demonTics = new int[States.S_SARG_PAIN2 - States.S_SARG_RUN1 + 1];
    private final int bruiserShotSpeed, headShotSpeed, troopShotSpeed;

    public Play(Doom doom) {
        this.doom = doom;
        blocks = new BlockMap(doom.game);
        sight = new Sight(doom.game);
        mobjs = new Mobjs(this);
        movement = new Movement(this);
        gunfire = new Gunfire(this);
        items = new Items(this);
        harm = new Harm(this);
        weapons = new Weapons(this);
        players = new Players(this);
        monsters = new Monsters(this);
        attacks = new MonsterAttacks(this);
        bosses = new Bosses(this);
        Info info = doom.info;
        for (int i = 0; i < demonTics.length; i++) demonTics[i] = info.states[States.S_SARG_RUN1 + i].tics;
        bruiserShotSpeed = info.things[MT_BRUISERSHOT].speed;
        headShotSpeed = info.things[MT_HEADSHOT].speed;
        troopShotSpeed = info.things[MT_TROOPSHOT].speed;
    }

    Mobj orNobody(Mobj mobj) { return mobj != null ? mobj : nobody; }

    @Override public void levelStarting() {
        mobjs.levelStarting();
        bosses.levelStarting();
        setPace(doom.game.skill == 4 || doom.game.fastMonsters);
    }

    /** The part of G_InitNew that makes demons and fireballs fast in a nightmare, or slow again. */
    private void setPace(boolean fast) {
        Info info = doom.info;
        for (int i = 0; i < demonTics.length; i++)
            info.states[States.S_SARG_RUN1 + i].tics = fast ? demonTics[i] >> 1 : demonTics[i];
        info.things[MT_BRUISERSHOT].speed = fast ? 20 * Fixed.FRACUNIT : bruiserShotSpeed;
        info.things[MT_HEADSHOT].speed = fast ? 20 * Fixed.FRACUNIT : headShotSpeed;
        info.things[MT_TROOPSHOT].speed = fast ? 20 * Fixed.FRACUNIT : troopShotSpeed;
    }

    @Override public void mobjThinker(Mobj mobj) { mobjs.think(mobj); }
    @Override public Mobj spawnMobj(int x, int y, int z, int type) { return mobjs.spawn(x, y, z, type); }
    @Override public void removeMobj(Mobj mobj) { mobjs.remove(mobj); }
    @Override public boolean setState(Mobj mobj, int state) { return mobjs.setState(mobj, state); }
    @Override public void spawnMapThing(MapThing thing) { mobjs.spawnMapThing(thing); }
    @Override public void spawnPlayer(MapThing thing) { mobjs.spawnPlayer(thing); }
    @Override public void respawnSpecials() { mobjs.respawnSpecials(); }
    @Override public void playerThink(Player player) { players.think(player); }
    @Override public void setupPsprites(Player player) { weapons.setup(player); }
    @Override public boolean checkPosition(Mobj thing, int x, int y) { return movement.checkPosition(thing, x, y); }
    @Override public boolean teleportMove(Mobj thing, int x, int y) { return movement.teleport(thing, x, y); }
    @Override public boolean changeSector(Sector sector, boolean crunch) { return movement.changeSector(sector, crunch); }
    @Override public void damage(Mobj target, Mobj inflictor, Mobj source, int damage) {
        harm.damage(target, inflictor, source, damage);
    }
    @Override public void linkThing(Mobj mobj) { blocks.link(mobj); }
    @Override public void unlinkThing(Mobj mobj) { blocks.unlink(mobj); }
    @Override public void reborn(Player player) { items.reborn(player); }
    @Override public int saveState() { return bosses.saveState() << 1 | (players.onGround ? 1 : 0); }
    @Override public void restoreState(int state) {
        bosses.restoreState(state >> 1);
        players.onGround = (state & 1) != 0;
    }

    /** Runs a thing state's action. */
    void act(int action, Mobj mobj) {
        switch (action) {
            case NONE -> { }
            case A_Look -> monsters.look(mobj);
            case A_Chase -> monsters.chase(mobj);
            case A_FaceTarget -> monsters.faceTarget(mobj);
            case A_Pain -> { if (mobj.info.painsound != 0) doom.sound.start(mobj, mobj.info.painsound); }
            case A_Scream -> monsters.scream(mobj);
            case A_XScream -> doom.sound.start(mobj, Sfx.sfx_slop);
            case A_Fall -> monsters.fall(mobj);
            case A_Explode -> gunfire.explode(mobj, mobj.target, 128);
            case A_Hoof -> chase(mobj, Sfx.sfx_hoof);
            case A_Metal -> chase(mobj, Sfx.sfx_metal);
            case A_BabyMetal -> chase(mobj, Sfx.sfx_bspwlk);
            case A_PosAttack -> attacks.pistol(mobj);
            case A_SPosAttack -> attacks.shotgun(mobj, 3);
            case A_CPosAttack -> attacks.shotgun(mobj, 1);
            case A_CPosRefire -> monsters.refire(mobj, 40);
            case A_SpidRefire -> monsters.refire(mobj, 10);
            case A_BspiAttack -> attacks.missile(mobj, MT_ARACHPLAZ);
            case A_CyberAttack -> attacks.missile(mobj, MT_ROCKET);
            case A_TroopAttack -> attacks.troop(mobj);
            case A_SargAttack -> attacks.sarg(mobj);
            case A_HeadAttack -> attacks.head(mobj);
            case A_BruisAttack -> attacks.bruiser(mobj);
            case A_SkelMissile -> attacks.skelMissile(mobj);
            case A_SkelWhoosh -> attacks.skelWhoosh(mobj);
            case A_SkelFist -> attacks.skelFist(mobj);
            case A_Tracer -> attacks.tracer(mobj);
            case A_FatRaise -> attacks.fatRaise(mobj);
            case A_FatAttack1 -> attacks.fat1(mobj);
            case A_FatAttack2 -> attacks.fat2(mobj);
            case A_FatAttack3 -> attacks.fat3(mobj);
            case A_SkullAttack -> attacks.skull(mobj);
            case A_PainAttack -> attacks.pain(mobj);
            case A_PainDie -> attacks.painDie(mobj);
            case A_VileChase -> monsters.vileChase(mobj);
            case A_VileStart -> doom.sound.start(mobj, Sfx.sfx_vilatk);
            case A_VileTarget -> attacks.vileTarget(mobj);
            case A_VileAttack -> attacks.vileAttack(mobj);
            case A_StartFire -> attacks.fire(mobj, Sfx.sfx_flamst);
            case A_FireCrackle -> attacks.fire(mobj, Sfx.sfx_flame);
            case A_Fire -> attacks.fire(mobj);
            case A_BFGSpray -> weapons.bfgSpray(mobj);
            case A_KeenDie -> bosses.keenDie(mobj);
            case A_BossDeath -> bosses.bossDeath(mobj);
            case A_BrainAwake -> bosses.brainAwake();
            case A_BrainPain -> bosses.brainPain();
            case A_BrainScream -> bosses.brainScream(mobj);
            case A_BrainExplode -> bosses.brainExplode(mobj);
            case A_BrainDie -> bosses.brainDie();
            case A_BrainSpit -> bosses.brainSpit(mobj);
            case A_SpawnSound -> bosses.spawnSound(mobj);
            case A_SpawnFly -> bosses.spawnFly(mobj);
            case A_PlayerScream -> bosses.playerScream(mobj);
            default -> throw new IllegalStateException("Not a thing's action: " + action);
        }
    }

    private void chase(Mobj mobj, int footstep) {
        doom.sound.start(mobj, footstep);
        monsters.chase(mobj);
    }

    /** Runs a weapon state's action. */
    void act(int action, Player player, PspDef psp) {
        switch (action) {
            case NONE -> { }
            case A_WeaponReady -> weapons.weaponReady(player, psp);
            case A_Lower -> weapons.lower(player, psp);
            case A_Raise -> weapons.raise(player, psp);
            case A_ReFire -> weapons.reFire(player);
            case A_CheckReload -> weapons.checkReload(player);
            case A_GunFlash -> weapons.gunFlash(player);
            case A_Light0 -> player.extralight = 0;
            case A_Light1 -> player.extralight = 1;
            case A_Light2 -> player.extralight = 2;
            case A_Punch -> weapons.punch(player);
            case A_Saw -> weapons.saw(player);
            case A_FirePistol -> weapons.firePistol(player);
            case A_FireShotgun -> weapons.fireShotgun(player);
            case A_FireShotgun2 -> weapons.fireSuperShotgun(player);
            case A_OpenShotgun2 -> doom.sound.start(player.mo, Sfx.sfx_dbopn);
            case A_LoadShotgun2 -> doom.sound.start(player.mo, Sfx.sfx_dbload);
            case A_CloseShotgun2 -> {
                doom.sound.start(player.mo, Sfx.sfx_dbcls);
                weapons.reFire(player);
            }
            case A_FireCGun -> weapons.fireChaingun(player, psp);
            case A_FireMissile -> weapons.fireMissile(player);
            case A_FirePlasma -> weapons.firePlasma(player);
            case A_FireBFG -> weapons.fireBfg(player);
            case A_BFGsound -> doom.sound.start(player.mo, Sfx.sfx_bfg);
            default -> throw new IllegalStateException("Not a weapon's action: " + action);
        }
    }
}
