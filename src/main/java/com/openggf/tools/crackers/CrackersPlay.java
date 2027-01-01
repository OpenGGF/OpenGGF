package com.openggf.tools.crackers;

import com.openggf.game.crackers.CrackersGame;
import com.openggf.platform.PlatformRuntime;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** Desktop entry point or display-free side-stage comparison for the April prototype. */
public final class CrackersPlay {
    private static final String USAGE = """
            Usage: CrackersPlay <cartridge | .zip | .7z | -> [techno-tower | speed-slider] [--two-player] [--silent]
                   CrackersPlay <cartridge | .zip | .7z | -> [stage] [--two-player] --check <observations>
            With no stage, start at the logo. Enter is Start, including on the stage card.
            Arrows and Z/X/C control player one. WASD and Space control player two.
            In a field press Start, then an action button, to enter its side stage.
            Backspace rewinds. P freezes the window, R retries, Tab changes stage, T changes players.
            Home resets to the logo. Esc exits.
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
        CrackersGame.Stage stage = null;
        if (i < args.length && !args[i].startsWith("--")) {
            stage = switch (args[i++]) {
                case "techno-tower" -> CrackersGame.Stage.TECHNO_TOWER;
                case "speed-slider" -> CrackersGame.Stage.SPEED_SLIDER;
                default -> throw new IllegalArgumentException(USAGE);
            };
        }
        boolean two = false, silent = false;
        while (i < args.length) {
            if (args[i].equals("--two-player")) two = true;
            else if (args[i].equals("--silent")) silent = true;
            else break;
            i++;
        }
        if (stage == null && two) stage = CrackersGame.Stage.TECHNO_TOWER;
        Path check = null;
        if (i != args.length) {
            if (i + 2 != args.length || !args[i].equals("--check")) throw new IllegalArgumentException(USAGE);
            check = Path.of(args[i + 1]);
        }

        CrackersGame game;
        try (var source = args[0].equals("-") ? System.in
                : PlatformRuntime.hostOrDesktop().localCartridges().open(Path.of(args[0]))) {
            game = CrackersGame.open(source);
        }
        if (check != null) {
            try (var in = Files.newBufferedReader(check)) {
                System.out.println(game.check(stage == null ? CrackersGame.Stage.TECHNO_TOWER : stage, two, in));
            }
            return;
        }
        if (stage != null) game.start(stage, two);
        System.out.print(USAGE);
        new CrackersWindow(game, silent).run();
    }
}
