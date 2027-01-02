package com.openggf.game.soniccd.special;

import com.openggf.tools.SpecialStageLookCaptureTool;

import java.util.ArrayDeque;
import java.util.Arrays;

/**
 * Film a machine at close range. Adapted from the stage one design study for the
 * Modern display. Put Sonic down once after the title. After that, send pad input only.
 * The capture tool's rows count from entry. Pad intervals count from the start of the drive.
 *
 * <pre>
 * look.sh tour 2190,1672,128 2368,1664,20 2800,1690,20 2770,1500,20 \
 *     --scd-stage 1 --display MODERN --rows 320-520 --out target/springs
 * START is x,y,yaw (512 units per turn). Each AIM is x,y,reach.
 * An optional first-last:mask holds buttons on [first,last), e.g. 30-82:32 for C.
 * </pre>
 */
final class CdCourseTour {
    private record Aim(int x, int y, int reach) {}
    private record Press(int first, int last, int mask) {}

    private final ArrayDeque<Aim> course = new ArrayDeque<>();
    private final ArrayDeque<Press> presses = new ArrayDeque<>();
    private int start = -1;

    public static void main(String[] args) throws Exception {
        var drive = new CdCourseTour();
        int i = 0;
        while (i < args.length && !args[i].startsWith("--")) {
            String point = args[i++];
            int[] v = Arrays.stream(point.split("[,:-]")).mapToInt(Integer::decode).toArray();
            if (v.length != 3) throw new IllegalArgumentException("Expected x,y,yaw, x,y,reach or first-last:mask");
            if (point.contains(":")) drive.presses.add(new Press(v[0], v[1], v[2]));
            else drive.course.add(new Aim(v[0], v[1], v[2]));
        }
        if (drive.course.isEmpty()) throw new IllegalArgumentException("Give a start at x,y,yaw");
        SpecialStageLookCaptureTool.filmCdDrive(Arrays.copyOfRange(args, i, args.length), drive::pad);
        if (drive.start < 0) throw new IllegalArgumentException("Drive starts after the last requested row");
    }

    private int pad(CdSpecialStageSession game) {
        var sonic = game.stage().sonic();
        if (start < 0) {
            if (game.phase() != 0 || game.fadingIn() || game.stage().stageInactive()
                    || sonic.routine != CdSpecialStageSonic.GROUND || game.titleX() <= 400) return 0;
            start = game.frameCount();
            var at = course.remove();
            sonic.x = at.x << 16;
            sonic.y = at.y << 16;
            sonic.yaw = at.reach << 16;
            sonic.speed = 0xA00;
            game.stage().rings = 20;
            System.out.println("Drive starts at row " + start);
        }
        int held = 0, row = game.frameCount() - start;
        for (Press p : presses) if (row >= p.first && row < p.last) held |= p.mask;
        while (!course.isEmpty()) {
            var aim = course.element();
            double dx = aim.x - sonic.x / 65536.0, dy = aim.y - sonic.y / 65536.0;
            if (Math.hypot(dx, dy) >= aim.reach) {
                double off = Math.IEEEremainder(Math.atan2(dx, -dy) * 256 / Math.PI - (sonic.yaw >> 16), 512);
                return held | (off > 9 ? 4 : off < -9 ? 8 : 0);
            }
            course.remove();
        }
        return held;
    }
}
