package com.openggf.tests.trace;

import com.openggf.game.sonic3k.constants.Sonic3kConstants;
import com.openggf.game.timing.HardwareServiceBoundary;
import com.openggf.game.timing.HardwareWorkKind;
import com.openggf.trace.TraceMetadata;
import com.openggf.trace.TraceRunManifest;
import com.openggf.trace.timing.HardwareTimingInterstitialStreamLoader;
import com.openggf.trace.timing.HardwareTimingSchedule;
import com.openggf.trace.timing.HardwareTimingStreamLoader;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Obj_HPZSSEntryControl (sonic3k.asm:197849-197855) submits the small emeralds
 * and teleporter during the initial pass. If the leaf ends with the destination
 * presentation held, the immediately following segment owns both completions.
 * The next stream is comparison evidence only. No service or release runs here.
 */
final class S3kHpzEntryArtHandoff {
    private static final String EMERALDS = "sha256:7693aa6df865bad1e27dc781a64428c71c6427766abb35b721e6342ae5ccac05";
    private static final String TELEPORTER = "sha256:6598bb4ec93bc788f02876934a8a78f511402ed38bc7bf0e5715e24bae2eefca";

    private S3kHpzEntryArtHandoff() {}

    static List<AbstractTraceReplayTest.ExpectedPendingHardwareWork> expected(
            Path directory, TraceMetadata source) throws IOException {
        Path parent = directory.toAbsolutePath().normalize().getParent();
        if (parent == null || source.segmentIndex() == null
                || !Files.isRegularFile(parent.resolve("run_manifest.json"))) return List.of();
        var run = TraceRunManifest.load(parent.resolve("run_manifest.json"));
        run.validate(parent);
        int index = source.segmentIndex();
        if (index < 0 || index + 1 >= run.segments().size()) return List.of();
        var from = run.segments().get(index);
        var next = run.segments().get(index + 1);
        if (!run.matchesLevelMember(index, directory, source) || !"level".equals(next.kind())
                || next.bk2FrameOffset() != (long) from.bk2FrameOffset() + from.traceFrameCount() + 1
                || !HardwareTimingInterstitialStreamLoader.load(parent).spansAfterSegment(index).isEmpty()) {
            return List.of();
        }
        Path successor = parent.resolve(next.dir()).normalize();
        if (!parent.equals(successor.getParent())) throw new IOException("Invalid successor directory");
        var metadata = TraceMetadata.load(successor.resolve("metadata.json"));
        if (!run.matchesLevelMember(index + 1, successor, metadata)) {
            throw new IOException("Successor does not match its manifest: " + successor);
        }
        return expected(HardwareTimingStreamLoader.load(successor, metadata));
    }

    static List<AbstractTraceReplayTest.ExpectedPendingHardwareWork> expected(HardwareTimingSchedule successor) {
        var modules = successor.edges().stream().filter(e -> e.kind() == HardwareWorkKind.KOS_MODULE_QUEUE)
                .limit(2).toList();
        if (modules.size() != 2 || modules.get(0).boundary() != HardwareServiceBoundary.POST_OBJECTS
                || modules.get(1).boundary() != HardwareServiceBoundary.POST_OBJECTS
                || modules.get(0).ordinal() + 1 != modules.get(1).ordinal()
                || !EMERALDS.equals(modules.get(0).submissionFingerprint())
                || !TELEPORTER.equals(modules.get(1).submissionFingerprint())) return List.of();
        return List.of(
                AbstractTraceReplayTest.expectedPendingHardwareWork(HardwareWorkKind.KOS_MODULE_QUEUE,
                        modules.get(0).ordinal(), Sonic3kConstants.ART_KOSM_HPZ_SMALL_EMERALDS_ADDR, EMERALDS),
                AbstractTraceReplayTest.expectedPendingHardwareWork(HardwareWorkKind.KOS_MODULE_QUEUE,
                        modules.get(1).ordinal(), Sonic3kConstants.ART_KOSM_TELEPORTER_ADDR, TELEPORTER));
    }
}
