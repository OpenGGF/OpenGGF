package com.openggf.level.objects.creation;

import com.openggf.audio.AudioManager;
import com.openggf.audio.GameMusic;
import com.openggf.game.GameModule;
import com.openggf.level.objects.creation.CreationBehaviour.Enemy;
import com.openggf.level.objects.creation.CreationBehaviour.Option;
import com.openggf.level.objects.creation.CreationBehaviour.Pickup;
import com.openggf.level.objects.creation.CreationBehaviour.Reward;
import com.openggf.level.objects.creation.CreationBehaviour.Scenery;
import com.openggf.level.objects.creation.CreationBehaviour.Spring;

import java.util.EnumSet;
import java.util.Map;

/**
 * A game's own effects for the sounds of custom sprites: one for every {@link CreationSound}, and
 * the two usual sounds that are not on that list. The game decides priority and channels as it does
 * for its own objects.
 */
public record CreationSounds(int shield, int throwShot, Map<CreationSound, Integer> named) {
    public CreationSounds {
        named = Map.copyOf(named);
        if (!named.keySet().equals(EnumSet.complementOf(EnumSet.of(CreationSound.USUAL, CreationSound.NONE))))
            throw new IllegalArgumentException("Every sound on the list needs an effect");
    }

    public int id(CreationSound sound) { return named.get(sound); }

    /** What a creator chose for a moment in a sprite's life. */
    public static CreationSound chosen(CreationBehaviour sprite, Option moment) {
        return CreationSound.values()[sprite.actions().get(moment)];
    }

    /** What the moment sounds like without a choice; {@code USUAL} is one of the game's own that is not on the list. */
    public static CreationSound usual(CreationBehaviour sprite, Option moment) {
        var actions = sprite.actions();
        if (moment == Option.BEATEN_SOUND) return actions.has(Option.BOSS) ? CreationSound.BOOM : CreationSound.POP;
        return switch (sprite) {
            case Enemy ignored when actions.has(Option.ATTACK) -> CreationSound.USUAL;
            case Spring ignored -> CreationSound.SPRING;
            case Pickup p -> switch (p.reward()) {
                case RINGS -> CreationSound.RING;
                case SHIELD, EXTRA_LIFE -> CreationSound.USUAL;
                // These two are heard as the music that lasts as long as they do.
                case INVINCIBILITY, SPEED_SHOES -> CreationSound.NONE;
            };
            case Scenery ignored when actions.get(Option.DEVICE) == 1 -> CreationSound.CLICK;
            default -> CreationSound.NONE;
        };
    }

    /** The effect for a moment, or -1 when nothing plays. */
    public int effect(CreationBehaviour sprite, Option moment) {
        var sound = chosen(sprite, moment);
        if (sound == CreationSound.USUAL) sound = usual(sprite, moment);
        return switch (sound) {
            case NONE -> -1;
            case USUAL -> sprite instanceof Enemy ? throwShot : sprite instanceof Pickup p && p.reward() == Reward.SHIELD ? shield : -1;
            default -> id(sound);
        };
    }

    /** Lets a creator hear a moment as the game on screen will play it. */
    public static void hear(GameModule game, AudioManager audio, CreationBehaviour sprite, Option moment) {
        if (sprite instanceof Pickup p && p.reward() == Reward.EXTRA_LIFE && chosen(sprite, moment) == CreationSound.USUAL) {
            audio.playMusic(GameMusic.EXTRA_LIFE);
            return;
        }
        var sounds = game.getGameService(CreationSounds.class);
        int effect = sounds == null ? -1 : sounds.effect(sprite, moment);
        if (effect >= 0) audio.playSfx(effect);
    }
}
