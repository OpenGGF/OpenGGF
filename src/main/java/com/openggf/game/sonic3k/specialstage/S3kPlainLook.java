package com.openggf.game.sonic3k.specialstage;

import com.openggf.game.specialstage.look.LookArt;
import com.openggf.game.specialstage.look.LookKit;
import com.openggf.game.specialstage.look.LookTarget;
import com.openggf.game.specialstage.look.PlainStage;

import java.io.IOException;

import static com.openggf.game.sonic3k.specialstage.S3kSpecialStageBall.*;

/** A ray through each floor pixel, with the ROM's own flat colours, stars and sprites. */
final class S3kPlainLook extends PlainStage<S3kLookFrame> {
    private LookKit.Program ball;
    private Stars stars;

    S3kPlainLook() {
        super(false, false, skyLines());
    }

    @Override protected void furnish(LookArt art) throws IOException {
        ball = cover("spheres/ball.frag");
        stars = new Stars(art, false);
    }

    @Override protected void backdrop(S3kLookFrame frame, LookTarget target) {
        stars.draw(frame, target, 4 * frame.view.angle(), frame.view.skyY());
        // Behind the horizon a sphere still peeks over the top. Let the ball cut it off.
        cells(frame, target, true);
        sprites.flush();
    }

    @Override protected void ground(S3kLookFrame frame, LookTarget target, boolean smooth) {
        frame.surface(ball.use(), target).set("uFine", smooth ? 1 : 0)
                .live("uTileA", frame, frame.firstColour).live("uTileB", frame, frame.firstColour ^ 4);
        screen.draw();
    }

    @Override protected void front(S3kLookFrame frame, LookTarget target) {
        sprites.add(frame.shadows, target.screenX(0), 0, 1, 0, -1, 0, 0, 0, 0.5f);
        cells(frame, target, false);
        for (var person : frame.people) sprites.original(person);
        for (var sign : frame.overlay) sprites.original(sign);
    }

    private void cells(S3kLookFrame frame, LookTarget target, boolean behind) {
        for (var cell : frame.cells) {
            // A flat sprite reaches a few dots below the horizon even when its
            // centre is on the crest. Ease those dots in as it comes over. The
            // part above the horizon is always opaque in at least one pass.
            double near = (cell.facing() - RADIUS) / HALF_CELL;
            float alpha = (float) Math.clamp(1 + (behind ? -near : near), 0, 1);
            if (alpha > 0) {
                sprites.add(cell.image(), target.screenX(cell.x()), cell.y(), cell.scale(), 0, -1, 1, 1, 1, alpha);
            }
        }
    }
}
