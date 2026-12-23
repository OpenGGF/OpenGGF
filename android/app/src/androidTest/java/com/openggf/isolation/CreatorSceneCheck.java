package com.openggf.isolation;

import android.os.SystemClock;

/** Exercise a creator scene after the game shelf, including the change to gameplay controls. */
public final class CreatorSceneCheck {
    private CreatorSceneCheck() { }

    public static void enterBossRush(SessionClient game) {
        if (game.controls() != SessionWire.Controls.MENU) throw new AssertionError("Expected Extras");
        // The documented Boss Rush fixture opens Extras with its own row selected.
        game.update(new SessionInput(0x80, 0, false, false, -1, -1, false, 0));
        long deadline = SystemClock.elapsedRealtime() + 15_000;
        long first = -1;
        while (game.state() == SessionClient.State.PLAYING && SystemClock.elapsedRealtime() < deadline) {
            game.update(SessionInput.NONE);
            if (game.controls() != SessionWire.Controls.MENU) {
                if (first < 0) first = game.acceptedFrames();
                if (game.acceptedFrames() >= first + 60) return;
            } else if (first >= 0) {
                throw new AssertionError("Boss Rush returned to Extras");
            }
            SystemClock.sleep(10);
        }
        throw new AssertionError("Boss Rush scene unavailable: " + game.state() + " at " + game.acceptedFrames());
    }
}
