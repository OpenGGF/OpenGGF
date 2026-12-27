package hello;

import com.openggf.mods.ModMessages;
import com.openggf.mods.scene.ModScene;
import com.openggf.mods.scene.art.*;
import com.openggf.mods.scene.SceneBackdrop;
import com.openggf.mods.scene.SceneButtons;
import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneContext;
import com.openggf.mods.scene.SceneDraw;
import com.openggf.mods.scene.SceneRomArt;
import com.openggf.mods.scene.SceneSprite;
import com.openggf.mods.scene.SceneSpriteSet;
import com.openggf.mods.state.VersionedSettings;
import java.util.Map;

/**
 * A whole mod scene in one class: Sonic runs and jumps over Angel Island's parallax background,
 * collecting rings. It shows each part of the scene API once:
 * <ul>
 *   <li>{@link #enter}: ROM art (a zone background, a playable character, a sprite from its
 *       art and mapping addresses), saved data, and music;</li>
 *   <li>{@link #update}: the controller ({@code buttonDown}/{@code buttonPressed}), the mouse,
 *       sound effects, saving, and leaving for the stock game;</li>
 *   <li>{@link #draw}: the background, sprites (flipped, animated), plain fills and text in the
 *       player's language, from the mod's {@code i18n/} catalog through {@code ctx.messages()}.</li>
 * </ul>
 * The engine calls {@code update} then {@code draw} once a frame, 60 times a second. Keep all
 * state in fields and change it only in {@code update}: {@code draw} may be skipped or repeated.
 */
public final class HelloScene implements ModScene {
    /** Sonic 3 &amp; Knuckles' sound driver IDs: Angel Island act 1's music, and two sounds. */
    private static final int MUSIC_AIZ1 = 0x01;
    private static final int SFX_RING = 0x33;
    private static final int SFX_JUMP = 0x62;
    /** Sonic's animation numbers in the ROM's animation table (AniSonic). */
    private static final int ANIM_WALK = 0x00;
    private static final int ANIM_ROLL = 0x02;
    private static final int ANIM_WAIT = 0x05;
    /** The screen row the ground starts on, and the motion in pixels per frame. */
    private static final int GROUND = 176;
    private static final float RUN_SPEED = 2.5f;
    private static final float JUMP_SPEED = 6.5f;
    private static final float HIGH_JUMP_SPEED = 8.2f;
    private static final float GRAVITY = 0.21875f; // Sonic's own gravity, $38 / 256
    private static final int DEFAULT_RING_COUNT = 6;
    private static final int MIN_RING_COUNT = 3;
    private static final int MAX_RING_COUNT = 12;
    private static final String SAVE_FILE = "best.txt";
    private static final String SETTINGS_FILE = "settings.txt";

    // Art, loaded once in enter(). Any of it may be null when the ROM art is not available.
    private SceneBackdrop background;
    private SceneSpriteSet sonic;
    private SceneSpriteSet ring;
    private SceneArtCache spriteCache;

    // Settings loaded from host-managed owner storage (META-INF/openggf-settings.yaml).
    private int ringCount = DEFAULT_RING_COUNT;
    private String skyTheme = "azure";
    private boolean highJump;

    // State.
    private float x = 60;
    private float height;          // pixels above the ground
    private float fallSpeed;
    private boolean facingLeft;
    private boolean running;
    private float target = Float.NaN; // where a mouse click sent Sonic
    private int[] ringX = new int[DEFAULT_RING_COUNT];
    private int[] ringY = new int[DEFAULT_RING_COUNT];
    private int[] collectedAt = new int[DEFAULT_RING_COUNT]; // tick each ring was taken, or -1
    private int rings;
    private int best;
    private boolean bestDirty, saveEligible = true;
    private String saveNotice = ""; // a message ID from i18n/source/hello-scene.arb, or empty
    private int ticks;

    @Override
    public void enter(SceneContext ctx) {
        SceneRomArt rom = ctx.art().rom(); // null only when the ROM's art could not be prepared
        if (rom != null) {
            background = rom.zoneBackdrop(0, 0); // zone 0 act 1: Angel Island (null if unsupported)
            sonic = rom.character("sonic");
            // A sprite from the ROM by address: the ring's art (Nemesis-compressed), its mappings,
            // and the palette lines it draws in. The addresses come from the disassembly's listing
            // (ArtNem_RingHUDText and Map_Ring in sonic3k.lst; `ggfmod sprites` shows the frames).
            int[] palette = new PaletteAssembly().rom(rom, 0x0A8A3C, 0, 16)
                    .rom(rom, 0x0A8B7C, 16, 48).build(); // Pal_SonicTails + Pal_AIZ
            spriteCache = new SceneArtCache(rom, 4);
            ring = spriteCache.sprites(StockSceneArt.S3K_RING, palette);
        }
        loadSettings(ctx);
        loadBest(ctx);
        placeRings(ctx.width());
        ctx.audio().playMusic(MUSIC_AIZ1);
    }

    private void placeRings(int width) {
        ringX = new int[ringCount];
        ringY = new int[ringCount];
        collectedAt = new int[ringCount];
        for (int i = 0; i < ringCount; i++) {
            ringX[i] = 40 + i * (width - 80) / (ringCount - 1);
            ringY[i] = GROUND - 16 - (i % 2 == 0 ? 0 : 44);
            collectedAt[i] = -1;
        }
    }

    @Override
    public void update(SceneContext ctx) {
        ticks++;
        if (bestDirty && saveEligible && ticks % 60 == 0) saveBest(ctx);
        // Start returns to the stock game's title screen (holding Escape always leaves for the master title).
        if (ctx.buttonPressed(SceneButtons.START)) {
            ctx.exitToGameTitle();
            return;
        }
        // Run with the d-pad, or towards where the mouse clicked.
        if (ctx.mouse().leftPressed()) {
            target = Math.max(16, Math.min(ctx.width() - 16, ctx.mouse().x()));
        }
        float move = 0;
        if (ctx.buttonDown(SceneButtons.LEFT)) {
            move = -RUN_SPEED;
            target = Float.NaN;
        } else if (ctx.buttonDown(SceneButtons.RIGHT)) {
            move = RUN_SPEED;
            target = Float.NaN;
        } else if (!Float.isNaN(target)) {
            move = Math.max(-RUN_SPEED, Math.min(RUN_SPEED, target - x));
            if (Math.abs(target - x) < 1) {
                target = Float.NaN;
            }
        }
        running = move != 0;
        if (running) {
            facingLeft = move < 0;
        }
        x = Math.max(16, Math.min(ctx.width() - 16, x + move));
        // Jump with A, B or C, then fall back under gravity.
        if (height == 0 && ctx.buttonPressed(SceneButtons.ACTIONS)) {
            fallSpeed = -(highJump ? HIGH_JUMP_SPEED : JUMP_SPEED);
            ctx.audio().playSfx(SFX_JUMP);
        }
        if (height > 0 || fallSpeed < 0) {
            fallSpeed += GRAVITY;
            height = Math.max(0, height - fallSpeed);
            if (height == 0) {
                fallSpeed = 0;
            }
        }
        collectRings(ctx);
    }

    private void collectRings(SceneContext ctx) {
        int sonicY = Math.round(GROUND - height - 16);
        boolean anyLeft = false;
        for (int i = 0; i < ringCount; i++) {
            if (collectedAt[i] >= 0) {
                continue;
            }
            if (Math.abs(ringX[i] - x) < 16 && Math.abs(ringY[i] - sonicY) < 24) {
                collectedAt[i] = ticks;
                rings++;
                ctx.audio().playSfx(SFX_RING);
                if (rings > best) {
                    best = rings;
                    bestDirty = true;
                    saveBest(ctx);
                }
            } else {
                anyLeft = true;
            }
        }
        // Once every ring is gone (and has finished sparkling), put them all back.
        if (!anyLeft && ticks - lastCollected() > 60) {
            placeRings(ctx.width());
        }
    }

    private int lastCollected() {
        int last = 0;
        for (int at : collectedAt) {
            last = Math.max(last, at);
        }
        return last;
    }

    @Override
    public void draw(SceneContext ctx, SceneCanvas canvas) {
        int width = ctx.width();
        // The zone's own parallax, scrolling with Sonic; a plain sky when the ROM art is missing.
        if (background != null) {
            canvas.drawBackdrop(background, 0x100, x * 2, ticks);
        } else {
            canvas.clear(skyColor());
        }
        canvas.fill(0, GROUND, width, ctx.height() - GROUND, groundColor());
        canvas.fill(0, GROUND, width, 3, groundHighlightColor());

        for (int i = 0; i < ringCount; i++) {
            drawRing(canvas, i);
        }
        drawSonic(canvas);

        // Every word on screen comes from the mod's catalog, in the player's language. Look the text
        // up as it is drawn, so a language change in Settings shows on the next frame.
        ModMessages text = ctx.messages();
        String bestText = text.text("hud.best", Map.of("score", best));
        canvas.text(text.text("hud.rings", Map.of("count", rings)), 8, 8, hudAccentColor());
        canvas.text(bestText, width - 8 - canvas.textWidth(bestText), 8, 0xFFFFFFFF);
        // Some scripts are taller than Latin, so measure a line instead of assuming its height.
        String exit = text.text("help.exit");
        int line = Math.max(14, canvas.textHeight(exit));
        int y = ctx.height() - 2 - line;
        centred(canvas, exit, width, y);
        centred(canvas, text.text("help.controls"), width, y - line);
        if (!saveNotice.isEmpty()) centred(canvas, text.text(saveNotice), width, y - 2 * line);
    }

    private static void centred(SceneCanvas canvas, String text, int width, int y) {
        canvas.text(text, (width - canvas.textWidth(text)) / 2, y, 0xFFFFFFFF);
    }

    private void drawRing(SceneCanvas canvas, int i) {
        if (ring == null) {
            return;
        }
        int frame;
        if (collectedAt[i] < 0) {
            frame = (ticks / 8) % 4;                    // frames 0-3: the ring turning
        } else {
            int age = ticks - collectedAt[i];
            if (age >= 24) {
                return;
            }
            frame = 4 + age / 6;                        // frames 4-7: the sparkle when taken
        }
        canvas.draw(ring.frame(frame), ringX[i], ringY[i], SceneDraw.plain());
    }

    private void drawSonic(SceneCanvas canvas) {
        if (sonic == null) {
            canvas.fill(Math.round(x) - 8, Math.round(GROUND - height) - 32, 16, 32, 0xFF2448DA);
            return;
        }
        int anim = height > 0 ? ANIM_ROLL : running ? ANIM_WALK : ANIM_WAIT;
        SceneSprite pose = frame(sonic, anim, ticks);
        if (pose == null) {
            return;
        }
        // A sprite is drawn with its origin at (x, y); the ROM's character origins are their
        // centres, so lift him by the distance from the origin to his feet.
        float feet = GROUND - height;
        canvas.draw(pose, x, feet - (pose.height() - pose.originY()), SceneDraw.plain().withFlipX(facingLeft));
    }

    /** The frame of a ROM animation script at a time, looping. */
    private static SceneSprite frame(SceneSpriteSet set, int anim, int ticks) {
        // Preserve this scene's authored extra tick and brisk long-script presentation rate.
        return AnimationSampling.frame(set, anim, ticks, new AnimationSampling.Timing(0, 30, 4, 1));
    }

    @Override public void exit(SceneContext ctx) {
        saveBest(ctx);
        if (spriteCache != null) spriteCache.close();
    }

    private void loadSettings(SceneContext ctx) {
        Map<String, String> values = Map.of();
        try {
            values = ctx.storage().read(SETTINGS_FILE)
                    .map(text -> VersionedSettings.parse(text).requireVersion(1).entries())
                    .orElse(Map.of());
        } catch (IllegalArgumentException malformed) {
            // A malformed or unsupported format falls back to the schema defaults.
        }
        ringCount = parseRingCount(values.get("ring-count"));
        skyTheme = switch (values.getOrDefault("sky-theme", "azure")) {
            case "sunset" -> "sunset";
            case "twilight" -> "twilight";
            default -> "azure";
        };
        highJump = "true".equals(values.get("high-jump"));
    }

    private static int parseRingCount(String raw) {
        if (raw == null) return DEFAULT_RING_COUNT;
        try {
            int value = Integer.parseInt(raw.trim());
            return value >= MIN_RING_COUNT && value <= MAX_RING_COUNT ? value : DEFAULT_RING_COUNT;
        } catch (NumberFormatException ignored) {
            return DEFAULT_RING_COUNT;
        }
    }

    private int skyColor() {
        return switch (skyTheme) {
            case "sunset" -> 0xB84A24;
            case "twilight" -> 0x1B1D4E;
            default -> 0x2468B0;
        };
    }

    private int groundColor() {
        return switch (skyTheme) {
            case "sunset" -> 0xFF7A4420;
            case "twilight" -> 0xFF2B2D62;
            default -> 0xFF3C8C24;
        };
    }

    private int groundHighlightColor() {
        return switch (skyTheme) {
            case "sunset" -> 0xFFF0A848;
            case "twilight" -> 0xFF6878D8;
            default -> 0xFF8CDA48;
        };
    }

    private int hudAccentColor() {
        return switch (skyTheme) {
            case "sunset" -> 0xFFFFE066;
            case "twilight" -> 0xFF66E0FF;
            default -> 0xFFFFDA24;
        };
    }

    private void loadBest(SceneContext ctx) {
        bestDirty = false;
        try {
            var input = ctx.storage().read(SAVE_FILE);
            boolean present = input.isPresent() || ctx.storage().list().contains(SAVE_FILE);
            int parsed = input.map(HelloScene::parse).orElse(-1);
            saveEligible = !present || parsed >= 0;
            best = Math.max(0, parsed);
        } catch (RuntimeException unreadable) { best = 0; saveEligible = false; }
        saveNotice = saveEligible ? "" : "save.preserved";
    }

    private void saveBest(SceneContext ctx) {
        if (!bestDirty || !saveEligible) return;
        boolean written;
        try { written = ctx.storage().write(SAVE_FILE, Integer.toString(best)); }
        catch (RuntimeException unavailable) { written = false; }
        bestDirty = !written;
        saveNotice = written ? "" : "save.retrying";
    }

    private static int parse(String text) {
        try {
            int value = Integer.parseInt(text.trim());
            return value >= 0 ? value : -1;
        } catch (NumberFormatException e) {
            return -1;
        }
    }
}
