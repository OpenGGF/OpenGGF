// The disc draws a slanted edge as stairs. What it means are straight lines, from the middle of each step to the middle of the next.
// Needs bool same(ivec2 a, ivec2 b), whether two dots belong to one surface, and cd/plate.glsl.

const int LONGEST = 6;

// How far an edge runs on from a corner until the next step. Less than 0 if it turns back there, as a box does, or goes on and on.
int leg(ivec2 c, ivec2 back, ivec2 across)
{
    for (int i = 1; i <= LONGEST * once(); i++) {
        if (!same(c + back * i, c)) return -i;
        if (same(c + back * i + across, c)) return i;
    }
    return -LONGEST;
}

// How much of a texel lies beyond such a line, and the dot that reaches in from there.
float slant(vec2 at, out ivec2 other)
{
    ivec2 c = ivec2(floor(at));
    float most = 0.0;
    other = c;
    for (int k = 0; k < 20 * once(); k++) {
        ivec2 s = ivec2(k % 2 * 2 - 1, k / 2 % 2 * 2 - 1), p = c;
        int i = k / 4;
        p += i < 3 ? ivec2(i * s.x, 0) : ivec2(0, (i - 2) * s.y);
        if (i > 0 && !same(p, c)) continue;
        ivec2 h = p + ivec2(s.x, 0), v = p + ivec2(0, s.y);
        if (same(p, h) || same(p, v) || same(p, p + s) || !same(h, v)) continue;
        int across = leg(p, ivec2(-s.x, 0), ivec2(0, s.y)), down = leg(p, ivec2(0, -s.y), ivec2(s.x, 0));
        if (across < 0 && down < 0) continue;
        vec2 half_ = vec2(across > 0 ? float(across) : 1.0, down > 0 ? float(down) : 1.0) * 0.5;
        vec2 to = (vec2(p) + max(vec2(s), 0.0) - at) * vec2(s) / half_;
        if (min(to.x, to.y) < 0.0) continue;
        float beyond = cover((1.0 - to.x - to.y) / length(1.0 / half_), uTexel);
        if (beyond > most) { most = beyond; other = v; }
    }
    return most;
}
