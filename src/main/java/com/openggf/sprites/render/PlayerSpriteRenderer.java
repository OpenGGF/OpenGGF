package com.openggf.sprites.render;

import com.openggf.game.GameServices;
import com.openggf.game.resources.DynamicArtLifecycleService;
import com.openggf.graphics.GraphicsManager;
import com.openggf.graphics.SpriteMaskReplayRole;
import com.openggf.graphics.SpriteSatInternalAccess;
import com.openggf.graphics.RenderContext;
import com.openggf.level.PatternDesc;
import com.openggf.level.render.DynamicPatternBank;
import com.openggf.level.render.SpritePieceRenderer;
import com.openggf.level.render.SpriteMappingEmitter;
import com.openggf.level.render.SpriteDplcFrame;
import com.openggf.level.render.SpriteMappingFrame;
import com.openggf.sprites.art.SpriteArtSet;

import java.util.Objects;

/**
 * Renders playable sprites using mapping frames and DPLC-driven tile updates.
 */
@com.openggf.game.ModApi
public class PlayerSpriteRenderer {
    private final SpriteArtSet artSet;
    private final PlayerHeadProfile headProfile;
    private final DynamicPatternBank patternBank;
    private final GraphicsManager graphicsManager;
    private SpriteSatInternalAccess.Engine sat;
    private final PatternDesc reusableDesc = new PatternDesc();
    private RenderContext renderContext;
    private int lastFrame = -1;
    private int headFragmentBase = -1;
    /** Set when a native owner models this bank's DPLC command path itself. */
    private boolean residentBankExternal;
    private boolean residentBankQueued;

    public PlayerSpriteRenderer(SpriteArtSet artSet) {
        this(artSet, GameServices.graphics());
    }

    public PlayerSpriteRenderer(SpriteArtSet artSet, GraphicsManager graphicsManager) {
        this.artSet = artSet;
        this.headProfile = PlayerHeadProfile.resolve(artSet);
        this.graphicsManager = Objects.requireNonNull(graphicsManager, "graphicsManager");
        int capacity = Math.max(0, artSet.bankSize());
        this.patternBank = new DynamicPatternBank(artSet.basePatternIndex(), capacity);
    }

    public void setRenderContext(RenderContext ctx) {
        this.renderContext = ctx;
    }

    /** The palette context draws resolve through, or null for the level's own lines 0-3. */
    public RenderContext getRenderContext() {
        return renderContext;
    }

    /** The logical palette line (0-3) the art's mappings draw with. */
    public int paletteLine() {
        return artSet.paletteIndex();
    }

    public void ensureCached(GraphicsManager graphicsManager) {
        if (!residentBankExternal) patternBank.ensureCached(graphicsManager);
    }

    /** Live virtual pattern-bank base used by compatibility/runtime diagnostics. */
    public int patternBankBase() {
        return patternBank.getBasePatternIndex();
    }

    /** Number of DPLC pattern slots owned by this renderer. */
    public int patternBankCapacity() {
        return patternBank.getPatterns().length;
    }

    /**
     * Invalidates the DPLC frame cache, forcing tile re-upload on the next draw.
     * Must be called after a seamless level transition that reloads the pattern
     * buffer — the old VRAM tiles are gone but {@code lastFrame} would otherwise
     * prevent re-upload.
     */
    public void invalidateDplcCache() {
        lastFrame = -1;
    }

    public void drawFrame(int frameIndex, int originX, int originY, boolean hFlip, boolean vFlip) {
        SpriteMappingFrame frame = prepareFrame(frameIndex);
        if (frame == null) return;
        var subject = com.openggf.graphics.SpritePresentation.subject(graphicsManager);
        PlayerHeadProfile.FrameHead mask = headPresentationStatus(frameIndex);
        boolean head = subject.part() == com.openggf.graphics.SpritePresentation.Part.BODY
                && subject.headScalePercent() != 100 && mask.kind() == PlayerHeadProfile.Kind.MASKED;
        if (head && headFragmentBase < 0)
            headFragmentBase = graphicsManager.playerHeadFragmentBase(patternBank.getBasePatternIndex());
        var versions = head ? com.openggf.level.render.SpritePresentationRenderer.patternVersions(
                patternBank.getBasePatternIndex(), patternBank.getPatterns(), frame) : java.util.Map.<Integer,
                com.openggf.graphics.SpritePresentation.PatternVersion>of();
        boolean collectingSat = graphicsManager.isSpriteSatCollectionActive();
        // Earlier opaque VDP pieces win. Collect in native order, but emit
        // painter pieces back-to-front, as PatternSpriteRenderer already does.
        for (int ordinal = 0; ordinal < frame.pieces().size(); ordinal++) {
            int i = collectingSat ? ordinal : frame.pieces().size() - 1 - ordinal;
            var piece = frame.pieces().get(i);
            Runnable nativeDraw = () -> {
                if (graphicsManager.isSpriteSatCollectionActive()) {
                    if (sat == null) sat = SpriteSatInternalAccess.engine(graphicsManager);
                    SpriteMappingEmitter.submitSatPiece(piece, originX, originY, patternBank.getBasePatternIndex(),
                            resolveRenderPaletteIndex(artSet.paletteIndex()), hFlip, vFlip, sat,
                            SpriteMaskReplayRole.NORMAL);
                } else {
                    SpritePieceRenderer.renderPiece(piece, originX, originY, patternBank.getBasePatternIndex(),
                            artSet.paletteIndex(), hFlip, vFlip, this::drawPattern);
                }
            };
            if (head) {
                com.openggf.graphics.SpritePresentation.withHead(graphicsManager,
                        new com.openggf.graphics.SpritePresentation.HeadTransform(mask.mask(), i, originX, originY,
                                hFlip, vFlip, subject.headScalePercent(), headFragmentBase, versions,
                                com.openggf.level.render.SpritePresentationRenderer.headSatReplay()), nativeDraw);
            } else nativeDraw.run();
        }
    }

    /** Engine-owned scenes supply their own sprite ownership/order sink. */
    void drawNativeTiles(int frameIndex, int originX, int originY,
                         SpritePieceRenderer.TileConsumer consumer) {
        drawNativeTiles(frameIndex, originX, originY, false, false, consumer);
    }

    void drawNativeTiles(int frameIndex, int originX, int originY, boolean hFlip, boolean vFlip,
                         SpritePieceRenderer.TileConsumer consumer) {
        var frame = prepareFrame(frameIndex);
        if (frame == null) return;
        for (var piece : frame.pieces()) {
            SpritePieceRenderer.renderPiece(piece, originX, originY,
                    patternBank.getBasePatternIndex(), resolveRenderPaletteIndex(artSet.paletteIndex()),
                    hFlip, vFlip, consumer);
        }
    }

    private SpriteMappingFrame prepareFrame(int frameIndex) {
        ensureCached(graphicsManager);
        if (frameIndex < 0 || frameIndex >= artSet.mappingFrames().size()) {
            return null;
        }
        if (!residentBankExternal && !residentBankQueued && frameIndex != lastFrame) {
            // ROM behavior: Only update lastFrame when tiles were actually loaded.
            // Empty DPLCs mean "reuse previously loaded tiles", so we shouldn't
            // update lastFrame in that case - otherwise a subsequent frame with
            // a real DPLC would not reload its tiles.
            boolean loaded = applyDplc(frameIndex);
            if (loaded) {
                lastFrame = frameIndex;
            } else if (lastFrame == -1) {
                // First draw and DPLC was empty - try to find the first non-empty DPLC
                // to initialize the pattern bank (ROM initializes with frame 0 tiles
                // before the main loop, but we need to do it here)
                loaded = forceInitialDplc();
                if (loaded) {
                    lastFrame = frameIndex;
                }
            }
        }

        SpriteMappingFrame frame = artSet.mappingFrames().get(frameIndex);
        com.openggf.level.render.SpritePresentationRenderer.bindPatternBank(graphicsManager,
                patternBank.getBasePatternIndex(), patternBank.getPatterns(), frame);
        return frame;
    }

    /** Useful current-pose fallback status; configuring a size never invents masks for unknown art. */
    private PlayerHeadProfile.FrameHead headPresentationStatus(int frameIndex) {
        return headProfile == null ? PlayerHeadProfile.unsupported() : headProfile.frame(frameIndex);
    }

    /** Empty for reviewed/empty frames; explicit stock-pose qualification otherwise. */
    public String headPresentationReason(int frameIndex) {
        var status=headPresentationStatus(frameIndex);
        return status.kind()==PlayerHeadProfile.Kind.MASKED || status.kind()==PlayerHeadProfile.Kind.EMPTY
                ? "" : status.reason();
    }

    public String headProfileId() { return headProfile == null ? "" : headProfile.id(); }

    private void drawPattern(int patternIndex, boolean hFlip, boolean vFlip, int paletteIndex, int drawX, int drawY) {
        int descIndex = patternIndex & 0x7FF;
        if (hFlip) descIndex |= 0x800;
        if (vFlip) descIndex |= 0x1000;
        descIndex |= (paletteIndex & 0x3) << 13;
        reusableDesc.set(descIndex);
        if (renderContext != null) reusableDesc.setPaletteIndex(renderContext.getEffectivePaletteLine(paletteIndex));
        graphicsManager.renderPatternWithId(patternIndex, reusableDesc, drawX, drawY);
    }

    public SpriteDplcFrame dplcFrame(int frameIndex) {
        if (frameIndex < 0 || frameIndex >= artSet.dplcFrames().size()) {
            return null;
        }
        return artSet.dplcFrames().get(frameIndex);
    }

    /**
     * Consumes a production-owned art decision. Duplicate suppression and
     * diagnostic lifecycle identity have already been decided by the owner.
     */
    public void applyRuntimeArtUpdate(
            int mappingFrame,
            DynamicArtLifecycleService.ArtUpdate update) {
        // A claimed bank's native owner already receives the routine's request.
        // Diagnostic decisions must never republish its ordinary pattern namespace.
        if (residentBankExternal || residentBankQueued || update == null || !update.mappingChanged()) {
            return;
        }
        if (update.submitted()) {
            patternBank.consumeRuntimeArtState(
                    update.tileRequests(), artSet.artTiles());
            lastFrame = mappingFrame;
        } else if (lastFrame == -1 && forceInitialDplc()) {
            lastFrame = mappingFrame;
        }
    }

    boolean claimQueuedBank() {
        if (residentBankExternal) {
            return false;
        }
        residentBankQueued = true;
        return true;
    }

    void applyQueuedFrame(int frameIndex) {
        if (residentBankExternal) {
            return;
        }
        ensureCached(graphicsManager);
        if (applyDplc(frameIndex)) {
            lastFrame = frameIndex;
        }
    }

    // Engine-internal resident-bank access, reached through PlayerResidentBanks.
    DynamicPatternBank residentBank() { return patternBank; }
    void ensureResidentBankCached() { patternBank.ensureCached(graphicsManager); }
    int residentLastFrame() { return lastFrame; }
    void restoreResidentLastFrame(int frame) { lastFrame = frame; }
    void setResidentBankExternal(boolean external) { residentBankExternal = external; }

    public SpritePieceRenderer.FrameBounds getFrameBounds(int frameIndex, boolean hFlip, boolean vFlip) {
        if (frameIndex < 0 || frameIndex >= artSet.mappingFrames().size()) {
            return new SpritePieceRenderer.FrameBounds(0, 0, -1, -1);
        }
        SpriteMappingFrame frame = artSet.mappingFrames().get(frameIndex);
        return SpritePieceRenderer.computeFrameBounds(frame.pieces(), hFlip, vFlip);
    }

    int resolveRenderPaletteIndex(int logicalPaletteIndex) {
        if (renderContext == null) {
            return logicalPaletteIndex;
        }
        return renderContext.getEffectivePaletteLine(logicalPaletteIndex);
    }

    /**
     * Applies DPLC (Dynamic Pattern Load Cues) for a frame, loading tiles into VRAM.
     *
     * @param frameIndex The frame index to load DPLC for
     * @return true if tiles were loaded, false if DPLC was empty (tiles unchanged)
     */
    private boolean applyDplc(int frameIndex) {
        if (frameIndex < 0 || frameIndex >= artSet.dplcFrames().size()) {
            return false;
        }
        SpriteDplcFrame dplcFrame = artSet.dplcFrames().get(frameIndex);
        if (dplcFrame == null || dplcFrame.requests().isEmpty()) {
            // ROM behavior: empty DPLC means "reuse previously loaded tiles"
            return false;
        }
        patternBank.applyRequests(dplcFrame.requests(), artSet.artTiles());
        return true;
    }

    /**
     * Force-load the first non-empty DPLC to initialize the pattern bank.
     * This handles the case where frame 0 has an empty DPLC expecting tiles
     * to already be loaded (as the ROM does during initialization).
     */
    private boolean forceInitialDplc() {
        // Search for the first non-empty DPLC
        for (int i = 0; i < artSet.dplcFrames().size(); i++) {
            SpriteDplcFrame dplcFrame = artSet.dplcFrames().get(i);
            if (dplcFrame != null && !dplcFrame.requests().isEmpty()) {
                patternBank.applyRequests(dplcFrame.requests(), artSet.artTiles());
                return true;
            }
        }
        return false;
    }
}
