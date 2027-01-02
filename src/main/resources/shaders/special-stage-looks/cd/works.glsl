// The city deck occupies the grass square in the surface atlas. A profile
// from CdCourse.works gives each bank of pipes its own relief, with room for
// the filter on all four sides. All dimensions below are in map dots.
float lip(float d) { return smoothstep(-0.38, 0.38, d); }

float cylinder(float across, float radius)
{
    float f = across / radius;
    return sqrt(max(0.0, 1.0 - f * f));
}

float boxFace(vec2 p, vec2 halfSize)
{
    vec2 q = abs(p) - halfSize + 0.85;
    return lip(0.85 - length(max(q, 0.0)) - min(0.0, max(q.x, q.y)));
}

vec4 works(vec2 uv)
{
    ivec2 tile = ivec2(uv * 4.0);
    int unit = tile.y * 4 + tile.x;
    vec2 p = (fract(uv * 4.0) - 0.5) * (256.0 / 7.0);
    vec2 sides = abs(p);
    float pipe = mod(p.x, 8.0) - 4.0;
    float high = 0.0, steel = 0.0;
    if (unit < 2) {
        // Four risers, a compression collar and a bolted end rail.
        float collar = lip(1.0 - sides.y);
        high = (0.84 + 0.16 * collar) * cylinder(pipe, 3.03 + 0.55 * collar);
        steel = collar * 0.48;
        if (unit == 1) {
            vec2 q = vec2(p.x + 13.0, mod(p.y + 4.0, 8.0) - 4.0);
            float tie = boxFace(q, vec2(3.0, 1.0));
            steel = max(steel, max(lip(1.35 - abs(q.x)), tie));
            high = max(high, 0.88 * steel + 0.12 * lip(0.73 - length(q)));
        }
    } else if (unit == 2 || unit == 3) {
        // Inspection glass and the larger flanged valve.
        bool glass = unit == 2;
        vec2 q = glass ? p + vec2(5.0, 2.0) : p;
        float r = length(q), rim = glass ? 7.3 : 9.7;
        high = 0.43 * boxFace(p, vec2(14.9));
        if (glass && p.y > 7.0) high = 0.66 * cylinder(pipe, 3.1);
        if (glass && p.x > 7.0) high = 0.74 * cylinder(p.x - 11.5, 3.4);
        high = max(high, 0.74 * cylinder(r - rim - 1.3, 2.3));
        steel = lip(rim - r);
        float hub = lip(rim - 2.55 - r);
        high = mix(high, 0.38 + 0.37 * cylinder(r - rim + 0.9, 1.05), steel);
        high = mix(high, 0.84 + 0.12 * cylinder(r, rim - 2.4), hub);
        float bolt = lip(1.14 - length(abs(q) - (rim + 2.0) * 0.7071));
        steel = max(steel * (0.45 + 0.55 * hub), bolt);
        high += 0.20 * bolt;
    } else if (unit == 4) {
        // Piston rods cross a pair of rails, inside four square collars.
        vec2 q = vec2(pipe, p.y + 5.0);
        float cap = boxFace(q, vec2(3.6, 4.4));
        steel = cylinder(pipe, 2.25) * (1.0 - cap);
        high = max(0.54 * steel, cap * (0.93 - 0.23 * lip(0.64 - abs(q.y))));
        high = max(high, 0.8 * cylinder(abs(p.y - 3.4) - 4.6, 1.7));
        high = max(high, boxFace(vec2(pipe, p.y - 12.0), vec2(3.35, 2.8)) * 0.72);
    } else if (unit < 8) {
        // Covers with four studs, the yoke of a press, and a distributor.
        vec2 q = vec2(sides.x - 8.6, p.y);
        if (unit == 5) {
            high = 0.69 * boxFace(q, vec2(6.55, 14.7)) + 0.11 * boxFace(q, vec2(5.2, 12.7));
            steel = lip(0.81 - length(abs(q) - vec2(4.0, 10.5)));
            high += 0.16 * steel;
        } else if (unit == 6) {
            high = 0.68 * cylinder(sides.x - 11.0, 3.8);
            high = max(high, 0.78 * boxFace(p + vec2(0, 10), vec2(14.6, 4.3)));
            high = max(high, 0.91 * boxFace(p, vec2(6.1, 13.9)));
            steel = boxFace(p, vec2(5.5, 2.2));
            high -= 0.18 * steel;
        } else {
            high = max(0.73 * cylinder(p.x - 10.8, 3.2), 0.80 * cylinder(p.y + 12.1, 2.8));
            high = max(high, 0.54 * cylinder(mod(p.y, 5.0) - 2.5, 1.8));
            high = max(high, 0.86 * boxFace(vec2(p.x + 8.0, abs(p.y - 2.9) - 6.4), vec2(5.9, 5.4)));
        }
    } else {
        // Cast iron, the return elbow, and braces against the cut corners.
        high = 0.68;
        if (unit == 9) {
            vec2 q = vec2(p.x, -p.y) - 6.4;
            float d = length(max(q, 0.0)) + min(max(q.x, q.y), 0.0);
            if (d > 2.1) high = 0.96 * cylinder(d - 6.1, 3.3);
            high = max(high, 0.98 * cylinder((p.x - p.y - 29.0) * 0.7071, 1.6));
        } else if (unit >= 10) {
            high *= 0.39;
            if (unit == 10) high = max(high, 0.89 * cylinder((p.y - p.x - 4.6) * 0.7071, 3.0));
            high = max(high, 0.71 * cylinder(min(p.x, -p.y) + 12.5, 2.7));
            steel = lip(0.88 - length(abs(p) - 10.7));
            high += 0.20 * steel;
        }
    }
    // R separates machined steel from painted iron. GB and A have
    // the same meaning as on the other courses' raised surfaces.
    return surface(steel, high, 3.5 * 3.2);
}
