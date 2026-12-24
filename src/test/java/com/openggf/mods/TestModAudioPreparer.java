package com.openggf.mods;

import com.openggf.io.ModAssetRoot;
import com.openggf.io.ModInputLimits;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.OptionalLong;
import java.util.Set;
import java.security.MessageDigest;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

class TestModAudioPreparer {
    @TempDir Path temp;

    @Test
    void preparedValueTypesAreImmutableAndValidateIdentity() {
        PcmData pcm = PcmData.takeOwnership(8_000, 1, new short[] {1, 2});
        PreparedTrack track = new PreparedTrack(new TrackKey("owner", "music"), pcm,
                0, 2, 1.0f, false, "a".repeat(64));
        PreparedTrack nonLooping = new PreparedTrack(new TrackKey("owner", "once"), pcm,
                0, 0, 1.0f, false, "b".repeat(64));
        PreparedAudioSession session = new PreparedAudioSession(List.of(track), List.of(), java.util.Set.of());

        assertEquals(List.of(track), session.tracks());
        assertTrue(track.looping());
        assertFalse(nonLooping.looping());
        assertThrows(UnsupportedOperationException.class, () -> session.tracks().clear());
        assertThrows(IllegalArgumentException.class, () -> new PreparedAudioSession(
                List.of(track), List.of(), Set.of("INVALID")));
        assertThrows(IllegalArgumentException.class, () -> new PreparedAudioSession(
                List.of(track), List.of(), Set.of("owner")));
        assertThrows(IllegalArgumentException.class, () -> new PreparedTrack(track.key(), pcm,
                0, 3, 1.0f, false, "a".repeat(64)));
        assertThrows(IllegalArgumentException.class, () -> new PreparedTrack(track.key(), pcm,
                0, 2, 1.0f, false, "BAD"));

        ModRuntimeFindingStore store = new ModRuntimeFindingStore();
        ModFinding finding = new ModFinding(ModFindingSeverity.ERROR, "AUDIO_DECODE_FAILED", "bad", null);
        store.replaceOwner("owner", List.of(finding));
        assertEquals(List.of(finding), store.findingsFor("owner"));
        store.replaceOwner("owner", List.of());
        assertTrue(store.findingsFor("owner").isEmpty());
        assertThrows(UnsupportedOperationException.class, () -> store.snapshot().clear());
    }

    @Test
    void preparesOnlyEffectiveOwnersInEffectiveThenTrackOrderAndReusesSourceRateCache() throws Exception {
        ModDescriptor first = descriptor("first", List.of(), Map.of(
                "audio/a.wav", wav(8_000, new short[] {0, 8_000, 16_000, 24_000}),
                "audio/b.wav", wav(8_000, new short[] {1, 2, 3, 4})));
        ModDescriptor second = descriptor("second", List.of(), Map.of(
                "audio/c.wav", wav(8_000, new short[] {5, 6, 7, 8})));
        ModDescriptor excluded = descriptor("excluded", List.of(), Map.of(
                "audio/x.wav", new byte[] {1, 2, 3}));
        ModTrackRegistry registry = new ModTrackRegistry(List.of(
                track("second", "c", "audio/c.wav", false, 0, OptionalLong.empty()),
                track("first", "b", "audio/b.wav", false, 0, OptionalLong.empty()),
                track("first", "eof", "audio/b.wav", true, 1, OptionalLong.empty()),
                track("excluded", "x", "audio/x.wav", false, 0, OptionalLong.empty()),
                track("first", "a", "audio/a.wav", true, 1, OptionalLong.of(3))));
        ModRuntimeFindingStore findings = new ModRuntimeFindingStore();
        RecordingSink sink = new RecordingSink(new ModStateSaveResult.Saved());
        ModAudioPreparer preparer = new ModAudioPreparer(root(), ModInputLimits.production(), findings, sink);

        PreparedAudioSession firstSession = preparer.prepare(
                new EffectiveModCatalog(List.of(first, second)), registry, 16_000);
        assertEquals(List.of(new TrackKey("first", "b"), new TrackKey("first", "eof"), new TrackKey("first", "a"),
                new TrackKey("second", "c")), firstSession.tracks().stream().map(PreparedTrack::key).toList());
        assertEquals(8, firstSession.tracks().get(1).loopEndFrame());
        PreparedTrack loop = firstSession.tracks().get(2);
        assertEquals(2, loop.loopStartFrame());
        assertEquals(6, loop.loopEndFrame());
        assertEquals(16_000, loop.pcm().sampleRate());
        assertEquals(sha256(wav(8_000, new short[] {0, 8_000, 16_000, 24_000})), loop.sourceSha256());
        assertTrue(firstSession.failedOwners().isEmpty());
        firstSession.close();
        PreparedAudioSession secondSession = preparer.prepare(
                new EffectiveModCatalog(List.of(first, second)), registry, 16_000);
        assertEquals(16_000, secondSession.tracks().get(0).pcm().sampleRate());
        secondSession.close();
        PreparedAudioSession differentRate = preparer.prepare(
                new EffectiveModCatalog(List.of(first, second)), registry, 8_000);

        assertEquals(8_000, differentRate.tracks().get(0).pcm().sampleRate());
        assertTrue(sink.calls.isEmpty());
        assertTrue(findings.snapshot().isEmpty());
        differentRate.close();
        Files.delete(first.jarPath());
        Files.delete(second.jarPath());
        Files.delete(excluded.jarPath());
    }

    @Test
    void ownerFailureDropsAllTracksAndTransitiveDependentsWhileIndependentSurvives() throws Exception {
        ModDescriptor broken = descriptor("broken", List.of(), Map.of(
                "audio/good.wav", wav(8_000, new short[] {1, 2}), "audio/bad.ogg", new byte[] {1, 2, 3}));
        ModDescriptor dependent = descriptor("dependent", List.of(dependency("broken")), Map.of(
                "audio/dep.wav", wav(8_000, new short[] {3, 4})));
        ModDescriptor leaf = descriptor("leaf", List.of(dependency("dependent")), Map.of(
                "audio/leaf.wav", wav(8_000, new short[] {5, 6})));
        ModDescriptor independent = descriptor("independent", List.of(), Map.of(
                "audio/ok.wav", wav(8_000, new short[] {7, 8})));
        ModTrackRegistry registry = new ModTrackRegistry(List.of(
                track("broken", "good", "audio/good.wav", false, 0, OptionalLong.empty()),
                track("broken", "bad", "audio/bad.ogg", false, 0, OptionalLong.empty()),
                track("dependent", "dep", "audio/dep.wav", false, 0, OptionalLong.empty()),
                track("leaf", "leaf", "audio/leaf.wav", false, 0, OptionalLong.empty()),
                track("independent", "ok", "audio/ok.wav", false, 0, OptionalLong.empty())));
        RecordingSink sink = new RecordingSink(new ModStateSaveResult.Saved());
        ModRuntimeFindingStore store = new ModRuntimeFindingStore();
        ModAudioPreparer preparer = new ModAudioPreparer(root(), ModInputLimits.production(), store, sink);
        Files.write(dependent.jarPath(), new byte[] {9, 8, 7});

        EffectiveModCatalog effective = new EffectiveModCatalog(List.of(broken, dependent, leaf, independent));
        PreparedAudioSession session = preparer.prepare(effective, registry, 8_000);

        assertEquals(List.of(new TrackKey("independent", "ok")),
                session.tracks().stream().map(PreparedTrack::key).toList());
        assertEquals(Set.of("broken", "dependent", "leaf"), session.failedOwners());
        assertEquals(List.of("broken", "dependent", "leaf"), new ArrayList<>(session.failedOwners()));
        assertEquals(List.of(Set.of("broken", "dependent", "leaf")), sink.calls);
        assertTrue(store.findingsFor("broken").stream().anyMatch(f -> f.code().equals("AUDIO_PREPARATION_FAILED")));
        assertTrue(store.findingsFor("dependent").stream().anyMatch(f -> f.code().equals("AUDIO_DEPENDENCY_FAILED")));
        assertTrue(store.findingsFor("leaf").stream().anyMatch(f -> f.code().equals("AUDIO_DEPENDENCY_FAILED")));
        assertFalse(session.findings().isEmpty());
        assertEquals(4, session.failedOwners().size() + session.tracks().size());
        assertEquals(List.of(broken, dependent, leaf, independent), effective.orderedEnabled());
        assertTrue(broken.findings().isEmpty());
    }

    @Test
    void theCreatorBudgetPredictsWhatThePreparerRefuses() throws Exception {
        var entries = new java.util.LinkedHashMap<String, byte[]>();
        entries.put("audio/a.wav", wav(48_000, new short[4_000]));
        entries.put("audio/b.wav", wav(8_000, new short[900]));
        entries.put("audio/c.wav", wav(44_100, 2, new short[6_000]));
        ModDescriptor owner = descriptor("budget", List.of(), entries);
        var tracks = new ArrayList<ModAudioTrack>();
        for (String path : entries.keySet()) tracks.add(track("budget", path.substring(6, 7), path, false, 0, OptionalLong.empty()));
        // The same file again costs nothing more.
        tracks.add(track("budget", "again", "audio/a.wav", false, 0, OptionalLong.empty()));
        int accepted = 0, refused = 0;
        for (int capacity = 24_000; capacity < 84_000; capacity += 750) {
            ModInputLimits limits = ModInputLimits.loweringBuilder().maxAudioCacheBytes(capacity).build();
            var budget = new ModAudioLaunchBudget(limits);
            for (ModAudioTrack track : tracks) {
                byte[] encoded = entries.get(track.assetPath());
                budget.add(encoded, new PcmDecoder().decode(track.assetPath(), encoded, ModInputLimits.production()));
            }
            var sink = new RecordingSink(new ModStateSaveResult.Saved());
            new ModAudioPreparer(root(), limits, new ModRuntimeFindingStore(), sink)
                    .prepare(new EffectiveModCatalog(List.of(owner)), new ModTrackRegistry(tracks), 48_000).close();
            assertEquals(!sink.calls.isEmpty(), budget.exceeded(), "at " + capacity + " bytes");
            if (budget.exceeded()) refused++; else accepted++;
        }
        assertTrue(accepted > 5 && refused > 5, accepted + " accepted, " + refused + " refused");
    }

    @Test
    void sharedTrackCacheCannotBypassOneShotDurationLimit() throws Exception {
        ModDescriptor owner = descriptor("shared-limit", List.of(), Map.of(
                "audio/shared.wav", wav(8_000, new short[8_001])));
        ModTrackRegistry tracks = new ModTrackRegistry(List.of(
                track("shared-limit", "music", "audio/shared.wav", false, 0, OptionalLong.empty())));
        ModSfxRegistry sfx = new ModSfxRegistry(List.of(new ModAudioSfx(
                new SfxKey("shared-limit", "effect"), "audio/shared.wav", 1)));
        ModInputLimits limits = ModInputLimits.loweringBuilder().maxSfxSeconds(1).build();
        ModAudioPreparer preparer = new ModAudioPreparer(root(), limits,
                new ModRuntimeFindingStore(), new RecordingSink(new ModStateSaveResult.Saved()));

        PreparedAudioSession session = preparer.prepare(
                new EffectiveModCatalog(List.of(owner)), tracks, sfx, 8_000);

        assertEquals(Set.of("shared-limit"), session.failedOwners());
        assertTrue(session.tracks().isEmpty(), "owner-atomic failure removes the cached track too");
        assertTrue(session.sfx().isEmpty());
        assertTrue(session.findings().stream().anyMatch(f -> f.message().contains("SFX duration")));
    }

    @Test
    void aDacVariantSharesTheCleanDecodeAndPreparesItsOwnRendering() throws Exception {
        short[] tone = new short[16_000];
        for (int i = 0; i < tone.length; i++) tone[i] = (short) Math.round(Math.sin(i * 2 * Math.PI * 440 / 16_000) * 12_000);
        ModDescriptor owner = descriptor("voices", List.of(), Map.of("audio/line.wav", wav(16_000, tone)));
        ModSfxDac dac = new ModSfxDac(8_000, 4, 3_400, 0f, 2_400);
        ModSfxRegistry sfx = new ModSfxRegistry(List.of(
                new ModAudioSfx(new SfxKey("voices", "line"), "audio/line.wav", 1),
                new ModAudioSfx(new SfxKey("voices", "line-md"), "audio/line.wav", 1, dac)));
        ModAudioPreparer preparer = new ModAudioPreparer(root(), ModInputLimits.production(),
                new ModRuntimeFindingStore(), new RecordingSink(new ModStateSaveResult.Saved()));

        PreparedAudioSession session = preparer.prepare(
                new EffectiveModCatalog(List.of(owner)), new ModTrackRegistry(List.of()), sfx, 16_000);

        assertTrue(session.failedOwners().isEmpty(), session.findings().toString());
        var clean = session.sfx().stream().filter(s -> s.key().localName().equals("line")).findFirst().orElseThrow();
        var retro = session.sfx().stream().filter(s -> s.key().localName().equals("line-md")).findFirst().orElseThrow();
        assertEquals(clean.pcm().sampleCount(), retro.pcm().sampleCount(), "the rendering keeps the clean timing");
        assertEquals(clean.sourceSha256(), retro.sourceSha256());
        assertArrayEquals(tone, clean.pcm().copySamples(), "the clean entry plays as recorded");
        short[] rendered = retro.pcm().copySamples();
        var levels = new java.util.TreeSet<Short>();
        for (int i = 200; i < rendered.length - 200; i++) levels.add(rendered[i]);
        assertTrue(levels.size() <= 16, "4-bit quantisation without recovery leaves at most 16 levels: " + levels.size());
        int holds = 0;
        for (int i = 201; i < rendered.length - 200; i++) if (rendered[i] != rendered[i - 1]) holds++;
        assertTrue(holds <= rendered.length / 2 + 2, "an 8 kHz hold changes at most every other 16 kHz frame");
        session.close();
    }

    @ParameterizedTest
    @CsvSource({"1000, 1, 8000, 4", "999, 1, 8000, 3", "2000, 2, 8000, 4", "1999, 2, 8000, 3",
            "1600, 1, 16000, 3", "1599, 1, 16000, 2"})
    void dacVariantBudgetRejectsBeforeRenderingTheFirstUnadmittedVariant(
            long budget, int channels, int outputRate, int admitted) throws Exception {
        // 100 mono frames occupy 200 bytes; stereo or 16 kHz output occupies 400.
        // Even the smallest cap admits the initial decode: 2 * 244 encoded + 2 * 200 PCM = 888.
        ModDescriptor owner = descriptor("variant-budget", List.of(), Map.of(
                "audio/line.wav", wav(8_000, channels, new short[100 * channels])));
        List<ModAudioSfx> sfx = new ArrayList<>();
        sfx.add(new ModAudioSfx(new SfxKey("variant-budget", "clean"), "audio/line.wav", 1));
        List<ModSfxDac> variants = new ArrayList<>();
        for (int index = 0; index < 5; index++) {
            ModSfxDac dac = spy(new ModSfxDac(8_000, 2 + index, 3_400, 0, 2_400));
            variants.add(dac);
            sfx.add(new ModAudioSfx(new SfxKey("variant-budget", "dac-" + index), "audio/line.wav", 1, dac));
        }
        RecordingPcmProbe allocations = new RecordingPcmProbe();
        RecordingSink sink = new RecordingSink(new ModStateSaveResult.Saved());
        ModAudioPreparer preparer = new ModAudioPreparer(root(),
                ModInputLimits.loweringBuilder().maxAudioCacheBytes(budget).build(),
                new ModRuntimeFindingStore(), sink, new PcmDecoder(allocations), new PcmResampler());

        try (PreparedAudioSession session = preparer.prepare(new EffectiveModCatalog(List.of(owner)),
                ModTrackRegistry.EMPTY, new ModSfxRegistry(sfx), outputRate)) {
            assertEquals(Set.of("variant-budget"), session.failedOwners());
            assertTrue(session.sfx().isEmpty(), "budget rejection is owner-atomic");
            assertTrue(session.findings().stream().anyMatch(f -> f.code().equals("AUDIO_PREPARATION_FAILED")
                    && f.message().contains("cache budget")), session.findings().toString());
            assertEquals(List.of(Set.of("variant-budget")), sink.calls);
            assertEquals(1, allocations.allocations, "all variants share one clean decode");
            for (int index = 0; index < variants.size(); index++) {
                // Spies execute the real renderer; rejection must prevent even entering apply().
                verify(variants.get(index), times(index < admitted ? 1 : 0)).apply(any(PcmData.class));
            }
        }
    }

    @Test
    void equivalentDacVariantsSharePcmAndReuseThePreviousCacheAtTheExactBudget() throws Exception {
        ModDescriptor owner = descriptor("variant-sharing", List.of(), Map.of(
                "audio/line.wav", wav(8_000, new short[100])));
        List<ModAudioSfx> sfx = new ArrayList<>();
        sfx.add(new ModAudioSfx(new SfxKey("variant-sharing", "clean"), "audio/line.wav", 1));
        List<ModSfxDac> variants = new ArrayList<>();
        List<ModSfxDac> duplicates = new ArrayList<>();
        for (int index = 0; index < 4; index++) {
            ModSfxDac dac = spy(new ModSfxDac(8_000, 2 + index, 3_400, 0, 2_400));
            ModSfxDac duplicate = spy(new ModSfxDac(8_000, 2 + index, 3_400, 0, 2_400));
            variants.add(dac);
            duplicates.add(duplicate);
            sfx.add(new ModAudioSfx(new SfxKey("variant-sharing", "dac-" + index), "audio/line.wav", 1, dac));
            sfx.add(new ModAudioSfx(new SfxKey("variant-sharing", "quieter-" + index),
                    "audio/line.wav", 0.5f, duplicate));
        }
        RecordingPcmProbe allocations = new RecordingPcmProbe();
        ModAudioPreparer preparer = new ModAudioPreparer(root(),
                ModInputLimits.loweringBuilder().maxAudioCacheBytes(1_000).build(),
                new ModRuntimeFindingStore(), new RecordingSink(new ModStateSaveResult.Saved()),
                new PcmDecoder(allocations), new PcmResampler());
        ModSfxRegistry registry = new ModSfxRegistry(sfx);

        // The second preparation also exercises admission of previously cached variants.
        for (int preparation = 0; preparation < 2; preparation++) {
            try (PreparedAudioSession session = preparer.prepare(new EffectiveModCatalog(List.of(owner)),
                    ModTrackRegistry.EMPTY, registry, 8_000)) {
                assertTrue(session.failedOwners().isEmpty(), session.findings().toString());
                assertEquals(9, session.sfx().size());
                for (int index = 0; index < variants.size(); index++) {
                    PreparedSfx rendered = session.sfx().get(1 + index * 2);
                    PreparedSfx quieter = session.sfx().get(2 + index * 2);
                    assertSame(rendered.pcm(), quieter.pcm(), "equivalent configurations share PCM despite gain");
                    assertNotSame(session.sfx().getFirst().pcm(), rendered.pcm());
                    assertEquals(0.5f, quieter.gain());
                    if (index > 0) assertNotSame(session.sfx().get(1).pcm(), rendered.pcm());
                }
            }
        }
        assertEquals(1, allocations.allocations);
        for (int index = 0; index < variants.size(); index++) {
            verify(variants.get(index), times(1)).apply(any(PcmData.class));
            verify(duplicates.get(index), never()).apply(any(PcmData.class));
        }
    }

    @Test
    void dacVariantBudgetCountsRetainedOwnersAndDiscardsRejectedOwnerReservations() throws Exception {
        byte[] recording = wav(8_000, new short[100]);
        ModDescriptor retained = descriptor("retained", List.of(), Map.of("audio/clean.wav", recording));
        ModDescriptor rejected = descriptor("rejected", List.of(), Map.of("audio/line.wav", recording));
        ModDescriptor survivor = descriptor("survivor", List.of(), Map.of("audio/line.wav", recording));
        ModSfxDac survivorDac = spy(new ModSfxDac(8_000, 2, 3_400, 0, 2_400));
        ModTrackRegistry tracks = new ModTrackRegistry(List.of(
                track("retained", "clean", "audio/clean.wav", false, 0, OptionalLong.empty())));
        List<ModAudioSfx> sfx = new ArrayList<>();
        List<ModSfxDac> rejectedVariants = new ArrayList<>();
        for (int index = 0; index < 5; index++) {
            ModSfxDac dac = spy(new ModSfxDac(8_000, 2 + index, 3_400, 0, 2_400));
            rejectedVariants.add(dac);
            sfx.add(new ModAudioSfx(new SfxKey("rejected", "dac-" + index), "audio/line.wav", 1, dac));
        }
        sfx.add(new ModAudioSfx(new SfxKey("survivor", "effect"), "audio/line.wav", 1, survivorDac));
        RecordingPcmProbe allocations = new RecordingPcmProbe();
        RecordingSink sink = new RecordingSink(new ModStateSaveResult.Saved());
        ModAudioPreparer preparer = new ModAudioPreparer(root(),
                ModInputLimits.loweringBuilder().maxAudioCacheBytes(1_000).build(),
                new ModRuntimeFindingStore(), sink, new PcmDecoder(allocations), new PcmResampler());

        try (PreparedAudioSession session = preparer.prepare(
                new EffectiveModCatalog(List.of(retained, rejected, survivor)), tracks,
                new ModSfxRegistry(sfx), 8_000)) {
            assertEquals(Set.of("rejected"), session.failedOwners());
            assertEquals(List.of("retained"), session.tracks().stream().map(t -> t.key().modId()).toList());
            assertEquals(List.of("survivor"), session.sfx().stream().map(s -> s.key().modId()).toList());
            assertEquals(List.of(Set.of("rejected")), sink.calls);
            assertEquals(1, allocations.allocations, "different owners also share identical source bytes");
            for (int index = 0; index < rejectedVariants.size(); index++) {
                verify(rejectedVariants.get(index), times(index < 4 ? 1 : 0)).apply(any(PcmData.class));
            }
            verify(survivorDac, times(1)).apply(any(PcmData.class));
        }
    }

    @Test
    void multipleDirectFailuresCloseDiamondDeterministicallyWithOneDisableSaveCall() throws Exception {
        ModDescriptor brokenA = descriptor("broken-a", List.of(), Map.of("audio/a.ogg", new byte[] {1}));
        ModDescriptor brokenB = descriptor("broken-b", List.of(), Map.of("audio/b.ogg", new byte[] {2}));
        ModDescriptor left = descriptor("left", List.of(dependency("broken-a")), Map.of());
        ModDescriptor right = descriptor("right", List.of(dependency("broken-a"), dependency("broken-b")), Map.of());
        ModDescriptor diamond = descriptor("diamond", List.of(dependency("left"), dependency("right")), Map.of());
        RecordingSink sink = new RecordingSink(new ModStateSaveResult.Saved());
        ModAudioPreparer preparer = new ModAudioPreparer(root(), ModInputLimits.production(),
                new ModRuntimeFindingStore(), sink);

        PreparedAudioSession session = preparer.prepare(
                new EffectiveModCatalog(List.of(brokenA, brokenB, left, right, diamond)),
                new ModTrackRegistry(List.of(
                        track("broken-a", "bad", "audio/a.ogg", false, 0, OptionalLong.empty()),
                        track("broken-b", "bad", "audio/b.ogg", false, 0, OptionalLong.empty()))),
                8_000);

        assertEquals(List.of("broken-a", "broken-b", "left", "right", "diamond"),
                new ArrayList<>(session.failedOwners()));
        assertEquals(1, sink.calls.size());
        assertEquals(session.failedOwners(), sink.calls.getFirst());
        assertTrue(session.tracks().isEmpty());
        session.close();
    }

    @Test
    void identicalBytesUnderDifferentCodecExtensionsNeverCrossHitCache() throws Exception {
        byte[] wav = wav(8_000, new short[] {1, 2});
        ModDescriptor owner = descriptor("codec", List.of(), Map.of(
                "audio/valid.wav", wav, "audio/fake.ogg", wav));
        ModAudioPreparer preparer = new ModAudioPreparer(root(), ModInputLimits.production(),
                new ModRuntimeFindingStore(), new RecordingSink(new ModStateSaveResult.Saved()));

        PreparedAudioSession session = preparer.prepare(new EffectiveModCatalog(List.of(owner)),
                new ModTrackRegistry(List.of(
                        track("codec", "valid", "audio/valid.wav", false, 0, OptionalLong.empty()),
                        track("codec", "fake", "audio/fake.ogg", false, 0, OptionalLong.empty()))), 8_000);

        assertEquals(Set.of("codec"), session.failedOwners());
        assertTrue(session.tracks().isEmpty());
    }

    @Test
    void saveFailureIsVisibleAndLaterSuccessfulPrepareClearsStaleOwnerFinding() throws Exception {
        ModDescriptor owner = descriptor("owner", List.of(), Map.of("audio/bad.ogg", new byte[] {1, 2, 3}));
        ModDescriptor other = descriptor("other", List.of(), Map.of("audio/bad.ogg", new byte[] {4, 5, 6}));
        ModTrackRegistry badRegistry = new ModTrackRegistry(List.of(
                track("owner", "music", "audio/bad.ogg", false, 0, OptionalLong.empty()),
                track("other", "music", "audio/bad.ogg", false, 0, OptionalLong.empty())));
        ModRuntimeFindingStore store = new ModRuntimeFindingStore();
        RecordingSink sink = new RecordingSink(new ModStateSaveResult.Failed("disk full"));
        ModAudioPreparer preparer = new ModAudioPreparer(root(), ModInputLimits.production(), store, sink);

        PreparedAudioSession failed = preparer.prepare(new EffectiveModCatalog(List.of(owner, other)), badRegistry, 8_000);
        assertTrue(failed.findings().stream().anyMatch(f -> f.code().equals("MOD_STATE_SAVE_FAILED")));
        assertEquals(List.of("owner", "other"), new ArrayList<>(failed.failedOwners()));
        assertTrue(store.findingsFor("owner").stream().anyMatch(f -> f.code().equals("MOD_STATE_SAVE_FAILED")));
        assertTrue(store.findingsFor("other").stream().anyMatch(f -> f.code().equals("MOD_STATE_SAVE_FAILED")));
        failed.close();

        ModDescriptor repaired = descriptor("repaired", "owner", List.of(), Map.of(
                "audio/good.wav", wav(8_000, new short[] {1, 2})));
        PreparedAudioSession successful = preparer.prepare(new EffectiveModCatalog(List.of(repaired)),
                new ModTrackRegistry(List.of(track("owner", "music", "audio/good.wav",
                        false, 0, OptionalLong.empty()))), 8_000);
        assertTrue(successful.failedOwners().isEmpty());
        assertTrue(store.findingsFor("owner").isEmpty());
    }

    @Test
    void changedJarDigestFailsBeforeCacheReuseAndRootsCloseOnFailure() throws Exception {
        ModDescriptor owner = descriptor("digest", List.of(), Map.of(
                "audio/music.wav", wav(8_000, new short[] {1, 2})));
        ModTrackRegistry registry = new ModTrackRegistry(List.of(
                track("digest", "music", "audio/music.wav", false, 0, OptionalLong.empty())));
        ModAudioPreparer preparer = new ModAudioPreparer(root(), ModInputLimits.production(),
                new ModRuntimeFindingStore(), new RecordingSink(new ModStateSaveResult.Saved()));
        PreparedAudioSession original = preparer.prepare(new EffectiveModCatalog(List.of(owner)), registry, 8_000);
        assertFalse(original.tracks().isEmpty());
        original.close();
        writeJar(owner.jarPath(), Map.of("audio/music.wav", wav(8_000, new short[] {9, 10})));

        PreparedAudioSession changed = preparer.prepare(new EffectiveModCatalog(List.of(owner)), registry, 8_000);

        assertEquals(Set.of("digest"), changed.failedOwners());
        assertTrue(changed.findings().stream().anyMatch(f -> f.code().equals("MOD_JAR_CHANGED")));
        Files.delete(owner.jarPath());
    }

    @Test
    void cacheCountsIdenticalContentOnceAndFailsLaterOwnerDeterministicallyAtAggregateCap() throws Exception {
        short[] samples = new short[100];
        List<ModDescriptor> owners = new ArrayList<>();
        List<ModAudioTrack> tracks = new ArrayList<>();
        for (int index = 0; index < 6; index++) {
            String id = "cache-" + index;
            byte[] content = index < 2 ? wav(8_000, samples) : wav(8_000,
                    java.util.Arrays.copyOf(new short[] {(short) index}, 100));
            owners.add(descriptor(id, List.of(), Map.of("audio/music.wav", content)));
            tracks.add(track(id, "music", "audio/music.wav", false, 0, OptionalLong.empty()));
        }
        ModInputLimits limits = ModInputLimits.loweringBuilder().maxAudioCacheBytes(1_087).build();
        ModAudioPreparer preparer = new ModAudioPreparer(root(), limits, new ModRuntimeFindingStore(),
                new RecordingSink(new ModStateSaveResult.Saved()));

        PreparedAudioSession session = preparer.prepare(new EffectiveModCatalog(owners),
                new ModTrackRegistry(tracks), 8_000);

        assertSame(session.tracks().get(0).pcm(), session.tracks().get(1).pcm());
        assertEquals(List.of("cache-2", "cache-3", "cache-4", "cache-5"),
                new ArrayList<>(session.failedOwners()));
        assertEquals(List.of("cache-0", "cache-1"),
                session.tracks().stream().map(track -> track.key().modId()).toList());
    }

    @Test
    void productionPendingSinkDisablesAndPersistsOnce() throws Exception {
        ModDescriptor owner = descriptor("pending", List.of(), Map.of());
        ModState startup = new ModState(1, List.of(new ModState.Entry("pending", true, 0)));
        ModStateStore stateStore = new ModStateStore(root());
        PendingModStateEditor editor = new PendingModStateEditor(startup, List.of(owner), stateStore);

        ModStateSaveResult result = ModAudioPreparer.FailureStateSink.pending(editor)
                .disableAndSave(Set.of("pending"));

        assertInstanceOf(ModStateSaveResult.Saved.class, result);
        assertFalse(editor.pendingState().entries().getFirst().enabled());
        assertFalse(stateStore.load().state().entries().getFirst().enabled());
    }

    @Test
    void sameOwnerProvisionalPcmReducesWorkingBudgetBeforeSecondAllocation() throws Exception {
        short[] firstSamples = new short[100];
        short[] secondSamples = new short[300];
        secondSamples[0] = 1;
        ModDescriptor owner = descriptor("provisional", List.of(), Map.of(
                "audio/first.wav", wav(8_000, firstSamples),
                "audio/second.wav", wav(8_000, secondSamples)));
        RecordingPcmProbe counter = new RecordingPcmProbe();
        ModInputLimits limits = ModInputLimits.loweringBuilder().maxAudioCacheBytes(1_087).build();
        ModAudioPreparer preparer = new ModAudioPreparer(root(), limits, new ModRuntimeFindingStore(),
                new RecordingSink(new ModStateSaveResult.Saved()), new PcmDecoder(counter), new PcmResampler());

        PreparedAudioSession session = preparer.prepare(new EffectiveModCatalog(List.of(owner)),
                new ModTrackRegistry(List.of(
                        track("provisional", "first", "audio/first.wav", false, 0, OptionalLong.empty()),
                        track("provisional", "second", "audio/second.wav", false, 0, OptionalLong.empty()))), 8_000);

        assertEquals(1, counter.allocations);
        assertEquals(Set.of("provisional"), session.failedOwners());
        assertTrue(session.tracks().isEmpty());
        assertTrue(session.findings().stream().anyMatch(f ->
                        f.message().contains("Asset declared size") && f.message().contains("exceeds limit")),
                "The second asset must be rejected by readBounded's declared-size check before materialization");
    }

    @Test
    void activeSessionLeaseBlocksDifferentRateAllocationUntilCloseThenCacheEvicts() throws Exception {
        short[] samples = new short[100];
        ModDescriptor owner = descriptor("lease", List.of(), Map.of(
                "audio/music.wav", wav(8_000, samples)));
        ModTrackRegistry registry = new ModTrackRegistry(List.of(
                track("lease", "music", "audio/music.wav", false, 0, OptionalLong.empty())));
        RecordingPcmProbe allocations = new RecordingPcmProbe();
        ModInputLimits limits = ModInputLimits.loweringBuilder().maxAudioCacheBytes(1_087).build();
        ModRuntimeFindingStore findings = new ModRuntimeFindingStore();
        RecordingSink sink = new RecordingSink(new ModStateSaveResult.Saved());
        ModAudioPreparer preparer = new ModAudioPreparer(root(), limits, findings,
                sink, new PcmDecoder(allocations), new PcmResampler());

        PreparedAudioSession rateA = preparer.prepare(new EffectiveModCatalog(List.of(owner)), registry, 8_000);
        assertThrows(IllegalStateException.class, () -> preparer.prepare(
                new EffectiveModCatalog(List.of(owner)), registry, 16_000));
        assertEquals(1, allocations.allocations);
        assertTrue(sink.calls.isEmpty());
        assertTrue(findings.snapshot().isEmpty());
        rateA.close();

        PreparedAudioSession rateB = preparer.prepare(new EffectiveModCatalog(List.of(owner)), registry, 16_000);
        assertEquals(2, allocations.allocations);
        assertFalse(rateB.tracks().isEmpty());
        rateB.close();
    }

    @Test
    void directEffectiveCatalogRejectsMissingDuplicateAndOutOfOrderDependencies() throws Exception {
        ModDescriptor base = descriptor("base-order", "base", List.of(), Map.of());
        ModDescriptor dependent = descriptor("dependent-order", "dependent", List.of(dependency("base")), Map.of());
        ModDescriptor missing = descriptor("missing-order", "missing", List.of(dependency("absent")), Map.of());
        ModDescriptor duplicate = descriptor("duplicate-order", "base", List.of(), Map.of());
        ModAudioPreparer preparer = new ModAudioPreparer(root(), ModInputLimits.production(),
                new ModRuntimeFindingStore(), new RecordingSink(new ModStateSaveResult.Saved()));

        assertThrows(IllegalArgumentException.class, () -> preparer.prepare(
                new EffectiveModCatalog(List.of(dependent, base)), ModTrackRegistry.EMPTY, 8_000));
        assertThrows(IllegalArgumentException.class, () -> preparer.prepare(
                new EffectiveModCatalog(List.of(missing)), ModTrackRegistry.EMPTY, 8_000));
        assertThrows(IllegalArgumentException.class, () -> preparer.prepare(
                new EffectiveModCatalog(List.of(base, duplicate)), ModTrackRegistry.EMPTY, 8_000));
    }

    private Path root() { return temp.toAbsolutePath().normalize(); }

    private ModDescriptor descriptor(String id, List<ModDependency> dependencies,
                                     Map<String, byte[]> entries) throws Exception {
        return descriptor(id, id, dependencies, entries);
    }

    private ModDescriptor descriptor(String jarName, String id, List<ModDependency> dependencies,
                                     Map<String, byte[]> entries) throws Exception {
        Path jar = temp.resolve(jarName + ".jar");
        writeJar(jar, entries);
        String digest;
        try (var assets = ModAssetRoot.jar(root(), jar)) { digest = assets.immutableSha256(); }
        ModManifest manifest = new ModManifest(1, id, id, SemanticVersion.parse("1.0.0"),
                List.of("Author"), "Description", VersionRange.parse("*"), ModType.PATCH, "s1",
                null, dependencies, Map.of(), Map.of(), null, OptionalInt.empty());
        return new ModDescriptor(jar, manifest, digest, false, List.of());
    }

    private static ModDependency dependency(String id) { return new ModDependency(id, VersionRange.parse("*")); }

    private static ModAudioTrack track(String owner, String id, String path, boolean loop,
                                       long start, OptionalLong end) {
        return new ModAudioTrack(new TrackKey(owner, id), path, loop, start, end, 1.0f, false);
    }

    private static byte[] wav(int rate, short[] samples) {
        return wav(rate, 1, samples);
    }

    private static byte[] wav(int rate, int channels, short[] samples) {
        ByteBuffer out = ByteBuffer.allocate(44 + samples.length * 2).order(ByteOrder.LITTLE_ENDIAN);
        out.putInt(0x46464952).putInt(out.capacity() - 8).putInt(0x45564157);
        out.putInt(0x20746d66).putInt(16).putShort((short) 1).putShort((short) channels)
                .putInt(rate).putInt(rate * channels * 2).putShort((short) (channels * 2)).putShort((short) 16);
        out.putInt(0x61746164).putInt(samples.length * 2);
        for (short sample : samples) out.putShort(sample);
        return out.array();
    }

    private static void writeJar(Path path, Map<String, byte[]> entries) throws IOException {
        try (JarOutputStream output = new JarOutputStream(Files.newOutputStream(path))) {
            for (var entry : entries.entrySet()) {
                output.putNextEntry(new JarEntry(entry.getKey()));
                output.write(entry.getValue());
                output.closeEntry();
            }
        }
    }

    private static String sha256(byte[] bytes) throws Exception {
        return java.util.HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
    }

    private static final class RecordingSink implements ModAudioPreparer.FailureStateSink {
        final List<Set<String>> calls = new ArrayList<>();
        final ModStateSaveResult result;
        RecordingSink(ModStateSaveResult result) { this.result = result; }
        @Override public ModStateSaveResult disableAndSave(Set<String> owners) {
            calls.add(Set.copyOf(owners));
            return result;
        }
    }

    private static final class RecordingPcmProbe implements PcmDecoder.AllocationProbe {
        int allocations;
        @Override public void beforeJavaPcmAllocation(long bytes) { allocations++; }
    }
}
