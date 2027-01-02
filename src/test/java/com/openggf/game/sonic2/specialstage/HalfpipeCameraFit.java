package com.openggf.game.sonic2.specialstage;

import com.openggf.data.Rom;
import com.openggf.game.sonic2.specialstage.look.HalfpipePictures;
import com.openggf.game.sonic2.specialstage.look.HalfpipePictures.View;
import com.openggf.game.sonic2.specialstage.look.HalfpipeTrack;
import com.openggf.tests.RomTestUtils;
import com.openggf.tools.PresentationOffscreenTestContext;

import java.io.IOException;
import java.util.Arrays;
import java.util.Locale;

/**
 * Works out the camera table in {@link Sonic2SpecialStageSidePictures}: how far off the smooth ride each of the
 * ROM's 56 track pictures was drawn from.
 *
 * <p>Purpose: after a change to the shape or the paint of the pipe, {@code tools/special-stage-looks/look.sh cameras}
 * prints the table again, in the form the class keeps it. Input: the Sonic 2 ROM the tests find. Origin: issue #1718.
 * Each camera moves in small steps for as long as the drawn pipe comes to agree better with the outer dots
 * of the ROM's picture, where the widened sides have to join on.</p>
 */
final class HalfpipeCameraFit {
    /** First step along, right, up, round, tilted and for the nearest ring. */
    private static final double[] STEP = {.12, .02, .03, .02, .02, .12};
    private static final int PICTURES = Sonic2SpecialStageConstants.TRACK_FRAME_COUNT, LINES = HalfpipePictures.LINES;
    private static final int DOTS = HalfpipePictures.DOTS, AT_ONCE = 128, ROUNDS = 40;
    /** Dots that count on each side, and how many of those count three times. */
    private static final int EDGE = 21, JOIN = 4;
    /** What a camera must gain, in dots, for every first step it goes from the smooth ride. */
    private static final double KEEP_STILL = 0.75;

    private final HalfpipeTrack track = new HalfpipeTrack(Sonic2SpecialStageSidePictures.SAMPLE_LAYOUT);
    private final byte[][] rom = new byte[PICTURES][];
    private final double[] places = Sonic2SpecialStageSidePictures.places();

    private HalfpipeCameraFit(Sonic2SpecialStageDataLoader loader) throws IOException {
        for (int picture = 0; picture < PICTURES; picture++) rom[picture] = Sonic2SpecialStageSidePictures.romPicture(loader, picture);
    }

    public static void main(String[] args) throws Exception {
        try (Rom file = new Rom(); var ignored = PresentationOffscreenTestContext.open(16, 16)) {
            file.open(RomTestUtils.ensureSonic2RomAvailable().getAbsolutePath());
            new HalfpipeCameraFit(new Sonic2SpecialStageDataLoader(file)).run();
        }
    }

    private void run() throws IOException {
        double[][] off = new double[PICTURES][STEP.length];
        int[] same = new int[PICTURES];
        Arrays.setAll(same, i -> i);
        double[] cost = costs(off, same);
        double smooth = Arrays.stream(cost).sum(), now = Arrays.stream(costs(Sonic2SpecialStageSidePictures.OFF, same)).sum();
        double[] scale = new double[PICTURES];
        Arrays.fill(scale, 1);
        int ways = STEP.length * 2;
        for (int round = 0; round < ROUNDS; round++) {
            double[][] trials = new double[PICTURES * ways][];
            int[] pictures = new int[trials.length];
            for (int i = 0; i < trials.length; i++) {
                int picture = pictures[i] = i / ways, number = i % ways / 2;
                trials[i] = off[picture].clone();
                trials[i][number] += (i % 2 == 0 ? 1 : -1) * STEP[number] * scale[picture];
            }
            double[] costs = costs(trials, pictures);
            for (int picture = 0; picture < PICTURES; picture++) {
                int best = -1;
                double least = cost[picture] - .25;
                for (int i = picture * ways; i < (picture + 1) * ways; i++) {
                    if (costs[i] < least) {
                        least = costs[i];
                        best = i;
                    }
                }
                if (best < 0) scale[picture] *= .6;
                else {
                    off[picture] = trials[best];
                    cost[picture] = least;
                }
            }
        }
        for (double[] numbers : off) {
            StringBuilder line = new StringBuilder("{");
            for (int i = 0; i < numbers.length; i++) {
                // Angles need one more digit than distances.
                String number = String.format(Locale.ROOT, i == 3 || i == 4 ? "%.4f" : "%.3f", numbers[i]).replaceFirst("0+$", "")
                        .replaceFirst("\\.$", "").replaceFirst("^(-?)0\\.", "$1.");
                line.append(i == 0 ? "" : ", ").append(number.equals("-0") ? "0" : number);
            }
            System.out.println(line.append("},"));
        }
        System.out.printf(Locale.ROOT, "wrong dots at the edges: %.0f on the smooth ride, %.0f with the table there is, %.0f with these%n",
                smooth, now, Arrays.stream(cost).sum());
    }

    private double[] costs(double[][] trials, int[] pictures) throws IOException {
        double[] cost = new double[trials.length];
        for (int from = 0; from < trials.length; from += AT_ONCE) {
            View[] views = new View[Math.min(AT_ONCE, trials.length - from)];
            for (int i = 0; i < views.length; i++) {
                double[] t = trials[from + i];
                views[i] = new View(places[pictures[from + i]] + t[0], t[1], t[2], t[3], t[4], t[5]);
            }
            byte[] drawn = HalfpipePictures.draw(track, views, DOTS);
            for (int i = 0; i < views.length; i++) {
                byte[] real = rom[pictures[from + i]];
                double sum = 0;
                for (int n = 0; n < STEP.length; n++) sum += Math.abs(trials[from + i][n]) / STEP[n] * KEEP_STILL;
                for (int line = 0; line < LINES; line++) {
                    for (int out = 0; out < EDGE; out++) {
                        for (int x : new int[] {line * DOTS + out, line * DOTS + DOTS - 1 - out}) {
                            if (Sonic2SpecialStageSidePictures.paint(drawn[i * LINES * DOTS + x])
                                    != Sonic2SpecialStageSidePictures.paint(real[x])) sum += out < JOIN ? 3 : 1;
                        }
                    }
                }
                cost[from + i] = sum;
            }
        }
        return cost;
    }
}
