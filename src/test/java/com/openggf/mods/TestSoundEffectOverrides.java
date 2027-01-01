package com.openggf.mods;

import com.openggf.SessionExternalContentView;
import com.openggf.audio.GameSound;
import com.openggf.audio.AudioManager;
import com.openggf.audio.NullAudioBackend;
import com.openggf.audio.rewind.AudioCommand;
import com.openggf.game.GameId;
import com.openggf.game.GameModuleRegistry;
import com.openggf.audio.StreamedMusicPort.SfxRef;
import com.openggf.io.ModAssetRoot;
import com.openggf.io.ModInputLimits;
import com.openggf.mods.code.ModContextTestAccess;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;

import static org.junit.jupiter.api.Assertions.*;

@org.junit.jupiter.api.parallel.Isolated
class TestSoundEffectOverrides {
    @TempDir Path root;
    private final ModRuntimeFindingStore findings = new ModRuntimeFindingStore();

    @ParameterizedTest
    @ValueSource(strings = {"s1", "s2", "s3k", "scd"})
    void stockPatchReplacesNamedPrimaryAndSecondaryCuesOnlyOnItsHost(String game) throws Exception {
        pack("tester", game, "jump: click, ring: click, hurt: click", pulse(4000));
        var catalog = validated();
        try (var view = SessionExternalContentView.fromPreparedMusic(prepare(catalog), game)) {
            var port = view.streamedMusicPort();
            var expected = new SfxRef("tester", "click");
            assertEquals(expected, port.stockSfx(GameSound.JUMP).orElseThrow());
            assertEquals(expected, port.stockSfx(GameSound.RING).orElseThrow());
            assertEquals(expected, port.stockSfx(GameSound.RING_LEFT).orElseThrow());
            assertEquals(expected, port.stockSfx(GameSound.RING_RIGHT).orElseThrow());
            assertTrue(port.stockSfx(GameSound.SKID).isEmpty());
            assertFalse(port.hasStockOverride(1));
            try (var voice = port.openSfx(expected)) {
                short[] actual = new short[2];
                voice.mixInto(actual, 1);
                assertArrayEquals(new short[] {2000, 2000}, actual);
            }
        }
        // Exercise each host's actual sound map, including CD's shared hurt/spike operand.
        var profile = GameModuleRegistry.createStockModule(GameId.fromCode(game)).getAudioProfile();
        var audio = AudioManager.getInstance();
        audio.resetState();
        audio.setBackend(new NullAudioBackend());
        try {
            audio.setSoundMap(profile.getSoundMap());
            var view = SessionExternalContentView.fromPreparedMusic(prepare(catalog, audio.outputSampleRate()), game);
            audio.installStreamedMusicPort(view.streamedMusicPort());
            audio.beginCommandTimelineFrame(1);
            audio.playSfx(GameSound.HURT_SPIKE);
            audio.playSfx(GameSound.JUMP);
            audio.playSecondarySfx(GameSound.RING);
            audio.playSfx(GameSound.HURT);
            var commands = audio.commandTimeline().entries().stream().map(entry -> entry.command())
                    .filter(AudioCommand.PlayNamespacedSfx.class::isInstance).toList();
            var click = new AudioCommand.PlayNamespacedSfx(new SfxRef("tester", "click"));
            assertEquals(List.of(click, click, click), commands);
        } finally {
            audio.resetState();
        }
        String other = "s1".equals(game) ? "scd" : "s1";
        try (var view = SessionExternalContentView.fromPreparedMusic(prepare(catalog), other)) {
            assertTrue(view.streamedMusicPort().stockSfx(GameSound.JUMP).isEmpty());
        }
    }

    @Test
    void reportsConflictsAndKeepsTheLastHealthyBindingWhenOneFailsToDecode() throws Exception {
        pack("one", "scd", "jump: click, ring: click", pulse(1000));
        pack("two", "scd", "jump: click", pulse(2000));
        pack("zzz", "scd", "jump: click", new byte[] {0, 1, 2});
        var catalog = validated();
        for (var entry : catalog.entries()) {
            assertTrue(entry.findings().stream().anyMatch(f -> f.code().equals("SFX_OVERRIDE_CONFLICT")));
        }
        try (var view = SessionExternalContentView.fromPreparedMusic(prepare(catalog), "scd")) {
            var port = view.streamedMusicPort();
            assertEquals(new SfxRef("two", "click"), port.stockSfx(GameSound.JUMP).orElseThrow());
            assertEquals(new SfxRef("one", "click"), port.stockSfx(GameSound.RING).orElseThrow());
            assertFalse(port.hasSfx(new SfxRef("zzz", "click")));
            var report = view.musicResolver().overrideReport();
            var effective = new EffectiveModCatalog(catalog.entries().stream().map(ModDescriptor.class::cast).toList());
            var reporter = new ModCompatibilityReporter(new ModCatalog(catalog.entries(), effective));
            var diagnostics = reporter.audioOverrides(report, "scd");
            assertEquals(1, diagnostics.size());
            assertEquals("MOD_SFX_OVERLAP", diagnostics.getFirst().code());
            assertEquals(List.of("one", "two"), diagnostics.getFirst().participants());
            assertTrue(reporter.audioOverrides(report, "s2").isEmpty());
            var overlaps = report.effects();
            assertEquals(1, overlaps.size());
            assertEquals("jump", overlaps.getFirst().cue());
            assertEquals(List.of("one", "two"), overlaps.getFirst().sources().stream().map(SfxKey::modId).toList());
            assertEquals("AUDIO_PREPARATION_FAILED", findings.findingsFor("zzz").getFirst().code());
        }
    }

    @Test
    void rejectsMissingOrForeignEffectsUnknownTargetsAndInvalidScopes() throws Exception {
        pack("undeclared", "s1", "ring: absent", pulse(1000));
        assertEquals("SFX_OVERRIDE_TARGET_MISSING", validated().entries().getFirst().findings().getFirst().code());
        var parser = new ModManifestParser();
        for (String invalid : List.of("jump: other:click", "jump: ../clip", "22: click", "RING: click",
                "ring-left: click", "jump: click, jump: click", "act-1/jump: click", "sprite/spike/hit: click")) {
            assertThrows(ModManifestException.class, () -> parser.parse(manifest("mine", "s2", invalid)), invalid);
        }
        assertThrows(ModManifestException.class, () -> parser.parse(manifest("mine", "any", "jump: click")));
    }

    @Test
    void registrationReferenceIsAlwaysLocalToItsDeclaringMod() {
        var context = ModContextTestAccess.openContext("mine", "s1", ModAssetRoot.forTests("mine"));
        assertEquals(new SfxRef("mine", "effects/hit"), context.soundEffect("effects/hit"));
        assertThrows(IllegalArgumentException.class, () -> context.soundEffect("foreign:hit"));
        assertThrows(IllegalArgumentException.class, () -> context.soundEffect("../hit"));
    }

    private ModCatalogValidator.ValidationResult validated() {
        var entries = new DefaultModRepositoryScanner().scan(root);
        for (var entry : entries) assertInstanceOf(ModDescriptor.class, entry, () -> entry.findings().toString());
        return new ModCatalogValidator(root, ModInputLimits.production(), (game, id) -> false).validate(entries);
    }

    private PreparedModMusic prepare(ModCatalogValidator.ValidationResult catalog) {
        return prepare(catalog, 8000);
    }

    private PreparedModMusic prepare(ModCatalogValidator.ValidationResult catalog, int rate) {
        var descriptors = catalog.entries().stream().map(ModDescriptor.class::cast).toList();
        for (var descriptor : descriptors) assertFalse(descriptor.hasErrors(), () -> descriptor.findings().toString());
        var effective = new EffectiveModCatalog(descriptors);
        var preparer = new ModAudioPreparer(root, ModInputLimits.production(), findings, failed -> new ModStateSaveResult.Saved());
        var session = preparer.prepare(effective, catalog.registry(), catalog.sfxRegistry(), rate);
        return PreparedModMusic.build(effective, catalog.registry(), catalog.sfxRegistry(), session, rate, null);
    }

    private static byte[] manifest(String owner, String game, String bindings) {
        return """
                formatVersion: 1
                id: %s
                name: Clicks
                version: 1.0.0
                authors: [Tester]
                description: Test one-shots
                engineApiRange: "0.9.0"
                type: patch
                baseGame: %s
                dependencies: []
                audioOverrides: {}
                artOverrides: {}
                sfxOverrides: {%s}
                """.formatted(owner, game, bindings).getBytes(StandardCharsets.UTF_8);
    }

    private void pack(String owner, String game, String bindings, byte[] clip) throws Exception {
        try (var jar = new JarOutputStream(Files.newOutputStream(root.resolve(owner + ".jar")))) {
            jar.putNextEntry(new JarEntry("META-INF/openggf-mod.yaml"));
            jar.write(manifest(owner, game, bindings));
            jar.putNextEntry(new JarEntry("audio/audio-manifest.yaml"));
            jar.write("""
                    formatVersion: 1
                    tracks: []
                    sfx:
                      - id: click
                        assetPath: audio/click.wav
                        gain: 0.5
                    """.getBytes(StandardCharsets.UTF_8));
            jar.putNextEntry(new JarEntry("audio/click.wav"));
            jar.write(clip);
        }
    }

    private static byte[] pulse(int sample) {
        return ByteBuffer.allocate(48).order(ByteOrder.LITTLE_ENDIAN)
                .putInt(0x46464952).putInt(40).putInt(0x45564157)
                .putInt(0x20746d66).putInt(16).putShort((short) 1).putShort((short) 1)
                .putInt(8000).putInt(16000).putShort((short) 2).putShort((short) 16)
                .putInt(0x61746164).putInt(4).putShort((short) sample).putShort((short) 0).array();
    }
}
