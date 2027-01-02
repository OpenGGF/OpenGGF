package com.openggf.game.rewind;

import com.openggf.platform.FrameDiagnostics;
import com.openggf.debug.SectionProfiler;
import com.openggf.game.timing.HardwareTimingService;
import com.openggf.game.timing.HardwareTimingSnapshot;

import java.util.LinkedHashMap;
import java.util.ArrayList;
import java.util.Map;
import java.util.Objects;

/**
 * Holds the list of {@link RewindSnapshottable} subsystems for the
 * current gameplay session. Owned by {@code GameplayModeContext}.
 *
 * <p>Capture and restore run at a frame boundary, with no subsystem mid-step.
 * Adapters restore in registration order, which is part of the composition
 * contract: reconstruction owners must precede adapters that relink or reserve
 * their resources. The shared RNG restores after reconstruction, and all
 * post-restore callbacks run after that final RNG restore. Registration order
 * must therefore be preserved when refreshing dependent adapters.
 *
 * <p>Restore is tolerant of unknown keys (a subsystem that was
 * registered when a snapshot was captured may have been deregistered
 * since); such entries are skipped. The reverse — registered subsystems
 * with no entry in the snapshot — explicitly resets them, failing closed when
 * a subsystem does not provide a missing-snapshot reset implementation.
 */
@com.openggf.game.ModApi
public final class RewindRegistry {
    private static final String GAME_RNG_KEY = "gamerng";

    // Engine sessions own their registry admission. A creator may still build a private registry.
    private final ClassLoader mutationAuthority = mutationCallerLoader();

    private final Map<String, RewindSnapshottable<?>> entries = new LinkedHashMap<>();
    private final Map<String, Object> nativePublicationAuthorities = new LinkedHashMap<>();
    private final Map<String, Runnable> postRestoreCallbacks = new LinkedHashMap<>();
    private final SectionProfiler profiler;
    private final Object modeAdapter;
    private long layoutVersion;
    private long courseLayoutVersion;
    private LayoutState layoutState;

    public RewindRegistry() {
        this.profiler = null;
        this.modeAdapter = null;
    }

    public RewindRegistry(SectionProfiler profiler) {
        this.profiler = profiler;
        this.modeAdapter = null;
    }

    /** The session supplies its actual controller; creator keys never select the partition. */
    public RewindRegistry(SectionProfiler profiler,
                          com.openggf.game.mode.GameplayFrameController controller) {
        this.profiler = profiler;
        if (controller instanceof com.openggf.game.mode.SceneFrameController pair) controller = pair.gameplay();
        this.modeAdapter = controller instanceof RewindSnapshottable<?> ? controller : null;
    }

    public void register(RewindSnapshottable<?> s) {
        requireMutationAuthority();
        insert(s);
    }

    private void insert(RewindSnapshottable<?> s) {
        Objects.requireNonNull(s, "s");
        String key = s.key();
        if (entries.putIfAbsent(key, s) != null) {
            throw new IllegalStateException(
                    "RewindSnapshottable already registered: " + key);
        }
        invalidateLayout();
        if (s != modeAdapter) courseLayoutVersion++;
    }

    /**
     * Refreshes the same adapter or another engine-bound adapter with the same owner/local identity.
     * Unowned callers cannot replace a registered subsystem by reporting its key.
     */
    public void registerOrRefresh(RewindSnapshottable<?> adapter) {
        requireMutationAuthority();
        Objects.requireNonNull(adapter, "adapter");
        String key = adapter.key();
        RewindSnapshottable<?> existing = entries.get(key);
        if (existing == adapter) return;
        if (existing != null && RewindAdapterOwnership.sameAuthority(existing, adapter)) {
            entries.put(key, adapter);
            invalidateLayout();
            if (existing != modeAdapter || adapter != modeAdapter) courseLayoutVersion++;
        } else {
            insert(adapter);
        }
    }

    // Only NativeRewindAdapterPublication admits the exact current root-module
    // service. The ordinary creator-facing refresh contract stays strict.
    void registerNativePublication(RewindSnapshottable<?> adapter, Object authority) {
        requireMutationAuthority();
        Objects.requireNonNull(adapter, "adapter");
        Objects.requireNonNull(authority, "authority");
        validateNativePublication(adapter, authority);
        String key = adapter.key();
        RewindSnapshottable<?> existing = entries.get(key);
        Object previousAuthority = nativePublicationAuthorities.get(key);
        if (existing == adapter) {
            if (previousAuthority != null && previousAuthority != authority)
                throw new IllegalStateException("Native rewind publication authority cannot change: " + key);
            nativePublicationAuthorities.put(key, authority);
            return;
        }
        if (existing == null) {
            insert(adapter);
            nativePublicationAuthorities.put(key, authority);
            return;
        }
        if (previousAuthority != authority)
            throw new IllegalStateException("RewindSnapshottable already registered: " + key);
        entries.put(key, adapter);
        invalidateLayout();
        if (existing != modeAdapter || adapter != modeAdapter) courseLayoutVersion++;
    }

    /** Preflight a native companion bundle before either key is inserted. */
    void validateNativePublication(RewindSnapshottable<?> adapter, Object authority) {
        requireMutationAuthority();
        Objects.requireNonNull(adapter, "adapter");
        Objects.requireNonNull(authority, "authority");
        String key = Objects.requireNonNull(adapter.key(), "native publication key");
        RewindSnapshottable<?> existing = entries.get(key);
        Object previousAuthority = nativePublicationAuthorities.get(key);
        if (existing == adapter && previousAuthority != null && previousAuthority != authority)
            throw new IllegalStateException("Native rewind publication authority cannot change: " + key);
        if (existing != null && existing != adapter && previousAuthority != authority)
            throw new IllegalStateException("RewindSnapshottable already registered: " + key);
    }

    public void deregister(String key) {
        requireMutationAuthority();
        var removed = entries.remove(key);
        nativePublicationAuthorities.remove(key);
        if (removed != null) {
            invalidateLayout();
            if (removed != modeAdapter) courseLayoutVersion++;
        }
    }

    public void registerPostRestoreCallback(String key, Runnable callback) {
        requireMutationAuthority();
        Objects.requireNonNull(key, "key");
        Objects.requireNonNull(callback, "callback");
        if (postRestoreCallbacks.putIfAbsent(key, callback) != null) {
            throw new IllegalStateException(
                    "Post-restore callback already registered: " + key);
        }
    }

    public void deregisterPostRestoreCallback(String key) {
        requireMutationAuthority();
        postRestoreCallbacks.remove(key);
    }

    private static ClassLoader mutationCallerLoader() {
        return com.openggf.util.EngineCallerAccess
                .callerOutsideOrBoundary(RewindRegistry.class).getClassLoader();
    }

    private void requireMutationAuthority() {
        if (mutationCallerLoader() != mutationAuthority) {
            throw new SecurityException("Session rewind registration belongs to the engine; contribute through ModContext or GameModule");
        }
    }

    void retireHardwareClaimsAtFloor(CompositeSnapshot floor) {
        if (entries.get(HardwareTimingService.REWIND_KEY) instanceof HardwareTimingService timing
                && floor.get(HardwareTimingService.REWIND_KEY) instanceof HardwareTimingSnapshot snapshot) {
            timing.retireClaimsAtRewindFloor(snapshot);
        }
    }

    void retireHardwareClaimsWithoutHistory() {
        if (entries.get(HardwareTimingService.REWIND_KEY) instanceof HardwareTimingService timing) {
            timing.retireClaimsWithoutHistory();
        }
    }

    /** Captures one registered entry without capturing unrelated subsystems. */
    Object captureEntry(String key) {
        RewindSnapshottable<?> entry = entries.get(key);
        return entry == null ? null : Objects.requireNonNull(entry.capture(), key);
    }

    public CompositeSnapshot capture() {
        var diagnostics = FrameDiagnostics.current();
        long start = diagnostics == null ? 0 : System.nanoTime();
        requireSnapshotBoundary();
        if (profiler != null) {
            profiler.beginSection("rewind.capture");
        }
        try {
            LayoutState state = layoutState();
            Object[] values = new Object[state.adapters.length];
            for (int i = 0; i < state.adapters.length; i++) {
                Object value = state.adapters[i].capture();
                if (value == null) {
                    throw new NullPointerException(
                            "Rewind snapshot must not be null for key: "
                                    + state.layout.keyAt(i)
                                    + " (" + state.adapters[i].getClass().getName() + ")");
                }
                values[i] = value;
            }
            return CompositeSnapshot.owned(state.layout, values);
        } finally {
            if (profiler != null) {
                profiler.endSection("rewind.capture");
            }
            if (diagnostics != null) diagnostics.sample(FrameDiagnostics.Phase.CAPTURE, System.nanoTime() - start);
        }
    }

    private boolean presentationProbeRestore;

    /**
     * Restores a snapshot taken immediately before a presentation-only probe (the NATIVE
     * widescreen dormant-object bake). Derived-state callbacks run as for any restore;
     * host callbacks that treat a restore as a user rewind can consult
     * {@link #isPresentationProbeRestore()} and skip their scheduling side effects.
     */
    void restoreAfterPresentationProbe(CompositeSnapshot cs) {
        boolean previous = presentationProbeRestore;
        presentationProbeRestore = true;
        try {
            restore(cs);
        } finally {
            presentationProbeRestore = previous;
        }
    }

    /** True while {@link #restoreAfterPresentationProbe(CompositeSnapshot)} runs its restore. */
    boolean isPresentationProbeRestore() {
        return presentationProbeRestore;
    }

    public void restore(CompositeSnapshot cs) {
        Objects.requireNonNull(cs, "cs");
        requireSnapshotBoundary();
        if (profiler != null) {
            profiler.beginSection("rewind.restore");
        }
        try {
            LayoutState state = layoutState();
            if (cs.layout() == state.layout) {
                restoreSameLayout(state, cs);
            } else {
                restoreCrossLayout(state, cs);
            }
            for (Runnable callback : postRestoreCallbacks.values()) {
                callback.run();
            }
        } finally {
            if (profiler != null) {
                profiler.endSection("rewind.restore");
            }
        }
    }

    /**
     * Runs registered post-restore callbacks after a cold segment expansion has
     * already left the live engine at the target frame via replay from a
     * restored keyframe. Package-private so {@link RewindController} can skip
     * the redundant capture-and-re-restore of the exact live target state while
     * still firing post-restore reconciliation and motion invalidation hooks.
     *
     * <p>Callers invoke this only at a settled frame boundary immediately after
     * keyframe restore + deterministic replay, where {@link #requireSnapshotBoundary()}
     * already holds.
     */
    void runPostRestoreCallbacks() {
        for (Runnable callback : postRestoreCallbacks.values()) {
            callback.run();
        }
    }

    /** Registry generation changes even when an adapter is replaced under the same key. */
    public long courseLayoutVersion() { return courseLayoutVersion; }

    /** Captures a course partition, omitting only the session controller by identity. */
    public CompositeSnapshot captureCourse() {
        requireSnapshotBoundary();
        var values = new LinkedHashMap<String, Object>();
        entries.forEach((key, adapter) -> {
            if (adapter != modeAdapter) values.put(key, Objects.requireNonNull(adapter.capture(), key));
        });
        return new CompositeSnapshot(values);
    }

    /** Validates the entire partition before mutating any subsystem. */
    public void requireCourseLayout(CompositeSnapshot snapshot) {
        var keys = new java.util.LinkedHashSet<>(entries.keySet());
        keys.removeIf(key -> entries.get(key) == modeAdapter);
        if (!keys.equals(snapshot.entries().keySet()))
            throw new IllegalArgumentException("Course checkpoint belongs to a different registry layout");
    }

    /** Restores the exact course partition while retaining the match/mode ledger. */
    public void restoreCourse(CompositeSnapshot snapshot) {
        requireSnapshotBoundary();
        requireCourseLayout(snapshot);
        for (var entry : entries.entrySet()) {
            String key = entry.getKey();
            if (entry.getValue() != modeAdapter && !restoresAfterReconstruction(key))
                restoreAdapter(entry.getValue(), snapshot.get(key));
        }
        if (snapshot.containsKey(GAME_RNG_KEY)) restoreAdapter(entries.get(GAME_RNG_KEY), snapshot.get(GAME_RNG_KEY));
        postRestoreCallbacks.values().forEach(Runnable::run);
    }

    @SuppressWarnings("unchecked")
    private void requireSnapshotBoundary() {
        for (RewindSnapshottable<?> entry : entries.values()) {
            if (entry instanceof RewindOperationGuard guard) guard.requireSnapshotBoundary();
        }
    }

    private static void restoreAdapter(RewindSnapshottable<?> adapter, Object snapshot) {
        ((RewindSnapshottable<Object>) adapter).restore(snapshot);
    }

    private static boolean restoresAfterReconstruction(String key) {
        // Object restore may recreate objects whose constructors consume the shared
        // ROM RNG before their captured state blobs are applied. Restore the RNG
        // cursor after those reconstruction side effects so the snapshot's seed is
        // the final post-restore seed.
        return GAME_RNG_KEY.equals(key);
    }

    private void invalidateLayout() {
        layoutVersion++;
        layoutState = null;
    }

    private LayoutState layoutState() {
        LayoutState state = layoutState;
        if (state != null) {
            return state;
        }
        ArrayList<String> keys = new ArrayList<>(entries.size());
        RewindSnapshottable<?>[] adapters = new RewindSnapshottable<?>[entries.size()];
        int index = 0;
        int gameRngIndex = -1;
        for (var entry : entries.entrySet()) {
            String key = entry.getKey();
            keys.add(key);
            adapters[index] = entry.getValue();
            if (restoresAfterReconstruction(key)) {
                gameRngIndex = index;
            }
            index++;
        }
        state = new LayoutState(
                CompositeSnapshotLayout.fromKeys(layoutVersion, keys),
                adapters,
                gameRngIndex);
        layoutState = state;
        return state;
    }

    private static void restoreSameLayout(LayoutState state, CompositeSnapshot snapshot) {
        for (int i = 0; i < state.adapters.length; i++) {
            if (i != state.gameRngIndex) {
                restoreEntry(state.adapters[i], snapshot.valueAt(i));
            }
        }
        if (state.gameRngIndex >= 0) {
            restoreEntry(state.adapters[state.gameRngIndex],
                    snapshot.valueAt(state.gameRngIndex));
        }
    }

    private static void restoreCrossLayout(LayoutState state, CompositeSnapshot snapshot) {
        for (int i = 0; i < state.adapters.length; i++) {
            if (i != state.gameRngIndex) {
                restoreCrossLayoutEntry(state, snapshot, i);
            }
        }
        if (state.gameRngIndex >= 0) {
            restoreCrossLayoutEntry(state, snapshot, state.gameRngIndex);
        }
    }

    private static void restoreCrossLayoutEntry(
            LayoutState state, CompositeSnapshot snapshot, int adapterIndex) {
        int snapshotIndex = snapshot.indexOf(state.layout.keyAt(adapterIndex));
        RewindSnapshottable<?> adapter = state.adapters[adapterIndex];
        if (snapshotIndex < 0) {
            adapter.resetForMissingSnapshot();
            return;
        }
        restoreEntry(adapter, snapshot.valueAt(snapshotIndex));
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static void restoreEntry(RewindSnapshottable<?> entry, Object snapshot) {
        RewindSnapshottable raw = entry;
        raw.restore(snapshot);
    }

    private record LayoutState(
            CompositeSnapshotLayout layout,
            RewindSnapshottable<?>[] adapters,
            int gameRngIndex) {
    }
}
