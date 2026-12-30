package com.openggf.editor.sprite;

import com.openggf.editor.ground.GroundSession;
import com.openggf.editor.ground.GroundShape;
import com.openggf.i18n.UiMessages;
import com.openggf.level.objects.creation.CreationBehaviour;
import com.openggf.level.objects.creation.CreationBehaviour.Option;
import com.openggf.level.objects.creation.CreationDefinition;
import com.openggf.level.objects.creation.CreationDefinition.Loop;
import com.openggf.level.objects.creation.CreationDefinition.Role;
import com.openggf.level.objects.creation.CreationSound;
import com.openggf.level.objects.creation.CreationSounds;

import java.util.Map;

/** The studio's names for tools, animations, behaviours and colour sets, shared by both front ends. */
public final class SpriteStudioText {
    private SpriteStudioText() { }

    /** What a copy of a sprite is called. */
    public static String copyName(String name) { return limit(UiMessages.text("editor.sprite_studio.copy_name", Map.of("name", name))); }

    /** What a sprite's own colours are called when it stops sharing or using the level's. */
    public static String paletteName(String name) { return limit(UiMessages.text("editor.sprite_studio.own_palette", Map.of("name", name))); }

    private static String limit(String text) {
        int most = CreationDefinition.MAX_NAME;
        return text.codePointCount(0, text.length()) <= most ? text : text.substring(0, text.offsetByCodePoints(0, most)).strip();
    }

    /** Sixtieths of a second as a creator's number of seconds. */
    public static String seconds(int duration) { return UiMessages.text("editor.sprite_studio.value.seconds", Map.of("count", duration / 60.0)); }

    /** The same with two decimals and nothing else, for where there is little room. */
    public static String hundredths(int duration) { return UiMessages.text("editor.sprite_studio.value.hundredths", Map.of("seconds", duration / 60.0)); }

    public static String tool(SpriteStudioSession.Tool tool) {
        return switch (tool) {
            case PENCIL -> UiMessages.text("editor.sprite_studio.tool.pencil");
            case ERASER -> UiMessages.text("editor.sprite_studio.tool.eraser");
            case FILL -> UiMessages.text("editor.sprite_studio.tool.fill");
            case LINE -> UiMessages.text("editor.sprite_studio.tool.line");
            case RECTANGLE -> UiMessages.text("editor.sprite_studio.tool.rectangle");
            case ELLIPSE -> UiMessages.text("editor.sprite_studio.tool.ellipse");
            case SELECT -> UiMessages.text("editor.sprite_studio.tool.select");
            case MOVE -> UiMessages.text("editor.sprite_studio.tool.move");
            case PICK -> UiMessages.text("editor.sprite_studio.tool.pick");
            case REPLACE -> UiMessages.text("editor.sprite_studio.tool.replace");
            case HITBOX -> UiMessages.text("editor.sprite_studio.tool.hitbox");
        };
    }

    public static String role(Role role) {
        return switch (role) {
            case IDLE -> UiMessages.text("editor.sprite_studio.role.idle");
            case MOVE -> UiMessages.text("editor.sprite_studio.role.move");
            case ACTION -> UiMessages.text("editor.sprite_studio.role.action");
            case HURT -> UiMessages.text("editor.sprite_studio.role.hurt");
            case DEFEAT -> UiMessages.text("editor.sprite_studio.role.defeat");
        };
    }

    public static String loop(Loop loop) {
        return switch (loop) {
            case LOOP -> UiMessages.text("editor.sprite_studio.loop.loop");
            case PING_PONG -> UiMessages.text("editor.sprite_studio.loop.ping_pong");
            case ONCE -> UiMessages.text("editor.sprite_studio.loop.once");
        };
    }

    public static String behaviour(SpriteStudioBehaviours.Choice choice) {
        return switch (choice) {
            case WALK -> UiMessages.text("editor.sprite_studio.behaviour.walk");
            case HOP -> UiMessages.text("editor.sprite_studio.behaviour.hop");
            case FLY -> UiMessages.text("editor.sprite_studio.behaviour.fly");
            case CHASE -> UiMessages.text("editor.sprite_studio.behaviour.chase");
            case HAZARD -> UiMessages.text("editor.sprite_studio.behaviour.hazard");
            case SPRING -> UiMessages.text("editor.sprite_studio.behaviour.spring");
            case SOLID -> UiMessages.text("editor.sprite_studio.behaviour.solid");
            case LIFT -> UiMessages.text("editor.sprite_studio.behaviour.lift");
            case CRUMBLE -> UiMessages.text("editor.sprite_studio.behaviour.crumble");
            case PICKUP -> UiMessages.text("editor.sprite_studio.behaviour.pickup");
            case TALKER -> UiMessages.text("editor.sprite_studio.behaviour.talker");
            case SWITCH -> UiMessages.text("editor.sprite_studio.behaviour.switch");
            case MAKER -> UiMessages.text("editor.sprite_studio.behaviour.maker");
            case SCENERY -> UiMessages.text("editor.sprite_studio.behaviour.scenery");
        };
    }

    /** When a sprite is heard, in the words of what it does. */
    public static String moment(CreationBehaviour behaviour, Option moment) {
        if (moment == Option.BEATEN_SOUND) return UiMessages.text("editor.sprite_studio.sound.when_beaten");
        return switch (SpriteStudioBehaviours.of(behaviour)) {
            case HOP -> behaviour.actions().has(Option.ATTACK) ? UiMessages.text("editor.sprite_studio.sound.when_throwing")
                    : UiMessages.text("editor.sprite_studio.sound.when_hopping");
            case SPRING -> UiMessages.text("editor.sprite_studio.sound.when_bouncing");
            case CRUMBLE -> UiMessages.text("editor.sprite_studio.sound.when_falling");
            case PICKUP -> UiMessages.text("editor.sprite_studio.sound.when_collected");
            case TALKER -> UiMessages.text("editor.sprite_studio.sound.when_talking");
            case SWITCH -> UiMessages.text("editor.sprite_studio.sound.when_pressed");
            case MAKER -> UiMessages.text("editor.sprite_studio.sound.when_sending");
            case WALK, FLY, CHASE, HAZARD, SOLID, LIFT, SCENERY -> UiMessages.text("editor.sprite_studio.sound.when_throwing");
        };
    }

    /** What a creator chose for a moment. Where sprites are quiet by nature, the usual sound is called what it is. */
    public static String sound(CreationBehaviour behaviour, Option moment) { return sound(behaviour, moment, CreationSounds.chosen(behaviour, moment)); }

    public static String sound(CreationBehaviour behaviour, Option moment, CreationSound sound) {
        return sound(sound == CreationSound.USUAL && CreationSounds.usual(behaviour, moment) == CreationSound.NONE ? CreationSound.NONE : sound);
    }

    private static String sound(CreationSound sound) {
        return switch (sound) {
            case USUAL -> UiMessages.text("editor.sprite_studio.sound.usual");
            case NONE -> UiMessages.text("editor.sprite_studio.sound.none");
            case JUMP -> UiMessages.text("editor.sprite_studio.sound.jump");
            case SPRING -> UiMessages.text("editor.sprite_studio.sound.spring");
            case BUMPER -> UiMessages.text("editor.sprite_studio.sound.bumper");
            case HIT -> UiMessages.text("editor.sprite_studio.sound.hit");
            case WHOOSH -> UiMessages.text("editor.sprite_studio.sound.whoosh");
            case FIRE -> UiMessages.text("editor.sprite_studio.sound.fire");
            case BUBBLE -> UiMessages.text("editor.sprite_studio.sound.bubble");
            case SPLASH -> UiMessages.text("editor.sprite_studio.sound.splash");
            case CLICK -> UiMessages.text("editor.sprite_studio.sound.click");
            case CHIME -> UiMessages.text("editor.sprite_studio.sound.chime");
            case RING -> UiMessages.text("editor.sprite_studio.sound.ring");
            case CASH -> UiMessages.text("editor.sprite_studio.sound.cash");
            case MAGIC -> UiMessages.text("editor.sprite_studio.sound.magic");
            case POP -> UiMessages.text("editor.sprite_studio.sound.pop");
            case CRUMBLE -> UiMessages.text("editor.sprite_studio.sound.crumble");
            case BOOM -> UiMessages.text("editor.sprite_studio.sound.boom");
        };
    }

    public static String preset(SpriteStudioPalettes.Preset preset) {
        return switch (preset) {
            case TOYBOX -> UiMessages.text("editor.sprite_studio.preset.toybox");
            case MEADOW -> UiMessages.text("editor.sprite_studio.preset.meadow");
            case CANDY -> UiMessages.text("editor.sprite_studio.preset.candy");
            case EMBER -> UiMessages.text("editor.sprite_studio.preset.ember");
            case OCEAN -> UiMessages.text("editor.sprite_studio.preset.ocean");
            case NIGHT -> UiMessages.text("editor.sprite_studio.preset.night");
            case METAL -> UiMessages.text("editor.sprite_studio.preset.metal");
            case PASTEL -> UiMessages.text("editor.sprite_studio.preset.pastel");
        };
    }

    public static String piece(GroundShape piece) {
        return switch (piece) {
            case FLAT -> UiMessages.text("editor.sprite_studio.ground.piece.flat");
            case GENTLE -> UiMessages.text("editor.sprite_studio.ground.piece.gentle");
            case STEEP -> UiMessages.text("editor.sprite_studio.ground.piece.steep");
            case HILL -> UiMessages.text("editor.sprite_studio.ground.piece.hill");
            case HALF_PIPE -> UiMessages.text("editor.sprite_studio.ground.piece.half_pipe");
            case CEILING -> UiMessages.text("editor.sprite_studio.ground.piece.ceiling");
        };
    }

    public static String refusal(GroundSession.Refusal refusal) {
        return switch (refusal) {
            case NO_TILES, NO_CHUNKS, NO_BLOCKS -> UiMessages.text("editor.sprite_studio.ground.refusal.full");
            case NO_SHAPES -> UiMessages.text("editor.sprite_studio.ground.refusal.shapes");
            case COLORS -> UiMessages.text("editor.sprite_studio.ground.refusal.colors");
            case NOTHING_THERE -> UiMessages.text("editor.sprite_studio.ground.refusal.nothing_there");
            case NOTHING_MARKED -> UiMessages.text("editor.sprite_studio.ground.refusal.nothing_marked");
            case MOVING -> UiMessages.text("editor.sprite_studio.ground.refusal.moving");
            case NOTHING_COPIED -> refusal(SpriteStudioSession.Refusal.NOTHING_COPIED);
            case GAME_ART -> refusal(SpriteStudioSession.Refusal.GAME_ART);
            case ONLY_DRAWN -> refusal(SpriteStudioSession.Refusal.ONLY_DRAWN);
            case COLORS_MATCHED -> UiMessages.text("editor.sprite_studio.toast.closest_colors");
        };
    }

    public static String refusal(SpriteStudioSession.Refusal refusal) { return refusal(refusal, false); }

    /** {@code look} is for a pose of something the game already has, which only has room for so much picture. */
    public static String refusal(SpriteStudioSession.Refusal refusal, boolean look) {
        if (look && refusal == SpriteStudioSession.Refusal.NOT_POSSIBLE) return UiMessages.text("editor.sprite_studio.refusal.pose_full");
        return switch (refusal) {
            case FRAMES_FULL -> UiMessages.text("editor.sprite_studio.refusal.frames_full");
            case LAST_FRAME -> UiMessages.text("editor.sprite_studio.refusal.last_frame");
            case SPRITES_FULL -> UiMessages.text("editor.sprite_studio.refusal.sprites_full");
            case PIXELS_FULL -> UiMessages.text("editor.sprite_studio.refusal.pixels_full");
            case PALETTES_FULL -> UiMessages.text("editor.sprite_studio.refusal.palettes_full");
            case NOTHING_COPIED -> UiMessages.text("editor.sprite_studio.refusal.nothing_copied");
            case GAME_ART -> UiMessages.text("editor.sprite_studio.refusal.game_art");
            case POSE_MISSING -> UiMessages.text("editor.pose.unavailable");
            case POSE_FIXED -> UiMessages.text("editor.pose.fixed");
            case ONLY_DRAWN -> UiMessages.text("editor.sprite_studio.toast.only_drawn");
            case STEPS_FULL -> UiMessages.text("editor.sprite_studio.refusal.steps_full");
            case LAST_STEP -> UiMessages.text("editor.sprite_studio.refusal.last_step");
            case NOT_POSSIBLE -> UiMessages.text("editor.sprite_studio.refusal.not_possible");
            case COLORS_SHARED -> UiMessages.text("editor.sprite_studio.toast.shares_colors");
            case COLORS_MATCHED -> UiMessages.text("editor.sprite_studio.toast.closest_colors");
        };
    }
}
