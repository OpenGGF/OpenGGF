package com.openggf.game.sonic3k.specialstage;

import com.openggf.game.specialstage.look.LookTarget;
import com.openggf.game.specialstage.look.modern.ModernScene;

import static com.openggf.game.sonic3k.specialstage.S3kSpecialStageBall.CENTRES;

/**
 * The view of the planet. The perspective is in the frame already, so places are in game pixels from the middle of the
 * stage, and how far off they are only says what hides what.
 */
final class S3kScene extends ModernScene<S3kLookFrame> {
    /** How far the depth buffer reaches from the crest, to us and away from us. */
    static final float DEPTH = 512;

    /** The palette entry of the first of the two tile colours. */
    int first;

    S3kScene() {
        // All of horizon.glsl and surface.glsl at once. Whoever includes them asks for the eye.
        fact("uEye", (program, name) -> frame.surface(program, target));
        fact("uScale", (program, name) -> program.set(name, 2 / target.logicalWidth, -2 / 224f));
        fact("uShell", (program, name) -> program.set(name, (float) CENTRES, DEPTH));
        fact("uClear", (program, name) -> program.set(name, (float) frame.view.spread(), (float) frame.view.clear()));
        fact("uPictureSize", (program, name) -> program.set(name, (float) target.width, target.height));
        fact("uOver", (program, name) -> program.set(name, 2 * DEPTH));
        fact("uTileA", (program, name) -> program.colour(name, frame, first));
        fact("uTileB", (program, name) -> program.colour(name, frame, first ^ 4));
        colour("uSky", 40);
        colour("uDawn", 41);
        colour("uBright", 42);
        colour("uStone", 50);
        // Rings are gold here and nothing else.
        fact("uFlash", (program, name) -> program.set(name, 1, 1, 0, 0));
        viewProjection[10] = -1 / DEPTH;
        viewProjection[14] = -1;
        viewProjection[15] = 1;
    }

    @Override public void begin(S3kLookFrame newFrame, LookTarget newTarget) {
        // The copy before the exit fade has the two tile colours in their initial order.
        first = newFrame.whiteSteps > 0 ? 56 : newFrame.firstColour;
        lensWide = viewProjection[0] = 2 / newTarget.logicalWidth;
        lensHigh = viewProjection[5] = 2 / 224f;
        super.begin(newFrame, newTarget);
    }
}
