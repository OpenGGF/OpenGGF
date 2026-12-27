package sonicbros.ui;

import com.openggf.mods.ModMessages;
import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneContext;
import com.openggf.mods.scene.SceneDraw;
import com.openggf.mods.scene.SceneImage;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import sonicbros.content.Roster;
import sonicbros.content.SelectPose;
import sonicbros.content.Stages;
import sonicbros.input.Controls;
import sonicbros.sim.Rules;
import sonicbros.view.Art;
import sonicbros.view.BigFont;
import sonicbros.view.FighterArt;
import sonicbros.view.StageBuilder;

/**
 * Everything the screens share for one visit to the scene: input, art, rules, the four player
 * slots, records, built stages, music and the fade between screens.
 */
public final class Game {
    public static final int MUS_TITLE = 0x25;        // mus_TitleScreen
    public static final int MUS_MENU = 0x2D;         // mus_CompetitionMenu
    public static final int MUS_SELECT = 0x2F;       // mus_DataSelect
    public static final int MUS_RESULTS = 0x29;      // mus_GotThroughAct
    public static final int MUS_INVINCIBLE = 0x2C;   // mus_Invincibility
    public static final int MUS_SUDDEN = 0x30;       // mus_FinalBoss
    public static final int SFX_MOVE = 0x5B;         // sfx_Switch
    public static final int SFX_ACCEPT = 0x63;       // sfx_Starpost
    public static final int SFX_BACK = 0xB2;         // sfx_Error
    public static final int SFX_JOIN = 0x33;         // sfx_RingRight

    public final SceneContext ctx;
    public final Art art;
    public final FighterArt fighterArt;
    public final BigFont font = new BigFont();
    public final Controls controls = new Controls();
    public final Rules rules = new Rules();
    private final boolean rulesWritable;
    public final Roster roster = new Roster();
    public final Stages stages = new Stages();
    public final Records records = new Records();
    public final Settings settings = new Settings();
    public final Slot[] slots = new Slot[4];
    private final Map<Integer, StageBuilder.Built> built = new HashMap<>();
    private final Map<String, Optional<SelectPose>> victoryPoses = new HashMap<>();
    public Screen screen;
    private Screen next;
    private int fade;
    private int fadeDir;
    public long ticks;
    private int music = -1;
    public int lastStage = -1;
    public long seed;
    /** The announcer's and fighters' one voice channel. */
    public final VoiceChannel voices;
    private long goTick;
    /** Debug: fighters start in Super form (captures of the Super sprites). */
    public boolean debugSuper;
    /** Debug: battles write a log of their big moments to {@code matchlog.txt} (capture scouting). */
    public boolean debugLog;

    public Game(SceneContext ctx) {
        this(ctx, VoiceClips.none());
    }

    public Game(SceneContext ctx, VoiceClips clips) {
        this.ctx = ctx;
        this.voices = new VoiceChannel(clips::ticks, id -> ctx.audio().playSfx(id));
        this.art = new Art(ctx.art().rom());
        font.useRom(ctx.art().rom());
        this.fighterArt = new FighterArt(art);
        for (int i = 0; i < 4; i++) slots[i] = new Slot();
        var storedRules = ctx.storage().read("rules.txt");
        rulesWritable = storedRules.isPresent() || !ctx.storage().list().contains("rules.txt");
        rules.load(storedRules.orElse(null));
        records.load(ctx.storage());
        settings.load(ctx.storage());
        voices.setAllowed(settings::allows);
        seed = System.nanoTime();
    }

    public int width() { return ctx.width(); }

    public int height() { return ctx.height(); }

    public ModMessages messages() {
        ModMessages m = ctx == null ? null : ctx.messages();
        return m == null ? BrosMessages.fallback() : m;
    }

    public void saveRules() { if (rulesWritable) ctx.storage().write("rules.txt", rules.save()); }

    public void saveSettings() { settings.save(ctx.storage()); }

    // ------------------------------------------------------------------ screens

    /** Fades to {@code s}. */
    public void go(Screen s) {
        if (next != null) return;
        next = s;
        fadeDir = 1;
        goTick = ticks;
    }

    /** Switches immediately (debug jumps). */
    public void jump(Screen s) {
        next = null;
        fade = 0;
        fadeDir = 0;
        // A jump runs between updates (scene entry, debug jumps), so lines its screen says start
        // with the next tick; anything still waiting belongs to the screen being left.
        voices.dropQueuedBefore(ticks + 1);
        voices.tick(ticks + 1);
        screen = s;
        s.enter();
    }

    public boolean fading() { return next != null; }

    public void update() {
        ticks++;
        voices.tick(ticks);
        // Outside a fight the same pointer picks fighters and changes costumes.
        controls.update(ctx, screen instanceof BattleScreen && ctx.mouse().inside() && ctx.mouse().leftDown());
        if (fadeDir > 0) {
            fade += 2;
            if (fade >= 12) {
                // Lines the old screen queued before asking for the change are stale; the line
                // that announced the change (queued on the same tick) still plays.
                voices.dropQueuedBefore(goTick);
                screen = next;
                next = null;
                fadeDir = -1;
                screen.enter();
            }
            return;
        }
        if (fadeDir < 0) {
            fade -= 2;
            if (fade <= 0) { fade = 0; fadeDir = 0; }
        }
        if (screen != null) screen.update();
    }

    public void draw(SceneCanvas c) {
        if (screen != null) screen.draw(c);
        if (fade > 0) c.fill(0, 0, width(), height(), Math.min(255, fade * 22) << 24);
    }

    // ------------------------------------------------------------------ audio

    public void music(int id) {
        if (id == music) return;
        music = id;
        ctx.audio().playMusic(id);
    }

    public void forceMusic(int id) {
        music = id;
        ctx.audio().playMusic(id);
    }

    public void sfx(int id) { ctx.audio().playSfx(id); }

    /** Says a voice line from this mod's audio manifest once the lines before it are finished. */
    public void voice(String id) { voices.say(id); }

    /** Says {@code ids} in order, replacing {@code group}'s lines that have not started yet. */
    public void voiceLatest(String group, String... ids) { voices.sayLatest(group, ids); }

    /** A line tied to this moment (countdown, "Game!"): drops every line still waiting. */
    public void voiceCue(String id) { voices.cue(id); }

    // ------------------------------------------------------------------ stages

    /** The built stage, building it now if needed (may take a few hundred milliseconds). */
    public StageBuilder.Built stage(int index) {
        int i = Math.floorMod(index, stages.size());
        StageBuilder.Built b = built.get(i);
        if (b == null) {
            b = StageBuilder.build(art.rom, stages.get(i));
            if (b != null) built.put(i, b);
        }
        return b;
    }

    public boolean stageReady(int index) { return built.containsKey(Math.floorMod(index, stages.size())); }

    /** Builds one more stage in the background of a menu; returns false when all are built. */
    public boolean buildNextStage() {
        for (int i = 0; i < stages.size(); i++) {
            if (!built.containsKey(i)) { stage(i); return true; }
        }
        return false;
    }

    // ------------------------------------------------------------------ drawing helpers

    private final SceneImage[] menuTiles = new SceneImage[2];

    /** One 64-pixel-wide repeat of the menu backdrop: a vertical gradient with a diagonal band. */
    private SceneImage menuTile(int hue) {
        if (menuTiles[hue] != null) return menuTiles[hue];
        int w = 64;
        int h = height();
        int[] px = new int[w * h];
        int top = hue == 1 ? 0x401018 : 0x0A1850;
        int bottom = hue == 1 ? 0x100408 : 0x020414;
        int band = hue == 1 ? 0xFF4040 : 0x4080FF;
        for (int y = 0; y < h; y++) {
            int base = BigFont_lerp(top, bottom, y / (double) h);
            for (int x = 0; x < w; x++) {
                int col = base;
                int d = Math.floorMod(x - y / 2, 64);
                if (d < 24) col = BigFont_lerp(base, band, 0.0625);
                px[y * w + x] = 0xFF000000 | col;
            }
        }
        menuTiles[hue] = new SceneImage(w, h, px);
        return menuTiles[hue];
    }

    /** The animated menu backdrop: a deep blue (or red) gradient with drifting diagonal bands. */
    public void menuBackground(SceneCanvas c, int hue) {
        int w = width();
        int h = height();
        SceneImage tile = menuTile(hue == 1 ? 1 : 0);
        int off = (int) (ticks % 64);
        for (int x = -off; x < w; x += 64) c.draw(tile, x, 0);
        // A row of rings drifting along the bottom edge, for a little Sonic flavour.
        for (int i = 0; i < w / 40 + 2; i++) {
            var ring = art.frame("ring", (int) ((ticks / 6 + i) % 4));
            c.draw(ring, (float) (i * 40 - (ticks % 40)), h - 8f, SceneDraw.plain().withAlpha(0.25f));
        }
    }

    private static int BigFont_lerp(int a, int b, double t) {
        int r = (int) (((a >> 16) & 255) + ((((b >> 16) & 255) - ((a >> 16) & 255)) * t));
        int g = (int) (((a >> 8) & 255) + ((((b >> 8) & 255) - ((a >> 8) & 255)) * t));
        int bl = (int) ((a & 255) + (((b & 255) - (a & 255)) * t));
        return (r << 16) | (g << 8) | bl;
    }

    /** A framed panel. */
    public void panel(SceneCanvas c, int x, int y, int w, int h, int border) {
        c.fill(x, y, w, h, 0xC0080C20);
        c.fill(x, y, w, 1, border);
        c.fill(x, y + h - 1, w, 1, border);
        c.fill(x, y, 1, h, border);
        c.fill(x + w - 1, y, 1, h, border);
    }

    /**
     * Breaks {@code text} into lines no wider than {@code width} pixels in the small lettering,
     * at spaces. The ROM's level-select letters are wider than the 5x7 fallback's, so a line
     * counted in characters ran off the screen.
     */
    public java.util.List<String> wrap(String text, int width) {
        java.util.List<String> lines = new java.util.ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String word : text.split(" ")) {
            if (word.isEmpty()) continue;
            String next = line.length() == 0 ? word : line + " " + word;
            if (line.length() > 0 && font.width(next) > width) {
                lines.add(line.toString());
                line.setLength(0);
                line.append(word);
            } else {
                line.setLength(0);
                line.append(next);
            }
        }
        if (line.length() > 0) lines.add(line.toString());
        return lines;
    }

    public void textCentered(SceneCanvas c, String t, int cx, int y, int color) {
        font.drawCentered(c, t, cx, y, color);
    }

    /** Big gradient lettering centred at {@code cx}, falling back to host Unicode text if needed. */
    public void bigCentered(SceneCanvas c, String t, int scale, int cx, int y, int top, int bottom) {
        font.drawDisplayCentered(c, t, scale, cx, y, top, bottom);
    }

    /** The fighter's name for menus, accounting for the random slot. */
    public String fighterName(int index) {
        if (index == Slot.RANDOM) return messages().text("common.random");
        if (index < 0) return "";
        return roster.get(index).name;
    }

    public String fighterId(int index) { return index < 0 ? null : roster.get(index).id; }

    /** Draws a fighter standing, feet at (x, y), for menus. */
    public void drawFighter(SceneCanvas c, int index, int costume, double x, double y, double scale, int facing, int flash) {
        if (index < 0) return;
        var def = roster.get(index);
        int pose = def.poses.idle()[0];
        if (def.id.equals("eggrobo")) pose = Roster.ROBO_IDLE;
        fighterArt.draw(c, def.id, pose, x, y, y - def.stats.height() / 2 * scale, true, facing, scale, costume, flash, 1f, ticks);
    }

    /**
     * Draws a fighter on a select-screen panel, striking their confirm pose {@code since} ticks
     * after the pick (negative: the idle); the pose's extra pieces stay inside {@code clipX}..{@code clipX + clipW}.
     */
    public void drawSelected(SceneCanvas c, int index, int costume, double x, double y, double scale, long since,
            int clipX, int clipW) {
        if (index < 0) return;
        var def = roster.get(index);
        int pose = def.id.equals("eggrobo") ? Roster.ROBO_IDLE : def.poses.idle()[0];
        fighterArt.drawSelect(c, def.id, pose, since, x, y, y - def.stats.height() / 2 * scale, 1, scale, costume,
                clipX, clipW, ticks);
    }

    /** Draws a fighter's victory animation; {@code t} counts from the screen that shows it. */
    public void drawVictory(SceneCanvas c, int index, int costume, double x, double y, double scale, long t) {
        var def = roster.get(index);
        SelectPose script = victoryPoses.computeIfAbsent(def.id, id -> Optional.ofNullable(SelectPose.victory(id)))
                .orElse(null);
        int[] v = def.poses.victory();
        int pose = script != null ? script.frameAt(Math.max(0, t))
                : v[(int) ((t / Math.max(6, def.poses.period() * 3)) % v.length)];
        fighterArt.draw(c, def.id, pose, x, y, y - def.stats.height() / 2 * scale, true, 1, scale, costume, 0, 1f, t);
    }
}
