package com.openggf.editor.sprite;

import com.openggf.i18n.UiMessages;
import com.openggf.level.objects.creation.CreationBehaviour;
import com.openggf.level.objects.creation.CreationDefinition;
import com.openggf.level.objects.creation.CreationLibrary;
import com.openggf.level.objects.creation.CreationLibraryJson;
import com.openggf.level.objects.creation.CreationPalette;
import com.openggf.serialization.EngineMappers;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;

/**
 * Original sprites a creator can start from, and the small cast that acts out behaviours in the
 * studio. Both are ordinary creation libraries, so the studio itself can edit them.
 */
public final class SpriteStudioStarters {
    /** What a blank sprite is for: a sensible behaviour and size to begin with. */
    public enum Kind {
        ENEMY(32, 32, SpriteStudioBehaviours.Choice.WALK), BLOCK(32, 32, SpriteStudioBehaviours.Choice.SOLID),
        PLATFORM(64, 16, SpriteStudioBehaviours.Choice.LIFT), SPRING(32, 16, SpriteStudioBehaviours.Choice.SPRING),
        PICKUP(16, 16, SpriteStudioBehaviours.Choice.PICKUP), TALKER(24, 32, SpriteStudioBehaviours.Choice.TALKER),
        SCENERY(32, 48, SpriteStudioBehaviours.Choice.SCENERY), HAZARD(32, 16, SpriteStudioBehaviours.Choice.HAZARD);

        public final int width, height;
        public final SpriteStudioBehaviours.Choice behaviour;

        Kind(int width, int height, SpriteStudioBehaviours.Choice behaviour) {
            this.width = width;
            this.height = height;
            this.behaviour = behaviour;
        }
    }

    private static final class Holder {
        static final CreationLibrary STARTERS = load("starters");
        static final CreationLibrary CAST = load("cast");
    }

    private SpriteStudioStarters() { }

    public static CreationLibrary library() { return Holder.STARTERS; }

    /** Pip, the ground and the hills: figures the studio draws around a creator's sprite. */
    public static CreationLibrary cast() { return Holder.CAST; }

    /** The colours of a sprite in its library. The cast brings its own, whichever library it stands in for. */
    public static int[] colors(CreationLibrary library, CreationDefinition creation) {
        return palette(cast().creations().contains(creation) ? cast() : library, creation).colors();
    }

    private static CreationPalette palette(CreationLibrary library, CreationDefinition creation) {
        return library.palettes().get(creation.palette() - CreationDefinition.CUSTOM_PALETTE);
    }

    /** Adds a copy of a starter to the project in the creator's language and opens it. */
    public static CreationDefinition create(SpriteStudioSession session, CreationDefinition starter) {
        CreationPalette colors = palette(library(), starter);
        CreationBehaviour behaviour = starter.behaviour() instanceof CreationBehaviour.Talker talker
                ? new CreationBehaviour.Talker(UiMessages.text("editor.sprite_studio.starter.robot_message"), talker.pressUp())
                : starter.behaviour();
        return session.create(starter, new CreationPalette(name(starter.id()), colors.colors()), name(starter.id()), behaviour);
    }

    /** Adds an empty sprite of a kind, with a ready-made palette, and opens it. */
    public static CreationDefinition create(SpriteStudioSession session, Kind kind, int width, int height) {
        var blank = CreationDefinition.blank("sprite", name(kind), width, height, 0, SpriteStudioBehaviours.start(kind.behaviour));
        return session.create(blank, new CreationPalette(SpriteStudioText.preset(SpriteStudioPalettes.Preset.TOYBOX),
                SpriteStudioPalettes.Preset.TOYBOX.words()), name(kind), blank.behaviour());
    }

    public static String name(Kind kind) {
        return switch (kind) {
            case ENEMY -> UiMessages.text("editor.sprite_studio.kind.enemy");
            case BLOCK -> UiMessages.text("editor.sprite_studio.kind.block");
            case PLATFORM -> UiMessages.text("editor.sprite_studio.kind.platform");
            case SPRING -> UiMessages.text("editor.sprite_studio.kind.spring");
            case PICKUP -> UiMessages.text("editor.sprite_studio.kind.pickup");
            case TALKER -> UiMessages.text("editor.sprite_studio.kind.talker");
            case SCENERY -> UiMessages.text("editor.sprite_studio.kind.scenery");
            case HAZARD -> UiMessages.text("editor.sprite_studio.kind.hazard");
        };
    }

    /** The ready-made sprite that stands for a kind of thing to draw. */
    public static CreationDefinition figure(Kind kind) {
        return library().find(switch (kind) {
            case ENEMY -> "snail";
            case BLOCK -> "crate";
            case PLATFORM -> "lift";
            case SPRING -> "frog";
            case PICKUP -> "gem";
            case TALKER -> "robot";
            case SCENERY -> "lantern";
            case HAZARD -> "thornbloom";
        });
    }

    /** The ready-made sprite that shows what a behaviour does; a switch and a maker have figures of their own. */
    public static CreationDefinition figure(SpriteStudioBehaviours.Choice choice) {
        String name = switch (choice) {
            case WALK -> "snail";
            case HOP -> "jelly";
            case FLY -> "cloud";
            case CHASE -> "ember";
            case HAZARD -> "thornbloom";
            case SPRING -> "frog";
            case SOLID -> "crate";
            case LIFT -> "lift";
            case CRUMBLE -> "cracked";
            case PICKUP -> "gem";
            case TALKER -> "robot";
            case SCENERY -> "flag";
            case SWITCH -> "cast-button";
            case MAKER -> "cast-cannon";
        };
        var starter = library().find(name);
        return starter != null ? starter : cast().find(name);
    }

    /** A starter's name in the creator's language. */
    public static String name(String starter) {
        return switch (starter) {
            case "snail" -> UiMessages.text("editor.sprite_studio.starter.snail");
            case "cloud" -> UiMessages.text("editor.sprite_studio.starter.cloud");
            case "frog" -> UiMessages.text("editor.sprite_studio.starter.frog");
            case "jelly" -> UiMessages.text("editor.sprite_studio.starter.jelly");
            case "ember" -> UiMessages.text("editor.sprite_studio.starter.ember");
            case "crate" -> UiMessages.text("editor.sprite_studio.starter.crate");
            case "cracked" -> UiMessages.text("editor.sprite_studio.starter.cracked");
            case "lift" -> UiMessages.text("editor.sprite_studio.starter.lift");
            case "robot" -> UiMessages.text("editor.sprite_studio.starter.robot");
            case "gem" -> UiMessages.text("editor.sprite_studio.starter.gem");
            case "thornbloom" -> UiMessages.text("editor.sprite_studio.starter.thornbloom");
            case "lantern" -> UiMessages.text("editor.sprite_studio.starter.lantern");
            case "flag" -> UiMessages.text("editor.sprite_studio.starter.flag");
            default -> throw new IllegalArgumentException("Unknown starter: " + starter);
        };
    }

    private static CreationLibrary load(String name) {
        String path = "/sprite-studio/" + name + ".json";
        try (InputStream in = SpriteStudioStarters.class.getResourceAsStream(path)) {
            if (in == null) throw new FileNotFoundException(path);
            return CreationLibraryJson.parse(EngineMappers.json().readTree(in));
        } catch (IOException damaged) {
            throw new UncheckedIOException("Missing or damaged studio pictures: " + path, damaged);
        }
    }
}
