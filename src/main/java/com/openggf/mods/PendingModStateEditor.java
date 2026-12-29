package com.openggf.mods;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.LinkedHashMap;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.Set;

/** Manager-session state: a pending editor for installed mods or a frozen launch view. */
public final class PendingModStateEditor {
    private ModState startup;
    private List<? extends ModCatalogEntry> scanned;
    private final Set<String> editableIds;
    private final Map<String, ModDescriptor> descriptorsById;
    private final ModStateStore store;
    private final Map<String, String> derivedTrust;
    private final List<ModState.Entry> deferredPersistedEntries;
    private ModState pending;
    private ModState saved;

    public PendingModStateEditor(ModState startup, List<? extends ModCatalogEntry> scanned,
                                 ModStateStore store) {
        this(startup, scanned, store, false, Map.of(), Set.of());
    }

    /**
     * Editor whose startup state carries trust derived at boot rather than granted by the
     * player: {@code derivedTrust} maps a bundled mod id to the hash its build manifest trusts.
     * That trust stays visible while editing but is stripped from every save, so
     * {@code modstate.json} only ever records the player's own trust grants.
     */
    public PendingModStateEditor(ModState startup, List<? extends ModCatalogEntry> scanned,
                                 ModStateStore store, Map<String, String> derivedTrust) {
        this(startup, scanned, store, false, derivedTrust, Set.of());
    }

    /**
     * Editor initialized at boot while {@code deferredIds} remain unmaterialized. Any persisted
     * entries for {@code deferredIds} are preserved across saves before materialization and
     * merged in place when {@link #absorbDeferred} runs.
     */
    public PendingModStateEditor(ModState startup, List<? extends ModCatalogEntry> scanned,
                                 ModStateStore store, Map<String, String> derivedTrust,
                                 Set<String> deferredIds) {
        this(startup, scanned, store, false, derivedTrust, deferredIds);
    }

    /** Frozen launch state for development runs that deliberately have no persisted settings. */
    public static PendingModStateEditor readOnly(ModState startup,
                                                 List<? extends ModCatalogEntry> scanned) {
        return new PendingModStateEditor(startup, scanned, null, true, Map.of(), Set.of());
    }

    private PendingModStateEditor(ModState startup, List<? extends ModCatalogEntry> scanned,
                                  ModStateStore store, boolean readOnly,
                                  Map<String, String> derivedTrust,
                                  Set<String> deferredIds) {
        Objects.requireNonNull(startup, "startup");
        Objects.requireNonNull(scanned, "scanned");
        Objects.requireNonNull(deferredIds, "deferredIds");
        this.store = readOnly ? null : Objects.requireNonNull(store, "store");
        this.derivedTrust = new LinkedHashMap<>(Objects.requireNonNull(derivedTrust, "derivedTrust"));
        this.scanned = List.copyOf(scanned);
        this.startup = startup.normalize(scanned);
        this.pending = this.startup;
        this.saved = this.startup;
        Set<String> ids = new HashSet<>();
        Map<String, ModDescriptor> descriptors = new LinkedHashMap<>();
        for (ModCatalogEntry entry : scanned) {
            if (entry instanceof ModDescriptor descriptor) {
                ids.add(descriptor.manifest().id());
                descriptors.putIfAbsent(descriptor.manifest().id(), descriptor);
            }
        }
        editableIds = ids;
        descriptorsById = descriptors;
        List<ModState.Entry> preserved = new ArrayList<>();
        for (ModState.Entry entry : startup.entries()) {
            if (!ids.contains(entry.id()) && deferredIds.contains(entry.id())) {
                preserved.add(entry);
            }
        }
        deferredPersistedEntries = preserved;
    }

    /**
     * Absorbs newly materialized deferred descriptors, startup defaults, and derived trust into
     * this single editor instance in place, preserving any saved or unsaved changes (and
     * {@link #restartRequired()}) made before materialization.
     */
    public synchronized void absorbDeferred(ModState expandedStartup,
                                            List<? extends ModCatalogEntry> fullScanned,
                                            Map<String, String> fullDerivedTrust) {
        Objects.requireNonNull(expandedStartup, "expandedStartup");
        Objects.requireNonNull(fullScanned, "fullScanned");
        Objects.requireNonNull(fullDerivedTrust, "fullDerivedTrust");
        for (ModCatalogEntry entry : fullScanned) {
            if (entry instanceof ModDescriptor descriptor) {
                editableIds.add(descriptor.manifest().id());
                descriptorsById.putIfAbsent(descriptor.manifest().id(), descriptor);
            }
        }
        derivedTrust.putAll(fullDerivedTrust);
        scanned = List.copyOf(fullScanned);
        // The expanded state still holds every record read at boot. One which has left this editor since was
        // deleted on disk by another window: its mod starts over as new, and nothing else of it comes back.
        Set<String> bootIds = new HashSet<>();
        startup.entries().forEach(entry -> bootIds.add(entry.id()));
        List<ModState.Entry> added = new ArrayList<>();
        for (ModState.Entry entry : expandedStartup.normalize(fullScanned).entries()) {
            if (!editableIds.contains(entry.id())) continue;
            added.add(bootIds.contains(entry.id()) ? new ModState.Entry(entry.id(), false, entry.order()) : entry);
        }
        startup = withAdded(startup, added);
        saved = withAdded(saved, added);
        pending = withAdded(pending, added);
        deferredPersistedEntries.clear();
    }

    /** The state with trust which comes with the game, and with those of {@code added} it does not have yet. */
    private ModState withAdded(ModState current, List<ModState.Entry> added) {
        Map<String, ModState.Entry> merged = new LinkedHashMap<>();
        current.entries().forEach(entry -> merged.put(entry.id(), entry));
        added.forEach(entry -> merged.putIfAbsent(entry.id(), entry));
        merged.replaceAll((id, entry) -> {
            String derived = derivedTrust.get(id);
            return derived == null || entry.trustsSha256(derived) ? entry
                    : new ModState.Entry(id, entry.enabled(), entry.order(), true, derived);
        });
        return withContiguousOrder(List.copyOf(merged.values()));
    }

    public boolean editable() { return store != null; }

    public synchronized ModState startupState() {
        return startup;
    }

    public synchronized ModState pendingState() {
        return pending;
    }

    public synchronized boolean restartRequired() {
        return !pending.equals(startup);
    }

    public synchronized void enable(String id) {
        setEnabled(id, true);
    }

    public synchronized void disable(String id) {
        setEnabled(id, false);
    }

    public synchronized void setEnabled(String id, boolean enabled) {
        requireEditable(id);
        replaceEnabled(Set.of(id), enabled);
    }

    public synchronized void setEnabledCascade(Collection<String> ids, boolean enabled) {
        requireWritable();
        Set<String> requested = new HashSet<>(Objects.requireNonNull(ids, "ids"));
        requested.forEach(this::requireEditable);
        replaceEnabled(requested, enabled);
    }

    public synchronized void trust(String id) {
        requireEditable(id);
        ModDescriptor descriptor = descriptorsById.get(id);
        if (descriptor == null || !descriptor.containsCode()) {
            throw new IllegalArgumentException("Trust grants require a scanned code mod: " + id);
        }
        List<ModState.Entry> entries = new ArrayList<>(pending.entries().size());
        for (ModState.Entry entry : pending.entries()) {
            entries.add(entry.id().equals(id)
                    ? new ModState.Entry(entry.id(), entry.enabled(), entry.order(), true,
                    descriptor.sha256()) : entry);
        }
        pending = new ModState(ModState.CURRENT_FORMAT_VERSION, entries);
    }

    public synchronized void move(String id, int targetIndex) {
        requireEditable(id);
        List<ModState.Entry> entries = new ArrayList<>(pending.entries());
        if (targetIndex < 0 || targetIndex >= entries.size()) {
            throw new IllegalArgumentException("Target order is outside pending state: " + targetIndex);
        }
        moveEntry(entries, id, targetIndex);
        pending = withContiguousOrder(entries);
    }

    /**
     * The order must contain every pending id exactly once. A vanished id still counts
     * towards target indices, but can only shift when a scanned mod moves past it.
     */
    public synchronized void applyDependencyOrder(List<String> orderedIds, Set<String> scannedIds) {
        requireWritable();
        Objects.requireNonNull(orderedIds, "orderedIds");
        Objects.requireNonNull(scannedIds, "scannedIds");
        List<ModState.Entry> current = pending.entries();
        if (orderedIds.size() != current.size()) {
            throw new IllegalArgumentException("Dependency order must cover the entire pending state");
        }
        Set<String> remaining = new HashSet<>();
        for (ModState.Entry entry : current) remaining.add(entry.id());
        List<ModState.Entry> draft = current;
        for (int target = 0; target < orderedIds.size(); target++) {
            String id = Objects.requireNonNull(orderedIds.get(target), "id");
            if (!remaining.remove(id)) {
                throw new IllegalArgumentException("Unknown or repeated mod in dependency order: " + id);
            }
            if (!scannedIds.contains(id) || draft.get(target).id().equals(id)) continue;
            requireEditable(id);
            if (draft == current) draft = new ArrayList<>(current);
            moveEntry(draft, id, target);
        }
        if (draft != current) pending = withContiguousOrder(draft);
    }

    private static void moveEntry(List<ModState.Entry> entries, String id, int targetIndex) {
        for (int from = 0; from < entries.size(); from++) {
            if (entries.get(from).id().equals(id)) {
                ModState.Entry moved = entries.remove(from);
                entries.add(targetIndex, moved);
                return;
            }
        }
        throw new NoSuchElementException(id);
    }

    public synchronized void resetToStartup() {
        pending = startup;
    }

    public synchronized boolean dirty() { return !pending.equals(saved); }

    public synchronized void discardDraft() { pending = saved; }

    public synchronized ModStateSaveResult save() {
        requireWritable();
        ModStateSaveResult result = store.save(persistable(pending), persistable(saved));
        if (result instanceof ModStateSaveResult.Saved) continueFrom(store.known());
        return result;
    }

    /**
     * Another game window may have saved too, so the file can hold more than this draft. Editing
     * continues from the file, or the next save would undo the other window's choices.
     */
    private void continueFrom(ModState file) {
        Map<String, ModState.Entry> onDisk = new LinkedHashMap<>();
        file.entries().forEach(entry -> onDisk.put(entry.id(), entry));
        deferredPersistedEntries.removeIf(entry -> !onDisk.containsKey(entry.id()));
        deferredPersistedEntries.replaceAll(entry -> onDisk.get(entry.id()));
        saved = withAdded(file.normalize(scanned), List.of());
        pending = saved;
    }

    /** The pending state without boot-derived trust, as written to {@code modstate.json}. */
    public synchronized ModState persistable(ModState state) {
        Objects.requireNonNull(state, "state");
        if (derivedTrust.isEmpty() && deferredPersistedEntries.isEmpty()) return state;
        List<ModState.Entry> entries = new ArrayList<>(state.entries().size() + deferredPersistedEntries.size());
        Set<String> seen = new HashSet<>();
        for (ModState.Entry entry : state.entries()) {
            seen.add(entry.id());
            String derived = derivedTrust.get(entry.id());
            entries.add(derived != null && entry.trustsSha256(derived) ? entry.withoutTrust() : entry);
        }
        for (ModState.Entry preserved : deferredPersistedEntries) {
            if (seen.add(preserved.id())) {
                String derived = derivedTrust.get(preserved.id());
                entries.add(derived != null && preserved.trustsSha256(derived)
                        ? preserved.withoutTrust() : preserved);
            }
        }
        return withContiguousOrder(entries);
    }

    private void replaceEnabled(Set<String> ids, boolean enabled) {
        List<ModState.Entry> entries = new ArrayList<>(pending.entries().size());
        for (ModState.Entry entry : pending.entries()) {
            entries.add(ids.contains(entry.id())
                    ? new ModState.Entry(entry.id(), enabled, entry.order(),
                    entry.trusted(), entry.trustedJarSha256()) : entry);
        }
        pending = new ModState(ModState.CURRENT_FORMAT_VERSION, entries);
    }

    private static ModState withContiguousOrder(List<ModState.Entry> entries) {
        List<ModState.Entry> ordered = new ArrayList<>(entries.size());
        for (int index = 0; index < entries.size(); index++) {
            ModState.Entry entry = entries.get(index);
            ordered.add(new ModState.Entry(entry.id(), entry.enabled(), index,
                    entry.trusted(), entry.trustedJarSha256()));
        }
        return new ModState(ModState.CURRENT_FORMAT_VERSION, ordered);
    }

    private void requireEditable(String id) {
        requireWritable();
        Objects.requireNonNull(id, "id");
        if (!editableIds.contains(id)) {
            throw new IllegalArgumentException("Unknown scanned mod id: " + id);
        }
    }

    private void requireWritable() {
        if (!editable()) throw new IllegalStateException("Mod selection is fixed for this launch");
    }
}
