package com.openggf.game.sonic2.specialstage.look.modern;

import java.util.ArrayList;
import java.util.List;

import static com.openggf.game.sonic2.specialstage.look.HalfpipeTrack.RIM;
import static com.openggf.game.sonic2.specialstage.look.HalfpipeTrack.RIM_BAND;
import static com.openggf.game.sonic2.specialstage.look.HalfpipeTrack.STRIPE_INNER;
import static com.openggf.game.sonic2.specialstage.look.HalfpipeTrack.STRIPE_OUTER;

/** The solid shapes of the stage, as plain vertex lists. */
final class Shapes {
    // Sizes the shaders know too, in pipe radii.
    /** The slope of the frame's edge and how far the frame stands off the glass, as in pipe.frag and pipe.glsl. */
    private static final double BEVEL = 0.014, RAISED = 0.013;
    /** Half a hoop's width, and the radius of its corners under the rim and at the stripes, as in pipe.frag. */
    private static final double HOOP = 0.145, RIM_CURVE = 0.095, STRIPE_CURVE = 0.035;
    private static final int CURVE = 7;
    /** The middle of a rail and half its width and height, as in rail.vert. */
    private static final double RAIL_OUT = 0.920, RAIL_UP = 0.058, RAIL_WIDE = 0.034, RAIL_HIGH = 0.040;
    /** The arches' rods run through the caps of the lamps and stand on the rim's rolled lip. */
    private static final double ARCH_OUT = 1.014, ARCH_UP = 0.975, ARCH_FOOT = 0.044, ROD = 0.0115;
    /** Finest step round the pipe, in degrees. */
    private static final double FINE = 3.2;

    private Shapes() { }

    /** Strips between neighbouring cross-sections; every vertex of {@code sections[i]} meets its fellow in the next. */
    private static void loft(Floats v, double[][][] sections) {
        for (int i = 0; i + 1 < sections.length; i++) {
            double[][] near = sections[i], far = sections[i + 1];
            v.add(near[0]);
            for (int j = 0; j < near.length; j++) v.add(near[j]).add(far[j]);
            v.add(far[far.length - 1]);
        }
    }

    /** Places from corner to corner, no further apart than looks round. Each corner is degrees and height. */
    private static List<double[]> round(double[][] corners) {
        List<double[]> places = new ArrayList<>(List.of(corners[0]));
        for (int i = 1; i < corners.length; i++) {
            double[] a = corners[i - 1], b = corners[i];
            int steps = Math.max(1, (int) Math.ceil(Math.abs(b[0] - a[0]) / FINE - 1e-9));
            for (int k = 1; k <= steps; k++) places.add(new double[] {a[0] + (b[0] - a[0]) * k / steps, a[1] + (b[1] - a[1]) * k / steps});
        }
        return places;
    }

    /**
     * The pipe, one strip per row, near to far: pictures past the base, degrees around, how far up the frame's edge, how
     * far round the rolled lip. Floor, stripes, walls and rims, with a slope wherever glass meets the frame.
     */
    static float[] pipe(int behind, int ahead, int perPicture) {
        double slope = Math.toDegrees(BEVEL);
        List<double[]> right = round(new double[][] {{0, 0}, {STRIPE_INNER - slope, 0}, {STRIPE_INNER, 1}, {STRIPE_OUTER, 1}, {STRIPE_OUTER + slope, 0},
                {RIM_BAND - slope, 0}, {RIM_BAND, 1}, {RIM, 1}});
        List<double[]> all = new ArrayList<>();
        int lip = 6;
        for (int i = lip; i > 0; i--) all.add(new double[] {-RIM, 1, 1.4 * Math.PI * i / lip});
        for (int i = right.size() - 1; i > 0; i--) all.add(new double[] {-right.get(i)[0], right.get(i)[1], 0});
        for (double[] each : right) all.add(new double[] {each[0], each[1], 0});
        for (int i = 1; i <= lip; i++) all.add(new double[] {RIM, 1, 1.4 * Math.PI * i / lip});
        double[][][] sections = new double[2][all.size()][];
        Floats v = new Floats();
        for (int row = 0; row < (behind + ahead) * perPicture; row++) {
            for (int side = 0; side < 2; side++) {
                double s = (double) (row + side) / perPicture - behind;
                for (int i = 0; i < all.size(); i++) sections[side][i] = new double[] {s, all.get(i)[0], all.get(i)[1], all.get(i)[2]};
            }
            loft(v, sections);
        }
        return v.trimmed();
    }

    /**
     * A hoop, let into the stripes and the rims: pipe radii past its middle, degrees around, how far up the frame's edge.
     * It grows wider in a curve where it meets them, the most under a rim. Its ends and its feet run a little into what
     * they meet, so that no gap opens in a bend.
     */
    static float[] hoop() {
        Floats v = new Floats();
        for (double[][] ends : new double[][][] {{{-RIM_BAND, RIM_CURVE}, {-STRIPE_OUTER, STRIPE_CURVE}},
                {{-STRIPE_INNER, STRIPE_CURVE}, {STRIPE_INNER, STRIPE_CURVE}}, {{STRIPE_OUTER, STRIPE_CURVE}, {RIM_BAND, RIM_CURVE}}}) {
            double from = ends[0][0], to = ends[1][0], r0 = ends[0][1], r1 = ends[1][1];
            // Each place: degrees, how high the bar is there, the radius of the curve, how far round it this is, and which way the end lies.
            List<double[]> places = new ArrayList<>();
            places.add(new double[] {from - 0.4, 0.7, r0, Math.PI / 2, -1});
            for (int i = CURVE; i > 0; i--) places.add(new double[] {from, 1, r0, Math.PI / 2 * i / CURVE, -1});
            for (double[] each : round(new double[][] {{from + Math.toDegrees(r0), 1}, {to - Math.toDegrees(r1), 1}})) places.add(new double[] {each[0], 1, 0, 0, 0});
            for (int i = 1; i <= CURVE; i++) places.add(new double[] {to, 1, r1, Math.PI / 2 * i / CURVE, 1});
            places.add(new double[] {to + 0.4, 0.7, r1, Math.PI / 2, 1});
            double[][][] sections = new double[4][places.size()][];
            for (int j = 0; j < places.size(); j++) {
                double[] at = places.get(j);
                for (int i = 0; i < 4; i++) {
                    // The outer two are the feet of the slope, straight out from the edge wherever that bends.
                    double foot = i == 0 || i == 3 ? BEVEL * 1.25 : 0, r = at[2] - foot;
                    double wide = HOOP + at[2] - r * Math.cos(at[3]), short_ = at[4] * Math.toDegrees(at[2] - (at[2] == 0 ? 0 : r * Math.sin(at[3])));
                    sections[i][j] = new double[] {i < 2 ? -wide : wide, at[0] - short_, foot > 0 ? -0.25 * at[1] : at[1]};
                }
            }
            loft(v, sections);
        }
        return v.trimmed();
    }

    /** A rail with a domed cap at both ends: which end 0..1, pictures from there, around 0..1, then thickness and the end it faces. */
    static float[] rail(int along, int around) {
        double cap = 0.070;
        double[][] dome = {{0, 0, -1}, {0, 0.55, -1}, {0.006, 0.92, -0.80}, {0.017, 1.16, -0.45}, {0.032, 1.24, 0}, {0.060, 1.24, 0}, {cap, 1.17, 0.55}, {cap, 1, 0.9}};
        List<double[]> rings = new ArrayList<>();
        for (double[] d : dome) rings.add(new double[] {0, d[0], d[1], d[2]});
        for (int i = 0; i <= along; i++) rings.add(new double[] {(double) i / along, cap * (1 - 2.0 * i / along), 1, 0});
        for (int i = dome.length - 1; i >= 0; i--) rings.add(new double[] {1, -dome[i][0], dome[i][1], -dome[i][2]});
        double[][][] sections = new double[rings.size()][around + 1][];
        for (int i = 0; i < sections.length; i++) {
            double[] r = rings.get(i);
            for (int j = 0; j <= around; j++) sections[i][j] = new double[] {r[0], r[1], (double) j / around, r[2], r[3]};
        }
        Floats v = new Floats();
        loft(v, sections);
        return v.trimmed();
    }

    /** A point of a surface: where it is, then its normal. */
    private static double[] solid(double x, double y, double z, double nx, double ny, double nz) {
        double n = Math.sqrt(nx * nx + ny * ny + nz * nz);
        return new double[] {x, y, z, nx / n, ny / n, nz / n};
    }

    /**
     * What holds a rail: a small plate on the rim's band, a slim arm that bends up from it, and a clip round the tube.
     * Out to the side, up and along the track in pipe radii, then the normal.
     */
    static float[] bracket() {
        Floats v = new Floats();
        double a = Math.toRadians(84), out = Math.sin(a), down = -Math.cos(a), px = out * (1 - RAISED), py = down * (1 - RAISED);
        // The plate: from its foot over a rounded edge to its middle.
        double[][] plate = {{1, 0, 1}, {1, 0.005, 0.8}, {0.80, 0.009, 0.2}, {0, 0.009, 0}};
        double[][][] sections = new double[plate.length][13][];
        for (int i = 0; i < plate.length; i++) {
            for (int j = 0; j <= 12; j++) {
                double t = 2 * Math.PI * j / 12, u = Math.cos(t), w = Math.sin(t), r = plate[i][0], high = plate[i][1], flat = plate[i][2];
                sections[i][j] = solid(px - down * u * r * 0.024 - out * high, py + out * u * r * 0.024 - down * high, w * r * 0.034,
                        -down * u * flat - out * (1 - flat), out * u * flat - down * (1 - flat), w * flat);
            }
        }
        loft(v, sections);
        // The arm: straight out of the rim, then up under the rail.
        double[] from = {px, py}, by = {RAIL_OUT - 0.002, py + 0.002}, to = {RAIL_OUT, RAIL_UP - RAIL_HIGH * 0.9};
        sections = new double[8][9][];
        for (int i = 0; i < sections.length; i++) {
            double t = (double) i / (sections.length - 1), thick = 0.0135 - 0.0035 * t;
            double x = (1 - t) * (1 - t) * from[0] + 2 * t * (1 - t) * by[0] + t * t * to[0], y = (1 - t) * (1 - t) * from[1] + 2 * t * (1 - t) * by[1] + t * t * to[1];
            double dx = (1 - t) * (by[0] - from[0]) + t * (to[0] - by[0]), dy = (1 - t) * (by[1] - from[1]) + t * (to[1] - by[1]), n = Math.hypot(dx, dy);
            for (int j = 0; j <= 8; j++) {
                double c = Math.cos(2 * Math.PI * j / 8), d = Math.sin(2 * Math.PI * j / 8), nx = -dy / n * c, ny = dx / n * c;
                sections[i][j] = solid(x + nx * thick, y + ny * thick, d * thick, nx, ny, d);
            }
        }
        loft(v, sections);
        // The clip.
        double[][] clip = {{-0.021, 0.98, -1}, {-0.020, 1.10, -0.7}, {-0.014, 1.17, 0}, {0.014, 1.17, 0}, {0.020, 1.10, 0.7}, {0.021, 0.98, 1}};
        sections = new double[clip.length][15][];
        for (int i = 0; i < clip.length; i++) {
            for (int j = 0; j <= 14; j++) {
                double c = Math.cos(2 * Math.PI * j / 14), d = Math.sin(2 * Math.PI * j / 14), n = Math.sqrt(1 - clip[i][2] * clip[i][2]);
                sections[i][j] = solid(RAIL_OUT + c * RAIL_WIDE * clip[i][1], RAIL_UP + d * RAIL_HIGH * clip[i][1], clip[i][0], c * n, d * n, clip[i][2]);
            }
        }
        loft(v, sections);
        return v.trimmed();
    }

    /** The rod of an arch, from lip to lip, with a small collar at each foot. Laid out as {@link #bracket}. */
    static float[] arch(int along, int around) {
        double start = Math.asin(ARCH_FOOT / ARCH_UP);
        double[][] foot = {{0, 2.1}, {0.012, 2.1}, {0.018, 1.7}, {0.022, 1}};
        List<double[]> places = new ArrayList<>(List.of(foot));
        for (int i = 1; i < along; i++) places.add(new double[] {0.022 + (Math.PI - 2 * start - 0.044) * i / along, 1});
        for (int i = foot.length - 1; i >= 0; i--) places.add(new double[] {Math.PI - 2 * start - foot[i][0], foot[i][1]});
        double[][][] sections = new double[places.size()][around + 1][];
        for (int i = 0; i < sections.length; i++) {
            double t = start + places.get(i)[0], x = Math.cos(t) * ARCH_OUT, y = Math.sin(t) * ARCH_UP, thick = ROD * places.get(i)[1];
            double nx = Math.cos(t) / ARCH_OUT, ny = Math.sin(t) / ARCH_UP, n = Math.hypot(nx, ny);
            for (int j = 0; j <= around; j++) {
                double c = Math.cos(2 * Math.PI * j / around), d = Math.sin(2 * Math.PI * j / around);
                sections[i][j] = solid(x + nx / n * c * thick, y + ny / n * c * thick, d * thick, nx / n * c, ny / n * c, d);
            }
        }
        Floats v = new Floats();
        loft(v, sections);
        return v.trimmed();
    }

    /** A ring standing up, facing z: position, then its normal. Its wire is a little flatter than round. */
    static float[] ring(int around, int through, double wire) {
        double flat = 0.84;
        double[][][] sections = new double[around + 1][through + 1][];
        for (int i = 0; i <= around; i++) {
            double a = 2 * Math.PI * i / around, x = Math.cos(a), y = Math.sin(a);
            for (int j = 0; j <= through; j++) {
                double b = 2 * Math.PI * j / through, c = Math.cos(b), d = Math.sin(b), r = 1 - wire + wire * c;
                sections[i][j] = solid(x * r, y * r, wire * d * flat, x * c, y * c, d / flat);
            }
        }
        Floats v = new Floats();
        loft(v, sections);
        return v.trimmed();
    }

    /** A shell a little wider than it is high, facing z, with a spike on every side: position, 1 on a spike, normal. */
    static float[] bomb(int around, int down) {
        double wide = 0.86, high = 0.72;
        Floats v = new Floats();
        for (int i = 0; i < down; i++) {
            for (int j = 0; j < around; j++) {
                int[][] corners = {{i, j}, {i + 1, j}, {i, j + 1}, {i, j + 1}, {i + 1, j}, {i + 1, j + 1}};
                for (int[] corner : corners) {
                    double a = Math.PI * corner[0] / down, b = 2 * Math.PI * corner[1] / around;
                    double x = Math.sin(a) * Math.cos(b), y = Math.cos(a), z = Math.sin(a) * Math.sin(b);
                    double[] p = solid(x * wide, y * high, z * high, x / wide, y / high, z / high);
                    v.add(p[0], p[1], p[2], 0, p[3], p[4], p[5]);
                }
            }
        }
        double[][] ways = {{1, 0, wide}, {-1, 0, wide}, {0, 1, high}, {0, -1, high}};
        int sides = 12;
        for (double[] way : ways) {
            for (int j = 0; j < sides; j++) {
                double a = 2 * Math.PI * j / sides, b = 2 * Math.PI * (j + 1) / sides, foot = way[2] * 0.965, tip = foot + 0.27;
                double[][] corners = {{a, foot, 0.135}, {b, foot, 0.135}, {(a + b) / 2, tip, 0}};
                for (double[] corner : corners) {
                    double c = Math.cos(corner[0]), z = Math.sin(corner[0]);
                    double[] p = solid(way[0] * corner[1] + way[1] * c * corner[2], way[1] * corner[1] + way[0] * c * corner[2], z * corner[2],
                            way[0] * 0.45 + way[1] * c, way[1] * 0.45 + way[0] * c, z);
                    v.add(p[0], p[1], p[2], 1, p[3], p[4], p[5]);
                }
            }
        }
        return v.trimmed();
    }

    /** A six-sided cut stone that faces +z: a flat table, a crown of facets, and a point behind. */
    static float[] gem() {
        double[][] table = new double[6][], girdle = new double[12][], under = new double[12][];
        for (int i = 0; i < 12; i++) {
            double a = Math.PI / 2 + i * Math.PI / 6, r = i % 2 == 0 ? 1 : 0.89;
            girdle[i] = new double[] {Math.cos(a) * r, Math.sin(a) * r, 0.04};
            under[i] = new double[] {Math.cos(a) * r, Math.sin(a) * r, -0.04};
            if (i % 2 == 0) table[i / 2] = new double[] {Math.cos(a) * 0.58, Math.sin(a) * 0.58, 0.34};
        }
        Floats v = new Floats();
        for (int i = 0; i < 6; i++) {
            double[] here = table[i], next = table[(i + 1) % 6];
            facet(v, new double[] {0, 0, 0.34}, here, next, 1);
            facet(v, here, girdle[(i * 2 + 11) % 12], girdle[i * 2], 7);
            facet(v, here, girdle[i * 2], girdle[i * 2 + 1], 7);
            facet(v, here, girdle[i * 2 + 1], next, 7);
        }
        for (int i = 0; i < 12; i++) {
            int j = (i + 1) % 12;
            facet(v, girdle[i], under[i], girdle[j], 0);
            facet(v, girdle[j], under[i], under[j], 0);
            facet(v, under[i], new double[] {0, 0, -0.62}, under[j], 7);
        }
        return v.trimmed();
    }

    /**
     * One flat triangle: position, its normal pointing away from the middle, and how far each vertex
     * is from the edges that were really cut. Bit i of {@code cut} is the edge opposite vertex i.
     */
    private static void facet(Floats v, double[] a, double[] b, double[] c, int cut) {
        double[] n = {(b[1] - a[1]) * (c[2] - a[2]) - (b[2] - a[2]) * (c[1] - a[1]), (b[2] - a[2]) * (c[0] - a[0]) - (b[0] - a[0]) * (c[2] - a[2]),
                (b[0] - a[0]) * (c[1] - a[1]) - (b[1] - a[1]) * (c[0] - a[0])};
        double size = Math.sqrt(n[0] * n[0] + n[1] * n[1] + n[2] * n[2]);
        if (n[0] * a[0] + n[1] * a[1] + n[2] * a[2] < 0) size = -size;
        double[][] corners = {a, b, c};
        for (int i = 0; i < 3; i++) {
            v.add(corners[i]).add(n[0] / size, n[1] / size, n[2] / size);
            for (int j = 0; j < 3; j++) v.add((cut >> j & 1) == 0 || i == j ? 1 : 0);
        }
    }

    /** A round flat shape of radius 1 as one strip. */
    static float[] disc(int sides) {
        Floats v = new Floats();
        for (int i = 0; i < sides; i++) {
            double a = Math.PI * (i + 1) / sides * (i % 2 == 0 ? 1 : -1) - (i % 2 == 0 ? Math.PI / sides : 0);
            v.add(Math.cos(a), Math.sin(a));
        }
        return v.trimmed();
    }

    /** A flat square of side 2, cut so that it can bend with the pipe. */
    static float[] patch(int across, int along) {
        Floats v = new Floats();
        for (int i = 0; i < along; i++) {
            double a = -1 + 2.0 * i / along, b = -1 + 2.0 * (i + 1) / along;
            for (int j = 0; j <= across; j++) {
                double x = -1 + 2.0 * j / across;
                if (j == 0) v.add(x, a);
                v.add(x, a, x, b);
                if (j == across) v.add(x, b);
            }
        }
        return v.trimmed();
    }
}
