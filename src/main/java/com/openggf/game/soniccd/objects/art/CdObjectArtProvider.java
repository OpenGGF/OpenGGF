package com.openggf.game.soniccd.objects.art;

import com.openggf.data.RomByteReader;
import com.openggf.game.CrossGameFeatureInternalAccess;
import com.openggf.game.ObjectArtProvider;
import com.openggf.game.common.CommonSpriteDataLoader;
import com.openggf.game.soniccd.CdDiscDataSource;
import com.openggf.game.soniccd.CdStagePayload;
import com.openggf.game.soniccd.level.CdLevel;
import com.openggf.game.soniccd.level.CdStageCatalogue;
import com.openggf.game.soniccd.level.CdStageImage;
import com.openggf.game.soniccd.level.CdStageLoader;
import com.openggf.game.soniccd.objects.common.CdAnimator;
import com.openggf.game.soniccd.objects.common.CdMonitor;
import com.openggf.graphics.GraphicsManager;
import com.openggf.level.ModLevel;
import com.openggf.level.Pattern;
import com.openggf.level.objects.ObjectSpriteSheet;
import com.openggf.level.render.PatternSpriteRenderer;
import com.openggf.level.render.SpriteMappingFrame;
import com.openggf.level.render.SpriteMappingPiece;
import com.openggf.level.rings.RingMappingFrames;
import com.openggf.level.rings.RingSpriteSheet;
import com.openggf.sprites.animation.SpriteAnimationSet;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntUnaryOperator;
import java.util.function.Supplier;

/**
 * Sonic CD object art on the shared object-art owner. Each sheet is the VRAM window an
 * object's base tile word selects ({@code oTile}), filled by the stage's pattern load cues
 * ({@link CdStageVram}); mappings and animation scripts are read from the stage file through
 * {@link CdObjectCatalogue}. Mappings use Sonic 1's format (byte piece count, five-byte
 * pieces, signed word offsets: DrawObjects, Object Functions.asm:333-340,394-412), so the
 * Sonic 1 loader reads them. An object draws its sheet with its tile word's palette line;
 * {@link #tilePalette(int)} and {@link #tilePriority(int)} split that word.
 *
 * <p>The HUD is drawn by objects ({@code ObjHUD}), not by the shared overlay, so the HUD
 * pattern getters return {@code null}.
 */
public final class CdObjectArtProvider implements ObjectArtProvider, com.openggf.game.internal.ObjectDrawnHud {
    public static final String RING = "cd.ring";
    public static final String MONITOR = "cd.monitor";
    public static final String MONITOR_ITEM = "cd.monitor.item";
    public static final String SPRING_UP = "cd.spring.up";
    public static final String SPRING_SIDE = "cd.spring.side";
    public static final String EXPLOSION = "cd.explosion";
    public static final String POINTS = "cd.points";
    public static final String HUD = "cd.hud";
    public static final String TITLE_CARD = "cd.titlecard";
    private static final String SPRING_DIAGONAL = "cd.spring.diagonal.";
    private static final String SPIKES = "cd.spikes.";

    /** move.w #$A7AE,oTile(a1): ObjRing_Init (Ring/Main.asm:157) and ObjLostRing_Init (Ring/Main.asm:361). */
    public static final int RING_TILE = 0xA7AE;
    /** ObjMonitor_Init: move.w #$5A8,oTile(a0) (Monitor and Time Post/Main.asm:305). */
    public static final int MONITOR_TILE = 0x05A8;
    /** ObjMonitorItem_Init: move.w #$85A8,oTile(a0) (Monitor and Time Post/Main.asm:440). */
    public static final int MONITOR_ITEM_TILE = 0x85A8;
    /** ObjSpring_Init: move.w #$520,oTile(a0) (Spring/Main.asm:189). */
    public static final int SPRING_TILE = 0x0520;
    /** ObjPoints_Init: move.w #$6C6,oTile(a0) (HUD and Points/Main.asm:36). */
    public static final int POINTS_TILE = 0x06C6;
    /** ObjHUD_Init: move.w #$8568,oTile(a0) (HUD and Points/Main.asm:90). */
    public static final int HUD_TILE = 0x8568;
    /** ObjTitleCard_Init: move.w #$8360,oTile(a0) (Title Card/Main.asm:46). */
    public static final int TITLE_CARD_TILE = 0x8360;
    /** SetObjectTileID IDs read by the spikes and the diagonal spring (Spikes/Main.asm:24; Spring/Main.asm:218). */
    public static final int TILE_ID_SPIKES = 0x0A;
    public static final int TILE_ID_DIAGONAL_SPRING = 0x0F;
    /** Main.asm:600 LoadLifeIcon: VDP command $74200002 writes VRAM $B420 (tile $5A1), 4 tiles per time zone. */
    private static final int LIFE_ICON_TILE = 0x5A1;
    private static final int LIFE_ICON_BYTES = 0x80;
    /** LevelStart .LoadStdPLCs: moveq #1,d0; bsr.w LoadPLCImm (Level/Main.asm:163-165). */
    private static final int STANDARD_PLC = 1;
    /** The title card's slide-out cue: moveq #2,d0; jmp LoadPLC (Level/_Objects/Title Card/Main.asm:145-148). */
    private static final int TITLE_CARD_PLC = 2;
    /** ObjExplosion_Init selects animation 1 for the monitor's subtype 1 explosion (Explosion/Main.asm:81-83). */
    private static final int MONITOR_EXPLOSION_ANIM = 1;

    private final Supplier<CdLevel> levels;
    private final Supplier<CdStageImage> images;
    private final Supplier<CdDiscDataSource> discs;
    private final Map<String, ObjectSpriteSheet> sheets = new LinkedHashMap<>();
    private final Map<String, PatternSpriteRenderer> renderers = new HashMap<>();
    private final Map<String, SpriteAnimationSet> animations = new HashMap<>();
    private com.openggf.sprites.art.SpriteArtSet donorLifeArt;
    private com.openggf.sprites.render.PlayerSpriteRenderer donorLife;
    /** The lives piece's replacement icon: a donor's life art, or a creator leader's HUD icon. */
    public com.openggf.sprites.render.PlayerSpriteRenderer donorLifeRenderer() {
        if (donorLife != null && workshopLife) {
            var main = com.openggf.game.GameServices.sprites().getMainPlayable();
            if (main != null && main.getSpriteRenderer() != null)
                com.openggf.sprites.render.PlayerResidentBanks.shareWorkshopPalette(main.getSpriteRenderer(), donorLife);
        }
        if (donorLife != null && creatorLife) {
            // The leader's private palette context exists once its art is initialized.
            var sprites = com.openggf.game.GameServices.spritesOrNull();
            var player = sprites == null ? null : sprites.getMainPlayable();
            var renderer = player == null ? null : player.getSpriteRenderer();
            if (renderer == null || renderer.getRenderContext() == null) return null;
            donorLife.setRenderContext(renderer.getRenderContext());
        }
        return donorLife;
    }
    /** Whether {@link #donorLifeArt} is a creator leader's icon rather than donor art. */
    private boolean creatorLife;
    private boolean workshopLife;
    private CdStagePayload loaded;
    private CdStageImage image;
    private CdObjectCatalogue.Entry entry;
    private CdStageVram vram;
    private Supplier<CdAnimator> springAnimation;
    private byte[] authoredMonitorScript;
    private byte[] authoredMonitorExplosionScript;

    public CdObjectArtProvider(Supplier<CdLevel> levels, Supplier<CdStageImage> images) {
        this(levels, images, () -> null);
    }

    public CdObjectArtProvider(Supplier<CdLevel> levels, Supplier<CdStageImage> images, Supplier<CdDiscDataSource> discs) {
        this.levels = levels;
        this.images = images;
        this.discs = discs;
    }

    @Override
    public void loadArtForZone(int zoneIndex) throws IOException {
        if (zoneIndex == -1) {
            clearStageArt();
            loadAuthoredCommonArt();
            return;
        }
        CdLevel level = levels.get();
        CdStageImage stage = images.get();
        if (level == null || stage == null) throw new IllegalStateException("Sonic CD object art needs a loaded stage");
        if (level.payload() == loaded && stage == image) return;
        clearStageArt();
        image = stage;
        loaded = level.payload();
        entry = CdObjectCatalogue.entry(loaded);
        vram = loadVram(stage, loaded);
        var manager = com.openggf.game.GameServices.levelOrNull();
        var world = manager == null ? null : manager.getWorldSession();
        if (world != null) {
            var workshop = world.resolvedGameModule().getGameService(com.openggf.game.workshop.WorkshopLaunch.class);
            var helmet = com.openggf.game.workshop.WorkshopLife.helmet(workshop);
            if (helmet != null) {
                donorLifeArt = lifeArt(helmet);
                workshopLife = true;
            }
        }
        if (CrossGameFeatureInternalAccess.mainArt() != null) {
            String character = com.openggf.game.session.ActiveGameplayTeamResolver.resolveMainCharacterCode(
                    com.openggf.game.GameServices.configuration());
            Pattern[] icon = CrossGameFeatureInternalAccess.loadLifeArt(
                    CrossGameFeatureInternalAccess.mainArt(), character);
            var frame = new SpriteMappingFrame(List.of(new SpriteMappingPiece(0, 0, 2, 2, 0, false, false, 0, false)));
            donorLifeArt = lifeArt(icon);
        }
        var creator = creatorArt();
        if (donorLifeArt == null && creator != null && creator.hudLifeIcon() != null) {
            // The creator's indexed 16x16 icon replaces LoadLifeIcon's four tiles in its own palette.
            donorLifeArt = lifeArt(com.openggf.game.presentation.CharacterNameComposer.tiles(creator.hudLifeIcon()));
            creatorLife = true;
        }
        RomByteReader reader = stage.reader();

        registerDebugPreviews(level, reader);
        register(RING, sheet(reader, entry.ringMappings(), RING_TILE));
        animations.put(RING, animationSet(reader, entry.ringAnimations()));
        register(MONITOR, oneUpFace(sheet(reader, entry.monitorMappings(), MONITOR_TILE)));
        animations.put(MONITOR, animationSet(reader, entry.monitorAnimations()));
        register(MONITOR_ITEM, oneUpFace(monitorItemSheet(reader, entry.monitorMappings(), vram)));
        registerFixedSprings(stage, entry, vram);
        sectionSheets.add(new SectionSheet(SPRING_UP, entry.springMappings1(), SPRING_TILE));
        sectionSheets.add(new SectionSheet(SPRING_SIDE, entry.springMappings2(), SPRING_TILE));
        for (int tile : objectTileIds(TILE_ID_DIAGONAL_SPRING)) {
            registerSectionSheet(SPRING_DIAGONAL + tile, entry.springMappings3(), tile);
        }
        if (entry.hasSpikes()) {
            for (int tile : objectTileIds(TILE_ID_SPIKES)) registerSectionSheet(SPIKES + tile, entry.spikesMappings(), tile);
        }
        register(EXPLOSION, sheet(reader, entry.explosionMappings(), entry.explosionTile()));
        animations.put(EXPLOSION, animationSet(reader, entry.explosionAnimations()));
        register(POINTS, sheet(reader, entry.pointsMappings(), POINTS_TILE));
        ObjectSpriteSheet hud = sheet(reader, entry.hudMappings(), HUD_TILE);
        if (donorLifeArt != null) {
            var frames = new ArrayList<SpriteMappingFrame>();
            for (int i = 0; i < hud.getFrameCount(); i++) frames.add(i == 1
                    ? new SpriteMappingFrame(hud.getFrame(i).pieces().subList(1, hud.getFrame(i).pieces().size()))
                    : hud.getFrame(i));
            hud = new ObjectSpriteSheet(hud.getPatterns(), frames, hud.getPaletteIndex(), hud.getFrameDelay());
        }
        register(HUD, hud);
        register(TITLE_CARD, sheet(reader, entry.titleCardMappings(), TITLE_CARD_TILE));
        // Per-owner sheets: the common fragment, then the loaded zone's fragment (each lane owns its own).
        for (var fragment : com.openggf.game.soniccd.objects.SonicCdObjectRegistry.artFragments(loaded.stage().zone())) {
            fragment.registerArt(this);
        }
        if (sectionAt == null) {
            // A stage without sections of its own: the title card's list only.
            CdStageVram gameplay = vram.copy();
            int plcLists = CdStageCatalogue.entry(loaded).plcLists();
            if (CdStageVram.hasPlc(stage, plcLists, TITLE_CARD_PLC)) gameplay.loadPlc(stage, plcLists, TITLE_CARD_PLC);
            useSections(List.of(gameplay), cameraX -> 0);
        }
    }

    private void registerDebugPreviews(CdLevel level, RomByteReader reader) {
        for (var item : level.debugItems()) {
            int offset = (item.mappingAddress() & 0xFFFFFF) - CdStageImage.WORD_RAM;
            // The R11D count includes one row of following code. Keep the
            // retail catalogue index, but it has no level-file sprite mapping.
            if (offset < 0 || offset >= reader.size() || sheets.containsKey(item.artKey())) continue;
            var frame = CommonSpriteDataLoader.loadVer1MappingFramesWithSignedOffsets(
                    reader, offset, item.frame() + 1).getLast();
            var frames = withTilePriority(List.of(frame), item.tile());
            register(item.artKey(), new ObjectSpriteSheet(vram.window(item.tile() & 0x7FF, span(frames)),
                    frames, tilePalette(item.tile()), 1));
        }
    }

    private void loadAuthoredCommonArt() throws IOException {
        CdDiscDataSource disc = discs.get();
        if (disc == null) return;
        // PLC_Std (Palmtree Panic/Data (Act 1 Present).asm:54-77) contains the spring, monitor and explosion art.
        // Decode the common cue into a temporary buffer. The act keeps its authored layout and palettes.
        CdStagePayload source = CdStagePayload.R11A;
        CdStageImage stage = new CdStageLoader(disc).readStage(source);
        CdStageVram common = new CdStageVram();
        common.loadPlc(stage, CdStageCatalogue.entry(source).plcLists(), STANDARD_PLC);
        var tables = CdObjectCatalogue.entry(source);
        registerFixedSprings(stage, tables, common);

        var levels = com.openggf.game.GameServices.levelOrNull();
        if (levels != null && levels.getCurrentLevel() instanceof ModLevel authored
                && authored.getObjects().stream().anyMatch(CdMonitor::isTenRingPlacement)) {
            registerAuthoredMonitorArt(stage, tables, common);
        }
    }

    private void registerAuthoredMonitorArt(CdStageImage stage, CdObjectCatalogue.Entry tables, CdStageVram common)
            throws IOException {
        RomByteReader reader = stage.reader();
        var monitor = sheet(reader, tables.monitorMappings(), MONITOR_TILE, common);
        var item = monitorItemSheet(reader, tables.monitorMappings(), common);
        var explosion = sheet(reader, tables.explosionMappings(), tables.explosionTile(), common);
        authoredMonitorScript = detachedScript(stage, reader, tables.monitorAnimations(), CdMonitor.TEN_RING_SUBTYPE,
                0xFF, monitor.getFrameCount());
        authoredMonitorExplosionScript = detachedScript(stage, reader, tables.explosionAnimations(),
                MONITOR_EXPLOSION_ANIM, 0xFC, explosion.getFrameCount());
        register(MONITOR, oneUpFace(monitor));
        register(MONITOR_ITEM, oneUpFace(item));
        register(EXPLOSION, explosion);
    }

    /** Copy only the delay, frame bytes and terminal command of the selected script. */
    private static byte[] detachedScript(CdStageImage stage, RomByteReader reader, int table, int anim,
                                         int terminal, int frameCount) throws IOException {
        int offset = table + (short) stage.u16(table + anim * 2);
        var script = CommonSpriteDataLoader.parseAnimationScript(reader, offset);
        if (script.frames().isEmpty() || script.flatByteAt(script.frames().size()) != terminal
                || script.frames().stream().anyMatch(frame -> frame >= 0x80 || (frame & 0x1F) >= frameCount)) {
            throw new IOException("Unexpected common Sonic CD animation at stage offset " + offset);
        }
        return stage.slice(offset, script.frames().size() + 2);
    }

    private void registerFixedSprings(CdStageImage stage, CdObjectCatalogue.Entry tables, CdStageVram tiles) {
        RomByteReader reader = stage.reader();
        register(SPRING_UP, sheet(reader, tables.springMappings1(), SPRING_TILE, tiles));
        register(SPRING_SIDE, sheet(reader, tables.springMappings2(), SPRING_TILE, tiles));
        int script = tables.springAnimations();
        animations.put(SPRING_UP, animationSet(reader, script));
        springAnimation = () -> new CdAnimator(stage, script, 0);
    }

    /** A spring owns its script cursor and timer, including in an authored act. */
    public CdAnimator newSpringAnimator() {
        return springAnimation == null ? null : springAnimation.get();
    }

    public CdAnimator newMonitorAnimator(int subtype) {
        if (entry != null) return new CdAnimator(image, entry.monitorAnimations(), subtype);
        return subtype == CdMonitor.TEN_RING_SUBTYPE && authoredMonitorScript != null
                ? new CdAnimator(authoredMonitorScript, subtype) : null;
    }

    public CdAnimator newExplosionAnimator(int anim) {
        if (entry != null) return new CdAnimator(image, entry.explosionAnimations(), anim);
        return anim == MONITOR_EXPLOSION_ANIM && authoredMonitorExplosionScript != null
                ? new CdAnimator(authoredMonitorExplosionScript, anim) : null;
    }

    private void clearStageArt() {
        donorLife = null;
        donorLifeArt = null;
        creatorLife = false;
        workshopLife = false;
        image = null;
        loaded = null;
        entry = null;
        vram = null;
        springAnimation = null;
        authoredMonitorScript = null;
        authoredMonitorExplosionScript = null;
        sheets.clear();
        renderers.clear();
        animations.clear();
        zoneArt.clear();
        sectionSheets.clear();
        sectionKeys.clear();
        sectionAt = null;
    }

    // --- Fragment art API: object fragments register their own sheets through these. ---

    /** The stage payload whose art is loaded. */
    public CdStagePayload payload() { return loaded; }

    /** The decoded stage this art belongs to, also while an editor shows a copy of it; null for the common art alone. */
    public CdLevel stage() {
        CdLevel level = loaded == null ? null : levels.get();
        return level != null && level.payload() == loaded ? level : null;
    }

    /** VRAM after the level-start cues; sheets for later cues are built from {@code vram().copy()}. */
    public CdStageVram vram() { return vram; }

    /** A common sheet that a later cue may fill: its key, mapping table and tile word. */
    private record SectionSheet(String key, int table, int tileWord) { }

    private final List<SectionSheet> sectionSheets = new ArrayList<>();
    /** One key per camera section, for the sheets whose tiles differ between sections. */
    private final Map<String, List<String>> sectionKeys = new HashMap<>();
    private IntUnaryOperator sectionAt;

    /**
     * Registers a sheet of an object that several zones place. Its tiles may arrive after the level-start cues, so
     * the zone's {@link #useSections} cuts it again.
     */
    public void registerSectionSheet(String key, int table, int tileWord) {
        register(key, sheet(image.reader(), table, tileWord));
        sectionSheets.add(new SectionSheet(key, table, tileWord));
    }

    /**
     * Cuts the common sheets from the art gameplay draws. The title card's end loads PLC 2
     * ({@code moveq #2,d0; jmp LoadPLC}, Level/_Objects/Title Card/Main.asm:145-148), and a stage with camera sections
     * loads the list of the section the camera is in (LoadSectionArt/UpdateSectionArt, Level/Section Art Load.asm:7-48;
     * InitSectionGfx/UpdateSectionGfx, r7/section_gfx_1a.asm:3-58). Two sections may load different art to the same
     * tiles, such as Stardust Speedway's robot generator and goal post at $75C0 (r7/gfx_lists_1a.asm:60, 76).
     *
     * @param sections the VRAM each section leaves; a stage without sections has one, after PLC 2
     * @param sectionAt the section for a camera X
     */
    public void useSections(List<CdStageVram> sections, IntUnaryOperator sectionAt) {
        this.sectionAt = sectionAt;
        for (SectionSheet owned : sectionSheets) {
            List<SpriteMappingFrame> frames = frames(image.reader(), owned.table());
            int span = span(frames);
            List<byte[]> cut = new ArrayList<>();
            List<String> keys = new ArrayList<>();
            for (int k = 0; k < sections.size(); k++) {
                Pattern[] window = sections.get(k).window(owned.tileWord() & 0x7FF, span);
                byte[] bytes = new byte[window.length * Pattern.PATTERN_SIZE_IN_MEM];
                for (int i = 0; i < window.length; i++) window[i].copyInto(bytes, i * Pattern.PATTERN_SIZE_IN_MEM);
                int same = 0;
                while (same < k && !java.util.Arrays.equals(cut.get(same), bytes)) same++;
                String key = same < k ? keys.get(same) : k == 0 ? owned.key() : owned.key() + "@" + k;
                if (same == k) register(key, new ObjectSpriteSheet(window, frames, tilePalette(owned.tileWord()), 1));
                cut.add(bytes);
                keys.add(key);
            }
            if (keys.stream().distinct().count() > 1) sectionKeys.put(owned.key(), List.copyOf(keys));
        }
    }

    /**
     * Chooses the section whose art the common sheets draw: UpdateSectionArt, once per main loop after the camera has
     * moved (Level/Main.asm:428; r4/main.asm:409; r5/main.asm:388; common/main.asm:450). The choice is level state,
     * which rewind restores with the stage.
     */
    public void chooseSection(int cameraX) {
        if (sectionAt != null) levels.get().flags().artSection = sectionAt(cameraX);
    }

    /** The section for a camera X, for the editor's pictures: nothing chooses one while the stage is not running. */
    public int sectionAt(int cameraX) {
        return sectionAt == null ? 0 : sectionAt.applyAsInt(cameraX);
    }

    /** The section the level chose last ({@link #chooseSection}), for a zone's own section sheets. */
    public int section() {
        return levels.get().flags().artSection;
    }

    /** The key that holds {@code key}'s art in the section the level chose last. */
    public String sectionKey(String key) {
        List<String> keys = sectionKeys.get(key);
        return keys == null ? key : keys.get(section());
    }

    /** The key that holds {@code key}'s art in {@code section}. */
    public String sectionKey(String key, int section) {
        List<String> keys = sectionKeys.get(key);
        return keys == null ? key : keys.get(section);
    }

    /** Per-owner art state for this load (e.g. Palmtree Panic's section VRAM), cleared on every load. */
    public <T> T zoneArt(Class<T> type, java.util.function.Supplier<T> create) {
        return type.cast(zoneArt.computeIfAbsent(type, t -> create.get()));
    }

    /** The lives piece's icon as a one-frame, four-tile player bank at the lives piece's origin. */
    private static com.openggf.sprites.art.SpriteArtSet lifeArt(Pattern[] icon) {
        var frame = new SpriteMappingFrame(List.of(new SpriteMappingPiece(0, 0, 2, 2, 0, false, false, 0, false)));
        return new com.openggf.sprites.art.SpriteArtSet(
                java.util.Arrays.copyOf(icon, 4), List.of(frame),
                List.of(new com.openggf.level.render.SpriteDplcFrame(List.of(
                        new com.openggf.level.render.TileLoadRequest(0, 4)))), 0, 0, 1, 4, null, null);
    }

    /** A creator leader's Sonic CD presentation, or {@code null} for stock and donated characters. */
    private static com.openggf.game.CharacterPresentation.Art creatorArt() throws IOException {
        if (CrossGameFeatureInternalAccess.mainArt() != null) return null;
        var presentation = com.openggf.game.presentation.StageCharacterPresentation.presentation(
                com.openggf.game.presentation.StageCharacterPresentation.activeDefinition(), com.openggf.game.GameId.SCD);
        return presentation == null ? null : presentation.art().get(com.openggf.game.CharacterPresentation.Host.SCD);
    }

    /**
     * .OneUp's face is the 2x2 piece at monitor tile $12, shared by the monitor and the rising item
     * (scddisasm src/Level/_Objects/Monitor and Time Post/Data/Mappings.asm:23-28); a creator leader's
     * face replaces those four tiles in the leader's palette.
     */
    private static ObjectSpriteSheet oneUpFace(ObjectSpriteSheet sheet) throws IOException {
        var art = creatorArt();
        var face = art == null ? null : art.oneUpFace();
        if (face == null || face.width() != 16 || face.height() != 16 || sheet.getPatterns().length < ONE_UP_TILE + 4)
            return sheet;
        Pattern[] patterns = sheet.getPatterns().clone();
        System.arraycopy(com.openggf.game.presentation.CharacterNameComposer.tiles(face), 0, patterns, ONE_UP_TILE, 4);
        var frames = new ArrayList<SpriteMappingFrame>();
        for (int i = 0; i < sheet.getFrameCount(); i++) frames.add(sheet.getFrame(i));
        return com.openggf.game.presentation.CharacterIconPalette.monitor(
                new ObjectSpriteSheet(patterns, frames, sheet.getPaletteIndex(), sheet.getFrameDelay()),
                com.openggf.game.presentation.StageCharacterPresentation.presentation(
                        com.openggf.game.presentation.StageCharacterPresentation.activeDefinition(), com.openggf.game.GameId.SCD),
                com.openggf.game.CharacterPresentation.Host.SCD, ONE_UP_TILE);
    }

    /** .OneUp's face tile ({@code dc.b $F6, 5, 0, $12, $F8}). */
    private static final int ONE_UP_TILE = 0x12;

    /** The owner state registered by {@link #zoneArt(Class, java.util.function.Supplier)}, or {@code null}. */
    public <T> T zoneArt(Class<T> type) { return type.cast(zoneArt.get(type)); }

    private final Map<Class<?>, Object> zoneArt = new HashMap<>();


    /** VRAM after the level's immediate cues (Level/Main.asm:156-166, 267) and LoadLifeIcon (Level/Main.asm:599-614). */
    public static CdStageVram loadVram(CdStageImage stage, CdStagePayload payload) throws IOException {
        var stageEntry = CdStageCatalogue.entry(payload);
        CdStageVram vram = new CdStageVram();
        int levelPlc = stage.u8(stageEntry.levelDataIndex());
        if (levelPlc != 0) vram.loadPlc(stage, stageEntry.plcLists(), levelPlc);
        vram.loadPlc(stage, stageEntry.plcLists(), STANDARD_PLC);
        // LoadLifeIcon: lsl.w #7 of timeZone (bit 7 cleared) selects the period's icon.
        int timeZone = CdLevel.nativeTimeZone(payload.stage().period());
        var objects = CdObjectCatalogue.entry(payload);
        vram.write(LIFE_ICON_TILE, stage.slice(objects.lifeIconArt() + timeZone * LIFE_ICON_BYTES, LIFE_ICON_BYTES));
        return vram;
    }

    /** The shared ring owner's sheet: Ani_Ring sparkle is frames 4-7 at delay 5 (Ring/Data/Animations.asm). */
    public static RingSpriteSheet ringSheet(CdStageImage stage, CdStagePayload payload, CdStageVram vram) {
        var objects = CdObjectCatalogue.entry(payload);
        List<SpriteMappingFrame> frames = frames(stage.reader(), objects.ringMappings());
        Pattern[] patterns = vram.window(RING_TILE & 0x7FF, span(frames));
        // UpdateGlobalAnims .Rings: timer 7 (8 frames per step), 4 frames (Level/Main.asm:521-525).
        return new RingSpriteSheet(patterns, RingMappingFrames.fromMappings(withTilePriority(frames, RING_TILE)),
                tilePalette(RING_TILE), 8, 6, 4, 4);
    }

    public static int tilePalette(int tileWord) { return (tileWord >> 13) & 3; }
    public static boolean tilePriority(int tileWord) { return (tileWord & 0x8000) != 0; }
    public static String spikesKey(int tileWord) { return SPIKES + (tileWord & 0xFFFF); }
    public static String diagonalSpringKey(int tileWord) { return SPRING_DIAGONAL + (tileWord & 0xFFFF); }

    /** The stage file and catalogue entry this art came from (HUD digit art is read from it). */
    public CdStageImage image() { return image; }
    public CdObjectCatalogue.Entry entry() { return entry; }

    /**
     * SetObjectTileID (Object Tile ID Set.asm:7-17): the tile word for an object's tile-ID
     * index and secondary subtype, or -1 when the stage links the null variant. Collision Chaos, Quartz Quadrant,
     * Stardust Speedway and Metallic Madness link a routine without the table, which writes the diagonal spring's
     * word whatever the subtype: {@code move.w #$4F2,obj.sprite_tile(a0)} (r3/section_gfx_1b.asm:72-78,
     * r5/section_gfx_1a.asm:82-84, r7/section_gfx_1a.asm:62-64, r8/section_gfx_1.asm:76-84).
     */
    public int objectTileId(int index, int subtype2) {
        if (!entry.hasObjectTileIds()) return index == TILE_ID_DIAGONAL_SPRING ? entry.offset("diagonalSpringTile") : -1;
        List<Integer> tiles = objectTileIds(index);
        return subtype2 < tiles.size() ? tiles.get(subtype2) : -1;
    }

    public List<Integer> objectTileIds(int index) {
        List<Integer> out = new ArrayList<>();
        if (!entry.hasObjectTileIds()) {
            int tile = objectTileId(index, 0);
            if (tile >= 0) out.add(tile);
            return out;
        }
        int table = entry.objectTileIds();
        int count = image.u16(table) / 2;
        int start = table + image.u16(table + index * 2);
        // A list runs to the next distinct list start (ObjectTileIDs word lists).
        int end = Integer.MAX_VALUE;
        for (int i = 0; i < count; i++) {
            int other = table + image.u16(table + i * 2);
            if (other > start && other < end) end = other;
        }
        if (end == Integer.MAX_VALUE) end = start + 2;
        for (int at = start; at < end; at += 2) out.add(image.u16(at));
        return out;
    }

    public ObjectSpriteSheet sheet(RomByteReader reader, int table, int tileWord) {
        return sheet(reader, table, tileWord, vram);
    }

    /** A sheet over {@code from}'s window at the tile word (a VRAM state after a later cue). */
    public ObjectSpriteSheet sheet(RomByteReader reader, int table, int tileWord, CdStageVram from) {
        return sheet(reader, table, tileWord, from, frameCount(reader, table));
    }

    /** A sheet over a table of {@code count} frames, for a table {@link #frameCount} cannot measure. */
    public ObjectSpriteSheet sheet(RomByteReader reader, int table, int tileWord, CdStageVram from, int count) {
        List<SpriteMappingFrame> frames = frames(reader, table, count);
        return new ObjectSpriteSheet(from.window(tileWord & 0x7FF, span(frames)), frames, tilePalette(tileWord), 1);
    }

    /**
     * ObjMonitorItem_Init selects the first piece after the frame count and sets sprite flag bit 5.
     * DrawObjects .StaticMap draws exactly that piece, without consulting oMapFrame
     * (Level/Object Functions.asm:328-345; Level/_Objects/Monitor and Time Post/Main.asm:446-459).
     */
    private ObjectSpriteSheet monitorItemSheet(RomByteReader reader, int table, CdStageVram tiles) {
        List<SpriteMappingFrame> frames = new ArrayList<>();
        for (int k = 0; k < 8; k++) {
            int piece = table + (short) reader.readU16BE(table + k * 2) + 1;
            int size = reader.readU8(piece + 1);
            int tile = reader.readU16BE(piece + 2);
            frames.add(new SpriteMappingFrame(List.of(new SpriteMappingPiece(
                    (byte) reader.readU8(piece + 4), (byte) reader.readU8(piece),
                    ((size >> 2) & 3) + 1, (size & 3) + 1, tile & 0x7FF,
                    (tile & 0x800) != 0, (tile & 0x1000) != 0, (tile >> 13) & 3,
                    (tile & 0x8000) != 0))));
        }
        return new ObjectSpriteSheet(tiles.window(MONITOR_ITEM_TILE & 0x7FF, span(frames)), frames,
                tilePalette(MONITOR_ITEM_TILE), 1);
    }

    /**
     * The frames of a mapping table, counted by {@link #frameCount}. DrawObjects reads the piece
     * count with {@code subq.b #1,d1; bmi.s .DrawDone} (Level/Object Functions.asm:337-340), so a
     * count of 0 or $81-$FF draws nothing: the {@code dc.b $FF,0} blink frames the freezer's
     * script alternates with (Level/Wacky Workbench/Objects/Freezer/Data/Mappings.asm:9,153-155) are
     * empty, not 255 pieces of the following bytes.
     */
    public static List<SpriteMappingFrame> frames(RomByteReader reader, int table) {
        return frames(reader, table, frameCount(reader, table));
    }

    private static List<SpriteMappingFrame> frames(RomByteReader reader, int table, int count) {
        List<SpriteMappingFrame> frames = new ArrayList<>(
                CommonSpriteDataLoader.loadVer1MappingFramesWithSignedOffsets(reader, table, count));
        for (int i = 0; i < frames.size(); i++) {
            if (drawnPieces(reader, table + (short) reader.readU16BE(table + i * 2)) == 0) {
                frames.set(i, new SpriteMappingFrame(List.of()));
            }
        }
        return frames;
    }

    /** The pieces DrawObjects draws for a frame's count byte: 1-$80 as read, otherwise none. */
    private static int drawnPieces(RomByteReader reader, int frame) {
        int count = reader.readU8(frame);
        return ((count - 1) & 0x80) != 0 ? 0 : count;
    }

    /**
     * A mapping table's frame count. The table cannot run past the lowest positive word offset,
     * but the stage files often place sibling tables back to back ahead of their shared frame
     * data, e.g. {@code MapSpr_Spring1} then {@code MapSpr_Spring2}
     * (Level/_Objects/Spring/Data/Mappings.asm:1-9), so that bound alone also counts the next
     * table's words. Read from the wrong base those words point a table-length short of their
     * frames, into the middle of a frame this table already owns. Real frames never overlap
     * (two entries may share one frame), so the table ends at the first entry whose frame
     * overlaps an earlier entry's bytes or leaves the file. The last sibling's overrun reads
     * the first frames' bytes as words instead, which point at arbitrary data. A piece's size
     * byte is copied to the sprite's size field (DrawSprite, Level/Object Functions.asm:399),
     * which uses bits 0-3 only, and no shipped frame sets the others, so an entry whose frame has
     * a size byte above $0F also ends the table.
     */
    public static int frameCount(RomByteReader reader, int table) {
        int count = 256;
        for (int i = 0; i < count; i++) {
            int offset = (short) reader.readU16BE(table + i * 2);
            if (offset > 0) count = Math.min(count, offset / 2);
        }
        int[] starts = new int[count];
        int[] ends = new int[count];
        for (int i = 0; i < count; i++) {
            int start = table + (short) reader.readU16BE(table + i * 2);
            if (start < 0 || start >= reader.size()) return Math.max(i, 1);
            // A zero count may be any zero byte: the powerup's frame 0 inside frame 1
            // (Level/_Objects/Powerup/Data/Mappings.asm:2-3,15-26), or the table's own first
            // byte for the MMZ boss panels' .Sprites-.Sprites entries (sprites/r8/boss_panel_4.asm:6-9).
            boolean shared = reader.readU8(start) == 0;
            // Otherwise [table, table + 2 * count) holds this table's words and its siblings', never a frame.
            if (!shared && start >= table && start < table + 2 * count) return Math.max(i, 1);
            int end = start + 1 + 5 * drawnPieces(reader, start);
            if (end > reader.size()) return Math.max(i, 1);
            for (int piece = start + 1; piece < end; piece += 5) {
                if ((reader.readU8(piece + 1) & 0xF0) != 0) return Math.max(i, 1);
            }
            for (int j = 0; j < i && !shared; j++) {
                if (ends[j] > starts[j] + 1 && start != starts[j] && start < ends[j] && starts[j] < end) {
                    return Math.max(i, 1);
                }
            }
            starts[i] = start;
            ends[i] = end;
        }
        return count;
    }

    public static int span(List<SpriteMappingFrame> frames) {
        int span = 1;
        for (SpriteMappingFrame frame : frames) {
            for (SpriteMappingPiece piece : frame.pieces()) {
                span = Math.max(span, piece.tileIndex() + piece.widthTiles() * piece.heightTiles());
            }
        }
        return Math.min(span, CdStageVram.TILE_COUNT);
    }

    private static List<SpriteMappingFrame> withTilePriority(List<SpriteMappingFrame> frames, int tileWord) {
        if (!tilePriority(tileWord)) return frames;
        List<SpriteMappingFrame> out = new ArrayList<>(frames.size());
        for (SpriteMappingFrame frame : frames) {
            List<SpriteMappingPiece> pieces = new ArrayList<>();
            for (SpriteMappingPiece p : frame.pieces()) {
                // Pattern word + oTile: bit 15 adds modulo 16 bits, so it toggles (DrawObjects).
                pieces.add(new SpriteMappingPiece(p.xOffset(), p.yOffset(), p.widthTiles(), p.heightTiles(),
                        p.tileIndex(), p.hFlip(), p.vFlip(), p.paletteIndex(), !p.priority()));
            }
            out.add(new SpriteMappingFrame(pieces));
        }
        return out;
    }

    private static SpriteAnimationSet animationSet(RomByteReader reader, int table) {
        return CommonSpriteDataLoader.loadAnimationSet(reader, table, reader.readU16BE(table) / 2);
    }

    public void register(String key, ObjectSpriteSheet sheet) {
        sheets.put(key, sheet);
        renderers.put(key, new PatternSpriteRenderer(sheet));
    }

    @Override public PatternSpriteRenderer getRenderer(String key) { return renderers.get(key); }
    @Override public ObjectSpriteSheet getSheet(String key) { return sheets.get(key); }
    @Override public SpriteAnimationSet getAnimations(String key) { return animations.get(key); }
    @Override public int getZoneData(String key, int zoneIndex) { return -1; }
    @Override public Pattern[] getHudDigitPatterns() { return null; }
    @Override public Pattern[] getHudTextPatterns() { return null; }
    @Override public Pattern[] getHudLivesPatterns() { return null; }
    @Override public Pattern[] getHudLivesNumbers() { return null; }
    @Override public List<String> getRendererKeys() { return new ArrayList<>(sheets.keySet()); }

    @Override
    public int getRegularPatternCount() {
        return sheets.values().stream().mapToInt(sheet -> sheet.getPatterns().length).sum()
                + (donorLifeArt == null ? 0 : donorLifeArt.bankSize());
    }

    @Override
    public int ensurePatternsCached(GraphicsManager graphicsManager, int baseIndex) {
        int next = baseIndex;
        for (var e : sheets.entrySet()) {
            renderers.get(e.getKey()).ensurePatternsCached(graphicsManager, next);
            next += e.getValue().getPatterns().length;
        }
        if (donorLifeArt != null) {
            // The icon belongs to this provider's regular object allocation. Cartridge
            // tile addresses (especially zero, the host's blank tile) are not ours.
            var art = donorLifeArt;
            donorLife = new com.openggf.sprites.render.PlayerSpriteRenderer(
                    new com.openggf.sprites.art.SpriteArtSet(art.artTiles(), art.mappingFrames(),
                            art.dplcFrames(), art.paletteIndex(), next, art.frameDelay(), art.bankSize(),
                            art.animationProfile(), art.animationSet()), graphicsManager);
            if (!creatorLife && !workshopLife) donorLife.setRenderContext(CrossGameFeatureInternalAccess.mainArt().getDonorRenderContext());
            donorLife.ensureCached(graphicsManager);
            next += art.bankSize();
        }
        return next;
    }

    @Override public boolean isReady() { return loaded != null || springAnimation != null; }
}
