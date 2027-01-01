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
import com.openggf.sprites.render.PlayerResidentBanks.Pose;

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
    // Draw only. Native palette writers must continue to see the unmodified render context.
    com.openggf.graphics.AppearancePalettes.Block workshopPalette;
    WorkshopBank workshopBank;
    private int lastFrame = -1;
    private HostedPlayerBody hostedBody;
    HostedSignpost hostedSignpost;

    private int headFragmentBase = -1;
    /** Set when a native owner models this bank's DPLC command path itself. */
    private boolean residentBankExternal;
    private boolean residentBankQueued;
    /** Pose held by the queue until the next serviced mapping. Never advanced by a draw. */
    Pose residentPose;
    /** A follower's resident shared art, or null for a private DPLC bank; see {@link SharedPlayableArt}. */
    private final SharedPlayableArt.Resident shared;
    /** A shared follower's bank: the source tile each slot holds, -1 while still blank. */
    private final int[] sharedSlots;
    private int[] pieceSources = new int[16];
    /**
     * Head companion-bank key: a private bank's base, or for a shared follower a key from its
     * team's pool (shared tiles are not its own bank), reused by the next admitted team.
     */
    private final int headFragmentKey;

    public PlayerSpriteRenderer(SpriteArtSet artSet) {
        this(artSet, GameServices.graphics());
    }

    public PlayerSpriteRenderer(SpriteArtSet artSet, GraphicsManager graphicsManager) {
        this(artSet, graphicsManager, null);
    }

    /** With {@code shared}, a follower's bank holds slot-to-source-tile indices instead of tiles. */
    PlayerSpriteRenderer(SpriteArtSet artSet, GraphicsManager graphicsManager, SharedPlayableArt.Resident shared) {
        this.artSet = artSet;
        this.headProfile = PlayerHeadProfile.resolve(artSet);
        this.graphicsManager = Objects.requireNonNull(graphicsManager, "graphicsManager");
        int capacity = Math.max(0, artSet.bankSize());
        this.shared = shared;
        this.patternBank = new DynamicPatternBank(artSet.basePatternIndex(), shared == null ? capacity : 0);
        this.sharedSlots = shared == null ? null : new int[capacity];
        if (sharedSlots != null) java.util.Arrays.fill(sharedSlots, -1);
        this.headFragmentKey = shared == null ? artSet.basePatternIndex() : shared.nextHeadKey();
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
        if (shared != null) shared.ensureCached(graphicsManager);
        else if (!residentBankExternal) patternBank.ensureCached(graphicsManager);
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

    void setHostedBody(HostedPlayerBody body) {
        hostedBody = body;
    }

    boolean drawHostedBody(int originX, int originY) {
        return hostedBody != null && hostedBody.draw(originX, originY);
    }

    public void drawFrame(int frameIndex, int originX, int originY, boolean hFlip, boolean vFlip) {
        var pose = poseForDraw(frameIndex, hFlip, vFlip);
        int displayedFrame = pose.frame();
        SpriteMappingFrame frame = prepareFrame(displayedFrame);
        if (frame == null) return;
        // Keep native art residency up to date, even while the run draws another body.
        if (drawHostedBody(originX, originY)) return;
        var subject = com.openggf.graphics.SpritePresentation.subject(graphicsManager);
        PlayerHeadProfile.FrameHead mask = headPresentationStatus(displayedFrame);
        boolean head = subject.part() == com.openggf.graphics.SpritePresentation.Part.BODY
                && subject.headScalePercent() != 100 && mask.kind() == PlayerHeadProfile.Kind.MASKED;
        if (head && headFragmentBase < 0)
            headFragmentBase = graphicsManager.playerHeadFragmentBase(headFragmentKey);
        var dressed = head || workshopBank == null ? null : workshopBank.prepare(this, displayedFrame);
        if (dressed != null) frame = dressed.dressed().mapping();
        var versions = head ? patternVersions(frame) : java.util.Map.<Integer,
                com.openggf.graphics.SpritePresentation.PatternVersion>of();
        boolean collectingSat = graphicsManager.isSpriteSatCollectionActive();
        // Earlier opaque VDP pieces win. Collect in native order, but emit
        // painter pieces back-to-front, as PatternSpriteRenderer already does.
        for (int ordinal = 0; ordinal < frame.pieces().size(); ordinal++) {
            int i = collectingSat ? ordinal : frame.pieces().size() - 1 - ordinal;
            var piece = frame.pieces().get(i);
            int base = dressed == null ? pieceBase(piece) : workshopBank.base(graphicsManager);
            Runnable nativeDraw = () -> {
                if (graphicsManager.isSpriteSatCollectionActive()) {
                    if (sat == null) sat = SpriteSatInternalAccess.engine(graphicsManager);
                    SpriteMappingEmitter.submitSatPiece(piece, originX, originY, base,
                            resolveRenderPaletteIndex(artSet.paletteIndex()), pose.hFlip(), pose.vFlip(), sat,
                            SpriteMaskReplayRole.NORMAL);
                } else {
                    SpritePieceRenderer.renderPiece(piece, originX, originY, base,
                            artSet.paletteIndex(), pose.hFlip(), pose.vFlip(), this::drawPattern);
                }
            };
            if (head) {
                com.openggf.graphics.SpritePresentation.withHead(graphicsManager,
                        new com.openggf.graphics.SpritePresentation.HeadTransform(mask.mask(), i, originX, originY,
                                pose.hFlip(), pose.vFlip(), subject.headScalePercent(), headFragmentBase, versions,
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
        var pose = poseForDraw(frameIndex, hFlip, vFlip);
        var frame = prepareFrame(pose.frame());
        if (frame == null) return;
        for (var piece : frame.pieces()) {
            SpritePieceRenderer.renderPiece(piece, originX, originY,
                    pieceBase(piece), resolveRenderPaletteIndex(artSet.paletteIndex()),
                    pose.hFlip(), pose.vFlip(), consumer);
        }
    }

    Pose poseForDraw(int requested, boolean hFlip, boolean vFlip) {
        // SAnim_WalkRun (s2.asm:38449-38501) changes the flip bits with the slope mapping.
        // Level_MainLoop (s2.asm:5088-5112) builds the sprite table.
        // Vint_Level (s2.asm:698-781) publishes it with the tiles. Empty cues reuse the tiles now.
        if (residentBankQueued && !residentBankExternal && residentPose != null
                && residentPose.frame() == lastFrame && requested != lastFrame
                && requested >= 0 && requested < artSet.mappingFrames().size()) {
            var cues = dplcFrame(requested);
            if (cues != null && !cues.requests().isEmpty()) return residentPose;
        }
        return new Pose(requested, hFlip, vFlip);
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
        if (shared == null) {
            com.openggf.level.render.SpritePresentationRenderer.bindPatternBank(graphicsManager,
                    patternBank.getBasePatternIndex(), patternBank.getPatterns(), frame);
        } else if (com.openggf.graphics.SpritePresentation.isPreparing(graphicsManager)) {
            for (var piece : frame.pieces()) {
                int first = pieceBase(piece) + piece.tileIndex();
                com.openggf.level.Pattern[] tiles = new com.openggf.level.Pattern[piece.widthTiles() * piece.heightTiles()];
                for (int t = 0; t < tiles.length; t++) tiles[t] = shared.pattern(first + t);
                com.openggf.level.render.SpritePresentationRenderer.bindPatternBank(graphicsManager, first, tiles);
            }
        }
        return frame;
    }

    /**
     * First tile ID a piece draws from, less its tile index: the private bank's base, or for a
     * shared follower the resident run its slots hold.
     */
    int pieceBase(com.openggf.level.render.SpriteMappingPiece piece) {
        if (shared == null) return patternBank.getBasePatternIndex();
        int count = Math.max(0, piece.widthTiles() * piece.heightTiles());
        if (count == 0) return shared.base;
        if (pieceSources.length < count) pieceSources = new int[count];
        for (int i = 0; i < count; i++) {
            int slot = piece.tileIndex() + i;
            // A slot at or past the bank's capacity reads blank here. A private bank would
            // instead draw whatever lies at base+slot (the next bank in the atlas), which only
            // malformed creator art can reach; the native VDP tile there is undefined anyway.
            pieceSources[i] = slot >= 0 && slot < sharedSlots.length ? sharedSlots[slot] : -1;
        }
        return shared.runBase(pieceSources, count) - piece.tileIndex();
    }

    /** Exact mapping-owned tiles by ID, frozen before later draws can reuse their addresses. */
    private java.util.Map<Integer, com.openggf.graphics.SpritePresentation.PatternVersion> patternVersions(
            SpriteMappingFrame frame) {
        if (shared == null) {
            return com.openggf.level.render.SpritePresentationRenderer.patternVersions(
                    patternBank.getBasePatternIndex(), patternBank.getPatterns(), frame);
        }
        var versions = new java.util.HashMap<Integer, com.openggf.graphics.SpritePresentation.PatternVersion>();
        for (var piece : frame.pieces()) {
            int first = pieceBase(piece) + piece.tileIndex();
            for (int t = 0; t < piece.widthTiles() * piece.heightTiles(); t++) {
                versions.putIfAbsent(first + t,
                        com.openggf.level.render.SpritePresentationRenderer.version(shared.pattern(first + t)));
            }
        }
        return java.util.Map.copyOf(versions);
    }

    /** The private bank's tile load, or a shared follower's equivalent slot assignment. */
    private void loadTiles(java.util.List<com.openggf.level.render.TileLoadRequest> requests) {
        if (shared == null) {
            patternBank.applyRequests(requests, artSet.artTiles());
            return;
        }
        SharedPlayableArt.applyRequests(sharedSlots, requests, shared.tileCount());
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
        if (renderContext != null || workshopPalette != null) reusableDesc.setPaletteIndex(resolveRenderPaletteIndex(paletteIndex));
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
            if (shared == null) patternBank.consumeRuntimeArtState(update.tileRequests(), artSet.artTiles());
            else loadTiles(update.tileRequests());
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
    // Engine-internal shared-art access, reached through SharedPlayableArt and PlayerResidentBanks.
    SharedPlayableArt.Resident sharedResident() { return shared; }
    GraphicsManager graphics() { return graphicsManager; }
    SpriteArtSet presentationArt() { return artSet; }

    int mappingFrameCount() { return artSet.mappingFrames().size(); }
    int[] sharedSlots() { return sharedSlots.clone(); }
    void restoreSharedSlots(int[] slots, int frame) {
        if (slots == null || slots.length != sharedSlots.length) {
            throw new IllegalArgumentException("Shared slot restore requires " + sharedSlots.length + " slots");
        }
        System.arraycopy(slots, 0, sharedSlots, 0, slots.length);
        lastFrame = frame;
    }
    /** The tile an ID this renderer draws shows: its bank's, or the shared art's. */
    com.openggf.level.Pattern patternAt(int id) {
        if (shared != null) return shared.pattern(id);
        int slot = id - patternBank.getBasePatternIndex();
        var tiles = patternBank.getPatterns();
        return slot >= 0 && slot < tiles.length ? tiles[slot] : null;
    }

    public SpritePieceRenderer.FrameBounds getFrameBounds(int frameIndex, boolean hFlip, boolean vFlip) {
        if (frameIndex < 0 || frameIndex >= artSet.mappingFrames().size()) {
            return new SpritePieceRenderer.FrameBounds(0, 0, -1, -1);
        }
        SpriteMappingFrame frame = artSet.mappingFrames().get(frameIndex);
        return SpritePieceRenderer.computeFrameBounds(frame.pieces(), hFlip, vFlip);
    }

    int resolveRenderPaletteIndex(int logicalPaletteIndex) {
        RenderContext presentation = workshopPalette == null ? null : workshopPalette.context();
        if (presentation == null) presentation = renderContext;
        return presentation == null ? logicalPaletteIndex : presentation.getEffectivePaletteLine(logicalPaletteIndex);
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
        loadTiles(dplcFrame.requests());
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
                loadTiles(dplcFrame.requests());
                return true;
            }
        }
        return false;
    }
}
