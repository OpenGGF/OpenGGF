package com.openggf.game.sonic3k.specialstage;

import com.openggf.game.specialstage.look.LookFrame;
import com.openggf.game.specialstage.look.LookImage;
import com.openggf.game.specialstage.look.LookSprite;

import java.util.ArrayList;
import java.util.List;

/** One picture. The painter holds no reference to the grid, the players or the stage. */
final class S3kLookFrame extends LookFrame {
    final S3kLookMotion.View view;
    final int firstColour;
    final List<Cell> cells = new ArrayList<>();
    final List<LookSprite> people = new ArrayList<>(2);
    LookImage shadows;
    final List<LookSprite> overlay = new ArrayList<>(6);

    S3kLookFrame(S3kLookMotion.View view, int firstColour) {
        this.view = view;
        this.firstColour = firstColour;
    }

    /** Far to near. On the far side only the part above the horizon shows. */
    record Cell(int index, int type, float x, float y, float scale, double facing, LookImage image) {}
}
