package com.openggf.game.sonic2.audio;

import com.openggf.level.objects.creation.CreationSound;
import com.openggf.level.objects.creation.CreationSounds;

import java.util.Map;

import static java.util.Map.entry;

/** Sonic 2's own effects for the sounds of custom sprites. */
public final class Sonic2CreationSounds {
    public static final CreationSounds SOUNDS = new CreationSounds(Sonic2Sfx.SHIELD.id, Sonic2Sfx.ARROW_FIRING.id, Map.ofEntries(
            entry(CreationSound.JUMP, Sonic2Sfx.JUMP.id), entry(CreationSound.SPRING, Sonic2Sfx.SPRING.id),
            entry(CreationSound.BUMPER, Sonic2Sfx.BUMPER.id), entry(CreationSound.HIT, Sonic2Sfx.BOSS_HIT.id),
            entry(CreationSound.WHOOSH, Sonic2Sfx.SPINDASH_RELEASE.id), entry(CreationSound.FIRE, Sonic2Sfx.FLAMETHROWER.id),
            entry(CreationSound.BUBBLE, Sonic2Sfx.INHALING_BUBBLE.id), entry(CreationSound.SPLASH, Sonic2Sfx.SPLASH.id),
            entry(CreationSound.CLICK, Sonic2Sfx.BLIP.id), entry(CreationSound.CHIME, Sonic2Sfx.CHECKPOINT.id),
            entry(CreationSound.RING, Sonic2Sfx.RING_RIGHT.id), entry(CreationSound.CASH, Sonic2Sfx.TALLY_END.id),
            entry(CreationSound.MAGIC, Sonic2Sfx.ENTER_GIANT_RING.id), entry(CreationSound.POP, Sonic2Sfx.EXPLOSION.id),
            entry(CreationSound.CRUMBLE, Sonic2Sfx.SMASH.id), entry(CreationSound.BOOM, Sonic2Sfx.BOSS_EXPLOSION.id)));

    private Sonic2CreationSounds() { }
}
