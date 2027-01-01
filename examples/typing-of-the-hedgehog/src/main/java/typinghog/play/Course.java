package typinghog.play;

import com.openggf.camera.Camera;
import com.openggf.game.CanonicalAnimation;
import com.openggf.control.LogicalInputSnapshot;
import com.openggf.control.PlayerInputState;
import com.openggf.game.mode.CourseCheckpoint;
import com.openggf.game.mode.CourseControl;
import com.openggf.game.mode.GameplayFrameController;
import com.openggf.game.rewind.RewindSnapshottable;
import com.openggf.graphics.GraphicsManager;
import com.openggf.level.LevelManager;
import com.openggf.level.objects.ObjectRenderManager;
import com.openggf.level.objects.ObjectServices;
import com.openggf.mods.ModStorage;
import com.openggf.sprites.NativePositionOps;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import java.util.SplittableRandom;
import typinghog.audio.Announcer;
import typinghog.audio.VoiceLine;
import typinghog.core.Scorecard;
import typinghog.core.TypingField;
import typinghog.rails.CombatHandoff;
import typinghog.rails.Rail;
import typinghog.rails.SectionPlan;
import typinghog.save.ActResult;
import typinghog.save.LaunchIntent;

import static org.lwjgl.glfw.GLFW.GLFW_KEY_BACKSPACE;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_DOWN;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_UP;

/**
 * The typed act: drives Sonic along the act's rail, stops him at stands where the
 * {@link Encounter} sends badniks, and runs the act's boss, tally and hand-back to the hub.
 *
 * <p>Determinism: rail rows feed the native step only through {@link #nativeInput}; a stand
 * captures a course checkpoint on entry, lets the world live with Sonic held while the player
 * types for as long as it takes, then restores the checkpoint, so the deterministic run resumes
 * exactly where it stopped. The typing layer never touches native physics, RNG or native object
 * slots: its badniks are {@link Stagehand} records drawn by auxiliary {@link Puppet}s.
 *
 * <p>Debug rewind is off; the controller's state is outside the course partition by design (it
 * survives restores), so its rewind adapter captures nothing useful and returns a constant.
 */
public final class Course implements GameplayFrameController, RewindSnapshottable<Integer> {
    enum Phase { IDLE, ENTRY, COUNTDOWN, RUN, STAND, STAND_CLEAR, BOSS, DYING, TALLY, LEAVING, FAULT }

    /** Native rows each count of the countdown spans (the rail's 180 charge rows in three). */
    static final int FORWARD_COUNTDOWN_BEAT = Rail.COUNTDOWN_ROWS / 3;
    /**
     * Native rows a forward rail's live fight may run before the world holds still: the fight goes
     * on (combat clock) on held rows until victory. The rail builder proves this many rows safe from
     * the stand's conversion with Sonic held, so a fight never outlives its validation.
     */
    static final int FIGHT_NATIVE_CAP = 3600;
    /** Held rows a forward rail waits at its countdown row for the act's presentation to finish. */
    static final int ENTRY_HOLD_LIMIT = 600;
    /** Native unload rows after retiring the stock boss, before the world holds. */
    static final int BOSS_RETIRE_ROWS = 3;
    /** Rows a rail fault shows before the course hands back to the hub. */
    static final int FAULT_ROWS = 180;
    /** Most rows Boss Rush waits for Sonic to land before the boss arrives anyway. */
    static final int BOSS_RUSH_LANDING_ROWS = 600;
    /** Rows a demo word must be on screen before the demo typist starts it. */
    static final int DEMO_REACTION_ROWS = 20;
    /** The demo typist's quicker reaction to a dodge word: a threat is what a player watches for. */
    static final int DEMO_DODGE_REACTION_ROWS = 12;

    static final int START_RINGS = 10;
    /** Rows of invincibility after a No-Fail knockout. */
    static final int NO_FAIL_GRACE_ROWS = 120;
    static final int START_LIVES = 3;
    static final int STAND_CLEAR_ROWS = 50;
    static final int DYING_ROWS = 120;
    /** Directions and jump: the rail's pad bits ({@code AbstractPlayableSprite.INPUT_*}). */
    static final int PAD_BITS = 0x1F;

    private final ModStorage storage;
    private final CourseAssets assets;
    private final Stagehand stagehand;
    private final Homing homing = new Homing();
    private final Hud hud;
    private CourseControl activeCourse;
    private ObjectServices activeServices;
    private int lastPlayerX;
    private int lastPlayerY;

    private Object levelToken;
    private LaunchIntent intent;
    private Rail rail;
    private Rail.Cursor cursor;
    private SectionPlan section;
    private SectionTravel sectionTravel;
    private SectionTravel.Snapshot sectionCheckpoint;
    private SectionFlight sectionFlight;
    private SectionPresentation sectionPresentation;
    private int sectionRespite;
    private static final int SECTION_COUNTDOWN_ROWS = 180;
    private static final int ESCORT_RESPITE_ROWS = 60;
    private static final int FLIGHT_ENTRY_LIMIT = 1800;
    private int nextStand;
    private Phase phase = Phase.IDLE;
    private int phaseRows;
    private TypingField field;
    private Scorecard card;
    private Encounter encounter;
    private int rings;
    private int lives;
    private int previousMask;
    private CourseCheckpoint standCheckpoint;
    /** The pad mask of the row before a stand, so press edges resume exactly after its restore. */
    private int standPreviousMask;
    /** The camera's frozen flag at the stand's capture: the restore puts the captured value back. */
    private boolean standCameraFrozen;
    /** A forward stand's converted native bodies, reacquired and converted again after each restore. */
    private java.util.List<CombatHandoff.Body> standPool = java.util.List.of();
    private java.util.List<LoadedBadnik> standLoaded = java.util.List.of();
    /** Native rows the current forward fight has run (the world holds still past the cap). */
    private int fightNativeRows;
    /** This row advanced the fight on the combat clock: a native row, or a held one past the cap. */
    private boolean combatTick;
    private boolean fightHeld;
    private int entryHoldRows;
    /** Why a forward rail stopped (a native fault or a mismatch), or null. */
    private String fault;
    private boolean paused;
    private boolean titleRequest;
    private boolean advancedThisRow;
    private boolean bossDefeated;
    private int bossArenaX;
    private int bossSonicX = Integer.MIN_VALUE;
    private int bossSonicY = Integer.MIN_VALUE;
    private boolean shield;
    private int slowRows;
    private int invincibleRows;
    private Sounds.MonitorMusic monitorMusic = new Sounds.MonitorMusic();
    private int slowPhase;
    private long rows;
    private SplittableRandom random;
    private SplittableRandom demoRandom;
    private int demoWait;
    private long demoStartRow;
    /** Row each target was first seen on screen, for the demo typist's reaction delay. */
    private final java.util.Map<Integer, Long> demoSeen = new java.util.HashMap<>();
    private typinghog.core.Lexicon.Picker picker;
    private final KeyStats keyStats = new KeyStats();
    private final Announcer announcer = new Announcer();
    private int lastChainCall;

    private final com.openggf.mods.ModMessages messages;

    /** {@code messages} supplies the mod's translated text and the host's language tag. */
    public Course(ModStorage storage, CourseAssets assets, Stagehand stagehand,
                  com.openggf.mods.ModMessages messages) {
        this(storage, assets, stagehand, messages, new ActResult.ReturnSlot());
    }

    private final ActResult.ReturnSlot results;

    public Course(ModStorage storage, CourseAssets assets, Stagehand stagehand,
                  com.openggf.mods.ModMessages messages, ActResult.ReturnSlot results) {
        this.results = results;
        this.storage = storage;
        this.assets = assets;
        this.stagehand = stagehand;
        this.messages = messages;
        this.hud = new Hud(assets, messages);
    }

    com.openggf.mods.ModMessages messages() { return messages; }
    String msg(String id) { return messages.text(id); }
    String msg(String id, java.util.Map<String, ?> args) { return messages.text(id, args); }

    // ---- frame controller ------------------------------------------------------------------

    @Override public boolean beforeTick(CourseControl course, LogicalInputSnapshot live) {
        this.activeCourse = course;
        this.activeServices = course.objectServices();
        refreshPlayerCoords();
        rows++;
        combatTick = false;
        fightHeld = false;
        detectLevel(activeServices);
        if (!active()) return true;
        announcer.update(rows, asset -> activeServices.audioManager().playNamespacedSfx(
                new com.openggf.audio.StreamedMusicPort.SfxRef(TypingIds.MOD, asset)));
        if (phase == Phase.IDLE) enter(Phase.ENTRY);
        String typed = course.typedText();
        // Letters of another script (a non-Latin layout or IME) cannot type English words: show
        // the switch-layout notice and drop them, so they are never misses.
        Character.UnicodeScript foreign = typinghog.core.KeyboardChoice.foreignScript(typed);
        if (foreign != null) {
            hud.foreignScript(foreign);
            typed = typinghog.core.KeyboardChoice.latinOnly(typed);
        }
        boolean backspace = course.keyPressed(GLFW_KEY_BACKSPACE);
        if (intent.demo()) {
            // An attract demo ends on any key (or after its demoRows, 0 for none) and records nothing.
            if (phase == Phase.LEAVING) return false;
            if (!typed.isEmpty() || backspace || course.keyPressed(GLFW_KEY_ENTER) || course.keyPressed(GLFW_KEY_ESCAPE)
                    || (intent.demoRows() > 0 && rows - demoStartRow > intent.demoRows())) {
                releaseSection();
                enter(Phase.LEAVING);
                titleRequest = true;
                return false;
            }
            typed = "";
        }
        if (course.keyPressed(GLFW_KEY_ESCAPE) && phase != Phase.TALLY && phase != Phase.LEAVING) paused = !paused;
        if (paused) {
            hud.pauseInput(this, typed, course.keyPressed(GLFW_KEY_ENTER), course.keyPressed(GLFW_KEY_UP),
                    course.keyPressed(GLFW_KEY_DOWN));
            return false;
        }
        phaseRows++;
        boolean demoRelease = demoRelease();
        typeRow(typed + (demoRelease ? "" : demoTyped()), backspace || demoRelease);
        if (invincibleRows > 0 && monitorMusic.restoreOnExpiry(--invincibleRows)) {
            int id = activeServices.levelManager().getCurrentLevelMusicId();
            if (id >= 0) activeServices.audioManager().playMusic(id);
        }
        if (slowRows > 0 || intent.slowMotion()) {
            if (slowRows > 0) slowRows--;
            // Slow motion advances the native world (and everything on it) every other row; the
            // run is the same sequence of native steps, so it stays deterministic.
            if (phase == Phase.RUN || phase == Phase.STAND || phase == Phase.BOSS || phase == Phase.COUNTDOWN) {
                if ((++slowPhase & 1) == 0) return false;
            }
        }
        advancedThisRow = switch (phase) {
            case ENTRY -> entry(course);
            case COUNTDOWN -> section != null ? sectionCountdown(course) : forwardCountdown(course);
            case RUN -> section != null ? sectionRun(course) : forwardRun(course);
            case STAND, BOSS -> stand(course);
            case STAND_CLEAR -> standClear(course);
            case DYING -> dying(course);
            case TALLY -> tally();
            case FAULT -> faulted();
            case LEAVING, IDLE -> false;
        };
        combatTick = advancedThisRow || fightHeld;
        return advancedThisRow;
    }

    @Override public void afterTick(CourseControl course, boolean advanced) {
        this.activeCourse = course;
        this.activeServices = course.objectServices();
        refreshPlayerCoords();
        if (!active()) return;
        // The wave holds while Sonic is down. A fight runs on the combat clock, which keeps going on
        // the rows the world holds still past the cap.
        if (combatTick && encounter != null && phase != Phase.DYING) encounter.advance(this);
        if (advanced && section == null) watchNative();
        spawnPuppets(activeServices);
    }

    @Override public LogicalInputSnapshot nativeInput(CourseControl course) {
        this.activeCourse = course;
        this.activeServices = course.objectServices();
        if (section != null || cursor == null || intent == null) return LogicalInputSnapshot.neutral();
        boolean railed = (phase == Phase.RUN || phase == Phase.ENTRY || phase == Phase.COUNTDOWN)
                && intent.mode() != LaunchIntent.Mode.BOSS_RUSH;
        int mask = railed ? cursor.next() & PAD_BITS : 0;
        // A stock boss's arena is entered on foot: the walk-in holds right, then coasts to a stop.
        if (phase == Phase.BOSS && bossWalk == Walk.RIGHT) mask = AbstractPlayableSprite.INPUT_RIGHT;
        if (phase == Phase.BOSS && bossWalk == Walk.LEFT) mask = AbstractPlayableSprite.INPUT_LEFT;
        if (phase == Phase.BOSS && bossWalk == Walk.CROUCH) mask = AbstractPlayableSprite.INPUT_DOWN;
        if (phase == Phase.BOSS && bossWalk == Walk.REV) mask = AbstractPlayableSprite.INPUT_DOWN | AbstractPlayableSprite.INPUT_JUMP;
        boolean jumpHeld = (mask & AbstractPlayableSprite.INPUT_JUMP) != 0;
        boolean jumpPrev = (previousMask & AbstractPlayableSprite.INPUT_JUMP) != 0;
        var p1 = PlayerInputState.of(mask, mask & ~previousMask, 0, 0, false, false)
                .withAction(PlayerInputState.Action.A, jumpHeld, jumpHeld && !jumpPrev);
        previousMask = mask;
        return LogicalInputSnapshot.ofPlayers(p1, PlayerInputState.neutral());
    }

    @Override public boolean capturesKeyboardText() { return intent != null; }
    @Override public boolean allowsDebugRewind() { return false; }
    @Override public boolean retainRolling() { return homing.rolling(); }
    @Override public boolean presentationPaused() { return paused; }

    @Override public boolean consumeTitleRequest() {
        boolean requested = titleRequest;
        titleRequest = false;
        return requested;
    }

    @Override public boolean drawScene() {
        return false;
    }

    @Override public boolean drawScene(GraphicsManager graphics, Camera camera, LevelManager levelManager) {
        // Until native entry and our section preparation finish, retain the host's title/level path.
        if (!active() || sectionPresentation == null) return false;
        sectionPresentation.draw(graphics, levelManager, camera);
        return true;
    }

    @Override public void drawOverlay(GraphicsManager graphics, Camera camera, LevelManager levelManager) {
        if (!active()) return;
        hud.draw(this, graphics, camera);
    }

    // ---- rewind adapter: the controller's own state deliberately survives course restores -----

    @Override public String key() { return "typing-course"; }
    @Override public Integer capture() { return 0; }
    @Override public void restore(Integer value) { }

    // ---- phases -----------------------------------------------------------------------------

    private void detectLevel(ObjectServices services) {
        Object token = services.currentLevel();
        if (token == levelToken) return;
        releaseSection();
        homing.release();
        levelToken = token;
        intent = storage.read(LaunchIntent.FILE).map(LaunchIntent::decode).orElse(null);
        storage.delete(LaunchIntent.FILE);
        String game = services.gameModule().getGameCode();
        if (intent != null && !intent.game().equals(game)) intent = null;
        rail = intent == null ? null : assets.rail(game, intent.zone(), intent.act());
        section = intent == null || rail != null ? null : assets.section(game, intent.zone(), intent.act());
        phase = Phase.IDLE;
        phaseRows = 0;
        stagehand.close();
        if (!active()) return;
        // Sonic's keyboard lights the player's layout. The course cannot read the operating
        // system's layout, so it uses the setting and the reading the hub saved in the profile.
        hud.keyboardLayout(new typinghog.save.ProfileStore(storage).profile()
                .keyboardLayout(messages.languageTag()).layout());
        cursor = rail == null ? null : new Rail.Cursor(rail);
        nextStand = 0;
        field = new TypingField(intent.capitals());
        card = new Scorecard(intent.demo() ? 0 : intent.perfectCombo());
        random = new SplittableRandom(intent.seed());
        demoRandom = new SplittableRandom(intent.seed() ^ 0xDE30L);
        demoWait = 30;
        demoStartRow = rows;
        demoSeen.clear();
        picker = assets.lexicon().new Picker(intent.seed() ^ 0x5EED, 48);
        keyStats.clear();
        announcer.clear();
        announcer.mode(Announcer.Mode.parse(intent.voice().name()));
        lastChainCall = 0;
        encounter = null;
        rings = START_RINGS;
        lives = START_LIVES;
        previousMask = 0;
        standCheckpoint = null;
        standPool = java.util.List.of();
        standLoaded = java.util.List.of();
        fightNativeRows = 0;
        entryHoldRows = 0;
        sectionRespite = 0;
        fault = null;
        bossDefeated = false;
        shield = false;
        slowRows = 0;
        invincibleRows = 0;
        monitorMusic = new Sounds.MonitorMusic();
        paused = false;
        services.levelManager().setForceHudSuppressed(true);
    }

    private void enter(Phase next) {
        phase = next;
        phaseRows = 0;
        hud.ready(next == Phase.RUN);
    }

    private boolean active() { return intent != null && (rail != null || section != null); }

    private boolean entry(CourseControl course) {
        if (section != null) return sectionEntry(course);
        if (intent.mode() != LaunchIntent.Mode.BOSS_RUSH) return forwardEntry(course);
        // Boss Rush skips the run: the boss arrives where the act begins, once presentation is
        // ready and Sonic has landed (some acts drop him in), with the pad left alone meanwhile.
        if (!course.presentationReady()) return true;
        var player = camera().getFocusedSprite();
        if (player != null && player.getAir() && phaseRows < BOSS_RUSH_LANDING_ROWS) return true;
        beginStand(course, true);
        return stand(course);
    }

    /**
     * A demo intent's typist plays like a quick human, so a demo shows the badniks: about sixty
     * words a minute, and a new word only once its badnik has been on screen for a third of a
     * second (the locked word's next letter, else the boss quiz's answer, else the most urgent
     * word). It draws on its own random stream so a demo plays the same course a player would.
     */
    /** True when the demo typist can multiplex from {@code locked} into {@code pref} without Backspace. */
    private boolean canMultiplex(TypingField.Target locked, TypingField.Target pref) {
        return locked != null && !locked.interrupt() && pref != null && pref.typeable()
                && pref.interrupt() && pref.progress() == 0 && pref.prompt().lead() != field.expectedChar();
    }

    /**
     * The demo typist backs off a half-typed word (Backspace) once the fight wants another target
     * typed first that cannot be multiplexed into.
     */
    private boolean demoRelease() {
        if (!intent.demo() || field == null || encounter == null || field.locked() < 0) return false;
        int preferred = encounter.preferredTarget();
        if (preferred < 0 || preferred == field.locked() || field.target(preferred) == null) return false;
        if (canMultiplex(field.target(field.locked()), field.target(preferred))) return false;
        int reaction = preferred == encounter.dodgeTarget() ? DEMO_DODGE_REACTION_ROWS : DEMO_REACTION_ROWS;
        return rows - demoSeen.getOrDefault(preferred, rows) >= reaction;
    }

    private String demoTyped() {
        if (!intent.demo() || field == null || demoRandom == null) return "";
        if (encounter != null) {
            for (TypingField.Target t : field.targets()) {
                if (encounter.onScreen(this, t.id())) demoSeen.putIfAbsent(t.id(), rows);
                else demoSeen.remove(t.id());
            }
        }
        TypingField.Target target = field.locked() >= 0 ? field.target(field.locked()) : null;
        int preferred = encounter == null ? -1 : encounter.preferredTarget();
        if (preferred >= 0) {
            TypingField.Target pref = field.target(preferred);
            if (pref != null && pref.typeable()) {
                if (target == null) {
                    target = pref;
                } else if (canMultiplex(target, pref)
                        && rows - demoSeen.getOrDefault(preferred, rows) >= DEMO_DODGE_REACTION_ROWS) {
                    // Multiplex into an incoming dodge word mid-phrase without breaking the phrase.
                    target = pref;
                }
            }
        }
        // A dodge word is typed at reflex speed (a player's hands are already on the keys); every
        // other word keeps the demo's steady pace. The real player's rules are unchanged.
        boolean dodge = target != null && (target.interrupt()
                || (encounter != null && target.id() == encounter.dodgeTarget()));
        if (dodge && demoWait > 3) demoWait = 3;
        if (--demoWait > 0) return "";
        demoWait = dodge ? 2 + demoRandom.nextInt(2) : 9 + demoRandom.nextInt(7);
        if (target == null) {
            target = field.targets().stream().filter(TypingField.Target::typeable)
                    .filter(t -> encounter == null || rows - demoSeen.getOrDefault(t.id(), rows) >= DEMO_REACTION_ROWS)
                    .min(java.util.Comparator.comparingInt(TypingField.Target::urgency)).orElse(null);
        }
        if (target == null) return "";
        String text = target.prompt().typed();
        int progress = target.progress();
        return progress < text.length() ? new String(Character.toChars(text.codePointAt(progress))) : "";
    }

    /** Types one key into the field and lights it on Sonic's keyboard (gold right, red wrong). */
    private TypingField.Event typeKey(int codePoint) {
        TypingField.Event event = field.type(codePoint);
        hud.keyPressed(codePoint, event.kind() != TypingField.Kind.ERROR);
        return event;
    }

    /** Applies the row's typing to whatever is on screen: run tags while running, the stand's targets in a stand. */
    private void typeRow(String typed, boolean backspace) {
        // Between fights there is nothing to type: Sonic leaves the badniks alone.
        if ((phase == Phase.STAND || phase == Phase.BOSS) && encounter != null) {
            if (backspace) encounter.onRelease(this, field.release());
            typed.codePoints().forEach(cp -> encounter.onEvent(this, typeKey(cp), cp));
        } else {
            return;
        }
        if (!field.targets().isEmpty()) card.activeRow();
    }

    private void beginStand(CourseControl course, boolean boss) {
        sectionCheckpoint = sectionTravel == null ? null : sectionTravel.capture();
        standCheckpoint = course.capture();
        standPreviousMask = previousMask;
        standCameraFrozen = camera().getFrozen();
        if (boss) {
            stageBossArena(course);
            frameBossArena();
            if (!genuineBoss()) CombatHandoff.retireBoss(activeServices);
        }
        enter(boss ? Phase.BOSS : Phase.STAND);
        bossWalk = Walk.HELD;
        encounter = boss ? Encounter.boss(this) : Encounter.stand(this, nextStand, standLoaded);
        field.clear();
        hud.banner(boss ? msg("hud.banner.warning") : msg("hud.banner.fight", java.util.Map.of("number", nextStand)),
                boss ? 0xFFFF4040 : 0xFFFFD000);
        play(Sounds.Cue.STAND_START);
        if (boss) {
            playMusic(Sounds.Cue.BOSS_MUSIC);
            say(VoiceLine.ANNOUNCER_BOSS_WARNING);
        } else {
            VoiceLine[] calls = {VoiceLine.ANNOUNCER_STAND_GROUND, VoiceLine.ANNOUNCER_HERE_THEY_COME, VoiceLine.ANNOUNCER_INCOMING};
            say(calls[random.nextInt(calls.length)]);
        }
    }

    /**
     * A genuine boss's walk-in or evasive move: Sonic is released to native control while it
     * lasts. CROUCH holds down; REV holds down and presses jump (a native spindash rev).
     */
    enum Walk { HELD, RIGHT, LEFT, COAST, CROUCH, REV }
    private Walk bossWalk = Walk.HELD;

    /** Sets the genuine boss's walk-in state (held between walks). */
    void walk(Walk walk) { walk(walk, false); }

    /**
     * Sets the walk state; a guarded walk (an evasive run, or the walk back to the fight spot) arms
     * the course's directed row on each native step, so boss contact cannot hurt Sonic while he is
     * on native control. He runs upright, so the row never turns contact into an attack.
     */
    void walk(Walk walk, boolean guarded) { bossWalk = walk; bossWalkGuarded = guarded && walk != Walk.HELD; }
    private boolean bossWalkGuarded;

    private boolean stand(CourseControl course) {
        if (!guardFightWorld(course)) return false;
        if (phase == Phase.BOSS && genuineBoss() && bossWalk != Walk.HELD) {
            if (camera().getFocusedSprite() instanceof AbstractPlayableSprite sonic) sonic.setObjectControlled(false);
            homing.release();
            if (bossWalkGuarded) course.directAttack();
            return fightAdvances();
        }
        if (phase == Phase.BOSS) {
            frameBossArena();
            if (!genuineBoss() && section == null && fightNativeRows < BOSS_RETIRE_ROWS) CombatHandoff.retireBoss(activeServices);
        }
        holdPlayer();
        homing.anchor(camera(), playerX(), playerY());
        // The view holds still for the stand, so homing strikes don't drag the camera around;
        // the stand's restore returns the camera to the rail.
        if (phase != Phase.BOSS || !genuineBoss()) camera().setFrozen(true);
        homing.advance(camera());
        if (section != null) presentSectionFight();
        boolean advances = fightAdvances();
        if (encounter.finished() && !homing.busy()) {
            if (section == null && phase == Phase.BOSS) presentHeldPlayer();
            encounter.clearPickups(this);
            if (phase == Phase.BOSS) {
                bossDefeated = true;
                playMusic(Sounds.Cue.ACT_CLEAR_MUSIC);
                enter(Phase.TALLY);
                hud.beginTally(this);
                return false;
            }
            enter(Phase.STAND_CLEAR);
            hud.banner(msg("hud.banner.wave_clear"), 0xFF60FF60);
            play(Sounds.Cue.STAND_CLEAR);
            say(VoiceLine.ANNOUNCER_WAVE_CLEAR);
        }
        if (section == null && !advances) presentHeldPlayer();
        return advances;
    }

    /** Advances Sonic's animation and DPLC on held forward-rail fight rows (e.g. bosses). */
    private void presentHeldPlayer() {
        if (!(camera().getFocusedSprite() instanceof AbstractPlayableSprite sonic)) return;
        if (sonic.getAnimationManager() != null) {
            sonic.getAnimationManager().update((int) (rows & 0x7fffffff));
        }
    }

    /**
     * Chooses the boss camera and (for forward rails) Sonic's grounded fight mark inside the stock
     * boss arena so Sonic and the boss have balanced framing at both 320px and 400px widths.
     */
    private void stageBossArena(CourseControl course) {
        var camera = camera();
        int width = camera.getWidth();
        int levelMinX = activeServices.currentLevel().getMinX();
        int decodedMaxCamX = Math.max(levelMinX, course.courseMaxX() + 320 - width);
        bossSonicX = Integer.MIN_VALUE;
        bossSonicY = Integer.MIN_VALUE;
        // Decoded maxX and the current arena maxX are native camera origins (+320px art).
        // The typing stage owns a full viewport, rather than the retired native boss's walls.
        bossArenaX = Math.max(levelMinX,
                Math.min(camera.getX(), Math.min(camera.getMaxX(), course.courseMaxX()) + 320 - width));
        if (section != null || intent.mode() == LaunchIntent.Mode.BOSS_RUSH) return;
        // A stock boss is met where the rail ends; the fight walks Sonic into its arena natively.
        if (genuineBoss()) return;

        int leftMark = Math.max(84, width / 4);
        int stagedX = Integer.MIN_VALUE;
        if (intent.game().equals("s2") && intent.zone() == 10) {
            // LevEvents_DEZ_Routine4 (s2.asm:21732-21742): Death Egg Robot arena $680..$740 (512px).
            // Center the viewport inside the 512px chamber so neither bulkhead door crowds the boss.
            bossArenaX = Math.max(0x680, Math.min(decodedMaxCamX, 0x680 + Math.max(0, (512 - width) / 2)));
            stagedX = bossArenaX + leftMark;
        } else if (intent.game().equals("s1") && intent.zone() == 6) {
            // DLE_FZ_Arena (_inc/DynamicLevelEvents.asm:789-796): Final Zone chamber at boss_fz_x=$2450.
            // Stand on the solid floor left of the first bottom cylinder bay (boss_fz_x+$80).
            bossArenaX = Math.max(levelMinX, Math.min(decodedMaxCamX, BossMotion.STOCK_FZ_CAM_X));
            stagedX = BossMotion.STOCK_FZ_CAM_X + 0x38;
        } else if (intent.game().equals("s2") && intent.zone() == 0 && intent.act() == 1) {
            // LevEvents_EHZ2_Routine2 (s2.asm:20428-20443): already inside the stock $28F0..$2940 arena;
            // place Sonic at the left mark facing the right-entering drill car.
            stagedX = bossArenaX + leftMark;
        } else if (intent.game().equals("s1") && intent.zone() == 0 && intent.act() == 2) {
            // DLE_GHZ3_Boss (_inc/DynamicLevelEvents.asm:174-180): keep Sonic and his dodge hop
            // inside the lit stock arena starting at boss_ghz_x=$2960.
            stagedX = Math.max(bossArenaX + leftMark, 0x2960 + 0x58);
        }
        if (stagedX == Integer.MIN_VALUE) return;

        int standingY = playerY();
        if (camera.getFocusedSprite() instanceof AbstractPlayableSprite sonic && sonic.getRolling()) {
            standingY -= sonic.getStandYRadius() - sonic.getRollYRadius();
        }
        var floor = course.checkFloorDistance(stagedX, standingY + 19);
        bossSonicX = stagedX;
        bossSonicY = floor.found() && Math.abs(floor.distance()) <= 96
                ? standingY + floor.distance() : standingY;
    }

    /** Mod-only bounds; the captured native camera/walls return on any course restore. */
    private void frameBossArena() {
        var camera = camera();
        // A stock boss keeps the stock arena: its level events lock the native camera walls and
        // the engine frames them for the view; the boss's own triggers read that camera.
        if (!genuineBoss()) {
            camera.setX((short) bossArenaX);
            camera.setMinX((short) bossArenaX);
            camera.setMaxX((short) (bossArenaX + camera.getWidth() - 320));
            camera.setFrozen(true);
        }
        if (bossSonicX != Integer.MIN_VALUE && !homing.anchored()
                && camera.getFocusedSprite() instanceof AbstractPlayableSprite sonic) {
            NativePositionOps.writeXPosPreserveSubpixel(sonic, bossSonicX);
            NativePositionOps.writeYPosPreserveSubpixel(sonic, bossSonicY);
            refreshPlayerCoords();
        }
    }

    /**
     * Whether a fight row steps the native world. A fight's world lives (Sonic held) for
     * {@link #FIGHT_NATIVE_CAP} native rows, then holds still while the fight goes on; the victory
     * restore undoes all of it either way.
     */
    private boolean fightAdvances() {
        // A forward endpoint needs two native unload rows after retiring its stock boss.
        // Boss Rush stages at act start and holds immediately: its mod camera walls must
        // not run native end-of-act events while startup PLC decoding is still active.
        if (section != null) { fightHeld = true; return false; }
        boolean boss = phase == Phase.BOSS || (encounter != null && encounter.isBoss());
        // The stock boss fights on its own native routine: its world lives until the tally.
        if (boss && genuineBoss()) { fightNativeRows++; return true; }
        int bossNativeCap = intent.mode() == LaunchIntent.Mode.BOSS_RUSH ? 0 : BOSS_RETIRE_ROWS;
        if ((boss && fightNativeRows >= bossNativeCap) || fightNativeRows >= FIGHT_NATIVE_CAP) {
            fightHeld = true;
            return false;
        }
        fightNativeRows++;
        return true;
    }

    private boolean standClear(CourseControl course) {
        if (!guardFightWorld(course)) return false;
        holdPlayer();
        if (phaseRows < STAND_CLEAR_ROWS) return fightAdvances();
        course.restore(standCheckpoint);
        homing.release();
        restoreSection();
        camera().setFrozen(standCameraFrozen);
        if (!reconvert("after stand " + nextStand + "'s victory")) return false;
        previousMask = standPreviousMask;
        stagehand.clear();
        encounter = null;
        hud.flash(0xFFFFFFFF, 12);
        hud.banner(msg("hud.banner.go"), 0xFFFFFFFF);
        say(VoiceLine.ANNOUNCER_GO_GO_GO);
        enter(Phase.RUN);
        if (section != null) { sectionRespite = ESCORT_RESPITE_ROWS; return false; }
        return true;
    }

    private boolean dying(CourseControl course) {
        if (phaseRows < DYING_ROWS) return fightAdvances();
        if (lives <= 0 && !intent.noFail()) {
            finish(false);
            return false;
        }
        course.restore(standCheckpoint);
        homing.release();
        restoreSection();
        camera().setFrozen(standCameraFrozen);
        if (!reconvert("for stand " + nextStand + "'s retry")) return false;
        if (encounter != null && encounter.isBoss() && !genuineBoss()) CombatHandoff.retireBoss(activeServices);
        fightNativeRows = 0;
        previousMask = standPreviousMask;
        stagehand.clear();
        rings = START_RINGS;
        field.clear();
        boolean boss = encounter != null && encounter.isBoss();
        enter(boss ? Phase.BOSS : Phase.STAND);
        if (boss) {
            frameBossArena(); // Restore the stage before choosing body side/home or presenting a row.
            holdPlayer();
        }
        bossWalk = Walk.HELD;
        encounter = boss ? Encounter.boss(this) : Encounter.stand(this, nextStand, standLoaded);
        hud.banner(msg("hud.banner.try_again"), 0xFFFFFFFF);
        return section != null ? fightAdvances() : boss ? fightAdvances() : true;
    }

    // ---- selected native sections ------------------------------------------------------------

    private boolean sectionEntry(CourseControl course) {
        if (course.viewportWidth() != SectionTravel.WIDTH || camera().getHeight() != SectionTravel.HEIGHT)
            return fault("selected sections require a 400x224 view");
        if (activeServices.levelManager().getCurrentZone() != intent.zone() || activeServices.levelManager().getCurrentAct() != intent.act())
            return fault("the selected native act did not load");
        if (!course.presentationReady()) {
            if (phaseRows > FLIGHT_ENTRY_LIMIT) return fault("the selected act's presentation did not become ready");
            return true;
        }
        // A skipped title can already report ready before the first level loop. Let
        // the native owners publish one entry row (including the immutable directed
        // scroll phase) before authoring positions and holding the world.
        if (entryHoldRows == 0) { entryHoldRows = 1; return true; }
        if (!(camera().getFocusedSprite() instanceof AbstractPlayableSprite sonic))
            return fault("selected section has no native Sonic");
        if (section.mode() != SectionPlan.Mode.GROUND && !SectionFlight.ready(course, section)) {
            if (phaseRows > FLIGHT_ENTRY_LIMIT) return fault("native " + section.mode() + " entry was not established");
            return true;
        }
        var cast = assets.cast(intent.game());
        if (section.mode() != SectionPlan.Mode.FINALE && cast.zone(intent.zone(), intent.act()).isEmpty())
            return fault("selected section has no same-zone badnik cast");
        if (section.mode() == SectionPlan.Mode.ESCORT && cast.zone(intent.zone(), intent.act()).stream()
                .anyMatch(species -> species.archetype() != Species.Archetype.DIVER))
            return fault("escort section requires an airborne same-zone cast");
        if (section.mode() != SectionPlan.Mode.ESCORT && cast.boss(intent.zone(), intent.act()) == null)
            return fault("selected section has no boss rig");
        try {
            if (sectionTravel == null && sectionFlight == null) {
                stagehand.sectionArt(SectionArt.prepare(activeServices, intent.game(), intent.zone(), intent.act(),
                        cast, assets.props(intent.game())));
                if (section.mode() == SectionPlan.Mode.GROUND) {
                    sectionTravel = SectionTravel.prepare(activeServices, section, sonic);
                } else {
                    sectionFlight = new SectionFlight(sonic);
                    holdPlayer();
                    camera().setFrozen(true);
                }
            }
            if (sectionTravel != null) {
                sectionTravel.present(sonic, camera());
                // Spatial entry can cross a native event boundary. Let its owner
                // complete legitimate entry initialization before HOLD; the private
                // route remains at its qualified initial pose throughout these rows.
                if (!course.isReadyForDirectedHold()) {
                    if (phaseRows > FLIGHT_ENTRY_LIMIT) return fault("native spatial entry did not settle");
                    return true;
                }
            }
            sectionPresentation = new SectionPresentation();
        } catch (RuntimeException failure) {
            return fault("selected section preparation: " + failure.getMessage());
        }
        if (section.mode() == SectionPlan.Mode.FINALE || intent.mode() == LaunchIntent.Mode.BOSS_RUSH) {
            // Sky Chase has no stock zone boss; its course is four native-flight waves.
            if (section.mode() != SectionPlan.Mode.ESCORT) {
                beginStand(course, true);
                return stand(course);
            }
        }
        enter(Phase.COUNTDOWN);
        say(VoiceLine.ANNOUNCER_GET_READY);
        return false;
    }

    private boolean sectionCountdown(CourseControl course) {
        if (phaseRows < SECTION_COUNTDOWN_ROWS) return false;
        play(Sounds.Cue.STAND_START);
        hud.start();
        enter(Phase.RUN);
        return sectionRun(course);
    }

    private boolean sectionRun(CourseControl course) {
        if (section.mode() == SectionPlan.Mode.ESCORT) {
            holdPlayer();
            sectionFlight.present((AbstractPlayableSprite) camera().getFocusedSprite());
            if (sectionRespite > 0) { sectionRespite--; return false; }
            if (nextStand >= SectionTravel.FIGHTS) {
                playMusic(Sounds.Cue.ACT_CLEAR_MUSIC);
                enter(Phase.TALLY);
                hud.beginTally(this);
                return false;
            }
            nextStand++;
            beginStand(course, false);
            return stand(course);
        }
        try {
            boolean arrived = sectionTravel.advance();
            sectionTravel.present((AbstractPlayableSprite) camera().getFocusedSprite(), camera());
            if (arrived) {
                boolean boss = sectionTravel.view().arrived() > SectionTravel.FIGHTS;
                if (!boss) nextStand++;
                beginStand(course, boss);
                return stand(course);
            }
        } catch (RuntimeException failure) {
            return fault("selected section travel: " + failure.getMessage());
        }
        return false;
    }

    private void restoreSection() {
        if (sectionTravel != null && sectionCheckpoint != null) {
            sectionTravel.restore(sectionCheckpoint);
            sectionTravel.present((AbstractPlayableSprite) camera().getFocusedSprite(), camera());
        } else if (sectionFlight != null) {
            sectionFlight.present((AbstractPlayableSprite) camera().getFocusedSprite());
        }
    }

    /** Homing keeps its standing landing on ground, and returns to the established actor in flight. */
    private void presentSectionFight() {
        if (!(camera().getFocusedSprite() instanceof AbstractPlayableSprite sonic)) return;
        if (!homing.busy()) {
            if (sectionFlight != null) sectionFlight.present(sonic);
            else if (sectionTravel != null) {
                // Retain the boss-facing choice after a volley; travel itself always uses its native facing.
                var facing = sonic.getDirection();
                sectionTravel.present(sonic, camera());
                sonic.setDirection(facing);
                sonic.setRenderFlips(facing == com.openggf.physics.Direction.LEFT, false);
            }
        } else {
            sonic.setObjectMappingFrameControl(false);
            sonic.setAnimationId(sonic.resolveAnimationId(homing.rolling() ? CanonicalAnimation.ROLL : CanonicalAnimation.WAIT));
            if (sonic.getAnimationManager() != null) sonic.getAnimationManager().update((int) (rows & 0x7fffffff));
            sonic.setObjectMappingFrameControl(true);
        }
    }

    private void releaseSection() {
        if (sectionPresentation != null) { sectionPresentation.close(); sectionPresentation = null; }
        if (sectionTravel != null) { sectionTravel.close(); sectionTravel = null; }
        sectionCheckpoint = null;
        sectionFlight = null;
        stagehand.clearSectionArt();
    }

    @Override public void close() {
        releaseSection();
        homing.release();
        announcer.clear();
        stagehand.close();
        intent = null; rail = null; section = null; cursor = null; levelToken = null;
    }

    // ---- forward rails (format 2) ----------------------------------------------------------------

    /**
     * Plays the rail's authored entry rows; at the countdown row, holds the world (no native step,
     * so neither the rail nor the native clocks move) until the act's presentation is ready.
     */
    private boolean forwardEntry(CourseControl course) {
        if (cursor.row() == 0 && phaseRows == 1) {
            if (!rail.plan().supportsRom(course.romSha1())) {
                return fault("this rail was made for another ROM", "common.unsupported_rom");
            }
            String launchFault = launchFault(course);
            if (launchFault != null) return fault(launchFault);
        }
        if (cursor.row() < rail.plan().countdownRow()) return true;
        if (!course.presentationReady()) {
            if (++entryHoldRows > ENTRY_HOLD_LIMIT) return fault("the act's presentation was not ready by the countdown row");
            return false;
        }
        enter(Phase.COUNTDOWN);
        say(VoiceLine.ANNOUNCER_GET_READY);
        return forwardCountdown(course);
    }

    /** The rail's launch profile against the running session; a description of the mismatch, or null. */
    private String launchFault(CourseControl course) {
        String intros = rail.plan().profile().get("intros");
        if (intros != null && intent.game().equals("s3k")) {
            boolean skip = course.skipsActIntros();
            if (skip != intros.equals("skip")) return "this rail needs act intros " + (intros.equals("skip") ? "skipped" : "played");
        }
        String width = rail.plan().profile().get("width");
        if (width != null && course.viewportWidth() != Integer.parseInt(width)) return "this rail needs a " + width + "-pixel view";
        return null;
    }

    /**
     * "3, 2, 1, START!": S1 runs in place under object control; S2 charges its native spindash.
     */
    private boolean forwardCountdown(CourseControl course) {
        int i = cursor.row() - rail.plan().countdownRow();
        boolean heldRun = rail.plan().launch().equals("held-run");
        if (i == 0 || i == FORWARD_COUNTDOWN_BEAT || i == 2 * FORWARD_COUNTDOWN_BEAT) {
            play(heldRun ? Sounds.Cue.REV : Sounds.Cue.LOCK);
        }
        if (i < Rail.COUNTDOWN_ROWS) {
            if (heldRun) typinghog.rails.Launch.holdRun(camera(), rail.plan().burst());
            return true;
        }
        if (heldRun) typinghog.rails.Launch.release(camera(), rail.plan().burst());
        play(Sounds.Cue.STAND_START);
        hud.start();
        enter(Phase.RUN);
        return forwardRun(course);
    }

    private boolean forwardRun(CourseControl course) {
        var plan = rail.plan();
        int row = cursor.row();
        if (row >= plan.endpoint().row()) {
            standPool = java.util.List.of();
            standLoaded = java.util.List.of();
            fightNativeRows = 0;
            beginStand(course, true);
            return stand(course);
        }
        if (nextStand < plan.stands().size() && row >= plan.stands().get(nextStand).row()) {
            Rail.Stand spec = plan.stands().get(nextStand);
            if (row > spec.row()) return fault("passed stand " + spec.id() + "'s row " + spec.row());
            nextStand++;
            var pool = CombatHandoff.pool(activeServices, assets.cast(intent.game())::convertible);
            String mismatch = poolMismatch(spec.pool(), pool);
            if (mismatch != null) return fault("stand " + spec.id() + " at row " + row + ": " + mismatch);
            standPool = pool;
            standLoaded = pool.stream().map(b -> new LoadedBadnik(b.className(), b.x(), b.y(), b.facingRight())).toList();
            fightNativeRows = 0;
            // The checkpoint is the world before the conversion (beginStand captures it); the
            // conversion then takes effect on this row's native step.
            beginStand(course, false);
            CombatHandoff.convert(activeServices, pool);
            return stand(course);
        }
        if (cursor.finished()) return fault("the rail ended before its endpoint");
        return true;
    }

    /** The live pool against the rail's manifest, by class and layout (slots may differ with the clock phase). */
    static String poolMismatch(java.util.List<Rail.Body> expected, java.util.List<CombatHandoff.Body> live) {
        java.util.List<String> want = new java.util.ArrayList<>(expected.stream().map(Rail.Body::key).toList());
        java.util.List<String> got = new java.util.ArrayList<>(live.stream()
                .map(b -> b.className() + "/L" + b.layoutIndex()).toList());
        java.util.Collections.sort(want);
        java.util.Collections.sort(got);
        return want.equals(got) ? null : "the rail expected loaded badniks " + want + " but found " + got;
    }

    /**
     * A forward fight's living world must not touch the held Sonic: the rail builder soaks every
     * stand for {@link #FIGHT_NATIVE_CAP} held rows, but a homing strike moves him through the
     * world. Should a native hazard still hurt (or kill) him, the stand's checkpoint goes back at
     * once, with the same conversion, and the fight carries on; false only when that fails.
     */
    private boolean guardFightWorld(CourseControl course) {
        if (standCheckpoint == null) return true;
        if (!(camera().getFocusedSprite() instanceof AbstractPlayableSprite sonic)) return true;
        if (!sonic.getDead() && !sonic.isHurt()) return true;
        course.restore(standCheckpoint);
        restoreSection();
        camera().setFrozen(standCameraFrozen);
        if (encounter != null && encounter.isBoss() && !genuineBoss()) CombatHandoff.retireBoss(activeServices);
        fightNativeRows = 0;
        return reconvert("after a native hit in stand " + nextStand);
    }

    /** After a stand's restore: the same bodies, by identity, converted again. */
    private boolean reconvert(String when) {
        try {
            CombatHandoff.convert(activeServices, standPool);
            return true;
        } catch (CombatHandoff.Mismatch mismatch) {
            fault("the loaded badniks differ " + when + ": " + mismatch.getMessage());
            return false;
        }
    }

    /** A forward rail's native rows outside fights must be clean: a hurt, death or level change is a rail fault. */
    private void watchNative() {
        if (phase != Phase.RUN && phase != Phase.COUNTDOWN && phase != Phase.ENTRY) return;
        if (!(camera().getFocusedSprite() instanceof AbstractPlayableSprite sonic)) return;
        int row = cursor.row() - 1;
        if (sonic.getDead()) fault("native death at rail row " + row);
        else if (sonic.isHurt()) fault("native hurt at rail row " + row);
        else if (activeServices.levelManager().getCurrentZone() != intent.zone() || activeServices.levelManager().getCurrentAct() != intent.act()) {
            fault("the level changed at rail row " + row);
        }
    }

    /** Stops the rail: shows the fault, then hands back to the hub. */
    private boolean fault(String reason) {
        return fault(reason, section == null ? "hud.banner.rail_fault" : "hud.banner.section_fault");
    }

    private boolean fault(String reason, String banner) {
        if (fault == null) fault = reason;
        homing.release();
        releaseSection();
        enter(Phase.FAULT);
        hud.banner(msg(banner), 0xFFFF4040);
        return false;
    }

    private boolean faulted() {
        if (phaseRows >= FAULT_ROWS) finish(false);
        return false;
    }

    /** The countdown beat (0 to 2) and rows into it, or null outside the countdown. */
    int[] countdownBeat() {
        if (phase != Phase.COUNTDOWN) return null;
        int i = section == null ? Math.max(0, cursor.row() - rail.plan().countdownRow()) : phaseRows;
        return new int[] {i / FORWARD_COUNTDOWN_BEAT, i % FORWARD_COUNTDOWN_BEAT};
    }

    private boolean tally() {
        if (hud.tallyDone(phaseRows)) {
            finish(true);
            return false;
        }
        return false;
    }

    private void finish(boolean cleared) {
        var tally = card.tally(Math.max(0, rings));
        if (cleared) card.add(tally.total());
        var result = new ActResult(intent.mode(), intent.game(), intent.zone(), intent.act(), cleared, card.score(),
                card.wpm(), card.accuracy(), card.bestChain(), card.kills(), card.hitsTaken(), card.rescues(),
                Math.max(0, rings), tally.grade(), tally.total(), cleared && bossDefeated && intent.mode() == LaunchIntent.Mode.STORY,
                keyStats.hits(), keyStats.misses(), card.perfectCombo(), card.bestPerfectCombo());
        if (!intent.demo()) results.put(result, storage::write);
        releaseSection();
        enter(Phase.LEAVING);
        titleRequest = true;
    }

    /** Quits to the hub without clearing the act (pause menu). */
    void quit() {
        paused = false;
        finish(false);
    }

    /** Restarts the current stand from its checkpoint (pause menu). */
    void retryStand() {
        paused = false;
        if (standCheckpoint == null || (phase != Phase.STAND && phase != Phase.BOSS)) return;
        enter(Phase.DYING);
        phaseRows = DYING_ROWS;
    }

    // ---- player ----------------------------------------------------------------------------------

    /** Holds Sonic still while the world lives on; the stand's restore undoes it. */
    private void holdPlayer() {
        if (!(camera().getFocusedSprite() instanceof AbstractPlayableSprite player)) return;
        player.setObjectControlled(true);
        player.setXSpeed((short) 0);
        player.setYSpeed((short) 0);
        player.setGSpeed((short) 0);
    }

    /** Grants a monitor's power. */
    void grant(Pickup.Kind kind) {
        switch (kind) {
            case SHIELD -> { shield = true; play(Sounds.Cue.SHIELD); hud.banner(msg("hud.banner.shield"), 0xFF60C0FF); say(VoiceLine.ANNOUNCER_SHIELD); }
            case SPEED -> { slowRows = 600; hud.banner(msg("hud.banner.slow_motion"), 0xFF60C0FF); say(VoiceLine.ANNOUNCER_SPEED_SHOES); }
            case INVINCIBLE -> { invincibleRows = 600; playMusic(Sounds.Cue.INVINCIBLE_MUSIC); hud.banner(msg("hud.banner.invincible"), 0xFFFFD000); say(VoiceLine.ANNOUNCER_INVINCIBLE); }
            case SUPER_RING -> { addRings(10); hud.banner(msg("hud.banner.super_ring"), 0xFFFFD000); say(VoiceLine.ANNOUNCER_SUPER_RING); }
            case EXTRA_LIFE -> { lives++; playMusic(Sounds.Cue.EXTRA_LIFE_MUSIC); hud.banner(msg("hud.banner.extra_life"), 0xFF60FF60); say(VoiceLine.ANNOUNCER_EXTRA_LIFE); }
            case DECOY, RESCUE -> { }
        }
    }

    boolean invincible() { return invincibleRows > 0; }
    boolean shielded() { return shield; }
    int slowRows() { return slowRows; }

    /** A badnik reached Sonic. */
    void hitSonic() {
        // Only a fighting Sonic can be hit: a hit while he is already down restarted DYING's
        // countdown, so a crowd that kept reaching him held him down for good.
        if (invincibleRows > 0 || (phase != Phase.STAND && phase != Phase.BOSS && phase != Phase.RUN)) return;
        homing.cancel(camera());
        if (shield) {
            shield = false;
            play(Sounds.Cue.HIT);
            hud.banner(msg("hud.banner.shield_lost"), 0xFF60C0FF);
            return;
        }
        card.hitTaken();
        if (rings > 0) {
            int spill = Math.min(rings, 20);
            rings -= spill;
            if (encounter != null) encounter.effects().spill(this, spill);
            play(Sounds.Cue.RING_SPILL);
            say(rings == 0 ? VoiceLine.ANNOUNCER_NO_RINGS : random.nextBoolean() ? VoiceLine.ANNOUNCER_OUCH : VoiceLine.ANNOUNCER_RINGS_LOST);
            hud.banner(msg("hud.banner.ouch"), 0xFFFF6060);
            return;
        }
        if (intent.noFail()) {
            // No-Fail: Sonic shrugs the knockout off, rings refilled and briefly invincible, and
            // the fight goes on. Restarting the whole wave on every knockout made fights loop for
            // minutes (EHZ2 forward capture: one fight ran almost four minutes).
            rings = START_RINGS;
            invincibleRows = NO_FAIL_GRACE_ROWS;
            play(Sounds.Cue.HIT);
            hud.banner(msg("hud.banner.too_slow"), 0xFFFF4040);
            say(VoiceLine.ANNOUNCER_OUCH);
            return;
        }
        lives--;
        play(Sounds.Cue.HIT);
        enter(Phase.DYING);
        hud.banner(msg(lives > 0 ? "hud.banner.too_slow" : "hud.banner.game_over"), 0xFFFF4040);
        say(lives <= 0 ? VoiceLine.ANNOUNCER_GAME_OVER : lives == 1 ? VoiceLine.ANNOUNCER_LAST_LIFE
                : VoiceLine.ANNOUNCER_OUCH);
    }

    /** Queues a voice line through the shared announcer (silent when voice is off). */
    void say(VoiceLine line) {
        if (line != null) announcer.say(line.clip());
    }

    /** Records one cleanly completed word (badnik, boss, dodge or pickup) and rewards every tenth. */
    void recordPerfectWord() {
        int bonus = card.perfectWord();
        if (bonus > 0) {
            hud.perfectCallout(card.perfectCombo(), bonus);
            play(Sounds.Cue.RING);
            // ANNOUNCER_PERFECT speaks "Perfect! Not a single hit!", so only play it while hitless.
            if (card.hitsTaken() == 0) say(VoiceLine.ANNOUNCER_PERFECT);
        }
    }

    /** Calls chain milestones once each as the chain climbs. */
    void chainMilestone(int chain) {
        int[] marks = {10, 20, 30, 50};
        VoiceLine[] calls = {VoiceLine.ANNOUNCER_CHAIN_TEN, VoiceLine.ANNOUNCER_CHAIN_TWENTY,
                VoiceLine.ANNOUNCER_CHAIN_THIRTY, VoiceLine.ANNOUNCER_CHAIN_FIFTY};
        if (chain < lastChainCall) lastChainCall = 0;
        for (int i = 0; i < marks.length; i++) {
            if (chain >= marks[i] && lastChainCall < marks[i]) {
                lastChainCall = marks[i];
                say(calls[i]);
            }
        }
    }

    void addRings(int count) {
        rings += count;
        play(Sounds.Cue.RING);
    }

    /** Plays a cue through the running game's own sound driver (silent when the table lacks it). */
    void play(Sounds.Cue cue) {
        int id = assets.sounds(intent.game()).id(cue);
        if (id >= 0 && activeServices != null) activeServices.audioManager().playSfx(id);
    }

    void playMusic(Sounds.Cue cue) {
        int id = assets.sounds(intent.game()).id(cue);
        if (id >= 0 && activeServices != null) {
            monitorMusic.requested(cue);
            activeServices.audioManager().playMusic(id);
        }
    }

    // ---- a read-only view for tests, captures and debugging ----------------------------------------

    /** One target on screen: its typed form, progress and whether it is locked. */
    public record TargetView(int id, String typed, int progress, boolean locked, boolean typeable) { }

    /** The course at a glance; {@code railRow} is the next program row the rail will play. */
    public record View(String phase, int railRow, int nextStand, int rings, int lives, long score, int chain,
                       int kills, double wpm, java.util.List<TargetView> targets, int visuals, int sprites,
                       boolean paused, int fightNativeRows, int loaded, String fault) { }

    public View view() {
        java.util.List<TargetView> targets = new java.util.ArrayList<>();
        if (field != null) {
            for (var target : field.targets()) {
                targets.add(new TargetView(target.id(), target.prompt().typed(), target.progress(),
                        field.locked() == target.id(), target.typeable()));
            }
        }
        return new View(phase.name(), cursor == null ? -1 : cursor.row(), nextStand, rings, lives,
                card == null ? 0 : card.score(), card == null ? 0 : card.chain(), card == null ? 0 : card.kills(),
                card == null ? 0 : card.wpm(), java.util.List.copyOf(targets), stagehand.all().size(),
                stagehand.all().stream().mapToInt(v -> v.sprites.isEmpty() ? 1 : v.sprites.size()).sum(), paused,
                fightNativeRows, standLoaded.size(), fault);
    }

    public record SectionView(String mode, SectionTravel.View travel) { }
    public SectionView sectionView() {
        return section == null ? null : new SectionView(section.mode().name(), sectionTravel == null ? null : sectionTravel.view());
    }

    // ---- views for the encounter and HUD -------------------------------------------------------

    void spawnPuppets(ObjectServices services) {
        stagehand.syncPuppets(services);
    }

    CourseControl activeCourse() { return activeCourse; }
    /**
     * True when the act's boss is the stock boss object of a forward rail's endpoint, fought on
     * its own native routine ({@link GenuineBoss}); selected sections and Boss Rush have no live
     * stock boss and use the ROM-art puppet ({@link Boss}).
     */
    boolean genuineBoss() {
        return intent != null && section == null && intent.mode() != LaunchIntent.Mode.BOSS_RUSH;
    }
    Camera camera() { return activeServices.camera(); }
    ObjectRenderManager renderManager() { return activeServices.renderManager(); }

    Stagehand stagehand() { return stagehand; }
    CourseAssets assets() { return assets; }
    TypingField field() { return field; }
    Scorecard card() { return card; }
    LaunchIntent intent() { return intent; }
    SplittableRandom random() { return random; }
    typinghog.core.Lexicon.Picker picker() { return picker; }
    KeyStats keyStats() { return keyStats; }
    Hud hud() { return hud; }
    Encounter encounter() { return encounter; }
    int rings() { return rings; }
    int lives() { return lives; }
    long rows() { return rows; }
    boolean paused() { return paused; }
    Phase phase() { return phase; }
    int phaseRows() { return phaseRows; }

    private void refreshPlayerCoords() {
        var sprite = activeServices != null ? activeServices.camera().getFocusedSprite() : null;
        if (sprite != null) {
            lastPlayerX = sprite.getCentreX();
            lastPlayerY = sprite.getCentreY();
        }
    }

    /** Sonic's centre in world pixels. */
    int playerX() {
        try {
            if (activeServices != null && activeServices.camera().getFocusedSprite() != null) {
                lastPlayerX = activeServices.camera().getFocusedSprite().getCentreX();
                return lastPlayerX;
            }
        } catch (IllegalStateException closed) { }
        return lastPlayerX;
    }
    /** Where badniks and the boss aim: Sonic's stand spot while he is away on a homing strike. */
    int anchorX() { return homing.anchored() ? homing.homeX() : playerX(); }
    int anchorY() { return homing.anchored() ? homing.homeY() : playerY(); }
    Homing homing() { return homing; }
    int playerY() {
        try {
            if (activeServices != null && activeServices.camera().getFocusedSprite() != null) {
                lastPlayerY = activeServices.camera().getFocusedSprite().getCentreY();
                return lastPlayerY;
            }
        } catch (IllegalStateException closed) { }
        return lastPlayerY;
    }
}
