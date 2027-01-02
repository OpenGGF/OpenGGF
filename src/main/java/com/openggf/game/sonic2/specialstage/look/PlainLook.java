package com.openggf.game.sonic2.specialstage.look;

import com.openggf.game.specialstage.look.LookArt;
import com.openggf.game.specialstage.look.LookImage;
import com.openggf.game.specialstage.look.LookSprite;
import com.openggf.game.specialstage.look.LookTarget;
import com.openggf.game.specialstage.look.PlainStage;

import java.io.IOException;

/**
 * The ROM's own picture redrawn as shapes: same colours, same flat shading, same sprites, smooth
 * and sharp at any size.
 *
 * <p>The ROM drew its track in dots two pixels wide and two high, 112 lines of them, under sprites and
 * counters with 224. Given a number of lines, this draws the track in hard-edged dots of the same shape.</p>
 */
public final class PlainLook extends PlainStage<HalfpipeFrame> {
    /** Nothing nearer to the camera than this many radii is drawn. */
    private static final double NEAR = 0.3;

    private PlainPipe pipe;
    private Stars stars;
    private final HalfpipeTrack.Pose pose = new HalfpipeTrack.Pose();
    private final double[] at = new double[3], spot = new double[3];

    public PlainLook() {
        super(true, true, 0);
    }

    @Override protected void furnish(LookArt art) throws IOException {
        pipe = keep(new PlainPipe());
        stars = new Stars(art, true);
    }

    @Override protected void warmUp() {
        pipe.rehearse();
    }

    @Override protected void backdrop(HalfpipeFrame frame, LookTarget target) {
        stars.draw(frame, target, frame.skyScrollX, frame.skyScrollY);
    }

    @Override protected void ground(HalfpipeFrame frame, LookTarget target, boolean smooth) {
        pipe.draw(frame, target, smooth);
    }

    @Override protected void front(HalfpipeFrame frame, LookTarget target) {
        float middle = target.logicalWidth / 2;
        for (HalfpipeFrame.Item item : frame.items) {
            if (item.shadow == null) continue;
            double angle = Math.toRadians(item.degrees);
            frame.track.pose(item.s, pose).at(Math.sin(angle) * HalfpipeTrack.SHADOW_RADIUS,
                    -Math.cos(angle) * HalfpipeTrack.SHADOW_RADIUS, 0, at);
            add(frame, target, item.shadow, at);
        }
        addArchRings(frame, target);
        for (HalfpipeFrame.Player player : frame.players) {
            sprites.add(player.shadow, middle + player.shadowX, player.shadowY, 1, 0, -1, 1, 1, 1, 1);
        }
        // The ROM shows rings and bombs behind the runners until one is touched, then its sparkle or blast in front.
        addItems(frame, target, false);
        for (HalfpipeFrame.Player player : frame.players) {
            if (!player.visible) continue;
            sprites.add(player.body, middle + player.screenX, player.screenY, 1, 0, -1, 1, 1, 1, 1);
            sprites.add(player.tails, middle + player.screenX, player.screenY, 1, 0, -1, 1, 1, 1, 1);
        }
        addItems(frame, target, true);
        for (LookSprite ring : frame.spilledRings) sprites.original(ring);
        for (LookSprite sprite : frame.overlay) if (sprite.role != LookSprite.Role.RAINBOW) sprites.original(sprite);
    }

    /** The checkpoint's rings. The ROM moves them once a picture, like its arches. Here they stay round the balls and grow with them. */
    private void addArchRings(HalfpipeFrame frame, LookTarget target) {
        for (HalfpipeFrame.Event e : frame.events) {
            if (e.kind != HalfpipeFrame.EventKind.CHECKPOINT || frame.archRing == null) continue;
            double size = 2 * HalfpipeTrack.BALL_RING * HalfpipeCamera.FOCAL / tall(frame.archRing);
            for (int i = 0; i < HalfpipeTrack.BALLS; i++) {
                frame.track.ball(e.s, i, at);
                frame.track.pose(at[2], pose).at(at[0], at[1], 0, at);
                frame.camera.project(at, target.logicalWidth, spot);
                if (spot[2] > NEAR) sprites.add(frame.archRing, (float) spot[0], (float) spot[1], (float) (size / spot[2]), 0, -1, 1, 1, 1, 1);
            }
        }
    }

    /** The lines between the top and the bottom of what a picture shows. */
    private static int tall(LookImage image) {
        int first = 0, last = image.pixels.length - 1;
        while (first < last && image.pixels[first] == 0) first++;
        while (last > first && image.pixels[last] == 0) last--;
        return last / image.width - first / image.width + 1;
    }

    private void addItems(HalfpipeFrame frame, LookTarget target, boolean touched) {
        for (HalfpipeFrame.Item item : frame.items) {
            if (item.sprite != null && item.touched == touched) add(frame, target, item.sprite.image, item.world);
        }
    }

    private void add(HalfpipeFrame frame, LookTarget target, LookImage image, double[] world) {
        frame.camera.project(world, target.logicalWidth, spot);
        if (spot[2] > NEAR) sprites.add(image, (float) spot[0], (float) spot[1], 1, 0, -1, 1, 1, 1, 1);
    }
}
