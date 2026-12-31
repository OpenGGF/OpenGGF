package com.openggf.game.sonic2.kis2;

import com.openggf.control.InputHandler;
import com.openggf.control.TouchControlContext;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.game.GameServices;
import com.openggf.game.NativeGameStateOps;
import com.openggf.game.TitleScreenProvider;
import com.openggf.game.sonic2.audio.Sonic2Music;
import com.openggf.game.sonic2.audio.Sonic2Sfx;
import com.openggf.game.sonic2.scroll.Sonic2Ripple;
import com.openggf.game.sonic2.titlescreen.TitleScreenManager;
import com.openggf.game.titlescreen.SegaPaletteFade;
import com.openggf.graphics.GraphicsManager;
import com.openggf.level.render.PatternArt;
import com.openggf.graphics.PatternAtlasRange;
import com.openggf.level.Palette;
import com.openggf.level.PatternDesc;
import com.openggf.level.objects.ObjectSpriteSheet;
import com.openggf.level.render.PatternSpriteRenderer;
import com.openggf.level.render.SpriteMappingFrame;
import java.util.List;

/** Chip-backed KiS2 title. Retains the engine's S2 boot logo, then runs KiS2 Obj0E without the S2 credit prelude. */
public final class Kis2TitleScreen implements TitleScreenProvider, com.openggf.control.NativeTouchMenu,
        com.openggf.game.internal.TitleAttractDemo.TitleClock {
    @Override public boolean showsChoices() { return state == State.ACTIVE; }

    @Override public TouchControlContext touchContext() {
        return showsChoices() ? TouchControlContext.TITLE_CHOICES : TouchControlContext.TITLE;
    }

    private static final int BASE = PatternAtlasRange.RESULTS_SCREENS.base();
    private final LockOnAddressSpace rom;
    private final TitleScreenProvider boot;
    private final Sonic2Ripple ripple;
    private Kis2TitleData data;
    private Kis2TitleAnimation animation;
    private State state = State.INACTIVE;
    private final Kis2TitleInput titleInput = new Kis2TitleInput();
    private TitleScreenAction exitAction = TitleScreenAction.ONE_PLAYER;
    private PatternSpriteRenderer knuckles, emblem, banner, text, stars;
    private boolean cached, music;
    private int attractTitleTicks;
    private int starIndex, starTimer, starFrame, fadeFrames;
    private static final int[] STAR_ANIMATION = {0,1,2,1,0};

    public Kis2TitleScreen(LockOnAddressSpace rom) { this(rom, new TitleScreenManager()); }
    public Kis2TitleScreen(LockOnAddressSpace rom, TitleScreenProvider boot) {
        this(rom, boot, new Sonic2Ripple());
    }
    Kis2TitleScreen(LockOnAddressSpace rom, TitleScreenProvider boot, Sonic2Ripple ripple) {
        this.ripple = ripple;
        if (!rom.hasChip()) throw new IllegalArgumentException("KiS2 title requires the chip");
        this.rom = rom; this.boot = boot;
    }
    @Override public void initialize() {
        attractTitleTicks = 0;
        titleInput.resetSequence();
        exitAction = TitleScreenAction.ONE_PLAYER;
        data = new Kis2TitleData(rom);
        animation = new Kis2TitleAnimation(); cached = false; music = false;
        starIndex = 0; starTimer = 0; starFrame = 0; fadeFrames = 0;
        boot.initialize(); state = State.SEGA_LOGO;
    }
    @Override public int attractTitleTicks() { return attractTitleTicks; }

    /** TailsNameCheat in the KiS2 c336fede listing, s2.asm at lines 4924-4940. */
    public boolean isSlowMotionUnlocked() { return titleInput.isSlowMotionUnlocked(); }

    @Override public void initializeDirectTitle() {
        GameServices.audio().playMusicMailboxNativeRequest(
                com.openggf.game.sonic2.audio.Sonic2SmpsConstants.CMD_STOP_ALL);
        initialize();
        beginTitleFade();
    }

    private void beginTitleFade() {
        boot.reset();
        animation.tick(false);
        state = State.FADE_IN;
        GameServices.audio().playSfx(Sonic2Sfx.SPARKLE.id);
    }

    @Override public void update(InputHandler input) {
        if (state == State.INACTIVE || state == State.EXITING) return;
        if (state == State.SEGA_LOGO) {
            boot.update(input);
            if (boot.getState() != State.SEGA_LOGO) {
                beginTitleFade();
            }
            return;
        }
        // Pal_FadeFromBlack is blocking: title object clocks remain frozen during its 22 VBlanks.
        if (state == State.FADE_IN) {
            if (++fadeFrames >= 22) state = State.ACTIVE;
            return;
        }
        attractTitleTicks++;
        // SwScrl_Title (docs/kis2disasm/s2.asm:15879-15893) also shares
        // TempArray_LayerDef with Emerald Hill and Chemical Plant.
        ripple.deform(attractTitleTicks);
        boolean unlocked = titleInput.update(input.logical().player1());
        if (unlocked) GameServices.audio().playSfx(Sonic2Sfx.RING_RIGHT.id);
        // TitleScreen_Loop and Obj0E test Start, not the A/B/C action buttons.
        boolean confirm = input.logical().player1().startPressed() || input.logical().player2().startPressed();
        boolean wasComplete = animation.complete;
        animation.tick(confirm);
        if (!music && (animation.frame >= 56 || animation.complete)) {
            music = true; GameServices.audio().playMusic(Sonic2Music.TITLE.id);
        }
        if (wasComplete && confirm) {
            // KiS2 TitleScreen_Loop clears Continue_count before the forced one-player
            // branch (KiS2 s2.asm at lines 4798-4820).
            var gameState = GameServices.gameStateOrNull();
            if (gameState != null) {
                NativeGameStateOps.restoreContinues(gameState, 0);
            }
            exitAction = titleInput.requestsLevelSelect(input.logical().player1())
                    ? TitleScreenAction.LEVEL_SELECT : TitleScreenAction.ONE_PLAYER;
            state = State.EXITING;
        }
        if (starIndex < data.starPositions.length) {
            starTimer++;
            if (starTimer <= 10) starFrame = STAR_ANIMATION[(starTimer - 1) / 2];
            else if (starTimer >= (starIndex == 0 ? 15 : 23)) {
                starTimer = 0; starIndex++;
                if (starIndex < data.starPositions.length) GameServices.audio().playSfx(Sonic2Sfx.SPARKLE.id);
            }
        }
    }
    @Override public void draw() {
        // Keep drawing during State.EXITING so the exit fade-to-black fades the title art
        // rather than exposing the backdrop clear colour (matches TitleScreenManager.draw).
        if (state == State.INACTIVE) return;
        if (state == State.SEGA_LOGO) { boot.draw(); return; }
        GraphicsManager gm = GameServices.graphics();
        if (gm.isHeadlessMode()) return;
        if (!cached) {
            PatternArt.cachePatternRange(gm, data.patterns, BASE, data.patterns.length);
            knuckles = renderer(data.knuckles, 0); emblem = renderer(data.emblem, -1);
            banner = renderer(data.banner, -1); text = renderer(data.text, 3); stars = renderer(data.stars, 1);
            cached = true;
        }
        for (int line = 0; line < 4; line++) gm.cachePaletteTexture(palette(line), line);
        int width = gm.getProjectionWidth() > 0 ? gm.getProjectionWidth() : 320;
        int offset = (width - 320) / 2;
        gm.beginPatternBatch();
        drawBackground(gm, width);
        plane(gm, data.foreground, 40, offset, -animation.scroll, 40);
        int falling = animation.frame - ("PAL".equalsIgnoreCase(GameServices.configuration().getString(SonicConfiguration.REGION)) ? 400 : 464); // Obj0E_Sonic_SpawnFallingStar, NTSC branch.
        // Sprite order follows Obj0E priorities: falling star 5, Knuckles 4, hand 3, emblem top and mask 2.
        // TitleScreen_Loop (docs/kis2disasm/s2.asm:4737-4764) moves the mask to X 0, hiding later sprites on its rows.
        masked(gm, () -> {
            if (falling >= 0 && falling <= 140) stars.drawFrameIndex((falling / 4 & 1) == 0 ? 0 : 3, offset + 240 - falling * 2, falling);
            if (animation.frame >= 128 || animation.complete) knuckles.drawFrameIndex(animation.bodyFrame, offset + animation.x, animation.y);
            if (animation.handVisible()) knuckles.drawFrameIndex(animation.handFrame, offset + animation.x, animation.handY);
        });
        emblemTop(gm, offset, width);
        text.drawFrameIndex(1, offset + 224, 200);
        if (animation.complete) text.drawFrameIndex(0, offset + 160, 184);
        if (animation.bannerVisible) banner.drawFrameIndex(0, offset + 160, animation.bannerY);
        if (starIndex < data.starPositions.length && starTimer <= 10)
            stars.drawFrameIndex(starFrame, offset + data.starPositions[starIndex][0], data.starPositions[starIndex][1]);
        gm.flushPatternBatch();
    }
    /**
     * Obj0E_LogoTop frame 0 (docs/kis2disasm/mappings/sprite/obj0E_emblem_top_and_sprite_mask.asm). Its two
     * low-priority tile-$10 pieces precede Knuckles and his hand in the sprite list, so they hide them, yet sit
     * under the high-priority logo plane: the strip shows the logo, never the tile.
     */
    private void emblemTop(GraphicsManager gm, int offset, int width) {
        int x = offset + 160, y = 104 - animation.scroll;
        var pieces = data.emblem.get(0).pieces();
        for (int i = 0; i < pieces.size(); i++)
            if (pieces.get(i).priority()) emblem.drawFramePieceByIndex(0, i, x, y, false, false);
        float scaleX = (float) gm.getViewportWidth() / width, scaleY = (float) gm.getViewportHeight() / 224;
        for (int i = 0; i < pieces.size(); i++) {
            var piece = pieces.get(i);
            if (piece.priority()) continue;
            int left = x + piece.xOffset(), top = y + piece.yOffset();
            int w = piece.widthTiles() * 8, h = piece.heightTiles() * 8;
            gm.flushPatternBatch();
            gm.flushScreenSpace();
            gm.enableScissor(gm.getViewportX() + (int) Math.floor(left * scaleX),
                    gm.getViewportY() + (int) Math.floor((224 - top - h) * scaleY),
                    Math.max(1, (int) Math.ceil(w * scaleX)), Math.max(1, (int) Math.ceil(h * scaleY)));
            gm.beginPatternBatch();
            emblem.drawFramePieceByIndex(0, i, x, y, false, false);
            plane(gm, data.foreground, 40, offset, -animation.scroll, 40);
            gm.flushPatternBatch();
            gm.flushScreenSpace();
            gm.disableScissor();
        }
        gm.beginPatternBatch();
    }
    /** Draws sprites the masking sprite hides, clipped away from its rows (the stock S2 title does the same). */
    private void masked(GraphicsManager gm, Runnable sprites) {
        gm.flushPatternBatch();
        gm.flushScreenSpace();
        float scale = (float) gm.getViewportHeight() / 224;
        int top = animation.maskTop();
        for (int[] band : new int[][] {{0, top}, {top + Kis2TitleAnimation.MASK_ROWS, 224}}) {
            int from = Math.max(0, band[0]), to = Math.min(224, band[1]);
            if (to <= from) continue;
            gm.enableScissor(gm.getViewportX(), gm.getViewportY() + (int) Math.floor((224 - to) * scale),
                    gm.getViewportWidth(), Math.max(1, (int) Math.ceil((to - from) * scale)));
            gm.beginPatternBatch();
            sprites.run();
            gm.flushPatternBatch();
            gm.flushScreenSpace();
        }
        gm.disableScissor();
        gm.beginPatternBatch();
    }
    private PatternSpriteRenderer renderer(List<SpriteMappingFrame> frames, int palette) {
        PatternSpriteRenderer result = new PatternSpriteRenderer(new ObjectSpriteSheet(data.patterns, frames, palette, 1));
        result.ensurePatternsCached(GameServices.graphics(), BASE); return result;
    }
    private Palette palette(int line) {
        if (animation.complete) {
            if (line == 2 && !animation.skipped && animation.frame >= 288 && animation.frame < 328)
                return fromWhite(data.palettes[line], Math.min(7, (animation.frame - 288) / 5));
            if (line == 2) {
                Palette result = data.palettes[line].deepCopy();
                int entry = (animation.frame / 8) % 6 * 2;
                byte[] bytes = new byte[32];
                bytes[10] = data.starCycle[entry]; bytes[11] = data.starCycle[entry + 1];
                Palette cycle = new Palette(); cycle.fromSegaFormat(bytes);
                result.colors[5].r = cycle.colors[5].r;
                result.colors[5].g = cycle.colors[5].g;
                result.colors[5].b = cycle.colors[5].b;
                return result;
            }
            return data.palettes[line];
        }
        int steps = switch (line) {
            case 0 -> animation.frame >= 128 ? 21 : 0;
            case 1 -> Math.min(21, fadeFrames);
            case 2 -> 0;
            case 3 -> Math.max(0, Math.min(21, (animation.frame - 56) / 3));
            default -> 0;
        };
        return SegaPaletteFade.apply(data.palettes[line], SegaPaletteFade.Mode.FROM_BLACK, steps);
    }
    private static Palette fromWhite(Palette target, int steps) {
        Palette result = target.deepCopy();
        int floor = 255 - steps * 255 / 7;
        for (Palette.Color color : result.colors) {
            color.r = (byte) Math.max(Byte.toUnsignedInt(color.r), floor);
            color.g = (byte) Math.max(Byte.toUnsignedInt(color.g), floor);
            color.b = (byte) Math.max(Byte.toUnsignedInt(color.b), floor);
        }
        return result;
    }
    private void drawBackground(GraphicsManager gm, int width) {
        PatternDesc desc = new PatternDesc();
        int scroll = -(-0x280 + animation.frame) >> 2;
        for (int y = 0; y < 28; y++) {
            if (y == 24 || y == 25) continue;
            int shift = y < 20 ? 0 : scroll;
            for (int x = -1; x <= (width + 7) / 8; x++) {
                int mapX = Math.floorMod(x + (shift >> 3), 64);
                desc.set(data.background[y * 64 + mapX]);
                gm.renderPatternWithId(BASE + desc.getPatternIndex(), desc, x * 8 - (shift & 7), y * 8);
            }
        }
        // SwScrl_Title reads a separate ripple displacement for each water scanline.
        gm.flushPatternBatch();
        gm.flushScreenSpace();
        float scale = (float) gm.getViewportHeight() / 224;
        for (int line = 0; line < 16; line++) {
            int screenY = 192 + line;
            int shift = scroll + data.ripple[(ripple.phase() & 31) + line];
            gm.enableScissor(gm.getViewportX(), gm.getViewportY() + (int) ((223 - screenY) * scale),
                    gm.getViewportWidth(), Math.max(1, (int) Math.ceil(scale)));
            gm.beginPatternBatch();
            for (int x = -1; x <= (width + 7) / 8; x++) {
                int mapX = Math.floorMod(x + (shift >> 3), 64);
                desc.set(data.background[(screenY >> 3) * 64 + mapX]);
                gm.renderPatternWithId(BASE + desc.getPatternIndex(), desc, x * 8 - (shift & 7), (screenY >> 3) * 8);
            }
            gm.flushPatternBatch();
            gm.flushScreenSpace();
        }
        gm.disableScissor();
        gm.beginPatternBatch();
    }
    private void plane(GraphicsManager gm, int[] map, int stride, int xOffset, int yOffset, int cols) {
        PatternDesc desc = new PatternDesc();
        for (int y = 0; y < 28; y++) for (int x = 0; x < cols; x++) {
            desc.set(map[y * stride + x]);
            if (desc.getPatternIndex() != 0) gm.renderPatternWithId(BASE + desc.getPatternIndex(), desc, xOffset + x * 8, yOffset + y * 8);
        }
    }
    @Override public void setClearColor() {
        if (state == State.SEGA_LOGO) boot.setClearColor();
        else if (data != null && !GameServices.graphics().isHeadlessMode()) {
            Palette.Color backdrop = palette(2).colors[0];
            com.openggf.level.PaletteDisplayColor.glClear(backdrop, GameServices.graphics());
        }
    }
    @Override public void reset() { boot.reset(); state = State.INACTIVE; cached = false; }
    @Override public State getState() { return state; }
    @Override public boolean isExiting() { return state == State.EXITING; }
    @Override public boolean isActive() { return state != State.INACTIVE; }
    @Override public TitleScreenAction consumeExitAction() { return isExiting() ? exitAction : TitleScreenAction.OTHER; }
    public Kis2TitleAnimation animation() { return animation; }
}
