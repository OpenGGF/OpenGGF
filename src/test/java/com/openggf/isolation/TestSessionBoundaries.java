package com.openggf.isolation;

import com.openggf.data.RomIdentity;
import com.openggf.game.save.SaveManager;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.*;

class TestSessionBoundaries {
    @TempDir Path root;

    @Test void twoGameRoutesGrantOnlyTheSelectedCartridgesInStartOrder() {
        var pair = List.of(RomIdentity.S3K, RomIdentity.S1);
        assertEquals(List.of(List.of(RomIdentity.S3K), List.of(RomIdentity.S1), List.of(), pair),
                SessionScreen.grantChoices(pair));
        var all = List.of(RomIdentity.S3K, RomIdentity.S1, RomIdentity.S2);
        var choices = SessionScreen.grantChoices(all);
        assertEquals(8, choices.size());
        assertTrue(choices.containsAll(List.of(all, pair, List.of(RomIdentity.S3K, RomIdentity.S2),
                List.of(RomIdentity.S1, RomIdentity.S2), List.of())));
    }

    static SessionPlan plan(Path directory) throws IOException {
        Path file = directory.resolve("plain.jar");
        Files.write(file, archive("assets/level", "assets/palette"));
        return new SessionPlan(List.of(SessionPlan.Artifact.local(file)), List.of(), true);
    }

    private static byte[] archive(String... paths) throws IOException {
        var bytes = new ByteArrayOutputStream();
        try (var zip = new ZipOutputStream(bytes)) {
            zip.putNextEntry(new ZipEntry("META-INF/openggf-mod.yaml"));
            zip.write("""
                    formatVersion: 1
                    id: session-music
                    name: Session Music
                    version: 1.0.0
                    authors: [A]
                    description: A session test.
                    engineApiRange: ">=0.7.0 <0.8.0"
                    type: patch
                    baseGame: s2
                    dependencies: []
                    audioOverrides: {}
                    artOverrides: {}
                    """.getBytes(StandardCharsets.UTF_8));
            for (String path : paths) {
                zip.putNextEntry(new ZipEntry(path));
                zip.write(new byte[]{1, 2, 3});
            }
        }
        return bytes.toByteArray();
    }

    private static byte[] start(SessionPlan plan) throws IOException {
        var bytes = new ByteArrayOutputStream();
        SessionWire.sendVersion(new DataOutputStream(bytes));
        SessionWire.start(new DataOutputStream(bytes), plan, new byte[]{23, 4},
                new SessionSettings("es", 31, 12, 6));
        return bytes.toByteArray();
    }

    private WorkerPayload read(byte[] bytes, boolean files) throws IOException {
        var data = new DataInputStream(new ByteArrayInputStream(bytes));
        SessionWire.checkVersion(data);
        SessionWire.expect(data.readUnsignedByte(), SessionWire.START_GAME);
        return WorkerPayload.read(data, root.resolve("worker/mods"), files);
    }

    @Test void fileBackedWorkerNeverOpensTheDescriptorLabel() throws Exception {
        var plan = plan(root);
        byte[] message = start(plan);
        // A real directory scan or staging copy here must fail. The worker only
        // receives bytes and the loader must see an independently owned file.
        Path blocked = Files.writeString(root.resolve("worker"), "untouched");
        Path copy;
        try (var payload = read(message, true)) {
            var descriptor = payload.mods().getFirst();
            assertEquals(blocked.resolve("mods/0.jar"), descriptor.jarPath());
            copy = descriptor.retainedSource().immutableContentPath();
            assertArrayEquals(Files.readAllBytes(root.resolve("plain.jar")), Files.readAllBytes(copy));
            assertEquals("untouched", Files.readString(blocked));
        }
        assertFalse(Files.exists(copy));
        assertEquals("untouched", Files.readString(blocked));
    }

    @Test void workerOwnsParsingAndVerifiesTheSamePinsWithMemoryAndPrivateFiles() throws Exception {
        var plan = plan(root);
        byte[] bytes = start(plan);
        assertFalse(new String(bytes, StandardCharsets.ISO_8859_1).contains(root.toString()));
        for (boolean files : new boolean[]{false, true}) {
            try (var payload = read(bytes, files)) {
                assertTrue(payload.hub());
                assertEquals(new SessionSettings("es", 31, 12, 6), payload.settings());
                assertNull(payload.primary());
                assertArrayEquals(new byte[]{23, 4}, payload.save());
                var pkg = payload.mods().getFirst();
                assertFalse(pkg.containsCode());
                assertEquals("session-music", pkg.manifest().id());
                assertEquals(plan.artifacts().getFirst().sha256(), pkg.retainedSource().immutableSha256());
                assertArrayEquals(new byte[]{1, 2, 3}, pkg.retainedSource().readBounded("assets/level", 3));
            }
            byte[] other = bytes.clone();
            other[5] ^= 1;
            assertThrows(IOException.class, () -> read(other, files), "mismatched engine build");
            other[5] ^= 1;
            int offset = new String(other, StandardCharsets.ISO_8859_1).indexOf(plan.artifacts().getFirst().sha256());
            assertTrue(offset > 0);
            other[offset] ^= 1;
            assertThrows(IOException.class, () -> read(other, files), "wrong content hash");
            assertThrows(IOException.class, () -> read(Arrays.copyOf(bytes, bytes.length - 1), files));
        }
    }

    @Test void workerChecksSignedModeBeforeAnyCodeLinking() throws Exception {
        Path file = root.resolve("market.jar");
        Files.write(file, archive("example/Mod.class"));
        var local = SessionPlan.Artifact.local(file);
        for (boolean files : new boolean[]{false, true}) {
            var data = new SessionPlan.Artifact(local.size(), local.sha256(), local.source(), null, false);
            var code = new SessionPlan.Artifact(local.size(), local.sha256(), local.source(), null, true);
            assertThrows(IOException.class, () -> read(start(new SessionPlan(List.of(data), List.of(), true)), files));
            try (var payload = read(start(new SessionPlan(List.of(code), List.of(), true)), files)) {
                assertTrue(payload.mods().getFirst().containsCode());
                var loader = org.mockito.Mockito.mock(com.openggf.mods.code.IsolatedModLoader.class);
                org.mockito.Mockito.when(loader.link(org.mockito.ArgumentMatchers.any(),
                        org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.anyList()))
                        .thenThrow(new IOException("Package has no Android bytecode"));
                assertThrows(IOException.class, () -> payload.checkCompatibility(loader));
            }
        }
    }

    @Test void substitutionDuplicateAndOversizeFailBeforeAnyMediaGrant() throws Exception {
        var selection = plan(root);
        Path file = root.resolve("plain.jar");
        byte[] changed = Files.readAllBytes(file);
        changed[0] ^= 1;
        Files.write(file, changed);
        assertThrows(IOException.class, () -> start(selection));
        assertNotEquals(selection.profile(), new SessionPlan(List.of(SessionPlan.Artifact.local(file)),
                List.of(), true).profile());
        var one = selection.artifacts().getFirst();
        assertThrows(IllegalArgumentException.class, () -> new SessionPlan(List.of(one, one), List.of(), true));
        assertThrows(IllegalArgumentException.class, () -> new SessionPlan(List.of(one), List.of(), false));
        assertThrows(IllegalArgumentException.class, () -> new SessionPlan.Artifact(
                SessionPlan.MAX_PACKAGE_BYTES + 1, one.sha256(), one.source()));
        assertThrows(IOException.class, () -> SessionPlan.Artifact.local(root));
        assertThrows(IOException.class, () -> new WorkerArchive(file, archive("../not-an-asset")));
        assertThrows(IOException.class, () -> new WorkerArchive(file, archive("same", "SAME")));
    }

    @Test void memoryArchivesRequireTheCompleteDirectoryEvenAfterTheLastIntactFile() throws Exception {
        byte[] jar = archive("music/track.ogg");
        int end = jar.length - ZipEntry.ENDHDR;
        int start = java.nio.ByteBuffer.wrap(jar).order(java.nio.ByteOrder.LITTLE_ENDIAN)
                .getInt(end + ZipEntry.ENDOFF);
        try (var valid = new WorkerArchive(root, jar)) {
            assertTrue(valid.validatedEntryNames().contains("music/track.ogg"));
        }
        for (int size : new int[]{0, start, end, jar.length - 1}) {
            assertThrows(IOException.class, () -> new WorkerArchive(root, Arrays.copyOf(jar, size)));
        }
        jar[start + ZipEntry.CENHDR] ^= 1;
        assertThrows(IOException.class, () -> new WorkerArchive(root, jar));
    }

    @Test void saveRoundTripUsesEngineFormatAndHostCannotChooseArbitraryPaths() throws Exception {
        var profiles = new SessionProfiles(root);
        var id = plan(root).profile();
        assertEquals(0, profiles.begin(id).length);
        var current = root.resolve("first-game");
        var original = new SaveManager(current);
        original.writeSlotAsync("standalone-test", 1, Map.of("lives", 4));
        var response = new ByteArrayOutputStream();
        WorkerSaves.send(current, new DataOutputStream(response));
        var in = new DataInputStream(new ByteArrayInputStream(response.toByteArray()));
        assertEquals(SessionWire.SAVED, in.readUnsignedByte());
        var snapshot = SessionWire.readSave(in);
        profiles.commit(id, snapshot);
        assertEquals(id, profiles.list().getFirst().profile());
        var restored = root.resolve("second-game");
        WorkerSaves.restore(restored, profiles.load(id));
        assertEquals(4, new SaveManager(restored).readSlotSummary("standalone-test", 1).payload().get("lives"));
        assertThrows(IllegalArgumentException.class, () -> profiles.reset("../bad"));
        assertThrows(IOException.class, () -> profiles.commit(id, new byte[SessionWire.MAX_SAVE + 1]));
        assertArrayEquals(snapshot, profiles.load(id));
        String update = "b".repeat(64);
        profiles.carryOver(id, update);
        assertArrayEquals(snapshot, profiles.load(update));
        assertThrows(IOException.class, () -> profiles.carryOver(id, update));
        assertThrows(IOException.class, () -> profiles.carryOver(id, id));
        profiles.reset(update);
        assertArrayEquals(snapshot, profiles.load(id));
        profiles.reset(id);
        assertTrue(profiles.list().isEmpty());
    }

    @Test void optionalGameTypingIsBoundedAndDoesNotRepeatTextOrExposeSystemKeys() throws Exception {
        var typed = new SessionKeyboard(1, "Type ").append(new SessionKeyboard(2, "a few more words"));
        assertEquals(16, typed.text().length());
        var bytes = new ByteArrayOutputStream();
        typed.write(new DataOutputStream(bytes));
        var decoded = SessionKeyboard.read(new DataInputStream(new ByteArrayInputStream(bytes.toByteArray())));
        assertEquals(typed, decoded);
        assertEquals("", decoded.repeat().text());
        assertEquals(3, decoded.repeat().held());
        assertThrows(IllegalArgumentException.class, () -> new SessionKeyboard(0, "line\nbreak"));
        var bad = bytes.toByteArray();
        bad[1] |= (byte) 128;
        assertThrows(IOException.class, () -> SessionKeyboard.read(new DataInputStream(new ByteArrayInputStream(bad))));
    }

    @Test void noWorkerChosenSavePathCanEscapeTheFreshVolume() throws Exception {
        for (String name : List.of("../escaped", "/absolute", "a//b", "dir/../escaped", "a\\b", "com1.json")) {
            var bad = new ByteArrayOutputStream();
            var out = new DataOutputStream(bad);
            out.writeInt(0x53415601);
            out.writeInt(name.length());
            out.writeBytes(name);
            out.writeInt(1);
            out.writeByte(42);
            out.writeInt(0);
            assertThrows(IOException.class, () -> WorkerSaves.restore(root.resolve("worker"), bad.toByteArray()), name);
        }
        assertFalse(Files.exists(root.resolve("escaped")));
    }

    @Test void controlHintsAreClosedAndInvalidValuesFailBeforeThePicture() throws Exception {
        for (var hint : SessionWire.Controls.values()) {
            var encoded = new ByteArrayOutputStream();
            var picture = new SessionWire.Picture();
            picture.controls = hint;
            picture.rgba[0] = 19;
            picture.write(new DataOutputStream(encoded), 7);
            var result = new SessionWire.Picture();
            byte[] frame = encoded.toByteArray();
            result.read(new DataInputStream(new ByteArrayInputStream(frame)), 7);
            assertEquals(hint, result.controls);
            assertEquals(19, result.rgba[0]);
            frame[9] = (byte) 255;
            result.rgba[0] = 0;
            assertThrows(IOException.class, () -> result.read(new DataInputStream(new ByteArrayInputStream(frame)), 7));
            assertEquals(0, result.rgba[0]);
        }
    }

    @Test void oversizedAudioSaveAndOutOfOrderVideoAreRefusedWithoutPublishing() throws Exception {
        var picture = new SessionWire.Picture();
        for (int[] header : List.of(new int[]{1, 0}, new int[]{0, -1}, new int[]{0, Integer.MAX_VALUE})) {
            var encoded = new ByteArrayOutputStream();
            var out = new DataOutputStream(encoded);
            out.writeByte(SessionWire.FRAME);
            out.writeInt(header[0]);
            out.writeInt(header[1]);
            assertThrows(IOException.class, () -> picture.read(
                    new DataInputStream(new ByteArrayInputStream(encoded.toByteArray())), 0));
        }
        assertThrows(IOException.class, () -> SessionWire.readSave(new DataInputStream(
                new ByteArrayInputStream(new byte[]{127, -1, -1, -1}))));
    }
}
