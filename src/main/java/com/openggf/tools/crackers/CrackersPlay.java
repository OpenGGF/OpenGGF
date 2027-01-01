package com.openggf.tools.crackers;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Standalone, silent side-stage preview for a user-supplied April prototype (#1866).
 * Accepts one raw image or a stream. No emulator, save directory or launcher entry.
 */
public final class CrackersPlay {
    private static final String USAGE = """
            Usage: CrackersPlay <crackers.gen | -> [techno-tower | speed-slider] [--two-player]
                   CrackersPlay <crackers.gen | -> [techno-tower | speed-slider] [--two-player] --check <observations>
            Arrows and Z control player one. WASD and Space control player two.
            P pauses, R restarts, Tab changes stage, T restarts in the other player mode, Esc exits.
            """;

    private CrackersPlay() {}

    public static void main(String[] args) {
        try {
            run(args);
        } catch (IllegalArgumentException e) {
            System.err.println(e.getMessage());
            System.exit(2);
        } catch (IOException | IllegalStateException e) {
            System.err.println("CrackersPlay: " + e.getMessage());
            System.exit(1);
        }
    }

    private static void run(String[] args) throws IOException {
        if (args.length == 1 && args[0].equals("--help")) {
            System.out.print(USAGE);
            return;
        }
        if (args.length == 0) throw new IllegalArgumentException(USAGE);
        int i = 1;
        var stage = CrackersStage.TECHNO_TOWER;
        if (i < args.length && !args[i].startsWith("--")) {
            stage = switch (args[i++]) {
                case "techno-tower" -> CrackersStage.TECHNO_TOWER;
                case "speed-slider" -> CrackersStage.SPEED_SLIDER;
                default -> throw new IllegalArgumentException(USAGE);
            };
        }
        boolean following = i == args.length || !args[i].equals("--two-player");
        if (!following) i++;
        Path check = null;
        if (i != args.length) {
            if (i + 2 != args.length || !args[i].equals("--check")) throw new IllegalArgumentException(USAGE);
            check = Path.of(args[i + 1]);
        }

        LinkedCartridge image;
        if (args[0].equals("-")) {
            image = LinkedCartridge.read(System.in);
        } else {
            try (var stream = Files.newInputStream(Path.of(args[0]))) {
                image = LinkedCartridge.read(stream);
            }
        }
        var session = new CrackersSession(image, stage, following);
        if (check != null) {
            try (var in = Files.newBufferedReader(check)) {
                int steps = CrackersComparison.verify(session, in);
                System.out.printf("Matched %d updates and RGB checksums for %s (%s)%n",
                        steps, stage.title, session.result.label);
            }
            return;
        }
        System.out.print(USAGE);
        new CrackersWindow(session).run();
    }
}
