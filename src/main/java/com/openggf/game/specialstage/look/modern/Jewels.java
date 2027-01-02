package com.openggf.game.specialstage.look.modern;

import com.openggf.game.specialstage.look.LookKit;

/** Gold wire and cut stones for both special stages. */
public final class Jewels {
    private static final double TABLE = 0.58, CROWN = 0.34, RIM = 0.04, POINT = 0.94;
    private static final int ROUND_SIDES = 12;
    private static final double FACE = 0.56, FACE_HEIGHT = 0.83, SHOULDER = 0.88, SHOULDER_HEIGHT = 0.48;

    private Jewels() { }

    public static Copies rings(int room) {
        return new Copies(new int[] {3, 3}, ring(36, 12, 0.22), new int[] {4, 3}, room);
    }

    public static LookKit.Mesh emerald() {
        return gem(6, 0.89, 0.62);
    }

    /** A brilliant seen from the side, with a wider girdle and a deep point. */
    public static LookKit.Mesh brilliant() {
        return gem(8, 0.96, POINT);
    }

    /** Lift the brilliant so its silhouette, from the table to the point, stays centred as the eye rises. */
    public static double brilliantCentre(double sine, double cosine) {
        double rim = sine + RIM * cosine;
        double top = Math.max(rim, TABLE * sine + CROWN * cosine);
        double bottom = Math.max(rim, POINT * cosine);
        return (bottom - top) / 2;
    }

    /** A round stone. Offset alternate rings by half a facet to make the triangular cuts. */
    public static LookKit.Mesh roundCut() {
        double[] widths = {FACE, SHOULDER, 1, SHOULDER, FACE};
        double[] heights = {FACE_HEIGHT, SHOULDER_HEIGHT, 0, -SHOULDER_HEIGHT, -FACE_HEIGHT};
        double[][][] rings = new double[widths.length][ROUND_SIDES][];
        for (int i = 0; i < rings.length; i++) for (int j = 0; j < ROUND_SIDES; j++) {
            double angle = (2 * j + i) * Math.PI / ROUND_SIDES;
            rings[i][j] = new double[] {widths[i] * Math.cos(angle), widths[i] * Math.sin(angle), heights[i]};
        }
        Floats v = new Floats();
        for (int j = 0; j < ROUND_SIDES; j++) {
            int next = (j + 1) % ROUND_SIDES;
            facet(v, new double[]{0, 0, FACE_HEIGHT}, rings[0][j], rings[0][next], 1);
            facet(v, new double[]{0, 0, -FACE_HEIGHT}, rings[4][j], rings[4][next], 1);
            for (int i = 0; i < rings.length - 1; i++) {
                double[][] a = rings[i], b = rings[i + 1];
                facet(v, a[j], a[next], b[j], 7);
                facet(v, b[j], b[next], a[next], 7);
            }
        }
        return new LookKit.Mesh(3, 3, 3).vertices(v.trimmed());
    }

    /** The cap, shoulder and waist take turns defining the silhouette as the stone tips. */
    public static double roundHeight(double sine, double cosine) {
        double shoulder = SHOULDER * Math.cos(Math.PI / ROUND_SIDES) * sine + SHOULDER_HEIGHT * Math.abs(cosine);
        double face = FACE * sine + FACE_HEIGHT * Math.abs(cosine);
        return Math.max(sine, Math.max(shoulder, face));
    }

    /** Strips between neighbouring cross-sections; every vertex of {@code sections[i]} meets its fellow in the next. */
    public static void loft(Floats v, double[][][] sections) {
        for (int i = 0; i + 1 < sections.length; i++) {
            double[][] near = sections[i], far = sections[i + 1];
            v.add(near[0]);
            for (int j = 0; j < near.length; j++) v.add(near[j]).add(far[j]);
            v.add(far[far.length - 1]);
        }
    }

    /** A point of a surface: where it is, then its normal. */
    public static double[] solid(double x, double y, double z, double nx, double ny, double nz) {
        double n = Math.sqrt(nx * nx + ny * ny + nz * nz);
        return new double[] {x, y, z, nx / n, ny / n, nz / n};
    }

    /** A ring standing up, facing z: position, then its normal. Its wire is a little flatter than round. */
    private static float[] ring(int around, int through, double wire) {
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

    /** A cut stone facing +z with a flat table, a crown of facets and a point behind. */
    private static LookKit.Mesh gem(int sides, double shoulder, double depth) {
        int cuts = 2 * sides;
        double[][] table = new double[sides][], girdle = new double[cuts][], under = new double[cuts][];
        for (int i = 0; i < cuts; i++) {
            double a = Math.PI / 2 + i * Math.PI / sides, r = i % 2 == 0 ? 1 : shoulder;
            girdle[i] = new double[] {Math.cos(a) * r, Math.sin(a) * r, RIM};
            under[i] = new double[] {Math.cos(a) * r, Math.sin(a) * r, -RIM};
            if (i % 2 == 0) table[i / 2] = new double[] {Math.cos(a) * TABLE, Math.sin(a) * TABLE, CROWN};
        }
        Floats v = new Floats();
        for (int i = 0; i < sides; i++) {
            double[] here = table[i], next = table[(i + 1) % sides];
            facet(v, new double[] {0, 0, CROWN}, here, next, 1);
            facet(v, here, girdle[(i * 2 + cuts - 1) % cuts], girdle[i * 2], 7);
            facet(v, here, girdle[i * 2], girdle[i * 2 + 1], 7);
            facet(v, here, girdle[i * 2 + 1], next, 7);
        }
        for (int i = 0; i < cuts; i++) {
            int j = (i + 1) % cuts;
            facet(v, girdle[i], under[i], girdle[j], 0);
            facet(v, girdle[j], under[i], under[j], 0);
            facet(v, under[i], new double[] {0, 0, -depth}, under[j], 7);
        }
        return new LookKit.Mesh(3, 3, 3).vertices(v.trimmed());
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
}
