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

import com.openggf.level.objects.creation.CreationDefinition;
import com.openggf.level.objects.creation.CreationLibrary;
import com.openggf.level.objects.creation.SwoopVolley;
import com.openggf.level.objects.creation.CreationSound;
import com.openggf.level.objects.creation.CreationSounds;
import com.openggf.level.objects.creation.CreationBehaviour.Actions;
import com.openggf.level.objects.creation.CreationBehaviour.Option;
import static com.openggf.level.objects.creation.CreationBehaviour.Option.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.IntFunction;

/** Behaviours in a creator's words: what a sprite does, and only the settings that choice has. */
public final class SpriteStudioBehaviours {
    /** One plain-words choice. Several share a stored behaviour with different settings. */
    public enum Choice { WALK, HOP, FLY, CHASE, HAZARD, SPRING, SOLID, LIFT, CRUMBLE, PICKUP, TALKER, SCENERY, SWITCH, MAKER }

    /** The choices as a creator looks for them. */
    public enum Family {
        ENEMIES(Choice.WALK, Choice.HOP, Choice.FLY, Choice.CHASE, Choice.HAZARD),
        BLOCKS(Choice.SOLID, Choice.LIFT, Choice.CRUMBLE, Choice.SPRING, Choice.SWITCH),
        OTHERS(Choice.PICKUP, Choice.TALKER, Choice.MAKER, Choice.SCENERY);

        public final List<Choice> choices;
        Family(Choice... choices) { this.choices = List.of(choices); }
    }

    /** A {@code SPRITE} is a choice among the project's other sprites, and a {@code SOUND} one among {@link #sounds}. */
    public enum Control { TOGGLE, NUMBER, CHOICE, TEXT, SPRITE, SOUND }

    /**
     * One setting. {@code step} gives the behaviour one notch lower (-1) or higher (+1); a toggle
     * changes either way. {@code fill} is how full a number's meter is, from 0 to 1, and
     * {@code sprite} the id of the sprite a {@link Control#SPRITE} has chosen, or empty.
     * {@code moment} is when a {@link Control#SOUND} is heard, and null for the rest.
     */
    public record Setting(String label, String value, Control control, boolean on, float fill, String sprite, Option moment, IntFunction<CreationBehaviour> step) {
        Setting(String label, String value, Control control, boolean on, float fill, IntFunction<CreationBehaviour> step) { this(label, value, control, on, fill, "", null, step); }
    }

    private static final int SPEED_STEP = 0x40, POWER_STEP = 0x100, DISTANCE_STEP = 16, PERIOD_STEP = 30;

    private SpriteStudioBehaviours() { }

    public static Choice of(CreationBehaviour behaviour) {
        return switch (behaviour) {
            case Scenery s -> switch (s.actions().get(DEVICE)) {
                case 1 -> Choice.SWITCH;
                case 2 -> Choice.MAKER;
                default -> Choice.SCENERY;
            };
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
            case SWITCH -> new Scenery(false, Actions.NONE.set(DEVICE,1));
            case MAKER -> new Scenery(false, Actions.NONE.set(DEVICE,2));
        };
    }

    /** Changes the choice and keeps what still applies, such as an enemy's hits. */
    public static CreationBehaviour choose(CreationBehaviour now, Choice choice) {
        if (of(now) == choice) return now;
        CreationBehaviour start = start(choice);
        return now instanceof Enemy old && start instanceof Enemy next
                ? new Enemy(next.movement(), old.speed() == 0 ? next.speed() : old.speed(), next.range(), next.turnsAtEdges(), old.hits(),
                        choice == Choice.FLY ? old.actions() : withoutSwoop(old.actions())) : start;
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
                            UiMessages.text("editor.sprite_studio.value.seconds", Map.of("count", Math.round(b.periodFrames() / 6f) / 10.0)),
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
        settings.replaceAll(row -> new Setting(row.label(),row.value(),
                row.control(),row.on(),row.fill(),d -> row.step().apply(d).withActions(behaviour.actions())));
        return settings;
    }

    public static List<Setting> settings(CreationDefinition sprite, CreationLibrary library, boolean more) {
        var b = sprite.behaviour();
        var a = b.actions();
        var rows = new ArrayList<>(settings(b));
        var choice = of(b);
        if (choice==Choice.SWITCH || choice==Choice.MAKER) rows.clear();
        if (choice==Choice.SCENERY)
            rows.add(toggle(UiMessages.text("editor.creation.light"),a.has(LIGHT),b.withActions(a.set(LIGHT,a.has(LIGHT) ? 0 : 1))));
        if (choice==Choice.SWITCH || a.get(EFFECT)==7) {
            rows.add(select(b,COLOR,UiMessages.text("editor.creation.color"),
                    UiMessages.text("editor.creation.color0"),
                    UiMessages.text("editor.creation.color1"),
                    UiMessages.text("editor.creation.color2"),
                    UiMessages.text("editor.creation.color3")));
        }
        if (choice==Choice.SWITCH) {
            rows.add(select(b,TRIGGER,UiMessages.text("editor.creation.trigger"),
                    UiMessages.text("editor.creation.trigger0"),
                    UiMessages.text("editor.creation.trigger1"),
                    UiMessages.text("editor.creation.trigger2")));
            rows.add(select(b,MODE,UiMessages.text("editor.creation.mode"),
                    UiMessages.text("editor.creation.mode0"),
                    UiMessages.text("editor.creation.mode1"),
                    UiMessages.text("editor.creation.mode2")));
        }
        if (b instanceof Enemy) {
            Actions toggled = a.has(BOSS) ? withoutSwoop(a.set(BOSS, 0)) : a.set(BOSS, 1);
            rows.add(toggle(UiMessages.text("editor.creation.boss"), a.has(BOSS), b.withActions(toggled)));
            var attacks = new ArrayList<>(List.of(
                    UiMessages.text("editor.creation.attack0"), UiMessages.text("editor.creation.attack1"),
                    UiMessages.text("editor.creation.attack2"), UiMessages.text("editor.creation.attack3"),
                    UiMessages.text("editor.creation.attack4")));
            if (choice == Choice.FLY && a.has(BOSS)) attacks.add(UiMessages.text("editor.creation.attack5"));
            rows.add(select(b, ATTACK, UiMessages.text("editor.creation.attack"), attacks.toArray(String[]::new)));
            if (SwoopVolley.enabled(b)) {
                rows.add(volley(b, LEFT_VOLLEY, UiMessages.text("editor.creation.left_volley")));
                rows.add(volley(b, RIGHT_VOLLEY, UiMessages.text("editor.creation.right_volley")));
                rows.add(drop(b, LEFT_DROP, UiMessages.text("editor.creation.left_drop")));
                rows.add(drop(b, RIGHT_DROP, UiMessages.text("editor.creation.right_drop")));
                rows.add(toggle(UiMessages.text("editor.creation.reversed_pose"), a.has(REVERSED_POSE),
                        b.withActions(a.set(REVERSED_POSE, a.has(REVERSED_POSE) ? 0 : 1))));
            }
            if (more || a.has(BOSS))
                rows.add(toggle(UiMessages.text("editor.creation.faster"), a.has(FASTER), b.withActions(a.set(FASTER,a.has(FASTER) ? 0 : 1))));
            if (a.has(ATTACK) && !SwoopVolley.enabled(b))
                rows.add(toggle(UiMessages.text("editor.creation.bounce"), a.has(BOUNCE), b.withActions(a.set(BOUNCE,a.has(BOUNCE) ? 0 : 1))));
        }
        if (choice==Choice.MAKER) {
            rows.add(select(b,AIM,UiMessages.text("editor.creation.aim"),
                    UiMessages.text("editor.creation.aim0"),
                    UiMessages.text("editor.creation.aim1"),
                    UiMessages.text("editor.creation.aim2"),
                    UiMessages.text("editor.creation.aim3"),
                    UiMessages.text("editor.creation.aim4"),
                    UiMessages.text("editor.creation.aim5")));
        }
        if (choice==Choice.MAKER || a.has(ATTACK)) {
            rows.add(target(sprite,library,false));
            rows.add(number(UiMessages.text("editor.creation.limit"), String.valueOf(a.get(LIMIT)), a.get(LIMIT)/12f,
                    d -> b.withActions(a.set(LIMIT,Math.clamp(a.get(LIMIT)+d,1,12)))));
        }
        if (choice==Choice.MAKER || a.has(ATTACK) || choice==Choice.SWITCH && a.get(MODE)==2) {
            rows.add(number(UiMessages.text("editor.creation.seconds"), String.valueOf(a.get(SECONDS)), a.get(SECONDS)/60f,
                    d -> b.withActions(a.set(SECONDS,Math.clamp(a.get(SECONDS)+d,1,60)))));
        }
        if (choice==Choice.LIFT || choice==Choice.FLY && !SwoopVolley.enabled(b)) {
            rows.add(select(b,SpriteStudioBehaviours::roomy,PATH,UiMessages.text("editor.creation.path"),
                    UiMessages.text("editor.creation.path0"),
                    UiMessages.text("editor.creation.path1"),
                    UiMessages.text("editor.creation.path2")));
        }
        if (choice==Choice.LIFT) {
            rows.add(toggle(UiMessages.text("editor.creation.wait"), a.has(WAIT), b.withActions(a.set(WAIT,a.has(WAIT) ? 0 : 1))));
        }
        if (b instanceof Pickup) {
            rows.add(toggle(UiMessages.text("editor.creation.key"), a.has(KEY), b.withActions(a.set(KEY,a.has(KEY) ? 0 : 1))));
        }
        if (b instanceof Talker) {
            rows.add(toggle(UiMessages.text("editor.creation.vanish"), a.has(VANISH), b.withActions(a.set(VANISH,a.has(VANISH) ? 0 : 1))));
        }
        if (b instanceof Talker || more && (b instanceof Enemy || b instanceof Pickup)) {
            rows.add(select(b,EFFECT,UiMessages.text("editor.creation.effect"),
                    UiMessages.text("editor.creation.effect0"),
                    UiMessages.text("editor.creation.effect1"),
                    UiMessages.text("editor.creation.effect2"),
                    UiMessages.text("editor.creation.effect3"),
                    UiMessages.text("editor.creation.effect4"),
                    UiMessages.text("editor.creation.effect5"),
                    UiMessages.text("editor.creation.effect6"),
                    UiMessages.text("editor.creation.effect7"),
                    UiMessages.text("editor.creation.effect8")));
            if (a.get(EFFECT)==6) rows.add(target(sprite,library,true));
        }
        if (more && (b instanceof Solid || b instanceof Platform || b instanceof Enemy || b instanceof Hazard)) {
            rows.add(select(b,GATE,UiMessages.text("editor.creation.gate"),
                    UiMessages.text("editor.creation.gate0"),
                    UiMessages.text("editor.creation.gate1"),
                    UiMessages.text("editor.creation.gate2"),
                    UiMessages.text("editor.creation.gate3"),
                    UiMessages.text("editor.creation.gate4"),
                    UiMessages.text("editor.creation.gate5"),
                    UiMessages.text("editor.creation.gate6"),
                    UiMessages.text("editor.creation.gate7"),
                    UiMessages.text("editor.creation.gate8")));
            rows.add(number(UiMessages.text("editor.creation.keys"), String.valueOf(a.get(KEYS)), a.get(KEYS)/99f,
                    d -> b.withActions(a.set(KEYS,Math.clamp(a.get(KEYS)+d,0,99)))));
        }
        for (var moment : moments(b)) {
            var sounds = sounds(b,moment);
            int now = sounds.indexOf(CreationSounds.chosen(b,moment));
            rows.add(new Setting(SpriteStudioText.moment(b,moment),SpriteStudioText.sound(b,moment),Control.SOUND,true,0,"",moment,
                    d -> withSound(b,moment,sounds.get(Math.floorMod(now+d,sounds.size())))));
        }
        return rows;
    }

    /** When a sprite like this can be heard: as it does what it is for, and as it is beaten. */
    public static List<Option> moments(CreationBehaviour b) {
        boolean acts = switch (of(b)) {
            case HOP, SPRING, CRUMBLE, PICKUP, TALKER, SWITCH, MAKER -> true;
            case WALK, FLY, CHASE -> b.actions().has(ATTACK);
            case HAZARD, SOLID, LIFT, SCENERY -> false;
        };
        return !(b instanceof Enemy) ? acts ? List.of(SOUND) : List.of() : acts ? List.of(SOUND,BEATEN_SOUND) : List.of(BEATEN_SOUND);
    }

    /** What there is to choose from. "No sound" is on the list once, also where that is the usual thing. */
    public static List<CreationSound> sounds(CreationBehaviour b, Option moment) {
        var sounds = new ArrayList<>(List.of(CreationSound.values()));
        if (CreationSounds.usual(b,moment) == CreationSound.NONE) sounds.remove(CreationSound.NONE);
        return sounds;
    }

    public static CreationBehaviour withSound(CreationBehaviour b, Option moment, CreationSound sound) {
        return b.withActions(b.actions().set(moment,sound.ordinal()));
    }

    /** Whether settings are in use that show only behind "More". */
    public static boolean usesMore(CreationBehaviour behaviour) {
        var a = behaviour.actions();
        return a.has(GATE) || a.has(KEYS) || behaviour instanceof Enemy && (a.has(FASTER) || a.has(EFFECT)) || behaviour instanceof Pickup && a.has(EFFECT);
    }

    /** A round path needs to go up and down as well as sideways, or it would look like a straight one. */
    private static CreationBehaviour roomy(CreationBehaviour b) {
        if (!(b instanceof Platform p) || !p.actions().has(PATH)) return b;
        int wide = p.travelX() != 0 ? p.travelX() : p.travelY(), high = p.travelY() != 0 ? p.travelY() : Math.abs(wide) / (p.actions().get(PATH) == 1 ? 1 : 2);
        return new Platform(wide, high, p.periodFrames(), p.topOnly(), p.falls(), p.actions());
    }

    private static Actions withoutSwoop(Actions a) {
        return a.get(ATTACK) == SwoopVolley.ATTACK_ID ? a.set(ATTACK, 1) : a;
    }

    private static Setting drop(CreationBehaviour b, Option side, String label) {
        int units = b.actions().get(side);
        String value = UiMessages.text("editor.sprite_studio.value.px", Map.of("count", String.valueOf(8 * units)));
        return number(label, value, units / 8f,
                d -> b.withActions(b.actions().set(side, Math.clamp(units + d, 0, 8))));
    }

    private static Setting volley(CreationBehaviour b, Option side, String label) {
        int choice = b.actions().get(side) - 1;
        var patterns = List.of(UiMessages.text("editor.creation.dive_leap"), UiMessages.text("editor.creation.fly_across"),
                UiMessages.text("editor.creation.attack0"));
        return new Setting(label, patterns.get(choice), Control.CHOICE, true, 0,
                d -> b.withActions(b.actions().set(side, Math.floorMod(choice + d, patterns.size()) + 1)));
    }

    private static Setting select(CreationBehaviour b, Option option, String label, String... labels) {
        return select(b, java.util.function.UnaryOperator.identity(), option, label, labels);
    }

    private static Setting select(CreationBehaviour b, java.util.function.UnaryOperator<CreationBehaviour> fitting, Option option, String label, String... labels) {
        var a = b.actions();
        int index = a.get(option);
        return new Setting(label,labels[index],Control.CHOICE,true,0,d -> {
            int next = Math.floorMod(index+d,labels.length);
            var changed = a.set(option,next);
            return fitting.apply(b.withActions(new Actions(changed.values(), option==ATTACK && next==0 ? "" : a.target(),
                    option==EFFECT && next!=6 ? "" : a.result())));
        });
    }

    /** The sprites that {@code sprite} can send out; one that sends this one out itself would never end. */
    public static List<CreationDefinition> partners(CreationDefinition sprite, CreationLibrary library) {
        var excluded = new java.util.HashSet<String>();
        excluded.add(sprite.id());
        for (boolean changed=true; changed;) {
            changed=false;
            for (var other : library.creations()) {
                var links = other.behaviour().actions();
                if (excluded.contains(links.target()) || excluded.contains(links.result()))
                    changed |= excluded.add(other.id());
            }
        }
        return library.creations().stream().filter(other -> !excluded.contains(other.id())).toList();
    }

    private static Setting target(CreationDefinition sprite, CreationLibrary library, boolean result) {
        var b = sprite.behaviour();
        var a = b.actions();
        var ids = new ArrayList<String>();
        ids.add("");
        for (var other : partners(sprite, library)) ids.add(other.id());
        String current = result ? a.result() : a.target();
        String value = !current.isEmpty() ? library.find(current).name()
                : !result && SwoopVolley.enabled(b) ? UiMessages.text("editor.creation.miniature")
                : !result && b instanceof Enemy ? UiMessages.text("editor.creation.ball") : UiMessages.text("editor.creation.choose");
        String label = result ? UiMessages.text("editor.sprite_studio.setting.appears") : b instanceof Enemy
                ? UiMessages.text("editor.sprite_studio.setting.throws") : UiMessages.text("editor.sprite_studio.setting.sends");
        String thumbnail = !result && current.isEmpty() && SwoopVolley.enabled(b) ? sprite.id() : current;
        return new Setting(label,value,Control.SPRITE,true,0,thumbnail,null,d -> {
            String id = ids.get(Math.floorMod(ids.indexOf(current)+d,ids.size()));
            return b.withActions(new Actions(a.values(),result ? a.target() : id,result ? id : a.result()));
        });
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
