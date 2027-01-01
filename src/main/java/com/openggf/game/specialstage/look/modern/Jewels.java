package com.openggf.game.specialstage.look.modern;

import com.openggf.game.specialstage.look.LookKit;

/** Gold wire and cut stones. Both displays use the same meshes, facets and light. */
public final class Jewels {
    private Jewels() { }

    public static Copies rings(int room) {
        return new Copies(new int[] {3, 3}, ring(36, 12, 0.22), new int[] {4, 3}, room);
    }

    public static LookKit.Mesh emerald() {
        return new LookKit.Mesh(3, 3, 3).vertices(gem());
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

    /** A six-sided cut stone that faces +z: a flat table, a crown of facets, and a point behind. */
    private static float[] gem() {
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
}
