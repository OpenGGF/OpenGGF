package com.openggf.game.sonic1.audio;

import com.openggf.level.objects.creation.CreationSound;
import com.openggf.level.objects.creation.CreationSounds;

import java.util.Map;

import static java.util.Map.entry;

/** Sonic 1's own effects for the sounds of custom sprites. */
public final class Sonic1CreationSounds {
    public static final CreationSounds SOUNDS = new CreationSounds(Sonic1Sfx.SHIELD.id, Sonic1Sfx.TELEPORT.id, Map.ofEntries(
            entry(CreationSound.JUMP, Sonic1Sfx.JUMP.id), entry(CreationSound.SPRING, Sonic1Sfx.SPRING.id),
            entry(CreationSound.BUMPER, Sonic1Sfx.BUMPER.id), entry(CreationSound.HIT, Sonic1Sfx.HIT_BOSS.id),
            entry(CreationSound.WHOOSH, Sonic1Sfx.TELEPORT.id), entry(CreationSound.FIRE, Sonic1Sfx.BURNING.id),
            entry(CreationSound.BUBBLE, Sonic1Sfx.BUBBLE.id), entry(CreationSound.SPLASH, Sonic1Sfx.SPLASH.id),
            entry(CreationSound.CLICK, Sonic1Sfx.SWITCH.id), entry(CreationSound.CHIME, Sonic1Sfx.LAMPPOST.id),
            entry(CreationSound.RING, Sonic1Sfx.RING.id), entry(CreationSound.CASH, Sonic1Sfx.TALLY.id),
            entry(CreationSound.MAGIC, Sonic1Sfx.ENTER_GR.id), entry(CreationSound.POP, Sonic1Sfx.BREAK_ITEM.id),
            entry(CreationSound.CRUMBLE, Sonic1Sfx.COLLAPSE.id), entry(CreationSound.BOOM, Sonic1Sfx.BOSS_EXPLOSION.id)));

    private Sonic1CreationSounds() { }
}
