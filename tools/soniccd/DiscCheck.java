import com.openggf.game.internal.MediaCheckProgress;
import com.openggf.game.soniccd.CdDiscDataSource;
import com.openggf.game.soniccd.media.CdHostedMedia;

import java.nio.file.Path;

/**
 * Check a player's CHD or CUE with the game's USA disc verifier, without a window, audio or a
 * saved check. Originated in the December 2026 Linux native FLAC investigation (issue #1179).
 *
 * Run with JDK 25 from the checkout, once normally and once with
 * -Djava.util.concurrent.ForkJoinPool.common.parallelism=0 before -cp for a caller-only comparison.
 * java -cp OpenGGF-universal.jar tools/soniccd/DiscCheck.java "/path/to/disc.chd"
 */
public final class DiscCheck implements MediaCheckProgress {
    private int nextPercent;

    public static void main(String[] args) throws Exception {
        if (args.length != 1) throw new IllegalArgumentException("Expected a CHD or CUE path");
        try (var source = CdDiscDataSource.open(Path.of(args[0]), new DiscCheck())) {
            CdHostedMedia.requireUsa(source);
            var assets = source.assets();
            if (assets.identityRecalled()) throw new IllegalStateException("Expected a fresh disc check");
            var identity = assets.identity();
            for (var file : identity.binaryFiles()) {
                System.out.println("Stored file " + file.bytes() + " bytes, SHA-256 " + file.sha256());
            }
            System.out.println("PASS Sonic CD USA " + identity.tracks().size()
                    + " tracks, content SHA-256 " + identity.normalizedSha256());
        }
    }

    @Override
    public void checked(double fraction) {
        int percent = (int) (fraction * 100);
        if (percent >= nextPercent) {
            System.out.println("Disc check " + percent + "%");
            nextPercent = (percent / 10 + 1) * 10;
        }
    }
}
