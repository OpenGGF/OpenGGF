package com.openggf.editor.sprite;

import com.openggf.i18n.UiMessages;
import com.openggf.level.objects.creation.CreationBehaviour;
import com.openggf.level.objects.creation.CreationBehaviour.Direction;
import com.openggf.level.objects.creation.CreationBehaviour.Enemy;
import com.openggf.level.objects.creation.CreationBehaviour.Hazard;
import com.openggf.level.objects.creation.CreationBehaviour.Movement;
import com.openggf.level.objects.creation.CreationBehaviour.Pickup;
import com.openggf.level.objects.creation.CreationBehaviour.Platform;
import com.openggf.level.objects.creation.CreationBehaviour.Reward;
import com.openggf.level.objects.creation.CreationBehaviour.Scenery;
import com.openggf.level.objects.creation.CreationBehaviour.Solid;
import com.openggf.level.objects.creation.CreationBehaviour.Spring;
import com.openggf.level.objects.creation.CreationBehaviour.Talker;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.IntFunction;

/** Behaviours in a creator's words: what a sprite does, and only the settings that choice has. */
public final class SpriteStudioBehaviours {
    /** One plain-words choice. Several share a stored behaviour with different settings. */
    public enum Choice { WALK, HOP, FLY, CHASE, HAZARD, SPRING, SOLID, LIFT, CRUMBLE, PICKUP, TALKER, SCENERY }

    public enum Control { TOGGLE, NUMBER, CHOICE, TEXT }

    /**
     * One setting. {@code step} gives the behaviour one notch lower (-1) or higher (+1); a toggle
     * changes either way. {@code fill} is how full a number's meter is, from 0 to 1.
     */
    public record Setting(String label, String value, Control control, boolean on, float fill, IntFunction<CreationBehaviour> step) { }

    private static final int SPEED_STEP = 0x40, POWER_STEP = 0x100, DISTANCE_STEP = 16, PERIOD_STEP = 30;

    private SpriteStudioBehaviours() { }

    public static Choice of(CreationBehaviour behaviour) {
        return switch (behaviour) {
            case Scenery ignored -> Choice.SCENERY;
            case Solid ignored -> Choice.SOLID;
            case Platform platform -> platform.falls() ? Choice.CRUMBLE : Choice.LIFT;
            case Hazard ignored -> Choice.HAZARD;
            case Enemy enemy -> switch (enemy.movement()) {
                case STILL, WALK -> Choice.WALK;
                case HOP -> Choice.HOP;
                case FLY -> Choice.FLY;
                case CHASE -> Choice.CHASE;
            };
            case Spring ignored -> Choice.SPRING;
            case Pickup ignored -> Choice.PICKUP;
            case Talker ignored -> Choice.TALKER;
        };
    }

    /** A choice with settings that already play well. */
    public static CreationBehaviour start(Choice choice) {
        return switch (choice) {
            case WALK -> new Enemy(Movement.WALK, 0x80, 64, true, 1);
            case HOP -> new Enemy(Movement.HOP, 0x100, 96, true, 1);
            case FLY -> new Enemy(Movement.FLY, 0x100, 96, false, 1);
            case CHASE -> new Enemy(Movement.CHASE, 0x100, 160, false, 1);
            case HAZARD -> new Hazard();
            case SPRING -> new Spring(Direction.UP, 0xA00);
            case SOLID -> new Solid(false);
            case LIFT -> new Platform(96, 0, 240, true, false);
            case CRUMBLE -> new Platform(0, 0, 120, true, true);
            case PICKUP -> new Pickup(Reward.RINGS, 10);
            case TALKER -> new Talker(UiMessages.text("editor.sprite_studio.talker_start"), false);
            case SCENERY -> new Scenery(false);
        };
    }

    /** Changes the choice and keeps what still applies, such as an enemy's hits. */
    public static CreationBehaviour choose(CreationBehaviour now, Choice choice) {
        if (of(now) == choice) return now;
        CreationBehaviour start = start(choice);
        return now instanceof Enemy old && start instanceof Enemy next
                ? new Enemy(next.movement(), old.speed() == 0 ? next.speed() : old.speed(), next.range(), next.turnsAtEdges(), old.hits()) : start;
    }

    public static List<Setting> settings(CreationBehaviour behaviour) {
        var settings = new ArrayList<Setting>();
        switch (behaviour) {
            case Scenery b -> settings.add(toggle(UiMessages.text("editor.sprite_studio.setting.in_front"), b.inFront(),
                    new Scenery(!b.inFront())));
            case Solid b -> settings.add(toggle(UiMessages.text("editor.sprite_studio.setting.jump_through"), b.topOnly(),
                    new Solid(!b.topOnly())));
            case Platform b -> {
                if (!b.falls()) {
                    settings.add(number(UiMessages.text("editor.sprite_studio.setting.travel_x"), b.travelX() == 0
                                    ? UiMessages.text("editor.sprite_studio.value.none") : b.travelX() < 0
                                    ? UiMessages.text("editor.sprite_studio.value.px_left", Map.of("count", String.valueOf(-b.travelX())))
                                    : UiMessages.text("editor.sprite_studio.value.px_right", Map.of("count", String.valueOf(b.travelX()))),
                            Math.abs(b.travelX()) / 512f, d -> new Platform(bound(b.travelX(), d, DISTANCE_STEP, -1024, 1024),
                                    b.travelY(), b.periodFrames(), b.topOnly(), false)));
                    settings.add(number(UiMessages.text("editor.sprite_studio.setting.travel_y"), b.travelY() == 0
                                    ? UiMessages.text("editor.sprite_studio.value.none") : b.travelY() < 0
                                    ? UiMessages.text("editor.sprite_studio.value.px_up", Map.of("count", String.valueOf(-b.travelY())))
                                    : UiMessages.text("editor.sprite_studio.value.px_down", Map.of("count", String.valueOf(b.travelY()))),
                            Math.abs(b.travelY()) / 512f, d -> new Platform(b.travelX(),
                                    bound(b.travelY(), d, DISTANCE_STEP, -1024, 1024), b.periodFrames(), b.topOnly(), false)));
                    settings.add(number(UiMessages.text("editor.sprite_studio.setting.round_trip"),
                            UiMessages.text("editor.sprite_studio.value.seconds", Map.of("count", seconds(b.periodFrames()))),
                            b.periodFrames() / 600f, d -> new Platform(b.travelX(), b.travelY(),
                                    bound(b.periodFrames(), d, PERIOD_STEP, PERIOD_STEP, 3600), b.topOnly(), false)));
                }
                settings.add(toggle(UiMessages.text("editor.sprite_studio.setting.jump_through"), b.topOnly(),
                        new Platform(b.travelX(), b.travelY(), b.periodFrames(), !b.topOnly(), b.falls())));
            }
            case Hazard ignored -> { }
            case Enemy b -> {
                boolean still = b.movement() == Movement.STILL;
                if (of(b) == Choice.WALK) settings.add(toggle(UiMessages.text("editor.sprite_studio.setting.stands_still"), still,
                        new Enemy(still ? Movement.WALK : Movement.STILL, b.speed(), b.range(), b.turnsAtEdges(), b.hits())));
                if (!still) {
                    settings.add(number(UiMessages.text("editor.sprite_studio.setting.speed"), String.valueOf(Math.max(1, b.speed() / SPEED_STEP)),
                            b.speed() / (float) 0x400, d -> new Enemy(b.movement(), bound(b.speed(), d, SPEED_STEP, SPEED_STEP, 0x800),
                                    b.range(), b.turnsAtEdges(), b.hits())));
                    settings.add(number(b.movement() == Movement.CHASE ? UiMessages.text("editor.sprite_studio.setting.sight")
                                    : UiMessages.text("editor.sprite_studio.setting.range"),
                            UiMessages.text("editor.sprite_studio.value.px", Map.of("count", String.valueOf(b.range()))),
                            b.range() / 512f, d -> new Enemy(b.movement(), b.speed(), bound(b.range(), d, DISTANCE_STEP, DISTANCE_STEP, 2048),
                                    b.turnsAtEdges(), b.hits())));
                    if (b.movement() == Movement.WALK || b.movement() == Movement.HOP)
                        settings.add(toggle(UiMessages.text("editor.sprite_studio.setting.turns"), b.turnsAtEdges(),
                                new Enemy(b.movement(), b.speed(), b.range(), !b.turnsAtEdges(), b.hits())));
                }
                settings.add(number(UiMessages.text("editor.sprite_studio.setting.hits"), String.valueOf(b.hits()), b.hits() / 8f,
                        d -> new Enemy(b.movement(), b.speed(), b.range(), b.turnsAtEdges(), Math.clamp(b.hits() + d, 1, 99))));
            }
            case Spring b -> {
                Direction[] ways = Direction.values();
                settings.add(new Setting(UiMessages.text("editor.sprite_studio.setting.direction"), direction(b.direction()), Control.CHOICE, true, 0,
                        d -> new Spring(ways[Math.floorMod(b.direction().ordinal() + d, ways.length)], b.power())));
                settings.add(number(UiMessages.text("editor.sprite_studio.setting.power"), String.valueOf(b.power() / POWER_STEP), b.power() / (float) 0x1800,
                        d -> new Spring(b.direction(), bound(b.power(), d, POWER_STEP, 0x100, 0x1800))));
            }
            case Pickup b -> {
                Reward[] rewards = Reward.values();
                settings.add(new Setting(UiMessages.text("editor.sprite_studio.setting.gives"), reward(b.reward()), Control.CHOICE, true, 0, d -> {
                    Reward next = rewards[Math.floorMod(b.reward().ordinal() + d, rewards.length)];
                    return new Pickup(next, next == Reward.RINGS ? 10 : 1);
                }));
                if (b.reward() == Reward.RINGS) settings.add(number(UiMessages.text("editor.sprite_studio.setting.rings"),
                        String.valueOf(b.amount()), b.amount() / 100f, d -> new Pickup(b.reward(), Math.clamp(b.amount() + d, 1, 100))));
            }
            case Talker b -> {
                settings.add(new Setting(UiMessages.text("editor.sprite_studio.setting.says"), b.message(), Control.TEXT, true, 0, d -> b));
                settings.add(toggle(UiMessages.text("editor.sprite_studio.setting.press_up"), b.pressUp(), new Talker(b.message(), !b.pressUp())));
            }
        }
        return settings;
    }

    private static Setting toggle(String label, boolean on, CreationBehaviour other) {
        return new Setting(label, on ? UiMessages.text("editor.sprite_studio.value.yes") : UiMessages.text("editor.sprite_studio.value.no"),
                Control.TOGGLE, on, 0, d -> other);
    }

    private static Setting number(String label, String value, float fill, IntFunction<CreationBehaviour> step) {
        return new Setting(label, value, Control.NUMBER, true, Math.clamp(fill, 0f, 1f), step);
    }

    private static int bound(int value, int direction, int step, int min, int max) {
        // Imported values between notches move to the next whole notch.
        int notch = direction > 0 ? Math.floorDiv(value, step) + 1 : Math.ceilDiv(value, step) - 1;
        return Math.clamp((long) notch * step, min, max);
    }

    private static String seconds(int frames) {
        int tenths = Math.round(frames / 6f);
        return tenths % 10 == 0 ? String.valueOf(tenths / 10) : tenths / 10 + "." + tenths % 10;
    }

    private static String direction(Direction direction) {
        return switch (direction) {
            case UP -> UiMessages.text("editor.sprite_studio.direction.up");
            case UP_LEFT -> UiMessages.text("editor.sprite_studio.direction.up_left");
            case UP_RIGHT -> UiMessages.text("editor.sprite_studio.direction.up_right");
            case LEFT -> UiMessages.text("editor.sprite_studio.direction.left");
            case RIGHT -> UiMessages.text("editor.sprite_studio.direction.right");
            case DOWN -> UiMessages.text("editor.sprite_studio.direction.down");
        };
    }

    private static String reward(Reward reward) {
        return switch (reward) {
            case RINGS -> UiMessages.text("editor.sprite_studio.reward.rings");
            case SHIELD -> UiMessages.text("editor.sprite_studio.reward.shield");
            case INVINCIBILITY -> UiMessages.text("editor.sprite_studio.reward.invincibility");
            case SPEED_SHOES -> UiMessages.text("editor.sprite_studio.reward.speed_shoes");
            case EXTRA_LIFE -> UiMessages.text("editor.sprite_studio.reward.extra_life");
        };
    }
}
