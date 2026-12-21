package tractor;

import com.openggf.mods.run.RunHandle;
import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneDraw;
import com.openggf.mods.scene.SceneImage;
import com.openggf.mods.scene.SceneSprite;

import java.util.ArrayDeque;

import static tractor.Pixels.*;

/** Six little steel teeth tumble out of a broken row. All positions follow the level camera. */
final class Scrap {
    private record Row(int x, int y, int born) { }
    private final ArrayDeque<Row> rows = new ArrayDeque<>();
    private final SceneSprite[] teeth = new SceneSprite[8];
    private int tick;
    private int count;

    Scrap() {
        var p = new Pixels(16);
        p.stamp(-4, -6,
                "....#....", "...#w#...", "...#l#...", "..#wls#..",
                "..#wls#..", ".#wwlls#.", ".#wlssd#.", ".#wlssd#.",
                "#wwlssdd#", "#wwlllll#", "#sdsdsdd#", ".#######.");
        var temp = new int[16 * 16];
        for (int i = 0; i < teeth.length; i++) {
            teeth[i] = new SceneSprite(SceneImage.streaming(16, 16), 8, 8);
            p.turnInto(teeth[i].image(), temp, i * 32, false, false, 19);
        }
    }

    int count() { return count; }

    void reset() {
        tick = count = 0;
        rows.clear();
    }

    boolean hit(int x, int y) {
        boolean first = rows.isEmpty() || rows.getLast().born() != tick;
        count++;
        if (rows.size() == 6) rows.removeFirst();
        rows.addLast(new Row(x, y, tick));
        return first;
    }

    void step() {
        tick++;
        while (!rows.isEmpty() && tick - rows.getFirst().born() > 36) rows.removeFirst();
    }

    void draw(SceneCanvas c, RunHandle.Viewport view, Crew crew) {
        if (view == null || rows.isEmpty()) return;
        for (var row : rows) {
            int t = tick - row.born();
            int x = row.x() - view.left(), y = row.y() - view.top();
            if (t < 10) crew.sparks(c, x, y, t);
            for (int i = 0; i < 6; i++) {
                int dx = (2 * i - 5) * (t + 3);
                int dy = t * t / 5 - (4 + i * 7 % 4) * t;
                int spin = (i + (i < 3 ? -t : t) / 2) & 7;
                c.draw(teeth[spin], x + dx, y + dy, SceneDraw.plain());
            }
        }
    }
}
