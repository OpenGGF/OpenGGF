package typinghog.hub;

import com.openggf.mods.scene.DebuggableScene;
import com.openggf.mods.scene.ModScene;
import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneContext;
import com.openggf.mods.scene.SceneLaunch;
import com.openggf.mods.scene.SceneRomArt;
import java.util.List;
import typinghog.audio.Announcer;
import typinghog.audio.VoiceLine;
import typinghog.hub.model.Handoff;
import typinghog.hub.model.Profile;
import typinghog.hub.model.ResultMerge;
import typinghog.hub.model.SchoolMaterial;
import typinghog.hub.model.StoryBook;
import typinghog.play.CourseAssets;
import typinghog.save.ActResult;
import typinghog.save.LaunchIntent;
import typinghog.save.ProfileStore;

/**
 * The hub: Typing of the Hedgehog's startup scene. Title, main menu, the story's chapter map
 * across every supplied ROM, Arcade, Boss Rush and Endless act lists, Tails' Typing School,
 * options and records, and the results screen gameplay returns to.
 *
 * <p>Hand-offs (see {@link Handoff}): starting an act of the running game writes
 * {@code intent.txt} (and the hub's own copy) and calls {@code startStockAct}; an act in another
 * game, or one needing a different team, saves {@code pending.txt} and {@code relaunch}es, and
 * the reopened hub continues straight into it. When the course returns, the hub reads and
 * saves the merged profile before retiring {@code result.txt} and the launch details.
 *
 * <p>Debug commands ({@link #debugJump}): {@code title}, {@code menu}, {@code story[:game]},
 * {@code arcade}, {@code endless}, {@code rush}, {@code school}, {@code drill:NAME},
 * {@code options}, {@code keyboard} (the first-launch layout question), {@code records[:tab]}, {@code results:sample|fail|emerald}, {@code type:TEXT}
 * (typed on the player's behalf next tick), {@code enter}, {@code demo} (a sample profile, all
 * rails treated as built, for screenshots) and {@code save}.
 */
public final class HubScene implements ModScene, DebuggableScene {
    static final String MOD_FOLDER = "saves/mods/typing-of-the-hedgehog/";

    final CourseAssets assets;
    final HubAssets files;

    SceneContext ctx;
    Profile profile = new Profile();
    StoryBook story;
    SchoolMaterial material;
    HubArt art;
    HubFont font;
    HubAudio audio;
    final Controls controls = new Controls();
    /** The announcer's and Tails' voice: one speaker queue, in the profile's VOICE mode. */
    final Announcer announcer = new Announcer();
    String game = "s1";
    List<String> games = List.of();
    SceneLaunch launch;
    Stage stage;
    long ticks;
    long screenTick;
    boolean leaving;
    long leaveTick;
    private Handoff.Pending pendingStart;
    private boolean pendingResult;
    private String waitingResult;
    private ProfileStore store;
    private long pendingAt;
    private String injected = "";
    private boolean injectedAccept;
    private String toast = "";
    private int toastColour;
    private long toastTick = -1000;
    /** Live perfect-word combo carried across acts, relaunches and school drills in this session. */
    int sessionPerfectCombo;

    final TitleScreen title = new TitleScreen();
    final MenuScreen menu = new MenuScreen();
    final StoryScreen storyMap = new StoryScreen();
    final ActListScreen arcade = new ActListScreen(LaunchIntent.Mode.ARCADE);
    final ActListScreen endless = new ActListScreen(LaunchIntent.Mode.ENDLESS);
    final ActListScreen rush = new ActListScreen(LaunchIntent.Mode.BOSS_RUSH);
    final ResultsScreen results = new ResultsScreen();
    final SchoolScreen school = new SchoolScreen();
    final OptionsScreen options = new OptionsScreen();
    final KeyboardScreen keyboardConfirm = new KeyboardScreen();
    /** The guide's layout: the setting, the operating system's reading and the host language. */
    private typinghog.core.KeyboardChoice.Active keyboard =
            typinghog.core.KeyboardChoice.resolve(typinghog.core.KeyboardText.AUTO, null, "en");
    private Character.UnicodeScript typedForeign;
    private long typedForeignTick = -1000;
    final RecordsScreen records = new RecordsScreen();
    Screen screen = title;

    public HubScene(CourseAssets assets, HubAssets files) {
        this(assets, files, new ActResult.ReturnSlot());
    }

    private final ActResult.ReturnSlot returnSlot;

    public HubScene(CourseAssets assets, HubAssets files, ActResult.ReturnSlot returnSlot) {
        this.returnSlot = returnSlot;
        this.assets = assets;
        this.files = files;
    }

    // ---- lifecycle ----------------------------------------------------------------------------

    @Override public void enter(SceneContext ctx) {
        this.ctx = ctx;
        loadProfile(ctx.storage());
        pendingResult = false;
        waitingResult = null;
        if (store.hasImports()) save();
        readKeyboard();
        try {
            story = StoryBook.parse(files.story());
        } catch (RuntimeException damaged) {
            story = StoryBook.parse("");
        }
        material = new SchoolMaterial(assets.lexicon(), files.school());
        art = new HubArt(ctx, files);
        font = new HubFont(files.plateFont(), files.hubGlyphs());
        launch = ctx.currentLaunch();
        SceneRomArt running = ctx.art().rom();
        game = launch != null ? launch.gameId() : running != null ? running.gameId() : "s1";
        games = ctx.art().availableGames();
        audio = new HubAudio(ctx.audio(), game, assets.sounds(game));
        voiceMode();
        stage = art.titleStage(game, (int) (profile.launches() % 97), ctx.width(), ctx.height());

        ActResult result = returnSlot.take(() ->
                ctx.storage().read(ActResult.FILE).map(HubScene::decodeResult).orElse(null));
        pendingResult = result != null;
        Handoff.Pending pending = ctx.storage().read(Handoff.PENDING).map(Handoff.Pending::decode).orElse(null);
        ctx.storage().delete(Handoff.PENDING);
        if (result != null) {
            LaunchIntent launched = ctx.storage().read(Handoff.LAUNCHED).map(HubScene::decodeIntent).orElse(null);
            // A restart between the profile write and result cleanup must not award it twice.
            if (launched != null && profile.alreadyMerged(launched.seed())) {
                retireResult();
                go(title);
                return;
            }
            if (!store.writable()) {
                waitingResult = result.encode() + "\n" + (launched == null ? "" : launched.encode());
            }
            sessionPerfectCombo = result.perfectCombo();
            ResultMerge.Outcome outcome = ResultMerge.merge(profile, result, launched);
            if (launched != null) profile.markMerged(launched.seed());
            Handoff.Rush rushState = ctx.storage().read(Handoff.RUSH).map(Handoff.Rush::decode).orElse(null);
            save();
            results.show(this, outcome, rushState);
            go(results);
        } else if (pending != null && pending.game().equals(game)) {
            // We relaunched for this act: open straight into it after a short card.
            if (!pending.demo()) sessionPerfectCombo = pending.perfectCombo();
            pendingStart = pending;
            pendingAt = 50;
            title.skipIntro();
            go(title);
        } else {
            sessionPerfectCombo = 0;
            go(typinghog.core.KeyboardChoice.needsConfirmation(profile.keyboardConfirmed(), profile.keyboard(),
                    profile.keyboardReading(), languageTag()) ? keyboardConfirm : title);
        }
    }

    @Override public void update(SceneContext ctx) {
        this.ctx = ctx;
        ticks++;
        if (ticks % KEYBOARD_READ_TICKS == 0) readKeyboard();
        controls.begin(ctx, injected, injectedAccept);
        if (controls.foreign() != null) {
            typedForeign = controls.foreign();
            typedForeignTick = ticks;
        }
        injected = "";
        injectedAccept = false;
        if (pendingStart != null) {
            if (ticks >= pendingAt) {
                Handoff.Pending p = pendingStart;
                pendingStart = null;
                start(p.mode(), p.game(), p.zone(), p.act(), profile.stars(p.game(), p.zone(), p.act()) + 1, false,
                        p.demo());
            }
        } else if (!leaving) {
            screen.update(this);
        }
        audio.tick(ticks);
        if (!leaving) announcer.update(ticks, audio::clip);
    }

    @Override public void draw(SceneContext ctx, SceneCanvas c) {
        screen.draw(this, c);
        if (pendingStart != null) drawCard(c, msg(pendingStart.demo() ? "card.demo" : "card.now_entering"),
                stopTitle(pendingStart.game(), pendingStart.zone(), pendingStart.act()));
        long since = ticks - screenTick;
        if (since < 10) Gfx.fade(c, 1 - since / 10f);
        drawLayoutNotice(c);
        if (leaving) Gfx.fade(c, Math.min(1, (ticks - leaveTick) / 30f));
        drawToast(c);
    }

    @Override public void exit(SceneContext ctx) {
        if (audio != null && !leaving) audio.dispose();
        save();
    }

    // ---- navigation ---------------------------------------------------------------------------

    void go(Screen next) {
        screen = next;
        screenTick = ticks;
        controls.consumeTyped();
        next.open(this);
    }

    /** The screen's stable name, for tests and tools. */
    public String screen() { return screen.name(); }

    void loadProfile(com.openggf.mods.ModStorage storage) {
        store = new ProfileStore(storage);
        profile = store.profile();
    }

    void save() {
        if (ctx == null) return;
        if (!store.save(profile)) {
            toast(msg("toast.save_failed"), Gfx.RED);
        } else if (pendingResult) {
            retireResult();
        }
    }

    private void retireResult() {
        if (!ctx.storage().delete(ActResult.FILE) && ctx.storage().list().contains(ActResult.FILE)) {
            toast(msg("toast.save_failed"), Gfx.RED);
            return;
        }
        ctx.storage().delete(Handoff.LAUNCHED);
        pendingResult = false;
    }

    com.openggf.mods.ModMessages messages() { return ctx.messages(); }

    String msg(String id) { return ctx.messages().text(id); }

    String msg(String id, java.util.Map<String, ?> args) { return ctx.messages().text(id, args); }

    /** Queues a voice line (announcer or Tails); silent when VOICE is OFF. */
    void say(VoiceLine line) {
        if (line != null && !leaving) announcer.say(line.clip());
    }

    /** The voice line named {@code name}, or null (lines are generated by the voice bank). */
    static VoiceLine line(String name) {
        try {
            return VoiceLine.valueOf(name);
        } catch (IllegalArgumentException missing) {
            return null;
        }
    }

    /** Applies the profile's VOICE option (MEGA DRIVE, CLEAN or OFF) to the speaker queue. */
    void voiceMode() {
        announcer.mode(Announcer.Mode.parse(profile.voice().name()));
    }

    void toast(String text, int colour) {
        toast = text;
        toastColour = colour;
        toastTick = ticks;
    }

    // ---- keyboard layout ----------------------------------------------------------------------

    /** How often the hub rereads the operating system's layout (the engine throttles too). */
    static final int KEYBOARD_READ_TICKS = 15;

    /**
     * Reads the operating system's layout, keeps it in the profile for the course (which cannot
     * read it), and re-resolves the guide. A host that cannot read layouts clears the reading.
     */
    void readKeyboard() {
        int[] reading = ctx.keyboardLayoutAvailable() ? typinghog.core.KeyLayout.read(ctx::keyCharacter) : null;
        if (profile.keyboardReading(reading)) save();
        refreshKeyboard();
    }

    /** Re-resolves the guide after the setting changed. */
    void refreshKeyboard() {
        keyboard = profile.keyboardLayout(languageTag());
    }

    /** The guide's resolved layout and options label. */
    typinghog.core.KeyboardChoice.Active keyboard() { return keyboard; }

    /** The layout Tails' keyboard and the Typing School's rows follow. */
    typinghog.core.KeyLayout layout() { return keyboard.layout(); }

    /** The host's language (BCP 47), which picks the default layout when the OS layout is unknown. */
    String languageTag() {
        String tag = ctx == null ? null : ctx.messages().languageTag();
        return tag == null ? "en" : tag;
    }

    /** The script the keyboard types when it is not Latin, from the OS reading or recent typing; or null. */
    Character.UnicodeScript foreignScript() {
        if (keyboard.foreign() != null) return keyboard.foreign();
        return ticks - typedForeignTick < 240 ? typedForeign : null;
    }

    /** A strip above the footer while the keyboard types another script. */
    private void drawLayoutNotice(SceneCanvas c) {
        Character.UnicodeScript script = foreignScript();
        if (script == null) return;
        String text = typinghog.ModText.foreignScript(messages(), script);
        HubFont.Block block = font.layout(c, text, c.width() - 16, 1, languageTag(), false, 10);
        int h = block.height() + 6, y = c.height() - 17 - h;
        Gfx.panel(c, 0, y, c.width(), h, 0xF0101830, Gfx.RED);
        font.drawBlockCentred(c, block, c.width() / 2, y + 3, Gfx.WHITE, 1);
    }

    // ---- facts the screens share --------------------------------------------------------------

    int width() { return ctx.width(); }
    int height() { return ctx.height(); }

    boolean available(String g) { return games.contains(g); }

    /** Only forward routes depend on the exact edition of the selected game's ROM. */
    boolean unsupportedRom(String game, int zone, int act) {
        var rail = assets.rail(game, zone, act);
        if (rail == null) return false;
        SceneRomArt rom = art.rom(game);
        return rom == null || !rail.plan().supportsRom(rom.romSha1());
    }

    boolean railed(StoryBook.Stop stop) {
        return assets.playable(stop.game(), stop.zone(), stop.act())
                && !unsupportedRom(stop.game(), stop.zone(), stop.act());
    }

    boolean supports(LaunchIntent.Mode mode, StoryBook.Stop stop) {
        return assets.supports(mode, stop.game(), stop.zone(), stop.act())
                && !unsupportedRom(stop.game(), stop.zone(), stop.act());
    }

    /** Any story act cleared in any game (Arcade, Boss Rush and Endless open with the first). */
    boolean anyCleared() {
        for (String g : List.of("s1", "s2", "s3k")) if (!profile.cleared(g).isEmpty()) return true;
        return false;
    }

    String stopTitle(String g, int zone, int act) {
        StoryBook.Stop stop = story.find(g, zone, act);
        return stop != null ? stop.title() : msg("common.zone_fallback", java.util.Map.of("zone", zone));
    }

    static String gameName(String g) {
        return switch (g) {
            case "s1" -> "SONIC 1";
            case "s2" -> "SONIC 2";
            case "s3k" -> "SONIC 3 & KNUCKLES";
            default -> g.toUpperCase();
        };
    }

    static String gameShort(String g) {
        return switch (g) {
            case "s1" -> "S1";
            case "s2" -> "S2";
            default -> "S3K";
        };
    }

    // ---- hand-offs ----------------------------------------------------------------------------

    /**
     * Starts an act: here when the running game and team fit, otherwise through a relaunch into
     * {@code g} that continues into the act. Returns false (with a notice) when it cannot.
     */
    boolean play(LaunchIntent.Mode mode, String g, int zone, int act, int bossStars) {
        return start(mode, g, zone, act, bossStars, true, false);
    }

    /**
     * The title's attract demo, like an arcade cabinet's: a random railed act from any supplied
     * game, alternating an Arcade run with a boss fight, played by the course's own typist
     * ({@code demo=true}: never fails, Normal, the player's voice choice). It goes through the
     * same hand-off as a real play; the course writes no result, so the hub reopens on the
     * title. Returns false (doing nothing) when no act has a rail yet.
     */
    boolean startDemo() {
        List<StoryBook.Stop> acts = new java.util.ArrayList<>();
        for (StoryBook.Stop stop : story.stops()) if (available(stop.game()) && railed(stop)) acts.add(stop);
        if (acts.isEmpty()) return false;
        long number = profile.nextDemo();
        long seed = Handoff.seed(number * 7919 + profile.launches(), ticks);
        LaunchIntent.Mode requested = Handoff.demoMode(number);
        List<StoryBook.Stop> candidates = acts.stream().filter(stop -> supports(requested, stop)).toList();
        LaunchIntent.Mode mode = candidates.isEmpty() ? LaunchIntent.Mode.ARCADE : requested;
        if (candidates.isEmpty()) candidates = acts;
        StoryBook.Stop stop = candidates.get(Handoff.demoPick(seed, candidates.size()));
        return start(mode, stop.game(), stop.zone(), stop.act(), 1, true, true);
    }

    /**
     * As {@link #play}; a hub reopened by a relaunch never relaunches again for the same act.
     * A {@code demo} launch writes a demo intent and no {@code hub-launch.txt} (nothing to file).
     */
    private boolean start(LaunchIntent.Mode mode, String g, int zone, int act, int bossStars, boolean mayRelaunch,
                          boolean demo) {
        if (pendingResult) {
            // Keep result.txt until a new launch needs the handoff slot.
            if (waitingResult != null) {
                if (!store.defer(waitingResult)) {
                    refuse(msg("toast.save_failed"));
                    return false;
                }
                retireResult();
            } else {
                save();
            }
            if (pendingResult) return false;
        }
        if (!available(g)) {
            refuse(msg("toast.need_rom", java.util.Map.of("game", gameName(g))));
            return false;
        }
        if (unsupportedRom(g, zone, act)) {
            refuse(msg("common.unsupported_rom"));
            return false;
        }
        if (!assets.supports(mode, g, zone, act)) {
            refuse(msg("toast.unsupported_mode", java.util.Map.of("mode", typinghog.ModText.mode(messages(), mode))));
            return false;
        }
        if (!g.equals(game) || !teamFits(g)) {
            if (!mayRelaunch) {
                refuse(msg("toast.switch_team_failed", java.util.Map.of("game", gameName(g))));
                return false;
            }
            if (!ctx.storage().write(Handoff.PENDING,
                    new Handoff.Pending(mode, g, zone, act, demo, demo ? 0 : sessionPerfectCombo).encode())) {
                refuse(msg("toast.save_failed"));
                return false;
            }
            save();
            if (ctx.relaunch(new SceneLaunch(g, Handoff.MAIN_CHARACTER, Handoff.sidekicks(g)))) {
                leave();
                return true;
            }
            ctx.storage().delete(Handoff.PENDING);
            refuse(msg("toast.switch_game_failed", java.util.Map.of("game", gameName(g))));
            return false;
        }
        LaunchIntent intent;
        if (demo) {
            intent = Handoff.demoIntent(mode, g, zone, act, profile, Handoff.seed(profile.demos() * 104729, ticks));
            ctx.storage().delete(Handoff.LAUNCHED);
        } else {
            intent = Handoff.intent(mode, g, zone, act, profile, bossStars, Handoff.seed(profile.nextLaunch(), ticks),
                    sessionPerfectCombo);
        }
        if (!Handoff.prepare(intent, ctx.storage()::write)) {
            ctx.storage().delete(Handoff.LAUNCHED);
            refuse(msg("toast.save_failed"));
            return false;
        }
        save();
        if (ctx.startStockAct(zone, act)) {
            leave();
            return true;
        }
        ctx.storage().delete(LaunchIntent.FILE);
        ctx.storage().delete(Handoff.LAUNCHED);
        refuse(msg("toast.act_cannot_start"));
        return false;
    }

    /** Starts a Boss Rush through {@code bosses} ({@code zone:act}) of {@code g}. */
    boolean startRush(String g, List<String> bosses) {
        if (bosses.isEmpty()) return false;
        Handoff.Rush state = new Handoff.Rush(g, bosses, 0, 0);
        if (!ctx.storage().write(Handoff.RUSH, state.encode())) {
            refuse(msg("toast.save_failed"));
            return false;
        }
        boolean ok = play(LaunchIntent.Mode.BOSS_RUSH, g, state.nextZone(), state.nextAct(),
                profile.stars(g, state.nextZone(), state.nextAct()) + 1);
        if (!ok) ctx.storage().delete(Handoff.RUSH);
        return ok;
    }

    private boolean teamFits(String g) {
        return launch == null || Handoff.teamMatches(g, launch.mainCharacter(), launch.sidekicks());
    }

    private void leave() {
        announcer.clear();
        int id = audio.sfx(HubAudio.Cue.START);
        if (id >= 0) ctx.audio().playSfx(id);
        audio.leaving();
        leaving = true;
        leaveTick = ticks;
    }

    void refuse(String why) {
        audio.cue(HubAudio.Cue.DENIED);
        toast(why, Gfx.RED);
    }

    void quit() {
        audio.leaving();
        leaving = true;
        leaveTick = ticks;
        save();
        ctx.exitToMasterTitle();
    }

    // ---- shared drawing -----------------------------------------------------------------------

    /** The title's set behind a menu, dimmed. */
    void backdrop(SceneCanvas c, float dim) {
        stage.draw(c, ticks);
        c.fill(0, 0, c.width(), c.height(), Gfx.alpha(0xFF060C24, dim));
    }

    /** The heading strip every menu screen shares. */
    void header(SceneCanvas c, String title, String right) {
        Gfx.gradient(c, 0, 0, c.width(), 22, 0xF0183C9C, 0xF00C1E5C);
        c.fill(0, 22, c.width(), 1, Gfx.GOLD);
        c.fill(0, 23, c.width(), 1, 0x80000000);
        boolean hasRight = right != null && !right.isEmpty();
        boolean rightOwn = hasRight && font.covers(right);
        int rightW = hasRight ? font.measure(c, right, 1, rightOwn) : 0;
        boolean titleOwn = font.covers(title);
        int titleScale = titleOwn && (!hasRight || 8 + font.width(title, 2) + 10 + rightW + 8 <= c.width()) ? 2 : 1;
        int titleH = font.height(c, title, titleScale, titleOwn);
        int titleY = titleOwn ? (titleScale == 2 ? 3 : 7) : Math.max(0, (22 - titleH) / 2);
        font.drawOutline(c, title, 8, titleY, Gfx.WHITE, 0xFF0A1440, titleScale, titleOwn);
        if (hasRight) {
            int titleW = font.measure(c, title, titleScale, titleOwn);
            int avail = c.width() - 8 - (8 + titleW + 8);
            String shownRight = avail > 20 && rightW > avail
                    ? font.fitSingleLine(c, right, avail, 1, rightOwn, languageTag()) : right;
            int rightH = font.height(c, shownRight, 1, rightOwn);
            int rightY = rightOwn ? 7 : Math.max(0, (22 - rightH) / 2);
            font.drawRight(c, shownRight, c.width() - 8, rightY, Gfx.GOLD, 1, rightOwn);
        }
    }

    /** The bottom strip's top Y, accommodating taller scripts without clipping the bottom edge. */
    int footerTop(SceneCanvas c, String hint) {
        if (hint == null || hint.isEmpty() || font.covers(hint)) return c.height() - 16;
        int hh = font.height(c, hint, 1, false);
        return c.height() - Math.max(16, Math.min(20, hh - 1));
    }

    /** The bottom strip: what the player has typed, and a hint. */
    void footer(SceneCanvas c, String typed, String hint) {
        int y = footerTop(c, hint);
        int barH = c.height() - y;
        Gfx.gradient(c, 0, y, c.width(), barH, 0xE00C1E5C, 0xF0060C24);
        c.fill(0, y, c.width(), 1, 0xFF5A8CF0);
        String shown = "> " + typed + ((ticks / 16) % 2 == 0 ? "_" : " ");
        font.shadow(c, shown, 6, y + Math.max(3, (barH - HubFont.H) / 2), Gfx.TYPED, 1);
        if (hint != null && !hint.isEmpty()) {
            boolean own = font.covers(hint);
            int leftBound = 6 + font.width(shown, 1) + 8;
            int avail = c.width() - 6 - leftBound;
            String fitted = avail > 20 && font.measure(c, hint, 1, own) > avail
                    ? font.fitSingleLine(c, hint, avail, 1, own, languageTag()) : hint;
            int hh = font.height(c, fitted, 1, own);
            int hy = own ? y + Math.max(3, (barH - HubFont.H) / 2) : Math.min(c.height() - hh, y + Math.max(0, (barH - hh) / 2));
            font.drawRight(c, fitted, c.width() - 6, Math.max(y, hy), own ? Gfx.DIM : 0xFFC0D0EA, 1, own);
        }
    }

    void emeralds(SceneCanvas c, int x, int y, int count) {
        var gem = art.image("emerald");
        for (int i = 0; i < Profile.EMERALDS; i++) {
            int colour = i < count ? HubArt.emeraldColour(i) : 0x60404858;
            if (gem != null) {
                float sparkle = i < count && (ticks / 6 + i * 7) % 40 == 0 ? 1 : 0;
                c.draw(gem, x + i * 11, y, com.openggf.mods.scene.SceneDraw.plain().withTint(colour)
                        .withFlash(sparkle > 0 ? 0x80FFFFFF : 0));
            } else {
                c.fill(x + i * 11 + 2, y + 2, 6, 6, colour);
            }
        }
    }

    void ring(SceneCanvas c, int x, int y, long t) {
        var set = art.ring(game);
        if (set == null || set.frameCount() == 0) {
            Gfx.outline(c, x - 4, y - 4, 8, 8, Gfx.GOLD);
            return;
        }
        int frames = Math.min(4, set.frameCount());
        c.draw(set.frame((int) ((t / 6) % frames)), x, y, com.openggf.mods.scene.SceneDraw.plain());
    }

    private void drawCard(SceneCanvas c, String top, String name) {
        c.fill(0, 0, c.width(), c.height(), 0xC0000010);
        int y = c.height() / 2 - 24;
        Gfx.gradient(c, 0, y, c.width(), 48, 0xF02050D0, 0xF0102870);
        c.fill(0, y, c.width(), 2, Gfx.GOLD);
        c.fill(0, y + 46, c.width(), 2, Gfx.GOLD);
        boolean topOwn = font.covers(top);
        font.drawCentred(c, top, c.width() / 2, topOwn ? y + 8 : y + 4, Gfx.GOLD, 1, topOwn);
        font.drawCentred(c, name.toUpperCase(java.util.Locale.ROOT), c.width() / 2, y + 22, Gfx.WHITE, 2,
                font.covers(name.toUpperCase(java.util.Locale.ROOT)));
    }

    private void drawToast(SceneCanvas c) {
        long age = ticks - toastTick;
        if (toast.isEmpty() || age > 150) return;
        float a = age < 120 ? 1 : 1 - (age - 120) / 30f;
        HubFont.Block block = font.layout(c, toast, c.width() - 32, 1, languageTag(), false, 10);
        int maxW = 0;
        for (String line : block.lines()) maxW = Math.max(maxW, font.measure(c, line, 1, block.ownFont()));
        int w = maxW + 16;
        int h = block.height() + 7;
        int x = (c.width() - w) / 2, y = 30;
        Gfx.panel(c, x, y, w, h, Gfx.alpha(0xF0101830, a), Gfx.alpha(toastColour, a));
        font.drawBlockCentred(c, block, c.width() / 2, y + 4, Gfx.alpha(Gfx.WHITE, a), 1);
    }

    // ---- storage helpers ----------------------------------------------------------------------

    private static ActResult decodeResult(String text) {
        try {
            return ActResult.decode(text);
        } catch (RuntimeException damaged) {
            return null;
        }
    }

    private static LaunchIntent decodeIntent(String text) {
        try {
            return LaunchIntent.decode(text);
        } catch (RuntimeException damaged) {
            return null;
        }
    }

    /** A user word list's size, for the options screen. */
    int userWords() { return assets.lexicon().entries("user").size(); }

    // ---- debug --------------------------------------------------------------------------------

    @Override public boolean debugJump(String command) {
        String[] parts = command.split(":", 2);
        String arg = parts.length > 1 ? parts[1] : "";
        switch (parts[0]) {
            case "title" -> go(title);
            case "menu" -> go(menu);
            case "story" -> {
                if (!arg.isEmpty()) storyMap.chapter(this, arg);
                go(storyMap);
            }
            case "arcade" -> go(arcade);
            case "endless" -> go(endless);
            case "rush" -> go(rush);
            case "school" -> go(school);
            case "drill" -> {
                go(school);
                try {
                    school.start(this, typinghog.hub.model.Drill.valueOf(arg));
                } catch (IllegalArgumentException unknown) {
                    return false;
                }
            }
            case "options" -> go(options);
            case "keyboard" -> go(keyboardConfirm);
            case "records" -> {
                if (!arg.isEmpty()) records.tab(arg);
                go(records);
            }
            case "results" -> {
                results.sample(this, arg);
                go(results);
            }
            case "type" -> injected += arg;
            case "enter" -> injectedAccept = true;
            case "demo" -> demo();
            case "save" -> save();
            default -> {
                return false;
            }
        }
        return true;
    }

    /**
     * A sample profile for screenshots: the shipped forward courses cleared (other stops show as
     * under construction, as in real play), every drill graded so the Final Exam is open, and key
     * stats.
     */
    private void demo() {
        Profile p = new Profile();
        String[][] cleared = {{"s1", "0:2", "6:0"}, {"s2", "0:1", "10:0"}};
        for (String[] row : cleared) {
            for (int i = 1; i < row.length; i++) {
                String[] za = row[i].split(":");
                int z = Integer.parseInt(za[0]), a = Integer.parseInt(za[1]);
                p.clear(row[0], z, a);
                p.awardEmerald(row[0], z, a);
                for (LaunchIntent.Difficulty d : List.of(LaunchIntent.Difficulty.NORMAL)) {
                    for (int k = 0; k < 6; k++) {
                        p.file(Profile.actTable(row[0], z, a, d),
                                new Profile.Entry(42000 - k * 4100 - i * 900, "SABBCD".substring(k, k + 1), 64 - k * 5.5));
                    }
                }
                p.raiseStars(row[0], z, a);
                if (i == 1) p.raiseStars(row[0], z, a);
            }
        }
        p.recordGrade("HOME_ROW", "A");
        p.recordGrade("TOP_ROW", "B");
        p.recordGrade("BOTTOM_ROW", "C");
        p.recordGrade("NUMBERS", "D");
        // A C or better in every drill opens the Final Exam (School.examUnlocked).
        p.recordGrade("RING_RUSH", "B");
        p.recordGrade("SUDDEN_DEATH", "C");
        p.recordGrade("REFLEX", "A");
        p.recordGrade("LONG_WORDS", "B");
        p.recordGrade("PHRASES", "C");
        p.recordGrade("BOSS_TRAINING", "C");
        p.recordGrade("WEAK_KEYS", "B");
        p.keyHits().addEncoded("a:420,s:380,d:360,f:400,g:150,h:170,j:390,k:300,l:310,e:600,t:520,o:480,i:450,"
                + "n:440,r:410,u:220,c:180,m:160,w:140,y:130,p:120,b:90,v:70,k:40,x:20,q:15,z:12,_:900");
        p.keyMisses().addEncoded("q:9,z:7,x:6,p:14,b:8,v:6,y:5,u:3,e:4,t:2,m:7,c:4,w:5");
        p.addTyping(5200, 260, 1040, 24.5);
        p.voice(profile.voice());
        profile = p;
    }
}
