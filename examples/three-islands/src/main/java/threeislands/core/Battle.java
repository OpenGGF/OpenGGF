package threeislands.core;

import com.openggf.mods.ModMessages;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.List;
import java.util.Map;

/**
 * A fully turn-based ("full wait") battle. Each round every living fighter is queued by speed;
 * the battle stops on each hero's turn until a {@link Command} is submitted, and nothing else
 * moves while it waits. Enemies act immediately when their turn comes. Every action appends
 * {@link BattleEvent}s that the view animates before calling {@link #advance()} again.
 */
public final class Battle {
    public enum Phase { CHOOSE, RESOLVE, VICTORY, DEFEAT, FLED }

    /** Structured level-up record so the view can render it in any language without parsing text. */
    public record LevelUp(HeroId hero, int level, List<Skill> learned) {
        public LevelUp { learned = List.copyOf(learned); }
    }

    public static final int SUPER_RING_COST = 50;
    public static final int SUPER_DRAIN = 10;

    private final Progress progress;
    private final Rng rng;
    private final ModMessages messages;
    public final List<Combatant> party = new ArrayList<>();
    public final List<Combatant> foes = new ArrayList<>();
    public final boolean bossBattle;
    private final Deque<Combatant> queue = new ArrayDeque<>();
    private final List<BattleEvent> events = new ArrayList<>();
    private Combatant actor;
    private Phase phase = Phase.RESOLVE;
    private int round;
    private int xpReward;
    private int ringReward;
    private final List<Item> drops = new ArrayList<>();
    private final List<String> levelUps = new ArrayList<>();
    private final List<LevelUp> levelUpRecords = new ArrayList<>();
    private final int level;
    /** True while a dual or triple tech's blows land: only techs crack a barrier. */
    private boolean techStrike;
    private boolean deferRewards;
    private boolean rewardsClaimed;

    public Battle(Progress progress, List<EnemyKind> kinds, int level) {
        this(progress, kinds, level, 100, null);
    }

    public Battle(Progress progress, List<EnemyKind> kinds, int level, int hpScale) {
        this(progress, kinds, level, hpScale, null);
    }

    public Battle(Progress progress, List<EnemyKind> kinds, int level, int hpScale, ModMessages messages) {
        this.progress = progress;
        this.rng = progress.rng;
        this.messages = messages;
        this.level = level;
        int slot = 0;
        for (Hero hero : progress.party()) party.add(Combatant.hero(hero, slot++));
        boolean boss = false;
        int[] counts = new int[EnemyKind.values().length];
        for (EnemyKind kind : kinds) counts[kind.ordinal()]++;
        int[] seen = new int[EnemyKind.values().length];
        for (int i = 0; i < kinds.size(); i++) {
            EnemyKind kind = kinds.get(i);
            String suffix = counts[kind.ordinal()] > 1 ? String.valueOf((char) ('A' + seen[kind.ordinal()]++)) : "";
            String name = suffix.isEmpty() ? kind.label : kind.label + " " + suffix;
            Combatant foe = Combatant.enemy(kind, level, party.size(), i, name, hpScale, suffix);
            if (kind.signature == Kinds.SIG_FUSE) foe.fuse = 3;
            foes.add(foe);
            boss |= kind.boss;
        }
        bossBattle = boss;
    }

    public Phase phase() { return phase; }
    public Combatant actor() { return actor; }
    public int round() { return round; }
    public List<BattleEvent> events() { return List.copyOf(events); }
    public int xpReward() { return xpReward; }
    public int ringReward() { return ringReward; }
    public List<Item> drops() { return List.copyOf(drops); }
    public List<String> levelUps() { return List.copyOf(levelUps); }
    public List<LevelUp> levelUpRecords() { return List.copyOf(levelUpRecords); }

    private String labelOf(Combatant c) { return c.displayName(messages); }

    private String joinNames(List<Combatant> list) {
        if (list.isEmpty()) return "";
        if (list.size() == 1) return labelOf(list.get(0));
        if (list.size() == 2) {
            return TextRef.of("battle.list.two", Map.of("a", labelOf(list.get(0)), "b", labelOf(list.get(1))),
                    list.get(0).name + " and " + list.get(1).name).format(messages);
        }
        if (list.size() == 3) {
            return TextRef.of("battle.list.three",
                    Map.of("a", labelOf(list.get(0)), "b", labelOf(list.get(1)), "c", labelOf(list.get(2))),
                    list.get(0).name + ", " + list.get(1).name + " and " + list.get(2).name).format(messages);
        }
        StringBuilder names = new StringBuilder();
        for (int i = 0; i < list.size(); i++) {
            if (i > 0) names.append(", ");
            names.append(labelOf(list.get(i)));
        }
        return names.toString();
    }

    /** The fighters still to act this round, in order (for the turn-order strip). */
    public List<Combatant> upcoming() {
        List<Combatant> out = new ArrayList<>();
        for (Combatant c : queue) if (c.alive()) out.add(c);
        return out;
    }

    public boolean canFlee() { return !bossBattle; }

    public int progressCount(Item item) { return progress.count(item); }

    /** Opens the battle: announces the foes and moves to the first turn. */
    public void start() {
        events.clear();
        TextRef ref;
        if (foes.size() == 1) {
            ref = TextRef.of("battle.start.one", Map.of("a", labelOf(foes.get(0))), foes.get(0).name + " attacks!");
        } else if (foes.size() == 2) {
            ref = TextRef.of("battle.start.two", Map.of("a", labelOf(foes.get(0)), "b", labelOf(foes.get(1))),
                    foes.get(0).name + " and " + foes.get(1).name + " attack!");
        } else if (foes.size() == 3) {
            ref = TextRef.of("battle.start.three",
                    Map.of("a", labelOf(foes.get(0)), "b", labelOf(foes.get(1)), "c", labelOf(foes.get(2))),
                    foes.get(0).name + ", " + foes.get(1).name + " and " + foes.get(2).name + " attack!");
        } else {
            String joined = joinNames(foes);
            ref = TextRef.of("battle.start.many", Map.of("foes", joined), joined + " attack!");
        }
        events.add(BattleEvent.message(ref));
        phase = Phase.RESOLVE;
    }

    public void advance() {
        if (phase == Phase.CHOOSE || phase == Phase.VICTORY || phase == Phase.DEFEAT || phase == Phase.FLED) return;
        events.clear();
        if (finished()) return;
        for (int guard = 0; guard < 64; guard++) {
            Combatant next = queue.pollFirst();
            if (next == null) {
                newRound();
                continue;
            }
            if (!next.alive()) continue;
            actor = next;
            next.startTurn();
            if (afflicted(next)) {
                phase = Phase.RESOLVE;
                finished();
                return;
            }
            if (next.isHero()) {
                if (next.superForm && !drainSuper(next)) {
                    phase = Phase.RESOLVE;
                    return;
                }
                Gear gear = next.hero.gear();
                if (gear != null && gear.regen > 0) next.ep = Math.min(next.maxEp, next.ep + gear.regen);
                phase = Phase.CHOOSE;
                return;
            }
            enemyTurn(next);
            phase = Phase.RESOLVE;
            finished();
            return;
        }
        throw new IllegalStateException("No fighter could act");
    }

    private void newRound() {
        round++;
        List<Combatant> all = new ArrayList<>();
        for (Combatant c : party) if (c.alive()) all.add(c);
        for (Combatant c : foes) if (c.alive()) all.add(c);
        List<long[]> keyed = new ArrayList<>();
        for (int i = 0; i < all.size(); i++) keyed.add(new long[] {all.get(i).spd() * 8L + rng.nextInt(24), i});
        // Haste affects initiative only. Consume it once per queue it actually changes.
        for (Combatant c : party) c.consumeHaste();
        for (Combatant c : foes) c.consumeHaste();
        keyed.sort((a, b) -> Long.compare(b[0], a[0]));
        queue.clear();
        for (long[] k : keyed) queue.addLast(all.get((int) k[1]));
        for (Combatant foe : livingFoes()) {
            if (foe.kind.signature != Kinds.SIG_CORE) continue;
            Element exposed = Element.values()[1 + Math.floorMod(round - 1, 3)];
            foe.weakOverride = exposed;
            TextRef ref = TextRef.of("battle.core.shift", Map.of("element", exposed.key()),
                    "The core shifts to a " + (exposed == Element.FIRE ? "red" : exposed == Element.WATER ? "blue" : "yellow")
                            + " glow. (Exposed to " + exposed.label + ")");
            events.add(new BattleEvent(BattleEvent.STATUS, foe, foe, 0, ref, exposed, false));
        }
    }

    private boolean afflicted(Combatant c) {
        boolean burning = c.burn > 0;
        if (burning) c.burn--;
        if (burning && !c.superForm && c.invincible == 0) {
            int amount = Math.max(1, c.maxHp * (c.kind != null && c.kind.boss ? 2 : 6) / 100);
            c.hp = Math.max(0, c.hp - amount);
            TextRef ref = TextRef.of("battle.status.burn_tick",
                    Map.of("target", labelOf(c), "damage", amount),
                    c.name + " is burning! " + amount + " damage.");
            events.add(new BattleEvent(BattleEvent.HIT, null, c, amount, ref, Element.FIRE, false));
            if (!c.alive()) {
                fall(null, c, Element.FIRE);
                return true;
            }
        }
        if (c.stunned) {
            c.stunned = false;
            TextRef ref = TextRef.of("battle.status.stunned_skip", Map.of("target", labelOf(c)),
                    c.name + " is stunned and can't move!");
            events.add(new BattleEvent(BattleEvent.STATUS, c, c, 0, ref, Element.ELEC, false, "", BattleEvent.STATUS_STUN));
            return true;
        }
        if (c.heldBy != null) {
            if (c.heldBy.alive()) {
                TextRef ref = TextRef.of("battle.status.held_skip",
                        Map.of("target", labelOf(c), "holder", labelOf(c.heldBy)),
                        c.name + " struggles in " + possessive(c.heldBy.name) + " grip!");
                events.add(new BattleEvent(BattleEvent.STATUS, c.heldBy, c, 0, ref, Element.NONE, false));
                return true;
            }
            c.heldBy = null;
        }
        return false;
    }

    // ------------------------------------------------------------------ hero commands

    public List<Skill> availableSkills() {
        List<Skill> out = new ArrayList<>();
        if (actor == null || !actor.isHero()) return out;
        for (Skill skill : Skill.values()) if (knows(skill)) out.add(skill);
        return out;
    }

    public boolean knows(Skill skill) {
        if (actor == null || !actor.isHero() || !skill.includes(actor.hero.id)) return false;
        if (!skill.isTech()) return actor.hero.level() >= skill.learnLevel;
        for (HeroId id : HeroId.values()) if (skill.includes(id) && !progress.hasJoined(id)) return false;
        return true;
    }

    /** Null when usable now, otherwise the translatable reason it is not. */
    public TextRef unusableReasonRef(Skill skill) {
        if (!knows(skill)) return TextRef.of("battle.unusable.not_learned", "Not learned.");
        for (Combatant member : members(skill)) {
            if (member == null || !member.alive()) return TextRef.of("battle.unusable.partner_down", "A partner is down.");
            if (member.ep < skill.ep) return TextRef.of("battle.unusable.need_ep",
                    Map.of("hero", labelOf(member), "ep", skill.ep), member.name + " needs " + skill.ep + " EP.");
            if (member != actor && member.heldBy != null) return TextRef.of("battle.unusable.held",
                    Map.of("hero", labelOf(member)), member.name + " is held.");
            if (member != actor && member.stunned) return TextRef.of("battle.unusable.stunned",
                    Map.of("hero", labelOf(member)), member.name + " is stunned.");
            if (member != actor && !queue.contains(member)) return TextRef.of("battle.unusable.already_acted",
                    Map.of("hero", labelOf(member)), member.name + " has already acted.");
        }
        if (skill.target == Kinds.FALLEN_ALLY && fallen().isEmpty()) {
            return TextRef.of("battle.unusable.no_fallen", "Nobody needs reviving.");
        }
        return null;
    }

    /** Null when usable now, otherwise the formatted reason it is not. */
    public String unusableReason(Skill skill) {
        TextRef ref = unusableReasonRef(skill);
        return ref == null ? null : ref.format(messages);
    }

    public boolean canTransform() {
        return actor != null && actor.isHero() && actor.hero.id == HeroId.SONIC && !actor.superForm
                && progress.allEmeralds() && progress.rings() >= SUPER_RING_COST;
    }

    public List<Combatant> livingFoes() {
        List<Combatant> out = new ArrayList<>();
        for (Combatant c : foes) if (c.alive()) out.add(c);
        return out;
    }

    public List<Combatant> livingParty() {
        List<Combatant> out = new ArrayList<>();
        for (Combatant c : party) if (c.alive()) out.add(c);
        return out;
    }

    public List<Combatant> fallen() {
        List<Combatant> out = new ArrayList<>();
        for (Combatant c : party) if (!c.alive()) out.add(c);
        return out;
    }

    public void submit(Command command) {
        if (phase != Phase.CHOOSE || actor == null) throw new IllegalStateException("Not waiting for a command");
        validate(command);
        events.clear();
        Combatant hero = actor;
        switch (command.type()) {
            case Command.ATTACK -> {
                TextRef ref = TextRef.of("battle.hero.attack",
                        Map.of("hero", labelOf(hero), "target", labelOf(command.target())),
                        hero.name + " attacks " + command.target().name + "!");
                events.add(new BattleEvent(BattleEvent.LUNGE, hero, command.target(), 0,
                        ref, heroElement(hero, Element.NONE), false));
                strike(hero, command.target(), 10, heroElement(hero, Element.NONE), hero.hero.id != HeroId.SONIC);
            }
            case Command.SKILL -> useSkill(hero, command.skill(), command.target());
            case Command.ITEM -> useItem(hero, command.item(), command.target());
            case Command.GUARD -> {
                hero.guarding = true;
                TextRef ref = TextRef.of("battle.hero.guard", Map.of("hero", labelOf(hero)),
                        hero.name + " braces for impact.");
                events.add(new BattleEvent(BattleEvent.BUFF, hero, hero, 0, ref, Element.NONE, false));
            }
            case Command.FLEE -> attemptFlee(hero);
            case Command.SUPER -> {
                progress.spendRings(SUPER_DRAIN);
                hero.superForm = true;
                TextRef ref = TextRef.of("battle.hero.super", "The Chaos Emeralds answer! Sonic becomes Super Sonic!");
                events.add(new BattleEvent(BattleEvent.SUPER, hero, hero, 0, ref, Element.NONE, false));
            }
            default -> throw new IllegalArgumentException("Unknown command");
        }
        if (phase == Phase.CHOOSE) phase = Phase.RESOLVE;
        finished();
    }

    private void validate(Command command) {
        switch (command.type()) {
            case Command.ATTACK -> requireFoe(command.target());
            case Command.SKILL -> {
                Skill skill = command.skill();
                if (skill == null) throw new IllegalArgumentException("No skill");
                String reason = unusableReason(skill);
                if (reason != null) throw new IllegalArgumentException(reason);
                requireTarget(skill.target, command.target());
            }
            case Command.ITEM -> {
                Item item = command.item();
                if (item == null || progress.count(item) <= 0) throw new IllegalArgumentException("No such item");
                requireTarget(item.target, command.target());
            }
            case Command.FLEE -> {
                if (!canFlee()) throw new IllegalArgumentException("Cannot flee from a boss");
            }
            case Command.SUPER -> {
                if (!canTransform()) throw new IllegalArgumentException("Cannot transform");
            }
            case Command.GUARD -> { }
            default -> throw new IllegalArgumentException("Unknown command");
        }
    }

    private void requireFoe(Combatant target) {
        if (target == null || target.isHero() || !target.alive()) throw new IllegalArgumentException("Pick a foe");
    }

    private void requireTarget(int kind, Combatant target) {
        switch (kind) {
            case Kinds.ENEMY -> requireFoe(target);
            case Kinds.ALLY -> {
                if (target == null || !target.isHero() || !target.alive()) throw new IllegalArgumentException("Pick an ally");
            }
            case Kinds.FALLEN_ALLY -> {
                if (target == null || !target.isHero() || target.alive()) throw new IllegalArgumentException("Pick a fallen ally");
            }
            default -> { }
        }
    }

    private List<Combatant> members(Skill skill) {
        List<Combatant> out = new ArrayList<>();
        for (HeroId id : HeroId.values()) {
            if (!skill.includes(id)) continue;
            Combatant member = null;
            for (Combatant c : party) if (c.hero.id == id) member = c;
            out.add(member);
        }
        return out;
    }

    private void useSkill(Combatant hero, Skill skill, Combatant target) {
        List<Combatant> members = members(skill);
        for (Combatant member : members) {
            member.ep -= skill.ep;
            if (member != hero) queue.remove(member);
        }
        String who = skill.isTech() ? joinNames(members) : labelOf(hero);
        String skillLabel = skill.label(messages);
        String actionKey = "skill." + skill.key() + ".name";
        Element element = heroElement(hero, skill.element());
        switch (skill.effect) {
            case Kinds.DAMAGE, Kinds.BREAK -> {
                int attack = 0;
                for (Combatant member : members) attack += member.atk();
                int power = skill.power;
                Combatant striker = hero;
                if (skill.isTech()) power = power * attack * 3 / 5 / Math.max(1, hero.atk());
                techStrike = skill.isTech();
                List<Combatant> targets = skill.target == Kinds.ALL_ENEMIES ? livingFoes() : List.of(target);
                TextRef ref = TextRef.of("battle.hero.skill",
                        Map.of("count", members.size(), "who", who, "skill", skillLabel),
                        who + (members.size() > 1 ? " use " : " uses ") + skill.label + "!");
                events.add(new BattleEvent(BattleEvent.LUNGE, hero, skill.target == Kinds.ALL_ENEMIES ? null : target,
                        members.size(), ref, element, false, actionKey, BattleEvent.STATUS_NONE));
                for (Combatant foe : targets) {
                    strike(striker, foe, power, element, false);
                    if (skill.effect == Kinds.BREAK && foe.alive()) {
                        foe.defDown = 3;
                        TextRef dropRef = TextRef.of("battle.def_down", Map.of("target", labelOf(foe)),
                                possessive(foe.name) + " defence drops!");
                        events.add(new BattleEvent(BattleEvent.BUFF, hero, foe, 0, dropRef, Element.NONE, false));
                    }
                }
                techStrike = false;
            }
            case Kinds.HEAL -> {
                TextRef ref = TextRef.of("battle.hero.skill",
                        Map.of("count", 1, "who", who, "skill", skillLabel),
                        who + " uses " + skill.label + "!");
                events.add(new BattleEvent(BattleEvent.MESSAGE, hero, null, 0, ref, Element.NONE, false, actionKey, BattleEvent.STATUS_NONE));
                List<Combatant> targets = skill.target == Kinds.ALL_ALLIES ? livingParty() : List.of(target);
                for (Combatant ally : targets) heal(ally, skill.power + 4 * hero.hero.level());
            }
            case Kinds.REVIVE -> {
                TextRef ref = TextRef.of("battle.hero.skill",
                        Map.of("count", 1, "who", who, "skill", skillLabel),
                        who + " uses " + skill.label + "!");
                events.add(new BattleEvent(BattleEvent.MESSAGE, hero, null, 0, ref, Element.NONE, false, actionKey, BattleEvent.STATUS_NONE));
                revive(target, skill.power);
            }
            case Kinds.HASTE -> {
                for (Combatant ally : livingParty()) ally.haste = Math.max(ally.haste, skill.power);
                TextRef ref = TextRef.of("battle.hero.skill_haste",
                        Map.of("who", who, "skill", skillLabel),
                        who + " uses " + skill.label + "! The party speeds up!");
                events.add(new BattleEvent(BattleEvent.BUFF, hero, null, 0, ref, Element.NONE, false, actionKey, BattleEvent.STATUS_NONE));
            }
            case Kinds.SCAN -> {
                target.scanned = true;
                Element weak = target.weakness();
                String weakLabel = weak == Element.NONE
                        ? TextRef.of("battle.scan.no_weakness", "nothing").format(messages)
                        : weak.label(messages);
                String traitKey = switch (target.kind.signature) {
                    case Kinds.SIG_CORE -> "core";
                    case Kinds.SIG_COUNTER -> "counter";
                    case Kinds.SIG_BARRIER -> "barrier";
                    case Kinds.SIG_FUSE -> "fuse";
                    case Kinds.SIG_GRAB -> "grab";
                    case Kinds.SIG_DEPTH -> "depth";
                    default -> "";
                };
                TextRef ref = traitKey.isEmpty()
                        ? TextRef.of("battle.scan.plain",
                                Map.of("target", labelOf(target), "hp", target.hp, "maxHp", target.maxHp, "weakness", weakLabel),
                                target.name + ": HP " + target.hp + "/" + target.maxHp + ", weak to " + weakLabel + ".")
                        : TextRef.of("battle.scan.with_trait",
                                Map.of("target", labelOf(target), "hp", target.hp, "maxHp", target.maxHp, "weakness", weakLabel, "trait", traitKey),
                                target.name + ": HP " + target.hp + "/" + target.maxHp + ", weak to " + weakLabel + ".");
                events.add(new BattleEvent(BattleEvent.BUFF, hero, target, 0, ref, Element.NONE, false, actionKey, BattleEvent.STATUS_NONE));
            }
            case Kinds.TAUNT -> {
                hero.taunt = skill.power;
                hero.guarding = true;
                TextRef ref = TextRef.of("battle.hero.taunt", "Knuckles plants his feet. \"Come on, hit me!\"");
                events.add(new BattleEvent(BattleEvent.BUFF, hero, hero, 0, ref, Element.NONE, false, actionKey, BattleEvent.STATUS_NONE));
            }
            default -> throw new IllegalStateException("Unhandled skill " + skill);
        }
    }

    private void useItem(Combatant user, Item item, Combatant target) {
        progress.takeItem(item);
        String itemLabel = item.label(messages);
        String actionKey = "item." + item.key() + ".name";
        TextRef useRef = TextRef.of("battle.hero.item",
                Map.of("hero", labelOf(user), "item", itemLabel),
                user.name + " uses a " + item.label + "!");
        switch (item.effect) {
            case Kinds.HEAL -> {
                events.add(new BattleEvent(BattleEvent.MESSAGE, user, null, 0, useRef, Element.NONE, false, actionKey, BattleEvent.STATUS_NONE));
                List<Combatant> targets = item.target == Kinds.ALL_ALLIES ? livingParty() : List.of(target);
                for (Combatant ally : targets) heal(ally, item.amount);
            }
            case Kinds.RESTORE_EP -> {
                int before = target.ep;
                target.ep = Math.min(target.maxEp, target.ep + item.amount);
                events.add(new BattleEvent(BattleEvent.EP, user, target, target.ep - before, useRef, Element.NONE, false, actionKey, BattleEvent.STATUS_NONE));
            }
            case Kinds.HASTE -> {
                for (Combatant ally : livingParty()) ally.haste = Math.max(ally.haste, item.amount);
                TextRef ref = TextRef.of("battle.hero.item_haste",
                        Map.of("hero", labelOf(user), "item", itemLabel),
                        user.name + " uses a " + item.label + "! The party speeds up!");
                events.add(new BattleEvent(BattleEvent.BUFF, user, null, 0, ref, Element.NONE, false, actionKey, BattleEvent.STATUS_NONE));
            }
            case Kinds.SHIELD -> {
                target.shield = Element.values()[item.amount];
                TextRef ref = TextRef.of("battle.hero.shield",
                        Map.of("target", labelOf(target), "item", itemLabel),
                        target.name + " is wrapped in a " + item.label + "!");
                events.add(new BattleEvent(BattleEvent.BUFF, user, target, 0, ref, target.shield, false, actionKey, BattleEvent.STATUS_NONE));
            }
            case Kinds.INVINCIBLE -> {
                target.invincible = item.amount + (target == user ? 1 : 0);
                TextRef ref = TextRef.of("battle.hero.invincible",
                        Map.of("target", labelOf(target)), target.name + " is invincible!");
                events.add(new BattleEvent(BattleEvent.BUFF, user, target, 0, ref, Element.NONE, false, actionKey, BattleEvent.STATUS_NONE));
            }
            case Kinds.REVIVE -> {
                events.add(new BattleEvent(BattleEvent.MESSAGE, user, null, 0, useRef, Element.NONE, false, actionKey, BattleEvent.STATUS_NONE));
                revive(target, item.amount);
            }
            default -> throw new IllegalStateException("Unhandled item " + item);
        }
    }

    private void attemptFlee(Combatant hero) {
        TextRef ref = TextRef.of("battle.hero.flee", "The party gets away!");
        events.add(new BattleEvent(BattleEvent.FLEE, hero, null, 0, ref, Element.NONE, false));
        phase = Phase.FLED;
        writeBack();
    }

    private boolean drainSuper(Combatant sonic) {
        if (progress.rings() >= SUPER_DRAIN) {
            progress.spendRings(SUPER_DRAIN);
            return true;
        }
        sonic.superForm = false;
        TextRef ref = TextRef.of("battle.hero.super_end", "Out of rings! Sonic returns to normal.");
        events.add(new BattleEvent(BattleEvent.SUPER, sonic, sonic, 0, ref, Element.NONE, false));
        return true;
    }

    private Element heroElement(Combatant hero, Element skillElement) {
        if (skillElement != Element.NONE) return skillElement;
        if (hero.shield != null) return hero.shield;
        return hero.ward();
    }

    // ------------------------------------------------------------------ enemy turns

    private void enemyTurn(Combatant enemy) {
        if (livingParty().isEmpty()) return;
        EnemyKind kind = enemy.kind;
        Element element = kind.attackElement();
        if (enemy.fuse > 0 && --enemy.fuse == 0) {
            explode(enemy);
            return;
        }
        if (enemy.charging) {
            enemy.charging = false;
            TextRef ref = TextRef.of("battle.enemy.unleash", Map.of("enemy", labelOf(enemy)),
                    enemy.name + " unleashes its full power!");
            events.add(new BattleEvent(BattleEvent.LUNGE, enemy, null, 2, ref, element, false));
            for (Combatant hero : livingParty()) strike(enemy, hero, 20, element, false);
            return;
        }
        if (!enemy.empowered && enemy.hp * 2 <= enemy.maxHp
                && (kind.signature == Kinds.SIG_ENRAGE || kind.signature == Kinds.SIG_SUPER)) {
            empower(enemy);
            return;
        }
        boolean signatureTurn = enemy.turnsTaken % 4 == 2;
        switch (kind.signature) {
            case Kinds.SIG_DEPTH -> {
                if (detonate(enemy)) return;
                if (signatureTurn) {
                    Combatant target = pickTarget();
                    target.charge = enemy;
                    TextRef ref = TextRef.of("battle.enemy.depth_charge",
                            Map.of("enemy", labelOf(enemy), "target", labelOf(target)),
                            enemy.name + " drops a depth charge beside " + target.name + "! Guard!");
                    events.add(new BattleEvent(BattleEvent.CHARGE, enemy, target, 0, ref, Element.WATER, false));
                    return;
                }
            }
            case Kinds.SIG_GRAB -> {
                Combatant held = holding(enemy);
                if (held != null) {
                    squeeze(enemy, held);
                    return;
                }
                if (signatureTurn && livingParty().size() > 1) {
                    Combatant target = pickTarget();
                    target.heldBy = enemy;
                    enemy.damageSinceGrab = 0;
                    enemy.squeezes = 0;
                    TextRef ref = TextRef.of("battle.enemy.seize",
                            Map.of("enemy", labelOf(enemy), "target", labelOf(target)),
                            enemy.name + " seizes " + target.name + "! Hit it hard to break the grip!");
                    events.add(new BattleEvent(BattleEvent.LUNGE, enemy, target, 0, ref, Element.NONE, false));
                    return;
                }
            }
            case Kinds.SIG_COUNTER -> {
                if (signatureTurn) {
                    enemy.stance = true;
                    TextRef ref = TextRef.of("battle.enemy.spikes", Map.of("enemy", labelOf(enemy)),
                            enemy.name + " curls into a spiked ball! Plain blows will rebound.");
                    events.add(new BattleEvent(BattleEvent.BUFF, enemy, enemy, 0, ref, Element.NONE, false));
                    return;
                }
            }
            case Kinds.SIG_BARRIER -> {
                if (signatureTurn) {
                    enemy.stance = true;
                    TextRef ref = TextRef.of("battle.enemy.barrier",
                            "The orb throws up a barrier! Only a combined tech can crack it.");
                    events.add(new BattleEvent(BattleEvent.BUFF, enemy, enemy, 0, ref, Element.ELEC, false));
                    return;
                }
            }
            case Kinds.SIG_SUMMON -> {
                if (signatureTurn && minions(enemy) < Math.min(2, party.size())) {
                    EnemyKind call = kind == EnemyKind.BOMB_KING ? EnemyKind.BOMB : EnemyKind.COCONUTS;
                    TextRef ref = kind == EnemyKind.BOMB_KING
                            ? TextRef.of("battle.enemy.summon_bomb", Map.of("enemy", labelOf(enemy)),
                                    enemy.name + " lights a fuse and rolls out a Bomb!")
                            : TextRef.of("battle.enemy.summon_coconuts", Map.of("enemy", labelOf(enemy)),
                                    enemy.name + " whistles down a Coconuts from the trees!");
                    summon(enemy, call, ref);
                    return;
                }
            }
            case Kinds.SIG_CORE -> {
                if (signatureTurn && minions(enemy) < 1) {
                    summon(enemy, EnemyKind.EGG_ROBO, TextRef.of("battle.enemy.summon_egg_robo",
                            "A hatch opens. An Egg Robo drops in to defend the core!"));
                    return;
                }
            }
            case Kinds.SIG_NAPALM -> {
                if (signatureTurn) {
                    TextRef ref = TextRef.of("battle.enemy.napalm", Map.of("enemy", labelOf(enemy)),
                            enemy.name + " carpets the ground with firebombs!");
                    events.add(new BattleEvent(BattleEvent.LUNGE, enemy, null, 1, ref, Element.FIRE, false));
                    for (Combatant hero : livingParty()) {
                        strike(enemy, hero, 8, Element.FIRE, false);
                        if (hero.alive()) inflict(hero, Element.FIRE, 45);
                    }
                    return;
                }
            }
            default -> { }
        }
        pattern(enemy, element);
        if (enemy.empowered && kind.signature == Kinds.SIG_SUPER && !livingParty().isEmpty()) {
            Combatant target = pickTarget();
            TextRef ref = TextRef.of("battle.enemy.blur", Map.of("enemy", labelOf(enemy)),
                    enemy.name + " blurs and strikes again!");
            events.add(new BattleEvent(BattleEvent.LUNGE, enemy, target, 0, ref, element, false));
            strike(enemy, target, 7, element, false);
        }
    }

    private void pattern(Combatant enemy, Element element) {
        switch (enemy.kind.pattern) {
            case Kinds.SWEEP -> {
                if (rng.chance(35)) sweep(enemy, element, 7);
                else single(enemy, element, 10);
            }
            case Kinds.FLURRY -> {
                if (rng.chance(30)) {
                    TextRef ref = TextRef.of("battle.enemy.frenzy", Map.of("enemy", labelOf(enemy)),
                            enemy.name + " goes into a frenzy!");
                    events.add(new BattleEvent(BattleEvent.LUNGE, enemy, null, 1, ref, element, false));
                    for (int i = 0; i < 2 && !livingParty().isEmpty(); i++) strike(enemy, pickTarget(), 6, element, false);
                } else {
                    single(enemy, element, 10);
                }
            }
            case Kinds.CHARGER -> {
                if (enemy.turnsTaken % 4 == 0) {
                    enemy.charging = true;
                    TextRef ref = TextRef.of("battle.enemy.charge", Map.of("enemy", labelOf(enemy)),
                            enemy.name + " is charging up! Guard!");
                    events.add(new BattleEvent(BattleEvent.CHARGE, enemy, null, 0, ref, element, false));
                } else if (rng.chance(30)) {
                    sweep(enemy, element, 8);
                } else {
                    single(enemy, element, 12);
                }
            }
            case Kinds.RIVAL -> rivalTurn(enemy);
            default -> single(enemy, element, 10);
        }
    }

    private void empower(Combatant enemy) {
        enemy.empowered = true;
        TextRef ref = switch (enemy.kind) {
            case EGG_MOBILE -> TextRef.of("battle.enemy.empower.eggman",
                    "Eggman: Enough! You've scratched my paintwork for the last time!");
            case KNUCKLES_RIVAL -> TextRef.of("battle.enemy.empower.knuckles",
                    "Knuckles: Not bad... but I'm not holding back anymore!");
            case MECHA_SONIC -> TextRef.of("battle.enemy.empower.mecha",
                    "Mecha Sonic drains the Master Emerald's power and turns gold! It moves twice as fast!");
            default -> TextRef.of("battle.enemy.empower.generic", Map.of("enemy", labelOf(enemy)),
                    enemy.name + " flies into a rage!");
        };
        events.add(new BattleEvent(BattleEvent.BUFF, enemy, enemy, 0, ref,
                enemy.kind == EnemyKind.MECHA_SONIC ? Element.ELEC : Element.FIRE, false));
    }

    private Combatant holding(Combatant enemy) {
        for (Combatant hero : party) if (hero.heldBy == enemy && hero.alive()) return hero;
        return null;
    }

    private void squeeze(Combatant enemy, Combatant held) {
        TextRef ref = TextRef.of("battle.enemy.squeeze",
                Map.of("enemy", labelOf(enemy), "target", labelOf(held)),
                enemy.name + " squeezes " + held.name + "!");
        events.add(new BattleEvent(BattleEvent.LUNGE, enemy, held, 0, ref, enemy.kind.attackElement(), false));
        strike(enemy, held, 9, enemy.kind.attackElement(), false);
        if (++enemy.squeezes >= 2 && held.heldBy == enemy) {
            release(held, TextRef.of("battle.enemy.wriggle_free", Map.of("target", labelOf(held)),
                    held.name + " wriggles free!"));
        }
    }

    private void release(Combatant held, TextRef ref) {
        held.heldBy = null;
        events.add(new BattleEvent(BattleEvent.STATUS, held, held, 0, ref, Element.NONE, false));
    }

    private boolean detonate(Combatant enemy) {
        boolean any = false;
        for (Combatant hero : party) {
            if (hero.charge != enemy) continue;
            hero.charge = null;
            if (!hero.alive()) continue;
            any = true;
            boolean braced = hero.guarding;
            TextRef ref = braced
                    ? TextRef.of("battle.enemy.depth_braced", Map.of("target", labelOf(hero)),
                            hero.name + " braces as the depth charge goes off!")
                    : TextRef.of("battle.enemy.depth_boom", Map.of("target", labelOf(hero)),
                            "The depth charge explodes under " + hero.name + "!");
            events.add(new BattleEvent(BattleEvent.LUNGE, enemy, hero, 0, ref, Element.WATER, false));
            strike(enemy, hero, braced ? 10 : 26, Element.WATER, false);
        }
        return any;
    }

    private int minions(Combatant boss) {
        int n = 0;
        for (Combatant foe : foes) if (foe.summoner == boss && foe.alive()) n++;
        return n;
    }

    private void summon(Combatant boss, EnemyKind kind, TextRef ref) {
        int same = 0;
        for (Combatant foe : foes) if (foe.kind == kind) same++;
        String suffix = same == 0 ? "" : String.valueOf((char) ('A' + same));
        String name = suffix.isEmpty() ? kind.label : kind.label + " " + suffix;
        Combatant minion = Combatant.enemy(kind, level, party.size(), foes.size(), name, 40, suffix);
        minion.summoner = boss;
        if (kind.signature == Kinds.SIG_FUSE) minion.fuse = 3;
        foes.add(minion);
        events.add(new BattleEvent(BattleEvent.SUMMON, boss, minion, 0, ref, Element.NONE, false));
    }

    private void explode(Combatant bomb) {
        TextRef ref = TextRef.of("battle.enemy.fuse_boom", Map.of("enemy", labelOf(bomb)),
                possessive(bomb.name) + " fuse runs out! It explodes!");
        events.add(new BattleEvent(BattleEvent.LUNGE, bomb, null, 1, ref, Element.FIRE, false));
        for (Combatant hero : livingParty()) strike(bomb, hero, 10, Element.FIRE, false);
        bomb.fuse = -1;
        bomb.hp = 0;
        fall(bomb, bomb, Element.FIRE);
    }

    private void rivalTurn(Combatant knuckles) {
        if (knuckles.hp * 2 < knuckles.maxHp && knuckles.turnsTaken % 2 == 0) {
            Combatant target = pickTarget();
            TextRef ref = TextRef.of("battle.enemy.knuckles_drill", "Knuckles dives with a Drill Claw!");
            events.add(new BattleEvent(BattleEvent.LUNGE, knuckles, target, 0, ref, Element.NONE, false));
            strike(knuckles, target, 16, Element.NONE, false);
            if (target.alive()) {
                target.defDown = 2;
                TextRef dropRef = TextRef.of("battle.def_down", Map.of("target", labelOf(target)),
                        possessive(target.name) + " defence drops!");
                events.add(new BattleEvent(BattleEvent.BUFF, knuckles, target, 0, dropRef, Element.NONE, false));
            }
        } else if (knuckles.turnsTaken % 4 == 0) {
            knuckles.guarding = true;
            TextRef ref = TextRef.of("battle.enemy.knuckles_guard",
                    "Knuckles raises his fists: \"Is that all you've got?\"");
            events.add(new BattleEvent(BattleEvent.BUFF, knuckles, knuckles, 0, ref, Element.NONE, false));
        } else {
            single(knuckles, Element.NONE, 13);
        }
    }

    private void single(Combatant enemy, Element element, int power) {
        Combatant target = pickTarget();
        TextRef ref = TextRef.of(enemy.kind.attackSingleKey(),
                Map.of("enemy", labelOf(enemy), "target", labelOf(target)),
                enemy.name + " " + enemy.kind.verb + " " + target.name + "!");
        events.add(new BattleEvent(BattleEvent.LUNGE, enemy, target, 0, ref, element, false));
        strike(enemy, target, power, element, false);
    }

    private void sweep(Combatant enemy, Element element, int power) {
        TextRef ref = TextRef.of(enemy.kind.attackSweepKey(),
                Map.of("enemy", labelOf(enemy)),
                enemy.name + " " + enemy.kind.verb + " the whole party!");
        events.add(new BattleEvent(BattleEvent.LUNGE, enemy, null, 1, ref, element, false));
        for (Combatant hero : livingParty()) strike(enemy, hero, power, element, false);
    }

    private Combatant pickTarget() {
        List<Combatant> living = livingParty();
        for (Combatant c : living) if (c.taunt > 0) return c;
        return living.get(rng.nextInt(living.size()));
    }

    // ------------------------------------------------------------------ resolution

    int strike(Combatant attacker, Combatant target, int power, Element element, boolean bonusCrit) {
        if (!target.alive()) return 0;
        if (target.invincible > 0 || (target.superForm && !attacker.isHero())) {
            TextRef ref = TextRef.of("battle.block.untouchable", Map.of("target", labelOf(target)),
                    target.name + " is untouchable!");
            events.add(new BattleEvent(BattleEvent.BLOCK, attacker, target, 0, ref, element, false));
            return 0;
        }
        if (target.isHero() && target.shield != null && !attacker.isHero()) {
            Element shield = target.shield;
            target.shield = null;
            TextRef ref = TextRef.of("battle.block.shield",
                    Map.of("target", labelOf(target), "element", shield.label(messages)),
                    possessive(target.name) + " " + shield.label + " Shield absorbs the blow!");
            events.add(new BattleEvent(BattleEvent.BLOCK, attacker, target, 0, ref, shield, false));
            return 0;
        }
        double base = attacker.atk() * power / 10.0;
        double damage = Math.max(base * 0.15, base - target.def() * 0.5);
        damage *= 0.9 + rng.nextDouble() * 0.2;
        int critChance = (bonusCrit ? 10 : 7) + (attacker.isHero() && attacker.hero.gear() != null ? attacker.hero.gear().crit : 0);
        boolean critical = attacker.isHero() && rng.chance(critChance);
        if (critical) damage *= 1.5;
        boolean weakHit = false;
        boolean resistHit = false;
        if (!target.isHero() && element != Element.NONE) {
            if (target.weakness() == element) {
                damage *= 1.5;
                weakHit = true;
            } else if (target.kind.resistance() == element) {
                damage *= 0.5;
                resistHit = true;
            }
        }
        int recoil = 0;
        boolean guardBreak = false;
        boolean barrierBreak = false;
        boolean barrierBlock = false;
        if (!target.isHero() && target.stance && attacker.isHero()) {
            if (target.kind.signature == Kinds.SIG_COUNTER) {
                if (element == Element.NONE) {
                    damage *= 0.5;
                    recoil = (int) Math.max(1, damage * 0.6);
                } else {
                    target.stance = false;
                    guardBreak = true;
                }
            } else if (target.kind.signature == Kinds.SIG_BARRIER) {
                if (techStrike) {
                    target.stance = false;
                    barrierBreak = true;
                } else {
                    damage *= 0.2;
                    barrierBlock = true;
                }
            }
        }
        if (target.guarding || target.taunt > 0) damage *= 0.5;
        int amount = Math.max(1, (int) Math.round(damage));
        target.hp = Math.max(0, target.hp - amount);
        String critSel = critical ? "yes" : "no";
        TextRef hitRef;
        if (guardBreak) {
            hitRef = TextRef.of(weakHit ? "battle.hit.guard_break_weak" : "battle.hit.guard_break",
                    Map.of("critical", critSel, "target", labelOf(target), "damage", amount),
                    (critical ? "Critical! " : "") + target.name + " takes " + amount + " damage. The spiked guard breaks!");
        } else if (barrierBreak) {
            hitRef = TextRef.of(weakHit ? "battle.hit.barrier_break_weak" : "battle.hit.barrier_break",
                    Map.of("critical", critSel, "target", labelOf(target), "damage", amount),
                    (critical ? "Critical! " : "") + target.name + " takes " + amount + " damage. The barrier shatters!");
        } else if (barrierBlock) {
            hitRef = TextRef.of("battle.hit.barrier_block",
                    Map.of("critical", critSel, "target", labelOf(target), "damage", amount),
                    (critical ? "Critical! " : "") + target.name + " takes " + amount + " damage. The barrier soaks up the blow.");
        } else if (weakHit) {
            hitRef = TextRef.of("battle.hit.weak",
                    Map.of("critical", critSel, "target", labelOf(target), "damage", amount),
                    (critical ? "Critical! " : "") + target.name + " takes " + amount + " damage. It's super effective!");
        } else if (resistHit) {
            hitRef = TextRef.of("battle.hit.resist",
                    Map.of("critical", critSel, "target", labelOf(target), "damage", amount, "element", element.label(messages)),
                    (critical ? "Critical! " : "") + target.name + " takes " + amount + " damage. It resists " + element.label + ".");
        } else {
            hitRef = TextRef.of("battle.hit",
                    Map.of("critical", critSel, "target", labelOf(target), "damage", amount),
                    (critical ? "Critical! " : "") + target.name + " takes " + amount + " damage.");
        }
        events.add(new BattleEvent(BattleEvent.HIT, attacker, target, amount, hitRef, element, critical));
        if (!target.alive()) {
            fall(attacker, target, element);
        } else {
            if (element != Element.NONE) {
                int chance = attacker.isHero() ? (target.kind.boss ? 15 : 30)
                        : element == Element.ELEC ? 12 : 20;
                inflict(target, element, chance);
            }
            if (!target.isHero() && holding(target) != null) {
                target.damageSinceGrab += amount;
                if (target.damageSinceGrab * 100 >= target.maxHp * 10) {
                    Combatant held = holding(target);
                    release(held, TextRef.of("battle.enemy.break_free", Map.of("target", labelOf(held)),
                            held.name + " breaks free!"));
                }
            }
        }
        if (recoil > 0 && attacker.alive() && !attacker.superForm && attacker.invincible == 0) {
            attacker.hp = Math.max(1, attacker.hp - recoil);
            TextRef recRef = TextRef.of("battle.recoil",
                    Map.of("target", labelOf(attacker), "damage", recoil),
                    "The spikes hurt " + attacker.name + "! " + recoil + " damage.");
            events.add(new BattleEvent(BattleEvent.HIT, target, attacker, recoil, recRef, Element.NONE, false));
        }
        return amount;
    }

    private void inflict(Combatant target, Element element, int percent) {
        if (!target.alive() || target.superForm || target.ward() == element) return;
        if (element == Element.ELEC && target.kind != null && target.kind.boss) return;
        if (element == Element.FIRE && target.burn > 0 || element == Element.WATER && target.soak > 0
                || element == Element.ELEC && target.stunned) return;
        if (target.guarding) percent /= 2;
        if (!rng.chance(percent)) return;
        int tag;
        TextRef ref;
        switch (element) {
            case FIRE -> {
                target.burn = 3;
                tag = BattleEvent.STATUS_BURN;
                ref = TextRef.of("battle.inflict.fire", Map.of("target", labelOf(target)), target.name + " catches fire!");
            }
            case WATER -> {
                target.soak = 3;
                tag = BattleEvent.STATUS_SOAKED;
                ref = TextRef.of("battle.inflict.water", Map.of("target", labelOf(target)), target.name + " is soaked and slowed!");
            }
            default -> {
                target.stunned = true;
                tag = BattleEvent.STATUS_STUN;
                ref = TextRef.of("battle.inflict.elec", Map.of("target", labelOf(target)), target.name + " is stunned!");
            }
        }
        events.add(new BattleEvent(BattleEvent.STATUS, target, target, 0, ref, element, false, "", tag));
    }

    private void fall(Combatant attacker, Combatant target, Element element) {
        target.charging = false;
        target.cure();
        target.heldBy = null;
        TextRef koRef;
        if (target.isHero()) {
            koRef = TextRef.of("battle.ko.hero", Map.of("target", labelOf(target)), target.name + " is down!");
        } else if (target.fuse < 0) {
            koRef = TextRef.of("battle.ko.gone", Map.of("target", labelOf(target)), target.name + " is gone!");
        } else if (target.kind == EnemyKind.KNUCKLES_RIVAL) {
            koRef = TextRef.of("battle.ko.rival", Map.of("target", labelOf(target)), target.name + " stands down!");
        } else {
            koRef = TextRef.of("battle.ko.enemy", Map.of("target", labelOf(target)), target.name + " is destroyed!");
        }
        events.add(new BattleEvent(BattleEvent.KO, attacker, target, 0, koRef, element, false));
        if (target.isHero()) return;
        for (Combatant hero : party) if (hero.heldBy == target) hero.heldBy = null;
        if (!target.kind.boss) return;
        boolean any = false;
        for (Combatant minion : foes) {
            if (minion.summoner != target || !minion.alive()) continue;
            minion.hp = 0;
            minion.fuse = -1;
            any = true;
            TextRef fleeRef = TextRef.of("battle.ko.minion_flee", Map.of("target", labelOf(minion)), minion.name + " flees!");
            events.add(new BattleEvent(BattleEvent.KO, null, minion, 0, fleeRef, Element.NONE, false));
        }
        if (any) events.add(BattleEvent.message(TextRef.of("battle.ko.helpers_scatter", "With their leader beaten, the helpers scatter.")));
    }

    private void heal(Combatant ally, int amount) {
        if (!ally.alive()) return;
        int before = ally.hp;
        ally.hp = Math.min(ally.maxHp, ally.hp + amount);
        boolean cured = ally.hasStatus();
        ally.cure();
        int healed = ally.hp - before;
        TextRef ref = TextRef.of("battle.heal",
                Map.of("cured", cured ? "yes" : "no", "target", labelOf(ally), "amount", healed),
                ally.name + " recovers " + healed + " HP." + (cured ? " Status cured." : ""));
        events.add(new BattleEvent(BattleEvent.HEAL, null, ally, healed, ref, Element.NONE, false));
    }

    private void revive(Combatant ally, int percent) {
        if (ally.alive()) return;
        ally.hp = Math.max(1, ally.maxHp * percent / 100);
        ally.superForm = false;
        TextRef ref = TextRef.of("battle.revive", Map.of("target", labelOf(ally)),
                ally.name + " is back on their feet!");
        events.add(new BattleEvent(BattleEvent.REVIVE, null, ally, ally.hp, ref, Element.NONE, false));
    }

    private boolean finished() {
        if (phase == Phase.VICTORY || phase == Phase.DEFEAT || phase == Phase.FLED) return true;
        if (livingFoes().isEmpty()) {
            win();
            return true;
        }
        if (livingParty().isEmpty()) {
            phase = Phase.DEFEAT;
            events.add(BattleEvent.message(TextRef.of("battle.defeat", "The party has fallen...")));
            writeBack();
            return true;
        }
        return false;
    }

    /**
     * Defers applying victory rings, drops, XP, level-ups and post-battle recovery until
     * {@link #claimVictoryRewards()} is called, so the presentation can land them with the
     * results tally rather than mid-attack.
     */
    public void deferVictoryRewards() {
        this.deferRewards = true;
    }

    /** True once victory rewards have been applied to {@link Progress}. */
    public boolean rewardsClaimed() {
        return rewardsClaimed;
    }

    /** Applies victory rewards once; safe to call repeatedly or when already applied. */
    public void claimVictoryRewards() {
        if (phase != Phase.VICTORY || rewardsClaimed) return;
        rewardsClaimed = true;
        progress.addRings(ringReward);
        for (Item item : drops) progress.addItem(item, 1);
        writeBack();
        for (Combatant c : party) {
            int gained = c.hero.gainXp(xpReward);
            if (gained > 0) {
                List<Skill> learned = learnedSkills(c.hero, gained);
                levelUpRecords.add(new LevelUp(c.hero.id, c.hero.level(), learned));
                levelUps.add(formatLevelUp(c.hero.id, c.hero.level(), learned, messages));
            }
        }
        if (bossBattle) progress.restAll();
        else progress.recoverAfterBattle();
    }

    private void win() {
        phase = Phase.VICTORY;
        for (Combatant foe : foes) {
            if (foe.fuse < 0) continue;
            int share = foe.summoner != null ? 3 : 1;
            xpReward += foe.xp / share;
            ringReward += foe.rings / share;
            if (!foe.kind.boss && foe.summoner == null && rng.chance(22)) {
                drops.add(rng.chance(70) ? Item.SUPER_RING : Item.BLUE_SPHERE);
            }
        }
        if (!deferRewards) claimVictoryRewards();
        events.add(BattleEvent.message(TextRef.of("battle.victory", "Victory!")));
    }

    public static String formatLevelUp(HeroId hero, int level, List<Skill> learned, ModMessages messages) {
        if (learned.isEmpty()) {
            return TextRef.of("battle.levelup", Map.of("hero", hero.label, "level", level),
                    hero.label + " reached level " + level + "!").format(messages);
        }
        List<String> names = new ArrayList<>();
        for (Skill s : learned) names.add(s.label(messages));
        String joined = String.join(", ", names);
        return TextRef.of("battle.levelup.learned", Map.of("hero", hero.label, "level", level, "skills", joined),
                hero.label + " reached level " + level + "! Learned " + joined + "!").format(messages);
    }

    /** A name's possessive: "Sonic's", but "Tails'" and "Knuckles'" for names ending in S. */
    public static String possessive(String name) {
        return name + (name.endsWith("s") || name.endsWith("S") ? "'" : "'s");
    }

    private static List<Skill> learnedSkills(Hero hero, int gained) {
        List<Skill> learned = new ArrayList<>();
        for (Skill skill : Skill.values()) {
            if (skill.isTech() || !skill.includes(hero.id)) continue;
            if (skill.learnLevel <= hero.level() && skill.learnLevel > hero.level() - gained) learned.add(skill);
        }
        return learned;
    }

    private void writeBack() {
        for (Combatant c : party) c.writeBack();
    }

    public void forceVictory() {
        for (Combatant foe : foes) foe.hp = 0;
        events.clear();
        finished();
    }

    public List<Combatant> turnStrip() {
        List<Combatant> out = new ArrayList<>();
        if (actor != null && actor.alive() && (phase == Phase.CHOOSE)) out.add(actor);
        out.addAll(upcoming());
        return Collections.unmodifiableList(out);
    }
}
