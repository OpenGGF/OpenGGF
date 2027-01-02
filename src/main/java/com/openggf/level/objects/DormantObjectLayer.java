package com.openggf.level.objects;

import com.openggf.game.rewind.RewindPresentationProbeAccess;
import com.openggf.camera.CameraPresentationAccess;
import com.openggf.audio.rewind.AudioReplayReason;
import com.openggf.camera.Camera;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.WidescreenDormantStyle;
import com.openggf.game.GameStateInternalAccess;
import com.openggf.game.GameStateManager;
import com.openggf.game.PlayableEntity;
import com.openggf.game.rewind.RewindRegistry;
import com.openggf.graphics.GLCommand;
import com.openggf.graphics.GraphicsManager;
import com.openggf.graphics.RenderPriority;
import com.openggf.level.render.SpriteSlotEmission;
import com.openggf.graphics.SpritePresentation;
import com.openggf.level.PatternDesc;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * NATIVE widescreen draw mode's presentation-only layer: layout objects the native
 * 320-pixel loader has not loaded (or has unloaded) are drawn in the extra display
 * width, outside the object slot system.
 *
 * <p>Each pose is baked from detached copies of the object, constructed from its layout
 * spawn with the camera centred on it ({@link DormantPoseLoop}): a stationary copy whose
 * render output loops within {@link #MAX_LOOP_UPDATES} updates keeps one copy per frame of
 * the loop and plays it back on this layer's own presentation tick; any other copy is
 * frozen after one update. Detached services keep work requests out of production. A
 * rewind bracket covers shared player, event and RNG state. A copy without a registry
 * entry or requiring a live load has no pose. Other failures propagate normally.
 * An object that supplies a {@link DormantObjectFormation} provides its sprite draws
 * directly from layout data without running its update routine.
 *
 * <p>Live objects always win. When the native loader unloads a live object that stands
 * at its spawn position, its last render state is kept (derived, never snapshotted, and
 * forgotten on rewind restore, reset and layout replacement) and drawn instead of a frozen
 * pose; a looping pose keeps looping. Moving objects return to the spawn pose, where the
 * ROM reloads them. A destroyed object stays hidden until the loader actually
 * creates a replacement, even when the placement is already eligible to reload.
 *
 * <p>See docs/architecture/designs/2026-11-13-widescreen-native-draw-mode.md.
 */
final class DormantObjectLayer {
    /** Dormant entries sort after every live SST slot, so they draw behind live objects. */
    static final int SLOT_BASE = 0x10000;
    /** Allowance for sprite extents around a spawn's centre. */
    static final int MARGIN = 64;
    /** Longest window a pose bake watches for an animation loop, in updates. */
    static final int MAX_LOOP_UPDATES = 64;
    /** Copy updates one frame boundary may spend baking; keeps a slice well inside one frame (D18). */
    static final int SLICE_UPDATES = 512;
    private static final int BUCKET_COUNT = RenderPriority.MAX - RenderPriority.MIN + 1;

    /** One drawable state: a detached instance with render buckets or formation parts. */
    record Frame(ObjectInstance instance, List<ObjectRenderParts.RenderEntry>[] buckets,
                 FormationBucket[] formations) {
        Frame(ObjectInstance instance, List<ObjectRenderParts.RenderEntry>[] buckets) {
            this(instance, buckets, null);
        }

        boolean drawsIn(int index) {
            return formations == null ? !buckets[index].isEmpty() : formations[index] != null;
        }
    }

    /** A formation's anchor can be offscreen while one of its children is visible. */
    private static final class FormationBucket {
        final List<DormantObjectFormation.Part> parts = new ArrayList<>();
        List<SpriteSlotEmission> single;
        int minX = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE;
        int minY = Integer.MAX_VALUE, maxY = Integer.MIN_VALUE;

        static FormationBucket[] group(List<DormantObjectFormation.Part> parts) {
            FormationBucket[] buckets = new FormationBucket[BUCKET_COUNT];
            for (var part : parts) {
                int index = part.bucket() - RenderPriority.MIN;
                if (index < 0 || index >= BUCKET_COUNT) continue;
                if (buckets[index] == null) buckets[index] = new FormationBucket();
                buckets[index].add(part);
            }
            return buckets;
        }

        private void add(DormantObjectFormation.Part part) {
            parts.add(part);
            minX = Math.min(minX, part.x() - part.reach());
            maxX = Math.max(maxX, part.x() + part.reach());
            minY = Math.min(minY, part.y() - part.reach());
            maxY = Math.max(maxY, part.y() + part.reach());
        }

        boolean intersects(int left, int right, int top, int bottom, int wrap) {
            if (maxX < left || minX >= right) return false;
            if (wrap <= 0) return maxY >= top && minY < bottom;
            // Either the first row is inside the window, or the interval reaches
            // the top of the next copy. Endpoints alone miss a straddling group.
            int offset = Math.floorMod(minY - top, wrap);
            return offset < bottom - top || maxY - minY >= wrap - offset;
        }
    }

    /** Resolve live occurrence keys and surviving formation children only on demand. */
    private static final class LiveLayout {
        private final BitSet indices = new BitSet();
        private boolean placedIndexed;
        private boolean childrenIndexed;

        void clear() {
            indices.clear();
            placedIndexed = childrenIndexed = false;
        }

        boolean contains(ObjectPopulation population, ObjectSpawn spawn, boolean formation) {
            ObjectInstance root = population.placed.get(spawn);
            if (root != null) {
                return !(root instanceof DormantObjectFormation.Linked linked && linked.awaitingFirstDisplay());
            }
            int index = spawn.layoutIndex();
            if (index < 0) return false;
            if (!placedIndexed) {
                // S3K can re-register a layout entry under a different occurrence key.
                for (ObjectSpawn key : population.placed.keySet()) {
                    if (key.layoutIndex() >= 0) indices.set(key.layoutIndex());
                }
                placedIndexed = true;
            }
            if (formation && !childrenIndexed && !indices.get(index)) {
                // A collected anchor can leave independently slotted children alive.
                for (int i = 0; i < population.dynamic.size(); i++) {
                    ObjectInstance instance = population.dynamic.get(i);
                    if (instance instanceof DormantObjectFormation) {
                        int layout = instance.getSpawn().layoutIndex();
                        if (layout >= 0) indices.set(layout);
                    }
                }
                childrenIndexed = true;
            }
            return indices.get(index);
        }
    }

    /** A spawn's baked presentation; {@code frames[segmentAt[tick % length]]} draws at a tick. */
    record Pose(ObjectSpawn spawn, Frame[] frames, int[] segmentAt) {
        boolean looped() {
            return segmentAt.length > 1;
        }

        Frame frameAt(long tick) {
            return frames[segmentAt[(int) Math.floorMod(tick, (long) segmentAt.length)]];
        }
    }

    /** Render output compared by the loop search: bucket/priority keys plus the prepared tiles. */
    private record RenderSignature(List<Integer> entries, SpritePresentation.Frame frame) {
        @Override
        public boolean equals(Object object) {
            return this == object || object instanceof RenderSignature other
                    && entries.equals(other.entries) && frame.equals(other.frame);
        }
    }

    private static final java.util.function.Function<Object, SpritePresentation.Attributes> DESCRIPTORS =
            descriptor -> {
                PatternDesc desc = (PatternDesc) descriptor;
                return SpritePresentation.Attributes.of(desc.getPaletteIndex(), desc.getHFlip(),
                        desc.getVFlip(), desc.getPriority());
            };

    private final ObjectManager manager;
    private final List<Pose> poses = new ArrayList<>();
    // Bit numbers are original pose ordinals, preserving both order and dormant slots.
    private final BitSet[] posesByBucket = new BitSet[BUCKET_COUNT];
    private int indexedPoses;
    /** Each indexed pose's spawn X, so a pose far from the view is passed over without being read. */
    private int[] poseX = new int[0];
    /** Indexed poses whose parts, not their spawn, decide whether they are in view. */
    private final BitSet formationPoses = new BitSet();
    private LiveLayout liveLayoutScratch = new LiveLayout();
    private final Map<Object, Frame> lastStates = new HashMap<>();
    private final List<GLCommand> scratch = new ArrayList<>();
    private List<ObjectSpawn> bakedFor;
    private boolean baking;
    /** Presentation clock for baked loops; advances once per frame boundary, never read by gameplay. */
    private long presentationTick;
    /** Index of the next layout spawn to bake. */
    private int nextSpawn;
    private int loopedPoses;
    private int bakedUpdates;
    private int bakeSlices;

    DormantObjectLayer(ObjectManager manager) {
        this.manager = manager;
        for (int i = 0; i < BUCKET_COUNT; i++) posesByBucket[i] = new BitSet();
    }

    /** NATIVE draw mode on a display wider than the 320-pixel simulation window. */
    boolean active() {
        Camera camera = manager.camera();
        if (camera == null || !CameraPresentationAccess.hasMargin(camera)) return false;
        // One-shot placement has no camera-streamed objects waiting to enter the view.
        // Only admitted slots may run these routines, even for the first pose
        // (loc_1B720, sonic3k.asm:37499-37526). Skip the entire probe, including construction.
        return !manager.nativeCompetitionStreaming().upfrontActive() && style() != WidescreenDormantStyle.HIDDEN;
    }

    private WidescreenDormantStyle style() {
        var config = manager.objectServices == null ? null : manager.objectServices.configuration();
        return config == null ? WidescreenDormantStyle.NORMAL
                : WidescreenDormantStyle.parse(config.getString(SonicConfiguration.WIDESCREEN_DORMANT_STYLE));
    }

    int poseCount() {
        return poses.size();
    }

    int loopedPoseCount() {
        return loopedPoses;
    }

    int lastStateCount() {
        return lastStates.size();
    }

    String bakeSummary() {
        int frames = 0;
        for (Pose pose : poses) frames += pose.frames().length;
        return "poses=" + poses.size() + " looped=" + loopedPoses + " keptFrames=" + frames
                + " updates=" + bakedUpdates + " slices=" + bakeSlices;
    }

    List<Pose> poses() {
        return List.copyOf(poses);
    }

    /** Whether every spawn of the current layout has been baked. */
    boolean bakeComplete() {
        return bakedFor != null && nextSpawn >= bakedFor.size();
    }

    /**
     * Bakes the next slice of the current layout's poses at a frame boundary (before the
     * frame's work runs), so its rewind bracket restores exactly the state the frame starts
     * from. A slice ends once it has spent {@link #SLICE_UPDATES} copy updates, keeping each
     * frame's stall bounded; the next boundary continues with the next spawn. Locked
     * title-card iterations call this too, so a level's bake normally completes while its
     * gameplay is frozen (D18). Also advances the presentation tick that baked loops play on.
     */
    void prepareAtFrameBoundary(RewindRegistry registry) {
        if (baking || !active()) return;
        presentationTick++;
        List<ObjectSpawn> spawns = manager.getAllSpawns();
        if (spawns != bakedFor) {
            reset();
            loopedPoses = 0;
            bakedUpdates = 0;
            bakeSlices = 0;
            bakedFor = spawns;
        }
        if (registry == null || nextSpawn >= spawns.size()) return;
        // The probe restores FadeManager from a rewind snapshot, which cannot restore a
        // pending completion callback. Let the transition finish before probing this layout.
        var fade = manager.objectServices.fadeManager();
        if (fade != null && fade.hasPendingCompletion()) return;
        baking = true;
        bakeSlices++;
        var audio = manager.objectServices.audioManager();
        try (var silenced = audio == null ? null : audio.beginRewindReplay(0, 0, AudioReplayReason.SEEK)) {
            var snapshot = registry.capture();
            var state = manager.objectServices.gameState();
            var detached = state == null ? null : new GameStateManager();
            var restoreSignals = state == null ? null : GameStateInternalAccess.preparePresentationProbe(state, detached);
            try {
                GraphicsManager graphics = signatureGraphics();
                Camera camera = CameraPresentationAccess.detachedCopy(manager.camera());
                ObjectServices services = manager.objectServices instanceof DefaultObjectServices live
                        ? new DormantObjectServices(live, camera, detached) : manager.objectServices;
                int sliceStart = bakedUpdates;
                while (nextSpawn < spawns.size() && bakedUpdates - sliceStart < SLICE_UPDATES) {
                    ObjectSpawn spawn = spawns.get(nextSpawn++);
                    Pose pose = ObjectConstructionContext.withMarginProbe(
                            () -> probe(spawn, graphics, camera, services));
                    if (pose != null) poses.add(pose);
                }
            } finally {
                try {
                    RewindPresentationProbeAccess.restoreAfterProbe(registry, snapshot);
                } finally {
                    if (restoreSignals != null) restoreSignals.run();
                    manager.refreshCameraBoundsAfterPresentationProbe();
                }
            }
        } finally {
            baking = false;
        }
        if (indexedPoses < poses.size()) indexPendingPoses();
    }

    /** Forget poses and last states; the next frame boundary bakes the current layout again. */
    void reset() {
        poses.clear();
        for (BitSet bucket : posesByBucket) bucket.clear();
        indexedPoses = 0;
        lastStates.clear();
        bakedFor = null;
        nextSpawn = 0;
    }

    /** Rewind restore or object reset: a recorded last state could be from a future frame. */
    void forgetLastStates() {
        if (!lastStates.isEmpty()) indexedPoses = 0;
        lastStates.clear();
    }

    /**
     * The native loader is retiring {@code instance}. A stationary object (at its spawn
     * position) keeps its last render state as its dormant draw. Reads getters only: no
     * object logic runs and no state changes.
     */
    void recordUnloaded(ObjectSpawn spawn, ObjectInstance instance) {
        if (instance == null || instance instanceof DormantObjectFormation
                || baking || bakedFor == null || !active()) return;
        if (instance.isDestroyed() && !instance.isDestroyedRespawnable()) return;
        if (instance.getX() != spawn.x() || instance.getY() != spawn.y()) return;
        lastStates.put(stateKey(spawn), new Frame(instance, buckets(instance)));
        indexedPoses = 0; // A stationary object can unload in a different bucket.
    }

    /** S3K re-registers a reloaded entry under an occurrence key; the layout index names it. */
    private static Object stateKey(ObjectSpawn spawn) {
        return spawn.layoutIndex() >= 0 ? Integer.valueOf(spawn.layoutIndex()) : spawn;
    }

    /** Loop signatures need a sprite preparation of their own; without one every pose is frozen. */
    private GraphicsManager signatureGraphics() {
        GraphicsManager graphics = manager.objectServices == null ? null : manager.objectServices.graphicsManager();
        if (graphics == null || SpritePresentation.isPreparing(graphics) || graphics.isSpriteSatCollectionActive()) {
            return null;
        }
        return graphics;
    }

    private Pose probe(ObjectSpawn spawn, GraphicsManager graphics, Camera camera, ObjectServices services) {
        if (manager.registry == null || spawn.objectId() == 0) return null;
        // Centre the camera on the spawn so on-screen and out-of-range tests in the
        // object's first routine see it as the native loader would when admitting it.
        camera.setX((short) (spawn.x() - camera.getWidth() / 2));
        camera.setY((short) (spawn.y() - camera.getHeight() / 2));
        AbstractObjectInstance.updateCameraBounds(camera.getX(), camera.getY(),
                camera.getX() + camera.getWidth(), camera.getY() + camera.getHeight(),
                camera.isVerticalWrapEnabled() ? camera.getVerticalWrapRange() : 0);
        PlayableEntity player = camera.getFocusedSprite();
        int vint = manager.getVblaCounter();
        bakedUpdates++; // Charge the first update even if the pose needs a live load.
        var plan = DormantPoseLoop.bake(() -> {
            ObjectInstance instance = construct(spawn, services);
            return instance == null ? null : new ProbeCopy(instance, player, vint, graphics);
        }, MAX_LOOP_UPDATES);
        if (plan == null) return null;
        bakedUpdates += plan.updates() - 1;
        if (plan.looped()) loopedPoses++;
        Frame[] frames = new Frame[plan.frames().size()];
        for (int i = 0; i < frames.length; i++) {
            ObjectInstance instance = plan.frames().get(i).instance;
            if (instance instanceof DormantObjectFormation formation) {
                frames[i] = new Frame(instance, null, FormationBucket.group(
                        manager.objectCallbacks.call(instance, formation::dormantParts)));
            } else {
                frames[i] = new Frame(instance, buckets(instance));
            }
        }
        return new Pose(spawn, frames, plan.segmentAt());
    }

    private ObjectInstance construct(ObjectSpawn spawn, ObjectServices services) {
        ObjectInstance instance = ObjectConstructionContext.with(services, -1,
                () -> manager.objectCallbacks.construct(spawn, () -> manager.registry.create(spawn)));
        if (instance == null || instance instanceof PlaceholderObjectInstance) return null;
        if (instance instanceof AbstractObjectInstance object) {
            manager.runObjectCallback(object, () -> manager.bindObjectServices(object, services));
        }
        return instance;
    }

    /** One probe copy: updates run under probe construction; output is a prepared tile frame. */
    private final class ProbeCopy implements DormantPoseLoop.Copy {
        final ObjectInstance instance;
        private final PlayableEntity player;
        private final int vint;
        private final GraphicsManager graphics;
        private final Runnable produce;
        private RenderSignature previous;
        private int previousKey;

        ProbeCopy(ObjectInstance instance, PlayableEntity player, int vint, GraphicsManager graphics) {
            this.instance = instance;
            this.player = player;
            this.vint = vint;
            this.graphics = graphics;
            Runnable draw = () -> instance.appendRenderCommands(scratch);
            produce = () -> manager.runObjectCallback(instance, draw);
        }

        @Override
        public void update(int tick) {
            if (instance instanceof DormantObjectFormation) return;
            manager.runObjectCallback(instance, () -> instance.update(vint + tick, player));
        }

        @Override
        public Object signature() {
            return graphics == null || instance instanceof DormantObjectFormation
                    ? null : renderSignature();
        }

        private Object renderSignature() {
            if (instance instanceof MultiBucketRenderable) return multiBucketSignature(instance, graphics);
            // A single entry draws the whole instance. Read its priority every
            // update, even if the tiles themselves never change.
            int bucket = RenderPriority.clamp(instance.getPriorityBucket());
            int key = (bucket - RenderPriority.MIN) << 1 | (instance.isHighPriority() ? 1 : 0);
            SpritePresentation.Frame frame;
            try {
                frame = SpritePresentation.comparePose(graphics, produce, DESCRIPTORS,
                        previous == null ? null : previous.frame());
            } finally {
                scratch.clear();
            }
            if (!frame.primitives().isEmpty()) return null;
            if (previous == null || previousKey != key || previous.frame() != frame) {
                previousKey = key;
                previous = new RenderSignature(List.of(key), frame);
            }
            return previous;
        }

        @Override
        public long position() {
            return ((long) instance.getX() << 32) | (instance.getY() & 0xFFFFFFFFL);
        }
    }

    private Object multiBucketSignature(ObjectInstance instance, GraphicsManager graphics) {
        var buckets = buckets(instance);
        List<Integer> entries = new ArrayList<>();
        SpritePresentation.Frame frame;
        try {
            frame = SpritePresentation.prepare(graphics, 0, 0, () -> {
                for (int i = 0; i < BUCKET_COUNT; i++) {
                    int bucket = i + RenderPriority.MIN;
                    for (var entry : buckets[i]) {
                        entries.add(i << 1 | (entry.high() ? 1 : 0));
                        manager.runObjectCallback(instance,
                                () -> ObjectRenderParts.appendRenderCommands(entry, scratch, bucket));
                    }
                }
            }, DESCRIPTORS);
        } finally {
            scratch.clear();
        }
        // Primitive geometry has no value equality; such an object keeps a frozen pose.
        return frame.primitives().isEmpty() ? new RenderSignature(List.copyOf(entries), frame) : null;
    }

    private static List<ObjectRenderParts.RenderEntry>[] buckets(ObjectInstance instance) {
        @SuppressWarnings("unchecked")
        List<ObjectRenderParts.RenderEntry>[] unified = new List[BUCKET_COUNT];
        @SuppressWarnings("unchecked")
        List<ObjectRenderParts.RenderEntry>[] low = new List[BUCKET_COUNT];
        @SuppressWarnings("unchecked")
        List<ObjectRenderParts.RenderEntry>[] high = new List[BUCKET_COUNT];
        for (int i = 0; i < BUCKET_COUNT; i++) {
            unified[i] = new ArrayList<>();
            low[i] = new ArrayList<>();
            high[i] = new ArrayList<>();
        }
        ObjectRenderParts.addToRenderBuckets(instance, unified, low, high);
        return unified;
    }

    /** The state drawn for a pose this frame: its loop, else a recorded last state, else the pose. */
    Frame frameFor(Pose pose) {
        if (pose.looped()) return pose.frameAt(presentationTick);
        if (pose.frames()[0].formations() != null || lastStates.isEmpty()) return pose.frames()[0];
        Frame last = lastStates.get(stateKey(pose.spawn()));
        return last != null ? last : pose.frames()[0];
    }

    /** Append each new bake slice once. Coalesce last-state changes until the next draw. */
    private void indexPendingPoses() {
        if (indexedPoses == 0) {
            for (BitSet bucket : posesByBucket) bucket.clear();
        }
        if (poseX.length < poses.size()) poseX = Arrays.copyOf(poseX, poses.size());
        for (; indexedPoses < poses.size(); indexedPoses++) {
            Pose pose = poses.get(indexedPoses);
            poseX[indexedPoses] = pose.spawn().x();
            formationPoses.set(indexedPoses, pose.frames()[0].formations() != null);
            if (pose.looped()) {
                // The current segment may change priority as the presentation tick advances.
                for (Frame frame : pose.frames()) indexFrame(frame, indexedPoses);
            } else {
                indexFrame(frameFor(pose), indexedPoses);
            }
        }
    }

    private void indexFrame(Frame frame, int poseIndex) {
        for (int i = 0; i < BUCKET_COUNT; i++) {
            if (!frame.drawsIn(i)) continue;
            posesByBucket[i].set(poseIndex);
            // A whole swing occupies one presentation slot. Reuse its draw
            // and the singleton list even when only its far end is visible.
            if (frame.formations() != null) {
                var group = frame.formations()[i];
                if (group.parts.size() == 1 && group.single == null) {
                    var part = group.parts.getFirst();
                    group.single = List.of(new SpriteSlotEmission(SLOT_BASE + poseIndex, part.bucket(),
                            part.tileOcclusionPaletteMask(), part.draw()));
                }
            }
        }
    }

    /**
     * Adds this bucket's dormant draws after the live slot emissions. Candidates lie in
     * the presentation viewport but outside the native window, have no live instance, have
     * neither a recorded destruction nor a native respawn latch, and can still be loaded
     * before the native window reaches them.
     */
    List<SpriteSlotEmission> withDormantEmissions(int bucket, GraphicsManager graphics,
                                                  List<SpriteSlotEmission> external) {
        if (poses.isEmpty() || baking) return external;
        if (indexedPoses < poses.size()) indexPendingPoses();
        BitSet candidates = posesByBucket[bucket - RenderPriority.MIN];
        if (candidates.isEmpty() || !active()) return external;
        // Visibility callbacks can re-enter drawing. A nested pass borrows its own
        // scratch, and a later pass always observes the current population.
        LiveLayout liveLayout = liveLayoutScratch != null ? liveLayoutScratch : new LiveLayout();
        liveLayoutScratch = null;
        try {
            liveLayout.clear();
            return appendEmissions(bucket, graphics, external, candidates, liveLayout);
        } finally {
            liveLayoutScratch = liveLayout;
        }
    }

    private List<SpriteSlotEmission> appendEmissions(int bucket, GraphicsManager graphics,
                                                     List<SpriteSlotEmission> external,
                                                     BitSet candidates, LiveLayout liveLayout) {
        Camera camera = manager.camera();
        int nativeLeft = camera.getX();
        int nativeRight = nativeLeft + camera.getWidth();
        int viewLeft = CameraPresentationAccess.leftWithShake(camera) - MARGIN;
        int viewRight = viewLeft + CameraPresentationAccess.width(camera) + 2 * MARGIN;
        int top = camera.getYWithShake() - MARGIN;
        int bottom = top + camera.getHeight() + 2 * MARGIN;
        int wrap = camera.isVerticalWrapEnabled() ? camera.getVerticalWrapRange() : 0;
        int index = bucket - RenderPriority.MIN;
        boolean greyscale = style() == WidescreenDormantStyle.GREYSCALE;
        List<SpriteSlotEmission> merged = null;
        ObjectPopulation population = manager.population();
        for (int poseIndex = candidates.nextSetBit(0); poseIndex >= 0;
                poseIndex = candidates.nextSetBit(poseIndex + 1)) {
            int spawnX = poseX[poseIndex];
            if (spawnX >= nativeLeft && spawnX < nativeRight) continue;
            if ((spawnX < viewLeft || spawnX >= viewRight) && !formationPoses.get(poseIndex)) continue;
            Pose pose = poses.get(poseIndex);
            ObjectSpawn spawn = pose.spawn();
            // Formation probes always freeze on the first copy. Ordinary poses
            // can be culled before looking up last state or resolving loop time.
            FormationBucket[] formations = pose.frames()[0].formations();
            FormationBucket formation = formations == null ? null : formations[index];
            if (formation != null) {
                if (!formation.intersects(viewLeft, viewRight, top, bottom, wrap)) continue;
            } else if (spawnX < viewLeft || spawnX >= viewRight
                    || !withinRows(spawn.y(), top, bottom, wrap)) {
                continue;
            }
            Frame frame = frameFor(pose);
            if (!frame.drawsIn(index) || liveLayout.contains(population, spawn,
                    formation != null && !(frame.instance() instanceof DormantObjectFormation.Linked))
                    || manager.placement.isRetiredForPresentation(spawn)
                    || manager.placement.isPassedByLoader(spawn)) continue;
            int slot = SLOT_BASE + poseIndex;
            if (formation != null) {
                for (int i = 0; i < formation.parts.size(); i++) {
                    var part = formation.parts.get(i);
                    int x = part.x();
                    int reach = part.reach();
                    if (x + reach < viewLeft || x - reach >= viewRight
                            || (x >= nativeLeft && x < nativeRight)
                            || !withinRows(part.y(), top - reach, bottom + reach, wrap) || !part.visible().getAsBoolean()) continue;
                    if (!greyscale && formation.single != null && merged == null && external.isEmpty()) {
                        external = formation.single;
                        continue;
                    }
                    if (merged == null) merged = new ArrayList<>(external);
                    if (!greyscale && formation.single != null) {
                        merged.add(formation.single.getFirst());
                    } else {
                        merged.add(new SpriteSlotEmission(slot, bucket, part.tileOcclusionPaletteMask(),
                                greyscale ? () -> withDormantStyle(graphics, true, part.draw()) : part.draw()));
                    }
                }
                continue;
            }
            if (merged == null) merged = new ArrayList<>(external);
            for (var entry : frame.buckets()[index]) {
                var dormant = new ObjectRenderParts.RenderEntry(entry.instance(), entry.high(), slot);
                merged.add(new SpriteSlotEmission(slot, bucket, ObjectRenderParts.tileOcclusionPaletteMask(dormant),
                        () -> draw(dormant, bucket, graphics, greyscale)));
            }
        }
        return merged == null ? external : merged;
    }

    private static boolean withinRows(int y, int top, int bottom, int wrap) {
        if (wrap <= 0) return y >= top && y < bottom;
        int span = bottom - top;
        return Math.floorMod(y - top, wrap) < span;
    }

    private void draw(ObjectRenderParts.RenderEntry entry, int bucket, GraphicsManager graphics,
                      boolean greyscale) {
        withDormantStyle(graphics, greyscale, () -> {
            scratch.clear();
            try {
                manager.runObjectCallback(entry.instance(),
                        () -> ObjectRenderParts.appendRenderCommands(entry, scratch, bucket, manager.objectServices));
            } finally {
                scratch.clear();
            }
        });
    }

    private static void withDormantStyle(GraphicsManager graphics, boolean greyscale, Runnable draw) {
        if (greyscale) {
            graphics.flushPatternBatch();
            graphics.beginGhostRenderEffect(1.0f, false);
            graphics.beginPatternBatch();
        }
        try {
            draw.run();
        } finally {
            if (greyscale) {
                graphics.flushPatternBatch();
                graphics.endGhostRenderEffect();
                graphics.beginPatternBatch();
            }
        }
    }
}
