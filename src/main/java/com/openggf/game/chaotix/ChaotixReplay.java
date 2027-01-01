package com.openggf.game.chaotix;

import java.io.BufferedReader;
import java.io.IOException;

import static com.openggf.game.chaotix.ChaotixInspector.word;

/** Play a cold Isolated Island run. Only the physical pad and start action enter the game. */
final class ChaotixReplay {
    private static final String[] FIELDS = {
            "routine", "x", "y", "vx", "vy", "speed", "pull", "angle", "direction", "status",
            "motion", "frame", "sheet/flags", "size", "scale X", "scale Y", "mapping", "pad", "pressed", "held", "speed shoes"
    };
    private final ChaotixIsland game;
    private int display = -1;
    private int previous = -1;
    private int inputs;
    private boolean started;
    private int contact;

    ChaotixReplay(ChaotixIsland game) {
        this.game = game;
    }

    String compare(BufferedReader rows) throws IOException {
        String line;
        while ((line = rows.readLine()) != null) {
            String[] fields = line.split(" ", -1);
            try {
                switch (fields[0]) {
                    case "spin" -> opening(fields, false);
                    case "start" -> opening(fields, true);
                    case "end" -> {
                        if (fields.length != 3 || game.elapsed == 0 || inputs != word(fields[1])
                                || game.elapsed != word(fields[2]) || rows.readLine() != null) {
                            throw new IOException("Invalid island replay totals");
                        }
                        String goal = contact == 0 ? "no sign contact" : "sign at update " + contact;
                        return "Matched %d controller updates for both players, camera, rings and timer, %s%n"
                                .formatted(game.elapsed, goal);
                    }
                    default -> check(fields);
                }
            } catch (NumberFormatException e) {
                throw new IOException("Invalid number after island poll " + inputs, e);
            }
        }
        throw new IOException("Truncated island replay");
    }

    // Check the controller sequence without using either observation clock
    // for gameplay. Two polls may share a display or be several apart.
    private void poll(String input, String tick) throws IOException {
        int next = word(input), counter = word(tick);
        if (next < display || previous >= 0 && counter != ((previous + 1) & 65535)) {
            throw new IOException("Invalid island poll after display " + display);
        }
        display = next;
        previous = counter;
        inputs++;
    }

    private static int buttons(String field) throws IOException {
        int pad = word(field);
        if (pad > 127) throw new IOException("Invalid island controller");
        return pad;
    }

    private void opening(String[] fields, boolean start) throws IOException {
        if (started || fields.length != (start ? 4 : 3)) throw new IOException("Invalid launch action");
        poll(fields[1], fields[2]);
        game.spin();
        if (start) {
            game.start(buttons(fields[3]));
            started = true;
        }
    }

    private void check(String[] fields) throws IOException {
        if (!started || fields.length != 8 + 2 * FIELDS.length) throw new IOException("Expected both island players");
        poll(fields[0], fields[1]);
        game.step(buttons(fields[2]));
        check(fields, 3, "camera X", game.cameraX);
        check(fields, 4, "camera Y", game.cameraY);
        check(fields, 5, "rings", game.objects.balance);
        check(fields, 6, "time", game.timer);
        check(fields, 7, "sign", game.objects.cleared() ? 1 : 0);
        if (game.objects.cleared() && contact == 0) contact = game.elapsed;
        player(fields, 8, "P1 ", game.first);
        player(fields, 8 + FIELDS.length, "P2 ", game.second);
    }

    private void player(String[] fields, int start, String name, ChaotixPlayer p) throws IOException {
        int[] actual = {p.routine, p.x, p.y, p.vx, p.vy, p.speed, p.pull, p.angle, p.direction, p.status,
                p.motion, p.frame, (p.type.sheet << 8) | p.flips, (p.width << 8) | p.height,
                p.scale, p.scale, p.mapping, p.pad.current, p.pad.pressed, p.pad.held, p.shoes};
        for (int j = 0; j < actual.length; j++) check(fields, start + j, name + FIELDS[j], actual[j]);
    }

    private void check(String[] fields, int index, String name, int actual) throws IOException {
        int expected = Integer.parseInt(fields[index]);
        if (actual != expected) {
            throw new IOException("Display %d, update %d, %s expected %d, calculated %d"
                    .formatted(display, game.elapsed, name, expected, actual));
        }
    }
}
