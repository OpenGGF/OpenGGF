package com.openggf.level;

import com.openggf.game.GameServices;
import com.openggf.graphics.ArenaMaskState;

/**
 * Sample settled walls and the actual arena mask during the hosted routes.
 * Enable with -Dopenggf.test.trackArenas=true on TestBossRushIsland.
 * Originated in the 14 December 2026 Angel Island widescreen report.
 */
public final class BossArenaSurvey {
    private String name;
    private int min, max, width, age, settle, samples, left, right, worst;

    public void sample(String active) {
        var level = GameServices.levelOrNull();
        if (active == null || level == null) {
            report();
            return;
        }
        var camera = level.camera;
        if (!active.equals(name) || min != camera.getMinX() || max != camera.getMaxX()
                || width != camera.getWidth()) {
            report();
            name = active;
            min = camera.getMinX();
            max = camera.getMaxX();
            width = camera.getWidth();
            // A gate can close ahead of the player (MTZ by $30 pixels).
            // Budget the initial distance to the room at two pixels per step.
            int excess = width - ArenaMaskState.NATIVE_WIDTH;
            int target = min + (max - min - excess) / 2;
            int distance = max - min <= excess ? Math.abs(target - camera.getX()) : 0;
            settle = Math.max((excess + 3) / 4, (distance + 1) / 2);
        }
        int extra = width - ArenaMaskState.NATIVE_WIDTH;
        if (extra <= 0 || max < min || ++age <= settle) return;
        var mask = LevelScrollPresentation.captureArenaMask(level);
        int l = mask.left();
        int r = width - mask.right();
        // Shake is intentional. Judge the unshaken room while reporting
        // the visible margins from the frame with the greatest error.
        int imbalance = max - min < extra
                ? Math.abs(l - r + 2 * (camera.getXWithShake() - camera.getX())) : l + r;
        if (samples++ == 0 || imbalance > worst) {
            worst = imbalance;
            left = l;
            right = r;
        }
    }

    public void report() {
        if (samples != 0) {
            System.out.printf("Boss arena %s %dpx walls %04X..%04X settled %d margins %d/%d max error %d%n",
                    name, width, min, max, samples, left, right, worst);
        }
        name = null;
        age = samples = 0;
    }
}
