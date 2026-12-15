package com.openggf.game.sonic3k.objects;

import com.openggf.game.PlayerCharacter;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.SpawnRewindRecreatable;

/** Upright MGZ capsule. The retained boss polls the results latch itself. */
public final class MgzEndBossKnuxEggCapsuleInstance extends AbstractS3kUprightEggCapsuleInstance
        implements SpawnRewindRecreatable {
    public MgzEndBossKnuxEggCapsuleInstance(ObjectSpawn spawn) {
        super(spawn, "MGZEndBossKnuxEggCapsule");
    }

    @Override
    protected boolean locksNativeP2CpuOnOpen() {
        // ROM sub_865DE exempts Current_zone=2 (MGZ) from Ctrl_2_locked.
        return false;
    }

    @Override
    protected void spawnResultsScreen(PlayerCharacter character, int act,
            com.openggf.sprites.playable.AbstractPlayableSprite player) {
        // sub_868F8 (sonic3k.asm:181994-182008) allocates after the upright
        // capsule's SST while its earlier boss children still occupy the low slots.
        // Keep that order through loc_6C8F4's last _unkFAA8 poll as well as
        // initialization. The folded vehicle leaves holes before the boss.
        spawnChild(() -> new Mgz2ResultsScreenObjectInstance(character, act));
    }
}
