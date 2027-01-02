package com.openggf.game.sonic3k.specialstage;

import com.openggf.game.specialstage.look.LookFrame;
import com.openggf.game.specialstage.look.LookImage;
import com.openggf.game.specialstage.look.LookKit;
import com.openggf.game.specialstage.look.LookSprite;
import com.openggf.game.specialstage.look.LookTarget;

import java.util.ArrayList;
import java.util.List;

import static com.openggf.game.sonic3k.specialstage.S3kSpecialStageBall.*;

/** One picture. The painter holds no reference to the grid, the players or the stage. */
final class S3kLookFrame extends LookFrame {
    final S3kLookMotion.View view;
    final int firstColour;
    double ringTurn;
    int whiteSteps;
    final List<Cell> cells = new ArrayList<>();
    final List<LookSprite> people = new ArrayList<>(2);
    LookImage shadows;
    final List<LookSprite> overlay = new ArrayList<>(6);

    S3kLookFrame(S3kLookMotion.View view, int firstColour) {
        this.view = view;
        this.firstColour = firstColour;
    }

    LookKit.Program surface(LookKit.Program program, LookTarget target) {
        double a = view.angle() * Math.PI / 128;
        return program.set("uWidth", target.logicalWidth)
                .set("uEye", (float) DOWN, (float) AHEAD, (float) FOCAL)
                .set("uRadius", (float) RADIUS, (float) TANGENT_SQUARED)
                .set("uCell", (float) CELL).set("uHeading", (float) Math.cos(a), (float) Math.sin(a))
                .set("uPosition", (float) (view.x() % 2), (float) (view.y() % 2));
    }

    /** Far to near. On the far side only the part above the horizon shows. {@link S3kLookMotion#change} explains change. */
    record Cell(int index, int type, float x, float y, float scale, double facing, LookImage image, float radius, float change) {}
}
