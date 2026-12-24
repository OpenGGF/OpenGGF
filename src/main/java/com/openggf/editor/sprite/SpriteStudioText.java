package com.openggf.editor.sprite;

import com.openggf.editor.ground.GroundSession;
import com.openggf.editor.ground.GroundShape;
import com.openggf.i18n.UiMessages;
import com.openggf.level.objects.creation.CreationDefinition.Loop;
import com.openggf.level.objects.creation.CreationDefinition.Role;

/** The studio's names for tools, animations, behaviours and colour sets, shared by both front ends. */
public final class SpriteStudioText {
    private SpriteStudioText() { }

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
        };
    }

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
            case STEPS_FULL -> UiMessages.text("editor.sprite_studio.refusal.steps_full");
            case NOT_POSSIBLE -> UiMessages.text("editor.sprite_studio.refusal.not_possible");
        };
    }
}
