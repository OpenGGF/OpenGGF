package com.openggf.game.coop;

import com.openggf.control.CoopDevices;
import com.openggf.control.CoopLocalInput;
import com.openggf.i18n.UiMessages;
import com.openggf.mods.ui.MenuTheme;
import com.openggf.mods.ui.PixelCanvas;

import static com.openggf.game.coop.CoopEvent.Kind.*;

/** Local authority for actions between two complete rows. Device IDs never enter the session. */
public final class CoopPause implements CoopLocalInput.Menu {
    private final CoopRoster roster;
    private CoopEvent hold;
    private int option;
    private boolean confirm;
    private boolean ending;
    private long accepted;
    private CoopEvent pending;

    private final java.util.function.LongSupplier pass;

    public CoopPause(CoopRoster roster, java.util.function.LongSupplier pass) {
        this.roster = roster;
        this.pass = pass;
    }
    public boolean paused() { return hold != null; }
    public boolean ending() { return ending; }
    public int missing() { return hold != null && hold.kind() == DISCONNECTED ? hold.seat() : -1; }

    /** Navigation belongs to this menu. Only its decision crosses the session boundary. */
    public void requestPause() {
        if (!paused() && pending == null) pending = decision(PAUSE, roster.pilot());
    }

    public void queue(int missing, int seat, int edge) {
        if (pending == null) pending = sample(missing, seat, edge);
    }

    public void betweenPasses(boolean active) {
        var event = pending;
        pending = null;
        if (event == null || !active && event.kind() == RESUME) return;
        apply(event);
    }

    private CoopEvent decision(CoopEvent.Kind kind, int seat) {
        return new CoopEvent(pass.getAsLong(), kind, seat, accepted + 1);
    }

    private CoopEvent sample(int missing, int seat, int edge) {
        if (missing >= 0 && missing != missing()) {
            return decision(DISCONNECTED, missing);
        }
        if (missing() >= 0 && missing < 0) {
            return decision(PAUSE, hold.seat());
        }
        if (seat < 0 || edge == 0) return null;
        if (!paused()) {
            if ((edge & CoopDevices.START) != 0) return decision(PAUSE, seat);
            return null;
        }
        if ((edge & CoopDevices.BACK) != 0) {
            option = 0;
            confirm = false;
            return null;
        }
        if ((edge & (CoopDevices.UP | CoopDevices.DOWN)) != 0) {
            option = Math.floorMod(option + ((edge & CoopDevices.UP) != 0 ? -1 : 1), 3);
            if (option == 1 && roster.activeCount() == 1) option = (edge & CoopDevices.UP) != 0 ? 0 : 2;
            confirm = false;
            return null;
        }
        if ((edge & (CoopDevices.START | CoopDevices.ACCEPT)) == 0) return null;
        if (option == 0) {
            if (missing < 0) return decision(RESUME, seat);
        } else if (!confirm) {
            confirm = true;
        } else if (option == 2) {
            return decision(END, seat);
        } else if (missing >= 0 || seat == hold.seat()) {
            return decision(LEAVE, hold.seat());
        }
        return null;
    }

    public void apply(CoopEvent event) {
        if (event.order() != accepted + 1) throw new IllegalStateException("Out-of-order co-op command");
        switch (event.kind()) {
            case PAUSE, DISCONNECTED -> hold = event;
            case RESUME -> {
                if (missing() >= 0 || !paused()) throw new IllegalStateException("Cannot resume this party");
                hold = null;
            }
            case LEAVE -> {
                roster.leave(event);
                hold = null;
            }
            case TEAM_WIPE, FREE_RESTART -> throw new IllegalArgumentException("Simulation event");
            case END -> { ending = true; hold = null; }
        }
        accepted = event.order();
        confirm = false;
        option = 0;
    }

    public void draw(PixelCanvas canvas) {
        if (hold == null) return;
        int top = (canvas.height() - 112) / 2;
        int x = (canvas.width() - 296) / 2;
        canvas.fill(x, top, 296, 112, MenuTheme.INK);
        canvas.fill(x, top, 296, 2, MenuTheme.GOLD);
        String who = "P" + (hold.seat() + 1);
        line(canvas, top + 10, who + "   " + (missing() >= 0 ? UiMessages.text("coop.lost") : UiMessages.text("coop.paused")), MenuTheme.CYAN);
        String hint = missing() >= 0 ? UiMessages.text("coop.connect") : UiMessages.text("coop.controls");
        if (option == 1) hint = missing() >= 0 ? UiMessages.text("coop.drop.any")
                : who + " " + UiMessages.text("coop.drop.only");
        line(canvas, top + 28, hint, MenuTheme.TEXT);
        for (int i = 0; i < 3; i++) {
            if (i == 1 && roster.activeCount() == 1) continue;
            String action = switch (i) {
                case 0 -> (missing() >= 0 ? UiMessages.text("coop.rejoin") : UiMessages.text("coop.resume"));
                case 1 -> UiMessages.text("coop.drop") + " " + who;
                default -> UiMessages.text("coop.end");
            };
            if (i == option && confirm) action += " ?";
            line(canvas, top + 48 + 17 * i, (i == option ? "> " : "") + action,
                    i == option ? MenuTheme.GOLD : MenuTheme.TEXT);
        }
        if (option == 1 && hold.seat() == roster.pilot()) {
            line(canvas, top + 98, UiMessages.text("coop.handoff"), MenuTheme.AMBER);
        }
    }

    private static void line(PixelCanvas canvas, int y, String text, int colour) {
        canvas.text(text, (canvas.width() - canvas.textWidth(text)) / 2, y, colour);
    }
}
