package com.openggf.level.render;

import com.openggf.graphics.GraphicsManager;
import com.openggf.graphics.SpritePresentation;
import com.openggf.graphics.SpritePresentation.*;
import com.openggf.level.Pattern;
import com.openggf.level.PatternDesc;
import java.util.function.Predicate;

/** Level-owned conversion between runtime ROM patterns and immutable graphics presentation values. */
public final class SpritePresentationRenderer {
    private static final SpritePresentation.HeadSatReplay HEAD_SAT_REPLAY = SpritePresentationRenderer::replayHeadSat;
    /** Admitted for the most recent render host instead of one engine-caller stack walk per frame or tile. */
    private static com.openggf.graphics.SpriteSatInternalAccess.Engine satAccess;

    private static com.openggf.graphics.PresentationGraphicsAccess.Batch presentationAccess;

    private static com.openggf.graphics.PresentationGraphicsAccess.Batch presentationAccess(GraphicsManager graphics) {
        var access = presentationAccess;
        if (access == null || !access.boundTo(graphics)) {
            presentationAccess = access = com.openggf.graphics.PresentationGraphicsAccess.batch(graphics);
        }
        return access;
    }

    private static com.openggf.graphics.SpriteSatInternalAccess.Engine satAccess(GraphicsManager graphics) {
        var access = satAccess;
        if (access == null || !access.boundTo(graphics)) {
            satAccess = access = com.openggf.graphics.SpriteSatInternalAccess.engine(graphics);
        }
        return access;
    }
    private SpritePresentationRenderer() { }

    /** Immutable adapter carried by native head producers across the graphics-owned SAT boundary. */
    public static SpritePresentation.HeadSatReplay headSatReplay() { return HEAD_SAT_REPLAY; }

    public static Frame prepare(GraphicsManager graphics, int cameraX, int cameraY, Runnable producer) {
        return PlayerHeadPresentation.compose(graphics, SpritePresentation.prepare(graphics, cameraX, cameraY, producer, descriptor -> {
            PatternDesc desc = (PatternDesc) descriptor;
            return Attributes.of(desc.getPaletteIndex(), desc.getHFlip(), desc.getVFlip(), desc.getPriority());
        }), cameraX, cameraY);
    }

    public static void bindPatternBank(GraphicsManager graphics, int base, Pattern[] patterns) {
        if (!SpritePresentation.isPreparing(graphics)) return;
        for (int index = 0; index < patterns.length; index++) {
            SpritePresentation.bindPatternVersion(graphics, base + index, version(patterns[index]));
        }
    }

    /** Publish only this mapping's slots: unused bank capacity may overlap another sprite's bank. */
    public static void bindPatternBank(GraphicsManager graphics, int base, Pattern[] patterns,
                                       SpriteMappingFrame frame) {
        if (!SpritePresentation.isPreparing(graphics)) return;
        for (SpriteMappingPiece piece : frame.pieces()) {
            int end = Math.min(patterns.length, piece.tileIndex() + piece.widthTiles() * piece.heightTiles());
            for (int index = Math.max(0, piece.tileIndex()); index < end; index++) {
                SpritePresentation.bindPatternVersion(graphics, base + index, version(patterns[index]));
            }
        }
    }

    public static PatternVersion version(Pattern pattern) {
        return new PatternVersion(packWord(pattern, 0), packWord(pattern, 16),
                packWord(pattern, 32), packWord(pattern, 48));
    }

    /** Exact mapping-owned slots, frozen before later draws can reuse their virtual addresses. */
    public static java.util.Map<Integer, PatternVersion> patternVersions(int base, Pattern[] patterns, SpriteMappingFrame frame) {
        var versions = new java.util.HashMap<Integer, PatternVersion>();
        for (var piece : frame.pieces()) {
            int end = Math.min(patterns.length, piece.tileIndex() + piece.widthTiles() * piece.heightTiles());
            for (int index = Math.max(0, piece.tileIndex()); index < end; index++) versions.put(base + index, version(patterns[index]));
        }
        return java.util.Map.copyOf(versions);
    }

    /** Live SAT path: native admission is already finished; freeze and compose its replay only. */
    public static void replayHeadSat(GraphicsManager graphics, java.util.List<com.openggf.graphics.SpriteSatEntry> entries,
                                     java.util.function.Consumer<com.openggf.graphics.SpriteSatEntry> emitter) {
        boolean priorityShader = graphics.isUseSpritePriorityShader();
        graphics.flushPatternBatch();
        // Stock live SAT replay uses the plain shader; priority remains in the admitted descriptors.
        graphics.setUseSpritePriorityShader(false);
        try {
        Frame frame = prepare(graphics, 0, 0, () -> {
            for (int bucket = com.openggf.graphics.RenderPriority.MAX; bucket >= com.openggf.graphics.RenderPriority.MIN; bucket--) {
                for (int i = entries.size() - 1; i >= 0; i--) {
                    var entry = entries.get(i); if (entry.priorityBucket() != bucket) continue;
                    var part=entry.presentationSubject().part();
                    SpritePresentation.layer(graphics, part == SpritePresentation.Part.WORLD
                            || part == SpritePresentation.Part.OBJECT_BODY ? Layer.OBJECT : Layer.PLAYER);
                    if (entry.presentationSubject().head() != null)
                        SpritePresentation.bindPatternVersions(graphics, entry.presentationSubject().head().patterns());
                    graphics.setCurrentSpriteHighPriority(entry.piece().globalHighPriority());
                    graphics.setCurrentSpriteTileOcclusionPaletteMask(entry.tileOcclusionPaletteMask());
                    SpritePresentation.withSubject(graphics, entry.presentationSubject(), () -> emitter.accept(entry));
                }
            }
        });
        graphics.setCurrentSpriteHighPriority(false);
        drawNative(graphics, frame, 0, 0, layer -> true);
        } finally {
            graphics.setCurrentSpriteHighPriority(false);
            graphics.setUseSpritePriorityShader(priorityShader);
        }
    }

    private static long packWord(Pattern pattern, int start) {
        long word = 0;
        for (int i = 0; i < 16; i++) {
            word |= (long) (pattern.getPixel((start + i) % 8, (start + i) / 8) & 15) << (i * 4);
        }
        return word;
    }

    public static Pattern pattern(PatternVersion version) {
        Pattern pattern = new Pattern();
        unpackPattern(version, pattern);
        return pattern;
    }

    private static void unpackPattern(PatternVersion version, Pattern pattern) {
        for (int group = 0; group < 4; group++) {
            long word = switch (group) {
                case 0 -> version.a();
                case 1 -> version.b();
                case 2 -> version.c();
                default -> version.d();
            };
            for (int i = 0; i < 16; i++) {
                pattern.setPixel(i % 8, group * 2 + i / 8, (byte) ((word >>> (i * 4)) & 15));
            }
        }
    }

    /** Resolve stable art addresses in the cache and restore the published generation of mutable virtual banks. */
    public static void draw(GraphicsManager graphics, Frame frame, int cameraX, int cameraY,
                            Predicate<Layer> visible) {
        draw(graphics,frame,cameraX,cameraY,visible,null);
    }

    /** Native admitted SAT only: first opaque source wins before terrain priority is resolved. */
    public static void drawNative(GraphicsManager graphics, Frame frame, int cameraX, int cameraY,
                                  Predicate<Layer> visible) {
        drawNative(graphics, frame, cameraX, cameraY, visible, null);
    }

    /**
     * Frame tiles are stored in painter order. Native rasterization reverses that order,
     * retaining the existing presentation projection and transforms. Trails precede the
     * table; diagnostic primitives follow it in their original order as overlays.
     * CPU capture retains painter order and never opens a GPU scope.
     */
    public static void drawNative(GraphicsManager graphics, Frame frame, int cameraX, int cameraY,
                                  Predicate<Layer> visible, com.openggf.game.mutators.LivePresentationRuntime runtime) {
        drawNative(graphics, frame, cameraX, cameraY, visible, runtime, 0);
    }

    /** Replay camera-relative tiles into a raster extending inset pixels left of that camera. */
    public static void drawNative(GraphicsManager graphics, Frame frame, int cameraX, int cameraY,
                                  Predicate<Layer> visible, com.openggf.game.mutators.LivePresentationRuntime runtime,
                                  int inset) {
        if (SpritePresentation.isPreparing(graphics)) {
            draw(graphics, frame, cameraX, cameraY, visible, runtime);
            return;
        }
        try {
            frame = projectHud(graphics, frame, runtime, inset);
            if (runtime != null && !runtime.trails().isEmpty()) drawTrails(graphics, frame, cameraX, cameraY, visible, runtime, inset);
            // The frame's tile list is immutable: draw through a reversed view instead of
            // copying it into a second Frame (and copying each native layer span again).
            var nativeTiles = frame.tiles().reversed();
            var versions = frame.patternVersions();
            satAccess(graphics).replayNativeLayers(nativeTiles, Tile::ghost,
                    tiles -> drawPicture(graphics, tiles, java.util.List.of(), versions,
                            cameraX, cameraY, visible, runtime, 1, inset));
            if (!frame.primitives().isEmpty()) {
                var overlays = frame.primitives().stream()
                        .map(primitive -> new Primitive(0, primitive.layer(), primitive.primitive(), primitive.subject())).toList();
                drawPicture(graphics, java.util.List.of(), overlays, java.util.Map.of(),
                        cameraX, cameraY, visible, runtime, 1, inset);
            }
        } catch (RuntimeException | Error failure) {
            if (runtime != null) runtime.releaseTrailArt();
            throw failure;
        }
    }

    /** Presentation state is sampled by the logical loop; draw consumes immutable values only. */
    public static void draw(GraphicsManager graphics, Frame frame, int cameraX, int cameraY,
                            Predicate<Layer> visible,com.openggf.game.mutators.LivePresentationRuntime runtime) {
        draw(graphics, frame, cameraX, cameraY, visible, runtime, 0);
    }

    public static void draw(GraphicsManager graphics, Frame frame, int cameraX, int cameraY,
                            Predicate<Layer> visible, com.openggf.game.mutators.LivePresentationRuntime runtime, int inset) {
        try {
            frame = projectHud(graphics, frame, runtime, inset);
            if (runtime != null && !runtime.trails().isEmpty())
                drawTrails(graphics, frame, cameraX, cameraY, visible, runtime, inset);
            drawPicture(graphics, frame, cameraX, cameraY, visible, runtime, 1, inset);
        } catch(RuntimeException|Error failure) {
            if(runtime!=null)runtime.releaseTrailArt();
            throw failure;
        }
    }

    private static Frame projectHud(GraphicsManager graphics, Frame frame,
                                    com.openggf.game.mutators.LivePresentationRuntime runtime, int inset) {
        int rasterOffsetX = com.openggf.graphics.SpriteMotionInternalAccess.cameraOffset(graphics).x() - inset;
        return runtime == null
                ? com.openggf.level.objects.HudProfileAccess.projectPresentation(graphics, frame, rasterOffsetX)
                : com.openggf.level.objects.HudProfileAccess.projectPresentation(runtime.world(), frame, rasterOffsetX);
    }

    private static void drawTrails(GraphicsManager graphics,Frame current,int cameraX,int cameraY,Predicate<Layer> visible,
                                    com.openggf.game.mutators.LivePresentationRuntime runtime, int inset) {
        var displayed=current.tiles().stream().filter(t->!t.subject().suppressed()&&t.subject().body()!=null
                &&(t.subject().part()==Part.BODY||t.subject().part()==Part.APPENDAGE))
                .map(t->new DisplayPart(t.subject().id(),t.subject().part())).collect(java.util.stream.Collectors.toSet());
        if(displayed.isEmpty())return;
        int bank=runtime.trailBank(graphics),poseIndex=0;
        var poses=runtime.trails();
        for(var pose:poses) {
            int poseSlot=poseIndex;
            var versions=new java.util.HashMap<Integer,PatternVersion>();
            var tiles=new java.util.ArrayList<Tile>();
            var ids=new java.util.HashMap<Integer,Integer>();
            for(var tile:pose.frame().tiles()) {
                if(!displayed.contains(new DisplayPart(tile.subject().id(),tile.subject().part())))continue;
                int id=ids.computeIfAbsent(tile.patternId(),source->bank+poseSlot*com.openggf.game.mutators.LivePresentationRuntime.MAX_TRAIL_TILES+ids.size());
                versions.put(id,pose.frame().patternVersions().get(tile.patternId()));
                tiles.add(new Tile(tile.layer(),id,tile.palette(),tile.hFlip(),tile.vFlip(),tile.priority(),
                        tile.x()+pose.cameraX()-cameraX,tile.y()+pose.cameraY()-cameraY,tile.width(),tile.height(),
                        tile.priorityShader(),tile.occlusionMask(),tile.ghost(),tile.ghostAlpha(),tile.rowStart(),tile.rowEnd(),tile.subject(),
                        tile.ghostColour(),tile.pixelOperation()));
            }
            // Every retained actor stays clearly readable; the newest echoes are nearly opaque.
            float opacity=.65f+.30f*poseIndex++/Math.max(1,poses.size()-1);
            drawPicture(graphics,new Frame(tiles,java.util.List.of(),versions),cameraX,cameraY,visible,runtime,opacity,inset);
        }
    }
    private record DisplayPart(String id,Part part) { }
    private static void drawPicture(GraphicsManager graphics,Frame frame,int cameraX,int cameraY,Predicate<Layer> visible,
                                     com.openggf.game.mutators.LivePresentationRuntime runtime,float opacity,int inset) {
        drawPicture(graphics, frame.tiles(), frame.primitives(), frame.patternVersions(),
                cameraX, cameraY, visible, runtime, opacity, inset);
    }

    private static void drawPicture(GraphicsManager graphics, java.util.List<Tile> tiles, java.util.List<Primitive> primitives,
                                    java.util.Map<Integer, PatternVersion> patternVersions, int cameraX, int cameraY,
                                    Predicate<Layer> visible, com.openggf.game.mutators.LivePresentationRuntime runtime,
                                    float opacity, int inset) {
        boolean priority = graphics.isUseSpritePriorityShader();
        int mask = graphics.getCurrentSpriteTileOcclusionPaletteMask();
        boolean ghost = graphics.isGhostRenderEffectActive();
        boolean ghostColour = graphics.isGhostRenderColourPreserved();
        float alpha = graphics.getGhostRenderAlpha();
        PatternDesc desc = new PatternDesc();
        // One engine-caller check per render host, not one stack walk per picture, frozen pattern or tile.
        var presentation = presentationAccess(graphics);
        graphics.beginPatternAtlasBatch();
        try {
            for (var entry : patternVersions.entrySet())
                presentation.restoreFrozenPattern(entry.getValue(), entry.getKey());
        } finally { graphics.endPatternAtlasBatch(); }
        var viewport = presentation.viewport();
        var cameraMotion = com.openggf.graphics.SpriteMotionInternalAccess.cameraOffset(graphics);
        // Deferred drawing subtracts the picture's left edge (camera X minus
        // inset). Cull in the same coordinate system before submitting tiles.
        int rasterOffsetX = cameraMotion.x() - inset;
        Tile previous = null;
        boolean previousPictureGeometry = false;
        var policies = runtime == null ? java.util.List.<com.openggf.game.mutators.TransientMutatorPolicySource.Entry>of()
                : runtime.spritePolicies();
        java.util.Map<Body, com.openggf.game.mutators.SpritePictureTransform> transforms = policies.isEmpty()
                ? java.util.Map.of() : new java.util.HashMap<>();
        graphics.flushPatternBatch();
        try {
            int primitiveIndex = 0;
            for (int index = 0; index <= tiles.size(); index++) {
                while (primitiveIndex < primitives.size()
                        && primitives.get(primitiveIndex).beforeTile() == index) {
                    var primitive = primitives.get(primitiveIndex++);
                    if (visible.test(primitive.layer()) && !primitive.subject().suppressed()) {
                        graphics.flushPatternBatch();
                        graphics.enqueueDebugLineState();
                        graphics.registerCommand(primitive.primitive().command(graphics, cameraX, cameraY));
                        graphics.enqueueDefaultShaderState();
                        previous = null;
                    }
                }
                if (index == tiles.size()) break;
                Tile tile = tiles.get(index);
                if (!visible.test(tile.layer()) || tile.subject().suppressed()) continue;
                var body = tile.subject().body();
                var transform = policies.isEmpty() || body == null
                        ? com.openggf.game.mutators.SpritePictureTransform.IDENTITY
                        : transforms.computeIfAbsent(body, ignored ->
                            com.openggf.game.mutators.SpritePictureTransform.forTile(tile, cameraX, cameraY, policies));
                boolean pictureGeometry = !transform.identity() || opacity != 1;
                boolean shadow = tile.pixelOperation() == com.openggf.graphics.SpriteSatEntry.PixelOperation.SHADOW_15;
                float[] quad = pictureGeometry || shadow ? transform.quad(tile, cameraX, cameraY) : null;
                var motion = com.openggf.graphics.SpriteMotionInternalAccess.offset(graphics, tile);
                if (quad != null && (motion.x() != 0 || motion.y() != 0)) {
                    for (int vertex = 0; vertex < quad.length; vertex += 2) {
                        quad[vertex] += motion.x(); quad[vertex + 1] += motion.y();
                    }
                }
                if (viewport != null) {
                    boolean outside;
                    if (pictureGeometry || shadow) outside = viewport.outside(quad, cameraX + rasterOffsetX, cameraY + cameraMotion.y());
                    else if (tile.rowClipped()) {
                        // The native row path emits integer-positioned 8-pixel strips.
                        float left = (int) (tile.x() + cameraX + motion.x()) - cameraX - rasterOffsetX;
                        float top = (int) (tile.y() + cameraY + motion.y()) - cameraY - cameraMotion.y();
                        outside = viewport.outside(left, top + tile.rowStart(), left + 8, top + tile.rowEnd());
                    } else outside = viewport.outside(tile.x() + motion.x() - rasterOffsetX, tile.y() + motion.y() - cameraMotion.y(),
                            tile.x() + motion.x() - rasterOffsetX + tile.width(),
                            tile.y() + motion.y() - cameraMotion.y() + tile.height());
                    if (outside) continue;
                }
                // Native high-priority tiles bypass terrain palettes. Only actual
                // instancing carries each tile's effective mask inside the batch.
                int tileMask = tile.priority() ? 0 : tile.occlusionMask();
                if (previous == null || previousPictureGeometry != pictureGeometry || previous.priorityShader() != tile.priorityShader()
                        || previous.pixelOperation() != tile.pixelOperation()
                        || ((previous.priority() ? 0 : previous.occlusionMask()) != tileMask
                            && !presentation.maskIsPerInstance())
                        || previous.ghost() != tile.ghost() || previous.ghostAlpha() != tile.ghostAlpha()
                        || previous.ghostColour() != tile.ghostColour()) {
                    graphics.flushPatternBatch();
                    graphics.setUseSpritePriorityShader(tile.priorityShader());
                    graphics.setCurrentSpriteTileOcclusionPaletteMask(tileMask);
                    if (tile.ghost()) graphics.beginGhostRenderEffect(tile.ghostAlpha(), tile.ghostColour());
                    else graphics.endGhostRenderEffect();
                    graphics.beginPatternBatch();
                }
                previous = tile;
                previousPictureGeometry = pictureGeometry;
                graphics.setUseSpritePriorityShader(tile.priorityShader());
                graphics.setCurrentSpriteTileOcclusionPaletteMask(tileMask);
                if (tile.ghost()) graphics.beginGhostRenderEffect(tile.ghostAlpha(), tile.ghostColour());
                else graphics.endGhostRenderEffect();
                desc.setPaletteIndex(tile.palette());
                desc.setHFlip(tile.hFlip());
                desc.setVFlip(tile.vFlip());
                desc.setPriority(tile.priority());
                float x = tile.x() + cameraX + motion.x(), y = tile.y() + cameraY + motion.y();
                // SpritePresentation.withSubject without a per-tile capturing lambda.
                var previousSubject = SpritePresentation.enterSubject(graphics, tile.subject());
                try {
                if (shadow) {
                    satAccess(graphics).renderShadowTile(tile, cameraX, cameraY, quad, opacity);
                } else if(pictureGeometry) {
                    presentation.render(tile.patternId(), tile.palette(),
                            tile.hFlip(), tile.vFlip(), tile.priority(), tile.rowStart(), tile.rowEnd(),
                            quad,transform.hue(),opacity,0);
                } else if (tile.rowClipped()) {
                    SpritePresentation.renderTileRows(graphics, tile, desc, (int) x, (int) y);
                } else if (tile.width() == 8 && tile.height() == 8 && x == (int) x && y == (int) y) {
                    graphics.renderPatternWithId(tile.patternId(), desc, (int) x, (int) y);
                } else {
                    graphics.renderPatternWithIdScaled(tile.patternId(), desc, x, y, tile.width(), tile.height());
                }
                } finally {
                    SpritePresentation.restoreSubject(graphics, previousSubject);
                }
            }
        } finally {
            graphics.flushPatternBatch();
            graphics.setUseSpritePriorityShader(priority);
            graphics.setCurrentSpriteTileOcclusionPaletteMask(mask);
            if (ghost) graphics.beginGhostRenderEffect(alpha, ghostColour); else graphics.endGhostRenderEffect();
        }
    }
}
