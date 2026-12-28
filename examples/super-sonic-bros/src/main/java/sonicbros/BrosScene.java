package sonicbros;

import com.openggf.mods.scene.DebuggableScene;
import com.openggf.mods.scene.ModScene;
import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneContext;
import sonicbros.input.Controls;
import sonicbros.sim.Rules;
import sonicbros.ui.BattleScreen;
import sonicbros.ui.Game;
import sonicbros.ui.HowToScreen;
import sonicbros.ui.MainMenu;
import sonicbros.ui.RecordsScreen;
import sonicbros.ui.RulesScreen;
import sonicbros.ui.SelectScreen;
import sonicbros.ui.Slot;
import sonicbros.ui.StageScreen;
import sonicbros.ui.TitleScreen;
import sonicbros.ui.VoiceClips;

/**
 * The whole game in one mod scene: it owns a {@link Game} (input, art, rules, slots) and
 * forwards each tick to the current screen.
 *
 * <p>Debug commands ({@link #debugJump}), for tests and the capture tool:
 * <ul>
 *   <li>{@code title}, {@code menu}, {@code rules}, {@code records}, {@code howto},
 *       {@code select}, {@code stage}: open that screen;</li>
 *   <li>{@code battle:<stage>:<fighter>[/c<level>],...[:<rule>...]}: start a battle at once on
 *       stage index {@code stage} with the listed fighters (roster ids; {@code /c5} makes a level
 *       5 CPU, otherwise a human on the next logical pad). Rules: {@code stock3}, {@code time2},
 *       {@code stamina150}, {@code items0..3}, {@code teams}, {@code super} (everyone starts
 *       Super), {@code seed<n>} (a fixed match seed, so a capture can be repeated) and {@code log}
 *       (write the match's KOs, monitors and damage to {@code matchlog.txt}).</li>
 * </ul>
 */
public final class BrosScene implements ModScene, DebuggableScene {
    private final VoiceClips clips;
    private Game game;

    public BrosScene() {
        this(VoiceClips.none());
    }

    /** @param clips the voice clips' lengths, measured when the mod registered */
    public BrosScene(VoiceClips clips) {
        this.clips = clips;
    }

    @Override public void enter(SceneContext ctx) {
        game = new Game(ctx, clips);
        game.jump(new TitleScreen(game));
    }

    @Override public void update(SceneContext ctx) {
        game.update();
    }

    @Override public void draw(SceneContext ctx, SceneCanvas canvas) {
        game.draw(canvas);
    }

    @Override public void exit(SceneContext ctx) {
        if (game == null) return;
        ctx.audio().stopMusic();
        game.records.save(ctx.storage());
    }

    /** The current screen's name, for tests. */
    public String screen() {
        return game == null || game.screen == null ? "" : game.screen.name();
    }

    /** The current battle, for tests (null outside one). */
    public BattleScreen battle() {
        return game != null && game.screen instanceof BattleScreen b ? b : null;
    }

    @Override public boolean debugJump(String command) {
        if (game == null) return false;
        switch (command) {
            case "title" -> { game.jump(new TitleScreen(game)); return true; }
            case "menu" -> { game.jump(new MainMenu(game)); return true; }
            case "rules" -> { game.jump(new RulesScreen(game)); return true; }
            case "records" -> { game.jump(new RecordsScreen(game)); return true; }
            case "howto" -> { game.jump(new HowToScreen(game)); return true; }
            case "select" -> { game.jump(new SelectScreen(game, null)); return true; }
            case "stage" -> { game.jump(new StageScreen(game)); return true; }
            case "classic" -> { game.jump(new sonicbros.ui.ClassicScreen(game, null)); return true; }
            default -> { }
        }
        if (command.startsWith("moves:")) {
            String[] p = command.split(":");
            int f = p.length > 1 ? game.roster.indexOf(p[1]) : -1;
            if (f < 0) return false;
            int row;
            try {
                row = p.length > 2 ? Integer.parseInt(p[2]) : 0;
            } catch (NumberFormatException bad) {
                return false;
            }
            game.jump(new sonicbros.ui.MovesScreen(game, f, row));
            return true;
        }
        if (!command.startsWith("battle:")) return false;
        String[] parts = command.split(":");
        if (parts.length < 3) return false;
        int stage;
        try {
            stage = Integer.parseInt(parts[1]);
        } catch (NumberFormatException bad) {
            return false;
        }
        if (!configureBattle(game, parts)) return false;
        game.jump(new BattleScreen(game, stage));
        return true;
    }

    static boolean configureBattle(Game game, String[] parts) {
        String[] who = parts[2].split(",", -1);
        if (who.length < 2 || who.length > 4) return false;
        Slot[] slots = new Slot[game.slots.length];
        for (int i = 0; i < slots.length; i++) slots[i] = new Slot();
        Rules rules = game.rules.copy();
        long seed = game.seed;
        boolean superForm = false, log = false;
        try {
            int humans = 0;
            for (int i = 0; i < who.length; i++) {
                String[] spec = who[i].split("/", -1);
                if (spec.length > 2 || (spec.length == 2 && !spec[1].startsWith("c"))) return false;
                int index = game.roster.indexOf(spec[0]);
                if (index < 0) return false;
                Slot s = slots[i];
                s.fighter = index;
                s.costume = 0;
                for (int j = 0; j < i; j++) if (slots[j].fighter == index) s.costume++;
                s.team = i % 2;
                if (spec.length > 1 && spec[1].startsWith("c")) {
                    s.kind = Slot.Kind.CPU;
                    s.cpuLevel = Integer.parseInt(spec[1].substring(1));
                } else {
                    s.kind = Slot.Kind.HUMAN;
                    s.device = humans++ == 0 ? Controls.LOGICAL_1 : Controls.LOGICAL_2;
                }
            }
            for (int i = 3; i < parts.length; i++) {
                String r = parts[i];
                if (r.startsWith("stock")) { rules.mode = Rules.Mode.STOCK; rules.stocks = Integer.parseInt(r.substring(5)); }
                else if (r.startsWith("time")) { rules.mode = Rules.Mode.TIME; rules.minutes = Integer.parseInt(r.substring(4)); }
                else if (r.startsWith("stamina")) { rules.mode = Rules.Mode.STAMINA; rules.stamina = Integer.parseInt(r.substring(7)); }
                else if (r.startsWith("items")) rules.itemFrequency = Integer.parseInt(r.substring(5));
                else if (r.equals("teams")) rules.teams = true;
                else if (r.equals("super")) superForm = true;
                else if (r.startsWith("seed")) seed = Long.parseLong(r.substring(4));
                else if (r.equals("log")) log = true;
            }
        } catch (NumberFormatException bad) {
            return false;
        }
        System.arraycopy(slots, 0, game.slots, 0, slots.length);
        game.rules.mode = rules.mode;
        game.rules.stocks = rules.stocks;
        game.rules.minutes = rules.minutes;
        game.rules.stamina = rules.stamina;
        game.rules.itemFrequency = rules.itemFrequency;
        game.rules.teams = rules.teams;
        game.seed = seed;
        game.debugSuper = superForm;
        game.debugLog = log;
        return true;
    }
}
