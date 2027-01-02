package openggf.bossrush;

import com.openggf.mods.ModMessages;
import com.openggf.mods.scene.SceneButtons;
import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneContext;
import com.openggf.mods.ui.CompactFont;
import com.openggf.mods.ui.NameFont;
import com.openggf.mods.ui.SceneMenuChrome;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static com.openggf.mods.ui.MenuTheme.*;

/** Two-pane custom Boss Rush route picker built on {@link SceneMenuChrome} and logical input. */
final class BossRushRoutePicker {
    private static final int PANE_HEAD_Y = HEADER_H + 4;
    private static final int PANE_RULE_Y = PANE_HEAD_Y + 9;
    private static final int LIST_TOP = PANE_RULE_Y + 4;
    private static final int ROW_H = 17;
    private static final int VISIBLE_ROWS = 8;
    private static final int DETAIL_RULE_Y = LIST_TOP + VISIBLE_ROWS * ROW_H + 3;
    private static final int DETAIL_Y = DETAIL_RULE_Y + 3;
    private static final int REMOVE_W = 15;
    private static final int REMOVE_GAP = 3;

    private static int badgeWidth() {
        return CompactFont.width("S3K", 1) + 4;
    }

    enum Action { NONE, START, CLOSE }

    private enum Pane { CATALOG, ROUTE }

    private final List<BossRushCustomRoute.Unit> catalog;
    private final List<BossRushCustomRoute.Unit> initialRoute;
    private List<BossRushCustomRoute.Unit> route;
    private Pane pane = Pane.CATALOG;
    private int catalogCursor;
    private int catalogScroll;
    private int routeCursor;
    private int routeScroll;
    private boolean focusRemove;
    private boolean grabbing;
    private int grabOrigin = -1;
    private List<BossRushCustomRoute.Unit> beforeGrab;

    BossRushRoutePicker(List<BossRushCustomRoute.Unit> catalog, List<BossRushCustomRoute.Unit> initialRoute) {
        this.catalog = List.copyOf(catalog);
        this.initialRoute = List.copyOf(initialRoute);
        this.route = this.initialRoute;
    }

    List<BossRushCustomRoute.Unit> catalog() {
        return catalog;
    }

    List<BossRushCustomRoute.Unit> route() {
        return route;
    }

    boolean dirty() {
        return !route.equals(initialRoute);
    }

    Action update(SceneContext ctx, boolean confirm, boolean back) {
        if (catalog.isEmpty()) {
            return back ? Action.CLOSE : Action.NONE;
        }
        if (grabbing) {
            return updateGrab(ctx, confirm, back);
        }
        if (pane == Pane.CATALOG) {
            return updateCatalog(ctx, confirm, back);
        }
        return updateRoute(ctx, confirm, back);
    }

    private Action updateGrab(SceneContext ctx, boolean confirm, boolean back) {
        if (back) {
            route = beforeGrab;
            routeCursor = grabOrigin;
            grabbing = false;
            beforeGrab = null;
            grabOrigin = -1;
            ensureRouteVisible();
            return Action.NONE;
        }
        if (confirm) {
            grabbing = false;
            beforeGrab = null;
            grabOrigin = -1;
            return Action.NONE;
        }
        if (ctx.buttonRepeated(SceneButtons.UP) && BossRushCustomRoute.canMove(route, routeCursor, -1)) {
            route = BossRushCustomRoute.move(route, routeCursor, -1);
            routeCursor--;
            ensureRouteVisible();
        } else if (ctx.buttonRepeated(SceneButtons.DOWN) && BossRushCustomRoute.canMove(route, routeCursor, 1)) {
            route = BossRushCustomRoute.move(route, routeCursor, 1);
            routeCursor++;
            ensureRouteVisible();
        }
        return Action.NONE;
    }

    private Action updateCatalog(SceneContext ctx, boolean confirm, boolean back) {
        if (back) {
            return Action.CLOSE;
        }
        if (ctx.buttonRepeated(SceneButtons.UP)) {
            catalogCursor = Math.floorMod(catalogCursor - 1, catalog.size());
            ensureCatalogVisible();
        }
        if (ctx.buttonRepeated(SceneButtons.DOWN)) {
            catalogCursor = Math.floorMod(catalogCursor + 1, catalog.size());
            ensureCatalogVisible();
        }
        if (ctx.buttonRepeated(SceneButtons.RIGHT) && !route.isEmpty()) {
            pane = Pane.ROUTE;
            focusRemove = false;
            routeCursor = Math.clamp(routeCursor, 0, route.size());
            ensureRouteVisible();
        }
        if (confirm) {
            var unit = catalog.get(catalogCursor);
            int existing = BossRushCustomRoute.indexOf(route, unit.id());
            if (existing >= 0) {
                var next = BossRushCustomRoute.remove(route, existing);
                if (!next.equals(route)) {
                    route = next;
                    clampRouteCursor();
                }
            } else {
                var next = BossRushCustomRoute.add(route, unit);
                if (!next.equals(route)) {
                    route = next;
                    routeCursor = BossRushCustomRoute.indexOf(route, unit.id());
                    ensureRouteVisible();
                }
            }
        }
        return Action.NONE;
    }

    private Action updateRoute(SceneContext ctx, boolean confirm, boolean back) {
        if (route.isEmpty()) {
            pane = Pane.CATALOG;
            focusRemove = false;
            return back ? Action.CLOSE : Action.NONE;
        }
        int totalRows = route.size() + 1; // entries + Start run
        if (focusRemove) {
            if (back || ctx.buttonRepeated(SceneButtons.LEFT)) {
                focusRemove = false;
                return Action.NONE;
            }
            if (ctx.buttonRepeated(SceneButtons.UP)) {
                routeCursor = Math.floorMod(routeCursor - 1, totalRows);
                if (routeCursor == route.size()) focusRemove = false;
                ensureRouteVisible();
                return Action.NONE;
            }
            if (ctx.buttonRepeated(SceneButtons.DOWN)) {
                routeCursor = Math.floorMod(routeCursor + 1, totalRows);
                if (routeCursor == route.size()) focusRemove = false;
                ensureRouteVisible();
                return Action.NONE;
            }
            if (confirm && routeCursor < route.size()) {
                var next = BossRushCustomRoute.remove(route, routeCursor);
                focusRemove = false;
                if (!next.equals(route)) {
                    route = next;
                    if (route.isEmpty()) {
                        pane = Pane.CATALOG;
                        routeCursor = 0;
                        routeScroll = 0;
                    } else {
                        routeCursor = Math.min(routeCursor, route.size() - 1);
                        ensureRouteVisible();
                    }
                }
            }
            return Action.NONE;
        }
        if (back) {
            return Action.CLOSE;
        }
        if (ctx.buttonRepeated(SceneButtons.UP)) {
            routeCursor = Math.floorMod(routeCursor - 1, totalRows);
            ensureRouteVisible();
        }
        if (ctx.buttonRepeated(SceneButtons.DOWN)) {
            routeCursor = Math.floorMod(routeCursor + 1, totalRows);
            ensureRouteVisible();
        }
        if (ctx.buttonRepeated(SceneButtons.LEFT)) {
            pane = Pane.CATALOG;
        }
        if (ctx.buttonRepeated(SceneButtons.RIGHT) && routeCursor < route.size()) {
            focusRemove = true;
        }
        if (confirm) {
            if (routeCursor == route.size()) {
                return Action.START;
            }
            if (canReorder(routeCursor)) {
                grabbing = true;
                grabOrigin = routeCursor;
                beforeGrab = List.copyOf(route);
            }
        }
        return Action.NONE;
    }

    private boolean canReorder(int index) {
        return BossRushCustomRoute.canMove(route, index, -1)
                || BossRushCustomRoute.canMove(route, index, 1);
    }

    private void clampRouteCursor() {
        if (route.isEmpty()) {
            routeCursor = 0;
            routeScroll = 0;
            pane = Pane.CATALOG;
            focusRemove = false;
        } else {
            routeCursor = Math.min(routeCursor, route.size());
            ensureRouteVisible();
        }
    }

    private void ensureCatalogVisible() {
        if (catalogCursor < catalogScroll) {
            catalogScroll = catalogCursor;
        } else if (catalogCursor >= catalogScroll + VISIBLE_ROWS) {
            catalogScroll = catalogCursor - VISIBLE_ROWS + 1;
        }
        int maxScroll = Math.max(0, catalog.size() - VISIBLE_ROWS);
        catalogScroll = Math.clamp(catalogScroll, 0, maxScroll);
    }

    private void ensureRouteVisible() {
        int totalRows = route.size() + 1;
        if (routeCursor < routeScroll) {
            routeScroll = routeCursor;
        } else if (routeCursor >= routeScroll + VISIBLE_ROWS) {
            routeScroll = routeCursor - VISIBLE_ROWS + 1;
        }
        int maxScroll = Math.max(0, totalRows - VISIBLE_ROWS);
        routeScroll = Math.clamp(routeScroll, 0, maxScroll);
    }

    void draw(SceneCanvas canvas, String confirm, String back, BossRushSettings.Character character) {
        draw(canvas, confirm, back, character, null);
    }

    void draw(SceneCanvas canvas, String confirm, String back, BossRushSettings.Character character,
              ModMessages messages) {
        draw(canvas, confirm, back, character, messages, false);
    }

    void draw(SceneCanvas canvas, String confirm, String back, BossRushSettings.Character character,
              ModMessages messages, boolean hard) {
        int width = canvas.width();
        String title = BossRushText.msg(messages, "picker.title", "CUSTOM ROUTE");
        SceneMenuChrome.page(canvas, hard ? BossRushText.hard(messages) + "  /  " + title : title);

        int totalFights = fightCount();
        String summary = totalFights == 0
                ? BossRushText.msg(messages, "picker.summary_empty",
                Map.of("character", character.label.toUpperCase(Locale.ROOT)),
                character.label.toUpperCase(Locale.ROOT) + "  EMPTY")
                : BossRushText.msg(messages, "picker.summary_fights",
                Map.of("character", character.label.toUpperCase(Locale.ROOT), "count", totalFights),
                character.label.toUpperCase(Locale.ROOT) + "  " + totalFights + (totalFights == 1 ? " FIGHT" : " FIGHTS"));
        int summaryH = BossRushText.compactHeight(summary);
        int summaryY = summaryH <= 7 ? 11 : Math.max(2, (HEADER_H - 2 - summaryH) / 2);
        BossRushText.drawCompact(canvas, summary, width - MARGIN - BossRushText.compactWidth(canvas, summary), summaryY,
                totalFights > 0 ? GOLD : MUTED);

        int gap = 8;
        int paneW = (width - 2 * MARGIN - gap) / 2;
        int leftX = MARGIN;
        int rightX = leftX + paneW + gap;

        String bossesTitle = BossRushText.msg(messages, "picker.pane.bosses", "BOSSES");
        String routeTitle = BossRushText.msg(messages, "picker.pane.route", "ROUTE");
        int headH = Math.max(BossRushText.compactHeight(bossesTitle), BossRushText.compactHeight(routeTitle));
        int paneHeadY = headH <= 7 ? PANE_HEAD_Y : HEADER_H + 1;
        int paneRuleY = headH <= 7 ? PANE_RULE_Y : paneHeadY + headH + 1;
        int listTop = headH <= 7 ? LIST_TOP : paneRuleY + 3;
        int visibleRows = headH <= 7 ? VISIBLE_ROWS : Math.max(1, (DETAIL_RULE_Y - 3 - listTop) / ROW_H);

        drawPaneHeader(canvas, leftX, paneW, paneHeadY, paneRuleY, bossesTitle,
                catalog.isEmpty() ? "0" : (catalogCursor + 1) + "/" + catalog.size(),
                pane == Pane.CATALOG);
        drawPaneHeader(canvas, rightX, paneW, paneHeadY, paneRuleY, routeTitle,
                route.isEmpty() ? "0" : Math.min(routeCursor + 1, route.size()) + "/" + route.size(),
                pane == Pane.ROUTE);

        drawCatalogPane(canvas, leftX, paneW, listTop, visibleRows);
        drawRoutePane(canvas, rightX, paneW, listTop, visibleRows, totalFights, messages);
        drawDetailBar(canvas, width, confirm, totalFights, messages);
        drawFooter(canvas, width, confirm, back, messages);
    }

    private void drawPaneHeader(SceneCanvas canvas, int x, int w, int headY, int ruleY, String title, String count, boolean active) {
        BossRushText.drawCompact(canvas, title, x + 2, headY, active ? GOLD : MUTED);
        int countY = headY + Math.max(0, (ruleY - 2 - headY - 7) / 2);
        CompactFont.draw(canvas, count, x + w - CompactFont.width(count, 1) - 2, countY, 1, DIM);
        canvas.fill(x, ruleY, w, 1, active ? CAP_EDGE : CAP_FACE);
    }

    private void drawCatalogPane(SceneCanvas canvas, int x, int w, int listTop, int visibleRows) {
        int scroll = Math.clamp(catalogScroll, Math.max(0, catalogCursor - visibleRows + 1),
                Math.min(catalogCursor, Math.max(0, catalog.size() - visibleRows)));
        int end = Math.min(catalog.size(), scroll + visibleRows);
        for (int i = scroll; i < end; i++) {
            int rowY = listTop + (i - scroll) * ROW_H;
            var unit = catalog.get(i);
            boolean focused = pane == Pane.CATALOG && i == catalogCursor;
            boolean inRoute = BossRushCustomRoute.contains(route, unit.id());
            if (focused) {
                SceneMenuChrome.focus(canvas, x, rowY, w, ROW_H - 1);
            }
            int badgeW = badgeWidth();
            drawGameBadge(canvas, unit.gameId(), x + 3, rowY + 3, badgeW);
            int nameX = x + 3 + badgeW + 4;
            int rightReserve = inRoute ? 13 : 4;
            String label = NameFont.fit(unit.label(), Math.max(16, w - (nameX - x) - rightReserve));
            NameFont.draw(canvas, label, nameX, rowY + 2, focused || !inRoute ? TEXT : MUTED);
            if (inRoute) {
                SceneMenuChrome.icon(canvas, SceneMenuChrome.Tone.GOOD, x + w - 10, rowY + 4);
            }
        }
        drawScrollbar(canvas, x + w + 2, listTop, visibleRows, catalog.size(), scroll, pane == Pane.CATALOG);
    }

    private void drawRoutePane(SceneCanvas canvas, int x, int w, int listTop, int visibleRows, int totalFights, ModMessages messages) {
        if (route.isEmpty()) {
            BossRushText.notice(canvas, SceneMenuChrome.Tone.INFO,
                    BossRushText.msg(messages, "picker.empty_route", "Add bosses on the left to build a route."),
                    x + 2, listTop + 4, w - 4, BossRushText.languageTag(messages));
            return;
        }
        int totalRows = route.size() + 1;
        int scroll = Math.clamp(routeScroll, Math.max(0, routeCursor - visibleRows + 1),
                Math.min(routeCursor, Math.max(0, totalRows - visibleRows)));
        int end = Math.min(totalRows, scroll + visibleRows);
        int itemW = w - REMOVE_W - REMOVE_GAP;
        int numW = route.size() >= 10 ? CompactFont.width("44.", 1) + 2 : CompactFont.width("9.", 1) + 2;
        for (int i = scroll; i < end; i++) {
            int rowY = listTop + (i - scroll) * ROW_H;
            boolean focused = pane == Pane.ROUTE && i == routeCursor;
            if (i == route.size()) {
                if (focused) {
                    SceneMenuChrome.focus(canvas, x, rowY, w, ROW_H - 1);
                }
                String startRunLabel = BossRushText.msg(messages, "menu.row.start_run", "Start run");
                int startRunW = canvas.textWidth(startRunLabel);
                if (startRunW <= w - 12) {
                    canvas.text(startRunLabel, x + 6, rowY + 3, GOLD);
                } else {
                    startRunLabel = BossRushText.fitName(canvas, startRunLabel, w - 12);
                    startRunW = BossRushText.nameWidth(canvas, startRunLabel);
                    BossRushText.drawName(canvas, startRunLabel, x + 6, rowY + 2, GOLD);
                }
                String fights = BossRushText.msg(messages, "common.fights_count", Map.of("count", totalFights),
                        totalFights + (totalFights == 1 ? " fight" : " fights"));
                int fightsW = BossRushText.nameWidth(canvas, fights);
                int startRight = x + 6 + startRunW;
                if (x + w - 6 - fightsW > startRight + 6) {
                    BossRushText.drawName(canvas, fights, x + w - 6 - fightsW, rowY + 2, GOLD);
                }
                continue;
            }
            var unit = route.get(i);
            boolean itemFocused = focused && !focusRemove;
            if (itemFocused) {
                if (grabbing) {
                    drawGrabFocus(canvas, x, rowY, itemW, ROW_H - 1);
                } else {
                    SceneMenuChrome.focus(canvas, x, rowY, itemW, ROW_H - 1);
                }
            }
            String num = (i + 1) + ".";
            CompactFont.draw(canvas, num, x + 2, rowY + 4, 1, grabbing && itemFocused ? GOLD : MUTED);
            int badgeX = x + 2 + numW;
            int badgeW = badgeWidth();
            drawGameBadge(canvas, unit.gameId(), badgeX, rowY + 3, badgeW);
            int nameX = badgeX + badgeW + 3;
            int trailingReserve = grabbing && itemFocused ? 11 : 3;
            String label = NameFont.fit(unit.label(), Math.max(16, itemW - (nameX - x) - trailingReserve));
            NameFont.draw(canvas, label, nameX, rowY + 2, grabbing && itemFocused ? GOLD : TEXT);
            if (grabbing && itemFocused) {
                drawVerticalHints(canvas, x + itemW - 8, rowY + 2,
                        BossRushCustomRoute.canMove(route, i, -1),
                        BossRushCustomRoute.canMove(route, i, 1));
            }

            int removeX = x + itemW + REMOVE_GAP;
            if (focused && focusRemove) {
                SceneMenuChrome.focus(canvas, removeX, rowY, REMOVE_W, ROW_H - 1);
                SceneMenuChrome.icon(canvas, SceneMenuChrome.Tone.ERROR, removeX + 4, rowY + 4);
            } else if (!grabbing) {
                canvas.fill(removeX, rowY + 1, REMOVE_W, ROW_H - 3, CAP_FACE);
                drawSmallCross(canvas, removeX + 5, rowY + 5, focused ? TEXT : DIM);
            }
        }
        drawScrollbar(canvas, x + w + 2, listTop, visibleRows, totalRows, scroll, pane == Pane.ROUTE);
    }

    private void drawDetailBar(SceneCanvas canvas, int width, String confirm, int totalFights, ModMessages messages) {
        canvas.fill(MARGIN, DETAIL_RULE_Y, width - 2 * MARGIN, 1, CAP_FACE);
        String text;
        int colour = TEXT;
        if (grabbing && routeCursor < route.size()) {
            String boss = route.get(routeCursor).label();
            text = BossRushText.msg(messages, "picker.detail.moving", Map.of("boss", boss, "confirm", confirm),
                    "Moving " + boss + " - Up/Down to reorder, " + confirm + " to place");
            colour = GOLD;
        } else if (pane == Pane.ROUTE && focusRemove && routeCursor < route.size()) {
            String boss = route.get(routeCursor).label();
            text = BossRushText.msg(messages, "picker.detail.remove", Map.of("boss", boss),
                    "Remove " + boss + " from route");
            colour = AMBER;
        } else if (pane == Pane.ROUTE && routeCursor == route.size()) {
            text = BossRushText.msg(messages, "picker.detail.start", Map.of("count", totalFights),
                    "Start custom run (" + totalFights + (totalFights == 1 ? " fight)" : " fights)"));
            colour = GOLD;
        } else if (pane == Pane.ROUTE && routeCursor < route.size()) {
            text = route.get(routeCursor).detail(messages);
        } else if (!catalog.isEmpty()) {
            text = catalog.get(catalogCursor).detail(messages);
        } else {
            text = "";
        }
        int budget = width - 2 * MARGIN - 4;
        BossRushText.drawName(canvas, BossRushText.fitName(canvas, text, budget), MARGIN + 2, DETAIL_Y, colour);
    }

    private void drawFooter(SceneCanvas canvas, int width, String confirm, String back, ModMessages messages) {
        SceneMenuChrome.Hint primary = null;
        SceneMenuChrome.Hint arrows = null;
        SceneMenuChrome.Hint leave;
        boolean arrowsFirst = false;
        if (grabbing) {
            arrows = SceneMenuChrome.hint("UP/DOWN", BossRushText.msg(messages, "hint.move", "Move"));
            primary = SceneMenuChrome.hint(confirm, BossRushText.msg(messages, "hint.place", "Place"));
            leave = SceneMenuChrome.hint(back, BossRushText.msg(messages, "hint.cancel", "Cancel"));
            arrowsFirst = true;
        } else if (pane == Pane.CATALOG) {
            boolean inRoute = !catalog.isEmpty() && BossRushCustomRoute.contains(route, catalog.get(catalogCursor).id());
            primary = SceneMenuChrome.hint(confirm, inRoute
                    ? BossRushText.msg(messages, "hint.remove", "Remove")
                    : BossRushText.msg(messages, "hint.add", "Add"));
            if (!route.isEmpty()) {
                arrows = SceneMenuChrome.hint(ARROWS_LR, BossRushText.msg(messages, "hint.route", "Route"));
            }
            leave = SceneMenuChrome.hint(back, BossRushText.msg(messages, "hint.done", "Done"));
        } else if (focusRemove) {
            primary = SceneMenuChrome.hint(confirm, BossRushText.msg(messages, "hint.remove", "Remove"));
            leave = SceneMenuChrome.hint(back, BossRushText.msg(messages, "hint.cancel", "Cancel"));
        } else if (routeCursor == route.size()) {
            primary = SceneMenuChrome.hint(confirm, BossRushText.msg(messages, "hint.start", "Start"));
            arrows = SceneMenuChrome.hint(ARROWS_LR, BossRushText.msg(messages, "hint.bosses", "Bosses"));
            leave = SceneMenuChrome.hint(back, BossRushText.msg(messages, "hint.done", "Done"));
        } else {
            if (canReorder(routeCursor)) {
                primary = SceneMenuChrome.hint(confirm, BossRushText.msg(messages, "hint.move", "Move"));
            }
            arrows = SceneMenuChrome.hint(ARROWS_LR, BossRushText.msg(messages, "hint.bosses_remove", "Bosses/Remove"));
            leave = SceneMenuChrome.hint(back, BossRushText.msg(messages, "hint.done", "Done"));
        }
        BossRushText.footer(canvas, fitFooterHints(canvas, primary, arrows, leave, arrowsFirst, width - 2 * MARGIN));
    }

    /** Drops navigation arrows first, then Back/Done, keeping the primary confirm action visible. */
    static List<SceneMenuChrome.Hint> fitFooterHints(SceneMenuChrome.Hint primary, SceneMenuChrome.Hint arrows,
                                                     SceneMenuChrome.Hint leave, boolean arrowsFirst, int budget) {
        return fitFooterHints(null, primary, arrows, leave, arrowsFirst, budget);
    }

    static List<SceneMenuChrome.Hint> fitFooterHints(SceneCanvas canvas, SceneMenuChrome.Hint primary,
                                                     SceneMenuChrome.Hint arrows, SceneMenuChrome.Hint leave,
                                                     boolean arrowsFirst, int budget) {
        var full = assembleHints(primary, arrows, leave, arrowsFirst);
        int fullWidth = canvas == null ? SceneMenuChrome.hintsWidth(full) : BossRushText.hintsWidth(canvas, full);
        if (fullWidth <= budget) {
            return full;
        }
        if (arrows != null) {
            var withoutArrows = assembleHints(primary, null, leave, arrowsFirst);
            int withoutWidth = canvas == null ? SceneMenuChrome.hintsWidth(withoutArrows)
                    : BossRushText.hintsWidth(canvas, withoutArrows);
            if (!withoutArrows.isEmpty() && withoutWidth <= budget) {
                return withoutArrows;
            }
        }
        if (primary != null) {
            return List.of(primary);
        }
        return leave != null ? List.of(leave) : full;
    }

    private static List<SceneMenuChrome.Hint> assembleHints(SceneMenuChrome.Hint primary, SceneMenuChrome.Hint arrows,
                                                            SceneMenuChrome.Hint leave, boolean arrowsFirst) {
        var hints = new ArrayList<SceneMenuChrome.Hint>(3);
        if (arrowsFirst && arrows != null) hints.add(arrows);
        if (primary != null) hints.add(primary);
        if (!arrowsFirst && arrows != null) hints.add(arrows);
        if (leave != null) hints.add(leave);
        return List.copyOf(hints);
    }

    private int fightCount() {
        int count = 0;
        for (var unit : route) {
            count += unit.fights();
        }
        return count;
    }

    private static void drawGameBadge(SceneCanvas canvas, String gameId, int x, int y, int badgeW) {
        canvas.fill(x, y, badgeW, 10, HEAD);
        SceneMenuChrome.outline(canvas, x, y, badgeW, 10, CAP_FACE);
        String badge = BossRushCustomRoute.gameBadge(gameId);
        int colour = switch (gameId) {
            case "s1" -> CYAN;
            case "s2" -> GOLD;
            case "s3k" -> GREEN;
            default -> TEXT;
        };
        CompactFont.draw(canvas, badge, x + (badgeW - CompactFont.width(badge, 1)) / 2, y + 2, 1, colour);
    }

    private static void drawGrabFocus(SceneCanvas canvas, int x, int y, int w, int h) {
        canvas.fill(x, y, w, h, FOCUS_FILL);
        canvas.fill(x + 1, y - 1, w - 2, 1, AMBER);
        canvas.fill(x + 1, y + h, w - 2, 1, AMBER);
        canvas.fill(x - 1, y + 1, 1, h - 2, AMBER);
        canvas.fill(x + w, y + 1, 1, h - 2, AMBER);
    }

    private static void drawVerticalHints(SceneCanvas canvas, int x, int y, boolean up, boolean down) {
        if (up) {
            canvas.fill(x + 2, y + 1, 1, 1, GOLD);
            canvas.fill(x + 1, y + 2, 3, 1, GOLD);
            canvas.fill(x, y + 3, 5, 1, GOLD);
        }
        if (down) {
            canvas.fill(x, y + 8, 5, 1, GOLD);
            canvas.fill(x + 1, y + 9, 3, 1, GOLD);
            canvas.fill(x + 2, y + 10, 1, 1, GOLD);
        }
    }

    private static void drawSmallCross(SceneCanvas canvas, int x, int y, int argb) {
        for (int i = 0; i < 5; i++) {
            canvas.fill(x + i, y + i, 1, 1, argb);
            canvas.fill(x + 4 - i, y + i, 1, 1, argb);
        }
    }

    private static void drawScrollbar(SceneCanvas canvas, int x, int listTop, int visibleRows,
                                      int total, int scroll, boolean active) {
        if (total <= visibleRows) return;
        int trackH = visibleRows * ROW_H;
        canvas.fill(x, listTop, 2, trackH, CAP_FACE);
        int thumbH = Math.max(12, trackH * visibleRows / total);
        int maxScroll = total - visibleRows;
        int thumbY = listTop + (trackH - thumbH) * scroll / maxScroll;
        canvas.fill(x, thumbY, 2, thumbH, active ? GOLD : DIM);
    }
}
