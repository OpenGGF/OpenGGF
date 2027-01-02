// The disc draws a slanted edge as stairs. What it means are straight lines, from the middle of each step to the middle of the next.
// Needs vec4 dot_(ivec2 c), what a dot is, bool alike(vec4 a, vec4 b), whether two belong to one surface, and cd/plate.glsl.

const int LONGEST = 6;

// How much of a texel lies beyond such a line, and the dot that reaches in from there.
float slant(vec2 at, out ivec2 other)
{
    ivec2 c = ivec2(floor(at));
    vec4 its = dot_(c);
    float most = 0.0;
    other = c;
    for (int k = 0; k < 20 * once(); k++) {
        ivec2 s = ivec2(k % 2 * 2 - 1, k / 2 % 2 * 2 - 1), p = c;
        int i = k / 4;
        p += i < 3 ? ivec2(i * s.x, 0) : ivec2(0, (i - 2) * s.y);
        // A corner, with the same beyond it on both sides and across it.
        vec4 near[4];
        for (int j = 0; j < 4 * once(); j++) near[j] = dot_(p + ivec2(j & 1, j >> 1) * s);
        bvec4 same = bvec4(alike(near[0], its), alike(near[0], near[1]), alike(near[0], near[2]), alike(near[1], near[2]));
        if (!same.x || same.y || same.z || !same.w || alike(near[0], near[3])) continue;
        // How far each of its edges runs on until the next step. Less than 0 if it turns back there, as a box does, or goes on and on.
        ivec2 leg = ivec2(-LONGEST);
        for (int j = 0; j < 2 * LONGEST * once(); j++) {
            int way = j / LONGEST, far = j % LONGEST + 1;
            if (leg[way] != -LONGEST) continue;
            ivec2 q = p - (way == 0 ? ivec2(far * s.x, 0) : ivec2(0, far * s.y));
            if (!alike(dot_(q), near[0])) leg[way] = -far;
            else if (alike(dot_(q + (way == 0 ? ivec2(0, s.y) : ivec2(s.x, 0))), near[0])) leg[way] = far;
        }
        // A flange or a rail is only one dot thick and has corners, and where a rail meets a wall it stays a corner too.
        if (leg.x < 0 && leg.y < 0 || leg.x * leg.y == -1 || kind(its) < WALL && min(leg.x, leg.y) < 0) continue;
        vec2 half_ = vec2(max(leg, 1)) * 0.5, to = (vec2(p) + max(vec2(s), 0.0) - at) * vec2(s) / half_;
        if (min(to.x, to.y) < 0.0) continue;
        float beyond = cover((1.0 - to.x - to.y) / length(1.0 / half_), uTexel);
        if (beyond > most) { most = beyond; other = p + ivec2(0, s.y); }
    }
    return most;
}
