package com.openggf.tools.crackers;

import com.openggf.game.crackers.CrackersInspector;
import com.openggf.platform.PlatformRuntime;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;

/** Command-line inspector for both linked cartridges. */
public final class CrackersProbe {
    private static final String USAGE =
            "Usage: CrackersProbe <cartridge | .zip | .7z | -> [--check <observations>]";

    private CrackersProbe() {}

    public static void main(String[] args) {
        if (args.length == 1 && args[0].equals("--help")) {
            System.out.println(USAGE);
            return;
        }
        if (args.length != 1 && !(args.length == 3 && args[1].equals("--check"))) {
            System.err.println(USAGE);
            System.exit(2);
        }
        try (InputStream input = args[0].equals("-") ? System.in : PlatformRuntime.hostOrDesktop().localCartridges().open(Path.of(args[0]))) {
            System.out.print(CrackersInspector.inspect(input, args.length == 3 ? Path.of(args[2]) : null));
        } catch (IOException e) {
            System.err.println("CrackersProbe: " + e.getMessage());
            System.exit(1);
        }
    }
}
