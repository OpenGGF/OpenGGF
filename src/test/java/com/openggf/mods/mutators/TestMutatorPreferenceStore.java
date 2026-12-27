package com.openggf.mods.mutators;

import com.openggf.mods.ModStateSaveResult;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.channels.SeekableByteChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class TestMutatorPreferenceStore {
    @TempDir Path temporary;

    @Test
    void roundTripRequestedValuesAndOrphansWithAtomicReplacement() throws Exception {
        Path root = Files.createDirectory(temporary.resolve("prefs"));
        MutatorPreferenceStore store = new MutatorPreferenceStore(root, "s2");
        assertTrue(store.load().successful());
        MutatorPreferences preferences = new MutatorPreferences("s2", Map.of(
                "owner:gravity", new MutatorPreferences.Entry(1, false, Map.of("percent", 150)),
                "uninstalled:old", new MutatorPreferences.Entry(4, true, Map.of("choice", "old"))));
        assertInstanceOf(ModStateSaveResult.Saved.class, store.save(preferences));
        assertEquals(preferences, store.load().preferences());
        MutatorPreferences changed = new MutatorPreferences("s2", Map.of(
                "owner:gravity", new MutatorPreferences.Entry(1, true, Map.of("percent", 200))));
        assertInstanceOf(ModStateSaveResult.Saved.class, store.save(changed));
        assertEquals(changed, store.load().preferences());
        try (var files = Files.list(root)) { assertEquals(1, files.count()); }
    }

    @Test
    void roundTripWithoutSecureDirectoryStreamsOrFileKeys() throws Exception {
        try (var zip = java.nio.file.FileSystems.newFileSystem(temporary.resolve("prefs.zip"), Map.of("create", "true"))) {
            Path root = Files.createDirectory(zip.getPath("/prefs"));
            try (var stream = Files.newDirectoryStream(root)) {
                assertFalse(stream instanceof java.nio.file.SecureDirectoryStream<?>);
            }
            assertNull(Files.readAttributes(root, java.nio.file.attribute.BasicFileAttributes.class).fileKey());
            var store = new MutatorPreferenceStore(root, "s2", new MutatorPreferenceStore.FileOperations() {
                // ZipFS has no symlinks, rejects NOFOLLOW_LINKS and defers CREATE_NEW until close.
                // Adapt just those channel options to local-file semantics.
                @Override public SeekableByteChannel open(Path file, Set<java.nio.file.OpenOption> options) throws IOException {
                    var supported = new java.util.HashSet<>(options);
                    assertTrue(supported.remove(java.nio.file.LinkOption.NOFOLLOW_LINKS));
                    if (supported.remove(java.nio.file.StandardOpenOption.CREATE_NEW)) {
                        Files.createFile(file);
                        // Model a provider that reports directory changes as its creation time.
                        Files.setAttribute(root, "basic:creationTime", java.nio.file.attribute.FileTime.fromMillis(1234));
                    }
                    return java.nio.channels.FileChannel.open(file, supported);
                }
            });
            var changed = new MutatorPreferences("s2", Map.of("owner:gravity",
                    new MutatorPreferences.Entry(1, true, Map.of("percent", 150))));
            assertEquals(new ModStateSaveResult.Saved(), store.save(empty()));
            assertEquals(new ModStateSaveResult.Saved(), store.save(changed));
            assertEquals(changed, store.load().preferences());
            Files.write(store.statePath(), new byte[262_145]);
            assertFalse(store.load().successful());
            try (var entries = Files.list(root)) { assertEquals(1, entries.count()); }
        }
    }

    @Test
    void malformedDuplicateUnknownFractionalAndOversizedInputFailsVisibly() throws Exception {
        Files.createDirectories(temporary.resolve("prefs"));
        MutatorPreferenceStore store = new MutatorPreferenceStore(temporary.resolve("prefs"), "s2");
        for (String malformed : List.of(
                "{}", "{\"formatVersion\":1,\"formatVersion\":1,\"profile\":\"s2\",\"entries\":{}}",
                "{\"formatVersion\":1,\"profile\":\"s2\",\"entries\":{},\"other\":true}",
                "{\"formatVersion\":1,\"profile\":\"s1\",\"entries\":{}}",
                "{\"formatVersion\":1,\"profile\":\"s2\",\"entries\":{\"owner:g\":{\"schemaVersion\":1,\"enabled\":true,\"options\":{\"p\":1.5}}}}",
                "{\"formatVersion\":1,\"profile\":\"s2\",\"entries\":{\"owner:g\":{\"schemaVersion\":1,\"enabled\":true,\"options\":{\"p\":null}}}}",
                "{\"formatVersion\":1,\"profile\":\"s2\",\"entries\":{} } trailing")) {
            Files.writeString(store.statePath(), malformed);
            assertFalse(store.load().successful(), malformed);
            assertTrue(store.load().preferences().entries().isEmpty());
            assertEquals(malformed, Files.readString(store.statePath()), "Failure preserves input for explicit recovery");
        }
        Files.writeString(store.statePath(), " ".repeat(262_145));
        assertFalse(store.load().successful());
    }

    @Test
    void schemaIdentityUnknownActiveOptionsAndRangesAreValidatedBeforeSessionAdmission() {
        MutatorDefinition definition = new MutatorDefinition("gravity", "Gravity", "", MutatorScope.LIVE,
                MutatorScope.LIVE, List.of(new MutatorOption.IntegerSlider("percent", "Gravity", "",
                MutatorScope.LIVE, 100, 25, 200, 1, "%")), Set.of(MutatorCapability.DRY_SONIC_GRAVITY),
                options -> List.of(new MutatorPolicy.DrySonicGravity(options.integer("percent"))));
        List<OwnedMutator> catalog = List.of(new OwnedMutator("owner", definition));
        for (MutatorPreferences.Entry invalid : List.of(
                new MutatorPreferences.Entry(2, true, Map.of("percent", 100)),
                new MutatorPreferences.Entry(1, true, Map.of("unknown", 100)),
                new MutatorPreferences.Entry(1, true, Map.of("percent", 201)))) {
            assertThrows(IllegalArgumentException.class,
                    () -> new MutatorPreferences("s2", Map.of("owner:gravity", invalid)).forSession(catalog));
        }
        assertTrue(new MutatorPreferences("s2", Map.of("uninstalled:old",
                new MutatorPreferences.Entry(1, true, Map.of("unknown", 999)))).forSession(catalog).isEmpty());
        MutatorDefinition grown = new MutatorDefinition("gravity", "Gravity", "", MutatorScope.LIVE,
                MutatorScope.LIVE, List.of(new MutatorOption.IntegerSlider("percent", "Gravity", "",
                MutatorScope.LIVE, 100, 25, 200, 1, "%"), new MutatorOption.Checkbox("later", "Later", "",
                MutatorScope.LIVE, false)), Set.of(MutatorCapability.DRY_SONIC_GRAVITY),
                options -> List.of(new MutatorPolicy.DrySonicGravity(options.integer("percent"))));
        var retained = new MutatorPreferences("s2", Map.of("owner:gravity", new MutatorPreferences.Entry(1, true,
                Map.of("percent", 50)))).forSession(List.of(new OwnedMutator("owner", grown))).get("owner:gravity");
        assertEquals(Map.of("percent", 50, "later", false), retained.options(),
                "a later same-schema option takes its declared default; saved values are unchanged");
        assertTrue(retained.enabled());
    }

    @Test
    void oldTeamChoiceMigratesWithoutOverridingExplicitIndependentCheckboxes() {
        var sidekicks = new MutatorOption.Checkbox("sidekicks", "Sidekicks", "", MutatorScope.LIVE, false,
                "Afflicts:", new MutatorOption.LegacyChoice("target", "all_team", Set.of("leader", "all_team")));
        var definition = new MutatorDefinition("head", "Big Head", "", MutatorScope.LIVE, MutatorScope.LIVE,
                List.of(new MutatorOption.Checkbox("player", "Player", "", MutatorScope.LIVE, true), sidekicks),
                Set.of(MutatorCapability.BIG_HEAD), options -> List.of(new MutatorPolicy.BigHead(150,
                        options.checkbox("sidekicks") ? MutatorPolicy.Target.ALL_TEAM : MutatorPolicy.Target.LEADER)));
        var catalogue = List.of(new OwnedMutator("owner", definition));
        for (String target : List.of("leader", "all_team")) {
            var saved = new MutatorPreferences("s2", Map.of("owner:head",
                    new MutatorPreferences.Entry(1, true, Map.of("target", target)))).forSession(catalogue);
            assertEquals(Map.of("player", true, "sidekicks", target.equals("all_team")), saved.get("owner:head").options());
        }
        var explicit = new MutatorPreferences("s2", Map.of("owner:head",
                new MutatorPreferences.Entry(1, true, Map.of("target", "all_team", "sidekicks", false)))).forSession(catalogue);
        assertEquals(false, explicit.get("owner:head").options().get("sidekicks"));
        assertThrows(IllegalArgumentException.class, () -> new MutatorPreferences("s2", Map.of("owner:head",
                new MutatorPreferences.Entry(1, true, Map.of("target", "bosses")))).forSession(catalogue));
        assertThrows(IllegalArgumentException.class, () -> new MutatorDefinition("head", "Head", "",
                MutatorScope.LIVE, MutatorScope.LIVE, List.of(sidekicks,
                new MutatorOption.Checkbox("target", "Target", "", MutatorScope.LIVE, false)),
                Set.of(MutatorCapability.BIG_HEAD), options -> List.of()));
    }

    @Test
    void symlinkRootAndDestinationAreRejectedWithoutTouchingTargets() throws Exception {
        Path other = Files.createDirectory(temporary.resolve("other"));
        Files.createSymbolicLink(temporary.resolve("linked"), other);
        MutatorPreferenceStore rootLink = new MutatorPreferenceStore(temporary.resolve("linked"), "s2");
        assertFalse(rootLink.load().successful());
        assertInstanceOf(ModStateSaveResult.Failed.class, rootLink.save(empty()));
        Path root = Files.createDirectory(temporary.resolve("safe"));
        Path sentinel = temporary.resolve("sentinel");
        Files.writeString(sentinel, "preserved");
        MutatorPreferenceStore fileLink = new MutatorPreferenceStore(root, "s2");
        Files.createSymbolicLink(fileLink.statePath(), sentinel);
        assertFalse(fileLink.load().successful());
        assertInstanceOf(ModStateSaveResult.Failed.class, fileLink.save(empty()));
        assertEquals("preserved", Files.readString(sentinel));
        assertTrue(Files.isSymbolicLink(fileLink.statePath()));
    }

    @Test
    void failedWritesKeepPreviousPreferenceFileAndCleanOnlyOwnedTemporary() throws Exception {
        Path root = Files.createDirectory(temporary.resolve("prefs"));
        MutatorPreferenceStore original = new MutatorPreferenceStore(root, "s2");
        assertInstanceOf(ModStateSaveResult.Saved.class, original.save(empty()));
        String before = Files.readString(original.statePath());
        MutatorPreferenceStore broken = new MutatorPreferenceStore(root, "s2", new MutatorPreferenceStore.FileOperations() {
            @Override public void write(SeekableByteChannel channel, byte[] bytes) throws IOException {
                channel.write(java.nio.ByteBuffer.wrap(bytes, 0, 3));
                throw new IOException("injected disk failure");
            }
        });
        assertInstanceOf(ModStateSaveResult.Failed.class, broken.save(new MutatorPreferences("s2", Map.of(
                "owner:gravity", new MutatorPreferences.Entry(1, true, Map.of("percent", 150))))));
        assertEquals(before, Files.readString(original.statePath()));
        try (var files = Files.list(root)) { assertEquals(1, files.count()); }
    }

    @Test
    void rootIdentitySwapBeforePublicationCannotWriteReplacementRoot() throws Exception {
        Path root = Files.createDirectory(temporary.resolve("prefs"));
        MutatorPreferenceStore original = new MutatorPreferenceStore(root, "s2");
        original.save(empty());
        String before = Files.readString(original.statePath());
        MutatorPreferenceStore racing = new MutatorPreferenceStore(root, "s2", new MutatorPreferenceStore.FileOperations() {
            @Override public void checkpoint(MutatorPreferenceStore.Boundary boundary, Path path) throws IOException {
                if (boundary == MutatorPreferenceStore.Boundary.BEFORE_MOVE) {
                    Files.move(root, temporary.resolve("moved"));
                    Files.createDirectory(root);
                    Files.writeString(root.resolve("sentinel"), "preserved");
                }
            }
        });
        assertInstanceOf(ModStateSaveResult.Failed.class, racing.save(empty()));
        assertFalse(Files.exists(racing.statePath()));
        assertEquals("preserved", Files.readString(root.resolve("sentinel")));
        assertEquals(before, Files.readString(temporary.resolve("moved").resolve(original.statePath().getFileName())));
        try (var directory = Files.newDirectoryStream(root);
             var files = Files.list(temporary.resolve("moved"))) {
            // Only a pinned stream can safely remove our temporary after the root is renamed.
            assertEquals(directory instanceof java.nio.file.SecureDirectoryStream<?> ? 1 : 2, files.count());
        }
        try (var files = Files.list(root)) { assertEquals(List.of(root.resolve("sentinel")), files.toList()); }
    }

    private static MutatorPreferences empty() { return new MutatorPreferences("s2", Map.of()); }
}
