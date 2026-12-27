package slaytherobotnik.scene;

import com.openggf.mods.scene.DebuggableScene;
import com.openggf.mods.scene.ModScene;
import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneContext;
import java.util.List;
import slaytherobotnik.art.Art;
import slaytherobotnik.content.Content;
import slaytherobotnik.run.Run;
import slaytherobotnik.ui.SmallFont;

/**
 * The startup scene: owns the {@link Shell} and forwards the engine's calls to it. The
 * assets arrive as bytes read during registration (mod files are only open then).
 */
public final class SlayScene implements ModScene, DebuggableScene {
    private final byte[] fontText;
    private final byte[] iconText;
    private final byte[] cardText;
    private final byte[] relicText;
    private Shell shell;

    public SlayScene(byte[] fontText, byte[] iconText, byte[] cardText, byte[] relicText) {
        this.fontText = fontText;
        this.iconText = iconText;
        this.cardText = cardText;
        this.relicText = relicText;
    }

    @Override
    public void enter(SceneContext ctx) {
        SmallFont font = new SmallFont(fontText);
        Art art = new Art(ctx, iconText, cardText, relicText);
        shell = new Shell(ctx, font, art, Content.build());
        shell.goNow(new TitleScreen());
    }

    @Override
    public void update(SceneContext ctx) {
        shell.update();
    }

    @Override
    public void draw(SceneContext ctx, SceneCanvas canvas) {
        shell.draw(canvas);
    }

    @Override
    public void exit(SceneContext ctx) {
        if (shell != null) {
            try { shell.flushPersistence(); shell.saveProfile(); }
            finally { shell.art.close(); }
        }
    }

    /**
     * Starts a run and jumps straight into one room, for screenshot tools and debugging:
     * {@code "sonic:42:fight:hcz:big_shaker"} or {@code "tails:7:event:event:slot_machine"}
     * (character, seed, then {@code fight} or {@code event} and the id, or {@code room} and a
     * room type such as {@code Shop:2} for a shop in act 2). A fight or event id may be followed
     * by {@code +}-separated set-up: card ids (a trailing {@code *} upgrades a fight's card),
     * {@code relic:} ids, and for a fight {@code deck} to empty the starting deck first. Any
     * fight, event or room may add {@code rings:N} to stage the ring count at N (a room otherwise
     * adds 300 rings to spend); a trailing {@code @act:floor:column} places the room that far into an act.
     * Also {@code "compendium:2"},
     * {@code "kill"} to defeat every enemy in the current fight, or {@code "die"} to lose it.
     * Returns false, changing nothing, for a command it cannot read.
     */
    @Override
    public boolean debugJump(String command) {
        if (command.equals("kill") || command.equals("die")) {
            if (!(shell.run != null && shell.run.room() instanceof slaytherobotnik.run.CombatRoom)) {
                return false; // not in a fight
            }
        } else if (!command.matches("compendium(:\\d+)?|[a-z]+:-?\\d+:(fight|event|start|map|room):.*")) {
            return false;
        }
        if (command.equals("kill") && shell.run != null
                && shell.run.room() instanceof slaytherobotnik.run.CombatRoom room) {
            // Defeat every enemy in the current fight (to see deaths and the victory flow).
            for (slaytherobotnik.core.Enemy e : room.combat().activeEnemies()) {
                room.combat().loseHp(e, e.hp());
            }
            room.combat().checkVictory();
            return true;
        }
        if (command.equals("die") && shell.run != null
                && shell.run.room() instanceof slaytherobotnik.run.CombatRoom room) {
            // Lose the current fight (to see the game over screen).
            room.combat().loseHp(room.combat().player(), room.combat().player().hp());
            return true;
        }
        if (command.startsWith("compendium")) {
            // "compendium:N" opens the compendium on tab N.
            String[] c = command.split(":");
            shell.goNow(new CompendiumScreen(c.length > 1 ? Integer.parseInt(c[1]) : 0));
            return true;
        }
        // "...@3:14:2" stands the room 14 floors into act 3, column 2 (HUD floor and map position).
        int[] at = null;
        int split = command.indexOf('@');
        if (split > 0 && command.substring(split + 1).matches("\\d+:\\d+:\\d+")) {
            String[] a = command.substring(split + 1).split(":");
            at = new int[] {Integer.parseInt(a[0]), Integer.parseInt(a[1]), Integer.parseInt(a[2])};
            command = command.substring(0, split);
        }
        String[] parts = command.split(":", 4);
        Run run;
        try {
            run = Run.start(shell.catalog, parts[0], Long.parseLong(parts[1]));
            if (parts[2].equals("fight")) {
                // "knuckles:7:fight:hcz:big_shaker+deck+knuckles:echidna_pride*+relic:chaos_emerald" sets the
                // run up first: "deck" empties the starting deck, a card id adds that card (upgraded
                // with a trailing '*') and "relic:" ids are obtained. For staged screenshots and footage.
                String[] extras = parts[3].split("\\+");
                for (int i = 1; i < extras.length; i++) {
                    String extra = extras[i];
                    if (extra.startsWith("rings:")) {
                        stageRings(run.state(), extra);
                    } else if (extra.equals("deck")) {
                        for (slaytherobotnik.core.Card card : List.copyOf(run.state().deck())) {
                            run.state().deck().remove(card);
                        }
                    } else if (extra.startsWith("relic:")) {
                        run.state().obtainRelic(extra);
                    } else {
                        boolean upgraded = extra.endsWith("*");
                        String id = upgraded ? extra.substring(0, extra.length() - 1) : extra;
                        run.state().addCard(new slaytherobotnik.core.Card(shell.catalog.card(id), upgraded));
                    }
                }
                run.enterFight(extras[0]);
            } else if (parts[2].equals("start")) {
                // "tails:7:start:" is the new run's Tornado start, where Run.start leaves it.
                run.room();
            } else if (parts[2].equals("map")) {
                run.skipToMap(Integer.parseInt(parts[3]));
            } else if (parts[2].equals("room")) {
                // "sonic:7:room:Shop:2" enters a Shop / Rest / Treasure room, optionally in act 2, with
                // 300 more rings to spend; "...:room:Shop+rings:250" stages exactly 250 instead.
                String[] roomExtras = parts[3].split("\\+");
                String[] room = roomExtras[0].split(":");
                if (room.length > 1) {
                    run.state().setPosition(Integer.parseInt(room[1]), run.state().floor(), run.state().actFloor(),
                            run.state().nodeX());
                }
                if (roomExtras.length > 1 && roomExtras[1].startsWith("rings:")) {
                    stageRings(run.state(), roomExtras[1]);
                } else {
                    run.state().gainRings(300);
                }
                run.enterRoom(room[0]);
            } else {
                // "sonic:7:event:event:collector+relic:big_ring+curse:lost_rings" hands the run those relics
                // (ids starting "relic:") and cards first.
                String[] extras = parts[3].split("\\+");
                for (int i = 1; i < extras.length; i++) {
                    if (extras[i].startsWith("rings:")) {
                        stageRings(run.state(), extras[i]);
                    } else if (extras[i].startsWith("relic:")) {
                        run.state().obtainRelic(extras[i]);
                    } else {
                        run.state().addCard(new slaytherobotnik.core.Card(shell.catalog.card(extras[i])));
                    }
                }
                run.state().setPosition(shell.catalog.event(extras[0]).acts().stream().min(Integer::compare).orElse(1),
                        run.state().floor(), run.state().actFloor(), run.state().nodeX());
                run.enterEvent(extras[0]);
            }
            if (at != null) {
                run.state().setPosition(at[0], (at[0] - 1) * 16 + at[1], at[1], at[2]);
            }
        } catch (IllegalArgumentException invalidRequest) {
            return false;
        }
        shell.attach(run);
        shell.goNow(new RunScreen());
        return true;
    }

    /** Debug-jump set-up "rings:N": gains or pays the difference so the run holds exactly N rings. */
    private static void stageRings(slaytherobotnik.core.RunState state, String extra) {
        int target = Integer.parseInt(extra.substring("rings:".length()));
        if (target > state.rings()) {
            state.gainRings(target - state.rings());
        } else {
            state.spendRings(state.rings() - target);
        }
    }

    /** The shell, for tests that drive the scene directly. */
    public Shell shell() {
        return shell;
    }
}
