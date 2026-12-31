package com.openggf.game.sonic2.options;

import com.openggf.audio.GameSound;
import com.openggf.control.InputHandler;
import com.openggf.control.TouchControlContext;
import com.openggf.game.GameServices;
import com.openggf.game.NativeGameStateOps;
import com.openggf.game.nativemenu.NativeMenuScreen;
import com.openggf.game.sonic2.audio.Sonic2Music;
import com.openggf.game.sonic2.audio.Sonic2Sfx;
import com.openggf.game.titlescreen.SegaPaletteFade;
import com.openggf.graphics.GraphicsManager;
import com.openggf.level.render.PatternArt;
import com.openggf.graphics.PatternAtlasInternalAccess;
import com.openggf.graphics.PatternAtlasRange;
import com.openggf.level.Palette;
import com.openggf.level.PatternDesc;

import java.io.IOException;
import java.util.Objects;
import java.util.function.BooleanSupplier;
import java.util.function.IntConsumer;
import java.util.function.Supplier;

import static com.openggf.platform.gl.GL.glClearColor;

/** ROM-native options product; the host consumes typed exits and owns mode transitions. */
public final class Sonic2OptionsScreen implements NativeMenuScreen, com.openggf.control.NativeTouchMenu {
    // Menus are mutually exclusive. Reserve a subrange so retained level-select cache flags are safe.
    static final int PATTERN_BASE = PatternAtlasRange.MENU_AND_DATA_SELECT.base() + 0x1000;
    private final Sonic2OptionsState options;
    private final BooleanSupplier overseas;
    private boolean loadedOverseas;
    private final Supplier<GraphicsManager> graphics;
    private final Runnable startMusic;
    private final IntConsumer playSound;
    // level_select_cheat and continues_cheat (s2.asm:12923-12932).
    private final Sonic2SoundTestSequence levelSelectCode = new Sonic2SoundTestSequence(0x19, 0x65, 9, 0x17);
    private final Sonic2SoundTestSequence continuesCode = new Sonic2SoundTestSequence(1, 1, 2, 4);
    private final PatternDesc descriptor = new PatternDesc();
    private Sonic2OptionsData data;
    private Exit exit = Exit.NONE;
    private boolean active;
    private boolean artCached;
    private int fadeFrames;
    private int animationTick;
    private int lastTappedRow = -1;
    private int cachedBackgroundSource = -1;

    Sonic2OptionsScreen(Sonic2OptionsState options, BooleanSupplier overseas) {
        this(options, overseas, null, GameServices::graphics,
                () -> GameServices.audio().playMusic(Sonic2Music.OPTIONS.id),
                id -> GameServices.audio().playMusicMailboxNativeRequest(id));
    }

    Sonic2OptionsScreen(Sonic2OptionsState options, BooleanSupplier overseas, Sonic2OptionsData data,
            Supplier<GraphicsManager> graphics, Runnable startMusic, IntConsumer playSound) {
        this.options = Objects.requireNonNull(options);
        this.overseas = overseas;
        this.data = data;
        loadedOverseas = data != null && overseas.getAsBoolean();
        this.graphics = graphics;
        this.startMusic = startMusic;
        this.playSound = playSound;
    }

    @Override
    public void initialize() {
        boolean useOverseas = overseas.getAsBoolean();
        if (data == null || useOverseas != loadedOverseas) {
            try {
                data = Sonic2OptionsData.load(GameServices.rom().getRom(), useOverseas);
                loadedOverseas = useOverseas;
            } catch (IOException e) {
                throw new IllegalStateException("Cannot load Sonic 2 options from the active ROM", e);
            }
        }
        options.enter();
        lastTappedRow = -1;
        // MenuScreen_Options (s2.asm:12083-12084) clears both counters.
        levelSelectCode.reset();
        continuesCode.reset();
        exit = Exit.NONE;
        active = true;
        artCached = false;
        fadeFrames = 0;
        animationTick = 0;
        cachedBackgroundSource = -1;
        startMusic.run();
    }

    @Override
    public void update(InputHandler input) {
        if (!active || exit.destination() != Destination.NONE) {
            return;
        }
        // Pal_FadeFromBlack is a blocking 22-V-int loop; menu controls start afterwards.
        if (fadeFrames < SegaPaletteFade.ROM_FADE_FRAMES) {
            fadeFrames++;
            return;
        }
        int before = options.selectedRow();
        exit = options.update(input.logical(), this::playSoundAndCheckCheats);
        if (options.selectedRow() != before) lastTappedRow = -1;
        animationTick++;
    }

    // OptionScreen_Controls (s2.asm:12230-12243) submits the sound before checking it.
    private void playSoundAndCheckCheats(int request) {
        playSound.accept(request);
        int sound = request - 0x80;
        if (levelSelectCode.accept(sound)) {
            options.unlockLevelSelect();
            GameServices.audio().playSfx(GameSound.RING);
        }
        if (continuesCode.accept(sound)) {
            // CheckCheats (s2.asm:12899-12912), shipped fixBugs=0: keep the
            // malformed request behind sound $04 (Oil Ocean). The fixed branch
            // queues the unmasked continue jingle.
            NativeGameStateOps.restoreContinues(GameServices.gameState(), 15);
            playSound.accept(Sonic2Sfx.CONTINUE_JINGLE.id & 0x7F);
        }
    }

    @Override
    public Exit consumeExit() {
        Exit result = exit;
        if (result.destination() != Destination.NONE) {
            active = false;
            exit = Exit.NONE;
        }
        return result;
    }

    @Override
    public void reset() {
        active = false;
        exit = Exit.NONE;
        artCached = false;
        // Player_option, Two_player_items and Sound_test_sound survive a menu reset.
    }

    @Override public TouchControlContext touchContext() {
        return options.selectedRow() == 2 ? TouchControlContext.SOUND_TEST : TouchControlContext.MENU;
    }

    @Override public Tap tapChoice(int x, int y) {
        GraphicsManager gm = graphics.get();
        if (!active || gm == null || fadeFrames < SegaPaletteFade.ROM_FADE_FRAMES || exit.destination() != Destination.NONE) return Tap.IGNORED;
        int left = (Math.max(320, gm.getProjectionWidth()) - 320) / 2 + 9 * 8;
        if (x < left || x >= left + Sonic2OptionsData.BOX_WIDTH * 8 || y < 24 || y >= 216) return Tap.IGNORED;
        int row = (y - 24) / (8 * Sonic2OptionsData.BOX_HEIGHT);
        if (row != options.selectedRow() || row != lastTappedRow) {
            lastTappedRow = row;
            options.selectRowForTouch(row);
            return Tap.SELECTED;
        }
        lastTappedRow = -1;
        if (row == 2) playSoundAndCheckCheats(options.soundTestValue() + 0x80);
        else exit = options.confirmCurrentRow();
        return Tap.CONFIRMED;
    }

    @Override
    public void draw() {
        if (!active || data == null) {
            return;
        }
        GraphicsManager gm = graphics.get();
        if (gm == null || gm.isHeadlessMode()) {
            return;
        }
        if (!artCached) {
            PatternArt.cachePatternRange(gm, data.patterns, PATTERN_BASE, data.patterns.length);
            artCached = true;
        }
        for (int line = 0; line < data.palettes.length; line++) {
            gm.cachePaletteTexture(visiblePalette(line), line);
        }
        int source = data.backgroundSource(animationTick);
        if (source != cachedBackgroundSource) {
            boolean batch = PatternAtlasInternalAccess.beginEmbeddedBatch(gm);
            try {
                for (int tile = 0; tile < 10; tile++) {
                    gm.updatePatternTexture(data.backgroundArt[source + tile], PATTERN_BASE + 1 + tile);
                }
            } finally {
                if (batch) gm.endPatternAtlasBatch();
            }
            cachedBackgroundSource = source;
        }
        int viewportWidth = Math.max(320, gm.getProjectionWidth());
        int offset = (viewportWidth - 320) / 2;
        gm.beginPatternBatch();
        for (int y = 0; y < 28; y++) {
            for (int x = 0; x < (viewportWidth + 7) / 8; x++) {
                tile(gm, data.backgroundMap[y * 40 + x % 40], x * 8, y * 8);
            }
        }
        for (int row = 0; row < 3; row++) {
            int[] box = data.box(row, options);
            for (int y = 0; y < Sonic2OptionsData.BOX_HEIGHT; y++) {
                for (int x = 0; x < Sonic2OptionsData.BOX_WIDTH; x++) {
                    tile(gm, box[y * Sonic2OptionsData.BOX_WIDTH + x],
                            offset + (9 + x) * 8, (3 + row * 8 + y) * 8);
                }
            }
        }
        gm.flushPatternBatch();
    }

    private void tile(GraphicsManager gm, int word, int x, int y) {
        descriptor.set(word);
        gm.renderPatternWithId(PATTERN_BASE + (word & 0x7FF), descriptor, x, y);
    }

    private Palette visiblePalette(int line) {
        return SegaPaletteFade.fromBlack(data.palettes[line], fadeFrames);
    }

    @Override
    public void setClearColor() {
        if (data == null) {
            glClearColor(0, 0, 0, 1);
            return;
        }
        Palette.Color color = visiblePalette(0).colors[0];
        glClearColor(Byte.toUnsignedInt(color.r) / 255f, Byte.toUnsignedInt(color.g) / 255f,
                Byte.toUnsignedInt(color.b) / 255f, 1);
    }
}
