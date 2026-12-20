package slaytherobotnik.scene;

import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneDraw;
import com.openggf.mods.scene.SceneImage;
import com.openggf.mods.scene.SceneSprite;
import com.openggf.mods.scene.SceneSpriteSet;
import java.util.List;
import slaytherobotnik.core.RoomType;
import slaytherobotnik.core.TextKeys;
import slaytherobotnik.map.ActMap;
import slaytherobotnik.map.MapNode;
import slaytherobotnik.run.Run;
import slaytherobotnik.ui.Colors;
import slaytherobotnik.ui.Lettering;
import slaytherobotnik.ui.Ease;
import slaytherobotnik.ui.Gfx;
import slaytherobotnik.ui.Hotspots;
import slaytherobotnik.ui.SmallFont;

/**
 * The act map, left to right through the zone, with the boss at the far right. Floors are
 * columns and the map's lanes are rows; behind it scrolls a zoomed-out render of the act's
 * level from the ROM (or the zone's drawn backdrop when the game cannot render one). On the
 * map room it lets the player pick the next node; elsewhere ({@code peek}) it is a read-only
 * overlay.
 */
final class MapView implements RunScreen.RoomView {
    /** Horizontal distance between floors and vertical distance between lanes. */
    private static final int FLOOR_STEP = 40;
    private static final int LANE_STEP = 24;
    private static final int LEFT_PAD = 30;
    private static final int LEGEND_H = 16;
    /** Distance one wheel notch (or, on the read-only map, one left/right press) scrolls. */
    private static final int SCROLL_STEP = 80;
    private final boolean peek;
    private final Hotspots spots = new Hotspots();
    private float scroll = Float.NaN;
    private float targetScroll;
    /** The floor the view last centred on; a change re-centres it. */
    private int followedFloor = Integer.MIN_VALUE;
    /** A picked room the hero is hopping to (its spot id), and how far through the hop it is. */
    private static final int HOP_TICKS = 26;
    private String hopTarget;
    /** The room under the cursor this frame; the legend strip describes it instead of covering the map. */
    private String focusRoom;
    private int hopTicks;

    MapView(boolean peek) {
        this.peek = peek;
    }

    /** Screen y of lane 0; the seven lanes are centred between the HUD and the legend strip. */
    private int laneTop(Shell shell) {
        int area = shell.height() - RunScreen.HUD_HEIGHT - LEGEND_H;
        return RunScreen.HUD_HEIGHT + (area - (ActMap.WIDTH - 1) * LANE_STEP) / 2;
    }

    /** World x of a floor; floor 15 is the boss. */
    private static int floorX(int floor) {
        return LEFT_PAD + floor * FLOOR_STEP + (floor >= Run.BOSS_FLOOR ? 24 : 0);
    }

    private int worldWidth() {
        return floorX(Run.BOSS_FLOOR) + 60;
    }

    private int maxScroll(Shell shell) {
        return Math.max(0, worldWidth() - shell.width());
    }

    private float clampScroll(Shell shell, float x) {
        return Math.max(0, Math.min(maxScroll(shell), x));
    }

    private int screenX(int worldX) {
        return worldX - Math.round(scroll);
    }

    /** Node jitter is generated for a vertical map, so its axes swap here. */
    private int nodeScreenX(MapNode n) {
        return screenX(floorX(n.y()) + n.offsetY());
    }

    private int nodeScreenY(Shell shell, MapNode n) {
        return laneTop(shell) + n.x() * LANE_STEP + n.offsetX() / 2;
    }

    private int bossX() {
        return screenX(floorX(Run.BOSS_FLOOR));
    }

    private int bossY(Shell shell) {
        return laneTop(shell) + (ActMap.WIDTH - 1) * LANE_STEP / 2;
    }

    private void layout(Shell shell) {
        spots.clear();
        if (peek) {
            return;
        }
        Run run = shell.run;
        for (MapNode n : run.reachableNodes()) {
            spots.add("node" + n.x() + "_" + n.y(), nodeScreenX(n) - 8, nodeScreenY(shell, n) - 8, 17, 17);
        }
        if (run.bossReachable()) {
            spots.add("boss", bossX() - 26, bossY(shell) - 20, 52, 40);
        }
    }

    @Override
    public void update(Shell shell, RunScreen screen) {
        Run run = shell.run;
        int focusFloor = Math.max(0, run.state().actFloor());
        // Follow the player when they move on (or steer between nodes with the keys); between
        // moves the wheel's position stands, so they can look ahead to the boss and back again.
        boolean steering = !peek && shell.in.anyDirection();
        if (focusFloor != followedFloor || steering) {
            followedFloor = focusFloor;
            targetScroll = clampScroll(shell, floorX(focusFloor) - 90);
        }
        if (Float.isNaN(scroll)) {
            scroll = peek ? targetScroll : Math.max(0, targetScroll - 40);
        }
        // Wheel down (towards the player) runs on towards the boss. Steps add to the target, not
        // the eased position, so a quick spin travels as far as its notches say.
        int step = -shell.in.mouse.wheel();
        if (peek) {
            step += (shell.in.right ? 1 : 0) - (shell.in.left ? 1 : 0);
        }
        if (step != 0) {
            targetScroll = clampScroll(shell, targetScroll + step * SCROLL_STEP);
        }
        scroll = Ease.approach(scroll, targetScroll, 0.2f);
        if (peek) {
            return;
        }
        if (hopTarget != null) {
            // The hero spin-jumps along the path to the picked room; the room opens on landing.
            if (++hopTicks >= HOP_TICKS) {
                travel(run, hopTarget);
            }
            return;
        }
        layout(shell);
        String before = spots.focused();
        String picked = spots.update(shell.in);
        if (before != null && !before.equals(spots.focused())) {
            shell.sfx(Sounds.SFX_CURSOR);
        }
        if (picked == null) {
            return;
        }
        shell.sfx(Sounds.SFX_JUMP);
        hopTarget = picked;
        hopTicks = 0;
        int[] to = spotCentre(shell, picked);
        targetScroll = clampScroll(shell, scroll + to[0] - 150);
    }

    private static void travel(Run run, String spot) {
        if (spot.equals("boss")) {
            run.travelToBoss();
            return;
        }
        String[] xy = spot.substring(4).split("_");
        run.travelTo(run.map().node(Integer.parseInt(xy[0]), Integer.parseInt(xy[1])));
    }

    /** Screen centre of a node or the boss, from its spot id. */
    private int[] spotCentre(Shell shell, String spot) {
        if (spot.equals("boss")) {
            return new int[] {bossX(), bossY(shell)};
        }
        String[] xy = spot.substring(4).split("_");
        MapNode n = shell.run.map().node(Integer.parseInt(xy[0]), Integer.parseInt(xy[1]));
        return new int[] {nodeScreenX(n), nodeScreenY(shell, n)};
    }

    @Override
    public void draw(Shell shell, RunScreen screen, SceneCanvas c) {
        Run run = shell.run;
        ActMap map = run.map();
        focusRoom = null;
        int w = shell.width();
        int h = shell.height();
        if (Float.isNaN(scroll)) {
            scroll = 0;
        }
        if (peek) {
            c.fill(0, 0, w, h, 0xE0000818);
        } else {
            drawLevel(shell, c, w, h);
        }
        layout(shell);
        c.clip(0, RunScreen.HUD_HEIGHT, w, h - RunScreen.HUD_HEIGHT - LEGEND_H);
        // Paths.
        for (MapNode n : map.usedNodes()) {
            for (MapNode child : n.children()) {
                boolean taken = visited(run, n) && visited(run, child);
                dotted(c, nodeScreenX(n), nodeScreenY(shell, n), nodeScreenX(child), nodeScreenY(shell, child),
                        taken ? Colors.GOLD : 0xC0E0E8FF);
            }
            if (n.connectsToBoss()) {
                dotted(c, nodeScreenX(n), nodeScreenY(shell, n), bossX() - 24, bossY(shell), 0xA0E0E8FF);
            }
        }
        // Nodes.
        List<MapNode> reachable = peek ? List.of() : run.reachableNodes();
        for (MapNode n : map.usedNodes()) {
            int x = nodeScreenX(n);
            int y = nodeScreenY(shell, n);
            if (x < -20 || x > w + 20) {
                continue;
            }
            boolean canGo = reachable.contains(n);
            boolean here = n.x() == run.state().nodeX() && n.y() == run.state().actFloor();
            boolean past = n.y() < run.state().actFloor() || here;
            float pulse = canGo ? 1f + 0.12f * (float) Math.sin(shell.ticks * 0.2) : 1f;
            SceneImage icon = shell.art.icon(nodeIcon(n.room()));
            int tint = past && !here ? 0xFF8090A0 : (canGo || here ? Colors.WHITE : 0xFFD8E0F0);
            c.fill(x - 8, y - 8, 17, 17, canGo
                    ? Colors.alpha(Colors.FOCUS, 0.3f + 0.15f * (float) Math.sin(shell.ticks * 0.2))
                    : 0x60000010);
            c.draw(icon, x - icon.width() * pulse / 2f, y - icon.height() * pulse / 2f,
                    SceneDraw.plain().withScale(pulse).withTint(tint));
            if (visited(run, n) && !here) {
                c.fill(x - 6, y + 7, 13, 2, Colors.GOLD);
            }
            if (here && hopTarget == null) {
                drawHero(shell, c, x, y - 10);
            }
            String id = "node" + n.x() + "_" + n.y();
            if (spots.isFocused(id)) {
                Gfx.focusFrame(c, x - 8, y - 8, 17, 17, shell.ticks);
                focusRoom = n.room();
            }
        }
        drawBoss(shell, screen, c);
        if (hopTarget != null) {
            drawHop(shell, c);
        }
        c.unclip();
        drawLegend(shell, c);
        if (!peek && run.state().actFloor() < 0) {
            String hint = shell.tr("map.choose_landing");
            shell.font.drawOutlined(c, hint, w - 8 - shell.font.width(c, hint), RunScreen.HUD_HEIGHT + 4, Colors.GOLD, 1);
        }
        if (peek) {
            String hint = shell.tr("map.close_hint");
            shell.font.drawShadowed(c, hint, w - 8 - shell.font.width(c, hint), RunScreen.HUD_HEIGHT + 4, Colors.TEXT_DIM);
        }
    }

    /**
     * The act's level, zoomed out to fit the map's height, scrolling with the map so the path
     * runs from the level's start to its end. Falls back to the zone's drawn backdrop.
     */
    private void drawLevel(Shell shell, SceneCanvas c, int w, int h) {
        int areaTop = RunScreen.HUD_HEIGHT;
        int areaH = h - areaTop - LEGEND_H;
        SceneImage level = shell.art.levelOverview(shell.run.act().zone(), shell.run.act().zoneAct(), areaH);
        if (level == null) {
            Backdrops.zone(shell, c, shell.run.act().zone(), shell.run.act().zoneAct(), (long) scroll * 2 + shell.ticks / 4);
            c.fill(0, 0, w, h, 0x80000818);
            return;
        }
        c.fill(0, 0, w, h, 0xFF000010);
        // Scale the level to the map's height; pan across it as the map scrolls.
        float scale = areaH / (float) level.height();
        float drawnW = level.width() * scale;
        float pan = maxScroll(shell) == 0 ? 0 : scroll / maxScroll(shell);
        float x = drawnW <= w ? (w - drawnW) / 2f : -(drawnW - w) * pan;
        c.draw(level, x, areaTop, SceneDraw.plain().withScale(scale));
        c.fill(0, areaTop, w, areaH, 0x58000818);
    }

    /**
     * The hero in a spin jump (the roll animation) from their room to the picked one, in an arc;
     * at the act's start they drop in from above, off the Tornado.
     */
    private void drawHop(Shell shell, SceneCanvas c) {
        int[] to = spotCentre(shell, hopTarget);
        int floor = shell.run.state().actFloor();
        MapNode here = floor >= 0 ? shell.run.map().node(shell.run.state().nodeX(), floor) : null;
        int fromX = here != null ? nodeScreenX(here) : to[0] - 46;
        int fromY = here != null ? nodeScreenY(shell, here) : to[1] - 40;
        float p = Math.min(1f, hopTicks / (float) HOP_TICKS);
        float e = Ease.inOutQuad(p);
        float x = fromX + (to[0] - fromX) * e;
        float y = fromY + (to[1] - fromY) * e - (float) Math.sin(p * Math.PI) * 22 - 10;
        // Sprung from room to room, arms up, as off a spring: a full-size hero, never a bare ball.
        SceneSpriteSet set = shell.art.character(shell.run.state().character().id());
        SceneSprite ball = Poses.still(set, Poses.SPRING);
        if (ball != null) {
            Poses.centre(c, ball, x, y, SceneDraw.plain());
        } else {
            c.fill(Math.round(x) - 3, Math.round(y) - 3, 7, 7, Colors.GOLD);
        }
    }

    private void drawHero(Shell shell, SceneCanvas c, int x, int y) {
        SceneSprite pose = Poses.still(shell.art.character(shell.run.state().character().id()), Poses.WAIT);
        if (pose != null) {
            // Full native size, feet on the node's top edge, with a contact shadow.
            c.fill(x - 6, y + 1, 13, 2, 0x80000000);
            Poses.stand(c, pose, x, y + 2, SceneDraw.plain());
        } else {
            c.fill(x - 3, y - 3, 7, 7, Colors.GOLD);
        }
    }

    private void drawBoss(Shell shell, RunScreen screen, SceneCanvas c) {
        Run run = shell.run;
        int bx = bossX();
        int by = bossY(shell);
        if (bx < -40 || bx > shell.width() + 40) {
            return;
        }
        boolean reachable = !peek && run.bossReachable();
        Gfx.panel(c, bx - 26, by - 20, 52, 40, reachable ? 0xF0481010 : 0xE0200810,
                reachable ? Colors.FOCUS : 0xFF904848);
        BossPortraits.draw(shell, c, run.state().boss(), bx, by + 8);
        String name = run.state().boss() == null ? shell.tr(TextKeys.roomType(RoomType.BOSS))
                : shell.tr(TextKeys.encounterName(run.state().boss()));
        shell.font.drawOutlined(c, name, bx - shell.font.width(c, name) / 2, by + 23, Colors.TEXT_BAD, 1);
        if (spots.isFocused("boss")) {
            Gfx.focusFrame(c, bx - 26, by - 20, 52, 40, shell.ticks);
            focusRoom = RoomType.BOSS;
        }
    }

    /** A one-line legend along the bottom of the screen. */
    private void drawLegend(Shell shell, SceneCanvas c) {
        int legendH = LEGEND_H;
        String sample = shell.tr(TextKeys.roomType(RoomType.EVENT));
        if (!shell.font.ownFont(sample)) {
            legendH = Math.max(LEGEND_H, shell.font.height(c, sample) + 4);
        }
        int y = shell.height() - legendH;
        c.fill(0, y, shell.width(), legendH, 0xE0081028);
        c.fill(0, y, shell.width(), 1, Colors.PANEL_EDGE_DARK);
        if (focusRoom != null) {
            SceneImage icon = shell.art.icon(nodeIcon(focusRoom));
            c.draw(icon, 6, y + (legendH - Math.round(icon.height() * 0.75f)) / 2, SceneDraw.plain().withScale(0.75f));
            String name = RoomType.BOSS.equals(focusRoom) && shell.run.state().boss() != null
                    ? shell.tr(TextKeys.encounterName(shell.run.state().boss()))
                    : shell.tr(TextKeys.roomType(focusRoom));
            int ty = y + Math.max(2, (legendH - shell.font.height(c, name)) / 2);
            int nx = 20 + TitleWords.label(shell, c, name, 20, ty, Lettering.Tone.YELLOW, Colors.GOLD) + 8;
            String hint = shell.font.ellipsis(c, shell.tr(TextKeys.roomHint(focusRoom)), Math.max(20, shell.width() - nx - 4));
            shell.font.drawShadowed(c, hint, nx, y + Math.max(2, (legendH - shell.font.height(c, hint)) / 2), Colors.TEXT);
            return;
        }
        String[] rooms = {RoomType.EVENT, RoomType.MONSTER, RoomType.ELITE, RoomType.REST, RoomType.SHOP, RoomType.TREASURE};
        int x = 6;
        for (String room : rooms) {
            String label = shell.tr(TextKeys.roomType(room));
            int lw = shell.font.width(c, label);
            if (x + 14 + lw > shell.width() - 4) {
                break;
            }
            SceneImage icon = shell.art.icon(nodeIcon(room));
            c.draw(icon, x, y + (legendH - Math.round(icon.height() * 0.75f)) / 2, SceneDraw.plain().withScale(0.75f));
            shell.font.drawShadowed(c, label, x + 14, y + Math.max(2, (legendH - shell.font.height(c, label)) / 2), Colors.TEXT);
            x += 16 + lw + 6;
        }
    }

    static String nodeIcon(String room) {
        return switch (room == null ? "" : room) {
            case RoomType.MONSTER -> "node_monster";
            case RoomType.ELITE -> "node_elite";
            case RoomType.EVENT -> "node_event";
            case RoomType.TREASURE -> "node_treasure";
            case RoomType.SHOP -> "node_shop";
            case RoomType.REST -> "node_rest";
            default -> "node_boss";
        };
    }

    private static boolean visited(Run run, MapNode n) {
        // The current path is not stored; the player's column history is implied by the map
        // only for the current node, so mark nodes on rows already passed that lead here.
        int floor = run.state().actFloor();
        if (n.y() > floor || floor < 0) {
            return false;
        }
        if (n.y() == floor) {
            return n.x() == run.state().nodeX();
        }
        return run.state().pathColumns().size() > n.y() && run.state().pathColumns().get(n.y()) == n.x();
    }

    private static void dotted(SceneCanvas c, int x0, int y0, int x1, int y1, int color) {
        int steps = Math.max(Math.abs(x1 - x0), Math.abs(y1 - y0)) / 4;
        for (int i = 1; i < steps; i++) {
            int x = x0 + (x1 - x0) * i / steps;
            int y = y0 + (y1 - y0) * i / steps;
            c.fill(x, y, 2, 2, Colors.alpha(Colors.BLACK, 0.5f));
            c.fill(x - 1, y - 1, 2, 2, color);
        }
    }
}
