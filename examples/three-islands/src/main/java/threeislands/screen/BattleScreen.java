package threeislands.screen;

import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneDraw;
import com.openggf.mods.scene.SceneSpriteSet;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import threeislands.Game;
import threeislands.art.Font;
import threeislands.art.Heroes;
import threeislands.audio.Audio;
import threeislands.core.Battle;
import threeislands.core.BattleEvent;
import threeislands.core.Combatant;
import threeislands.core.Command;
import threeislands.core.Element;
import threeislands.core.EnemyKind;
import threeislands.core.HeroId;
import threeislands.core.Item;
import threeislands.core.Kinds;
import threeislands.core.Skill;
import threeislands.field.Field;
import threeislands.view.Lettering;
import threeislands.view.Results;
import threeislands.view.Ui;

/**
 * A battle, fought on the spot in the zone where the party met the foes. The battle waits
 * completely on each hero's turn; the menu offers Attack, Skills (including Dual and Triple
 * Techs), Items, Guard and Flee, and Super for Sonic with all seven emeralds. Each turn's
 * events then play out in order: lunges, hits with damage numbers, shields, knock-outs and
 * explosions. Holding A hurries the animation.
 */
public final class BattleScreen implements Screen {
    private enum Mode { ANIMATE, COMMAND, SKILL, ITEM, TARGET_FOE, TARGET_ALLY, RESULTS, DONE }

    /** Per-fighter presentation state. */
    private static final class Look {
        double out;
        double outTarget;
        double towardX;
        int flash;
        int hurt;
        int dying = -1;
        int buff;
        int buffColour;
    }

    private record Popup(double x, double y, String text, int colour, int age) {
    }

    private final FieldScreen field;
    private final Field.Spot spot;
    /** Outdoor fights are staged on the zone's own act; interiors keep the room. */
    private final threeislands.field.BattleArena arena;
    private final Map<Combatant, double[]> formation = new HashMap<>();
    public final Battle battle;
    private final Map<Combatant, Look> looks = new HashMap<>();
    private final List<Popup> popups = new ArrayList<>();
    private final List<BattleEvent> queue = new ArrayList<>();
    private int eventIndex;
    private int eventAge;
    private Mode mode = Mode.ANIMATE;
    private int command;
    private int skillIndex;
    private int itemIndex;
    private int foeIndex;
    private int allyIndex;
    private Skill pendingSkill;
    private Item pendingItem;
    private boolean pendingAttack;
    private String message = "";
    private long ticks;
    private int resultsAge;
    private int superFlash;
    /** A story scene to play on this stage once the fighters have taken their places. */
    private String intro;
    /** HeroId bits of the tech being performed, so every member charges in together. */
    private int techMask;
    private boolean techHit;
    private int shake;
    private int flash;
    private String action = "";
    private int tallyXp;
    private int tallyRings;
    private int tallyTotal;
    private boolean tallied;

    public BattleScreen(Game game, FieldScreen field, Field.Spot spot, List<EnemyKind> group) {
        this(game, field, spot, group, null);
    }

    public BattleScreen(Game game, FieldScreen field, Field.Spot spot, List<EnemyKind> group, String intro) {
        this.intro = intro;
        this.field = field;
        this.spot = spot;
        this.arena = field.field().dungeon != null ? null
                : threeislands.field.BattleArena.create(field.stage(), game.art.rom(field.zone().game),
                        spot.x(0) / Math.max(1.0, field.field().width()), 400);
        this.battle = spot.kind == Field.Kind.ECHO
                ? new Battle(game.progress, group, Field.echoLevel(field.zone()), Field.echoHp(game.progress.party().size()))
                : new Battle(game.progress, group, Math.min(field.zone().level, game.progress.partyLevel() + 1));
        for (Combatant c : battle.party) { looks.put(c, new Look()); place(c); }
        for (Combatant c : battle.foes) { looks.put(c, new Look()); place(c); }
        battle.start();
        load(game);
        music(game);
    }

    @Override
    public String name() {
        return "BATTLE_" + mode.name();
    }

    public FieldScreen battlefield() { return field; }

    private void music(Game game) {
        int id = Audio.MUS_MINIBOSS;
        for (Combatant foe : battle.foes) {
            if (spot.kind == Field.Kind.ECHO) id = Audio.MUS_FINAL_BOSS;
            else if (foe.kind == EnemyKind.KNUCKLES_RIVAL) id = Audio.MUS_KNUCKLES;
            else if (foe.kind == EnemyKind.CONVERGENCE_ENGINE) id = Audio.MUS_FINAL_BOSS;
            else if (foe.kind.boss && id == Audio.MUS_MINIBOSS) id = Audio.MUS_BOSS;
        }
        game.audio.music("s3k", id);
    }

    // ------------------------------------------------------------------ layout

    /**
     * The party steps from where it stood into a staggered line on the left, the foes onto the
     * right: a fixed stage in the encounter's unchanged camera, so nobody overlaps a wall label
     * or another fighter whatever the local terrain looks like.
     */
    private void place(Combatant c) {
        double startX = c.isHero() ? field.sx(c.slot == 0 ? field.field().x() : field.field().followerX(c.slot))
                : field.sx(spot.x(0)) + c.slot * 12;
        double startY = c.isHero() ? field.sy(c.slot == 0 ? field.field().y() : field.field().followerY(c.slot))
                : field.sy(spot.homeY);
        int[] at;
        if (c.isHero() && arena != null) {
            at = switch (c.slot) { case 0 -> new int[] {150, 0}; case 1 -> new int[] {116, 0}; default -> new int[] {82, 0}; };
        } else if (c.isHero()) {
            at = switch (c.slot) { case 0 -> new int[] {140, 146}; case 1 -> new int[] {104, 118}; default -> new int[] {84, 154}; };
        } else if (c.summoner != null) {
            // Helpers take the first stage position that no living foe holds.
            at = stagePosition(1);
            for (int slot = 1; slot < 5; slot++) {
                int[] candidate = stagePosition(slot);
                boolean taken = false;
                for (Combatant other : battle.foes) {
                    double[] p = formation.get(other);
                    if (other != c && other.alive() && p != null && Math.abs(p[2] - candidate[0]) < 8) taken = true;
                }
                if (!taken) { at = candidate; break; }
            }
            startX = at[0] + 60;
            startY = at[1];
        } else {
            at = stagePosition(c.slot);
        }
        if (arena != null) {
            // Side-on, everyone stands on the act's own floor; fliers hover above it.
            int hover = !c.isHero() && c.kind.motion == Kinds.FLY ? 30 : 0;
            at = new int[] {at[0], arena.floorAt(at[0]) - hover};
        } else if (!c.isHero() && c.kind.motion == Kinds.FLY) {
            // Fliers hover above their shadow; seat them lower so the stage stays balanced.
            at = new int[] {at[0], Math.min(158, at[1] + 14)};
        }
        formation.put(c, new double[] {startX, startY, at[0], at[1], ticks});
    }

    /** Foe positions: a boss holds centre stage with helpers around it; ordinary foes stagger. */
    private int[] stagePosition(int slot) {
        if (arena != null) {
            if (battle.bossBattle) {
                return switch (slot) {
                    case 0 -> new int[] {292, 0};
                    case 1 -> new int[] {236, 0};
                    case 2 -> new int[] {352, 0};
                    default -> new int[] {214, 0};
                };
            }
            return switch (slot) {
                case 0 -> new int[] {232, 0};
                case 1 -> new int[] {280, 0};
                case 2 -> new int[] {328, 0};
                case 3 -> new int[] {370, 0};
                default -> new int[] {204, 0};
            };
        }
        if (battle.bossBattle) {
            return switch (slot) {
                case 0 -> new int[] {300, 144};
                case 1 -> new int[] {236, 152};
                case 2 -> new int[] {240, 106};
                default -> new int[] {356, 98};
            };
        }
        return switch (slot) {
            case 0 -> new int[] {246, 146};
            case 1 -> new int[] {298, 116};
            case 2 -> new int[] {338, 156};
            case 3 -> new int[] {358, 98};
            default -> new int[] {222, 104};
        };
    }

    private double progress(Combatant c) {
        return Math.min(1, (ticks - formation.get(c)[4]) / 24.0);
    }

    private int homeX(Combatant c) {
        double[] p = formation.get(c);
        double t = progress(c);
        return (int) Math.round(p[0] + (p[2] - p[0]) * t);
    }

    private double screenX(Combatant c) {
        Look look = looks.get(c);
        double home = homeX(c);
        return home + (look.towardX - home) * look.out + shakeX();
    }

    /** A short horizontal judder on heavy hits, as the stock bosses' ground shakes. */
    private int shakeX() {
        return shake <= 0 ? 0 : (shake % 4 < 2 ? 1 : -1) * Math.min(3, 1 + shake / 6);
    }

    private int floorY(Combatant c) {
        double[] p = formation.get(c);
        double t = progress(c);
        return (int) Math.round(p[1] + (p[3] - p[1]) * t);
    }

    // ------------------------------------------------------------------ flow

    private void load(Game game) {
        queue.clear();
        queue.addAll(battle.events());
        eventIndex = 0;
        eventAge = 0;
        mode = Mode.ANIMATE;
        if (!queue.isEmpty()) begin(game, queue.get(0));
    }

    @Override
    public void update(Game game) {
        ticks++;
        game.progress.tick();
        for (Look look : looks.values()) {
            look.out += (look.outTarget - look.out) * 0.28;
            if (look.flash > 0) look.flash--;
            if (look.hurt > 0) look.hurt--;
            if (look.dying >= 0) look.dying++;
            if (look.buff > 0) look.buff--;
        }
        if (superFlash > 0) superFlash--;
        for (Combatant foe : battle.foes) {
            Look look = looks.get(foe);
            if (look != null && foe.kind.boss && look.dying > 0 && look.dying < 56 && look.dying % 8 == 0) {
                game.audio.sfx(Audio.SFX_EXPLODE);
            }
        }
        if (shake > 0) shake--;
        if (flash > 0) flash--;
        List<Popup> aged = new ArrayList<>();
        for (Popup p : popups) if (p.age() < 50) aged.add(new Popup(p.x(), p.y(), p.text(), p.colour(), p.age() + 1));
        popups.clear();
        popups.addAll(aged);
        if (intro != null) {
            if (ticks >= 30) {
                String scene = intro;
                intro = null;
                game.playStory(scene, this, () -> game.swap(this));
            }
            return;
        }
        switch (mode) {
            case ANIMATE -> animate(game);
            case COMMAND -> commandInput(game);
            case SKILL -> skillInput(game);
            case ITEM -> itemInput(game);
            case TARGET_FOE -> foeInput(game);
            case TARGET_ALLY -> allyInput(game);
            case RESULTS -> results(game);
            default -> { }
        }
    }

    private int duration(BattleEvent e) {
        return switch (e.type()) {
            case BattleEvent.LUNGE -> 16;
            case BattleEvent.HIT, BattleEvent.HEAL, BattleEvent.BLOCK, BattleEvent.EP -> 24;
            case BattleEvent.KO -> e.target() != null && !e.target().isHero() && e.target().kind.boss ? 72 : 30;
            case BattleEvent.SUPER -> 60;
            case BattleEvent.CHARGE -> 46;
            default -> 40;
        };
    }

    private void animate(Game game) {
        int speed = game.controls.holdAccept() ? 3 : 1;
        if (eventIndex < queue.size()) {
            eventAge += speed;
            if (eventAge >= duration(queue.get(eventIndex))) {
                eventIndex++;
                eventAge = 0;
                if (eventIndex < queue.size()) begin(game, queue.get(eventIndex));
            }
            return;
        }
        // Everyone steps back home before the next turn.
        boolean settled = true;
        for (Look look : looks.values()) {
            look.outTarget = 0;
            if (look.out > 0.03) settled = false;
        }
        if (!settled) return;
        proceed(game);
    }

    private void begin(Game game, BattleEvent e) {
        if (e.text() != null && !e.text().isEmpty()) message = e.text();
        Combatant source = e.source();
        Combatant target = e.target();
        switch (e.type()) {
            case BattleEvent.LUNGE -> {
                for (Look look : looks.values()) look.outTarget = 0;
                techHit = source != null && source.isHero() && e.amount() > 1 && techMask != 0;
                action = source != null && e.text() != null && e.text().contains(" use") ? actionName(e.text()) : "";
                if (source != null) {
                    double toward;
                    if (target != null) toward = homeX(target) + (source.isHero() ? -30 : 30);
                    else toward = source.isHero() ? 230 : 120;
                    if (techHit) {
                        // Every member charges in, staggered so the whole party reads.
                        int rank = 0;
                        for (Combatant hero : battle.party) {
                            if (!hero.alive() || (techMask & hero.hero.id.bit()) == 0) continue;
                            Look look = looks.get(hero);
                            look.towardX = toward - rank * 22;
                            look.outTarget = 1;
                            rank++;
                        }
                        game.audio.sfx(Audio.SFX_DASH);
                    } else {
                        Look look = looks.get(source);
                        look.towardX = toward;
                        look.outTarget = 1;
                        if (source.isHero()) game.audio.sfx(source.hero.id == HeroId.TAILS
                                ? Audio.SFX_JUMP : Audio.SFX_ROLL);
                    }
                }
            }
            case BattleEvent.HIT -> {
                Look look = looks.get(target);
                look.flash = 10;
                look.hurt = target.isHero() ? 18 : 0;
                popup(target, String.valueOf(e.amount()), e.critical() || techHit ? Ui.GOLD : 0xFFFFFFFF);
                if (techHit) { shake = 24; flash = 6; }
                else if (e.critical() || (target.kind != null && target.kind.boss)) shake = Math.max(shake, 8);
                game.audio.sfx(target.isHero() ? Audio.SFX_HURT : Audio.SFX_BOSS_HIT);
            }
            case BattleEvent.HEAL -> {
                popup(target, "+" + e.amount(), Ui.GOOD);
                game.audio.sfx(Audio.SFX_RING);
            }
            case BattleEvent.EP -> {
                popup(target, "+" + e.amount() + " EP", Ui.EP);
                game.audio.sfx(Audio.SFX_RING);
            }
            case BattleEvent.BLOCK -> {
                Look look = looks.get(target);
                look.buff = 24;
                look.buffColour = e.element().color;
                popup(target, "Blocked", 0xFFA0E0FF);
                game.audio.sfx(Audio.SFX_SHIELD);
            }
            case BattleEvent.KO -> {
                if (!target.isHero() && target.kind == EnemyKind.KNUCKLES_RIVAL) {
                    // Knuckles is beaten, not destroyed: he stays to hear the party out.
                    looks.get(target).flash = 30;
                    shake = 20;
                    game.audio.sfx(Audio.SFX_BOSS_HIT);
                } else if (!target.isHero()) {
                    looks.get(target).dying = 0;
                    if (target.kind.boss) { shake = 40; flash = 8; }
                    game.audio.sfx(Audio.SFX_EXPLODE);
                } else {
                    game.audio.sfx(Audio.SFX_HURT);
                }
            }
            case BattleEvent.REVIVE -> {
                popup(target, "Revived", Ui.GOOD);
                game.audio.sfx(Audio.SFX_RING);
            }
            case BattleEvent.BUFF -> {
                Combatant who = target != null ? target : source;
                if (who != null) {
                    Look look = looks.get(who);
                    look.buff = 30;
                    look.buffColour = e.element() == Element.NONE ? 0xFFFFFFFF : e.element().color;
                }
                game.audio.sfx(switch (e.element()) {
                    case FIRE -> Audio.SFX_FIRE;
                    case WATER -> Audio.SFX_BUBBLE;
                    case ELEC -> Audio.SFX_LIGHTNING;
                    default -> Audio.SFX_SPRING;
                });
            }
            case BattleEvent.CHARGE -> {
                if (target != null) popup(target, "Charge!", Element.WATER.color);
                game.audio.sfx(Audio.SFX_SPINDASH);
            }
            case BattleEvent.SUMMON -> {
                looks.put(target, new Look());
                place(target);
                game.audio.sfx(Audio.SFX_SPRING);
            }
            case BattleEvent.STATUS -> {
                Combatant who = target != null ? target : source;
                if (who != null && looks.containsKey(who)) {
                    Look look = looks.get(who);
                    look.buff = 24;
                    look.buffColour = e.element() == Element.NONE ? 0xFFFFFFFF : e.element().color;
                    String tag = switch (e.element()) {
                        case FIRE -> who.burn > 0 ? "Burn" : null;
                        case WATER -> who.soak > 0 ? "Soaked" : null;
                        case ELEC -> who.stunned || e.text().contains("stunned") ? "Stun" : null;
                        default -> null;
                    };
                    if (tag != null) popup(who, tag, e.element().color);
                }
                game.audio.sfx(switch (e.element()) {
                    case FIRE -> Audio.SFX_FIRE;
                    case WATER -> Audio.SFX_BUBBLE;
                    case ELEC -> Audio.SFX_LIGHTNING;
                    default -> Audio.SFX_CURSOR;
                });
            }
            case BattleEvent.SUPER -> {
                superFlash = 40;
                shake = 20;
                game.audio.sfx(Audio.SFX_SUPER);
            }
            default -> { }
        }
    }

    /** The skill or item named in a "who uses X!" line, for the command panel while it plays. */
    private static String actionName(String line) {
        int at = line.indexOf(" uses ");
        int skip = 6;
        if (at < 0) { at = line.indexOf(" use "); skip = 5; }
        if (at < 0) return "";
        String rest = line.substring(at + skip);
        int end = rest.indexOf('!');
        rest = end >= 0 ? rest.substring(0, end) : rest;
        return rest.startsWith("a ") ? rest.substring(2) : rest;
    }

    private void popup(Combatant c, String text, int colour) {
        popups.add(new Popup(screenX(c), floorY(c) - (c.isHero() ? 44 : 50), text, colour, 0));
    }

    private void proceed(Game game) {
        switch (battle.phase()) {
            case CHOOSE -> {
                mode = Mode.COMMAND;
                command = 0;
                Combatant actor = battle.actor();
                message = Battle.possessive(actor.name) + " turn." + (actor.superForm ? " (Super: -" + Battle.SUPER_DRAIN + " rings a turn)" : "");
            }
            case RESOLVE -> {
                battle.advance();
                load(game);
            }
            case VICTORY -> {
                mode = Mode.RESULTS;
                resultsAge = 0;
                tallyXp = battle.xpReward();
                tallyRings = battle.ringReward();
                tallyTotal = 0;
                tallied = false;
                game.audio.music("s3k", Audio.MUS_VICTORY);
            }
            case FLED -> {
                mode = Mode.DONE;
                field.afterBattle(game, spot, false);
            }
            case DEFEAT -> {
                mode = Mode.DONE;
                game.go(new GameOverScreen(game));
            }
            default -> { }
        }
    }

    private void submit(Game game, Command command) {
        try {
            battle.submit(command);
        } catch (IllegalArgumentException invalid) {
            game.audio.sfx(Audio.SFX_ERROR);
            message = invalid.getMessage();
            mode = Mode.COMMAND;
            return;
        }
        game.audio.sfx(Audio.SFX_REGISTER);
        load(game);
    }

    // ------------------------------------------------------------------ menus

    private List<String> commands() {
        List<String> out = new ArrayList<>(List.of("Attack", "Skills", "Items", "Guard", "Flee"));
        if (battle.canTransform()) out.add(2, "Super!");
        return out;
    }

    @Override
    public String probe() {
        StringBuilder out = new StringBuilder(mode.name());
        if (mode == Mode.COMMAND || mode == Mode.SKILL) {
            out.append(" actor=").append(battle.actor().name).append(" commands=").append(String.join("|", commands()));
            out.append(" skills=");
            List<Skill> skills = battle.availableSkills();
            for (int i = 0; i < skills.size(); i++) out.append(i == 0 ? "" : "|").append(skills.get(i).name());
            out.append(" command=").append(command).append(" skill=").append(skillIndex);
        }
        if (mode == Mode.TARGET_FOE) out.append(" foe=").append(foeIndex);
        if (mode == Mode.RESULTS && resultsAge > TALLY_DELAY + 30 && tallied) out.append(" ready");
        return out.toString();
    }

    private void commandInput(Game game) {
        List<String> commands = commands();
        if (game.controls.up() || game.controls.left()) {
            command = (command + commands.size() - 1) % commands.size();
            game.audio.sfx(Audio.SFX_CURSOR);
        }
        if (game.controls.down() || game.controls.right()) {
            command = (command + 1) % commands.size();
            game.audio.sfx(Audio.SFX_CURSOR);
        }
        if (!game.controls.accept()) return;
        switch (commands.get(command)) {
            case "Attack" -> {
                pendingAttack = true;
                pendingSkill = null;
                pendingItem = null;
                startFoeTarget();
            }
            case "Skills" -> {
                if (battle.availableSkills().isEmpty()) {
                    game.audio.sfx(Audio.SFX_ERROR);
                } else {
                    mode = Mode.SKILL;
                    skillIndex = Math.min(skillIndex, battle.availableSkills().size() - 1);
                }
            }
            case "Super!" -> submit(game, Command.transform());
            case "Items" -> {
                if (items(game).isEmpty()) {
                    game.audio.sfx(Audio.SFX_ERROR);
                    message = "The bag is empty.";
                } else {
                    mode = Mode.ITEM;
                    itemIndex = Math.min(itemIndex, items(game).size() - 1);
                }
            }
            case "Guard" -> submit(game, Command.guard());
            default -> {
                if (!battle.canFlee()) {
                    game.audio.sfx(Audio.SFX_ERROR);
                    message = "You can't run from this fight!";
                } else {
                    submit(game, Command.flee());
                }
            }
        }
    }

    private void startFoeTarget() {
        mode = Mode.TARGET_FOE;
        List<Combatant> foes = battle.livingFoes();
        foeIndex = Math.max(0, Math.min(foeIndex, foes.size() - 1));
    }

    private void skillInput(Game game) {
        List<Skill> skills = battle.availableSkills();
        if (game.controls.up()) skillIndex = (skillIndex + skills.size() - 1) % skills.size();
        if (game.controls.down()) skillIndex = (skillIndex + 1) % skills.size();
        if (game.controls.back()) {
            mode = Mode.COMMAND;
            return;
        }
        if (!game.controls.accept()) return;
        Skill skill = skills.get(skillIndex);
        String reason = battle.unusableReason(skill);
        if (reason != null) {
            game.audio.sfx(Audio.SFX_ERROR);
            message = reason + ".";
            return;
        }
        pendingSkill = skill;
        pendingItem = null;
        pendingAttack = false;
        choose(game, skill.target);
    }

    private List<Item> items(Game game) {
        List<Item> out = new ArrayList<>();
        for (Item item : Item.values()) if (game.progress.count(item) > 0) out.add(item);
        return out;
    }

    private void itemInput(Game game) {
        List<Item> items = items(game);
        if (items.isEmpty()) {
            mode = Mode.COMMAND;
            return;
        }
        if (game.controls.up()) itemIndex = (itemIndex + items.size() - 1) % items.size();
        if (game.controls.down()) itemIndex = (itemIndex + 1) % items.size();
        if (game.controls.back()) {
            mode = Mode.COMMAND;
            return;
        }
        if (!game.controls.accept()) return;
        Item item = items.get(itemIndex);
        if (item.target == Kinds.FALLEN_ALLY && battle.fallen().isEmpty()) {
            game.audio.sfx(Audio.SFX_ERROR);
            message = "Nobody needs reviving.";
            return;
        }
        pendingItem = item;
        pendingSkill = null;
        pendingAttack = false;
        choose(game, item.target);
    }

    private void choose(Game game, int target) {
        switch (target) {
            case Kinds.ENEMY -> startFoeTarget();
            case Kinds.ALLY, Kinds.FALLEN_ALLY -> {
                mode = Mode.TARGET_ALLY;
                allyIndex = 0;
            }
            case Kinds.SELF -> fire(game, battle.actor());
            default -> fire(game, null);
        }
    }

    private List<Combatant> allyChoices() {
        int target = pendingSkill != null ? pendingSkill.target : pendingItem != null ? pendingItem.target : Kinds.ALLY;
        return target == Kinds.FALLEN_ALLY ? battle.fallen() : battle.livingParty();
    }

    private void foeInput(Game game) {
        List<Combatant> foes = battle.livingFoes();
        if (foes.isEmpty()) {
            mode = Mode.COMMAND;
            return;
        }
        if (game.controls.left() || game.controls.up()) {
            foeIndex = (foeIndex + foes.size() - 1) % foes.size();
            game.audio.sfx(Audio.SFX_CURSOR);
        }
        if (game.controls.right() || game.controls.down()) {
            foeIndex = (foeIndex + 1) % foes.size();
            game.audio.sfx(Audio.SFX_CURSOR);
        }
        Combatant foe = foes.get(foeIndex);
        message = foe.name + (foe.scanned ? "  HP " + foe.hp + "/" + foe.maxHp
                + (foe.weakness() != Element.NONE ? "  Weak: " + foe.weakness().label : "") : "")
                + (foe.stance ? foe.kind.signature == Kinds.SIG_COUNTER ? "  (spiked)" : "  (barrier)" : "")
                + (foe.fuse > 0 ? "  Fuse " + foe.fuse : "");
        if (game.controls.back()) {
            mode = pendingSkill != null ? Mode.SKILL : Mode.COMMAND;
            return;
        }
        if (game.controls.accept()) fire(game, foe);
    }

    private void allyInput(Game game) {
        List<Combatant> allies = allyChoices();
        if (allies.isEmpty()) {
            mode = Mode.COMMAND;
            return;
        }
        allyIndex = Math.min(allyIndex, allies.size() - 1);
        if (game.controls.left() || game.controls.up()) allyIndex = (allyIndex + allies.size() - 1) % allies.size();
        if (game.controls.right() || game.controls.down()) allyIndex = (allyIndex + 1) % allies.size();
        Combatant ally = allies.get(allyIndex);
        message = ally.name + "  HP " + ally.hp + "/" + ally.maxHp + "  EP " + ally.ep + "/" + ally.maxEp;
        if (game.controls.back()) {
            mode = pendingSkill != null ? Mode.SKILL : Mode.ITEM;
            return;
        }
        if (game.controls.accept()) fire(game, ally);
    }

    private void fire(Game game, Combatant target) {
        techMask = !pendingAttack && pendingSkill != null && pendingSkill.isTech() ? pendingSkill.members : 0;
        if (pendingAttack) submit(game, Command.attack(target));
        else if (pendingSkill != null) submit(game, Command.skill(pendingSkill, target));
        else if (pendingItem != null) submit(game, Command.item(pendingItem, target));
    }

    /**
     * The bonuses count into the total ten a frame each, with the tally tick every fourth frame
     * and the register when they run out, as Obj_LevelResults does (sonic3k.asm:62679-62710).
     */
    private void results(Game game) {
        resultsAge++;
        if (!tallied && resultsAge > TALLY_DELAY) {
            int step = 0;
            if (tallyXp > 0) { int d = Math.min(10, tallyXp); tallyXp -= d; step += d; }
            if (tallyRings > 0) { int d = Math.min(10, tallyRings); tallyRings -= d; step += d; }
            tallyTotal += step;
            if (step == 0) {
                tallied = true;
                resultsAge = TALLY_DELAY;
                game.audio.sfx(Audio.SFX_REGISTER);
            } else if (resultsAge % 4 == 0) {
                game.audio.sfx(Audio.SFX_SWITCH);
            }
            return;
        }
        if (!tallied) return;
        if (resultsAge > TALLY_DELAY + 30 && (game.controls.accept() || game.controls.back())) {
            mode = Mode.DONE;
            field.afterBattle(game, spot, true, this);
        }
    }

    /** Debug and test hook: win at once. */
    public void forceVictory(Game game) {
        battle.forceVictory();
        queue.clear();
        eventIndex = 0;
        mode = Mode.ANIMATE;
        for (Look look : looks.values()) look.out = 0;
    }

    // ------------------------------------------------------------------ drawing

    @Override
    public void draw(Game game, SceneCanvas c) {
        int w = c.width();
        int h = c.height();
        if (arena != null) arena.draw(c, ticks, shakeX());
        else field.drawBattleground(game, c);
        // Everyone shares one depth order: lower feet are nearer the camera.
        List<Combatant> order = new ArrayList<>();
        for (Combatant foe : battle.foes) if (looks.containsKey(foe)) order.add(foe);
        order.addAll(battle.party);
        order.sort((a, b) -> Integer.compare(floorY(a), floorY(b)));
        for (Combatant fighter : order) {
            if (fighter.isHero()) drawHero(game, c, fighter);
            else drawFoe(game, c, fighter);
        }
        for (Popup p : popups) {
            int y = (int) (p.y() - Math.min(16, p.age() * 0.8));
            int alpha = p.age() < 36 ? 255 : Math.max(0, 255 - (p.age() - 36) * 18);
            int colour = alpha << 24 | (p.colour() & 0xFFFFFF);
            String number = p.text().startsWith("+") ? p.text().substring(1) : p.text();
            if (game.lettering.digitsReady() && !number.isEmpty() && number.chars().allMatch(Character::isDigit)) {
                // Numbers pop in the HUD's own counter digits; heals and big hits recolour the face.
                int body = p.colour() == 0xFFFFFFFF ? 0 : p.colour();
                int dw = game.lettering.digitsWidth(number);
                int bounce = p.age() < 6 ? (6 - p.age()) : 0;
                game.lettering.digits(c, number, (int) p.x() - dw / 2, y - 6 - bounce, body, alpha);
                continue;
            }
            if (game.lettering.menuReady()) {
                if (alpha < 96) continue;
                int tw = game.lettering.textWidth(p.text());
                game.lettering.text(c, p.text(), (int) p.x() - tw / 2, y, popupInk(p.colour()));
                continue;
            }
            int tw = game.font.width(p.text()) * 2;
            game.font.draw(c, p.text(), (int) p.x() - tw / 2 + 1, y + 1, alpha << 24, 2);
            game.font.draw(c, p.text(), (int) p.x() - tw / 2, y, colour, 2);
        }
        // The transformation flashes once, then leaves Super Sonic in plain view for the rest of it.
        if (superFlash > 28) c.fill(0, 0, w, h, Math.min(0xC0, (superFlash - 28) * 16) << 24 | 0xFFFFFF);
        if (flash > 0) c.fill(0, 0, w, h, (flash * 20) << 24 | 0xFFFFFF);
        // Message and turn order.
        if (game.screen() != this || intro != null) return;
        if (mode == Mode.RESULTS || mode == Mode.DONE) {
            if (mode == Mode.RESULTS) drawResults(game, c, w, h);
            return;
        }
        if (!game.lettering.menuReady()) {
            game.ui.window(c, 4, 4, w - 8, 20);
            game.font.draw(c, message, 10, 9, Ui.TEXT);
            turnStrip(game, c, w);
            panel(game, c, w, h);
            return;
        }
        nativeTop(game, c, w);
        nativePanel(game, c, w, h);
    }

    // ------------------------------------------------------------------ native screen language

    /** The S3K HUD's RINGS counter, top right, in its own letters and digits. */
    private int ringsCounter(Game game, SceneCanvas c, int w) {
        Lettering l = game.lettering;
        if (!l.labelsReady() || !l.digitsReady()) return w;
        String count = String.valueOf(game.progress.rings());
        int dw = l.digitsWidth(count);
        int x = w - 8 - dw;
        l.digits(c, count, x, 6, 0, 255);
        int lw = l.labelsWidth("RINGS");
        l.label(c, "RINGS", x - 8 - lw, 6);
        return x - 16 - lw;
    }

    /** Message line and turn order, top left, in the level-select font on plates sized to them. */
    private void nativeTop(Game game, SceneCanvas c, int w) {
        Lettering l = game.lettering;
        int right = ringsCounter(game, c, w);
        String text = mode == Mode.SKILL ? skillHelp() : mode == Mode.ITEM ? itemHelp(game) : message;
        Lettering.Ink ink = mode == Mode.SKILL && battle.unusableReason(battle.availableSkills().get(skillIndex)) != null
                ? Lettering.Ink.RED : Lettering.Ink.WHITE;
        List<String> lines = l.wrap(text, right - 20);
        int textW = 0;
        for (String line : lines) textW = Math.max(textW, l.textWidth(line));
        int plateH = lines.size() * Lettering.MENU_PITCH + 8;
        if (!lines.isEmpty()) {
            l.plate(c, 4, 4, textW + 14, plateH);
            for (int i = 0; i < lines.size(); i++) l.text(c, lines.get(i), 11, 9 + i * Lettering.MENU_PITCH, ink);
        }
        // Turn order: whole names that fit, never cut.
        int y = 4 + plateH + 2;
        List<Combatant> order = battle.turnStrip();
        String round = "ROUND " + Math.max(1, battle.round());
        int x = 11;
        int limit = w - 12;
        List<Object[]> parts = new ArrayList<>();
        parts.add(new Object[] {round, Lettering.Ink.GREY});
        int used = l.textWidth(round);
        for (int i = 0; i < order.size(); i++) {
            Combatant who = order.get(i);
            String name = who.name;
            int nw = l.textWidth(name) + 8;
            if (x + used + nw > limit) break;
            Lettering.Ink ink2 = i == 0 && mode != Mode.ANIMATE ? Lettering.Ink.YELLOW
                    : who.isHero() ? Lettering.Ink.WHITE : Lettering.Ink.RED;
            parts.add(new Object[] {name, ink2});
            used += nw;
        }
        l.plate(c, 4, y, used + 14, Lettering.MENU_PITCH + 8);
        int px = x;
        for (Object[] part : parts) {
            l.text(c, (String) part[0], px, y + 5, (Lettering.Ink) part[1]);
            px += l.textWidth((String) part[0]) + 8;
        }
    }

    private String skillHelp() {
        List<Skill> skills = battle.availableSkills();
        if (skills.isEmpty()) return message;
        Skill skill = skills.get(Math.min(skillIndex, skills.size() - 1));
        String reason = battle.unusableReason(skill);
        return reason == null ? skill.description : reason + ".";
    }

    private String itemHelp(Game game) {
        List<Item> items = items(game);
        return items.isEmpty() ? message : items.get(Math.min(itemIndex, items.size() - 1)).description;
    }

    /** Command row (or the move in play) over the party's rows, in one compact plate along the bottom. */
    private void nativePanel(Game game, SceneCanvas c, int w, int h) {
        Lettering l = game.lettering;
        int rows = battle.party.size() + 1;
        int plateH = rows * Lettering.MENU_PITCH + 8;
        int top = h - plateH - 4;
        // As wide as its widest row: the command row or a party row with its tags.
        int width = 84 + 168;
        for (Combatant hero : battle.party) {
            String tags = tags(hero);
            if (!tags.isEmpty()) width = Math.max(width, 84 + 168 + l.textWidth(tags.toUpperCase(java.util.Locale.ROOT)));
        }
        int commandsWidth = 0;
        for (String label : commands()) commandsWidth += l.textWidth(label.replace("!", "").toUpperCase(java.util.Locale.ROOT)) + 14;
        width = Math.min(w - 8, Math.max(width, commandsWidth + 4) + 8);
        l.plate(c, 4, top, width, plateH);
        boolean choosing = mode == Mode.COMMAND || mode == Mode.SKILL || mode == Mode.ITEM
                || mode == Mode.TARGET_FOE || mode == Mode.TARGET_ALLY;
        int y = top + 5;
        if (choosing && battle.actor() != null) {
            List<String> commands = commands();
            int x = 12;
            for (int i = 0; i < commands.size(); i++) {
                String label = commands.get(i).replace("!", "").toUpperCase(java.util.Locale.ROOT);
                boolean enabled = !commands.get(i).equals("Flee") || battle.canFlee();
                boolean selected = i == command;
                int lw = l.textWidth(label);
                if (selected) l.highlight(c, x - 3, y - 2, lw + 6, Lettering.MENU_PITCH + 1);
                Lettering.Ink ink = !enabled ? Lettering.Ink.GREY
                        : selected && (mode != Mode.COMMAND || ticks / 8 % 4 != 0) ? Lettering.Ink.YELLOW : Lettering.Ink.WHITE;
                l.text(c, label, x, y, ink);
                x += lw + 14;
            }
        } else if (!action.isEmpty() && mode == Mode.ANIMATE) {
            l.text(c, action, 12, y, Lettering.Ink.YELLOW);
        }
        for (int i = 0; i < battle.party.size(); i++) {
            Combatant hero = battle.party.get(i);
            int ry = y + (i + 1) * Lettering.MENU_PITCH;
            boolean acting = battle.actor() == hero && choosing;
            Lettering.Ink name = !hero.alive() ? Lettering.Ink.RED : acting ? Lettering.Ink.YELLOW : Lettering.Ink.WHITE;
            l.text(c, hero.name, 12, ry, name);
            int bx = 84;
            c.fill(bx, ry + 1, 82, 6, 0xFF000000);
            int fill = hero.maxHp <= 0 ? 0 : (int) Math.round(80.0 * Math.max(0, hero.hp) / hero.maxHp);
            int hpColour = hero.hp * 4 <= hero.maxHp ? 0xFFFC2400 : 0xFFFCFCFC;
            c.fill(bx + 1, ry + 2, fill, 4, hpColour);
            String hp = String.valueOf(Math.max(0, hero.hp));
            l.text(c, hp, bx + 112 - l.textWidth(hp), ry, Lettering.Ink.WHITE);
            l.text(c, "EP", bx + 120, ry, Lettering.Ink.YELLOW);
            String ep = String.valueOf(hero.ep);
            l.text(c, ep, bx + 158 - l.textWidth(ep), ry, Lettering.Ink.WHITE);
            String tags = tags(hero).toUpperCase(java.util.Locale.ROOT);
            if (!tags.isEmpty()) l.text(c, tags, bx + 168, ry, Lettering.Ink.YELLOW);
        }
        if (mode == Mode.SKILL) nativeList(game, c, top, skillLabels(), skillCosts(), skillEnabled(), skillIndex);
        if (mode == Mode.ITEM) {
            List<Item> items = items(game);
            if (!items.isEmpty()) {
                List<String> labels = new ArrayList<>();
                List<String> counts = new ArrayList<>();
                for (Item item : items) {
                    labels.add(item.label);
                    counts.add("X" + game.progress.count(item));
                }
                nativeList(game, c, top, labels, counts, null, Math.min(itemIndex, items.size() - 1));
            }
        }
    }

    private List<String> skillLabels() {
        List<String> out = new ArrayList<>();
        for (Skill skill : battle.availableSkills()) out.add(skill.label);
        return out;
    }

    private List<String> skillCosts() {
        List<String> out = new ArrayList<>();
        for (Skill skill : battle.availableSkills()) {
            out.add(skill.ep + "EP" + (skill.isTech() ? "X" + Integer.bitCount(skill.members) : ""));
        }
        return out;
    }

    private List<Boolean> skillEnabled() {
        List<Boolean> out = new ArrayList<>();
        for (Skill skill : battle.availableSkills()) out.add(battle.unusableReason(skill) == null);
        return out;
    }

    /** A level-select style list standing on the bottom plate: the chosen row lit in yellow. */
    private void nativeList(Game game, SceneCanvas c, int bottom, List<String> labels, List<String> right,
            List<Boolean> enabled, int selected) {
        Lettering l = game.lettering;
        int rows = Math.min(8, labels.size());
        int first = Math.max(0, Math.min(selected - rows / 2, labels.size() - rows));
        int width = 0;
        for (int i = 0; i < labels.size(); i++) {
            width = Math.max(width, l.textWidth(labels.get(i)) + 16 + (right == null ? 0 : l.textWidth(right.get(i))));
        }
        int plateH = rows * Lettering.MENU_PITCH + 8;
        int y = bottom - plateH - 2;
        l.plate(c, 4, y, width + 18, plateH);
        for (int r = 0; r < rows; r++) {
            int i = first + r;
            int ry = y + 5 + r * Lettering.MENU_PITCH;
            boolean on = i == selected;
            boolean ok = enabled == null || enabled.get(i);
            if (on) l.highlight(c, 7, ry - 2, width + 12, Lettering.MENU_PITCH + 1);
            Lettering.Ink ink = !ok ? Lettering.Ink.GREY : on ? Lettering.Ink.YELLOW : Lettering.Ink.WHITE;
            l.text(c, labels.get(i), 12, ry, ink);
            if (right != null) l.text(c, right.get(i), 12 + width - l.textWidth(right.get(i)), ry, ink);
        }
    }

    private static Lettering.Ink popupInk(int colour) {
        if (colour == Ui.BAD) return Lettering.Ink.RED;
        if (colour == Ui.GOLD) return Lettering.Ink.YELLOW;
        return Lettering.Ink.WHITE;
    }

    private void turnStrip(Game game, SceneCanvas c, int w) {
        List<Combatant> order = battle.turnStrip();
        c.fill(4, 26, w - 8, 12, 0xA0000018);
        int x = 8;
        game.font.shadowed(c, "Round " + Math.max(1, battle.round()), x, 28, Ui.DIM);
        x += 52;
        for (int i = 0; i < order.size() && x < w - 40; i++) {
            Combatant who = order.get(i);
            String label = who.name.length() > 9 ? who.name.substring(0, 9) : who.name;
            int colour = who.isHero() ? 0xFF80C0FF : 0xFFFF9080;
            if (i == 0 && mode != Mode.ANIMATE) colour = Ui.GOLD;
            game.font.shadowed(c, label, x, 28, colour);
            x += game.font.width(label) + 4;
            if (i < order.size() - 1) {
                game.font.shadowed(c, ">", x, 28, Ui.DIM);
                x += 8;
            }
        }
    }

    private void drawHero(Game game, SceneCanvas c, Combatant hero) {
        Look look = looks.get(hero);
        double x = screenX(hero);
        int feet = floorY(hero);
        int pose = ticks < 24 ? Heroes.WALK : Heroes.IDLE;
        if (!hero.alive()) pose = Heroes.DOWN;
        else if (look.hurt > 0) pose = Heroes.HURT;
        // Super Sonic charges upright, so the golden form stays readable through a tech.
        else if (look.out > 0.1) pose = hero.hero.id == HeroId.TAILS || hero.superForm ? Heroes.RUN : Heroes.ROLL;
        SceneDraw style = SceneDraw.plain();
        if (look.flash > 0 && look.flash % 4 < 2) style = style.withFlash(0xC0FFFFFF);
        if (hero.guarding && hero.alive()) style = style.withTint(0xFFB0C8FF);
        String g = game.heroes.gameFor(field.zone().game, hero.hero.id);
        int superEntry = hero.superForm ? 6 + (int) (ticks / 7 % 3) : -1;
        game.heroes.draw(c, g, hero.hero.id, pose, x, feet, false, ticks, style, superEntry);
        if (hero.shield != null && hero.alive()) ring(c, x, feet - 18, 18, hero.shield.color, ticks);
        statusMarks(game, c, hero, x, feet - 66);
        if (hero.charge != null && hero.charge.alive() && hero.alive()) {
            // The planted depth charge sits at the hero's feet, blinking.
            SceneSpriteSet charge = game.art.sprites("s3k:hcz_end_boss");
            if (charge != null && charge.frameCount() > 6) c.draw(charge.frame(6), (float) x + 14, feet - 4,
                    ticks / 6 % 2 == 0 ? SceneDraw.plain() : SceneDraw.plain().withFlash(0xA0FF4040));
        }
        if (hero.invincible > 0 && hero.alive()) sparkles(c, x, feet - 18, ticks);
        if (look.buff > 0) ring(c, x, feet - 18, 22 + (30 - look.buff) / 2, look.buffColour, ticks);
        if (battle.actor() == hero && (mode != Mode.ANIMATE) && mode != Mode.RESULTS) {
            game.ui.pointer(c, (int) x, feet - 52, ticks);
        }
        if (mode == Mode.TARGET_ALLY) {
            List<Combatant> allies = allyChoices();
            if (!allies.isEmpty() && allies.get(Math.min(allyIndex, allies.size() - 1)) == hero) {
                game.ui.pointer(c, (int) x, feet - 52, ticks);
            }
        }
    }

    private void drawFoe(Game game, SceneCanvas c, Combatant foe) {
        Look look = looks.get(foe);
        int fade = foe.kind.boss ? 70 : 30;
        boolean standing = foe.kind == EnemyKind.KNUCKLES_RIVAL;
        if (!foe.alive() && !standing && (look.dying < 0 || look.dying > fade + 10)) return;
        double x = screenX(foe);
        int feet = floorY(foe);
        SceneDraw style = SceneDraw.plain();
        if (look.flash > 0 && look.flash % 4 < 2) style = style.withFlash(0xD0FFFFFF);
        else if (foe.charging) style = style.withFlash(((int) (100 + 80 * Math.sin(ticks / 4.0)) << 24) | 0xFF3030);
        else if (foe.defDown > 0) style = style.withTint(0xFFD0A0FF);
        if (field.zone().tier == 9 && !foe.kind.boss) style = style.withTint(0xFFE0B0FF);
        if (spot.kind == Field.Kind.ECHO && foe.summoner == null) style = style.withTint(0xFFC8A0FF);
        if (look.dying >= 0) style = foe.kind.boss && look.dying < fade - 16
                ? style.withFlash(look.dying % 4 < 2 ? 0xC0FFFFFF : 0x00FFFFFF)
                : style.withAlpha(Math.max(0, 1f - look.dying / (float) fade));
        c.fill((int) x - 12, feet - 2, 24, 4, 0x50000000);
        int height = game.enemies.draw(c, foe.kind, x, feet, ticks, style);
        if (look.dying >= 0 && look.dying < fade) {
            SceneSpriteSet boom = game.art.sprites("s3k:explosion");
            if (boom != null && foe.kind.boss) {
                // A boss goes down in a chain of blasts across its body, as the stock bosses do.
                for (int k = 0; k < 3; k++) {
                    int age = (look.dying + k * 5) % 15;
                    int burst = (look.dying + k * 5) / 15 * 3 + k;
                    double ox = ((burst * 37) % 9 - 4) * Math.max(8, height / 3) / 4.0;
                    double oy = ((burst * 53) % 7) * Math.max(8, height) / 7.0;
                    c.draw(boom.frame(Math.min(boom.frameCount() - 1, age / 3)), (float) (x + ox), (float) (feet - oy),
                            SceneDraw.plain());
                }
            } else if (boom != null) {
                c.draw(boom.frame(Math.min(boom.frameCount() - 1, look.dying / 6)), (float) x,
                        feet - height / 2f, SceneDraw.plain());
            }
        }
        if (foe.alive()) {
            int bw = Math.max(24, Math.min(60, foe.kind.boss ? 60 : 30));
            game.ui.bar(c, (int) x - bw / 2, feet + 3, bw, 3, foe.hp, foe.maxHp, Ui.BAD);
            if (foe.stance) {
                boolean spikes = foe.kind.signature == Kinds.SIG_COUNTER;
                ring(c, x, feet - height / 2.0, Math.max(20, height / 2 + 6), spikes ? 0xFFC0C0D0 : 0xFF80FFFF, ticks);
                if (!spikes) c.fill((int) x - height / 2 - 6, feet - height - 6, height + 12, height + 8, 0x3060E0FF);
            }
            if (foe.fuse > 0) {
                String fuse = String.valueOf(foe.fuse);
                if (game.lettering.menuReady()) {
                    game.lettering.text(c, fuse, (int) x - game.lettering.textWidth(fuse) / 2, feet - height - 12,
                            foe.fuse == 1 && ticks / 6 % 2 == 0 ? Lettering.Ink.RED : Lettering.Ink.YELLOW);
                } else game.font.shadowed(c, fuse, (int) x - game.font.width(fuse) / 2, feet - height - 12,
                        foe.fuse == 1 ? (ticks / 6 % 2 == 0 ? Ui.BAD : Ui.GOLD) : Ui.GOLD);
            }
            statusMarks(game, c, foe, x, feet + 8);
        }
        if (mode == Mode.TARGET_FOE) {
            List<Combatant> foes = battle.livingFoes();
            if (!foes.isEmpty() && foes.get(Math.min(foeIndex, foes.size() - 1)) == foe) {
                game.ui.pointer(c, (int) x, feet - height - 12, ticks);
            }
        }
    }

    /** Small coloured status tags (B burn, S soaked, ! stun, H held) above or below a fighter. */
    private void statusMarks(Game game, SceneCanvas c, Combatant who, double x, int y) {
        if (!who.alive()) return;
        List<String> marks = new ArrayList<>();
        List<Integer> colours = new ArrayList<>();
        if (who.burn > 0) { marks.add("Burn"); colours.add(Element.FIRE.color); }
        if (who.soak > 0) { marks.add("Wet"); colours.add(Element.WATER.color); }
        if (who.stunned) { marks.add("Stun"); colours.add(Element.ELEC.color); }
        if (who.heldBy != null) { marks.add("Held"); colours.add(Ui.BAD); }
        if (who.empowered) { marks.add(who.kind != null && who.kind.signature == Kinds.SIG_SUPER ? "Gold" : "Rage"); colours.add(Ui.GOLD); }
        if (game.lettering.menuReady()) {
            int total = 0;
            for (String mark : marks) total += game.lettering.textWidth(mark) + 6;
            int px = (int) x - total / 2;
            for (String mark : marks) {
                game.lettering.text(c, mark, px, y, Lettering.Ink.YELLOW);
                px += game.lettering.textWidth(mark) + 6;
            }
            return;
        }
        int total = 0;
        for (String mark : marks) total += game.font.width(mark) + 4;
        int px = (int) x - total / 2;
        for (int i = 0; i < marks.size(); i++) {
            game.font.shadowed(c, marks.get(i), px, y, colours.get(i));
            px += game.font.width(marks.get(i)) + 4;
        }
    }

    private static void ring(SceneCanvas c, double x, double y, int radius, int colour, long ticks) {
        for (int i = 0; i < 12; i++) {
            double a = i * Math.PI / 6 + ticks * 0.08;
            int px = (int) Math.round(x + Math.cos(a) * radius);
            int py = (int) Math.round(y + Math.sin(a) * radius);
            c.fill(px - 1, py - 1, 3, 3, (0xA0 << 24) | (colour & 0xFFFFFF));
        }
    }

    private static void sparkles(SceneCanvas c, double x, double y, long ticks) {
        for (int i = 0; i < 4; i++) {
            double a = i * Math.PI / 2 + ticks * 0.2;
            c.fill((int) (x + Math.cos(a) * 16), (int) (y + Math.sin(a) * 22), 2, 2, 0xFFFFFFFF);
        }
    }

    private void panel(Game game, SceneCanvas c, int w, int h) {
        int top = h - 62;
        game.ui.window(c, 4, top, 128, 58);
        boolean choosing = mode == Mode.COMMAND || mode == Mode.SKILL || mode == Mode.ITEM
                || mode == Mode.TARGET_FOE || mode == Mode.TARGET_ALLY;
        if (choosing && battle.actor() != null) {
            List<String> commands = commands();
            List<Boolean> enabled = new ArrayList<>();
            for (String label : commands) enabled.add(!label.equals("Flee") || battle.canFlee());
            game.ui.list(c, 10, top + 4, 116, 5, commands, enabled, command, null, mode == Mode.COMMAND ? ticks : 0);
        } else {
            if (!action.isEmpty() && mode == Mode.ANIMATE) game.ui.paragraph(c, action, 12, top + 6, 112, Ui.GOLD, 1);
        }
        // Party status.
        int px = 136;
        game.ui.window(c, px, top, w - px - 4, 58);
        for (int i = 0; i < battle.party.size(); i++) {
            Combatant hero = battle.party.get(i);
            int y = top + 5 + i * 17;
            boolean acting = battle.actor() == hero && choosing;
            if (acting) c.fill(px + 3, y - 2, w - px - 10, 16, 0x603060C0);
            game.font.draw(c, hero.name, px + 8, y, hero.alive() ? (acting ? Ui.GOLD : Ui.TEXT) : Ui.BAD);
            game.ui.bar(c, px + 62, y + 2, 70, 4, hero.hp, hero.maxHp, 0);
            game.font.draw(c, hero.hp + "/" + hero.maxHp, px + 136, y, Ui.TEXT);
            game.ui.bar(c, px + 62, y + 8, 70, 2, hero.ep, hero.maxEp, Ui.EP);
            game.font.draw(c, hero.ep + "EP", px + 196, y, Ui.EP);
            String tags = tags(hero);
            if (!tags.isEmpty()) game.font.draw(c, tags, px + 62, y + 9 - 1 + 1, Ui.DIM);
        }
        if (mode == Mode.SKILL) drawSkills(game, c, w, top);
        if (mode == Mode.ITEM) drawItems(game, c, w, top);
        String rings = "~ " + game.progress.rings();
        game.font.shadowed(c, rings, w - 8 - game.font.width(rings), 28, Ui.GOLD);
    }

    private static String tags(Combatant hero) {
        StringBuilder out = new StringBuilder();
        if (hero.superForm) out.append("SUPER ");
        if (hero.haste > 0) out.append("Fast ");
        if (hero.shield != null) out.append(hero.shield.label).append(" ");
        if (hero.taunt > 0) out.append("Guardian ");
        if (hero.defDown > 0) out.append("DEF- ");
        return out.toString().trim();
    }

    private void drawSkills(Game game, SceneCanvas c, int w, int top) {
        List<Skill> skills = battle.availableSkills();
        List<String> labels = new ArrayList<>();
        List<String> costs = new ArrayList<>();
        List<Boolean> enabled = new ArrayList<>();
        for (Skill skill : skills) {
            labels.add(skill.label);
            costs.add(skill.ep + "EP" + (skill.isTech() ? "x" + Integer.bitCount(skill.members) : ""));
            enabled.add(battle.unusableReason(skill) == null);
        }
        int rows = Math.min(7, skills.size());
        int height = rows * Font.LINE + 10;
        int y = top - height - 26;
        game.ui.window(c, 4, y, 190, height);
        game.ui.list(c, 10, y + 5, 178, rows, labels, enabled, skillIndex, costs, ticks);
        Skill skill = skills.get(skillIndex);
        String reason = battle.unusableReason(skill);
        game.ui.window(c, 4, top - 24, w - 8, 22);
        game.font.draw(c, reason == null ? skill.description : reason + ".", 10, top - 18, reason == null ? Ui.TEXT : Ui.BAD);
    }

    private void drawItems(Game game, SceneCanvas c, int w, int top) {
        List<Item> items = items(game);
        if (items.isEmpty()) return;
        List<String> labels = new ArrayList<>();
        List<String> counts = new ArrayList<>();
        for (Item item : items) {
            labels.add(item.label);
            counts.add("x" + game.progress.count(item));
        }
        int rows = Math.min(7, items.size());
        int height = rows * Font.LINE + 10;
        int y = top - height - 26;
        game.ui.window(c, 4, y, 170, height);
        game.ui.list(c, 10, y + 5, 158, rows, labels, null, Math.min(itemIndex, items.size() - 1), counts, ticks);
        game.ui.window(c, 4, top - 24, w - 8, 22);
        game.font.draw(c, items.get(Math.min(itemIndex, items.size() - 1)).description, 10, top - 18, Ui.TEXT);
    }

    private static final int TALLY_DELAY = 40;

    /** The heading the results screen slides in: the boss's name, or plain victory. */
    private String resultsHeading() {
        for (Combatant foe : battle.foes) if (foe.kind.boss && foe.summoner == null) return foe.name.toUpperCase(java.util.Locale.ROOT);
        return "VICTORY";
    }

    /**
     * Results drawn over the arena like the stock act results: no window, the heading sliding in
     * from the right, then the bonus rows counting into the total.
     */
    private void drawResults(Game game, SceneCanvas c, int w, int h) {
        // A centred block above the fighters' heads, as the act-clear tally stands clear of the player.
        int slide = Math.max(0, 24 - resultsAge) * 16;
        String heading = resultsHeading();
        String sub = heading.equals("VICTORY") ? "" : "DEFEATED";
        game.results.heading(c, heading, sub, w / 2 + slide, 10);
        int rowsSlide = Math.max(0, 30 - resultsAge) * 16;
        int top = sub.isEmpty() ? 42 : 64;
        int left = w / 2 - Results.rowWidth() / 2 + rowsSlide;
        game.results.row(c, "EXP BONUS", tallyXp, left, top);
        game.results.row(c, "RING BONUS", tallyRings, left, top + 16);
        game.results.row(c, "TOTAL", tallyTotal, left, top + 36);
        if (!tallied) return;
        List<String> lines = new ArrayList<>();
        for (Item item : battle.drops()) lines.add("Found a " + item.label + "!");
        lines.addAll(battle.levelUps());
        if (lines.isEmpty()) return;
        int y = top + 58;
        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i);
            if (game.lettering.menuReady()) {
                game.lettering.text(c, line, w / 2 - game.lettering.textWidth(line) / 2, y + i * Lettering.MENU_PITCH,
                        line.contains("level") ? Lettering.Ink.YELLOW : Lettering.Ink.WHITE);
            } else {
                game.font.shadowed(c, line, w / 2 - game.font.width(line) / 2, y + i * Font.LINE,
                        line.contains("level") ? Ui.GOOD : Ui.TEXT);
            }
        }
    }
}
