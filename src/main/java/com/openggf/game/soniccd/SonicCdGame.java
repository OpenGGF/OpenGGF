package com.openggf.game.soniccd;

import com.openggf.audio.GameSound;
import com.openggf.data.Rom;
import com.openggf.game.DynamicStartPositionProvider;
import com.openggf.game.Game;
import com.openggf.game.soniccd.level.CdLevel;
import com.openggf.game.soniccd.level.CdStageCatalogue;
import com.openggf.game.soniccd.level.CdStageImage;
import com.openggf.game.soniccd.level.CdStageLoader;
import com.openggf.level.Level;
import com.openggf.level.Palette;
import com.openggf.level.animation.AnimatedPaletteManager;
import com.openggf.level.animation.AnimatedPaletteProvider;
import com.openggf.level.animation.AnimatedPatternManager;
import com.openggf.level.animation.AnimatedPatternProvider;
import com.openggf.level.animation.StageRingAnimationFrameProvider;
import com.openggf.sprites.art.PlayerSpriteArtProvider;
import com.openggf.sprites.art.SpriteArtSet;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** Sonic CD on the shared level engine, backed by the user's disc. */
public final class SonicCdGame extends Game implements PlayerSpriteArtProvider, DynamicStartPositionProvider,
        AnimatedPaletteProvider, AnimatedPatternProvider {
    private final CdDiscDataSource disc;
    private final CdStageLoader loader;
    private CdLevel current;
    private int[] projectStart;
    private CdStageImage currentImage;
    private CdStageDemo currentDemo;
    private CdStageImage demoImage;
    private int demoEntryInputReads;
    private java.util.function.Supplier<CdStageDemo> demoSelection = () -> null;

    public SonicCdGame(CdDiscDataSource disc) {
        this.disc = Objects.requireNonNull(disc, "disc");
        this.loader = new CdStageLoader(disc);
    }

    void bindDemoSelection(java.util.function.Supplier<CdStageDemo> selection) {
        demoSelection = selection;
    }

    public CdDiscDataSource disc() { return disc; }

    @Override public boolean isCompatible() { return true; }
    @Override public String getIdentifier() { return "SonicCD"; }

    @Override
    public List<String> getTitleCards() {
        return java.util.Arrays.stream(CdStagePayload.values()).map(Enum::name).toList();
    }

    @Override
    public Level loadLevel(int levelIdx) throws IOException {
        projectStart = null;
        CdStagePayload payload = CdStagePayload.values()[levelIdx];
        CdStageImage image;
        if (current != null && current.payload() == payload) {
            // entry checks the live data track, including a changed or closed disc.
            // CdObjectArtProvider uses image identity to retire mutable stage art.
            disc.assets().entry(payload.file());
            image = currentImage.freshView();
        } else {
            image = loader.readStage(payload);
        }
        CdStageDemo demo = demoSelection.get();
        if (demo != null && demo.payload() != payload) demo = null;
        CdStageImage demoProgram = demo == null ? null : loader.readDemo(demo);
        int inputReads = demo == null ? 0 : demo.entryInputReads(demoProgram);
        int zone = SonicCdZoneRegistry.zoneIndex(payload);
        // Publish the payload and its source together only after a successful load.
        current = demo == null ? loader.load(payload, image, zone, true)
                : loader.loadDemo(demo, demoProgram, image, zone);
        currentImage = image;
        currentDemo = demo;
        demoImage = demoProgram;
        demoEntryInputReads = inputReads;
        return current;
    }

    /** Reload through the gameplay owner before applying detached authored state. */
    public CdLevel loadProject(com.openggf.game.internal.NativeProjectSource source, Level authored) throws IOException {
        CdStagePayload payload = loader.validate(source);
        CdLevel level = (CdLevel) loadLevel(payload.ordinal());
        level.applyProject(authored);
        return level;
    }

    public CdLevel loadProject(com.openggf.game.internal.NativeProjectSource source, Level authored,
            int x, int y) throws IOException {
        CdLevel level = loadProject(source, authored);
        projectStart = new int[]{x, y};
        return level;
    }

    /** The stage zone's fragment owns its palette cycle; zones without one return null. */
    @Override
    public AnimatedPaletteManager loadAnimatedPaletteManager(Level level, int zoneIndex) {
        if (!(level instanceof CdLevel stage) || currentImage == null) return null;
        return com.openggf.game.soniccd.zones.CdZones.fragment(stage.payload().stage().zone())
                .createPaletteCycle(stage.payload(), level, currentImage);
    }

    /**
     * UpdateGlobalAnims, the stage-independent clocks (Level/Main.asm:513-549), followed by the
     * stage zone's animated tiles; zones without any contribute nothing.
     */
    @Override
    public AnimatedPatternManager loadAnimatedPatternManager(Level level, int zoneIndex) {
        AnimatedPatternManager zoneTiles = null;
        if (level instanceof CdLevel stage && currentImage != null) {
            zoneTiles = com.openggf.game.soniccd.zones.CdZones.fragment(stage.payload().stage().zone())
                    .createAnimatedTiles(stage.payload(), level, currentImage);
        }
        // A zone that already supplies the ring clock must remain the registered
        // manager so objects can read its timers and rewind can capture them.
        if (zoneTiles instanceof StageRingAnimationFrameProvider) return zoneTiles;
        return new com.openggf.game.soniccd.objects.common.CdGlobalAnimations(zoneTiles);
    }

    /** An authored act does not retain the native stage or its art. */
    void retireNativeStage() {
        current = null;
        currentImage = null;
        currentDemo = null;
        demoImage = null;
        demoEntryInputReads = 0;
        projectStart = null;
    }

    public CdLevel currentLevel() { return current; }

    CdStageDemo currentDemo() { return currentDemo; }

    int nextDemoSample(int completedIterations) {
        return demoEntryInputReads + completedIterations;
    }

    int demoWord(int index) {
        return demoImage.u16(CdStageCatalogue.entry(currentDemo).demoInput() + index * 2);
    }

    /** Source of the catalogued stage object and presentation tables, or null before the first load. */
    public CdStageImage currentImage() { return currentImage; }

    @Override
    public int[] getStartPosition(int zoneIndex, int actIndex) {
        CdStagePayload payload = SonicCdZoneRegistry.payload(zoneIndex, actIndex);
        return current != null && current.payload() == payload
                ? (projectStart == null ? new int[]{current.startX(), current.startY()} : projectStart.clone()) : null;
    }

    @Override
    public SpriteArtSet loadPlayerSpriteArt(String characterCode) throws IOException {
        if (characterCode == null || !"sonic".equalsIgnoreCase(characterCode.trim())) return null;
        return CdPlayerArt.load(playerImage(), playerEntry());
    }

    @Override
    public Palette loadCharacterPalette(String characterCode) {
        if (characterCode == null || !"sonic".equalsIgnoreCase(characterCode.trim())) return null;
        // A teammate may be transforming when we refresh art. Start from the
        // original disc colours, before any fades or form colours are applied.
        try {
            return CdPlayerArt.normalPalette(playerImage(), playerEntry());
        } catch (IOException failure) {
            throw new java.io.UncheckedIOException(failure);
        }
    }

    private CdStageImage playerImage() throws IOException {
        if (currentDemo != null) return demoImage;
        // Authored terrain has no native stage load. Use the supplied disc's opening stage.
        return currentImage != null ? currentImage : loader.readStage(CdStagePayload.R11A);
    }

    private CdStageCatalogue.Entry playerEntry() {
        return currentDemo != null ? CdStageCatalogue.entry(currentDemo)
                : CdStageCatalogue.entry(currentImage != null ? current.payload() : CdStagePayload.R11A);
    }

    @Override public int getMusicId(int levelIdx) {
        return com.openggf.game.soniccd.audio.SonicCdAudioProfile.stageMusicCommand(CdStagePayload.values()[levelIdx]);
    }
    @Override public Map<GameSound, Integer> getSoundMap() {
        return com.openggf.game.soniccd.audio.SonicCdAudioProfile.soundMap();
    }
    @Override public boolean canRelocateLevels() { return false; }
    @Override public boolean canSave() { return false; }
    @Override public boolean relocateLevels(boolean unsafe) { return false; }
    @Override public boolean save(int levelIdx, Level level) { return false; }
    @Override public int[] getBackgroundScroll(int levelIdx, int cameraX, int cameraY) { return new int[] {0, 0}; }
    @Override public Rom getRom() { return null; }
}
