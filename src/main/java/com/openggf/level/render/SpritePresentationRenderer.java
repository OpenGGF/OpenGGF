package com.openggf.level.render;

import com.openggf.game.mutators.LivePresentationRuntime;
import com.openggf.game.mutators.SpritePictureTransform;
import com.openggf.graphics.GraphicsManager;
import com.openggf.graphics.SpriteMotionInternalAccess;
import com.openggf.graphics.SpriteMotionInternalAccess.Replacements;
import com.openggf.graphics.SpriteMotionProjection;
import com.openggf.graphics.SpriteSatEntry;
import com.openggf.graphics.SpritePresentation;
import com.openggf.graphics.SpritePresentation.*;
import com.openggf.level.Pattern;
import com.openggf.level.PatternDesc;
import com.openggf.level.PatternPackedInternalAccess;
import com.openggf.level.objects.HudProfileAccess;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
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
        return PlayerHeadPresentation.compose(SpritePresentation.prepare(graphics, cameraX, cameraY, producer, descriptor -> {
            PatternDesc desc = (PatternDesc) descriptor;
            return Attributes.of(desc.getPaletteIndex(), desc.getHFlip(), desc.getVFlip(), desc.getPriority());
        }), cameraX, cameraY);
    }

    public static void bindPatternBank(GraphicsManager graphics, int base, Pattern[] patterns) {
        if (!SpritePresentation.isPreparing(graphics)) return;
        for (int index = 0; index < patterns.length; index++) {
            bindPattern(graphics, base + index, patterns[index]);
        }
    }

    /** Publish only this mapping's slots: unused bank capacity may overlap another sprite's bank. */
    public static void bindPatternBank(GraphicsManager graphics, int base, Pattern[] patterns,
                                       SpriteMappingFrame frame) {
        if (!SpritePresentation.isPreparing(graphics)) return;
        for (SpriteMappingPiece piece : frame.pieces()) {
            int end = Math.min(patterns.length, piece.tileIndex() + piece.widthTiles() * piece.heightTiles());
            for (int index = Math.max(0, piece.tileIndex()); index < end; index++) {
                bindPattern(graphics, base + index, patterns[index]);
            }
        }
    }

    private static void bindPattern(GraphicsManager graphics, int id, Pattern pattern) {
        SpritePresentation.bindPatternVersion(graphics, id, PatternPackedInternalAccess.word(pattern, 0),
                PatternPackedInternalAccess.word(pattern, 1), PatternPackedInternalAccess.word(pattern, 2),
                PatternPackedInternalAccess.word(pattern, 3));
    }

    public static PatternVersion version(Pattern pattern) {
        return new PatternVersion(PatternPackedInternalAccess.word(pattern, 0),
                PatternPackedInternalAccess.word(pattern, 1), PatternPackedInternalAccess.word(pattern, 2),
                PatternPackedInternalAccess.word(pattern, 3));
    }

    /** Exact mapping-owned slots, frozen before later draws can reuse their virtual addresses. */
    public static Map<Integer, PatternVersion> patternVersions(int base, Pattern[] patterns, SpriteMappingFrame frame) {
        Map<Integer, PatternVersion> versions = null;
        int first = -1;
        for (var piece : frame.pieces()) {
            int end = Math.min(patterns.length, piece.tileIndex() + piece.widthTiles() * piece.heightTiles());
            for (int index = Math.max(0, piece.tileIndex()); index < end; index++) {
                if (first == -1) {
                    first = index;
                } else if (index != first) {
                    if (versions == null) {
                        versions = new HashMap<>();
                        versions.put(base + first, version(patterns[first]));
                    }
                    Integer id = base + index;
                    if (!versions.containsKey(id)) {
                        versions.put(id, version(patterns[index]));
                    }
                }
            }
        }
        if (versions != null) return Map.copyOf(versions);
        return first < 0 ? Map.of() : Map.of(base + first, version(patterns[first]));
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

    /** Replay into a picture extending {@code inset} pixels left of the simulation camera. */
    public static void drawNative(GraphicsManager graphics, Frame frame, int cameraX, int cameraY,
                                  Predicate<Layer> visible, com.openggf.game.mutators.LivePresentationRuntime runtime,
                                  int inset) {
        if (SpritePresentation.isPreparing(graphics)) {
            draw(graphics, frame, cameraX, cameraY, visible, runtime, inset);
            return;
        }
        try {
            frame = projectHud(graphics, frame, runtime);
            if (runtime != null && !runtime.trails().isEmpty()) drawTrails(graphics, frame, cameraX, cameraY, visible, runtime, inset);
            Frame picture = frame;
            satAccess(graphics).replayNativePicture(picture, (first, end, step) ->
                    drawPicture(graphics, picture, first, end, step, List.of(),
                            cameraX, cameraY, visible, runtime, 1, inset, true));
            if (!frame.primitives().isEmpty()) {
                var overlays = frame.primitives().stream()
                        .map(primitive -> new Primitive(0, primitive.layer(), primitive.primitive(), primitive.subject())).toList();
                drawPicture(graphics, Frame.empty(), 0, 0, 1, overlays,
                        cameraX, cameraY, visible, runtime, 1, inset, true);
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
            frame = projectHud(graphics, frame, runtime);
            if (runtime != null && !runtime.trails().isEmpty())
                drawTrails(graphics, frame, cameraX, cameraY, visible, runtime, inset);
            drawPicture(graphics, frame, cameraX, cameraY, visible, runtime, 1, inset);
        } catch(RuntimeException|Error failure) {
            if(runtime!=null)runtime.releaseTrailArt();
            throw failure;
        }
    }

    private static Frame projectHud(GraphicsManager graphics, Frame frame, LivePresentationRuntime runtime) {
        return runtime == null
                ? HudProfileAccess.projectPresentation(graphics, frame)
                : HudProfileAccess.projectPresentation(runtime.world(), graphics, frame);
    }

    private static void drawTrails(GraphicsManager graphics, Frame current, int cameraX, int cameraY,
                                   Predicate<Layer> visible, LivePresentationRuntime runtime, int inset) {
        var displayed = new java.util.HashSet<DisplayPart>();
        for (int i = 0; i < current.tileCount(); i++) {
            var subject = current.subject(i);
            if (!subject.suppressed() && subject.body() != null
                    && (subject.part() == Part.BODY || subject.part() == Part.APPENDAGE))
                displayed.add(new DisplayPart(subject.id(), subject.part()));
        }
        if (displayed.isEmpty()) return;
        int bank = runtime.trailBank(graphics), poseIndex = 0;
        var poses = runtime.trails();
        for (var pose : poses) {
            int poseSlot = poseIndex;
            var versions = new java.util.HashMap<Integer, PatternVersion>();
            var source = pose.frame();
            var tiles = new Replacements(source);
            var ids = new java.util.HashMap<Integer, Integer>();
            for (int index = 0; index < source.tileCount(); index++) {
                var subject = source.subject(index);
                if (!displayed.contains(new DisplayPart(subject.id(), subject.part()))) continue;
                var tile = source.tile(index);
                int id = ids.computeIfAbsent(tile.patternId(),
                        key -> bank + poseSlot * LivePresentationRuntime.MAX_TRAIL_TILES + ids.size());
                if (!versions.containsKey(id)) versions.put(id, source.patternVersion(tile.patternId()));
                tiles.replacement(index, new Tile(tile.layer(), id, tile.palette(), tile.hFlip(), tile.vFlip(), tile.priority(),
                        tile.x() + pose.cameraX() - cameraX, tile.y() + pose.cameraY() - cameraY, tile.width(), tile.height(),
                        tile.priorityShader(), tile.occlusionMask(), tile.ghost(), tile.ghostAlpha(), tile.rowStart(), tile.rowEnd(),
                        subject, tile.ghostColour(), tile.pixelOperation()));
            }
            // Every retained actor stays clearly readable; the newest echoes are nearly opaque.
            float opacity = .65f + .30f * poseIndex++ / Math.max(1, poses.size() - 1);
            Frame echo = tiles.frame(List.of(), versions);
            // Historical poses retain their captured world position during interpolation.
            drawPicture(graphics, echo, 0, echo.tileCount(), 1, List.of(),
                    cameraX, cameraY, visible, runtime, opacity, inset, false);
        }
    }

    private record DisplayPart(String id, Part part) { }

    private static void drawPicture(GraphicsManager graphics, Frame frame, int cameraX, int cameraY, Predicate<Layer> visible,
                                    LivePresentationRuntime runtime, float opacity, int inset) {
        drawPicture(graphics, frame, 0, frame.tileCount(), 1, frame.primitives(),
                cameraX, cameraY, visible, runtime, opacity, inset, true);
    }

    private static void drawPicture(GraphicsManager graphics, Frame frame, int first, int end, int step,
                                    List<Primitive> primitives, int cameraX, int cameraY, Predicate<Layer> visible,
                                    LivePresentationRuntime runtime, float opacity, int inset, boolean applyMotion) {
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
            presentation.restoreFrozenPatterns(frame);
        } finally { graphics.endPatternAtlasBatch(); }
        var viewport = presentation.viewport();
        var cameraMotion = SpriteMotionInternalAccess.cameraOffset(graphics);
        // Deferred drawing subtracts the picture's left edge (camera X minus
        // inset). Cull in the same coordinate system before submitting tiles.
        int rasterOffsetX = cameraMotion.x() - inset;
        int previous = -1, previousMask = 0;
        boolean previousPictureGeometry = false;
        var policies = runtime == null ? List.<com.openggf.game.mutators.TransientMutatorPolicySource.Entry>of()
                : runtime.spritePolicies();
        java.util.Map<Body, SpritePictureTransform> transforms = policies.isEmpty()
                ? java.util.Map.of() : new java.util.HashMap<>();
        graphics.flushPatternBatch();
        try {
            int primitiveIndex = 0;
            for (int index = first, position = 0; ; index += step, position++) {
                // Keep each prepared fill independently visible, but switch shaders only once
                // for adjacent screen rectangles at this tile position.
                boolean drawingRects = false;
                while (primitiveIndex < primitives.size() && primitives.get(primitiveIndex).beforeTile() == position) {
                    var primitive = primitives.get(primitiveIndex++);
                    if (visible.test(primitive.layer()) && !primitive.subject().suppressed()) {
                        previous = -1;
                        if (presentation.queueScreenRect(primitive.primitive(), !drawingRects)) {
                            drawingRects = true;
                            continue;
                        }
                        if (drawingRects) {
                            graphics.enqueueDefaultShaderState();
                            drawingRects = false;
                        }
                        graphics.flushPatternBatch();
                        graphics.enqueueDebugLineState();
                        graphics.registerCommand(primitive.primitive().command(graphics, cameraX, cameraY));
                        graphics.enqueueDefaultShaderState();
                    }
                }
                if (drawingRects) graphics.enqueueDefaultShaderState();
                if (index == end) break;
                var layer = frame.layer(index);
                var subject = frame.subject(index);
                if (!visible.test(layer) || subject.suppressed()) continue;
                var body = subject.body();
                var transform = policies.isEmpty() || body == null ? SpritePictureTransform.IDENTITY
                        : transforms.computeIfAbsent(body,
                                anchor -> SpritePictureTransform.forBody(anchor, cameraX, cameraY, policies));
                boolean pictureGeometry = !transform.identity() || opacity != 1;
                var operation = frame.pixelOperation(index);
                boolean shadow = operation == SpriteSatEntry.PixelOperation.SHADOW_15;
                float left = frame.x(index), top = frame.y(index), width = frame.width(index), height = frame.height(index);
                // The picture's inset can change between publication and replay, even
                // within one tick. SpriteMotionProjection already cancels camera motion.
                if (layer.isHud()) left -= inset;
                int rowStart = frame.rowStart(index), rowEnd = frame.rowEnd(index);
                boolean clipped = rowStart > 0 || rowEnd < 8;
                float[] quad = pictureGeometry || shadow
                        ? transform.quad(left, top, width, height, rowStart, rowEnd, cameraX, cameraY) : null;
                var motion = applyMotion ? SpriteMotionInternalAccess.offset(graphics, frame, index)
                        : SpriteMotionProjection.Offset.ZERO;
                // Move only the admitted artwork. Its native position still owns SAT
                // limits and occlusion, and ghosts keep their recorded positions.
                var offset = body == null || frame.ghost(index) ? SpriteMotionProjection.Offset.ZERO : body.offset();
                int dx = motion.x() + offset.x(), dy = motion.y() + offset.y();
                if (quad != null && (dx != 0 || dy != 0)) {
                    for (int vertex = 0; vertex < quad.length; vertex += 2) {
                        quad[vertex] += dx;
                        quad[vertex + 1] += dy;
                    }
                }
                float x = left + cameraX + dx, y = top + cameraY + dy;
                if (viewport != null) {
                    boolean outside;
                    if (quad != null) outside = viewport.outside(quad, cameraX + rasterOffsetX, cameraY + cameraMotion.y());
                    else if (clipped) {
                        // The native row path emits integer-positioned 8-pixel strips.
                        float rowLeft = (int) x - cameraX - rasterOffsetX;
                        float rowTop = (int) y - cameraY - cameraMotion.y();
                        outside = viewport.outside(rowLeft, rowTop + rowStart, rowLeft + 8, rowTop + rowEnd);
                    } else {
                        float rasterLeft = left + dx - rasterOffsetX;
                        float rasterTop = top + dy - cameraMotion.y();
                        outside = viewport.outside(rasterLeft, rasterTop, rasterLeft + width, rasterTop + height);
                    }
                    if (outside) continue;
                }
                // Native high-priority tiles bypass terrain palettes. Only actual
                // instancing carries each tile's effective mask inside the batch.
                boolean high = frame.priority(index), priorityShader = frame.priorityShader(index);
                int tileMask = high ? 0 : frame.occlusionMask(index);
                boolean tileGhost = frame.ghost(index), tileGhostColour = frame.ghostColour(index);
                float tileAlpha = frame.ghostAlpha(index);
                if (previous < 0 || previousPictureGeometry != pictureGeometry || frame.priorityShader(previous) != priorityShader
                        || frame.pixelOperation(previous) != operation
                        || (previousMask != tileMask && !presentation.maskIsPerInstance())
                        || frame.ghost(previous) != tileGhost || frame.ghostAlpha(previous) != tileAlpha
                        || frame.ghostColour(previous) != tileGhostColour) {
                    graphics.flushPatternBatch();
                    graphics.setUseSpritePriorityShader(priorityShader);
                    graphics.setCurrentSpriteTileOcclusionPaletteMask(tileMask);
                    if (tileGhost) graphics.beginGhostRenderEffect(tileAlpha, tileGhostColour);
                    else graphics.endGhostRenderEffect();
                    graphics.beginPatternBatch();
                }
                previous = index;
                previousMask = tileMask;
                previousPictureGeometry = pictureGeometry;
                graphics.setUseSpritePriorityShader(priorityShader);
                graphics.setCurrentSpriteTileOcclusionPaletteMask(tileMask);
                if (tileGhost) graphics.beginGhostRenderEffect(tileAlpha, tileGhostColour);
                else graphics.endGhostRenderEffect();
                int id = frame.patternId(index), palette = frame.palette(index);
                boolean hFlip = frame.hFlip(index), vFlip = frame.vFlip(index);
                desc.setPaletteIndex(palette);
                desc.setHFlip(hFlip);
                desc.setVFlip(vFlip);
                desc.setPriority(high);
                // SpritePresentation.withSubject without a per-tile capturing lambda.
                var previousSubject = SpritePresentation.enterSubject(graphics, subject);
                try {
                    if (shadow) {
                        satAccess(graphics).renderShadowTile(frame.tile(index), cameraX, cameraY, quad, opacity);
                    } else if (pictureGeometry) {
                        presentation.render(id, palette, hFlip, vFlip, high, rowStart, rowEnd,
                                quad, transform.hue(), opacity, 0);
                    } else if (clipped) {
                        presentation.renderTileRows(id, desc, palette, hFlip, vFlip, high, (int) x, (int) y, rowStart, rowEnd);
                    } else if (width == 8 && height == 8 && x == (int) x && y == (int) y) {
                        graphics.renderPatternWithId(id, desc, (int) x, (int) y);
                    } else {
                        graphics.renderPatternWithIdScaled(id, desc, x, y, width, height);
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
