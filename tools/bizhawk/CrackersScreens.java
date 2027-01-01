// Generate controller inputs and screen checks for CrackersLinkProbe --screens (#1866).
// Run as a Java 25 source file. Input is the verified cartridge on stdin.
// See tools/bizhawk/README.md for the steady pictures and transition sweep.
// The native core compares its own output. No state passes from it to the game.
import com.openggf.game.crackers.CrackersGame;
import com.openggf.graphics.color.DisplayColorExpansion;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Arrays;

import static com.openggf.game.crackers.CrackersGame.*;

public final class CrackersScreens {
    private final CrackersGame game;
    private final boolean transitions;
    private final int[] pad = new int[19_000];
    private final String[] check = new String[pad.length];
    private int end;

    private CrackersScreens(CrackersGame game, boolean transitions) {
        this.game = game;
        this.transitions = transitions;
    }

    public static void main(String[] args) throws Exception {
        boolean transitions = args.length == 3 && args[2].equals("--with-transitions");
        if (args.length != 2 && !transitions) {
            throw new IllegalArgumentException("<route> <new file> [--with-transitions]");
        }
        var run = new CrackersScreens(CrackersGame.open(System.in), transitions);
        switch (args[0]) {
            case "circuit", "pair" -> run.circuit(args[0]);
            case "option" -> run.option();
            case "rainbow" -> run.field(false);
            case "electric" -> run.field(true);
            case "pause", "tower-time", "slider-time" -> run.side(args[0]);
            case "tower-1", "tower-2", "tower-3", "tower-4", "tower-5" ->
                    run.attraction(Integer.parseInt(args[0].substring(6)));
            default -> throw new IllegalArgumentException(
                    "Expected circuit, pair, option, rainbow, electric, pause, tower-time, slider-time or tower-1 through tower-5");
        }
        try (var out = Files.newBufferedWriter(Path.of(args[1]), StandardOpenOption.CREATE_NEW)) {
            out.write("buttons scene rgb\n");
            for (int i = 0; i <= run.end; i++) {
                out.write(run.pad[i] + " " + (run.check[i] == null ? "- -" : run.check[i]) + "\n");
            }
        }
    }

    private void hold(int from, int through, int mask) {
        for (int i = from; i <= through; i++) pad[i] |= mask;
    }

    private void sample(int display, String kind) {
        int hash = Arrays.hashCode(game.pixels(DisplayColorExpansion.LIMITED));
        if (check[display] != null) throw new AssertionError("Overlapping samples at " + display);
        check[display] = kind + " " + hash;
        end = Math.max(end, display);
    }

    private void expect(Mode mode) {
        if (game.mode() != mode) throw new AssertionError("Expected " + mode + ", found " + game.location());
    }

    private void tick(int input) throws Exception {
        game.step(pad[input] & 0xFF, pad[input] >>> 8);
    }

    // Zero-based display indices from power-on on BizHawk 2.11. The native
    // reloads in the gaps do not poll gameplay. Compare the first completed
    // title and menu pictures once the cartridge has prepared both planes.
    private void menu(int choice) throws Exception {
        pad[60] = pad[61] = START;
        for (int row = 0; row < choice; row++) pad[79 + 2 * row] = BUTTON_DOWN;
        pad[86] = START;
        for (int i = 13; i <= 68; i++) {
            tick(i);
            if (i <= 60) sample(i, "logo");
        }
        expect(Mode.TITLE);
        for (int i = 77; i < 86; i++) {
            tick(i);
            if (i < 85) sample(i + 1, "title");
        }
        tick(86);
    }

    private void option() throws Exception {
        menu(2);
        expect(Mode.SOUND_TEST);
        pad[92] = BUTTON_RIGHT;
        pad[95] = pad[120] = A;
        pad[109] = BUTTON_UP;
        pad[118] = BUTTON_LEFT;
        pad[130] = START;
        for (int i = 87; i < 130; i++) {
            tick(i);
            if (i >= 88) sample(i, "option");
        }
        tick(130);
        expect(Mode.TITLE);
        sample(145, "return");
    }

    private void select(int direction) throws Exception {
        menu(3);
        expect(Mode.SELECT);
        pad[92] = direction;
        pad[95] = START;
        for (int i = 89; i < 95; i++) {
            tick(i);
            // New labels can appear while the selector strip still
            // shows the old column. Compare that handoff separately.
            if (i + 1 == 92 && direction == BUTTON_RIGHT) {
                if (transitions) sample(i + 1, "column");
            } else if (i < 94) sample(i + 1, "selector");
        }
        tick(95);
    }

    private void field(boolean electric) throws Exception {
        select(electric ? BUTTON_RIGHT : 0);
        expect(Mode.FIELD);
        hold(165, 224, BUTTON_RIGHT);
        hold(225, 376, BUTTON_RIGHT | BUTTON_DOWN);
        hold(377, 416, BUTTON_LEFT);
        hold(417, 606, BUTTON_UP);
        hold(617, 781, BUTTON_LEFT | A);
        hold(782, 891, BUTTON_DOWN);
        hold(892, 1070, BUTTON_LEFT | B);
        hold(1082, 1190, BUTTON_RIGHT);
        hold(1192, 1430, BUTTON_RIGHT | BUTTON_DOWN);
        hold(1432, 1503, BUTTON_DOWN);
        hold(1506, 1540, BUTTON_LEFT);
        hold(1542, 1740, BUTTON_LEFT | BUTTON_UP);
        for (int i = electric ? 111 : 110; i < 1779; i++) {
            tick(i);
            sample(i + 1, electric ? "electric" : "rainbow");
        }
        // Reopen the menu after resuming. Only the second pause
        // exits, so each run also tests the normal field continuation.
        pad[1782] = pad[1833] = pad[1890] = START;
        pad[1903] = C;
        for (int i = 1779; i <= 1903; i++) {
            tick(i);
            if (i == 1903) continue;
            expect(Mode.FIELD);
            if (sliding(i, 1782, 1833) || i >= 1890 && i <= 1894 || pad[i + 1] == C) {
                if (transitions) sample(i + 1, "field-slide");
            } else sample(i + 1, game.paused() ? "field-pause" : "field-resume");
        }
        expect(Mode.CARD);
        if (game.stage() != (electric ? Stage.TECHNO_TOWER : Stage.SPEED_SLIDER)) {
            throw new AssertionError("Wrong field exit");
        }
        int opening = 1903 + (electric ? 88 : 106);
        int start = 2110;
        pad[start] = START;
        stageCard(opening, start);
        hold(2240, 2450, BUTTON_RIGHT);
        for (int i = start + 69; i <= 2580; i++) {
            tick(i);
            expect(Mode.PLAY);
            sample(i + 1, "from-field");
        }
    }

    private void stageCard(int opening, int start) throws Exception {
        expect(Mode.CARD);
        for (int i = opening; i < start + 69; i++) {
            if (i > opening) tick(i);
            if (i == start - 1 && !game.awaitingStart()) throw new AssertionError("Missing card prompt");
            if (game.awaitingStart()) sample(i, "card");
            else if (transitions) sample(i, "sweep");
        }
    }

    // sub_F374 and sub_F390 move the window four positions. A visible
    // picture can straddle the change as well as the art restoration.
    private static boolean sliding(int i, int pause, int resume) {
        return i >= pause && i <= pause + 4 || i >= resume - 1 && i <= resume + 4;
    }

    // Exercise all four Tower palettes and the first alias. Opening
    // Level Select promptly also leaves time to reach the upper rows.
    private void attraction(int row) throws Exception {
        pad[19] = START;
        pad[41] = pad[43] = pad[45] = BUTTON_DOWN;
        pad[48] = START;
        pad[54] = BUTTON_RIGHT;
        for (int i = 0; i < row; i++) pad[56 + 2 * i] = BUTTON_UP;
        pad[67] = START;
        for (int i = 13; i <= 27; i++) tick(i);
        expect(Mode.TITLE);
        for (int i = 40; i <= 48; i++) tick(i);
        expect(Mode.SELECT);
        for (int i = 53; i <= 67; i++) tick(i);
        pad[250] = START;
        stageCard((row & 3) == 0 ? 149 : 148, 250);
        hold(380, 744, BUTTON_RIGHT);
        for (int i = 319; i < 805; i++) {
            tick(i);
            expect(Mode.PLAY);
            sample(i + 1, "attraction");
        }
    }

    // Stay in one cartridge session across the four playable maps.
    // A timed-out Tower sends the pair into Rainbow Field. After
    // Slider's timer, Electric Field leads to the next Tower palette.
    private void circuit(String route) throws Exception {
        side(route);
        leaveField(12648, 12650, 12660);
        pad[12930] = START;
        // The two-player game enters Speed Slider via Rainbow Field.
        // Both players can run under the last drawn foreground row.
        if (route.equals("pair")) hold(12700, 16839, BUTTON_RIGHT | (BUTTON_RIGHT << 8));
        stageCard(12766, 12930);
        for (int i = 12999; i < 17608; i++) {
            tick(i);
            if (i < 17607) sample(i + 1, game.mode() == Mode.RESULT ? "slider-result" : "slider");
        }
        expect(Mode.RESULT);
        tick(17608);
        leaveField(17624, 17695, 17705);
        pad[17970] = START;
        stageCard(17793, 17970);
        hold(18160, 18480, BUTTON_RIGHT);
        for (int i = 18039; i < 18680; i++) {
            tick(i);
            expect(Mode.PLAY);
            sample(i + 1, "tower-again");
        }
    }

    private void leaveField(int first, int pause, int exit) throws Exception {
        expect(Mode.FIELD);
        pad[pause] = START;
        pad[exit] = A;
        for (int i = first; i <= exit; i++) {
            tick(i);
            if (i < pause || i > pause + 4 && i < exit - 1) sample(i + 1, "crossing");
            else if (i < exit && transitions) sample(i + 1, "field-slide");
        }
        expect(Mode.CARD);
    }

    private void side(String route) throws Exception {
        boolean slider = route.equals("slider-time");
        boolean pause = route.equals("pause");
        if (slider) select(BUTTON_UP);
        else menu(route.equals("pair") ? 1 : 0);
        expect(Mode.CARD);
        int opening = slider ? 195 : 168;
        int start = slider ? 275 : 245;
        int play = start + 69;
        pad[start] = START;
        if (pause) {
            hold(340, 399, BUTTON_RIGHT);
            pad[410] = pad[458] = START;
            hold(421, 440, BUTTON_DOWN);
        }
        stageCard(opening, start);
        int field = slider ? 4953 : 12603;
        for (int i = play; i < (pause ? 505 : field); i++) {
            tick(i);
            if (pause && sliding(i, 410, 458)) {
                if (transitions) sample(i + 1, "slide");
            } else if (i < field - 1) {
                sample(i + 1, game.mode() == Mode.RESULT ? "result" : game.paused() ? "paused" : "play");
            }
        }
        if (pause) {
            expect(Mode.PLAY);
            return;
        }
        expect(Mode.RESULT);
        tick(field);
        expect(Mode.FIELD);
        for (int i = field + (slider ? 16 : 15); i < field + 45; i++) {
            tick(i);
            sample(i + 1, "next-field");
        }
    }
}
