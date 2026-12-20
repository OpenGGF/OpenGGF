package starpost.ruins;

import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import starpost.core.Game;
import starpost.scene.PlayScreen;
import starpost.scene.Screen;
import starpost.scene.Shell;

/**
 * How the Ruins plug into the game (design doc §14): the valley's {@code ruins} doorway opens
 * the elevator (or chamber 1 before any elevator is reached), the Ruins' icons join the item
 * icons, and debug commands for captures.
 */
public final class RuinsSystem {
    private RuinsSystem() {
    }

    /** Called from {@code Systems.install} for every new play screen. */
    public static void install(Shell shell, PlayScreen play, Map<String, Consumer<Shell>> places) {
        shell.art.icons.addSource("ruins", new RuinsIcons());
        places.put("ruins", s -> enter(s, play));
    }

    /** The section, created (with a fresh seed) if a save predates the Ruins. */
    public static RuinsSection section(Game game) {
        RuinsSection section = game.section(RuinsSection.class);
        if (section == null) {
            section = new RuinsSection();
            game.sections.add(section);
        }
        if (section.seed == 0) {
            section.seed = game.rng.nextLong() | 1;
        }
        return section;
    }

    /** At the doorway: the elevator's floors once one is reached, otherwise straight in. */
    private static void enter(Shell shell, PlayScreen play) {
        RuinsSection section = section(shell.game);
        List<Integer> starts = RuinsRules.starts(section.deepest);
        if (starts.size() == 1) {
            shell.startRuinsAct(play,1);
            return;
        }
        String[] options = new String[starts.size() + 1];
        for (int i = 0; i < starts.size(); i++) {
            int c = starts.get(i);
            options[i] = c == 1
                    ? shell.t("ruins.chamber_option", Map.of("number", c))
                    : shell.t("ruins.chamber_landmark_option", Map.of(
                            "number", c, "name", shell.t("ruins.landmark." + c)));
        }
        options[starts.size()] = shell.t("ruins.not_now");
        shell.push(new RuinsMenu(shell.t("ruins.elevator_title"), options, choice -> {
            if (choice >= 0 && choice < starts.size()) {
                shell.startRuinsAct(play,starts.get(choice));
            }
        }));
    }

    /**
     * Debug: {@code ruins N} enters a native chamber; {@code ruins deepest N}
     * updates elevator progress and {@code ruins elevator} opens the doorway menu.
     */
    public static boolean debug(Shell shell, String[] p) {
        if (shell.game == null || p.length < 2) {
            return false;
        }
        Screen screen = shell.screen();
        switch (p[1]) {
            case "deepest" -> {
                section(shell.game).deepest = Integer.parseInt(p[2]);
                return true;
            }
            case "elevator" -> {
                if (screen instanceof PlayScreen play && play.places.get("ruins") != null) {
                    play.places.get("ruins").accept(shell);
                    return true;
                }
                return false;
            }
            default -> {
                int chamber = Math.max(1, Math.min(RuinsRules.CHAMBERS, Integer.parseInt(p[1])));
                if(!(screen instanceof PlayScreen play)) return false;
                shell.startRuinsAct(play,chamber);
                return true;
            }
        }
    }
}
