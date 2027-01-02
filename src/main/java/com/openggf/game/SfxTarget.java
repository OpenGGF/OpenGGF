package com.openggf.game;

import com.openggf.audio.GameSound;

import java.util.Map;
import java.util.regex.Pattern;

/**
 * Common key for game events in level projects and mod manifests.
 * An unqualified cue belongs to the game, a one-based act narrows it to an authored level.
 */
public record SfxTarget(int act, String cue) {
    // All four hosts issue these semantic requests. Never infer a cue from a driver operand.
    private static final Map<GameSound, String> STOCK = Map.of(
            GameSound.JUMP, "jump", GameSound.RING, "ring", GameSound.RING_SPILL, "ring-spill",
            GameSound.ROLLING, "rolling", GameSound.SKID, "skid", GameSound.HURT, "hurt",
            GameSound.HURT_SPIKE, "hurt-spike", GameSound.BADNIK_HIT, "badnik-hit",
            GameSound.CHECKPOINT, "checkpoint", GameSound.SPRING, "spring");
    private static final Pattern SPRITE = Pattern.compile("sprite/[a-z0-9][a-z0-9-]{0,63}/(action|hit|defeat)");
    private static final Pattern ACT = Pattern.compile("act-([1-9][0-9]{0,2})/(.+)");

    public SfxTarget {
        if (act < 0) {
            throw new IllegalArgumentException("Invalid sound effect act " + act);
        }
        if (!STOCK.containsValue(cue) && !SPRITE.matcher(cue).matches()) {
            throw new IllegalArgumentException("Unknown sound effect cue " + cue);
        }
    }

    public static SfxTarget parse(String key) {
        var match = ACT.matcher(key);
        return match.matches() ? new SfxTarget(Integer.parseInt(match.group(1)), match.group(2))
                : new SfxTarget(0, key);
    }

    public static String stockCue(GameSound sound) {
        return STOCK.get(sound == GameSound.RING_LEFT || sound == GameSound.RING_RIGHT ? GameSound.RING : sound);
    }

    public String key() { return act == 0 ? cue : "act-" + act + "/" + cue; }
}
