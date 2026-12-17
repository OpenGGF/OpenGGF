package com.openggf.tests.trace;

import com.openggf.game.profiles.trace.TracePlaybackProfile;
import com.openggf.tests.rules.RequiresRomCondition;
import com.openggf.tests.rules.SonicGame;
import com.openggf.tests.trace.s1.AbstractS1SpecialStageTraceReplayTest;
import com.openggf.tests.trace.s2.AbstractS2SpecialStageTraceReplayTest;
import com.openggf.tests.trace.s3k.AbstractS3kBonusStageTraceReplayTest;
import com.openggf.tests.trace.s3k.AbstractS3kSpecialStageTraceReplayTest;
import com.openggf.tests.trace.s3k.TestS3kAizTraceReplay;
import com.openggf.trace.TraceMetadata;

import java.nio.file.Path;

/** Drives cartridge recordings selected by metadata instead of a static @RequiresRom. */
final class CartridgeTraceReplay {
    private CartridgeTraceReplay() {}

    static void assertMatches(Path directory) throws Exception {
        Path resolved = TraceFixtureRoot.resolve(directory);
        TraceMetadata metadata = TraceMetadata.load(resolved.resolve("metadata.json"));
        SonicGame cartridge = resolveGame(metadata);
        // A recorded load can reopen the gameplay session before any level exists.
        // Configure the selected cartridge first, then bind the donor catalogue
        // cleared by the ROM reset, just as the two Jupiter extensions do.
        RequiresRomCondition.configureRomFixture(cartridge);
        try (var catalogue = TraceReplayRomCatalogueExtension.bindCatalogue()) {
            if ("credits_demo".equals(metadata.traceType())) {
                new AbstractCreditsDemoTraceReplayTest() {
                    @Override protected Path traceDirectory() { return directory; }
                    @Override protected int creditsDemoIndex() { return metadata.creditsDemoIndex(); }
                }.replayMatchesTrace();
                return;
            }
            switch (metadata.traceProfile()) {
                case "s1_special_stage" -> new AbstractS1SpecialStageTraceReplayTest() {
                    @Override protected Path traceDirectory() { return directory; }
                }.replayProducesFaithfulReport();
                case "s2_special_stage" -> new AbstractS2SpecialStageTraceReplayTest() {
                    @Override protected Path traceDirectory() { return directory; }
                }.replayProducesFaithfulReport();
                case "s3k_special_stage" -> new AbstractS3kSpecialStageTraceReplayTest() {
                    @Override protected Path traceDirectory() { return directory; }
                }.replayProducesFaithfulReport();
                case null, default -> ordinaryReplay(directory, metadata, cartridge).replayMatchesTrace();
            }
        }
    }

    static AbstractTraceReplayTest ordinaryReplay(
            Path directory, TraceMetadata metadata, SonicGame cartridge) {
        TracePlaybackProfile profile = cartridge == SonicGame.SONIC_1
                ? TracePlaybackProfile.SONIC_1 : TracePlaybackProfile.DISABLED;
        if (metadata.zoneId() == null) {
            throw new IllegalArgumentException("Level metadata needs a zone_id in " + directory);
        }
        var level = profile.resolveRecordedLevel(metadata.zoneId(), metadata.act());
        if ("s3k_bonus_stage".equals(metadata.traceProfile())) {
            return new AbstractS3kBonusStageTraceReplayTest() {
                @Override protected Path traceDirectory() { return directory; }
                @Override protected SonicGame game() { return cartridge; }
                @Override protected int zone() { return level.zone(); }
                @Override protected int act() { return level.act(); }
            };
        }
        // The dedicated test verifies the exact work still in flight at its
        // endpoint. Reuse that test only for its own recording, including
        // under a candidate fixture root. Independent starts elsewhere must
        // still finish with no pending submissions.
        if (cartridge == SonicGame.SONIC_3K) {
            AbstractTraceReplayTest handoff = new TestS3kAizTraceReplay();
            if (TraceFixtureRoot.resolve(handoff.traceDirectory()).toAbsolutePath().normalize()
                    .equals(TraceFixtureRoot.resolve(directory).toAbsolutePath().normalize())) {
                if (level.zone() != handoff.zone() || level.act() != handoff.act()) {
                    throw new IllegalArgumentException("Recording changed its starting level in " + directory);
                }
                return handoff;
            }
        }
        return new AbstractTraceReplayTest() {
            @Override protected Path traceDirectory() { return directory; }
            @Override protected SonicGame game() { return cartridge; }
            @Override protected int zone() { return level.zone(); }
            @Override protected int act() { return level.act(); }
        };
    }

    private static SonicGame resolveGame(TraceMetadata meta) {
        String game = meta.game();
        if (game == null) {
            throw new IllegalArgumentException("metadata.json missing 'game' field");
        }
        return switch (game) {
            case "s1" -> SonicGame.SONIC_1;
            case "s2" -> SonicGame.SONIC_2; // KiS2 identifies the lock-on via the recorded team.
            case "s3k" -> SonicGame.SONIC_3K;
            default -> throw new IllegalArgumentException("Unsupported cartridge game in metadata: " + game);
        };
    }
}
