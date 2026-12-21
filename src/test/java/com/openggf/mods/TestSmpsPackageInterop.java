package com.openggf.mods;

import com.openggf.SessionExternalContentView;
import com.openggf.audio.AudioManager;
import com.openggf.audio.GameAudioProfile;
import com.openggf.audio.NativeMusicOverridePort;
import com.openggf.audio.NullAudioBackend;
import com.openggf.audio.StreamedMusicPort;
import com.openggf.audio.presentation.PresentationMode;
import com.openggf.audio.rewind.AudioKeyframeStore;
import com.openggf.audio.rewind.SmpsSourceDescriptor;
import com.openggf.audio.smps.DacData;
import com.openggf.audio.smps.SmpsLoader;
import com.openggf.audio.smps.SmpsMusicParameters;
import com.openggf.data.Rom;
import com.openggf.data.RomByteReader;
import com.openggf.data.RomHeaderName;
import com.openggf.data.RomIdentity;
import com.openggf.game.sonic1.audio.Sonic1AudioProfile;
import com.openggf.game.sonic2.audio.Sonic2AudioProfile;
import com.openggf.game.sonic2.audio.Sonic2Music;
import com.openggf.game.sonic3k.audio.Sonic3kAudioProfile;
import com.openggf.game.sonic3k.audio.Sonic3kAudioResourceProfile;
import com.openggf.game.sonic3k.audio.Sonic3kMusic;
import com.openggf.game.sonic3k.audio.Sonic3kSmpsConstants;
import com.openggf.io.ModAssetRoot;
import com.openggf.io.ModInputLimits;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.OptionalLong;
import java.util.Properties;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static com.openggf.audio.AudioTestSupport.installAudio;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TestSmpsPackageInterop {
    @TempDir Path temp;

    @ParameterizedTest
    @CsvSource({"s1,native-controls,301", "s2,native-controls,295", "s3k,dac-percussion,297"})
    void openSmpsDeckExportPlaysDeterministicallyThroughNativePresentation(
            String game, String example, int dacCycles) throws Exception {
        var song = load(game, example, true);
        assertEquals(dacCycles, song.dac().baseCycles());
        short[] pcm = render(game, song, true);
        assertFalse(Arrays.equals(new short[pcm.length], pcm), "The package must produce audible PCM");
        assertArrayEquals(pcm, render(game, song, true));

        if (!game.equals("s3k")) {
            var unaffected = load(game, example, false);
            assertArrayEquals(render(game, unaffected, false), render(game, unaffected, true));
        }
    }

    private PreparedSmpsTrack load(String game, String example, boolean tempoEffects) throws Exception {
        String directory = TestSmpsPackageReader.DIRECTORY;
        byte[] yaml = """
                formatVersion: 2
                tracks:
                  - id: song
                    smpsPackage: %s
                    gain: 1.0
                    tempoEffects: %s
                sfx: []
                """.formatted(directory, tempoEffects).getBytes(StandardCharsets.UTF_8);
        Path jar = Files.createTempFile(temp, "interop-", ".jar");
        try (var zip = new ZipOutputStream(Files.newOutputStream(jar))) {
            write(zip, "audio/audio-manifest.yaml", yaml);
            writeExport(zip, directory, game, example);
        }
        try (var root = ModAssetRoot.jar(temp, jar)) {
            var declarations = new ModAudioManifestParser("fixture").parse(
                    root.readBounded("audio/audio-manifest.yaml", 4096));
            var manifest = new ModManifest(1, "fixture", "Fixture", SemanticVersion.parse("1.0.0"),
                    List.of("Author"), "Interop fixture", VersionRange.parse("*"), ModType.PATCH, game, null,
                    List.of(), Map.of(0x81, "song"), Map.of(), null, OptionalInt.empty());
            var descriptor = new ModDescriptor(jar, manifest, root.immutableSha256(), false, List.of());
            var catalog = new EffectiveModCatalog(List.of(descriptor));
            var registry = new ModTrackRegistry(declarations.tracks());
            var findings = new ModRuntimeFindingStore();
            var preparer = new ModAudioPreparer(temp, ModInputLimits.production(), findings,
                    owners -> fail("The package must not disable its owner"));
            try (var session = preparer.prepare(catalog, registry, ModSfxRegistry.EMPTY, 48_000, game, null);
                 var music = PreparedModMusic.build(catalog, registry, session, 48_000)) {
                var song = music.resolveSmpsOverride(game, 0x81);
                assertNotNull(song, () -> findings.findingsFor("fixture").toString());
                return song;
            }
        }
    }

    @Test
    void characterSongSurvivesTheS2MailboxButDoesNotReplaceTheNextNativeRequest() throws Exception {
        Path jar = temp.resolve("characters.jar");
        try (var zip = new ZipOutputStream(Files.newOutputStream(jar))) {
            write(zip, "audio/audio-manifest.yaml", """
                    formatVersion: 2
                    tracks:
                      - id: opening
                        smpsPackage: audio/smps/opening/
                        forRom: S2
                        titleFor: [lead, buddy]
                        gain: 1.0
                        tempoEffects: false
                      - id: other
                        smpsPackage: audio/smps/other/
                        forRom: S1
                        titleFor: [lead, buddy]
                        gain: 1.0
                        tempoEffects: false
                    """.getBytes(StandardCharsets.UTF_8));
            writeExport(zip, "audio/smps/opening/", "s2", "native-controls");
            writeExport(zip, "audio/smps/other/", "s1", "native-controls");
        }
        var manifest = new ModManifest(1, "fixture", "Fixture", SemanticVersion.parse("1.0.0"),
                List.of("Author"), "Two cartridges", VersionRange.parse("*"), ModType.PATCH, "any",
                "example.Characters", List.of(), Map.of(), Map.of(), null, OptionalInt.empty());
        var limits = ModInputLimits.production();
        try (var root = ModAssetRoot.jar(temp, jar)) {
            var descriptor = new ModDescriptor(jar, manifest, root.immutableSha256(), true, List.of());
            var validated = new ModCatalogValidator(temp, limits, (game, id) -> false).validate(List.of(descriptor));
            var entry = (ModDescriptor) validated.entries().getFirst();
            assertEquals(List.of(), entry.findings());
            var catalog = new EffectiveModCatalog(List.of(entry));
            var preparer = new ModAudioPreparer(temp, limits, new ModRuntimeFindingStore(),
                    owners -> fail("A missing package must retain the mascot"));
            try (var session = preparer.prepare(catalog, validated.registry(), ModSfxRegistry.EMPTY, 48_000, "s2", null);
                 var view = SessionExternalContentView.fromPreparedMusic(
                         PreparedModMusic.build(catalog, validated.registry(), session, 48_000), "s2")) {
                var key = new TrackKey("fixture", "opening");
                assertEquals(Set.of(key), session.smpsTracks().keySet());
                var port = view.streamedMusicPort();
                assertNull(NativeMusicOverridePort.find(port, Sonic2Music.TITLE.id));
                var ref = new StreamedMusicPort.TrackRef("fixture", "opening");
                var song = NativeMusicOverridePort.find(port, ref);
                assertNotNull(song);
                var audio = AudioManager.getInstance();
                audio.resetState();
                audio.setBackend(new NullAudioBackend());
                try {
                    var loader = mock(SmpsLoader.class, CALLS_REAL_METHODS);
                    when(loader.loadDacData()).thenReturn(song.dac());
                    when(loader.loadMusic(Sonic2Music.TITLE.id)).thenReturn(song.data());
                    installAudio(audio, new Sonic2AudioProfile() {
                        @Override public SmpsLoader createSmpsLoader(Rom rom) { return loader; }
                    });
                    audio.setRom(new Rom());
                    audio.installStreamedMusicPort(port);
                    audio.beginCaptureMode(audio.outputSampleRate(), audio.presentationFrameRate());
                    assertEquals(ref, audio.characterSong("fixture:lead", false));
                    assertEquals(ref, audio.characterSong("fixture:buddy", false));
                    assertNull(audio.characterSong("other:lead", false));
                    assertNull(audio.characterSong("fixture:lead", true));
                    var history = new AudioKeyframeStore();
                    history.capture(0, audio);
                    assertTitlePlayback(audio, 1, audio.characterSong("fixture:lead", false),
                            SmpsSourceDescriptor.Kind.PACKAGE_MUSIC);
                    assertTitlePlayback(audio, 5, null, SmpsSourceDescriptor.Kind.BASE_MUSIC);
                    assertTitlePlayback(audio, 9, new StreamedMusicPort.TrackRef("fixture", "other"),
                            SmpsSourceDescriptor.Kind.BASE_MUSIC);
                    assertEquals(1, history.replayToLogicalState(audio, 4));
                    assertCurrentTitle(audio, SmpsSourceDescriptor.Kind.PACKAGE_MUSIC);
                    assertEquals(2, history.replayToLogicalState(audio, 8));
                    assertCurrentTitle(audio, SmpsSourceDescriptor.Kind.BASE_MUSIC);
                } finally {
                    audio.endCaptureMode();
                    audio.resetState();
                }
            }
        }
    }

    @Test
    void lockedOnTitleFollowsTheActiveMusicTableWithoutSwitchingSoundTestOrOverrides() throws Exception {
        int title = Sonic3kMusic.TITLE.id;
        int s3Title = Sonic3kAudioResourceProfile.SONIC_3.musicId(title);
        var manifest = new ModManifest(1, "fixture", "Fixture", SemanticVersion.parse("1.0.0"),
                List.of("Author"), "Two soundtracks", VersionRange.parse("*"), ModType.PATCH, "s3k", null,
                List.of(), Map.of(title, "roll", title + 1, "sweep"), Map.of(), null, OptionalInt.empty());
        var registry = new ModTrackRegistry(List.of(
                titleTrack("sweep", RomIdentity.S3K), titleTrack("roll", RomIdentity.S3),
                titleTrack("other", RomIdentity.SK)));
        Path jar = temp.resolve("titles.jar");
        try (var zip = new ZipOutputStream(Files.newOutputStream(jar))) {
            for (var track : registry.tracks()) writeExport(zip, track.smpsPackage(), "s3k", "dac-percussion");
        }

        // Header-only image. These portable test scores contain no cartridge instruments.
        int split = Sonic3kSmpsConstants.S3_ROM_OFFSET_IN_COMBINED;
        byte[] image = new byte[split * 2];
        var headers = Map.of(0, "SONIC & KNUCKLES", split, "SONIC THE HEDGEHOG 3");
        headers.forEach((base, name) -> System.arraycopy(name.getBytes(StandardCharsets.US_ASCII), 0,
                image, base + RomHeaderName.DOMESTIC_NAME_OFFSET, name.length()));
        try (var root = ModAssetRoot.jar(temp, jar);
             var rom = Rom.fromReader(RomByteReader.fromBytes(image), "locked-on fixture")) {
            var descriptor = new ModDescriptor(jar, manifest, root.immutableSha256(), false, List.of());
            var catalog = new EffectiveModCatalog(List.of(descriptor));
            var preparer = new ModAudioPreparer(temp, ModInputLimits.production(), new ModRuntimeFindingStore(),
                    owners -> fail("Both title packages should be valid"));
            try (var session = preparer.prepare(catalog, registry, ModSfxRegistry.EMPTY, 48_000, "s3k", rom);
                 var view = SessionExternalContentView.fromPreparedMusic(
                         PreparedModMusic.build(catalog, registry, session, 48_000), "s3k")) {
                assertEquals(Set.of(new TrackKey("fixture", "sweep"), new TrackKey("fixture", "roll")),
                        session.smpsTracks().keySet());
                var loader = mock(SmpsLoader.class, CALLS_REAL_METHODS);
                when(loader.loadDacData()).thenReturn(new DacData(Map.of(), Map.of(), 297));
                var sweep = new StreamedMusicPort.TrackRef("fixture", "sweep");
                var roll = new StreamedMusicPort.TrackRef("fixture", "roll");
                var audio = AudioManager.getInstance();
                audio.resetState();
                audio.setBackend(new NullAudioBackend());
                try {
                    installAudio(audio, new Sonic3kAudioProfile() {
                        @Override public SmpsLoader createSmpsLoader(Rom source) { return loader; }
                    });
                    audio.setRom(rom);
                    var port = view.streamedMusicPort();
                    audio.installStreamedMusicPort(port);
                    assertEquals(sweep, audio.characterSong("fixture:lead", false), "Neither table available");
                    when(loader.findMusicOffset(s3Title)).thenReturn(split + 100);
                    when(loader.findMusicOffset(title)).thenReturn(100);
                    assertEquals(sweep, audio.characterSong("fixture:lead", false));
                    when(loader.findMusicOffset(title)).thenReturn(split + 100);
                    assertEquals(roll, audio.characterSong("fixture:lead", false));
                    assertEquals(sweep, audio.characterSong("fixture:lead", true));
                    assertNull(NativeMusicOverridePort.find(port, title), "S3 cannot override locked-on requests");
                    assertEquals(roll, NativeMusicOverridePort.find(port, title, roll).track());
                    assertEquals(sweep, NativeMusicOverridePort.find(port, title + 1, roll).track());
                } finally {
                    audio.resetState();
                }
            }
        }
    }

    private static ModAudioTrack titleTrack(String id, RomIdentity cartridge) {
        return new ModAudioTrack(new TrackKey("fixture", id), null, false, 0, OptionalLong.empty(),
                1.0f, false, "audio/smps/" + id + "/", cartridge, List.of("lead"), List.of("lead"));
    }

    private static void assertTitlePlayback(AudioManager audio, int frame, StreamedMusicPort.TrackRef selection,
                                            SmpsSourceDescriptor.Kind kind) {
        for (int i = 0; i < 4; i++) {
            audio.beginCommandTimelineFrame(frame + i);
            if (i == 0) {
                if (selection == null) audio.playMusic(Sonic2Music.TITLE.id);
                else audio.playMusic(Sonic2Music.TITLE.id, selection);
            }
            audio.presentFrame(PresentationMode.FORWARD);
            audio.drainCaptureFrame(new short[4096]);
        }
        assertCurrentTitle(audio, kind);
    }

    private static void assertCurrentTitle(AudioManager audio, SmpsSourceDescriptor.Kind kind) {
        var song = audio.captureLogicalSnapshot().presentation().smpsLogical().sequencers().getFirst().source();
        assertEquals(kind, song.kind());
        assertEquals(Sonic2Music.TITLE.id, song.id());
        if (kind == SmpsSourceDescriptor.Kind.PACKAGE_MUSIC) assertEquals("fixture:opening", song.name());
    }

    private void writeExport(ZipOutputStream zip, String directory, String game, String example) throws Exception {
        Path fixture = Path.of(getClass().getResource("/mods/smps-package-interop/" + game + "-" + example).toURI());
        byte[] manifestBytes = Files.readAllBytes(fixture.resolve("manifest.json"));
        var metadata = TestSmpsPackageReader.JSON.readTree(manifestBytes);
        assertFalse(metadata.path("provenance").path("containsRomDerivedData").booleanValue());
        assertFalse(metadata.path("provenance").path("containsRetailSongData").booleanValue());
        var binaryEntries = new Properties();
        try (var encoded = Files.newInputStream(fixture.resolve("binary-assets.properties"))) {
            binaryEntries.load(encoded);
        }
        write(zip, directory + "manifest.json", manifestBytes);
        for (String name : binaryEntries.stringPropertyNames().stream().sorted().toList()) {
            write(zip, directory + name, Base64.getDecoder().decode(binaryEntries.getProperty(name)));
        }
    }

    private static void write(ZipOutputStream zip, String name, byte[] bytes) throws IOException {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(bytes);
        zip.closeEntry();
    }

    private static short[] render(String game, PreparedSmpsTrack song, boolean speedShoes) {
        AudioManager audio = AudioManager.getInstance();
        audio.resetState();
        audio.setBackend(new NullAudioBackend());
        try {
            SmpsLoader loader = mock(SmpsLoader.class);
            when(loader.loadDacData()).thenReturn(new DacData(Map.of(), Map.of(), song.dac().baseCycles()));
            GameAudioProfile profile = switch (game) {
                case "s1" -> new Sonic1AudioProfile() {
                    @Override public SmpsLoader createSmpsLoader(Rom rom) { return loader; }
                };
                case "s2" -> new Sonic2AudioProfile() {
                    @Override public SmpsLoader createSmpsLoader(Rom rom) { return loader; }
                };
                case "s3k" -> new Sonic3kAudioProfile() {
                    @Override public SmpsLoader createSmpsLoader(Rom rom) { return loader; }
                };
                default -> throw new IllegalArgumentException(game);
            };
            installAudio(audio, profile);
            audio.setRom(new Rom());
            var port = mock(NativeMusicOverridePort.class);
            when(port.outputRate()).thenReturn(audio.outputSampleRate());
            when(port.nativeMusicOverride(0x81)).thenReturn(new NativeMusicOverridePort.Song(
                    new StreamedMusicPort.TrackRef("fixture", "song"), song.data(), song.dac()));
            audio.installStreamedMusicPort(port);
            audio.beginCaptureMode(audio.outputSampleRate(), audio.presentationFrameRate());
            short[] pcm = new short[4096 * 32];
            short[] frame = new short[4096];
            for (int i = 0; i < 32; i++) {
                audio.beginCommandTimelineFrame(i + 1);
                if (i == 0 && speedShoes) audio.setSpeedShoes(true);
                if (i == 1) audio.playMusic(0x81);
                if (i == 8) audio.setSpeedShoes(false);
                if (i == 16 && speedShoes) audio.setSpeedShoes(true);
                audio.presentFrame(PresentationMode.FORWARD);
                Arrays.fill(frame, (short) 0);
                audio.drainCaptureFrame(frame);
                System.arraycopy(frame, 0, pcm, i * frame.length, frame.length);
                if (i == 1 || i == 8 || i == 16) {
                    var source = audio.captureLogicalSnapshot().presentation().smpsLogical().sequencers().getFirst();
                    assertEquals(SmpsSourceDescriptor.Kind.PACKAGE_MUSIC, source.source().kind());
                    if (!game.equals("s3k")) {
                        boolean enabled = speedShoes && i != 8 && SmpsMusicParameters.of(song.data()).tempoEffects();
                        assertEquals(enabled ? 48 : song.data().getTempo(), source.snapshot().tempoWeight());
                    }
                }
            }
            return pcm;
        } finally {
            audio.endCaptureMode();
            audio.resetState();
        }
    }
}
