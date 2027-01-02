package com.openggf.level.objects;

import com.openggf.camera.Camera;
import com.openggf.graphics.GLCommand;
import com.openggf.graphics.GLCommandGroup;
import com.openggf.graphics.GraphicsManager;
import com.openggf.graphics.PresentationGraphicsAccess;
import com.openggf.graphics.RenderPriority;
import com.openggf.graphics.SpriteSatInternalAccess;
import com.openggf.level.render.SpriteSlotEmission;
import java.util.Collection;
import java.util.List;
import java.util.function.IntFunction;
import java.util.function.Supplier;

import static com.openggf.platform.gl.GL.GL_LINES;

/** Native render-slot composition kept outside the creator ObjectManager contract. */
public final class ObjectDrawInternalAccess {
    private ObjectDrawInternalAccess() { }
    /** Semantic capability supplied only by a world that owns native display publication. */
    public interface NativeDisplayOwner { boolean owns(ObjectInstance owner); }
    public static final NativeDisplayOwner NATIVE_DISPLAY_OWNER = owner -> true;

    static boolean nativeDisplayOwned(ObjectInstance owner,ObjectServices services) {
        var module=services==null ? null : services.gameModule();
        var display=module==null ? null : module.getGameService(NativeDisplayOwner.class);
        return display!=null && display.owns(owner);
    }

    /** Commit BuildSprites' result after object execution, for the following object's pass. */
    public static void commitNativeDisplayVisibility(AbstractObjectInstance owner,boolean onScreen) {
        Class<?> caller=com.openggf.util.EngineCallerAccess.callerOutside(ObjectDrawInternalAccess.class);
        if(caller.getClassLoader()!=ObjectDrawInternalAccess.class.getClassLoader())
            throw new SecurityException("Native display publication belongs to the engine renderer");
        java.util.Objects.requireNonNull(owner);
        if(nativeDisplayOwned(owner,owner.tryServices())) owner.captureNativeDisplayVisibility(onScreen);
    }

    /** ROM {@code render_flags.on_screen} as the completed sprite pass left it. */
    public static boolean completedSpritePassOnScreen(AbstractObjectInstance owner) {
        return java.util.Objects.requireNonNull(owner).wasVisibleInCompletedSpritePass();
    }

    /** Initializes an object's retained visibility from its native object data. */
    public static void seedObjectRenderVisibility(AbstractObjectInstance owner) {
        Class<?> caller = com.openggf.util.EngineCallerAccess.callerOutside(ObjectDrawInternalAccess.class);
        if (caller.getClassLoader() != ObjectDrawInternalAccess.class.getClassLoader()) {
            throw new SecurityException("Native object initialization belongs to the engine");
        }
        owner.captureNativeDisplayVisibility(true);
    }

    /** An explicit render flag clear takes effect before the next sprite pass. */
    public static void clearObjectRenderVisibility(AbstractObjectInstance owner) {
        Class<?> caller = com.openggf.util.EngineCallerAccess.callerOutside(ObjectDrawInternalAccess.class);
        if (caller.getClassLoader() != ObjectDrawInternalAccess.class.getClassLoader()) {
            throw new SecurityException("Native display publication belongs to the engine");
        }
        owner.clearRetainedRenderFlagOnScreen();
    }

    /** Completed star display inputs, read without advancing their owner. */
    public static int[] invincibilityStarsDisplayPose(InvincibilityStarsObjectInstance owner) {
        Class<?> caller=com.openggf.util.EngineCallerAccess.callerOutside(ObjectDrawInternalAccess.class);
        if(caller.getClassLoader()!=ObjectDrawInternalAccess.class.getClassLoader())
            throw new SecurityException("Native display publication belongs to the engine renderer");
        return java.util.Objects.requireNonNull(owner).nativeDisplayPose();
    }
    public record SkidDustDisplayPose(int frame,String parentCode,int cursor,int timer) { }
    /** Actual detached dust frame and parent identity, without invoking its renderer. */
    public static SkidDustDisplayPose skidDustDisplayPose(SkidDustObjectInstance owner) {
        Class<?> caller=com.openggf.util.EngineCallerAccess.callerOutside(ObjectDrawInternalAccess.class);
        if(caller.getClassLoader()!=ObjectDrawInternalAccess.class.getClassLoader())
            throw new SecurityException("Native display observation belongs to the engine renderer");
        return java.util.Objects.requireNonNull(owner).nativeDisplayPose();
    }
    public static void drawBucket(ObjectManager manager, int bucket, GraphicsManager graphics,
                                  List<SpriteSlotEmission> external) {
        Class<?> caller = com.openggf.util.EngineCallerAccess.callerOutside(ObjectDrawInternalAccess.class);
        if (caller.getClassLoader() != ObjectDrawInternalAccess.class.getClassLoader()) {
            throw new SecurityException("Native slot composition belongs to the engine renderer");
        }
        manager.drawBucketWithSlotEmissions(bucket, graphics, external);
    }

    /** One caller check for a whole sprite-table pass instead of one stack walk per bucket. */
    public static BucketPass bucketPass(ObjectManager manager, GraphicsManager graphics) {
        Class<?> caller = com.openggf.util.EngineCallerAccess.callerOutside(ObjectDrawInternalAccess.class);
        if (caller.getClassLoader() != ObjectDrawInternalAccess.class.getClassLoader()) {
            throw new SecurityException("Native slot composition belongs to the engine renderer");
        }
        return new BucketPass(java.util.Objects.requireNonNull(manager), graphics);
    }
    /** Admitted engine pass; hold it only in the renderer's locals or engine-private fields. */
    public static final class BucketPass {
        private final ObjectManager manager;
        private final GraphicsManager graphics;
        private BucketPass(ObjectManager manager, GraphicsManager graphics) {
            this.manager = manager; this.graphics = graphics;
        }
        public boolean boundTo(ObjectManager manager, GraphicsManager graphics) {
            return this.manager == manager && this.graphics == graphics;
        }
        public void draw(int bucket, List<SpriteSlotEmission> external) {
            manager.drawBucketWithSlotEmissions(bucket, graphics, external);
        }
    }

    public interface NativeDisplayOrderVisitor {
        void admission(int bucket, int slot, ObjectInstance owner, boolean nativeSubmission);
    }

    /** Read-only unified bucket/FIFO order, with the ordinary SAT path's slot suppression. */
    public static void visitNativeDisplayOrder(ObjectManager manager, NativeDisplayOrderVisitor visitor) {
        Class<?> caller = com.openggf.util.EngineCallerAccess.callerOutside(ObjectDrawInternalAccess.class);
        if (caller.getClassLoader() != ObjectDrawInternalAccess.class.getClassLoader()) {
            throw new SecurityException("Native display observation belongs to the engine renderer");
        }
        java.util.Objects.requireNonNull(visitor);
        java.util.Objects.requireNonNull(manager).nativeDisplayDrawing().visitNativeDisplayOrder(visitor);
    }

    /** Manager-owned presentation collaborator; all lists and callbacks retain their identity. */
    static final class Drawing {
        private final ObjectManager manager;
        private final GraphicsManager graphicsManager;
        private final Camera camera;
        private final ObjectServices objectServices;
        private final ObjectCallbackRouter objectCallbacks;
        private final List<GLCommand> renderCommands;
        private final List<ObjectRenderParts.RenderEntry>[] lowPriorityBuckets;
        private final List<ObjectRenderParts.RenderEntry>[] highPriorityBuckets;
        private final List<ObjectRenderParts.RenderEntry>[] unifiedBuckets;
        private final Runnable ensureBuckets;
        private final IntFunction<AbstractObjectInstance> currentOwner;
        private final Supplier<IntFunction<SpriteSlotEmission>> externalResolver;
        /** Checked once per render host; this engine collaborator is always the caller it admits. */
        private PresentationGraphicsAccess.Batch presentation;
        private SpriteSatInternalAccess.Engine satAccess;

        Drawing(ObjectManager manager, GraphicsManager graphicsManager, Camera camera, ObjectServices objectServices,
                ObjectCallbackRouter objectCallbacks, List<GLCommand> renderCommands,
                List<ObjectRenderParts.RenderEntry>[] lowPriorityBuckets,
                List<ObjectRenderParts.RenderEntry>[] highPriorityBuckets,
                List<ObjectRenderParts.RenderEntry>[] unifiedBuckets, Runnable ensureBuckets,
                IntFunction<AbstractObjectInstance> currentOwner,
                Supplier<IntFunction<SpriteSlotEmission>> externalResolver) {
            this.manager = manager;
            this.graphicsManager = graphicsManager;
            this.camera = camera;
            this.objectServices = objectServices;
            this.objectCallbacks = objectCallbacks;
            this.renderCommands = renderCommands;
            this.lowPriorityBuckets = lowPriorityBuckets;
            this.highPriorityBuckets = highPriorityBuckets;
            this.unifiedBuckets = unifiedBuckets;
            this.ensureBuckets = ensureBuckets;
            this.currentOwner = currentOwner;
            this.externalResolver = externalResolver;
        }

        /** Rebuilt per population; nothing in it survives into simulation or rewind state. */
        private final ObjectNativeSstOverwrite.OwnerIndex ownerIndex = new ObjectNativeSstOverwrite.OwnerIndex();
        private final IntFunction<AbstractObjectInstance> indexedOwner = ownerIndex::owner;

        void populateBuckets(Collection<ObjectInstance> active, List<ObjectInstance> dynamic,
                NativeSpriteSubmissionQueue queue) {
            // Population is a read-only presentation pass: no object moves slot or is destroyed
            // while queued slots resolve, so one index answers exactly like a scan per slot.
            IntFunction<AbstractObjectInstance> owners = currentOwner;
            if (queue.size() > 0) {
                ownerIndex.rebuild(active, dynamic, objectCallbacks);
                owners = indexedOwner;
            }
            ObjectRenderParts.populateBuckets(active, dynamic, queue, owners, externalResolver,
                    manager.stageplayDirection, manager::suppressesLegacyDeathPassDraw,
                    unifiedBuckets, lowPriorityBuckets, highPriorityBuckets);
        }

        void visitNativeDisplayOrder(NativeDisplayOrderVisitor visitor) {
            ensureBuckets.run();
            var nativeSlots = new java.util.HashSet<Integer>();
            var queue = manager.nativeSpriteSubmissions();
            for (int ordinal = 0; ordinal < queue.size(); ordinal++) nativeSlots.add(queue.slotAt(ordinal));
            for (int bucket = RenderPriority.MIN; bucket <= RenderPriority.MAX; bucket++) {
                var entries = unifiedBuckets[bucket - RenderPriority.MIN];
                for (int i = entries.size() - 1; i >= 0; i--) {
                    var entry = entries.get(i);
                    if (!entry.nativeSubmission() && nativeSlots.contains(entry.slot())) continue;
                    visitor.admission(bucket, entry.slot(), entry.instance(), entry.nativeSubmission());
                }
            }
        }

        void drawLowPriority() {
            ensureBuckets.run();
            for (int bucket = RenderPriority.MAX; bucket >= RenderPriority.MIN; bucket--) {
                manager.drawPriorityBucket(bucket, false);
            }
        }

        void drawHighPriority() {
            ensureBuckets.run();
            for (int bucket = RenderPriority.MAX; bucket >= RenderPriority.MIN; bucket--) {
                manager.drawPriorityBucket(bucket, true);
            }
        }

        void drawPriorityBucket(int bucket, boolean highPriority) {
            ensureBuckets.run();
            int targetBucket = RenderPriority.clamp(bucket);
            int idx = targetBucket - RenderPriority.MIN;
            List<ObjectRenderParts.RenderEntry>[] buckets = highPriority ? highPriorityBuckets : lowPriorityBuckets;
            drawBucketInstancesWithPriority(buckets[idx], targetBucket, graphicsManager);
        }

        void drawUnifiedBucket(int bucket, ObjectManager.ObjectDrawCallback callback) {
            ensureBuckets.run();
            int targetBucket = RenderPriority.clamp(bucket);
            int idx = targetBucket - RenderPriority.MIN;

            drawBucketInstances(unifiedBuckets[idx], targetBucket, callback);
        }

        private void drawBucketInstances(List<ObjectRenderParts.RenderEntry> entries, int bucket,
                                         ObjectManager.ObjectDrawCallback callback) {
            if (entries.isEmpty()) {
                return;
            }

            enableVerticalWrapIfNeeded();
            try {
                renderCommands.clear();
                for (ObjectRenderParts.RenderEntry entry : entries) {
                    if (callback != null) {
                        callback.beforeDraw(entry.instance(), entry.high());
                    }
                    objectCallbacks.run(entry.instance(), this, entry, bucket, APPEND_ENTRY);
                }

                if (!renderCommands.isEmpty()) {
                    graphicsManager.enqueueDebugLineState();
                    graphicsManager.registerCommand(new GLCommandGroup(GL_LINES, renderCommands));
                    graphicsManager.enqueueDefaultShaderState();
                }
            } finally {
                graphicsManager.disableVerticalWrapAdjust();
            }
        }

        void drawUnifiedBucketWithPriority(int bucket, GraphicsManager gfx) {
            ensureBuckets.run();
            int idx = RenderPriority.clamp(bucket) - RenderPriority.MIN;

            // The BatchedPatternRenderer uses a single tile-occlusion uniform for
            // the entire batch — it cannot vary per-instance. The helper flushes
            // at every mask transition while retaining SST slot order.
            // (The InstancedPatternRenderer bakes priority per-instance and doesn't
            // need the flush, but it's harmless — empty flushes are no-ops.)

            int target = idx + RenderPriority.MIN;
            drawBucketInstancesWithPriority(unifiedBuckets[idx], target, gfx,
                    manager.dormantLayer.withDormantEmissions(target, gfx, List.of()));
        }

        void drawBucketWithSlotEmissions(int bucket, GraphicsManager graphics,
                List<com.openggf.level.render.SpriteSlotEmission> external) {
            ensureBuckets.run();
            int index = RenderPriority.clamp(bucket) - RenderPriority.MIN;
            int target = index + RenderPriority.MIN;
            drawBucketInstancesWithPriority(unifiedBuckets[index], target, graphics,
                    manager.dormantLayer.withDormantEmissions(target, graphics, external));
        }

        private void drawBucketInstancesWithPriority(List<ObjectRenderParts.RenderEntry> entries, int bucket,
                                                     GraphicsManager gfx) {
            drawBucketInstancesWithPriority(entries, bucket, gfx, List.of());
        }

        private boolean maskIsPerInstance(GraphicsManager gfx) {
            if (presentation == null || !presentation.boundTo(gfx)) presentation = PresentationGraphicsAccess.batch(gfx);
            return presentation.maskIsPerInstance();
        }

        private SpriteSatInternalAccess.Engine satAccess(GraphicsManager gfx) {
            if (satAccess == null || !satAccess.boundTo(gfx)) satAccess = SpriteSatInternalAccess.engine(gfx);
            return satAccess;
        }

        void drawBucketInstancesWithPriority(List<ObjectRenderParts.RenderEntry> entries, int bucket,
                GraphicsManager gfx, List<com.openggf.level.render.SpriteSlotEmission> external) {
            if (entries.isEmpty() && external.isEmpty()) return;

            // Native queue entries already resolve reserved ring slots through the live resolver.
            // Legacy anchoring cannot emit those slots twice or sort an explicit FIFO by SST.
            // Reused per pass (a nested pass takes a fresh set): this runs for
            // every bucket every frame.
            var nativeSlots = nativeSlotScratch != null ? nativeSlotScratch : new java.util.HashSet<Integer>();
            nativeSlotScratch = null;
            nativeSlots.clear();
            var queue = manager.nativeSpriteSubmissions();
            for (int ordinal = 0; ordinal < queue.size(); ordinal++) nativeSlots.add(queue.slotAt(ordinal));
            if (!nativeSlots.isEmpty() && !external.isEmpty()) {
                external = external.stream().filter(emission -> !nativeSlots.contains(emission.slot())).toList();
            }

            GraphicsManager outerPriorityGraphics = priorityGraphics;
            priorityGraphics = gfx;
            enableVerticalWrapIfNeeded();
            try {
                renderCommands.clear();
                // Draw_Sprite / Render_Sprites consume SST order; masks affect later entries.
                // The cached lists use reverse order for ordinary painter drawing.
                boolean collectingSat = gfx.isSpriteSatCollectionActive();
                SpriteSatInternalAccess.Engine table = collectingSat ? satAccess(gfx) : null;
                int ordinary = 0, extra = 0;
                while (ordinary < entries.size() || extra < external.size()) {
                    ObjectRenderParts.RenderEntry entry = ordinary < entries.size()
                            ? entries.get(collectingSat ? entries.size() - 1 - ordinary : ordinary) : null;
                    var next = extra < external.size()
                            ? external.get(collectingSat ? extra : external.size() - 1 - extra) : null;
                    if (next != null && (entry == null || (collectingSat
                            ? !entry.nativeSubmission() && next.slot() < entry.slot()
                            : entry.nativeSubmission() || next.slot() > entry.slot()))) {
                        if (gfx.getCurrentSpriteTileOcclusionPaletteMask() != next.tileOcclusionPaletteMask()) {
                            boolean perInstance = maskIsPerInstance(gfx);
                            if (!perInstance) gfx.flushPatternBatch();
                            gfx.setCurrentSpriteTileOcclusionPaletteMask(next.tileOcclusionPaletteMask());
                            if (!perInstance) gfx.beginPatternBatch();
                        }
                        int emitted = collectingSat ? table.beginObject() : -1;
                        next.draw().run();
                        if (collectingSat) table.endObject(emitted);
                        extra++;
                        continue;
                    }
                    ordinary++;
                    // A queued pointer owns this slot's presentation even when conversion/reuse
                    // changes the current object's inferred bucket. Preserve every native repeat.
                    if (!entry.nativeSubmission() && nativeSlots.contains(entry.slot())) continue;
                    int submitted = collectingSat ? table.beginObject() : -1;
                    objectCallbacks.run(entry.instance(), this, entry, bucket, DRAW_PRIORITY_ENTRY);
                    if (collectingSat) table.endObject(submitted);
                }

                if (!renderCommands.isEmpty()) {
                    graphicsManager.enqueueDebugLineState();
                    graphicsManager.registerCommand(new GLCommandGroup(GL_LINES, renderCommands));
                    graphicsManager.enqueueDefaultShaderState();
                }
            } finally {
                graphicsManager.disableVerticalWrapAdjust();
                priorityGraphics = outerPriorityGraphics;
                nativeSlots.clear();
                nativeSlotScratch = nativeSlots;
            }
        }

        /** Draws each chosen object once into a table nobody replays, and keeps the pieces the picture shows. */
        List<RunwayRemnant> captureRemnants(java.util.function.Predicate<ObjectInstance> chosen,
                com.openggf.level.scroll.ScrollView picture) {
            ensureBuckets.run();
            var gfx = graphicsManager;
            if (gfx == null) return List.of();
            var remnants = new java.util.ArrayList<RunwayRemnant>();
            var masks = new java.util.ArrayList<com.openggf.graphics.SpriteSatEntry>();
            var table = satAccess(gfx);
            var outer = priorityGraphics;
            priorityGraphics = gfx;
            try {
                com.openggf.level.render.SpritePresentationRenderer.prepare(gfx, picture.cameraX(), picture.cameraY(), () -> {
                    gfx.setUseSpritePriorityShader(true);
                    gfx.setCurrentSpriteHighPriority(false);
                    table.beginLogicalCollection(com.openggf.graphics.SpriteSatMaskPostProcessor.LogicalViewport.h40(
                            picture.cameraX(), picture.cameraY(), picture.width(), picture.height()));
                    enableVerticalWrapIfNeeded();
                    for (int bucket = RenderPriority.MIN; bucket <= RenderPriority.MAX; bucket++) {
                        gfx.setCurrentSpriteSatBucket(bucket);
                        for (var entry : unifiedBuckets[bucket - RenderPriority.MIN].reversed()) {
                            if (!chosen.test(entry.instance())) continue;
                            int target = bucket;
                            var pieces = table.withhold(masks, () ->
                                    objectCallbacks.run(entry.instance(), this, entry, target, DRAW_PRIORITY_ENTRY));
                            if (pieces.stream().noneMatch(piece -> shows(picture, piece.piece()))) continue;
                            remnants.add(new RunwayRemnant(entry.slot() & 0x3FFF, bucket,
                                    ObjectRenderParts.tileOcclusionPaletteMask(entry), pieces));
                        }
                    }
                });
            } finally {
                renderCommands.clear();
                gfx.disableVerticalWrapAdjust();
                priorityGraphics = outer;
            }
            return List.copyOf(remnants);
        }

        private static boolean shows(com.openggf.level.scroll.ScrollView picture,
                com.openggf.graphics.SpritePiece piece) {
            return piece.endXExclusive() > picture.cameraX() && piece.x() < picture.cameraX() + picture.width()
                    && piece.endYExclusive() > picture.cameraY() && piece.y() < picture.cameraY() + picture.height();
        }

        /** Graphics of the innermost priority pass; read by {@link #DRAW_PRIORITY_ENTRY}. */
        private GraphicsManager priorityGraphics;
        /** Idle native-slot set, reused by the next priority pass. */
        private java.util.HashSet<Integer> nativeSlotScratch;

        // Non-capturing per-entry draws: a native object binds no lambda per frame.
        private static final ObjectCallbackRouter.BoundCallback<Drawing, ObjectRenderParts.RenderEntry>
                APPEND_ENTRY = (drawing, entry, bucket) -> ObjectRenderParts.appendRenderCommands(
                        entry, drawing.renderCommands, bucket, drawing.objectServices);
        private static final ObjectCallbackRouter.BoundCallback<Drawing, ObjectRenderParts.RenderEntry>
                DRAW_PRIORITY_ENTRY = Drawing::drawPriorityEntry;

        private void drawPriorityEntry(ObjectRenderParts.RenderEntry entry, int bucket) {
            GraphicsManager gfx = priorityGraphics;
            int mask = ObjectRenderParts.tileOcclusionPaletteMask(entry);
            if (gfx.getCurrentSpriteTileOcclusionPaletteMask() != mask) {
                boolean perInstance = maskIsPerInstance(gfx);
                if (!perInstance) gfx.flushPatternBatch();
                gfx.setCurrentSpriteTileOcclusionPaletteMask(mask);
                if (!perInstance) gfx.beginPatternBatch();
            }
            ObjectRenderParts.appendRenderCommands(entry, renderCommands, bucket, objectServices);
        }

        private void enableVerticalWrapIfNeeded() {
            if (camera.isVerticalWrapEnabled()) {
                graphicsManager.enableVerticalWrapAdjust(camera.getVerticalWrapRange(), camera.getY());
            }
        }
    }
}
