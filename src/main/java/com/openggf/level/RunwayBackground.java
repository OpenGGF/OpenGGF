package com.openggf.level;

import com.openggf.graphics.color.DisplayColorConverter;
import com.openggf.level.render.PreparedRunwayBackground;
import com.openggf.level.render.ScenePresentationPass;
import com.openggf.level.render.ZonePictureSource;

/** Hosted-only projection and private GL resources for the incoming background. */
final class RunwayBackground {
    private final LevelManager manager;
    private final LevelRunway.Encounter target;
    private final PreparedRunwayBackground prepared;
    private final ScenePresentationPass pass = new ScenePresentationPass();
    private final int startsAt;
    private final int startTravel;

    RunwayBackground(LevelManager manager, LevelRunway.Encounter target, PreparedRunwayBackground prepared) {
        this.manager = manager;
        this.target = target;
        this.prepared = prepared;
        startsAt = manager.frameCounter;
        startTravel = travel();
    }

    private int travel() {
        return manager.camera.getX() + manager.runway.distance();
    }

    private int elapsed() {
        return Math.clamp(manager.frameCounter - startsAt, 0, LevelRunway.DISSOLVE_FRAMES);
    }

    boolean complete() { return elapsed() == LevelRunway.DISSOLVE_FRAMES; }

    ZonePictureSource.Picture picture(int frame, int width, int height) {
        var camera = manager.camera;
        var player = camera.getFocusedSprite();
        int elapsed = elapsed();
        // Project the travel still left in the fade at the runway's observed speed.
        // At full opacity the projection is the same arrival camera as takeAdvance().
        int remaining = (travel() - startTravel) * (LevelRunway.DISSOLVE_FRAMES - elapsed) / Math.max(elapsed, 1);
        int x = target.centreX() + camera.getX() - player.getCentreX() - remaining;
        int y = target.centreY() + camera.getY() - player.getCentreY();
        // An in-world advance keeps this level's clock. A prepared world instead
        // publishes its initial scroll before its first gameplay tick.
        long arrivalFrame = 0;
        boolean sameWorld = manager.runway.gameChange() == null;
        if (sameWorld) {
            arrivalFrame = switch (prepared.clock()) {
                case LEVEL_FRAME -> frame + 1L;
                case VINT -> com.openggf.game.session.EngineTiming.vIntRunCounter().value() + 1L;
            };
        }
        var picture = prepared.sample(target.zone(), target.act(), x, y, arrivalFrame, width, height,
                sameWorld ? manager.parallaxManager.checkpointScrollProvider() : null);
        var graphics = manager.graphicsManager;
        var profile = graphics.getDisplayColorProfile();
        var expansion = graphics.getDisplayColorExpansion();
        int[] pixels = picture.argb();
        for (int i = 0; i < pixels.length; i++) {
            int rgb = pixels[i];
            pixels[i] = 0xff000000 | DisplayColorConverter.toPackedRgb(
                    (rgb >>> 16) & 255, (rgb >>> 8) & 255, rgb & 255, profile, expansion);
        }
        return picture;
    }

    void enqueue(int frame, int width, int height) {
        float opacity = elapsed() / (float) LevelRunway.DISSOLVE_FRAMES;
        if (opacity <= 0) return;
        var graphics = manager.graphicsManager;
        var picture = picture(frame, width, height);
        graphics.registerCommand((cx, cy, cw, ch) -> pass.blendPicture(graphics, picture, opacity));
    }

    void close() {
        if (manager.graphicsManager.isGlInitialized()) pass.cleanup();
    }
}
