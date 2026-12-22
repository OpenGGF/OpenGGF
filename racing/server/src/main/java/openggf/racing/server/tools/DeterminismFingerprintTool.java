package openggf.racing.server.tools;

import com.openggf.data.Rom;
import com.openggf.mods.run.DeterminismFingerprint;
import com.openggf.version.AppVersion;

import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Prints the determinism fingerprint players report for a ROM: the engine version, a colon and
 * the ROM's Mega Drive checksum, exactly as the game computes it. An official room's
 * {@code determinismFingerprint} must match the build and ROM its players use; the master has no
 * ROMs, so the operator computes it here from a user-supplied dump.
 *
 * <p>Usage: {@code racing-server fingerprint [--version <engine version>] <rom>...}. The version
 * defaults to this server build's, which matches players on the same release.
 */
public final class DeterminismFingerprintTool {
    private DeterminismFingerprintTool() { }

    public static void main(String[] args) throws Exception {
        String version = AppVersion.get();
        int first = 0;
        if (args.length >= 2 && "--version".equals(args[0])) {
            version = args[1];
            first = 2;
        }
        if (first >= args.length) {
            System.err.println("usage: racing-server fingerprint [--version <engine version>] <rom>...");
            System.exit(2);
        }
        for (int i = first; i < args.length; i++) {
            Path path = Path.of(args[i]);
            if (!Files.isRegularFile(path)) {
                System.err.println(path + ": not a file");
                System.exit(1);
            }
            Rom rom = new Rom();
            if (!rom.open(path.toString())) {
                System.err.println(path + ": could not open ROM");
                System.exit(1);
            }
            try {
                System.out.println(path + ": " + new DeterminismFingerprint(version, rom.calculateChecksum()).asString());
            } finally {
                rom.close();
            }
        }
    }
}
