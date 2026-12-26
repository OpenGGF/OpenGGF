package starpost.scene;

import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneDraw;
import com.openggf.mods.scene.SceneSprite;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import starpost.core.Calendar;
import starpost.core.Game;
import starpost.core.Item;
import starpost.ui.Text;

/**
 * The night: the shipping signpost spins like the end of an act and the day's tally counts up
 * (each shipped item, then the total), then the next morning's title card. The game saves here.
 */
public final class DayEndScreen implements Screen {
    private static final int COUNT_TICKS = 6;
    /**
     * The tally's heading for every farmer, in Sonic & Knuckles' ending-credits lettering: a cheerful
     * line about the haul. Sonic 1's act-clear "SONIC HAS PASSED" read as a death notice out of context.
     */
    public static final String HEADING = "NICE HARVEST!";

    private final boolean fainted;
    private final List<Item> items = new ArrayList<>();
    private final List<Integer> counts = new ArrayList<>();
    private int paid;
    /** Rings dropped by fainting (shown under the heading). */
    private int lost;
    private long started;
    private long phaseAt;
    private boolean applied;

    public DayEndScreen(boolean fainted) {
        this.fainted = fainted;
    }

    @Override
    public void enter(Shell shell) {
        if (applied) return;
        applied = true;
        Game game = shell.game;
        for (Map.Entry<String, Integer> e : game.shipping.entrySet()) {
            items.add(game.item(e.getKey()));
            counts.add(e.getValue());
        }
        int before = game.rings;
        paid = game.sleep(fainted);
        lost = Math.max(0, before + paid - game.rings);
        shell.clearToasts();   // the world's last toasts and pickups belong to the day that ended
        shell.save();
        started = shell.ticks;
        phaseAt = shell.ticks;
        shell.music.want("s1", Music.S1_GOT_THROUGH);
        shell.sfx(Sfx.SIGNPOST);
    }

    private long age(Shell shell) {
        return shell.ticks - phaseAt;
    }

    @Override
    public void update(Shell shell) {
        long age = age(shell);
        boolean skip = shell.in.confirm || shell.in.act;
        long done = 60 + (items.size() + 1) * COUNT_TICKS * 4L;
        if (age == done) {
            shell.sfx(paid > 0 ? Sfx.PERFECT : Sfx.SWITCH);
        }
        if (age > done + 60 || skip && age > 20) {
            shell.go(morningSequence(shell));
        }
    }

    static Screen morningSequence(Shell shell) {
        java.util.function.Supplier<Screen> morning = () -> new MorningCard(() -> new PlayScreen(shell));
        return LevelUpScreen.chain(shell, YearEndScreen.due(shell.game)
                ? () -> new YearEndScreen(morning) : morning);
    }

    @Override
    public void draw(Shell shell, SceneCanvas canvas) {
        Game game = shell.game;
        int w = canvas.width(), h = canvas.height();
        canvas.drawBackdrop(shell.art.season(game.calendar.season()).backdrop(2), 0, 0, w, h, 8, started * 0.5,
                shell.ticks);
        canvas.fill(0, 0, w, h, 0x60000010);
        long age = age(shell);
        // The signpost spins (Map_Sign 0 Robotnik, 1-3 turning), slowing to a stop on the hero's face (4).
        int frame = age < 60 ? (int) (age / Math.max(1, 2 + age / 12) % 4) : 4;   // Map_Sign 4: the hero's face
        if (frame < shell.art.signpost.frameCount()) {
            SceneSprite sign = shell.art.signpost.frame(frame);
            canvas.draw(sign, w / 2f, 64, SceneDraw.plain().withScale(1));
        }
        int listY = 118;
        var m = shell.messages();
        if (fainted) {
            Text.centred(canvas, shell.t("dayend.passed_out", Map.of("farmer",
                    starpost.core.Msg.farmerName(m, game.farmer))), 96, Text.YELLOW);
            Text.centred(canvas, lost > 0
                    ? shell.t("dayend.dropped_rings", Map.of("rings", lost))
                    : shell.t("dayend.half_momentum"), 108, Text.RED);
            listY = 122;
        } else {
            // The ending-credits letters are clear around each stroke, so they sit straight on the sky.
            shell.art.creditsFont.centred(canvas, shell.t("dayend.heading"), 94, SceneDraw.plain());
        }
        int y = listY;
        int total = 0;
        for (int i = 0; i < items.size() && y < h - 30; i++) {
            long shown = age - 60 - i * COUNT_TICKS * 4L;
            if (shown < 0) {
                break;
            }
            Item item = items.get(i);
            int value = game.sellPrice(item) * counts.get(i);
            total += value;
            Text.shadow(canvas, Text.fit(canvas, starpost.core.Msg.itemName(m, item), 170), w / 2 - 140, y, Text.WHITE);
            Text.right(canvas, shell.t("dayend.count", Map.of("count", counts.get(i))), w / 2 + 70, y, Text.GREY);
            Text.right(canvas, Integer.toString(value), w / 2 + 140, y, Text.WHITE);
            y += 12;
        }
        if (!items.isEmpty() && age > 60 + items.size() * COUNT_TICKS * 4L) {
            Text.shadow(canvas, shell.t("dayend.total"), w / 2 - 140, y + 6, Text.YELLOW);
            Text.right(canvas, shell.t("ui.rings_count", Map.of("count", paid)), w / 2 + 140, y + 6, Text.YELLOW);
        }
        if (items.isEmpty() && age > 60) {
            Text.centred(canvas, shell.t("dayend.nothing_shipped"), listY, Text.GREY);
        }
    }
}
