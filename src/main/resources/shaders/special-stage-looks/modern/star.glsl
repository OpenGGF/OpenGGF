precision mediump float;

// A point of light and, on the larger stars, four fine rays.
vec3 starLight(highp vec2 off, float power, highp float time, highp float r, highp float q, float k)
{
    highp vec2 away = abs(off);
    // Nothing of it gets this far.
    if (min(away.x * 3.5 + away.y * 0.75, away.y * 3.5 + away.x * 0.75) > 9.0) return vec3(0.0);
    float twinkle = 0.75 + 0.25 * sin(time * (1.0 + 2.0 * q) + r * 60.0);
    float core = exp(-dot(off, off) * 1.6);
    float cross_ = (exp(-away.x * 3.5 - away.y * 0.75) + exp(-away.y * 3.5 - away.x * 0.75)) * step(0.55, power);
    return mix(vec3(0.75, 0.88, 1.0), vec3(1.0, 0.95, 0.85), k) * (core + 0.55 * cross_) * power * twinkle;
}

precision highp float;

// How deep a place lies in a star with five points, one of them up. p: from its middle, y up. fat: how far out its inner corners are.
// away: across the edge that is nearest, outwards. Every arm has two sides, and each falls off in that direction.
float starShape(vec2 p, float r, float fat, out vec2 away)
{
    float turn = atan(p.x, p.y) / (72.0 * DEG), arm = floor(turn + 0.5) * 72.0 * DEG, a = turn * 72.0 * DEG - arm;
    vec2 q = length(p) * vec2(sin(abs(a)), cos(a)), along = normalize(fat * r * vec2(sin(36.0 * DEG), cos(36.0 * DEG)) - vec2(0.0, r));
    vec2 off = vec2(-along.y, along.x);
    away = vec2(off.x * (a < 0.0 ? -1.0 : 1.0), off.y);
    away = vec2(away.x * cos(arm) + away.y * sin(arm), away.y * cos(arm) - away.x * sin(arm));
    return -dot(q - vec2(0.0, r), off);
}
