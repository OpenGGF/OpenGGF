package com.openggf.control;

/** Native stage providers describe the directions their live input actually consumes. */
public interface TouchStageControls {
    enum Directions {
        ALL(true, true), HORIZONTAL(false, false), FORWARD_AND_HORIZONTAL(true, false);

        public final boolean up;
        public final boolean down;

        Directions(boolean up, boolean down) {
            this.up = up;
            this.down = down;
        }
    }

    Directions touchDirections();
}
