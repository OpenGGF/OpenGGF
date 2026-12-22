package threeislands.screen;

import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneDraw;
import com.openggf.mods.scene.SceneSpriteSet;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import threeislands.Game;
import threeislands.art.EnemyArt;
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
import threeislands.core.TextRef;
import threeislands.field.Field;
import threeislands.view.Lettering;
import threeislands.view.Results;
import threeislands.view.Ui;

/**
 * A battle, fought on the spot in the zone where the party met the foes.
 */
public final class BattleScreen implements Screen {
    private enum Mode { ANIMATE, COMMAND, SKILL, ITEM, TARGET_FOE, TARGET_ALLY, RESULTS, DONE }
    private enum BattleCommand { ATTACK, SKILLS, SUPER, ITEMS, GUARD, FLEE }
    /** Stages of the Convergence Engine's multi-second defeat finale (at 60 Hz). */
    enum FinalePhase { NONE, CHAIN_SLOW, CHAIN_FAST, PEAK_FLASH, BREAKUP_AND_EJECT, DONE }

    static final int FINALE_SLOW_END = 60;
    static final int FINALE_FAST_END = 120;
    static final int FINALE_PEAK_END = 146;
    static final int FINALE_TICKS = 210;

    private record BossBurst(double x, double y, int age) {}

    private static final class Look {
        double out;
        double outTarget;
        double towardX;
        int flash;
        int hurt;
        int dying = -1;
        boolean vanished;
        int shownHp;
        int buff;
        int buffColour;

        Look(int hp) {
            this.shownHp = hp;
        }
    }

    private record Popup(double x, double y, String text, int colour, int age) {}
    private record ResultLine(String text, boolean highlight) {}

    private final FieldScreen field;
    private final Field.Spot spot;
    private final threeislands.field.BattleArena arena;
    private final Map<Combatant, double[]> formation = new HashMap<>();
    public final Battle battle;
    private final Map<Combatant, Look> looks = new HashMap<>();
    private final List<Popup> popups = new ArrayList<>();
    private final List<BossBurst> bossBursts = new ArrayList<>();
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
    private TextRef messageRef = TextRef.of("", "");
    private String message = "";
    private long ticks;
    private int resultsAge;
    private int superFlash;
    private String intro;
    private int techMask;
    private boolean techHit;
    private int shake;
    private int shakeAmp;
    private int flash;
    private int finaleFlash;
    private int burstSeq;
    private boolean aftershock;
    private int aftershockTicks;
    private int nextAftershockBurst;
    private int aftershockBurstSeq;
    private String actionKey = "";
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
                ? new Battle(game.progress, group, Field.echoLevel(field.zone()), Field.echoHp(game.progress.party().size()), game.messages)
                : new Battle(game.progress, group, Math.min(field.zone().level, game.progress.partyLevel() + 1), 100, game.messages);
        battle.deferVictoryRewards();
        for (Combatant c : battle.party) { looks.put(c, new Look(c.hp)); place(game, c); }
        for (Combatant c : battle.foes) { looks.put(c, new Look(c.hp)); place(game, c); }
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

    private void place(Game game, Combatant c) {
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
            // A boss's own bob (EnemyArt) is all the lift it gets: the big ones fill the stage.
            int hover = !c.isHero() && c.kind.motion == Kinds.FLY && !c.kind.boss ? 30 : 0;
            at = new int[] {at[0], arena.floorAt(at[0]) - hover};
        } else if (!c.isHero() && c.kind.motion == Kinds.FLY) {
            at = new int[] {at[0], Math.min(158, at[1] + 14)};
        }
        if (!c.isHero()) at = new int[] {at[0], foeFeet(at[1], game.enemies.reach(c.kind))};
        formation.put(c, new double[] {startX, startY, at[0], at[1], ticks});
    }

    /**
     * Highest row a foe may reach: below the top message/RINGS row (rows 4–24) and the turn
     * strip (rows 26–40) so tall bosses stay clear of every top HUD plate.
     */
    static final int CEILING = 41;
    /**
     * Lowest row a foe's feet may sit on: its health bar (feet + 3 to feet + 5) stays above a
     * full party's command plate, whose top is row 170 on a 224-line screen.
     */
    static final int LOWEST_FEET = 163;

    /**
     * The feet row for a foe that rises {@code reach} pixels above its feet: {@code wanted}, or
     * lower when that would lift its top into the {@link #CEILING}, never below {@link #LOWEST_FEET}.
     */
    static int foeFeet(int wanted, int reach) {
        return Math.min(LOWEST_FEET, Math.max(wanted, CEILING + reach));
    }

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
                case 3 -> new int[] {366, 0}; // Monkey Dude's and Jawz's tails end at 398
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

    private int shakeX() {
        if (aftershock && mode != Mode.DONE) {
            int amp = (aftershockTicks % 18) < 6 ? 2 : 1;
            return ((aftershockTicks / 3) % 2 == 0 ? 1 : -1) * amp;
        }
        if (shake <= 0) return 0;
        int amp = Math.max(shakeAmp, Math.min(3, 1 + shake / 6));
        return (shake % 4 < 2 ? 1 : -1) * amp;
    }

    /** Current horizontal world-layer shake offset in pixels (HUD and tally stay still). */
    int worldShakeX() {
        return shakeX();
    }

    /** True while the post-finale Death Egg collapse rumble/explosions are running. */
    boolean aftershockActive() {
        return aftershock && mode != Mode.DONE;
    }

    private int shakeY() {
        if (shake <= 0 || shakeAmp <= 1) return 0;
        return ((shake / 2) % 2 == 0 ? 1 : -1) * Math.max(1, shakeAmp / 2);
    }

    /** Flash cadence helper capped at 3 Hz (10 ticks on / 10 ticks off at 60 Hz). */
    private static boolean flashOn(int timer) {
        return timer > 0 && ((timer - 1) / 10) % 2 == 0;
    }

    static FinalePhase finalePhaseFor(int dying) {
        if (dying < 0) return FinalePhase.NONE;
        if (dying < FINALE_SLOW_END) return FinalePhase.CHAIN_SLOW;
        if (dying < FINALE_FAST_END) return FinalePhase.CHAIN_FAST;
        if (dying < FINALE_PEAK_END) return FinalePhase.PEAK_FLASH;
        if (dying < FINALE_TICKS) return FinalePhase.BREAKUP_AND_EJECT;
        return FinalePhase.DONE;
    }

    /** Current defeat-finale phase of the Convergence Engine, or {@link FinalePhase#NONE}. */
    FinalePhase finalePhase() {
        for (Combatant foe : battle.foes) {
            if (foe.kind == EnemyKind.CONVERGENCE_ENGINE) {
                Look look = looks.get(foe);
                return look == null ? FinalePhase.NONE : finalePhaseFor(look.dying);
            }
        }
        return FinalePhase.NONE;
    }

    /** Active boss-explosion bursts during the Convergence Engine finale (for tests). */
    int activeBossBurstCount() {
        return bossBursts.size();
    }

    private static boolean isConvergenceKo(BattleEvent e) {
        return e != null && e.type() == BattleEvent.KO && e.target() != null
                && !e.target().isHero() && e.target().kind == EnemyKind.CONVERGENCE_ENGINE;
    }

    private boolean hasConvergenceEngine() {
        for (Combatant foe : battle.foes) if (foe.kind == EnemyKind.CONVERGENCE_ENGINE) return true;
        return false;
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

    private void setMessage(TextRef ref, Game game) {
        messageRef = ref;
        message = ref == null ? "" : ref.format(game.messages);
    }

    private String currentMessage(Game game) {
        return messageRef != null && !messageRef.id().isEmpty() ? messageRef.format(game.messages) : message;
    }

    @Override
    public void update(Game game) {
        ticks++;
        game.progress.tick();
        for (Look look : looks.values()) {
            look.out += (look.outTarget - look.out) * 0.38;
            if (look.outTarget == 0 && look.out < 0.04) look.out = 0;
            if (look.flash > 0) look.flash--;
            if (look.hurt > 0) look.hurt--;
            if (look.dying >= 0) look.dying++;
            if (look.buff > 0) look.buff--;
        }
        if (superFlash > 0) superFlash--;
        for (Combatant foe : battle.foes) {
            Look look = looks.get(foe);
            if (look == null || look.dying <= 0) continue;
            if (foe.kind == EnemyKind.CONVERGENCE_ENGINE) {
                stepConvergenceFinale(game, foe, look);
            } else if (foe.kind.boss && look.dying < 56 && look.dying % 8 == 0) {
                game.audio.sfx(Audio.SFX_EXPLODE);
            }
        }
        if (aftershock && mode != Mode.DONE) {
            stepAftershock(game);
        }
        if (shake > 0) {
            shake--;
            if (shake == 0) shakeAmp = 0;
        }
        if (flash > 0) flash--;
        if (finaleFlash > 0) finaleFlash--;
        List<BossBurst> liveBursts = new ArrayList<>();
        for (BossBurst b : bossBursts) if (b.age() < 18) liveBursts.add(new BossBurst(b.x(), b.y(), b.age() + 1));
        bossBursts.clear();
        bossBursts.addAll(liveBursts);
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

    /** Drives the Convergence Engine's rising-tempo explosion chain, shake, peak flash and breakup cues. */
    private void stepConvergenceFinale(Game game, Combatant foe, Look look) {
        int d = look.dying;
        if (d >= FINALE_TICKS) {
            if (!aftershock && mode != Mode.DONE) beginAftershock();
            return;
        }
        double cx = homeX(foe);
        double cy = floorY(foe);
        if (d < FINALE_SLOW_END) {
            shake = Math.max(shake, 8);
            shakeAmp = 1 + d / 30;
            if (d % 12 == 0) {
                spawnBossBurst(cx, cy);
                game.audio.sfx(Audio.SFX_EXPLODE);
            }
        } else if (d < FINALE_FAST_END) {
            shake = Math.max(shake, 12);
            shakeAmp = d < 90 ? 3 : 4;
            int step = d < 90 ? 8 : 5;
            if ((d - FINALE_SLOW_END) % step == 0) {
                spawnBossBurst(cx, cy);
                if (d >= 90) spawnBossBurst(cx, cy);
                game.audio.sfx(d == 100 || d == 115 ? Audio.SFX_MISSILE_EXPLODE : Audio.SFX_EXPLODE);
            }
        } else if (d < FINALE_PEAK_END) {
            if (d == FINALE_FAST_END) {
                for (int i = 0; i < 4; i++) spawnBossBurst(cx, cy);
                shake = 34;
                shakeAmp = 5;
                finaleFlash = FINALE_PEAK_END - FINALE_FAST_END;
                game.audio.sfx(Audio.SFX_BLAST);
                game.audio.sfx(Audio.SFX_EXPLODE);
            } else if (d == FINALE_FAST_END + 8 || d == FINALE_FAST_END + 16) {
                spawnBossBurst(cx, cy);
                spawnBossBurst(cx, cy);
                game.audio.sfx(Audio.SFX_EXPLODE);
            }
        } else {
            int breakup = d - FINALE_PEAK_END;
            if (breakup == 0) {
                shake = 28;
                shakeAmp = 3;
                spawnBossBurst(cx, cy);
                game.audio.sfx(Audio.SFX_COLLAPSE);
            } else if (breakup == 10 || breakup == 24) {
                spawnBossBurst(cx, cy + breakup);
                game.audio.sfx(Audio.SFX_EXPLODE);
            } else if (breakup == 16) {
                game.audio.sfx(Audio.SFX_BOSS_ZOOM);
            }
            if (breakup > 18) shakeAmp = Math.max(0, 3 - (breakup - 18) / 8);
        }
    }

    private void spawnBossBurst(double cx, double feetY) {
        // Spread explosions across the Big Arm's claw, forearm, shoulder, dome and cockpit.
        int[][] offsets = {
            {0, -68}, {-44, -28}, {18, -52}, {-24, -84}, {26, -24},
            {-54, -40}, {4, -96}, {-12, -46}, {32, -70}, {-36, -64}
        };
        int[] o = offsets[burstSeq++ % offsets.length];
        bossBursts.add(new BossBurst(cx + o[0], feetY + o[1], 0));
    }

    private void beginAftershock() {
        aftershock = true;
        aftershockTicks = 0;
        aftershockBurstSeq = 0;
        nextAftershockBurst = 8;
        finaleFlash = 0;
        flash = 0;
    }

    private void stopAftershock() {
        aftershock = false;
        aftershockTicks = 0;
        shake = 0;
        shakeAmp = 0;
        bossBursts.clear();
    }

    /**
     * Continues a low Death Egg collapse rumble and sporadic edge/background explosions through
     * Victory and the DEFEATED tally until the screen hands off to the escape cutscene. No white
     * flashes occur after the finale's peak bloom.
     */
    private void stepAftershock(Game game) {
        aftershockTicks++;
        if (aftershockTicks >= nextAftershockBurst) {
            // Edges and far background of the 400x224 Death Egg arena, clear of the centre tally plate.
            int[][] edgeSpots = {
                {368, 72}, {30, 82}, {378, 146}, {46, 138},
                {348, 44}, {22, 114}, {374, 184}, {62, 54},
                {332, 112}, {356, 168}
            };
            int[] intervals = {26, 18, 34, 22, 28};
            int seq = aftershockBurstSeq++;
            int[] spotPos = edgeSpots[seq % edgeSpots.length];
            bossBursts.add(new BossBurst(spotPos[0], spotPos[1], 0));
            if (seq % 2 == 0) game.audio.sfx(Audio.SFX_EXPLODE);
            nextAftershockBurst = aftershockTicks + intervals[seq % intervals.length];
        }
        if (aftershockTicks % 54 == 10) {
            int cycle = aftershockTicks / 54;
            game.audio.sfx(cycle % 2 == 0 ? Audio.SFX_RUMBLE : Audio.SFX_COLLAPSE);
        }
    }

    private void skipConvergenceFinale(Combatant foe) {
        Look look = foe == null ? null : looks.get(foe);
        if (look != null) {
            look.dying = FINALE_TICKS;
            look.vanished = true;
            look.shownHp = 0;
        }
        bossBursts.clear();
        finaleFlash = 0;
        flash = 0;
        shake = 0;
        shakeAmp = 0;
        beginAftershock();
    }

    private int duration(BattleEvent e) {
        return switch (e.type()) {
            case BattleEvent.LUNGE -> 14;
            case BattleEvent.HIT, BattleEvent.HEAL, BattleEvent.BLOCK, BattleEvent.EP -> 22;
            case BattleEvent.KO -> isConvergenceKo(e) ? FINALE_TICKS
                    : (e.target() != null && !e.target().isHero() && e.target().kind.boss ? 60 : 26);
            case BattleEvent.SUPER -> 48;
            case BattleEvent.CHARGE -> 42;
            default -> battle.phase() == Battle.Phase.VICTORY && hasConvergenceEngine() ? 18 : 38;
        };
    }

    private void animate(Game game) {
        if (eventIndex < queue.size()) {
            BattleEvent current = queue.get(eventIndex);
            if (isConvergenceKo(current) && eventAge >= 6
                    && (game.controls.menu() || game.controls.accept())) {
                skipConvergenceFinale(current.target());
                eventIndex = queue.size();
                eventAge = 0;
                return;
            }
            int speed = isConvergenceKo(current) ? 1 : (game.controls.holdAccept() ? 3 : 1);
            eventAge += speed;
            if (eventAge >= duration(current)) {
                eventIndex++;
                eventAge = 0;
                if (eventIndex < queue.size()) begin(game, queue.get(eventIndex));
            }
            return;
        }
        boolean settled = true;
        for (Look look : looks.values()) {
            look.outTarget = 0;
            if (look.out > 0.04) settled = false;
        }
        if (!settled) return;
        proceed(game);
    }

    private void begin(Game game, BattleEvent e) {
        if (e.message() != null) setMessage(e.message(), game);
        else if (e.text() != null && !e.text().isEmpty()) { messageRef = null; message = e.text(); }
        Combatant source = e.source();
        Combatant target = e.target();
        switch (e.type()) {
            case BattleEvent.LUNGE -> {
                for (Look look : looks.values()) look.outTarget = 0;
                techHit = source != null && source.isHero() && e.amount() > 1 && techMask != 0;
                actionKey = e.actionKey();
                if (source != null) {
                    double toward;
                    if (target != null) toward = homeX(target) + (source.isHero() ? -30 : 30);
                    else toward = source.isHero() ? 230 : 120;
                    if (techHit) {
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
                boolean playable = target.isHero() || EnemyArt.isPlayableSprite(target.kind);
                look.flash = playable ? 8 : 10;
                look.hurt = playable ? 20 : 0;
                look.shownHp = Math.max(0, look.shownHp - e.amount());
                popup(target, String.valueOf(e.amount()), e.critical() || techHit ? Ui.GOLD : 0xFFFFFFFF);
                if (techHit) { shake = 24; flash = 6; }
                else if (e.critical() || (target.kind != null && target.kind.boss)) shake = Math.max(shake, 8);
                game.audio.sfx(target.isHero() ? Audio.SFX_HURT : Audio.SFX_BOSS_HIT);
            }
            case BattleEvent.HEAL -> {
                looks.get(target).shownHp = Math.min(target.maxHp, looks.get(target).shownHp + e.amount());
                popup(target, "+" + e.amount(), Ui.GOOD);
                game.audio.sfx(Audio.SFX_RING);
            }
            case BattleEvent.EP -> {
                popup(target, game.messages.text("battle.popup.ep", Map.of("amount", e.amount())), Ui.EP);
                game.audio.sfx(Audio.SFX_RING);
            }
            case BattleEvent.BLOCK -> {
                Look look = looks.get(target);
                look.buff = 24;
                look.buffColour = e.element().color;
                popup(target, game.messages.text("battle.popup.blocked"), 0xFFA0E0FF);
                game.audio.sfx(Audio.SFX_SHIELD);
            }
            case BattleEvent.KO -> {
                looks.get(target).shownHp = 0;
                if (!target.isHero() && target.kind == EnemyKind.KNUCKLES_RIVAL) {
                    looks.get(target).flash = 30;
                    looks.get(target).hurt = 24;
                    shake = 20;
                    game.audio.sfx(Audio.SFX_BOSS_HIT);
                } else if (!target.isHero()) {
                    looks.get(target).dying = 0;
                    if (target.kind == EnemyKind.CONVERGENCE_ENGINE) {
                        for (Look l : looks.values()) l.outTarget = 0;
                        burstSeq = 0;
                        bossBursts.clear();
                        spawnBossBurst(homeX(target), floorY(target));
                        shake = 14;
                        shakeAmp = 1;
                    } else if (target.kind.boss) {
                        shake = 40;
                        flash = 8;
                    }
                    game.audio.sfx(Audio.SFX_EXPLODE);
                } else {
                    game.audio.sfx(Audio.SFX_HURT);
                }
            }
            case BattleEvent.REVIVE -> {
                looks.get(target).shownHp = e.amount();
                popup(target, game.messages.text("battle.popup.revived"), Ui.GOOD);
                game.audio.sfx(Audio.SFX_RING);
            }
            case BattleEvent.BUFF -> {
                if (!e.actionKey().isEmpty()) actionKey = e.actionKey();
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
                if (target != null) popup(target, game.messages.text("battle.popup.charge"), Element.WATER.color);
                game.audio.sfx(Audio.SFX_SPINDASH);
            }
            case BattleEvent.SUMMON -> {
                looks.put(target, new Look(target.maxHp));
                place(game, target);
                game.audio.sfx(Audio.SFX_SPRING);
            }
            case BattleEvent.STATUS -> {
                Combatant who = target != null ? target : source;
                if (who != null && looks.containsKey(who)) {
                    Look look = looks.get(who);
                    look.buff = 24;
                    look.buffColour = e.element() == Element.NONE ? 0xFFFFFFFF : e.element().color;
                    String tag = switch (e.statusTag()) {
                        case BattleEvent.STATUS_BURN -> game.messages.text("battle.popup.burn");
                        case BattleEvent.STATUS_SOAKED -> game.messages.text("battle.popup.soaked");
                        case BattleEvent.STATUS_STUN -> game.messages.text("battle.popup.stun");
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
            default -> {
                if (!e.actionKey().isEmpty()) actionKey = e.actionKey();
            }
        }
    }

    private void popup(Combatant c, String text, int colour) {
        popups.add(new Popup(screenX(c), floorY(c) - (c.isHero() ? 44 : 50), text, colour, 0));
    }

    private void proceed(Game game) {
        for (Combatant c : battle.party) { Look l = looks.get(c); if (l != null) l.shownHp = c.hp; }
        for (Combatant c : battle.foes) { Look l = looks.get(c); if (l != null) l.shownHp = c.hp; }
        switch (battle.phase()) {
            case CHOOSE -> {
                mode = Mode.COMMAND;
                command = 0;
                Combatant actor = battle.actor();
                setMessage(TextRef.of("battle.turn",
                        Map.of("superForm", actor.superForm ? "yes" : "no", "hero", actor.displayName(game.messages), "drain", Battle.SUPER_DRAIN),
                        Battle.possessive(actor.name) + " turn."), game);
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
            messageRef = null;
            message = invalid.getMessage();
            mode = Mode.COMMAND;
            return;
        }
        game.audio.sfx(Audio.SFX_REGISTER);
        load(game);
    }

    // ------------------------------------------------------------------ menus

    private List<BattleCommand> commandList() {
        List<BattleCommand> out = new ArrayList<>(List.of(
                BattleCommand.ATTACK, BattleCommand.SKILLS, BattleCommand.ITEMS, BattleCommand.GUARD, BattleCommand.FLEE));
        if (battle.canTransform()) out.add(2, BattleCommand.SUPER);
        return out;
    }

    private static String commandLabel(Game game, BattleCommand cmd) {
        return switch (cmd) {
            case ATTACK -> game.messages.text("battle.cmd.attack");
            case SKILLS -> game.messages.text("battle.cmd.skills");
            case SUPER -> game.messages.text("battle.cmd.super");
            case ITEMS -> game.messages.text("battle.cmd.items");
            case GUARD -> game.messages.text("battle.cmd.guard");
            case FLEE -> game.messages.text("battle.cmd.flee");
        };
    }

    @Override
    public String probe() {
        StringBuilder out = new StringBuilder(mode.name());
        if (mode == Mode.COMMAND || mode == Mode.SKILL) {
            out.append(" actor=").append(battle.actor().name).append(" commands=");
            List<BattleCommand> cmds = commandList();
            for (int i = 0; i < cmds.size(); i++) out.append(i == 0 ? "" : "|").append(cmds.get(i).name());
            out.append(" skills=");
            List<Skill> skills = battle.availableSkills();
            for (int i = 0; i < skills.size(); i++) out.append(i == 0 ? "" : "|").append(skills.get(i).name());
            out.append(" command=").append(command).append(" skill=").append(skillIndex);
        }
        if (mode == Mode.TARGET_FOE) out.append(" foe=").append(foeIndex);
        if (mode == Mode.RESULTS && resultsAge > TALLY_DELAY + 10 && tallied) out.append(" ready");
        return out.toString();
    }

    private void commandInput(Game game) {
        List<BattleCommand> commands = commandList();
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
            case ATTACK -> {
                pendingAttack = true;
                pendingSkill = null;
                pendingItem = null;
                startFoeTarget();
            }
            case SKILLS -> {
                if (battle.availableSkills().isEmpty()) {
                    game.audio.sfx(Audio.SFX_ERROR);
                } else {
                    mode = Mode.SKILL;
                    skillIndex = Math.min(skillIndex, battle.availableSkills().size() - 1);
                }
            }
            case SUPER -> submit(game, Command.transform());
            case ITEMS -> {
                if (items(game).isEmpty()) {
                    game.audio.sfx(Audio.SFX_ERROR);
                    setMessage(TextRef.of("battle.bag_empty", "The bag is empty."), game);
                } else {
                    mode = Mode.ITEM;
                    itemIndex = Math.min(itemIndex, items(game).size() - 1);
                }
            }
            case GUARD -> submit(game, Command.guard());
            case FLEE -> {
                if (!battle.canFlee()) {
                    game.audio.sfx(Audio.SFX_ERROR);
                    setMessage(TextRef.of("battle.no_flee", "You can't run from this fight!"), game);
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
        if (skills.isEmpty()) {
            mode = Mode.COMMAND;
            return;
        }
        if (game.controls.up()) {
            skillIndex = (skillIndex + skills.size() - 1) % skills.size();
            game.audio.sfx(Audio.SFX_CURSOR);
        }
        if (game.controls.down()) {
            skillIndex = (skillIndex + 1) % skills.size();
            game.audio.sfx(Audio.SFX_CURSOR);
        }
        if (game.controls.back()) {
            game.audio.sfx(Audio.SFX_CURSOR);
            mode = Mode.COMMAND;
            return;
        }
        if (!game.controls.accept()) return;
        Skill skill = skills.get(skillIndex);
        TextRef reason = battle.unusableReasonRef(skill);
        if (reason != null) {
            game.audio.sfx(Audio.SFX_ERROR);
            setMessage(reason, game);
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
        if (game.controls.up()) {
            itemIndex = (itemIndex + items.size() - 1) % items.size();
            game.audio.sfx(Audio.SFX_CURSOR);
        }
        if (game.controls.down()) {
            itemIndex = (itemIndex + 1) % items.size();
            game.audio.sfx(Audio.SFX_CURSOR);
        }
        if (game.controls.back()) {
            game.audio.sfx(Audio.SFX_CURSOR);
            mode = Mode.COMMAND;
            return;
        }
        if (!game.controls.accept()) return;
        Item item = items.get(itemIndex);
        if (item.target == Kinds.FALLEN_ALLY && battle.fallen().isEmpty()) {
            game.audio.sfx(Audio.SFX_ERROR);
            setMessage(TextRef.of("battle.unusable.no_fallen", "Nobody needs reviving."), game);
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

    private String formatFoeInfo(Game game, Combatant foe) {
        String name = foe.displayName(game.messages);
        String info;
        if (foe.scanned) {
            info = foe.weakness() != Element.NONE
                    ? game.messages.text("battle.target.foe.scanned_weak",
                            Map.of("name", name, "hp", foe.hp, "maxHp", foe.maxHp, "weak", foe.weakness().label(game.messages)))
                    : game.messages.text("battle.target.foe.scanned",
                            Map.of("name", name, "hp", foe.hp, "maxHp", foe.maxHp));
        } else {
            info = game.messages.text("battle.target.foe.plain", Map.of("name", name));
        }
        if (foe.stance) {
            info = game.messages.text(foe.kind.signature == Kinds.SIG_COUNTER ? "battle.target.foe.spiked" : "battle.target.foe.barrier",
                    Map.of("info", info));
        }
        if (foe.fuse > 0) {
            info = game.messages.text("battle.target.foe.fuse", Map.of("info", info, "fuse", foe.fuse));
        }
        return info;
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
        messageRef = null;
        message = formatFoeInfo(game, foe);
        if (game.controls.back()) {
            game.audio.sfx(Audio.SFX_CURSOR);
            mode = pendingSkill != null ? Mode.SKILL : pendingItem != null ? Mode.ITEM : Mode.COMMAND;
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
        if (game.controls.left() || game.controls.up()) {
            allyIndex = (allyIndex + allies.size() - 1) % allies.size();
            game.audio.sfx(Audio.SFX_CURSOR);
        }
        if (game.controls.right() || game.controls.down()) {
            allyIndex = (allyIndex + 1) % allies.size();
            game.audio.sfx(Audio.SFX_CURSOR);
        }
        Combatant ally = allies.get(allyIndex);
        setMessage(TextRef.of("battle.target.ally",
                Map.of("name", ally.displayName(game.messages), "hp", ally.hp, "maxHp", ally.maxHp, "ep", ally.ep, "maxEp", ally.maxEp),
                ally.name + "  HP " + ally.hp + "/" + ally.maxHp + "  EP " + ally.ep + "/" + ally.maxEp), game);
        if (game.controls.back()) {
            game.audio.sfx(Audio.SFX_CURSOR);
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

    private void results(Game game) {
        resultsAge++;
        if (!tallied && resultsAge > TALLY_DELAY) {
            if (game.controls.accept()) {
                tallyTotal += tallyXp + tallyRings;
                tallyXp = 0;
                tallyRings = 0;
                tallied = true;
                battle.claimVictoryRewards();
                resultsAge = TALLY_DELAY;
                game.audio.sfx(Audio.SFX_REGISTER);
                return;
            }
            int step = 0;
            if (tallyXp > 0) {
                int d = Math.min(tallyXp, Math.max(10, (tallyXp + 29) / 30));
                tallyXp -= d;
                step += d;
            }
            if (tallyRings > 0) {
                int d = Math.min(tallyRings, Math.max(10, (tallyRings + 29) / 30));
                tallyRings -= d;
                step += d;
            }
            tallyTotal += step;
            if (step == 0) {
                tallied = true;
                battle.claimVictoryRewards();
                resultsAge = TALLY_DELAY;
                game.audio.sfx(Audio.SFX_REGISTER);
            } else if (resultsAge % 4 == 0) {
                game.audio.sfx(Audio.SFX_SWITCH);
            }
            return;
        }
        if (!tallied) return;
        if (resultsAge > TALLY_DELAY + 10 && (game.controls.accept() || game.controls.back())) {
            battle.claimVictoryRewards();
            stopAftershock();
            mode = Mode.DONE;
            field.afterBattle(game, spot, true, this);
        }
    }

    public void forceVictory(Game game) {
        battle.forceVictory();
        queue.clear();
        eventIndex = 0;
        mode = Mode.ANIMATE;
        for (Look look : looks.values()) look.out = 0;
        for (Combatant foe : battle.foes) {
            Look look = looks.get(foe);
            if (look != null && foe.kind != EnemyKind.KNUCKLES_RIVAL) {
                look.vanished = true;
                look.shownHp = 0;
            }
        }
    }

    // ------------------------------------------------------------------ drawing

    @Override
    public void draw(Game game, SceneCanvas c) {
        int w = c.width();
        int h = c.height();
        if (arena != null) arena.draw(c, ticks, shakeX());
        else field.drawBattleground(game, c);
        if (aftershock && mode != Mode.DONE) drawBossBursts(game, c);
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
                int body = p.colour() == 0xFFFFFFFF ? 0 : p.colour();
                int dw = game.lettering.digitsWidth(number);
                int bounce = p.age() < 6 ? (6 - p.age()) : 0;
                game.lettering.digits(c, number, (int) p.x() - dw / 2, y - 6 - bounce, body, alpha);
                continue;
            }
            if (game.lettering.menuReady()) {
                if (alpha < 96) continue;
                int tw = game.lettering.textWidth(c, p.text());
                game.lettering.text(c, p.text(), (int) p.x() - tw / 2, y, popupInk(p.colour()));
                continue;
            }
            int scale = game.font.ownFont(p.text()) ? 2 : 1;
            int tw = game.font.width(c, p.text()) * scale;
            game.font.shadowed(c, p.text(), (int) p.x() - tw / 2, y, colour, scale);
        }
        if (superFlash > 28) c.fill(0, 0, w, h, Math.min(0xC0, (superFlash - 28) * 16) << 24 | 0xFFFFFF);
        if (flash > 0) c.fill(0, 0, w, h, (flash * 20) << 24 | 0xFFFFFF);
        if (finaleFlash > 0) {
            // Single smooth peak white bloom (6-tick rise, 4-tick hold, 16-tick fade — zero strobing).
            int elapsed = (FINALE_PEAK_END - FINALE_FAST_END) - finaleFlash;
            int alpha = elapsed < 6 ? (elapsed + 1) * 0xE8 / 6
                    : elapsed < 10 ? 0xE8
                    : Math.max(0, (FINALE_PEAK_END - FINALE_FAST_END - elapsed) * 0xE8 / 16);
            if (alpha > 0) c.fill(0, 0, w, h, (alpha << 24) | 0xFFFFFF);
        }
        if (game.screen() != this || intro != null) return;
        if (mode == Mode.RESULTS || mode == Mode.DONE) {
            if (mode == Mode.RESULTS) drawResults(game, c, w, h);
            return;
        }
        if (!game.lettering.menuReady()) {
            String msg = currentMessage(game);
            int mh = Math.max(20, game.ui.paragraphHeight(c, msg, w - 20, 2, game.lang()) + 10);
            game.ui.window(c, 4, 4, w - 8, mh);
            game.ui.paragraph(c, msg, 10, 9, w - 20, Ui.TEXT, 2, game.lang());
            turnStrip(game, c, w, 4 + mh + 2);
            panel(game, c, w, h);
            return;
        }
        nativeTop(game, c, w);
        nativePanel(game, c, w, h);
    }

    // ------------------------------------------------------------------ native screen language

    private int ringsCounter(Game game, SceneCanvas c, int w) {
        Lettering l = game.lettering;
        if (!l.labelsReady() || !l.digitsReady()) return w - 4;
        String count = String.valueOf(game.progress.rings());
        int dw = l.digitsWidth(count);
        int x = w - 12 - dw;
        int lw = l.labelsWidth("RINGS");
        int left = x - 8 - lw - 8;
        l.plate(c, left, 4, w - 4 - left, 20);
        l.digits(c, count, x, 6, 0, 255);
        l.label(c, "RINGS", x - 8 - lw, 6);
        return left - 4;
    }

    private void nativeTop(Game game, SceneCanvas c, int w) {
        Lettering l = game.lettering;
        int right = ringsCounter(game, c, w);
        String text = mode == Mode.SKILL ? skillHelp(game) : mode == Mode.ITEM ? itemHelp(game) : currentMessage(game);
        List<Skill> avail = battle.availableSkills();
        boolean skillBlocked = mode == Mode.SKILL && !avail.isEmpty()
                && battle.unusableReasonRef(avail.get(Math.min(skillIndex, avail.size() - 1))) != null;
        Lettering.Ink ink = skillBlocked ? Lettering.Ink.RED : Lettering.Ink.WHITE;
        int maxMsgW = Math.max(64, right - 4);
        List<String> lines = l.wrap(c, text, Math.max(48, maxMsgW - 16), game.lang());
        int textW = 0;
        int pitch = l.lineHeight(c, text);
        for (String line : lines) {
            textW = Math.max(textW, l.textWidth(c, line));
            pitch = Math.max(pitch, l.lineHeight(c, line));
        }
        // Align 1-line message plate height with the 20px RINGS plate (rows 4..24) so the
        // turn strip below (rows 26..40) clears both RINGS and tall bosses (CEILING = 41).
        int plateH = lines.isEmpty() ? 20 : Math.max(20, lines.size() * pitch + 8);
        if (!lines.isEmpty()) {
            int msgW = Math.min(maxMsgW, Math.max(72, textW + 16));
            l.plate(c, 4, 4, msgW, plateH);
            int ty = 4 + (plateH - (lines.size() * pitch - 2)) / 2;
            for (int i = 0; i < lines.size(); i++) l.text(c, lines.get(i), 12, ty + i * pitch, ink);
        }
        int y = 4 + plateH + 2;
        List<Combatant> order = battle.turnStrip();
        String round = game.messages.text("battle.round", Map.of("round", Math.max(1, battle.round())));
        int x = 12;
        int limit = w - 12;
        List<Object[]> parts = new ArrayList<>();
        parts.add(new Object[] {round, Lettering.Ink.GREY});
        int used = l.textWidth(c, round);
        int stripPitch = l.lineHeight(c, round);
        int stripAbove = l.above(c, round);
        for (int i = 0; i < order.size(); i++) {
            Combatant who = order.get(i);
            String name = who.displayName(game.messages);
            int nw = l.textWidth(c, name) + 8;
            if (x + used + nw > limit) break;
            Lettering.Ink ink2 = i == 0 && mode != Mode.ANIMATE ? Lettering.Ink.YELLOW
                    : who.isHero() ? Lettering.Ink.WHITE : Lettering.Ink.RED;
            parts.add(new Object[] {name, ink2});
            used += nw;
            stripPitch = Math.max(stripPitch, l.lineHeight(c, name));
            stripAbove = Math.max(stripAbove, l.above(c, name));
        }
        int stripH = stripPitch + 4;
        int stripW = Math.min(w - 8, used + 16);
        l.plate(c, 4, y, stripW, stripH);
        int px = x;
        int sy = y + (stripH - (stripPitch - 2)) / 2 + stripAbove;
        for (Object[] part : parts) {
            l.level(c, (String) part[0], px, sy, (Lettering.Ink) part[1]);
            px += l.textWidth(c, (String) part[0]) + 8;
        }
    }

    private String skillHelp(Game game) {
        List<Skill> skills = battle.availableSkills();
        if (skills.isEmpty()) return currentMessage(game);
        Skill skill = skills.get(Math.min(skillIndex, skills.size() - 1));
        TextRef reason = battle.unusableReasonRef(skill);
        return reason == null ? skill.description(game.messages) : reason.format(game.messages);
    }

    private String itemHelp(Game game) {
        List<Item> items = items(game);
        return items.isEmpty() ? currentMessage(game) : items.get(Math.min(itemIndex, items.size() - 1)).description(game.messages);
    }

    private void nativePanel(Game game, SceneCanvas c, int w, int h) {
        Lettering l = game.lettering;
        List<BattleCommand> cmds = commandList();
        int cmdPitch = Lettering.MENU_PITCH;
        int cmdAbove = 0;
        int commandsWidth = 0;
        List<String> cmdLabels = new ArrayList<>();
        for (BattleCommand cmd : cmds) {
            String label = commandLabel(game, cmd);
            String shown = l.textFits(label) ? label.replace("!", "") : label;
            cmdLabels.add(shown);
            commandsWidth += l.textWidth(c, shown) + 12;
            cmdPitch = Math.max(cmdPitch, l.lineHeight(c, shown));
            cmdAbove = Math.max(cmdAbove, l.above(c, shown));
        }
        String epLabel = game.messages.text("battle.stat.ep");
        int partyPitch = Math.max(Lettering.MENU_PITCH, l.lineHeight(c, epLabel));
        int partyAbove = l.above(c, epLabel);
        // Where the energy figures end: further right when the language's label is a long one.
        int epEnd = 158;
        for (Combatant hero : battle.party) {
            epEnd = Math.max(epEnd, 124 + l.textWidth(c, epLabel) + l.textWidth(c, String.valueOf(hero.ep)));
        }
        int width = 84 + epEnd + 14;
        for (Combatant hero : battle.party) {
            String tags = tags(game, hero);
            if (!tags.isEmpty()) {
                width = Math.max(width, 84 + epEnd + 14 + l.textWidth(c, tags));
                partyPitch = Math.max(partyPitch, l.lineHeight(c, tags));
                partyAbove = Math.max(partyAbove, l.above(c, tags));
            }
        }
        // Keep exact 30/40/50px height for 1/2/3 heroes (top = 190/180/170) with a clean divider rule.
        int plateH = cmdPitch + battle.party.size() * partyPitch + 10;
        int top = h - plateH - 4;
        width = Math.min(w - 8, Math.max(width, commandsWidth + 10) + 8);
        l.plate(c, 4, top, width, plateH);
        boolean choosing = mode == Mode.COMMAND || mode == Mode.SKILL || mode == Mode.ITEM
                || mode == Mode.TARGET_FOE || mode == Mode.TARGET_ALLY;
        int y = top + 4;
        if (choosing && battle.actor() != null) {
            int gap = commandsWidth > width - 16 ? 8 : 12;
            int x = 12;
            for (int i = 0; i < cmds.size(); i++) {
                String label = cmdLabels.get(i);
                boolean enabled = cmds.get(i) != BattleCommand.FLEE || battle.canFlee();
                boolean selected = i == command;
                int lw = l.textWidth(c, label);
                if (selected) l.highlight(c, x - 3, y - 2, lw + 6, cmdPitch + 1);
                Lettering.Ink ink = !enabled ? Lettering.Ink.GREY
                        : selected && (mode != Mode.COMMAND || ticks / 8 % 4 != 0) ? Lettering.Ink.YELLOW : Lettering.Ink.WHITE;
                l.level(c, label, x, y + cmdAbove, ink);
                x += lw + gap;
            }
        } else if (!actionKey.isEmpty() && mode == Mode.ANIMATE) {
            l.text(c, game.messages.text(actionKey), 12, y, Lettering.Ink.YELLOW);
        }
        c.fill(8, top + cmdPitch + 5, width - 8, 1, Ui.DIVIDER);
        for (int i = 0; i < battle.party.size(); i++) {
            Combatant hero = battle.party.get(i);
            int ry = top + cmdPitch + 7 + i * partyPitch + partyAbove;
            boolean acting = battle.actor() == hero && choosing;
            Lettering.Ink name = !hero.alive() ? Lettering.Ink.RED : acting ? Lettering.Ink.YELLOW : Lettering.Ink.WHITE;
            l.level(c, hero.displayName(game.messages), 12, ry, name);
            int bx = 84;
            c.fill(bx, ry + 1, 82, 6, Ui.PLATE_INK);
            int fill = hero.maxHp <= 0 ? 0 : (int) Math.round(80.0 * Math.max(0, hero.hp) / hero.maxHp);
            int hpColour = Ui.hpColour(hero.hp, hero.maxHp);
            if (fill > 0) {
                c.fill(bx + 1, ry + 2, fill, 4, hpColour);
                c.fill(bx + 1, ry + 2, fill, 1, Ui.mix(hpColour, 0xFFFFFFFF, 0.35));
            }
            String hp = String.valueOf(Math.max(0, hero.hp));
            l.text(c, hp, bx + 112 - l.textWidth(c, hp), ry, Lettering.Ink.WHITE);
            l.level(c, epLabel, bx + 120, ry, Lettering.Ink.YELLOW);
            String ep = String.valueOf(hero.ep);
            l.text(c, ep, bx + epEnd - l.textWidth(c, ep), ry, Lettering.Ink.WHITE);
            String tags = tags(game, hero);
            if (!tags.isEmpty()) l.level(c, tags, bx + epEnd + 10, ry, Lettering.Ink.YELLOW);
        }
        if (mode == Mode.SKILL) nativeList(game, c, top, skillLabels(game), skillCosts(game), skillEnabled(), skillIndex);
        if (mode == Mode.ITEM) {
            List<Item> items = items(game);
            if (!items.isEmpty()) {
                List<String> labels = new ArrayList<>();
                List<String> counts = new ArrayList<>();
                for (Item item : items) {
                    labels.add(item.label(game.messages));
                    counts.add("x" + game.progress.count(item));
                }
                nativeList(game, c, top, labels, counts, null, Math.min(itemIndex, items.size() - 1));
            }
        }
    }

    private List<String> skillLabels(Game game) {
        List<String> out = new ArrayList<>();
        for (Skill skill : battle.availableSkills()) out.add(skill.label(game.messages));
        return out;
    }

    private List<String> skillCosts(Game game) {
        List<String> out = new ArrayList<>();
        for (Skill skill : battle.availableSkills()) {
            out.add(skill.isTech()
                    ? game.messages.text("battle.stat.tech_cost", Map.of("ep", skill.ep, "members", Integer.bitCount(skill.members)))
                    : game.messages.text("battle.stat.ep_cost", Map.of("ep", skill.ep)));
        }
        return out;
    }

    private List<Boolean> skillEnabled() {
        List<Boolean> out = new ArrayList<>();
        for (Skill skill : battle.availableSkills()) out.add(battle.unusableReasonRef(skill) == null);
        return out;
    }

    private void nativeList(Game game, SceneCanvas c, int bottom, List<String> labels, List<String> right,
            List<Boolean> enabled, int selected) {
        Lettering l = game.lettering;
        int pitch = Lettering.MENU_PITCH + 1;
        int above = 0;
        int width = 0;
        for (int i = 0; i < labels.size(); i++) {
            pitch = Math.max(pitch, l.lineHeight(c, labels.get(i)) + 1);
            above = Math.max(above, l.above(c, labels.get(i)));
            width = Math.max(width, l.textWidth(c, labels.get(i)) + 16 + (right == null ? 0 : l.textWidth(c, right.get(i))));
        }
        int maxRows = Math.max(3, (bottom - 58) / pitch);
        int rows = Math.min(Math.min(8, maxRows), labels.size());
        int first = Math.max(0, Math.min(selected - rows / 2, labels.size() - rows));
        width = Math.min(c.width() - 26, width);
        int plateH = rows * pitch + 8;
        int y = bottom - plateH - 3;
        l.plate(c, 4, y, width + 18, plateH);
        for (int r = 0; r < rows; r++) {
            int i = first + r;
            int ry = y + 5 + r * pitch;
            boolean on = i == selected;
            boolean ok = enabled == null || enabled.get(i);
            if (on) l.highlight(c, 8, ry - 2, width + 10, pitch);
            Lettering.Ink ink = !ok ? Lettering.Ink.GREY : on ? Lettering.Ink.YELLOW : Lettering.Ink.WHITE;
            l.level(c, labels.get(i), 12, ry + above, ink);
            if (right != null) l.level(c, right.get(i), 12 + width - l.textWidth(c, right.get(i)), ry + above, ink);
        }
    }

    private static Lettering.Ink popupInk(int colour) {
        if (colour == Ui.BAD) return Lettering.Ink.RED;
        if (colour == Ui.GOLD) return Lettering.Ink.YELLOW;
        return Lettering.Ink.WHITE;
    }

    private void turnStrip(Game game, SceneCanvas c, int w, int y) {
        List<Combatant> order = battle.turnStrip();
        String round = game.messages.text("battle.round", Map.of("round", Math.max(1, battle.round())));
        int stripH = Math.max(12, game.font.lineHeight(c, round) + 2);
        c.fill(4, y, w - 8, stripH, 0xA0000018);
        int x = 8;
        game.font.shadowed(c, round, x, y + 2, Ui.DIM);
        x += game.font.width(c, round) + 10;
        for (int i = 0; i < order.size() && x < w - 40; i++) {
            Combatant who = order.get(i);
            String label = who.displayName(game.messages);
            int colour = who.isHero() ? 0xFF80C0FF : 0xFFFF9080;
            if (i == 0 && mode != Mode.ANIMATE) colour = Ui.GOLD;
            int lw = game.font.width(c, label);
            if (x + lw > w - 12) break;
            game.font.shadowed(c, label, x, y + 2, colour);
            x += lw + 4;
            if (i < order.size() - 1) {
                game.font.shadowed(c, ">", x, y + 2, Ui.DIM);
                x += 8;
            }
        }
    }

    private void drawHero(Game game, SceneCanvas c, Combatant hero) {
        Look look = looks.get(hero);
        double x = screenX(hero);
        int feet = floorY(hero);
        int pose = ticks < 24 ? Heroes.WALK : Heroes.IDLE;
        if (look.hurt > 0) {
            pose = Heroes.HURT;
            double recoil = Math.sin(Math.PI * Math.min(20, look.hurt) / 20.0);
            x -= recoil * 8.0;
            feet -= (int) Math.round(recoil * 3.0);
        } else if (!hero.alive() && look.shownHp <= 0) pose = Heroes.DOWN;
        else if (look.out > 0.1) pose = hero.hero.id == HeroId.TAILS || hero.superForm ? Heroes.RUN : Heroes.ROLL;
        SceneDraw style = SceneDraw.plain();
        if (flashOn(look.flash)) style = style.withFlash(0xC0FFFFFF);
        if (hero.guarding && hero.alive()) style = style.withTint(0xFFB0C8FF);
        String g = game.heroes.gameFor(field.zone().game, hero.hero.id);
        int superEntry = hero.superForm ? 6 + (int) (ticks / 7 % 3) : -1;
        game.heroes.draw(c, g, hero.hero.id, pose, x, feet, false, ticks, style, superEntry);
        if (hero.shield != null && hero.alive()) ring(c, x, feet - 18, 18, hero.shield.color, ticks);
        statusMarks(game, c, hero, x, feet - 66);
        if (hero.charge != null && hero.charge.alive() && hero.alive()) {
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
        boolean convergence = foe.kind == EnemyKind.CONVERGENCE_ENGINE;
        int fade = convergence ? FINALE_TICKS : (foe.kind.boss ? 70 : 30);
        boolean standing = foe.kind == EnemyKind.KNUCKLES_RIVAL;
        if (!standing && (look.vanished || look.dying >= fade)) return;
        double x = screenX(foe);
        int feet = floorY(foe) + (convergence && look.dying >= 0 ? shakeY() : 0);
        boolean playable = EnemyArt.isPlayableSprite(foe.kind);
        int pose = Heroes.IDLE;
        if (playable) {
            if (look.hurt > 0) {
                pose = Heroes.HURT;
                double recoil = Math.sin(Math.PI * Math.min(20, look.hurt) / 20.0);
                x += recoil * 10.0;
                feet -= (int) Math.round(recoil * 4.0);
            } else if (look.out > 0.1) {
                pose = Heroes.RUN;
            }
        }
        SceneDraw style = SceneDraw.plain();
        if (flashOn(look.flash)) style = style.withFlash(0xD0FFFFFF);
        else if (foe.charging) style = style.withFlash(((int) (100 + 80 * Math.sin(ticks / 4.0)) << 24) | 0xFF3030);
        else if (foe.defDown > 0) style = style.withTint(0xFFD0A0FF);
        if (field.zone().tier == 9 && !foe.kind.boss) style = style.withTint(0xFFE0B0FF);
        if (spot.kind == Field.Kind.ECHO && foe.summoner == null) style = style.withTint(0xFFC8A0FF);
        if (look.dying >= 0) {
            if (convergence) {
                // Keep flash cadence strictly <= 3 Hz (12-tick half-period slow = 2.5 Hz, 10-tick fast = 3.0 Hz).
                if (look.dying < FINALE_PEAK_END) {
                    int half = look.dying < FINALE_SLOW_END ? 12 : 10;
                    if ((look.dying / half) % 2 == 0) style = style.withFlash(0x80FFFFFF);
                }
            } else {
                style = foe.kind.boss && look.dying < fade - 16
                        ? style.withFlash((look.dying / 10) % 2 == 0 ? 0xC0FFFFFF : 0x00FFFFFF)
                        : style.withAlpha(Math.max(0, 1f - look.dying / (float) fade));
            }
        }
        boolean drawShadow = !(convergence && look.dying >= FINALE_PEAK_END);
        if (drawShadow) c.fill((int) x - 12, feet - 2, 24, 4, 0x50000000);
        int height;
        if (convergence && look.dying >= 0) {
            int breakup = look.dying < FINALE_PEAK_END ? -1 : look.dying - FINALE_PEAK_END;
            height = game.enemies.drawConvergenceFinale(c, x, feet, ticks, look.dying, breakup, style);
        } else {
            height = game.enemies.draw(c, foe.kind, x, feet, ticks, style, pose);
        }
        if (convergence && look.dying >= 0) {
            drawBossBursts(game, c);
        } else if (look.dying >= 0 && look.dying < fade) {
            SceneSpriteSet boom = foe.kind.boss ? game.art.sprites("s3k:boss_explosion") : null;
            if (boom == null) boom = game.art.sprites("s3k:explosion");
            if (boom != null && foe.kind.boss) {
                for (int k = 0; k < 3; k++) {
                    int age = (look.dying + k * 5) % 18;
                    int burst = (look.dying + k * 5) / 18 * 3 + k;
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
        boolean showBar = look.dying < 0 && !look.vanished && (foe.alive() || !standing || look.shownHp > 0);
        if (showBar) {
            int bw = Math.max(24, Math.min(60, foe.kind.boss ? 60 : 30));
            game.ui.bar(c, (int) x - bw / 2, feet + 3, bw, 3, look.shownHp, foe.maxHp, Ui.BAD);
            if (foe.alive()) {
                if (foe.stance) {
                    boolean spikes = foe.kind.signature == Kinds.SIG_COUNTER;
                    ring(c, x, feet - height / 2.0, Math.max(20, height / 2 + 6), spikes ? 0xFFC0C0D0 : 0xFF80FFFF, ticks);
                    if (!spikes) c.fill((int) x - height / 2 - 6, feet - height - 6, height + 12, height + 8, 0x3060E0FF);
                }
                if (foe.fuse > 0) {
                    String fuse = String.valueOf(foe.fuse);
                    if (game.lettering.menuReady()) {
                        game.lettering.text(c, fuse, (int) x - game.lettering.textWidth(c, fuse) / 2, feet - height - 12,
                                foe.fuse == 1 && ticks / 6 % 2 == 0 ? Lettering.Ink.RED : Lettering.Ink.YELLOW);
                    } else game.font.shadowed(c, fuse, (int) x - game.font.width(c, fuse) / 2, feet - height - 12,
                            foe.fuse == 1 ? (ticks / 6 % 2 == 0 ? Ui.BAD : Ui.GOLD) : Ui.GOLD);
                }
                statusMarks(game, c, foe, x, feet + 8);
            }
        }
        if (mode == Mode.TARGET_FOE) {
            List<Combatant> foes = battle.livingFoes();
            if (!foes.isEmpty() && foes.get(Math.min(foeIndex, foes.size() - 1)) == foe) {
                game.ui.pointer(c, (int) x, feet - height - 12, ticks);
            }
        }
    }

    private void drawBossBursts(Game game, SceneCanvas c) {
        if (bossBursts.isEmpty()) return;
        SceneSpriteSet bossBoom = game.art.sprites("s3k:boss_explosion");
        if (bossBoom == null) bossBoom = game.art.sprites("s3k:explosion");
        if (bossBoom == null || bossBoom.frameCount() == 0) return;
        for (BossBurst b : bossBursts) {
            int frame = Math.min(bossBoom.frameCount() - 1, b.age() / 3);
            c.draw(bossBoom.frame(frame), (float) (b.x() + shakeX()), (float) (b.y() + shakeY()), SceneDraw.plain());
        }
    }

    private void statusMarks(Game game, SceneCanvas c, Combatant who, double x, int y) {
        if (!who.alive()) return;
        List<String> marks = new ArrayList<>();
        List<Integer> colours = new ArrayList<>();
        if (who.burn > 0) { marks.add(game.messages.text("battle.status.burn")); colours.add(Element.FIRE.color); }
        if (who.soak > 0) { marks.add(game.messages.text("battle.status.wet")); colours.add(Element.WATER.color); }
        if (who.stunned) { marks.add(game.messages.text("battle.status.stun")); colours.add(Element.ELEC.color); }
        if (who.heldBy != null) { marks.add(game.messages.text("battle.status.held")); colours.add(Ui.BAD); }
        if (who.empowered) {
            marks.add(game.messages.text(who.kind != null && who.kind.signature == Kinds.SIG_SUPER
                    ? "battle.status.gold" : "battle.status.rage"));
            colours.add(Ui.GOLD);
        }
        if (game.lettering.menuReady()) {
            int total = 0;
            for (String mark : marks) total += game.lettering.textWidth(c, mark) + 6;
            int px = (int) x - total / 2;
            for (String mark : marks) {
                game.lettering.text(c, mark, px, y, Lettering.Ink.YELLOW);
                px += game.lettering.textWidth(c, mark) + 6;
            }
            return;
        }
        int total = 0;
        for (String mark : marks) total += game.font.width(c, mark) + 4;
        int px = (int) x - total / 2;
        for (int i = 0; i < marks.size(); i++) {
            game.font.shadowed(c, marks.get(i), px, y, colours.get(i));
            px += game.font.width(c, marks.get(i)) + 4;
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
            List<BattleCommand> cmds = commandList();
            List<String> labels = new ArrayList<>();
            List<Boolean> enabled = new ArrayList<>();
            for (BattleCommand cmd : cmds) {
                labels.add(commandLabel(game, cmd));
                enabled.add(cmd != BattleCommand.FLEE || battle.canFlee());
            }
            int pitch = game.ui.rowPitch(c, labels);
            int rows = Math.max(3, 50 / pitch);
            game.ui.list(c, 10, top + 4, 116, rows, labels, enabled, command, null, mode == Mode.COMMAND ? ticks : 0);
        } else if (!actionKey.isEmpty() && mode == Mode.ANIMATE) {
            game.ui.paragraph(c, game.messages.text(actionKey), 12, top + 6, 112, Ui.GOLD, 1, game.lang());
        }
        int px = 136;
        game.ui.window(c, px, top, w - px - 4, 58);
        for (int i = 0; i < battle.party.size(); i++) {
            Combatant hero = battle.party.get(i);
            int y = top + 5 + i * 17;
            boolean acting = battle.actor() == hero && choosing;
            if (acting) c.fill(px + 3, y - 2, w - px - 10, 16, 0x603060C0);
            game.font.draw(c, hero.displayName(game.messages), px + 8, y, hero.alive() ? (acting ? Ui.GOLD : Ui.TEXT) : Ui.BAD);
            game.ui.bar(c, px + 62, y + 2, 70, 4, hero.hp, hero.maxHp, 0);
            game.font.draw(c, hero.hp + "/" + hero.maxHp, px + 136, y, Ui.TEXT);
            game.ui.bar(c, px + 62, y + 8, 70, 2, hero.ep, hero.maxEp, Ui.EP);
            String ep = game.messages.text("battle.stat.ep_cost", Map.of("ep", hero.ep));
            game.font.draw(c, ep, px + 196, y, Ui.EP);
            String tags = tags(game, hero);
            if (!tags.isEmpty()) game.font.draw(c, tags, px + 62, y + 9, Ui.DIM);
        }
        if (mode == Mode.SKILL) drawSkills(game, c, w, top);
        if (mode == Mode.ITEM) drawItems(game, c, w, top);
        String rings = "~ " + game.progress.rings();
        game.font.shadowed(c, rings, w - 8 - game.font.width(c, rings), 28, Ui.GOLD);
    }

    private static String tags(Game game, Combatant hero) {
        StringBuilder out = new StringBuilder();
        if (hero.superForm) out.append(game.messages.text("battle.tag.super")).append(" ");
        if (hero.haste > 0) out.append(game.messages.text("battle.tag.fast")).append(" ");
        if (hero.shield != null) out.append(hero.shield.label(game.messages)).append(" ");
        if (hero.taunt > 0) out.append(game.messages.text("battle.tag.guardian")).append(" ");
        if (hero.defDown > 0) out.append(game.messages.text("battle.tag.def_down")).append(" ");
        return out.toString().trim();
    }

    private void drawSkills(Game game, SceneCanvas c, int w, int top) {
        List<Skill> skills = battle.availableSkills();
        List<String> labels = skillLabels(game);
        List<String> costs = skillCosts(game);
        List<Boolean> enabled = skillEnabled();
        int pitch = game.ui.rowPitch(c, labels);
        int rows = Math.min(skills.size(), Math.max(3, (top - 56) / pitch));
        int height = rows * pitch + 10;
        Skill skill = skills.get(skillIndex);
        TextRef reason = battle.unusableReasonRef(skill);
        String help = reason == null ? skill.description(game.messages) : reason.format(game.messages);
        int helpH = Math.max(22, game.ui.paragraphHeight(c, help, w - 20, 2, game.lang()) + 10);
        int y = top - height - helpH - 4;
        game.ui.window(c, 4, y, 196, height);
        game.ui.list(c, 10, y + 5, 184, rows, labels, enabled, skillIndex, costs, ticks);
        game.ui.window(c, 4, top - helpH - 2, w - 8, helpH);
        game.ui.paragraph(c, help, 10, top - helpH + 3, w - 20, reason == null ? Ui.TEXT : Ui.BAD, 2, game.lang());
    }

    private void drawItems(Game game, SceneCanvas c, int w, int top) {
        List<Item> items = items(game);
        if (items.isEmpty()) return;
        List<String> labels = new ArrayList<>();
        List<String> counts = new ArrayList<>();
        for (Item item : items) {
            labels.add(item.label(game.messages));
            counts.add("x" + game.progress.count(item));
        }
        int pitch = game.ui.rowPitch(c, labels);
        int rows = Math.min(items.size(), Math.max(3, (top - 56) / pitch));
        int height = rows * pitch + 10;
        String help = items.get(Math.min(itemIndex, items.size() - 1)).description(game.messages);
        int helpH = Math.max(22, game.ui.paragraphHeight(c, help, w - 20, 2, game.lang()) + 10);
        int y = top - height - helpH - 4;
        game.ui.window(c, 4, y, 180, height);
        game.ui.list(c, 10, y + 5, 168, rows, labels, null, Math.min(itemIndex, items.size() - 1), counts, ticks);
        game.ui.window(c, 4, top - helpH - 2, w - 8, helpH);
        game.ui.paragraph(c, help, 10, top - helpH + 3, w - 20, Ui.TEXT, 2, game.lang());
    }

    private static final int TALLY_DELAY = 24;

    private Combatant bossFoe() {
        for (Combatant foe : battle.foes) if (foe.kind.boss && foe.summoner == null) return foe;
        return null;
    }

    private void drawResults(Game game, SceneCanvas c, int w, int h) {
        int slide = Math.max(0, 18 - resultsAge) * 18;
        Combatant boss = bossFoe();
        String heading = boss != null
                ? boss.displayName(game.messages)
                : game.messages.text("battle.results.victory");
        if (game.lettering.titleFits(heading.toUpperCase(java.util.Locale.ROOT))) {
            heading = heading.toUpperCase(java.util.Locale.ROOT);
        }
        String sub = boss == null ? "" : game.messages.text("battle.results.defeated");
        if (!sub.isEmpty() && game.lettering.titleFits(sub.toUpperCase(java.util.Locale.ROOT))) {
            sub = sub.toUpperCase(java.util.Locale.ROOT);
        }
        game.results.heading(c, heading, sub, w / 2 + slide, 10);
        int rowsSlide = Math.max(0, 22 - resultsAge) * 18;
        int top = sub.isEmpty() ? 42 : 64;
        List<ResultLine> lines = new ArrayList<>();
        if (tallied) {
            for (Item item : battle.drops()) {
                lines.add(new ResultLine(game.messages.text("battle.results.drop", Map.of("item", item.label(game.messages))), false));
            }
            for (Battle.LevelUp lv : battle.levelUpRecords()) {
                lines.add(new ResultLine(Battle.formatLevelUp(lv.hero(), lv.level(), lv.learned(), game.messages), true));
            }
        }
        int extraH = 0;
        int plateW = Results.rowWidth() + 24;
        for (ResultLine entry : lines) {
            int lw = game.lettering.menuReady()
                    ? game.lettering.textWidth(c, entry.text())
                    : game.font.width(c, entry.text());
            plateW = Math.max(plateW, Math.min(w - 16, lw + 20));
            extraH += game.lettering.menuReady()
                    ? game.lettering.lineHeight(c, entry.text())
                    : game.font.lineHeight(c, entry.text());
        }
        int plateH = 58 + (extraH > 0 ? extraH + 10 : 0);
        int plateX = w / 2 - plateW / 2 + rowsSlide;
        if (game.lettering.menuReady()) game.lettering.plate(c, plateX, top - 4, plateW, plateH);
        else game.ui.window(c, plateX, top - 4, plateW, plateH);
        int left = w / 2 - Results.rowWidth() / 2 + rowsSlide;
        game.results.row(c, game.messages.text("battle.results.exp_bonus"), tallyXp, left, top);
        game.results.row(c, game.messages.text("battle.results.ring_bonus"), tallyRings, left, top + 16);
        c.fill(plateX + 8, top + 33, plateW - 16, 1, Ui.DIVIDER);
        game.results.row(c, game.messages.text("battle.results.total"), tallyTotal, left, top + 36);
        if (!tallied || lines.isEmpty()) return;
        int y = top + 58;
        for (ResultLine entry : lines) {
            String line = entry.text();
            if (game.lettering.menuReady()) {
                game.lettering.text(c, line, w / 2 - game.lettering.textWidth(c, line) / 2, y,
                        entry.highlight() ? Lettering.Ink.YELLOW : Lettering.Ink.WHITE);
                y += game.lettering.lineHeight(c, line);
            } else {
                game.font.shadowed(c, line, w / 2 - game.font.width(c, line) / 2, y,
                        entry.highlight() ? Ui.GOOD : Ui.TEXT);
                y += game.font.lineHeight(c, line);
            }
        }
    }
}
