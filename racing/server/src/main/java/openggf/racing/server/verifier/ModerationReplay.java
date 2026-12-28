package openggf.racing.server.verifier;

import openggf.racing.server.master.ModerationEvidence;
import openggf.racing.server.master.VerificationJobQueue.SwapReceipt;
import openggf.timeattack.AttemptInputRecording;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/** Offline review only. No master, worker credentials, verdict submissions or sanctions. */
public final class ModerationReplay {
    private ModerationReplay() { }

    public static int run(Path file, Path rom, Path video, PrintStream out, PrintStream err) {
        if (video != null && Files.exists(video, LinkOption.NOFOLLOW_LINKS)) {
            err.println("Video output already exists");
            return 1;
        }
        ModerationEvidence evidence;
        AttemptInputRecording input;
        try {
            evidence = ModerationEvidence.read(file);
            input = AttemptInputRecording.decodeChecked(evidence.recording());
        } catch (IOException | IllegalArgumentException invalid) {
            err.println("Cannot read a valid moderation export and matching input recording");
            return 1;
        }
        var claim = evidence.claim();
        var item = evidence.item();
        var start = input.start();
        out.printf("Item %d   Original verdict %s   Recorded frames %d%n",
                item.id(), item.result(), input.frameCount());
        out.printf("Track %s   Runner %s   Recorded build and ROM %s%n",
                label(item.trackKey()), label(start.character()), label(start.fingerprint()));
        List<SwapReceipt> receipts = claim == null ? List.of() : claim.swaps();
        if (!VerifierSwapLog.matches(input, receipts)) {
            err.println("Cannot reproduce swaps without matching host decisions");
            return 1;
        }
        try {
            String local = AttemptReplayHarness.fingerprintForRom(rom);
            if (!local.equals(start.fingerprint())) {
                err.println("Build or ROM mismatch. Local fingerprint " + label(local));
                return 1;
            }
            var result = AttemptReplayHarness.replay(input, rom, ignored -> { }, receipts);
            if (result.failureReason() != null) {
                err.println("The engine could not reproduce this recording");
                return 1;
            }
            out.printf("Replayed %d frames   Finished %s   Race time %s%n", result.framesSimulated(),
                    result.finished() ? "yes" : "no",
                    result.finished() ? result.finalTimeFrames() + " frames" : "unavailable");
            for (var swap : receipts.stream().sorted(Comparator.comparingInt(SwapReceipt::applyFrame)).toList()) {
                if (swap.applyFrame() >= result.framesSimulated()) break;
                long millis = Math.round(swap.applyFrame() * 1000.0 / 60);
                out.printf(Locale.ROOT, "Host swap %d   %s   Frame %d   %02d:%02d.%03d%n",
                        swap.swapId(), label(swap.outcome()), swap.applyFrame(),
                        millis / 60_000, millis / 1000 % 60, millis % 1000);
            }
            if (claim == null) {
                out.println("Original claim unavailable for this older item. Playback only.");
            } else {
                String comparison = VerifierWorker.decide(claim, evidence.recording(), (ignored, key) -> result);
                out.printf("Claimed %d frames   Local comparison %s   Ghost hash %s%n",
                        claim.claimedTimeFrames(), comparison, result.ghostStreamHashHex()
                                .equalsIgnoreCase(claim.ghostStreamHashHex()) ? "matches" : "differs");
                if (!comparison.equals(item.result())) {
                    out.println("The local result differs from the original verdict. Review the discrepancy.");
                }
            }
            if (video != null) {
                if (result.framesSimulated() == 0) {
                    err.println("No gameplay frames to render");
                    return 1;
                }
                ReplayVideo.render(video, input, rom, receipts, result);
                out.println("Saved silent replay to " + video);
            }
            return 0;
        } catch (IOException | RuntimeException | StackOverflowError | LinkageError failure) {
            // A file, graphics or engine failure is never evidence against a player.
            err.println("Offline replay failed (" + failure.getClass().getSimpleName()
                    + "). Check the ROM, build and, for video, OpenGL and FFmpeg with libx264.");
            return 1;
        }
    }

    // Never write control sequences from a player's recording to the operator's terminal.
    private static String label(String value) {
        return value != null && value.matches("[a-zA-Z0-9_.:+-]{1,160}") ? value : "(invalid)";
    }
}
