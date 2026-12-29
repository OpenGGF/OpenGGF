package com.openggf.mods;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TestPendingModStateEditor {
    @TempDir
    Path temp;

    @Test
    void frozenLaunchStateRejectsSettingsChangesAndCannotSave() {
        ModDescriptor code = codeDescriptor("dev-code", "a".repeat(64));
        ModState startup = new ModState(1, List.of(
                new ModState.Entry("dev-code", true, 0, true, code.sha256())));
        PendingModStateEditor editor = PendingModStateEditor.readOnly(startup, List.of(code));

        assertThrows(IllegalStateException.class, () -> editor.disable("dev-code"));
        assertThrows(IllegalStateException.class, () -> editor.setEnabledCascade(List.of("dev-code"), false));
        assertThrows(IllegalStateException.class, () -> editor.trust("dev-code"));
        assertThrows(IllegalStateException.class, () -> editor.move("dev-code", 0));
        assertThrows(IllegalStateException.class,
                () -> editor.applyDependencyOrder(List.of("dev-code"), Set.of("dev-code")));
        assertThrows(IllegalStateException.class, editor::save);
        assertEquals(startup, editor.pendingState());
        assertFalse(editor.dirty());
        assertFalse(editor.restartRequired());
        assertFalse(Files.exists(temp.resolve("modstate.json")));
    }

    @Test
    void bootDerivedTrustIsVisibleWhileEditingButNeverPersisted() {
        ModDescriptor bundled = codeDescriptor("bundled", "a".repeat(64));
        ModDescriptor user = codeDescriptor("user-code", "b".repeat(64));
        ModState startup = new ModState(1, List.of(
                new ModState.Entry("bundled", true, 0, true, bundled.sha256()),
                new ModState.Entry("user-code", true, 1, true, user.sha256())));
        Path root = temp.toAbsolutePath().normalize();
        ModStateStore store = new ModStateStore(root);
        PendingModStateEditor editor = new PendingModStateEditor(startup, List.of(bundled, user), store,
                Map.of("bundled", bundled.sha256()));

        editor.disable("bundled");
        assertTrue(editor.pendingState().entries().getFirst().trustsSha256(bundled.sha256()));
        assertInstanceOf(ModStateSaveResult.Saved.class, editor.save());

        assertEquals(List.of(new ModState.Entry("bundled", false, 0),
                        new ModState.Entry("user-code", true, 1, true, user.sha256())),
                store.load().state().entries(), "only the player's own grant reaches modstate.json");
        assertFalse(editor.dirty());
        assertEquals(new ModState.Entry("other", true, 0, true, "c".repeat(64)),
                editor.persistable(new ModState(1, List.of(new ModState.Entry("other", true, 0, true,
                        "c".repeat(64))))).entries().getFirst());
    }

    @Test
    void normalizationRetainsUnknownIdsAndAppendsNewDescriptorsDisabledInStableOrder() {
        ModState persisted = new ModState(1, List.of(
                new ModState.Entry("known-b", true, 4),
                new ModState.Entry("temporarily-missing", true, 8, true, "a".repeat(64))));
        List<ModCatalogEntry> scanned = List.of(descriptor("known-a"), descriptor("known-b"));

        ModState normalized = persisted.normalize(scanned);

        assertEquals(List.of(
                new ModState.Entry("known-b", true, 0),
                new ModState.Entry("temporarily-missing", true, 1, true, "a".repeat(64)),
                new ModState.Entry("known-a", false, 2)), normalized.entries());
    }

    @Test
    void catalogValuesDefensivelyCopyScannedAndEffectiveLists() {
        ModDescriptor enabled = descriptor("enabled");
        ModDescriptor disabled = descriptor("disabled");
        InvalidModEntry invalid = new InvalidModEntry(temp.resolve("bad.jar"), List.of(error("BAD_JAR")));
        RepositoryScanFailure repositoryFailure = new RepositoryScanFailure(temp, List.of(error("BAD_ROOT")));

        java.util.ArrayList<ModCatalogEntry> catalogEntries = new java.util.ArrayList<>(
                List.of(repositoryFailure, disabled, invalid, enabled));
        java.util.ArrayList<ModDescriptor> effectiveEntries = new java.util.ArrayList<>(List.of(enabled));
        ModCatalog catalog = new ModCatalog(catalogEntries, new EffectiveModCatalog(effectiveEntries));
        catalogEntries.clear();
        effectiveEntries.clear();

        assertEquals(4, catalog.scanned().size());
        assertEquals(List.of(enabled), catalog.effective().orderedEnabled());
        assertThrows(UnsupportedOperationException.class,
                () -> catalog.effective().orderedEnabled().add(disabled));
        assertThrows(UnsupportedOperationException.class, () -> catalog.scanned().clear());
        assertTrue(EffectiveModCatalog.EMPTY.orderedEnabled().isEmpty());
    }

    @Test
    void pendingEditsAndCascadesNeverMutateTheEffectiveSnapshotAndReversionClearsRestartFlag()
            throws Exception {
        Path root = temp.toAbsolutePath().normalize();
        ModDescriptor first = descriptor("first");
        ModDescriptor second = descriptor("second");
        List<ModCatalogEntry> scanned = List.of(first, second);
        ModState startup = new ModState(1, List.of(
                new ModState.Entry("first", true, 0),
                new ModState.Entry("second", false, 1)));
        ModCatalog frozen = new ModCatalog(scanned, new EffectiveModCatalog(List.of(first)));
        PendingModStateEditor editor = new PendingModStateEditor(startup, scanned, new ModStateStore(root));

        editor.enable("second");
        editor.move("second", 0);
        assertTrue(editor.restartRequired());
        assertEquals(List.of(first), frozen.effective().orderedEnabled());
        assertEquals(List.of("second", "first"), editor.pendingState().entries().stream()
                .map(ModState.Entry::id).toList());

        editor.setEnabledCascade(List.of("first", "second"), false);
        assertTrue(editor.pendingState().entries().stream().noneMatch(ModState.Entry::enabled));
        assertEquals(List.of(first), frozen.effective().orderedEnabled());

        editor.resetToStartup();
        assertFalse(editor.restartRequired());
        assertEquals(startup, editor.pendingState());
    }

    @Test
    void anInvalidDependencyMoveLeavesTheWholeDraftUntouched() {
        var startup = new ModState(1, List.of(new ModState.Entry("first", false, 0),
                new ModState.Entry("absent", true, 1)));
        var editor = new PendingModStateEditor(startup, List.of(descriptor("first"), descriptor("second")),
                new ModStateStore(temp));
        editor.enable("first");
        ModState before = editor.pendingState();

        // Moving second to the front succeeds, then the manager tries to move an uneditable id.
        var order = List.of("second", "absent", "first");
        assertThrows(IllegalArgumentException.class, () -> editor.applyDependencyOrder(order, Set.copyOf(order)));
        assertEquals(before, editor.pendingState());
    }

    @Test
    void dependencyOrderMustDescribeTheCurrentDraftExactlyOnce() {
        var editor = new PendingModStateEditor(ModState.EMPTY,
                List.of(descriptor("first"), descriptor("second")), new ModStateStore(temp));
        var ids = Set.of("first", "second");
        var before = editor.pendingState();
        for (var invalid : List.of(List.of("second", "second"), List.of("second"),
                List.of("second", "gone"), List.of("gone", "second", "first"))) {
            assertThrows(IllegalArgumentException.class, () -> editor.applyDependencyOrder(invalid, ids));
            assertEquals(before, editor.pendingState());
        }
    }

    @Test
    void editorPropagatesSaveResultAndRejectsUnknownEditTargets() throws Exception {
        Path root = temp.toAbsolutePath().normalize();
        ModDescriptor descriptor = descriptor("known");
        ModState startup = new ModState(1, List.of(new ModState.Entry("known", false, 0)));
        PendingModStateEditor editor = new PendingModStateEditor(
                startup, List.of(descriptor), new ModStateStore(root));

        assertThrows(IllegalArgumentException.class, () -> editor.enable("unknown"));
        assertThrows(IllegalArgumentException.class, () -> editor.move("unknown", 0));
        assertThrows(IllegalArgumentException.class, () -> editor.move("known", -1));
        assertThrows(IllegalArgumentException.class, () -> editor.move("known", 1));
        assertFalse(editor.dirty());
        editor.enable("known");
        assertInstanceOf(ModStateSaveResult.Saved.class, editor.save());
        assertEquals(editor.pendingState(), new ModStateStore(root).load().state());
        assertTrue(Files.exists(root.resolve("modstate.json")));
    }

    @Test
    void staleJarTrustIsClearedInPendingStateAndFreshGrantUsesScannedHash() {
        Path root = temp.toAbsolutePath().normalize();
        ModDescriptor descriptor = codeDescriptor("code", "b".repeat(64));
        ModState startup = new ModState(1, List.of(
                new ModState.Entry("code", true, 0, true, "a".repeat(64))));
        PendingModStateEditor editor = new PendingModStateEditor(
                startup, List.of(descriptor), new ModStateStore(root));

        ModState.Entry revoked = editor.pendingState().entries().getFirst();
        assertFalse(revoked.trusted());
        assertEquals(null, revoked.trustedJarSha256());
        assertFalse(editor.restartRequired(), "revocation is part of boot normalization");

        editor.trust("code");
        ModState.Entry granted = editor.pendingState().entries().getFirst();
        assertTrue(granted.trusted());
        assertEquals(descriptor.sha256(), granted.trustedJarSha256());

        editor.disable("code");
        editor.move("code", 0);
        ModState.Entry disabled = editor.pendingState().entries().getFirst();
        assertFalse(disabled.enabled());
        assertTrue(disabled.trustsSha256(descriptor.sha256()));
    }

    /** Every mod starts out listed as off, so an untouched one must not turn off what another window turned on. */
    @Test
    void anotherWindowsChoiceForAModNeverSavedBeforeIsKept() {
        Path root = temp.toAbsolutePath().normalize();
        var scanned = List.of(descriptor("one"), descriptor("two"));
        var first = new ModStateStore(root);
        var second = new ModStateStore(root);
        var a = new PendingModStateEditor(first.load().state(), scanned, first);
        var b = new PendingModStateEditor(second.load().state(), scanned, second);
        a.enable("one");
        assertInstanceOf(ModStateSaveResult.Saved.class, a.save());
        b.enable("two");
        assertInstanceOf(ModStateSaveResult.Saved.class, b.save());
        assertEquals(java.util.Set.of("one", "two"), new ModStateStore(root).load().state().entries().stream()
                .filter(ModState.Entry::enabled).map(ModState.Entry::id).collect(java.util.stream.Collectors.toSet()));
    }

    /** Audio failures save through the same editor without reloading it, so its second save must be up to date. */
    @Test
    void trustRemovedInAnotherWindowDoesNotReturnWithALaterSave() {
        Path root = temp.toAbsolutePath().normalize();
        ModDescriptor code = codeDescriptor("code", "a".repeat(64));
        List<ModCatalogEntry> scanned = List.of(code, descriptor("second"));
        var start = new ModState(1, List.of(new ModState.Entry("code", true, 0, true, code.sha256()),
                new ModState.Entry("second", false, 1)));
        for (boolean cleared : List.of(false, true)) {
            assertInstanceOf(ModStateSaveResult.Saved.class, new ModStateStore(root).save(start));
            var first = new ModStateStore(root);
            var second = new ModStateStore(root);
            first.load();
            var editor = new PendingModStateEditor(second.load().state(), scanned, second);
            assertInstanceOf(ModStateSaveResult.Saved.class, first.save(cleared ? ModState.EMPTY
                    : new ModState(1, List.of(start.entries().getFirst().withoutTrust(), start.entries().getLast()))));
            editor.enable("second");
            assertInstanceOf(ModStateSaveResult.Saved.class, editor.save());
            assertEquals(java.util.Set.of(), editor.pendingState().trustedCodeOwners(scanned));
            assertInstanceOf(ModStateSaveResult.Saved.class,
                    ModAudioPreparer.FailureStateSink.pending(editor).disableAndSave(java.util.Set.of("second")));
            assertEquals(java.util.Set.of(), new ModStateStore(root).load().state().trustedCodeOwners(scanned));
        }
    }

    /** Opening the manager scans the mods which are off. It must not bring back what the file no longer has. */
    @Test
    void trustRemovedForAnAbsentModDoesNotReturnWhenTheManagerOpens() {
        Path root = temp.toAbsolutePath().normalize();
        ModDescriptor absent = codeDescriptor("absent", "a".repeat(64));
        ModDescriptor off = codeDescriptor("off", "b".repeat(64));
        ModDescriptor added = codeDescriptor("added", "c".repeat(64));
        var start = new ModState(1, List.of(new ModState.Entry("absent", true, 0, true, absent.sha256()),
                new ModState.Entry("off", true, 1, true, off.sha256())));
        assertInstanceOf(ModStateSaveResult.Saved.class, new ModStateStore(root).save(start));
        var first = new ModStateStore(root);
        var second = new ModStateStore(root);
        first.load();
        ModState boot = second.load().state();
        var editor = new PendingModStateEditor(boot, List.of(descriptor("music"), descriptor("other")), second);
        assertInstanceOf(ModStateSaveResult.Saved.class, first.save(ModState.EMPTY));
        assertInstanceOf(ModStateSaveResult.Saved.class,
                ModAudioPreparer.FailureStateSink.pending(editor).disableAndSave(java.util.Set.of("music")));

        List<ModCatalogEntry> all = List.of(descriptor("music"), descriptor("other"), off, added);
        editor.absorbDeferred(new ModState(1, List.of(start.entries().getFirst(), start.entries().getLast(),
                new ModState.Entry("added", true, 2, true, added.sha256()))), all, Map.of("added", added.sha256()));
        assertEquals(List.of("music", "other", "off", "added"),
                editor.pendingState().entries().stream().map(ModState.Entry::id).toList());
        assertFalse(editor.dirty());
        editor.enable("other");
        assertInstanceOf(ModStateSaveResult.Saved.class, editor.save());
        assertEquals(List.of(new ModState.Entry("music", false, 0), new ModState.Entry("other", true, 1),
                        new ModState.Entry("off", false, 2), new ModState.Entry("added", true, 3)),
                new ModStateStore(root).load().state().entries(), "a new mod's default is kept, an old record is not");
    }

    @Test
    void aLaterSaveKeepsWhatTheOtherWindowTurnedOff() {
        Path root = temp.toAbsolutePath().normalize();
        var scanned = List.of(descriptor("first"), descriptor("second"));
        assertInstanceOf(ModStateSaveResult.Saved.class, new ModStateStore(root).save(new ModState(1, List.of(
                new ModState.Entry("first", true, 0), new ModState.Entry("second", false, 1)))));
        var one = new ModStateStore(root);
        var two = new ModStateStore(root);
        var a = new PendingModStateEditor(one.load().state(), scanned, one);
        var b = new PendingModStateEditor(two.load().state(), scanned, two);
        a.disable("first");
        assertInstanceOf(ModStateSaveResult.Saved.class, a.save());
        b.enable("second");
        assertInstanceOf(ModStateSaveResult.Saved.class, b.save());
        assertFalse(b.pendingState().entries().getFirst().enabled(), "the editor shows what is saved");
        assertFalse(b.dirty());
        assertTrue(b.restartRequired());
        b.disable("second");
        assertInstanceOf(ModStateSaveResult.Saved.class, b.save());
        assertTrue(new ModStateStore(root).load().state().entries().stream().noneMatch(ModState.Entry::enabled));
    }

    /** Trust which comes with the game is still shown after a save, and still never written. */
    @Test
    void bundledTrustSurvivesASaveAndAModTheOtherWindowAddedIsMergedOnce() {
        Path root = temp.toAbsolutePath().normalize();
        ModDescriptor bundled = codeDescriptor("bundled", "a".repeat(64));
        var late = descriptor("late");
        var one = new ModStateStore(root);
        var two = new ModStateStore(root);
        one.load();
        two.load();
        var editor = new PendingModStateEditor(new ModState(1, List.of(
                new ModState.Entry("bundled", true, 0, true, bundled.sha256()))), List.of(bundled), two,
                Map.of("bundled", bundled.sha256()), java.util.Set.of("late"));
        assertInstanceOf(ModStateSaveResult.Saved.class, one.save(new ModState(1, List.of(
                new ModState.Entry("late", true, 0)))));
        assertInstanceOf(ModStateSaveResult.Saved.class, editor.save());
        assertEquals(java.util.Set.of("bundled"), editor.pendingState().trustedCodeOwners(List.of(bundled)));
        editor.absorbDeferred(ModState.EMPTY, List.of(bundled, late), Map.of());
        assertInstanceOf(ModStateSaveResult.Saved.class, editor.save());
        assertEquals(List.of(new ModState.Entry("late", true, 0), new ModState.Entry("bundled", true, 1)),
                new ModStateStore(root).load().state().entries());
    }

    @Test
    void discardRestoresLatestSuccessfulSaveAndRetainsRestartRequirement() {
        var editor = new PendingModStateEditor(ModState.EMPTY, List.of(descriptor("known")),
                new ModStateStore(temp.toAbsolutePath().normalize()));
        assertFalse(editor.dirty());
        editor.enable("known");
        assertTrue(editor.dirty());
        assertInstanceOf(ModStateSaveResult.Saved.class, editor.save());
        assertFalse(editor.dirty());
        assertTrue(editor.restartRequired());
        ModState saved = editor.pendingState();
        editor.disable("known");
        assertTrue(editor.dirty());
        editor.discardDraft();
        assertEquals(saved, editor.pendingState());
        assertFalse(editor.dirty());
        assertTrue(editor.restartRequired());
    }

    @Test
    void failedSaveDoesNotAdvanceDiscardBaseline() throws Exception {
        Path blocked = temp.resolve("file");
        Files.writeString(blocked, "occupied");
        var editor = new PendingModStateEditor(ModState.EMPTY, List.of(descriptor("known")),
                new ModStateStore(blocked.toAbsolutePath().normalize()));
        ModState original = editor.pendingState();
        editor.enable("known");
        assertInstanceOf(ModStateSaveResult.Failed.class, editor.save());
        assertTrue(editor.dirty());
        editor.discardDraft();
        assertEquals(original, editor.pendingState());
        assertFalse(editor.dirty());
    }

    private ModDescriptor descriptor(String id) {
        ModManifest manifest = new ModManifest(1, id, id, new SemanticVersion(1, 0, 0),
                List.of("Author"), "Description", VersionRange.parse("*"), ModType.PATCH,
                "s1", null, List.of(), Map.of(), Map.of(), null, OptionalInt.empty());
        return new ModDescriptor(temp.resolve(id + ".jar"), manifest, "0".repeat(64), false, List.of());
    }

    private ModDescriptor codeDescriptor(String id, String hash) {
        ModManifest manifest = new ModManifest(1, id, id, new SemanticVersion(1, 0, 0),
                List.of("Author"), "Description", VersionRange.parse("*"), ModType.PATCH,
                "s1", "example.Code", List.of(), Map.of(), Map.of(), null, OptionalInt.empty());
        return new ModDescriptor(temp.resolve(id + ".jar"), manifest, hash, true, List.of());
    }

    private static ModFinding error(String code) {
        return new ModFinding(ModFindingSeverity.ERROR, code, "error", null);
    }
}
