package sitarhero;

import sitarhero.controls.MappedControls.Frame;

/** Taps on the strike line supplement the independent fingers on the virtual pad. */
final class TouchTargets {
    // Leave a thumb on either side of the 400-pixel scene. The highway
    // renderer, lane labels and hit tests must use the same width.
    static final int WIDTH = 160;
    private int lane;
    private boolean bend;

    static int laneAt(int x, int lanes, boolean lefty) {
        if (x < 0 || x >= WIDTH) return 0;
        int index = x * lanes / WIDTH;
        return 1 << (lefty ? lanes - index - 1 : index);
    }

    void clear() {
        lane = 0;
        bend = false;
    }

    // A scene pointer has one sample per tick. Apply new edges only to the
    // final observation. Earlier timestamped pad events retain the prior hold.
    Frame apply(Frame frame, boolean finalSample, boolean down, boolean pressed,
                int x, int y, int lanes, boolean drums, boolean lefty) {
        boolean strike = false, power = false;
        if (finalSample) {
            if (!down || pressed) clear();
            if (pressed) {
                if (y >= 150) {
                    lane = laneAt(x, lanes, lefty);
                    strike = lane != 0;
                } else if (x < WIDTH / 2) power = true;
                else bend = !drums;
            }
        }
        return new Frame(frame.timestamp(), frame.frets() | lane,
                frame.directPressed() | (strike ? lane : 0), frame.strum() || strike && !drums,
                frame.power() || power, frame.pause(), bend ? 1f : frame.whammy());
    }
}
