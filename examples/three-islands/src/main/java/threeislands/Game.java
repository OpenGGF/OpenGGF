package threeislands;

import com.openggf.mods.ModMessages;
import com.openggf.mods.state.ModSaveSlot;
import com.openggf.mods.state.ModSaveCodec;
import com.openggf.mods.state.ModSaveLoadResult;
import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneContext;
import com.openggf.stageplay.StageplayCutscene;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import threeislands.art.Art;
import threeislands.art.EnemyArt;
import threeislands.art.Font;
import threeislands.art.Heroes;
import threeislands.audio.Audio;
import threeislands.core.EnemyKind;
import threeislands.core.HeroId;
import threeislands.core.Island;
import threeislands.core.Progress;
import threeislands.core.SaveCodec;
import threeislands.core.Story;
import threeislands.core.Zone;
import threeislands.field.Field;
import threeislands.field.Dungeon;
import threeislands.field.DungeonArt;
import threeislands.field.FieldPath;
import threeislands.field.Stage;
import threeislands.screen.BattleScreen;
import threeislands.screen.EndingScreen;
import threeislands.screen.FieldScreen;
import threeislands.screen.LoadingScreen;
import threeislands.screen.Screen;
import threeislands.screen.StoryScreen;
import threeislands.screen.VistaScreen;
import threeislands.screen.TitleScreen;
import threeislands.view.Controls;
import threeislands.view.Ui;

/**
 * Shared services and the story flow. Screens call back into here to move between the title,
 * island maps, fields, battles and story scenes; this class decides what comes next (who joins,
 * which emerald is returned, which island follows) so the rules live in one place.
 */
public final class Game {
    public static final String SAVE = "save.txt";
    public static final String BACKUP = "save.bak";

    public final SceneContext ctx;
    public final ModMessages messages;
    public final Art art;
    public final Heroes heroes;
    public final EnemyArt enemies;
    public final Ui ui;
    public final Font font;
    public final threeislands.view.Results results;
    public final threeislands.view.Lettering lettering;
    public final Audio audio;
    public final Controls controls = new Controls();
    public final Story story;
    public final Cutscenes cutscenes;
    public Progress progress;
    private Screen screen;
    private Screen next;
    private int fade;
    private long ticks;
    /** Per-tick screen states for capture scripting (debug jump {@code trace}); null when off. */
    private StringBuilder trace;
    private final List<Island> missingIslands = new ArrayList<>();
    private Stage cachedStage;
    public enum SaveStatus { ABSENT, VALID, RECOVERED, INCOMPATIBLE, CORRUPT, UNREADABLE }
    private SaveStatus saveStatus = SaveStatus.ABSENT;
    private final ModSaveSlot<Progress> saveSlot;
    private String saveNoticeKey;
    private final java.util.Map<Zone, DungeonArt> dungeonArt = new java.util.EnumMap<>(Zone.class);
    /** The cutscene playing over the game: its story scene, the screen beneath and what follows. */
    private String cutsceneScene;
    private Screen cutsceneBackground;
    private Runnable cutsceneThen;

    public Game(SceneContext ctx, byte[] font, byte[] script) {
        this(ctx, font, script, Cutscenes.none());
    }

    public Game(SceneContext ctx, byte[] font, byte[] script, Cutscenes cutscenes) {
        this.ctx = ctx;
        this.cutscenes = cutscenes;
        this.messages = ctx.messages();
        this.saveSlot = new ModSaveSlot<>(ctx.storage(), SAVE, BACKUP, new ModSaveCodec<>() {
            public ModSaveLoadResult<Progress> decode(String text) {
                if (incompatible(text)) return ModSaveLoadResult.rejected(ModSaveLoadResult.Status.INCOMPATIBLE);
                try { return ModSaveLoadResult.valid(SaveCodec.decode(text)); }
                catch (IllegalArgumentException damaged) { return ModSaveLoadResult.rejected(ModSaveLoadResult.Status.CORRUPT); }
            }
            public String encode(Progress value) { return SaveCodec.encode(value); }
        });
        this.font = new Font(font);
        this.ui = new Ui(this.font);
        this.art = new Art(ctx.art(), this::ticks, ctx.ownerModId());
        this.lettering = new threeislands.view.Lettering(art.has("s3k") ? art.rom("s3k") : null,
                art.has("s2") ? art.rom("s2") : null);
        this.results = new threeislands.view.Results(this.font, lettering);
        this.heroes = new Heroes(art);
        this.enemies = new EnemyArt(art, heroes);
        this.audio = new Audio(ctx);
        this.story = new Story(script);
        this.progress = new Progress(1);
        controls.bind(ctx);
        for (Island island : Island.values()) {
            if (!art.has(island.game)) missingIslands.add(island);
        }
        swap(new TitleScreen(this));
    }

    public static String name(String game) {
        return switch (game) {
            case "s1" -> "Sonic 1";
            case "s2" -> "Sonic 2";
            default -> "Sonic 3 & Knuckles";
        };
    }

    public List<String> notices() {
        List<String> out = new ArrayList<>(missingIslands.size());
        for (Island island : missingIslands) {
            out.add(messages.text("notice.rom_missing", java.util.Map.of("game", name(island.game), "island", island.label(messages))));
        }
        return out;
    }

    public String lang() { return messages.languageTag(); }
    public int width() { return ctx.width(); }
    public int height() { return ctx.height(); }
    public long ticks() { return ticks; }

    /** Capture mode (debug jump {@code quiet}): control hints stay off screen. */
    private boolean quiet;

    public boolean quiet() { return quiet; }

    public void setQuiet() { quiet = true; }

    /** Starts the capture trace: each tick's screen and state, written to storage as trace.txt. */
    public void startTrace() {
        if (trace == null) {
            trace = new StringBuilder();
            audio.logCues(cue -> trace.append(ticks).append(" CUE ").append(cue).append('\n'));
        }
    }
    public Screen screen() { return screen; }

    /** Changes screen with a short fade through black. */
    public void go(Screen target) {
        next = target;
        if (fade > 8) fade = 16 - fade;
    }

    /** Changes screen immediately (overlays such as menus and story over the current view). */
    public void swap(Screen target) {
        screen = target;
        next = null;
        fade = 0;
    }

    public void update() {
        ticks++;
        if (trace != null) {
            trace.append(ticks).append(' ').append(screen.name()).append(' ').append(screen.probe()).append('\n');
            if (ticks % 10 == 0) ctx.storage().write("trace.txt", trace.toString());
        }
        if (saveSlot.pending() && ticks % 120 == 0) flushSave();
        controls.bind(ctx);
        if (next != null) {
            fade = Math.max(1, fade + 1);
            if (fade >= 8) {
                screen = next;
                next = null;
                fade = 8;
            }
            return;
        }
        if (fade > 0 && ++fade >= 16) fade = 0;
        screen.update(this);
    }

    public void draw(SceneCanvas canvas) {
        screen.draw(this, canvas);
        String notice = saveNotice();
        if (notice != null) {
            int lh = font.lineHeight(canvas, notice);
            font.centered(canvas, notice, width() / 2, height() - lh, Ui.BAD);
        }
        if (fade > 0) {
            int alpha = fade <= 8 ? fade * 255 / 8 : (16 - fade) * 255 / 8;
            canvas.fill(0, 0, canvas.width(), canvas.height(), Math.max(0, Math.min(255, alpha)) << 24);
        }
    }

    public boolean transitioning() {
        return next != null;
    }

    // ------------------------------------------------------------------ saves

    public boolean hasSave() {
        return readSave().isPresent();
    }

    public Optional<Progress> readSave() {
        var result = saveSlot.load();
        saveStatus = SaveStatus.valueOf(result.status().name());
        if (saveStatus == SaveStatus.RECOVERED) saveNoticeKey = "save.recovered";
        else if (saveStatus != SaveStatus.ABSENT && saveStatus != SaveStatus.VALID)
            saveNoticeKey = "save.preserved";
        return result.value();
    }

    public SaveStatus saveStatus() { return saveStatus; }
    public String saveNotice() { return saveNoticeKey == null ? null : messages.text(saveNoticeKey); }
    public boolean hasStoredSave() { return saveStatus != SaveStatus.ABSENT; }

    private static boolean incompatible(String text) {
        String header = text.lines().findFirst().orElse("").strip();
        return header.startsWith("three-islands-save ") && !header.equals(SaveCodec.HEADER);
    }

    public boolean save() { return saved(saveSlot.save(progress).saved()); }

    /** Retry the last checkpoint, rather than accidentally saving mid-battle state. */
    public boolean flushSave() { return !saveSlot.pending() || saved(saveSlot.retry().saved()); }

    private boolean saved(boolean success) {
        if (success) { saveStatus = SaveStatus.VALID; saveNoticeKey = null; }
        else saveNoticeKey = saveSlot.writable() ? "save.retrying" : "save.preserved";
        return success;
    }

    // ------------------------------------------------------------------ story flow

    public void newGame() {
        // The title's existing overwrite interaction is the only replacement authorization.
        saveSlot.allowReplacement();
        progress = new Progress(System.nanoTime() ^ 0x7131A5D5L);
        enterZone(firstAvailable(), 0);
    }

    private Zone firstAvailable() {
        for (Zone zone : Zone.values()) {
            if (art.has(zone.game)) return zone;
            skipMissing(zone);
        }
        return Zone.ANGEL_ISLAND;
    }

    private void skipMissing(Zone zone) {
        progress.clear(zone);
        progress.addEmerald(zone.emerald);
        for (var hero : progress.party()) if (hero.level() < zone.level + 1) hero.setLevel(zone.level + 1);
        if (zone.islandIndex >= Island.WEST.ordinal()) progress.join(HeroId.TAILS);
        if (zone == Zone.ANGEL_ISLAND) progress.join(HeroId.KNUCKLES);
    }

    private Zone resumeDestination() {
        if (progress.resumeZone() >= 0) {
            Zone zone = Zone.values()[progress.resumeZone()];
            if (art.has(zone.game)) return zone;
        }
        for (Zone zone : Zone.values()) {
            if (!art.has(zone.game)) { if (!progress.isCleared(zone)) skipMissing(zone); }
            else if (!progress.isCleared(zone)) return zone;
        }
        return firstAvailable();
    }

    public void continueGame(Progress loaded) {
        progress = loaded;
        Zone zone = resumeDestination();
        enterZone(zone, progress.resumeZone() == zone.ordinal() ? progress.resumeX() : 0);
    }

    /** Used by chapter transitions and legacy debug tools; travel always arrives in the world. */
    public void arrive(Island island) {
        for (Zone zone : Zone.values()) {
            if (zone.islandIndex < island.ordinal()) continue;
            if (art.has(zone.game)) { enterZone(zone, 0); return; }
            skipMissing(zone);
        }
    }

    /** The neighbouring field in the world, skipping chapters whose ROM is unavailable. */
    public Zone neighbour(Zone current, int direction) {
        for (int i = current.ordinal() + direction; i >= 0 && i < Zone.values().length; i += direction) {
            if (art.has(Zone.values()[i].game)) return Zone.values()[i];
        }
        return null;
    }

    public boolean canTravelForward(Zone current) {
        Zone next = neighbour(current, 1);
        if (next == null) return false;
        if (!progress.isCleared(current)) return false;
        return next.island() == current.island() || progress.islandComplete(current.island());
    }

    public boolean chapterBossReady(Zone zone) {
        List<Zone> chapter = Zone.of(zone.island());
        if (chapter.get(chapter.size() - 1) != zone) return true;
        for (Zone earlier : chapter) if (earlier != zone && !progress.isCleared(earlier)) return false;
        return true;
    }

    /** Walking is the only travel UI. Every onward trail is held by its local anchor; backtracking remains open. */
    public boolean travel(FieldScreen from, boolean forward) {
        Zone current = from.zone();
        if (forward && !canTravelForward(current)) return false;
        Zone destination = neighbour(current, forward ? 1 : -1);
        if (destination == null) return false;
        if (forward) for (int i = current.ordinal() + 1; i < destination.ordinal(); i++) skipMissing(Zone.values()[i]);
        enterZone(destination, forward ? 0 : -1);
        return true;
    }

    /** A short scene begins after the player walks into an arrival, over the live field. */
    public void fieldEntrance(FieldScreen field) {
        Zone zone = field.zone();
        String arrive = zone.island().key() + "-arrive";
        boolean arriving = !progress.seen(arrive) && story.has(arrive);
        boolean scenes = arriving || (story.has(zone.key + "-enter") && !progress.seen(zone.key + "-enter"));
        // Arrival scenes are staged side-on on the act itself, after its title card if it has one.
        List<HeroId> cast = new ArrayList<>();
        for (var hero : progress.party()) cast.add(hero.id);
        if (arriving && zone.island() == Island.WEST && !cast.contains(HeroId.TAILS)) cast.add(HeroId.TAILS);
        VistaScreen vista = scenes ? VistaScreen.create(this, field, cast) : null;
        Screen stage = vista != null ? vista : field;
        Runnable zoneScene = () -> playStory(zone.key + "-enter", stage, () -> {
            save();
            swap(field);
        });
        Runnable run = arriving ? () -> playStory(arrive, stage, () -> {
            joinFor(zone.island());
            zoneScene.run();
        }) : zoneScene;
        if (vista != null) {
            vista.then(run);
            swap(vista);
        } else run.run();
    }

    /** Tails joins on West Side Island; Knuckles joins after the Angel Island rivalry. */
    private void joinFor(Island island) {
        if (island == Island.WEST) progress.join(HeroId.TAILS);
        if (island.ordinal() > Island.ANGEL.ordinal()) {
            progress.join(HeroId.TAILS);
            progress.join(HeroId.KNUCKLES);
        }
    }

    /**
     * Plays a story scene over {@code background} (or the current screen), then runs
     * {@code then}. Scenes already seen are not repeated; missing scenes are skipped.
     */
    public void playStory(String scene, Screen background, Runnable then) {
        boolean cutscene = hasCutscene(scene);
        if ((!cutscene && !story.has(scene)) || progress.seen(scene)) {
            then.run();
            return;
        }
        progress.markSeen(scene);
        if (cutscene) playCutscene(scene, background, then);
        else swap(new StoryScreen(this, story.scene(scene), background == null ? screen : background, then));
    }

    /**
     * True when {@code scene} is performed as a Stageplay cutscene rather than written dialogue. The
     * cutscenes speak English only, so players in any other language get the translated written scene.
     */
    public boolean hasCutscene(String scene) {
        return cutscenes.has(scene) && (!story.has(scene) || messages.languageTag().startsWith("en"));
    }

    /**
     * Plays the cutscene that performs {@code scene} full-screen; the game is not updated or drawn
     * until {@link #stageplayEnded} runs {@code then}. Nothing is saved while it plays: the scene is
     * marked seen in memory only, so quitting mid-cutscene replays it from the last checkpoint.
     */
    public void playCutscene(String scene, Screen background, Runnable then) {
        if (cutsceneScene != null) throw new IllegalStateException("Cutscene " + cutsceneScene + " is still playing");
        StageplayCutscene cutscene = cutscenes.get(scene);
        cutsceneScene = scene;
        cutsceneBackground = background == null ? screen : background;
        cutsceneThen = then;
        log("STAGEPLAY start " + scene + " " + Cutscenes.scenes().getOrDefault(scene, "?"));
        ctx.playStageplay(cutscene, true);
    }

    /** A cutscene ended: the story carries on, or plays the written scene if it could not start. */
    public void stageplayEnded(StageplayCutscene.Result result) {
        String scene = cutsceneScene;
        Screen background = cutsceneBackground;
        Runnable then = cutsceneThen;
        if (scene == null) throw new IllegalStateException("No cutscene was playing: " + result.asset());
        cutsceneScene = null;
        cutsceneBackground = null;
        cutsceneThen = null;
        log("STAGEPLAY end " + scene + " " + result.outcome() + " " + result.frames()
                + (result.failure().isEmpty() ? "" : " " + result.failure()));
        if (trace != null) ctx.storage().write("trace.txt", trace.toString());
        if (result.outcome() == StageplayCutscene.Outcome.FAILED && story.has(scene)) {
            swap(new StoryScreen(this, story.scene(scene), background, then));
        } else {
            then.run();
        }
    }

    /** The story scene whose cutscene is playing, or null. */
    public String cutscenePlaying() {
        return cutsceneScene;
    }

    private void log(String line) {
        if (trace != null) trace.append(ticks).append(' ').append(line).append('\n');
    }

    /** Plays a scene even when already seen (village talk). */
    public void replayStory(String scene, Screen background, Runnable then) {
        if (!story.has(scene)) {
            then.run();
            return;
        }
        swap(new StoryScreen(this, story.scene(scene), background == null ? screen : background, then));
    }

    /** Loads a zone (level kit, route, block pictures and foes) behind a loading screen. */
    public void enterZone(Zone zone, int checkpoint) {
        Screen under = screen instanceof FieldScreen ? screen : null;
        go(new LoadingScreen(this, zone, under, stage -> openField(zone, checkpoint, stage)));
    }

    private void openField(Zone zone, int checkpoint, Stage stage) {
        if (stage == null) throw new IllegalStateException("The starting field requires its configured ROM");
        boolean inside = progress.resumeDungeon() && progress.resumeZone() == zone.ordinal();
        progress.setIsland(zone.island());
        Field field = new Field(zone, stage.path);
        field.restore(progress);
        if (checkpoint > 0) field.resumeAtCamp(checkpoint);
        else if (checkpoint == -1) field.setPosition(field.exitX() - 32, 336);
        progress.setResume(zone, checkpoint == -1 ? 2 : checkpoint == 2 || checkpoint == 3 ? checkpoint : checkpoint > 0 ? 1 : 0);
        FieldScreen outside = new FieldScreen(this, stage, field);
        swap(outside);
        if (inside) enterDungeon(outside);
        else { outside.playMusic(this); save(); }
    }

    /** The stage for a zone, reusing the last one built. */
    public Stage stage(Zone zone) {
        if (cachedStage != null && cachedStage.zone == zone) return cachedStage;
        var kit = art.kit(zone);
        if (kit == null) return null;
        FieldPath path = Stage.route(zone, kit);
        cachedStage = new Stage(zone, kit, path, art.rom(zone.game));
        return cachedStage;
    }

    /** A boss is beaten: return its emerald, play the clear scene, then move the story on. */
    public void zoneCleared(Zone zone, Screen background) {
        zoneCleared(zone, background, background);
    }

    /**
     * As {@link #zoneCleared(Zone, Screen)}, playing the clear scene over {@code stage} (the won
     * battle's arena, so the cast stays on the act where they fought) and returning to
     * {@code background} afterwards.
     */
    public void zoneCleared(Zone zone, Screen background, Screen stage) {
        boolean emerald = zone.emerald >= 0 && (progress.emeralds() & (1 << zone.emerald)) == 0;
        progress.addEmerald(zone.emerald);
        progress.completeChapter(zone);
        if (background instanceof FieldScreen field) field.field().restore(progress);
        progress.setResume(zone, 2);
        if (zone == Zone.ANGEL_ISLAND) progress.join(HeroId.KNUCKLES);
        progress.restAll();
        if (emerald) audio.jingle(threeislands.audio.Audio.MUS_EMERALD);
        save();
        playStory(zone.key + "-clear", stage, () -> {
            if (zone == Zone.DEATH_EGG) {
                progress.setFinished(true);
                save();
                playStory("ending", stage, () -> go(new EndingScreen(this)));
            } else {
                save();
                swap(background);
            }
        });
    }

    /** Opens a battle against {@code group} where the party stands. */
    public void battle(FieldScreen field, Field.Spot spot, List<EnemyKind> group) {
        swap(new BattleScreen(this, field, spot, group, null));
    }

    /**
     * A battle whose story scene {@code intro} plays first. Written dialogue plays on the battle's own
     * stage before the first turn; a cutscene plays from the field and hands over to the battle when it
     * ends, so the arena never shows before it. The battle still keeps its intro: having been seen, it
     * only holds the first turn while the fighters take their places, as it does after dialogue.
     */
    public void battle(FieldScreen field, Field.Spot spot, List<EnemyKind> group, String intro) {
        if (intro != null && hasCutscene(intro) && !progress.seen(intro)) {
            playStory(intro, field, () -> swap(new BattleScreen(this, field, spot, group, intro)));
            return;
        }
        swap(new BattleScreen(this, field, spot, group, intro));
    }

    /** Each story landmark has an independent interior, with its own ROM artwork. */
    public void enterDungeon(FieldScreen outside) {
        Dungeon dungeon = Dungeon.of(outside.zone());
        DungeonArt graphics = dungeonArt.computeIfAbsent(outside.zone(), ignored -> {
            var kit = art.kit(dungeon.zone().game, dungeon.artZone(), dungeon.artAct());
            if (kit == null) throw new IllegalStateException("Missing interior kit for " + dungeon.label());
            return new DungeonArt(kit, dungeon);
        });
        Field inside = new Field(outside.zone(), outside.stage().path, dungeon);
        inside.restore(progress);
        FieldScreen room = new FieldScreen(this, outside.stage(), inside, graphics, outside);
        progress.setResume(outside.zone(), 1);
        progress.setResumeDungeon(true);
        save();
        room.playMusic(this);
        playStory(outside.zone().key + "-dungeon-enter", room, () -> swap(room));
    }

    public void leaveDungeon(FieldScreen room) {
        FieldScreen outside = room.overworld();
        if (outside == null) throw new IllegalStateException("Dungeon lost its entrance");
        outside.field().restore(progress);
        outside.playMusic(this);
        var entrance = outside.field().entrance();
        outside.field().setPosition(entrance.homeX, entrance.homeY + 24);
        progress.setResume(outside.zone(), 1);
        save();
        if (outside.zone() == Zone.GREEN_HILL && room.field().dungeonComplete()) {
            playStory("ghz-rescue", outside, () -> { save(); swap(outside); });
        } else swap(outside);
    }

    /** Collecting the inner-room discovery advances its journal entry and grants rewards once. */
    public void completeDungeon(FieldScreen room, Field.Spot relic) {
        Field field = room.field();
        if (!field.relicReady()) return;
        boolean first = !progress.seen(field.zone.key + "-field-memory");
        field.complete(progress, relic);
        if (first) {
            for (var hero : progress.party()) if (hero.level() < field.zone.level + 1) hero.setLevel(field.zone.level + 1);
            progress.addItem(threeislands.core.Item.SUPER_RING, 2);
        }
        progress.restAll();
        progress.setResume(field.zone, 1);
        progress.setResumeDungeon(true);
        save();
        swap(room);
    }

    public void title() {
        audio.fadeOut();
        go(new TitleScreen(this));
    }
}
