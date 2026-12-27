package com.openggf.game.sonic3k.audio;

import com.openggf.level.objects.creation.CreationSound;
import com.openggf.level.objects.creation.CreationSounds;

import java.util.Map;

import static java.util.Map.entry;

/** Sonic 3 & Knuckles's own effects for the sounds of custom sprites. */
public final class Sonic3kCreationSounds {
    public static final CreationSounds SOUNDS = new CreationSounds(Sonic3kSfx.SHIELD.id, Sonic3kSfx.PROJECTILE.id, Map.ofEntries(
            entry(CreationSound.JUMP, Sonic3kSfx.JUMP.id), entry(CreationSound.SPRING, Sonic3kSfx.SPRING.id),
            entry(CreationSound.BUMPER, Sonic3kSfx.BUMPER.id), entry(CreationSound.HIT, Sonic3kSfx.BOSS_HIT.id),
            entry(CreationSound.WHOOSH, Sonic3kSfx.DASH.id), entry(CreationSound.FIRE, Sonic3kSfx.FIRE_ATTACK.id),
            entry(CreationSound.BUBBLE, Sonic3kSfx.BUBBLE.id), entry(CreationSound.SPLASH, Sonic3kSfx.SPLASH.id),
            entry(CreationSound.CLICK, Sonic3kSfx.SWITCH.id), entry(CreationSound.CHIME, Sonic3kSfx.STARPOST.id),
            entry(CreationSound.RING, Sonic3kSfx.RING_RIGHT.id), entry(CreationSound.CASH, Sonic3kSfx.REGISTER.id),
            entry(CreationSound.MAGIC, Sonic3kSfx.BIG_RING.id), entry(CreationSound.POP, Sonic3kSfx.BREAK.id),
            entry(CreationSound.CRUMBLE, Sonic3kSfx.COLLAPSE.id), entry(CreationSound.BOOM, Sonic3kSfx.EXPLODE.id)));

    private Sonic3kCreationSounds() { }
}
