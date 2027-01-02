package com.openggf.game.soniccd.special;

import com.openggf.game.specialstage.look.modern.Floats;

import static java.lang.Math.*;

/**
 * The profiles of the machines in map dots. X and Y are on the map, Z is up.
 * One shape per kind and distance, shared by every occurrence on the course.
 */
final class CdMachineMesh {
    // Materials in cd/machine.frag. Negative motion numbers identify rigid moving pieces.
    private static final int STEEL = 0, RUBBER = 1, LAMP = 2, BLUE = 3, BRIGHT = 4, BOLT = 5,
            DOME = 6, STAR = 7, PAD = 8, WHITE = 9, YELLOW = 10, PLATE = 11, GLASS = 12,
            DARK = 13, BLADE = 14, HUB = 15, JAW = 16, PIT = 17, TRIM = 18,
            ENAMEL = 19, LENS = 20, RIB = 21, BEAD = 22;
    private static final int ROTOR = -1, LEFT = -2, RIGHT = -3, RAM = -4;

    private final Floats points = new Floats();
    private final int level;

    CdMachineMesh(int level) { this.level = level; }

    float[] shape(CdCourse.Part part) {
        switch (part) {
            case RAIL -> rail();
            case STAR -> star();
            case SPRING -> spring();
            case FAN -> fan();
            case DOOR -> doors();
            case BOOSTER -> booster();
            case LAUNCHER -> launcher();
            default -> throw new IllegalArgumentException("No machine " + part);
        }
        return points.trimmed();
    }

    private int detail(int near, int middle, int far) {
        return level == 0 ? near : level == 1 ? middle : far;
    }

    private record Vertex(double x, double y, double z, double nx, double ny, double nz,
                          double light, double move) {}
    private interface Surface { Vertex point(int i, int j); }

    private void put(int material, Vertex p) {
        points.add(p.x, p.y, p.z, p.nx, p.ny, p.nz, material, p.light, p.move);
    }

    private void triangle(int material, Vertex a, Vertex b, Vertex c) {
        put(material, a);
        put(material, b);
        put(material, c);
    }

    private void quad(int material, Vertex a, Vertex b, Vertex c, Vertex d) {
        triangle(material, a, b, c);
        triangle(material, a, c, d);
    }

    /** A strip of quads. The two parameters follow the edge and cross it. */
    private void sheet(int material, int length, int width, Surface surface) {
        Vertex[] row = new Vertex[width + 1];
        for (int i = 0; i <= length; i++) {
            Vertex last = row[0];
            row[0] = surface.point(i, 0);
            for (int j = 1; j <= width; j++) {
                Vertex v = surface.point(i, j);
                if (i > 0) quad(material, last, row[j], v, row[j - 1]);
                last = row[j];
                row[j] = v;
            }
        }
    }

    /** One point in a vertical cross section, with the direction of its normal and ambient light. */
    private record Edge(double radius, double z, double side, double up, double light) {}

    private static Edge edge(double r, double z, double angle, double light) {
        double a = toRadians(angle);
        return new Edge(r, z, cos(a), sin(a), light);
    }

    private static Edge[] arc(double r, double z, double radius, int start, int end, int steps, double light) {
        Edge[] p = new Edge[steps + 1];
        for (int i = 0; i <= steps; i++) {
            double t = toRadians(start + (end - start) * (double) i / steps), x = cos(t), y = sin(t);
            p[i] = new Edge(r + radius * x, z + radius * y, x, y, light + (1 - light) * max(0, y));
        }
        return p;
    }

    private void turn(int material, int steps, Edge... profile) {
        turn(material, steps, 0, 0, 0, profile);
    }

    private void turn(int material, int steps, double x, double y, double move, Edge... profile) {
        sheet(material, steps, profile.length - 1, (i, j) -> {
            double a = i * TAU / steps, c = cos(a), s = sin(a);
            Edge e = profile[j];
            return new Vertex(x + c * e.radius, y + s * e.radius, e.z, c * e.side, s * e.side, e.up, e.light, move);
        });
    }

    /** A profile around a rectangle. Its radii count outwards from the rim. */
    private void rim(int material, double x, double y, double radius, Edge... profile) {
        int steps = detail(3, 1, 0);
        sheet(material, 4 * (steps + 1), profile.length - 1, (i, j) -> {
            int corner = i / (steps + 1) % 4;
            double sx = corner == 0 || corner == 3 ? 1 : -1, sy = corner < 2 ? 1 : -1;
            double a = (corner + (steps > 0 ? (double) (i % (steps + 1)) / steps : 0.5)) * PI / 2;
            double c = cos(a), s = sin(a);
            Edge e = profile[j];
            double r = steps == 0 ? 0 : max(0, radius + e.radius);
            return new Vertex(sx * (x + e.radius - r) + c * r, sy * (y + e.radius - r) + s * r, e.z,
                    e.side * c, e.side * s, e.up, e.light, 0);
        });
    }

    private void flat(int material, double x, double y, double z, double light) {
        sheet(material, 1, 1, (i, j) -> new Vertex(i == 0 ? -x : x, j == 0 ? -y : y, z, 0, 0, 1, light, 0));
    }

    private void bolt(double x, double y, double z, double r) {
        if (level == 0) turn(BOLT, 6, x, y, 0, edge(r, z, 10, 0.45), edge(r * 0.8, z + r * 0.48, 62, 1),
                edge(0, z + r * 0.62, 90, 1));
    }

    private void plate(double size, double z, int trim) {
        rim(PLATE, size, size, 1.8, edge(0, 0, 0, 0.35), edge(0, z - 0.55, 0, 0.8));
        rim(trim, size, size, 1.8, edge(0, z - 0.55, 15, 0.8), edge(-0.65, z, 78, 1), edge(-1.6, z, 90, 1));
        flat(PLATE, size - 1.55, size - 1.55, z, 0.88);
        for (int x = -1; x <= 1; x += 2) for (int y = -1; y <= 1; y += 2) {
            bolt(x * (size - 3.2), y * (size - 3.2), z, 1);
        }
    }

    private void beam(int material, double x, double width, double y, int side, Edge... profile) {
        sheet(material, 1, profile.length - 1, (i, j) -> {
            Edge e = profile[j];
            return new Vertex(x + width * i, y + side * e.radius, e.z, 0, side * e.side, e.up, e.light, 0);
        });
    }

    /** The red beams extend right up to the next cell. Each end holds half a clamp. */
    private void rail() {
        if (level == 2) {
            // Only a few pixels high. Keep the sill, rubber and the lit top.
            for (int side = -1; side <= 1; side += 2) {
                beam(STEEL, -16, 32, 0, side, edge(15.7, 0, 0, 0.35), edge(11.2, 4.6, 36, 0.75));
                beam(RUBBER, -16, 32, 0, side, edge(11.2, 4.6, 0, 0.72), edge(10.1, 8.2, 33, 1),
                        edge(5.4, 8.2, 96, 0.8));
            }
            rim(LAMP, 14.2, 5.4, 0, edge(0, 7.2, 16, 0.7), edge(-0.9, 10.2, 70, 1));
            flat(LAMP, 13.3, 4.5, 10.2, 1);
            return;
        }
        for (int side = -1; side <= 1; side += 2) {
            beam(STEEL, -16, 32, 0, side, edge(15.8, 0, 0, 0.32), edge(15.6, 1.7, 12, 0.8));
            beam(RUBBER, -16, 32, 0, side, arc(14.25, 1.7, 1.45, -10, 165, detail(5, 3, 1), 0.72));
            beam(STEEL, -16, 32, 0, side, edge(12.9, 2.05, 30, 0.45), edge(10.9, 5.5, 30, 0.65));
            beam(RUBBER, -16, 32, 0, side, arc(8.9, 6, 2.75, -25, 185, detail(7, 4, 2), 0.67));
            for (int x = -12; x < 16; x += 8) {
                if (level == 0) {
                    beam(BLUE, x - 2.65, 5.3, 0, side, edge(12.5, 3, 0, 0.6),
                            edge(12.6, 3.3, 25, 1), edge(12.1, 4.25, 37, 1), edge(11.47, 4.55, 65, 0.7));
                } else {
                    beam(BLUE, x - 2.65, 5.3, 0, side, edge(12.65, 3.15, 30, 0.8), edge(11.47, 4.55, 45, 1));
                }
            }
            for (int end = -1; end <= 1; end += 2) {
                var strap = arc(8.9, 6, 3.25, -25, 125, detail(6, 3, 1), 0.65);
                beam(BRIGHT, end * 16, -end * 1.75, 0, side, strap);
                cap(end, side, strap);
                beam(BRIGHT, end * 16, -end * 1.75, 0, side, edge(7.04, 8.66, 110, 0.9), edge(0, 9.1, 90, 1));
                bolt(end * 15.1, side * 3.3, 8.84, 0.74);
            }
        }
        flat(DARK, 16, 6.3, 7.2, 0.5);
        rim(LAMP, 14.25, 5.4, 1.8, edge(0, 7, 0, 0.6), edge(0, 9, 5, 1),
                edge(-0.35, 9.84, 45, 1), edge(-1.2, 10.2, 90, 1));
        flat(LAMP, 13.05, 4.2, 10.2, 1);
    }

    /** Seal the end under each strap. Visible where a rail meets a star or recoils. */
    private void cap(int end, int side, Edge[] strap) {
        double x = end * 15.93;
        var centre = new Vertex(x, 0, 1.5, end, 0, 0, 0.45, 0);
        var last = new Vertex(x, side * 13, 1.5, end, 0, 0, 0.4, 0);
        for (var e : strap) {
            var rim = new Vertex(x, side * e.radius, e.z, end, 0, 0, e.light, 0);
            triangle(PLATE, centre, last, rim);
            last = rim;
        }
        triangle(PLATE, centre, last, new Vertex(x, 0, 9.1, end, 0, 0, 0.8, 0));
        if (level == 0) {
            var hub = new Vertex(end * 16, side * 8.9, 6, end, 0, 0, 1, 0);
            var rim = arc(8.9, 6, 1.1, 0, 360, 6, 0.7);
            for (int i = 0; i < rim.length; i++) {
                var e = rim[i];
                var v = new Vertex(end * 15.99, side * e.radius, e.z, end, side * e.side, e.up, 0.8, 0);
                if (i != 0) triangle(BOLT, hub, last, v);
                last = v;
            }
        }
    }

    private void star() {
        int n = detail(28, 14, 8);
        if (level == 2) {
            rim(STEEL, 15.7, 15.7, 0, edge(0, 0, 0, 0.4), edge(-4, 4.6, 72, 0.9));
            flat(PLATE, 11.8, 11.8, 4.6, 0.7);
        } else {
            rim(STEEL, 15.7, 15.7, 1.6, edge(0, 0, 0, 0.35), edge(0, 1.7, 0, 0.7));
            rim(RUBBER, 15.7, 15.7, 1.6, arc(-1.4, 1.7, 1.45, -10, 155, detail(5, 3, 1), 0.75));
            rim(STEEL, 15.7, 15.7, 1.6, edge(-2.8, 2.1, 30, 0.45), edge(-4.4, 4.5, 32, 0.8));
            flat(PLATE, 11.3, 11.3, 4.5, 0.65);
            for (int x = -1; x <= 1; x += 2) for (int y = -1; y <= 1; y += 2) bolt(x * 9.6, y * 9.6, 4.5, 1);
        }
        turn(WHITE, n, edge(11.3, 4.4, 16, 0.38), edge(10.35, 8.2, 16, 0.68));
        turn(RUBBER, n, arc(10.6, 10, 2.15, -96, 155, detail(8, 4, 2), 0.75));
        turn(DOME, n, dome(9.3, 11, 3.2, detail(6, 3, 1)));
        for (int i = 0; i < 10; i++) {
            Vertex a = tip(i), b = tip(i + 1);
            double dx = b.y - a.y, dy = a.x - b.x;
            double nz = a.x * dx + a.y * dy;
            double nx = a.y * (b.z - 16.3) - b.y * (a.z - 16.3);
            double ny = b.x * (a.z - 16.3) - a.x * (b.z - 16.3);
            triangle(STAR, new Vertex(a.x, a.y, a.z, nx, ny, nz, 1, 0),
                    new Vertex(b.x, b.y, b.z, nx, ny, nz, 1, 0), new Vertex(0, 0, 16.3, nx, ny, nz, 1, 0));
            if (level == 2) continue;
            quad(STAR, a, b, new Vertex(b.x, b.y, b.z - 1, dx, dy, 0, 0.58, 0),
                    new Vertex(a.x, a.y, a.z - 1, dx, dy, 0, 0.58, 0));
        }
    }

    private static Vertex tip(int i) {
        double r = i % 2 == 0 ? 8.3 : 3.75, a = i * PI / 5;
        return new Vertex(r * sin(a), -r * cos(a), 11.55 + 3.2 * sqrt(1 - r * r / (9.3 * 9.3)),
                sin(a), -cos(a), 0.3, 0.85, 0);
    }

    private static Edge[] dome(double r, double z, double height, int steps) {
        Edge[] points = new Edge[steps + 1];
        for (int i = 0; i <= steps; i++) {
            double a = PI * i / (2 * steps);
            points[i] = new Edge(r * cos(a), z + height * sin(a), cos(a) * abs(height) / r,
                    copySign(sin(a), height), 0.8 + 0.2 * sin(a));
        }
        return points;
    }

    private void spring() {
        int n = detail(28, 16, 8);
        plate(15.6, 1.5, BRIGHT);
        turn(BRIGHT, n, edge(14.15, 1.4, 0, 0.35), edge(14.15, 2.5, 0, 0.9));
        turn(BRIGHT, n, arc(12.9, 2.5, 1.25, 0, 190, detail(6, 4, 2), 0.75));
        int turns = detail(48, 26, 14), sides = detail(6, 4, 3);
        sheet(BRIGHT, turns, sides, (i, j) -> {
            double f = (double) i / turns, a = f * 2.25 * TAU, b = j * TAU / sides;
            double radius = 8.4 + 0.95 * cos(b);
            return new Vertex(radius * cos(a), radius * sin(a), 2 + 4.3 * f + 0.95 * sin(b),
                    cos(a) * cos(b), sin(a) * cos(b), sin(b), 0.4 + 0.42 * f, f);
        });
        turn(STEEL, n, 0, 0, 1, edge(0, 6.2, -90, 0.4), edge(10.2, 6.2, 0, 0.45), edge(10.2, 7.2, 0, 0.65));
        turn(PAD, n, 0, 0, 1, arc(9.9, 8.3, 1.35, -80, 80, detail(6, 4, 2), 0.75));
        turn(PAD, n, 0, 0, 1, edge(10.14, 9.62, 80, 1), edge(8.4, 9.75, 90, 1),
                edge(7.8, 9.4, 110, 0.84), edge(0, 9.65, 90, 1));
    }

    /**
     * A plate between two paths. Each group of four numbers gives the ends of
     * one cross-section. A narrow bevel follows the complete perimeter, including
     * the inside corners of a chevron or a tooth.
     */
    private void slab(int material, int side, double z, double top, double bevel, int motion, double... cuts) {
        int count = cuts.length / 2;
        double[] x = new double[count], y = new double[count];
        for (int i = 0; i < count; i++) {
            int first = i < count / 2 ? i * 4 : (count - 1 - i) * 4 + 2;
            x[i] = cuts[first];
            y[i] = cuts[first + 1];
        }
        double area = 0;
        for (int i = 0, k = count - 1; i < count; k = i++) area += x[k] * y[i] - x[i] * y[k];
        double[] nx = new double[count], ny = new double[count];
        for (int i = 0; i < count; i++) {
            int j = (i + 1) % count;
            double dx = x[j] - x[i], dy = y[j] - y[i];
            double scale = signum(area) / max(1e-6, hypot(dx, dy));
            nx[i] = dy * scale;
            ny[i] = -dx * scale;
        }
        Vertex[] lid = new Vertex[count];
        for (int i = 0; i < count; i++) {
            int j = (i + count - 1) % count;
            double step = bevel / max(0.3, 1 + nx[i] * nx[j] + ny[i] * ny[j]);
            lid[i] = new Vertex(x[i] - step * (nx[i] + nx[j]), y[i] - step * (ny[i] + ny[j]),
                    top, 0, 0, 1, 1, motion);
        }
        for (int i = 0; i < count; i++) {
            int j = (i + 1) % count;
            Vertex a = new Vertex(x[i], y[i], top - bevel, nx[i], ny[i], 0.2, 0.86, motion);
            Vertex b = new Vertex(x[j], y[j], top - bevel, nx[i], ny[i], 0.2, 0.86, motion);
            quad(side, a, b, new Vertex(x[j], y[j], z, nx[i], ny[i], 0, 0.44, motion),
                    new Vertex(x[i], y[i], z, nx[i], ny[i], 0, 0.44, motion));
            quad(side, a, b, lid[j], lid[i]);
        }
        for (int i = 1; i < count / 2; i++) quad(material, lid[i - 1], lid[i], lid[count - 1 - i], lid[count - i]);
    }

    private void booster() {
        plate(15.6, 1.7, GLASS);
        for (double y : new double[]{-9.8, 2}) {
            slab(STEEL, STEEL, 1.65, 2.15, 0.3, 0, -11.7, y + 4.6, -11.7, y + 11.6,
                    0, y - 0.9, 0, y + 6.1, 11.7, y + 4.6, 11.7, y + 11.6);
            slab(GLASS, GLASS, 2.1, 3.4, 0.8, 0, -10.6, y + 5.2, -10.6, y + 10.4,
                    0, y, 0, y + 5.2, 10.6, y + 5.2, 10.6, y + 10.4);
        }
    }

    private void launcher() {
        plate(31.5, 2, GLASS);
        for (int i = 0; i < 2; i++) {
            double r = i == 0 ? 1.5 : 0;
            int metal = i == 0 ? BRIGHT : GLASS;
            slab(metal, i == 0 ? STEEL : GLASS, 1.95 + i * 0.9, i == 0 ? 2.9 : 4.9, i == 0 ? 0.5 : 1.1, 0,
                    -21-r, 20.5+r, -18.8+r, 19+r, -22.5-r, 17, -17+r, 12,
                    -22.5-r, -4.5-r, -13+r, 7+r, 0, -23-r, 0, -5.5+r,
                    22.5+r, -4.5-r, 13-r, 7+r, 22.5+r, 17, 17-r, 12, 21+r, 20.5+r, 18.8-r, 19+r);
        }
        slab(STEEL, STEEL, 1.95, 2.38, 0.3, 0, -10, 9.5, -10, 18, 0, 0.7, 0, 10, 10, 9.5, 10, 18);
        slab(GLASS, GLASS, 2.35, 4.3, 0.8, RAM, -9.2, 10, -9.2, 16.5, 0, 2, 0, 8, 9.2, 10, 9.2, 16.5);
        slab(GLASS, GLASS, 2.05, 4.2, 0.7, RAM, -3, 7, -3, 25, 3, 7, 3, 25);
        beam(BRIGHT, -15.5, 31, 28, 1, arc(0, 2.6, 1.6, 0, 180, detail(6, 4, 2), 0.7));
        for (int x : new int[]{-10, 10}) {
            slab(STEEL, STEEL, 1.95, 5.2, 0.6, 0, x - 2, 25.6, x - 2, 30.2, x + 2, 25.6, x + 2, 30.2);
        }
    }

    private void fan() {
        int n = detail(48, 24, 16);
        rim(PLATE, 31.4, 31.4, 0.4, edge(0, 0, 0, 0.45), edge(0, 1.3, 0, 1));
        sheet(PLATE, n, 1, (i, j) -> {
            double a = i * TAU / n, x = cos(a), y = sin(a);
            double radius = j == 0 ? 31.4 / max(abs(x), abs(y)) : 28.6;
            return new Vertex(radius * x, radius * y, 1.3, 0, 0, 1, j == 0 ? 1 : 0.62, 0);
        });
        for (int k = 0; k < 4; k++) {
            double a = PI / 4 + k * PI / 2, x = cos(a), y = sin(a);
            slab(BRIGHT, BRIGHT, 1.25, 2.3, 0.4, 0,
                    x * 30 - y, y * 30 + x, x * 30 + y, y * 30 - x,
                    x * 42 - y, y * 42 + x, x * 42 + y, y * 42 - x);
            for (int s : new int[]{-5, 5}) bolt(x * 36 - y * s, y * 36 + x * s, 1.3, 1.2);
        }
        turn(STEEL, n, edge(29.4, 1.2, 0, 0.5), edge(29.3, 2.6, 0, 0.7));
        turn(YELLOW, n, arc(26.6, 2.6, 2.75, 0, 180, detail(9, 5, 3), 0.8));
        turn(STEEL, n, edge(23.85, 2.6, 180, 0.8), edge(23.85, -5, 180, 0.35),
                edge(22.9, -6, 135, 0.55));
        turn(PIT, n, edge(22.9, -6, 180, 0.45), edge(22.9, -26, 180, 0.02), edge(0, -26, 90, 0.02));
        int span = detail(4, 2, 1), chord = detail(3, 2, 1);
        for (int k = 0; k < 8; k++) {
            double phase = k * PI / 4;
            sheet(BLADE, span, chord, (i, j) -> {
                double f = (double) i / span, r = 5 + 17.3 * f, tilt = toRadians(50 - 24 * f);
                double u = 2.0 * j / chord - 1, width = 2.2 + 0.2 * r;
                double a = phase + u * width / r * cos(tilt) + 0.012 * (r - 12);
                double z = -3.4 + 0.72 * u * width * sin(tilt) - 0.5 * u * u, slope = sin(tilt) - 0.25 * u;
                return new Vertex(r * cos(a), r * sin(a), z, sin(a) * slope, -cos(a) * slope,
                        cos(tilt), 0.73 + 0.18 * u, ROTOR);
            });
        }
        turn(BLADE, n / 2, edge(5.8, -6, 0, 0.3), edge(5.8, 0, 0, 0.8));
        turn(YELLOW, n / 2, arc(4.4, 0, 1.4, 0, 90, detail(4, 2, 1), 0.9));
        turn(HUB, n / 2, edge(4.4, 1.4, 78, 1), edge(0, 2.2, 90, 1));
    }

    private void doors() {
        rim(STEEL, 15.8, 15.8, 1, edge(0, 0, 0, 0.48), edge(0, 0.8, 0, 1), edge(-0.5, 1.3, 80, 1));
        rim(TRIM, 15.8, 15.8, 1, edge(-0.5, 1.3, 90, 1), edge(-2.4, 1.3, 90, 1));
        rim(STEEL, 13.4, 13.4, 0.2, edge(0, 1.3, 180, 0.9), edge(0, -1.2, 180, 0.3));
        rim(PIT, 13.4, 13.4, 0.2, edge(0, -1.2, 180, 0.55), edge(0, -34, 180, 0.03));
        flat(PIT, 13.4, 13.4, -34, 0);
        double[] teeth = {-3.5,-14, 6,-11.5, -6.5,-6.5, 6.5,-0.2, -6.5,6, 6.5,11.3, 0,14};
        for (int side : new int[]{-1, 1}) {
            double[] cuts = new double[teeth.length * 2];
            for (int i = 0; i < teeth.length; i += 2) {
                cuts[i * 2] = teeth[i] + side * 0.75;
                cuts[i * 2 + 1] = cuts[i * 2 + 3] = teeth[i + 1];
                cuts[i * 2 + 2] = side * 16;
            }
            slab(JAW, BRIGHT, -3.4, -0.7, 0.88, side < 0 ? LEFT : RIGHT, cuts);
        }
    }

    /** Unit-radius saucer, with its foot at zero. The frame gives each one its scale. */
    float[] saucer() {
        int n = detail(48, 24, 12);
        turn(ENAMEL, n, dome(1, 0.8, 0.62, detail(10, 5, 3)));
        turn(ENAMEL, n, edge(0.80, 0.56, -78, 0.55), edge(0.93, 0.62, -55, 0.7),
                edge(0.99, 0.71, -25, 0.85), edge(1, 0.8, 0, 1));
        turn(STEEL, n, edge(1, 0.75, -62, 0.7), edge(1.045, 0.79, -8, 0.9),
                edge(1.04, 0.83, 14, 1), edge(0.99, 0.85, 55, 1));
        turn(BRIGHT, n / 2, edge(0.17, 1.41, 20, 0.8), edge(0.15, 1.465, 60, 1), edge(0, 1.485, 90, 1));
        turn(STEEL, n, edge(0.82, 0.59, 0, 0.6), edge(0.84, 0.55, -20, 0.82), edge(0.76, 0.52, -68, 0.56));
        turn(DARK, n, edge(0.78, 0.55, -15, 0.5), edge(0.68, 0.33, -15, 0.6));
        turn(STEEL, n, edge(0.68, 0.33, -65, 0.7), edge(0.62, 0.295, -18, 0.62), edge(0.59, 0.25, -64, 0.75));
        turn(ENAMEL, n, dome(0.6, 0.27, -0.27, detail(6, 3, 2)));
        turn(LENS, n / 2, edge(0.19, 0.036, -22, 0.75), edge(0.15, -0.012, -65, 1), edge(0, -0.03, -90, 1));
        for (int i = 0; i < 8; i++) {
            double a = (i + 0.5) * PI / 4;
            if (level < 2) rib(a, STEEL, 0.023, 0.07);
            rib(a, RIB, 0.038, 0.037);
        }
        for (int i = 0; i < 20; i++) {
            double a = i * PI / 10;
            turn(BEAD, detail(6, 3, 3), 0.748 * cos(a), 0.748 * sin(a), 0,
                    arc(0, 0.45, 0.042, -85, 85, level == 0 ? 3 : 2, 0.85));
        }
        for (int i = 0; i < 24; i++) {
            double a = (i + 0.5) * PI / 12, c = cos(a), s = sin(a);
            sheet(WHITE, 1, 1, (u, v) -> {
                double r = 0.622 + 0.085 * v, side = (u == 0 ? -1 : 1) * (0.04 + v * 0.012);
                return new Vertex(r * c - side * s, r * s + side * c, 0.29 + v * 0.11,
                        c - side * s * 5, s + side * c * 5, -0.15, 0.95 - v * 0.35, 0);
            });
        }
        return points.trimmed();
    }

    private void rib(double angle, int material, double lift, double width) {
        int steps = detail(10, 5, 3);
        double c = cos(angle), s = sin(angle);
        sheet(material, steps, 2, (i, j) -> {
            double t = (material == RIB ? 0.13 : 0.05) + 1.23 * i / steps;
            double x = cos(t), y = sin(t), r = (1 + lift) * x, z = 0.8 + (0.62 + lift) * y;
            double side = (j - 1) * width * (0.44 + 0.56 * x);
            return new Vertex(r * c - side * s, r * s + side * c, z - abs(j - 1) * 0.01,
                    x * c * 0.62 - s * (j - 1) * 0.45, x * s * 0.62 + c * (j - 1) * 0.45, y, 1, 0);
        });
    }
}
