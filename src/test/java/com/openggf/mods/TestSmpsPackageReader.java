package com.openggf.mods;

import com.openggf.audio.smps.PackageStockResolver;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.openggf.audio.AudioManager;
import com.openggf.audio.NativeMusicOverridePort;
import com.openggf.audio.NullAudioBackend;
import com.openggf.audio.StreamedMusicPort;
import com.openggf.audio.presentation.PresentationMode;
import com.openggf.audio.rewind.SmpsSourceDescriptor;
import com.openggf.audio.smps.DacData;
import com.openggf.audio.smps.SmpsLoader;
import com.openggf.data.Rom;
import com.openggf.game.sonic3k.audio.Sonic3kAudioProfile;
import com.openggf.game.sonic3k.audio.Sonic3kMusic;
import com.openggf.game.sonic3k.audio.smps.Sonic3kSmpsData;
import com.openggf.io.ModAssetRoot;
import com.openggf.io.ModInputLimits;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Map;
import java.util.List;
import java.util.OptionalLong;
import java.util.OptionalInt;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static com.openggf.audio.AudioTestSupport.installAudio;
import static com.openggf.mods.SmpsPackageReader.sha256;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TestSmpsPackageReader {
    static final String DIRECTORY = "audio/smps/song/";
    static final ObjectMapper JSON = new ObjectMapper();
    @TempDir Path temp;

    @Test
    void manifestV2RoundTripsAndRejectsMixedFields() throws Exception {
        var parser = new ModAudioManifestParser("fixture");
        String manifest = """
                formatVersion: 2
                tracks:
                  - id: song
                    smpsPackage: audio/smps/song/
                    gain: 1.0
                    tempoEffects: true
                sfx: []
                """;
        assertArrayEquals(utf8(manifest), parser.writeCanonical(parser.parse(utf8(manifest))));
        for (String invalid : new String[]{
                manifest.replace("Version: 2", "Version: 1"),
                manifest.replace("smps/song/", "smps/../"),
                manifest.replace("smps/song/", "smps/Song/"),
                manifest.replace("smps/song/", "smps/song"),
                manifest.replace("gain: 1.0", "assetPath: audio/file.wav\n    gain: 1.0"),
                manifest.replace("gain: 1.0", "loop: false\n    gain: 1.0")}) {
            assertThrows(ModManifestException.class, () -> parser.parse(utf8(invalid)), invalid);
        }
    }

    @Test
    void rejectsUnknownFieldsDuplicateKeysUnknownDriversAndWrongHost() throws Exception {
        byte[] bank = songBank();
        ObjectNode document = manifest(bank);
        document.put("extra", true);
        assertFailure("Unknown package field extra", document.toString(), bank, Map.of(), "s3k");
        document.remove("extra");
        assertFailure("Duplicate field", document.toString().replace("\"portable\"", "\"portable\", \"profile\": \"portable\""),
                bank, Map.of(), "s3k");
        assertFailure("requires a patch with baseGame s3k", document.toString(), bank, Map.of(), "s2");
        document.put("driver", "scd");
        assertFailure("Unknown driver scd", document.toString(), bank, Map.of(), "scd");
        for (String driver : List.of("s1", "s2")) {
            document.put("driver", driver);
            assertFailure("requires a patch with baseGame " + driver, document.toString(), bank, Map.of(), "s3k");
            assertFailure("Missing package field speedUpTempo", document.toString(), bank, Map.of(), driver);
        }
    }

    @Test
    void rejectsUnlistedFilesHashMismatchesAndOversizeBank() throws Exception {
        byte[] bank = songBank();
        var document = manifest(bank);
        assertFailure("Unexpected package entry", document.toString(), bank, Map.of("extra.bin", new byte[1]), "s3k");
        var changed = bank.clone();
        changed[16]++;
        assertFailure("track.bin: expected SHA-256", document.toString(), changed, Map.of(), "s3k");
        byte[] oversized = new byte[SmpsPackageReader.BANK_LIMIT + 1];
        assertFailure("limit", manifest(oversized).toString(), oversized, Map.of(), "s3k");
    }

    @Test
    void patchesFillsAndGlobalVoiceHolesAndAppliesDacTransformsInOrder() throws Exception {
        byte[] bank = Arrays.copyOf(songBank(), 64);
        bank[0] = 32;
        byte[] voice = new byte[25];
        voice[0] = 4;
        byte[] patched = voice.clone();
        patched[0] = 6;
        byte[] assembled = bank.clone();
        System.arraycopy(patched, 0, assembled, 32, 25);
        byte[] pcm = {0, 64, 127, (byte) 129, (byte) 254};
        byte[] adjusted = {0, 126, (byte) 130};
        var doc = manifest(bank);
        stock(doc);
        ObjectNode b = doc.withObject("/bank");
        b.put("assembledSha256", sha256(assembled)).put("localVoiceCount", 1);
        b.withArray("fills").addObject().put("offset", 32).put("length", 25).put("asset", "fm/0");
        ObjectNode global = doc.putObject("globalVoices");
        global.put("path", "voices/global.bin").put("sha256", sha256(new byte[25])).putArray("voices").add("fm/0");
        ObjectNode fm = asset(doc, "fm/0", "FM_VOICE");
        reference(fm, "global-fm", "slot", 0, voice);
        fm.withArray("transforms").addObject().put("op", "patch")
                .putArray("bytes").addObject().put("offset", 0).put("value", 6);
        fm.put("resultSha256", sha256(patched));
        ObjectNode dac = asset(doc, "dac/0", "DAC_SAMPLE");
        reference(dac, "dac", "note", 129, pcm);
        dac.withArray("transforms").addObject().put("op", "gain").put("factor", "0x1.0p1");
        dac.withArray("transforms").addObject().put("op", "trim").put("start", 1).put("end", 4);
        dac.put("resultSha256", sha256(adjusted));
        doc.withArray("dacBindings").addObject().put("asset", "dac/0").put("note", 129).put("rate", 6);
        try (var root = packed(temp, doc.toString(), bank, Map.of("voices/global.bin", new byte[25]))) {
            var result = reader(root, loc -> loc.table().equals("dac") ? pcm : voice).read("s3k");
            assertArrayEquals(patched, result.data().getVoice(0));
            assertArrayEquals(assembled, ((Sonic3kSmpsData) result.data()).getBankData());
            // Read a second view using the global table alone to verify its fill independently.
            byte[] globalBank = bank.clone();
            globalBank[0] = 0;
            b.put("sha256", sha256(globalBank)).put("assembledSha256", sha256(globalBank)).put("localVoiceCount", 0);
            b.putArray("fills");
            try (var globalRoot = packed(temp, doc.toString(), globalBank, Map.of("voices/global.bin", new byte[25]))) {
                assertArrayEquals(patched, reader(globalRoot, loc -> loc.table().equals("dac") ? pcm : voice)
                        .read("s3k").data().getVoice(0));
            }
            var mapping = result.dac().mappingForNote(129);
            var sample = result.dac().sample(mapping.sampleId());
            assertEquals(6, mapping.rate());
            assertEquals(adjusted.length, sample.length());
            for (int i = 0; i < adjusted.length; i++) assertEquals(adjusted[i], sample.byteAt(i));
            var mismatch = assertThrows(IOException.class, () -> reader(root, loc -> new byte[25]).read("s3k"));
            assertTrue(mismatch.getMessage().contains("fm/0"));
            assertTrue(mismatch.getMessage().contains("expected SHA-256"));
        }
    }

    @Test
    void invalidLaterPackageFallsBackWithoutDisablingItsOwner() throws Exception {
        byte[] bank = songBank();
        var doc = manifest(bank);
        doc.withObject("/provenance").put("containsRetailSongData", true);
        var warnings = new java.util.ArrayList<String>();
        try (var healthy = packed(temp, doc.toString(), bank, Map.of())) {
            new SmpsPackageReader(healthy, healthy.validatedEntryNames(), DIRECTORY,
                    ModInputLimits.production(), null, warnings::add).read("s3k");
            assertTrue(warnings.stream().anyMatch(warning -> warning.contains("personal use")));
        }
        ModDescriptor first = descriptor("first", doc, bank);
        doc.withObject("/bank").put("sha256", "0".repeat(64));
        ModDescriptor later = descriptor("later", doc, bank);
        var registry = new ModTrackRegistry(List.of(declaration("first"), declaration("later")));
        var effective = new EffectiveModCatalog(List.of(first, later));
        var findings = new ModRuntimeFindingStore();
        var preparer = new ModAudioPreparer(temp, ModInputLimits.production(), findings,
                owners -> fail("Package failure must not persistently disable an owner"));
        try (var session = preparer.prepare(effective, registry, ModSfxRegistry.EMPTY, 48_000, "s3k", null);
             var music = PreparedModMusic.build(effective, registry, session, 48_000)) {
            assertTrue(session.failedOwners().isEmpty());
            assertEquals("first", music.resolveSmpsOverride("s3k", 1, null).key().modId());
            assertEquals("SMPS_PACKAGE_DISABLED", findings.findingsFor("later").getFirst().code());
        }
    }

    @Test
    void unavailableRetailBaseDisablesOnlyTheTrackAndLeavesTheStockSlotUnclaimed() throws Exception {
        byte[] base = Arrays.copyOf(songBank(), SmpsPackageReader.BANK_LIMIT);
        byte[] delta = {0, 21};
        var doc = TestSmpsPackagePatchReader.patchManifest(delta, base, songBank());
        Path jar = writePackage(temp, doc.toString(), null, Map.of("track.delta", delta));
        var descriptor = descriptor("patch", jar);
        var registry = new ModTrackRegistry(List.of(declaration("patch")));
        var effective = new EffectiveModCatalog(List.of(descriptor));
        var findings = new ModRuntimeFindingStore();
        var preparer = new ModAudioPreparer(temp, ModInputLimits.production(), findings,
                owners -> fail("A missing ROM must not disable the mod"));
        try (var session = preparer.prepare(effective, registry, ModSfxRegistry.EMPTY, 48_000, "s3k", null);
             var music = PreparedModMusic.build(effective, registry, session, 48_000)) {
            assertTrue(session.failedOwners().isEmpty());
            assertNull(music.resolveSmpsOverride("s3k", 1, null));
            var finding = findings.findingsFor("patch").getFirst();
            assertEquals("SMPS_PACKAGE_DISABLED", finding.code());
            assertTrue(finding.message().contains("s3k song 42"), finding::message);
        }
    }

    private ModDescriptor descriptor(String owner, ObjectNode doc, byte[] bank) throws IOException {
        return descriptor(owner, writePackage(temp, doc.toString(), bank, Map.of()));
    }

    private ModDescriptor descriptor(String owner, Path file) throws IOException {
        try (var root = ModAssetRoot.jar(temp, file)) {
            var manifest = new ModManifest(1, owner, owner, SemanticVersion.parse("1.0.0"), List.of("Author"),
                    "Synthetic fixture", VersionRange.parse("*"), ModType.PATCH, "s3k", null,
                    List.of(), Map.of(1, "song"), Map.of(), null, OptionalInt.empty());
            return new ModDescriptor(file, manifest, root.immutableSha256(), false, List.of());
        }
    }

    private static ModAudioTrack declaration(String owner) {
        return new ModAudioTrack(new TrackKey(owner, "song"), null, false, 0,
                OptionalLong.empty(), 1, true, DIRECTORY);
    }

    @Test
    void packageUsesNativePresentationAndRewindsWithItsOwnSource() throws Exception {
        byte[] bank = songBank();
        byte[] envelope = {0, (byte) 0x80};
        ObjectNode doc = manifest(bank);
        asset(doc, "psg/0", "PSG_VOLUME").put("path", "psg/asset-001.bin").put("sha256", sha256(envelope));
        doc.withArray("envelopeBindings").addObject().put("asset", "psg/0").put("slot", 1);
        try (var root = packed(temp, doc.toString(), bank, Map.of("psg/asset-001.bin", envelope))) {
            var song = reader(root, null).read("s3k", 1.0f, false);
            short[] first = play(song);
            assertFalse(Arrays.equals(first, new short[first.length]), "Native PSG should be audible");
            assertArrayEquals(first, play(song), "Repeated offline playback must produce the same PCM");
            assertArrayEquals(new short[first.length], play(reader(root, null).read("s3k", 0.0f, false)));
        }
    }

    private static short[] play(SmpsPackageReader.Result song) {
        AudioManager audio = AudioManager.getInstance();
        audio.resetState();
        audio.setBackend(new NullAudioBackend());
        try {
            SmpsLoader loader = mock(SmpsLoader.class);
            when(loader.loadDacData()).thenReturn(new DacData(Map.of(), Map.of(), 297));
            var jingle = new Sonic3kSmpsData(songBank());
            jingle.setId(Sonic3kMusic.EXTRA_LIFE.id);
            when(loader.loadMusicWithReadiness(jingle.getId())).thenCallRealMethod();
            when(loader.loadMusic(jingle.getId())).thenReturn(jingle);
            var profile = new Sonic3kAudioProfile() {
                @Override public SmpsLoader createSmpsLoader(Rom rom) { return loader; }
            };
            installAudio(audio, profile);
            audio.setRom(new Rom());
            NativeMusicOverridePort port = mock(NativeMusicOverridePort.class);
            when(port.outputRate()).thenReturn(audio.outputSampleRate());
            when(port.nativeMusicOverride(1)).thenReturn(new NativeMusicOverridePort.Song(
                    new StreamedMusicPort.TrackRef("fixture", "song"), song.data(), song.dac()));
            audio.installStreamedMusicPort(port);
            audio.beginCaptureMode(audio.outputSampleRate(), audio.presentationFrameRate());
            audio.beginCommandTimelineFrame(1);
            audio.playMusic(1);
            audio.presentFrame(PresentationMode.FORWARD);
            audio.beginCommandTimelineFrame(2);
            audio.setSpeedMultiplier(8);
            audio.presentFrame(PresentationMode.FORWARD);
            var snapshot = audio.captureLogicalSnapshot();
            var source = snapshot.presentation().smpsLogical().sequencers().getFirst();
            assertEquals(SmpsSourceDescriptor.Kind.PACKAGE_MUSIC, source.source().kind());
            assertEquals("fixture:song", source.source().name());
            assertEquals(1, source.snapshot().speedMultiplier());
            short[] result = new short[4096];
            audio.drainCaptureFrame(result);
            audio.beginCommandTimelineFrame(3);
            audio.playMusic(jingle.getId());
            audio.presentFrame(PresentationMode.FORWARD);
            assertEquals(jingle.getId(), audio.captureLogicalSnapshot().presentation().activeMusic().musicId());
            audio.restoreMusic();
            audio.beginCommandTimelineFrame(4);
            audio.presentFrame(PresentationMode.FORWARD);
            assertEquals(source.source(), audio.captureLogicalSnapshot().presentation().smpsLogical()
                    .sequencers().getFirst().source());
            audio.restoreLogicalSnapshot(snapshot);
            assertEquals(source.source(), audio.captureLogicalSnapshot().presentation().smpsLogical()
                    .sequencers().getFirst().source());
            return result;
        } finally {
            audio.endCaptureMode();
            audio.resetState();
        }
    }

    private void assertFailure(String reason, String document, byte[] bank, Map<String, byte[]> entries, String game)
            throws Exception {
        try (var root = packed(temp, document, bank, entries)) {
            var error = assertThrows(IOException.class, () -> reader(root, null).read(game));
            assertTrue(error.getMessage().contains(reason), error::getMessage);
        }
    }

    @Test
    void aSceneSongIsReadFromMemoryForWhicheverDriverItNames() throws Exception {
        byte[] bank = songBank();
        var files = new java.util.HashMap<>(Map.of("manifest.json", utf8(manifest(bank).toString()), "track.bin", bank));
        var song = SceneSmpsSong.read(files);
        assertEquals("s3k", song.driver());
        assertArrayEquals(bank, ((Sonic3kSmpsData) song.data()).getBankData());
        files.put("extra.bin", new byte[1]);
        assertTrue(assertThrows(IOException.class, () -> SceneSmpsSong.read(files)).getMessage().contains("extra.bin"));
        assertThrows(IOException.class, () -> SceneSmpsSong.read(Map.of()));
        // A scene has no ROM to complete a song with, so a reference to one is refused.
        var document = manifest(bank);
        stock(document);
        ObjectNode dac = asset(document, "dac/0", "DAC_SAMPLE");
        reference(dac, "dac", "note", 129, new byte[] {1});
        assertThrows(IOException.class, () -> SceneSmpsSong.read(
                Map.of("manifest.json", utf8(document.toString()), "track.bin", bank)));
    }

    /** Opened from the title menu, a scene has no running game: its song still plays, at its own volume. */
    @Test
    void aSceneSongPlaysWithoutARunningGame() throws Exception {
        var audio = com.openggf.audio.AudioManager.getInstance();
        audio.resetState();
        audio.setBackend(new com.openggf.audio.NullAudioBackend());
        // One FM voice that holds a plain sine.
        byte[] bank = songBank(), voices = new byte[25];
        voices[0] = 7;
        for (int i = 1; i < 5; i++) voices[i] = 1;
        for (int i = 5; i < 9; i++) voices[i] = 31;
        for (int i = 17; i < 21; i++) voices[i] = 15;
        java.util.Arrays.fill(voices, 21, 25, (byte) 0x90);
        bank = java.util.Arrays.copyOf(bank, 27);
        // DAC, then FM1: voice 0, a note for eight frames, and round again.
        bank[2] = 2;
        bank[3] = 0;
        System.arraycopy(new byte[] {20, 0, 0, 0}, 0, bank, 10, 4);
        System.arraycopy(new byte[] {(byte) 0xf2, 0, 0, 0, 0, 0, (byte) 0xef, 0, (byte) 0xb1, 8, (byte) 0xf6, 22, 0}, 0, bank, 14, 13);
        bank[6] = 14;
        var document = manifest(bank);
        document.withObject("/bank").putArray("relocations");
        document.withObject("/bank").put("relocationsComplete", false);
        document.putObject("globalVoices").put("path", "voices/global.bin").put("sha256", sha256(voices)).putArray("voices").add("fm/0");
        asset(document, "fm/0", "FM_VOICE").put("path", "voices/global.bin").put("sha256", sha256(voices));
        var files = Map.of("manifest.json", utf8(document.toString()), "track.bin", bank, "voices/global.bin", voices);
        var host = new com.openggf.mods.scene.host.ModSceneHost();
        com.openggf.mods.scene.SceneAudio[] scene = new com.openggf.mods.scene.SceneAudio[1];
        var factory = com.openggf.mods.code.ModContextTestAccess.ownedScene("songs", () -> new com.openggf.mods.scene.ModScene() {
            @Override public void enter(com.openggf.mods.scene.SceneContext ctx) { scene[0] = ctx.audio(); }
            @Override public void update(com.openggf.mods.scene.SceneContext ctx) { }
            @Override public void draw(com.openggf.mods.scene.SceneContext ctx, com.openggf.mods.scene.SceneCanvas canvas) { }
        }, new com.openggf.mods.code.ModFaultBoundary(Map.of(), new ModRuntimeFindingStore(),
                owners -> new ModStateSaveResult.Saved(), owners -> { }));
        audio.beginCaptureMode(48000, 60);
        try {
            host.open(factory, new com.openggf.mods.scene.host.SceneServices(audio, null, null, null, () -> { }, () -> { }), 320, 224);
            assertThrows(IllegalArgumentException.class, () -> scene[0].playMusic(Map.of("track.bin", new byte[8])));
            assertTrue(scene[0].playMusic(files));
            double full = loudness(audio, 30);
            assertTrue(full > 200, "heard at " + full);
            scene[0].setMusicVolumePercent(0);
            loudness(audio, 2);
            assertEquals(0, loudness(audio, 10), 0.5);
            scene[0].setMusicVolumePercent(100);
            loudness(audio, 2);
            assertEquals(full, loudness(audio, 30), full / 5);
            // Songs a scene has left behind are let go, however many it plays.
            for (int i = 0; i < 5; i++) assertTrue(scene[0].playMusic(files));
            assertEquals(full, loudness(audio, 30), full / 5);
            host.close();
            loudness(audio, 2);
            assertEquals(0, loudness(audio, 10), 0.5, "the song ends with its scene");
        } finally {
            host.cleanup();
            audio.endCaptureMode();
            audio.resetState();
        }
    }

    private static double loudness(com.openggf.audio.AudioManager audio, int frames) {
        double sum = 0;
        short[] pcm = new short[1600];
        for (int i = 0; i < frames; i++) {
            audio.presentFrame(PresentationMode.FORWARD);
            audio.drainCaptureFrame(pcm);
            for (short value : pcm) sum += value * (double) value;
        }
        return Math.sqrt(sum / frames / 1600);
    }

    static byte[] songBank() {
        return new byte[]{0, 0, 1, 1, 1, 0, 0, 0, 0, 0, 16, 0, 0, 0, 0, 1,
                (byte) 0xa5, 8, (byte) 0xf6, 16, 0};
    }

    static ObjectNode manifest(byte[] bank) throws IOException {
        return (ObjectNode) JSON.readTree("""
                {
                  "schemaVersion": 4, "profile": "portable", "driver": "s3k",
                  "package": {"id":"song", "name":"Song", "version":"1.0.0",
                              "authors":[], "license":null, "rights":null},
                  "generator":{"tool":"Test", "version":"1", "openggfAudio":"test"},
                  "provenance":{"containsRomDerivedData":false,"containsRetailSongData":false,
                                "derivedFromRetailSong":null,"warnings":[]},
                  "requires":{"stockAssets":false,"games":[]},
                  "driverOptions":{},
                  "bank":{"form":"embedded","path":"track.bin","sha256":"%s","assembledSha256":"%s",
                          "base":0,"headerOffset":0,"localVoiceCount":0,"previewFrames":30,
                          "relocations":[0,6,10,19],"relocationsComplete":true,"fills":[]},
                  "assets":[],"envelopeBindings":[],"dacBindings":[],"globalVoices":null,"source":null
                }
                """.formatted(sha256(bank), sha256(bank)));
    }

    static ObjectNode asset(ObjectNode doc, String key, String kind) {
        ObjectNode asset = doc.withArray("assets").addObject().put("key", key).put("kind", kind)
                .put("id", key).put("name", key);
        asset.putObject("origin").put("type", "original");
        return asset;
    }

    static void reference(ObjectNode asset, String table, String field, int index, byte[] payload) {
        asset.withObject("/origin").put("type", "stock");
        asset.putObject("ref").put("game", "s3k").put("table", table).put("sha256", sha256(payload))
                .put(field, index);
        asset.putArray("transforms");
    }

    static void stock(ObjectNode doc) {
        doc.withObject("/requires").put("stockAssets", true).putArray("games").add("s3k");
    }

    private static byte[] utf8(String value) {
        return value.getBytes(StandardCharsets.UTF_8);
    }

    static com.openggf.io.PackedModAssetRoot packed(Path temp, String document, byte[] bank, Map<String, byte[]> entries)
            throws IOException {
        return ModAssetRoot.jar(temp, writePackage(temp, document, bank, entries));
    }

    private static Path writePackage(Path temp, String document, byte[] bank, Map<String, byte[]> entries)
            throws IOException {
        Path file = Files.createTempFile(temp, "package-", ".jar");
        try (var zip = new ZipOutputStream(Files.newOutputStream(file))) {
            write(zip, "manifest.json", utf8(document));
            if (bank != null) write(zip, "track.bin", bank);
            for (var entry : entries.entrySet()) write(zip, entry.getKey(), entry.getValue());
        }
        return file;
    }

    private static void write(ZipOutputStream zip, String path, byte[] bytes) throws IOException {
        zip.putNextEntry(new ZipEntry(DIRECTORY + path));
        zip.write(bytes);
        zip.closeEntry();
    }

    static SmpsPackageReader reader(com.openggf.io.PackedModAssetRoot root, PackageStockResolver resolver)
            throws IOException {
        return new SmpsPackageReader(root, root.validatedEntryNames(), DIRECTORY, ModInputLimits.production(),
                resolver, warning -> {});
    }
}
