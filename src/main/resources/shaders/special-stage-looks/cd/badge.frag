// Stage 8's bar: two colours of enamel in a frame of gold, a star of gold in front of it, and two gold balls on a steel yoke at each end.
#include "modern/light.glsl"
#include "modern/noise.glsl"
#include "modern/star.glsl"
#include "cd/plate.glsl"
#include "cd/doctor.glsl"
uniform float uBadge[12];

#define BAR vec2(uBadge[0], uBadge[2])
// How far inside the pink begins, and the blue.
#define INLAY vec2(uBadge[3], uBadge[4])

// A polished metal that is pale or golden. n: how it lies.
vec3 metal(vec3 n, vec3 own)
{
    vec3 r = vec3(2.0 * n.z * n.xy, 2.0 * n.z * n.z - 1.0);
    float bright = dot(world(r), vec3(0.30, 0.45, 0.25));
    bright = clamp(0.10 + 0.95 * bright + 0.72 * sq(max(dot(n, LIGHT), 0.0)), 0.0, 1.3);
    // In its shade gold is brown, and never green.
    return own * mix(own * own, vec3(1.0), min(bright, 1.0)) * (0.15 + bright) + vec3(1.0, 0.96, 0.84) * (0.9 * pow(max(dot(r, LIGHT), 0.0), 40.0) + 0.16 * pow(max(dot(r, LIGHT), 0.0), 6.0));
}

const vec3 GOLD = vec3(1.000, 0.740, 0.110), STEEL = vec3(0.640, 0.720, 0.830);

// A rod: how far a place is from its middle line, and which way.
vec4 rod(float off, vec2 away, float r, vec3 own)
{
    float s = clamp(off / r, -1.0, 1.0);
    return vec4(metal(vec3(away * s, sqrt(1.0 - s * s)), own), 1.0) * cover(r - abs(off), uTexel);
}

vec4 badge(vec2 place)
{
    vec2 at = place - vec2(128.0, uBadge[1]), p = vec2(at.x, -at.y), a = abs(p), sides = vec2(p.x < 0.0 ? -1.0 : 1.0, p.y < 0.0 ? -1.0 : 1.0);
    vec4 c = vec4(0.0);
    // The yoke, and the balls on it.
    vec2 ball = vec2(uBadge[8], uBadge[9]);
    if (a.x > BAR.x - 3.0) {
        vec4 its = rod(a.x - ball.x + 3.1, vec2(sides.x, 0.0), 0.55, STEEL) * step(a.y, 3.4);
        c = its + c * (1.0 - its.a);
        its = rod(a.y - 3.4, vec2(0.0, sides.y), 0.80, STEEL) * step(a.x, ball.x);
        c = its + c * (1.0 - its.a);
        its = rod(a.x - ball.x, vec2(sides.x, 0.0), 0.90, STEEL) * step(a.y, ball.y);
        c = its + c * (1.0 - its.a);
        vec2 q = (a - ball) / uBadge[7];
        float r = length(q);
        its = vec4(metal(vec3(q * sides, sqrt(max(1.0 - r * r, 0.0))), GOLD) * (1.0 - 0.5 * smoothstep(0.75, 1.0, r)), 1.0) * cover((1.0 - r) * uBadge[7], uTexel);
        c = its + c * (1.0 - its.a);
    }
    // The bar. Its ends are round.
    const float ROUND = 6.2;
    vec2 q = a - BAR + ROUND, out_ = max(q, 0.0);
    float in_ = ROUND - length(out_) - min(max(q.x, q.y), 0.0);
    if (in_ > -1.0) {
        vec2 away = q.x > 0.0 && q.y > 0.0 ? out_ / length(out_) : q.x > q.y ? vec2(1.0, 0.0) : vec2(0.0, 1.0);
        away *= sides;
        // Enamel lies on metal with fine rays cut into it, and its glaze bulges a little.
        float cut = 0.5 + 0.5 * cos(a.x * 2.6 + 2.2 * cos(p.y * 1.05));
        vec3 blue = mix(vec3(0.000, 0.290, 0.480), vec3(0.020, 0.860, 0.960), 0.62 + 0.25 * cut), pink = vec3(0.960, 0.110, 0.400);
        vec3 n = normalize(vec3(away * 0.20 * (1.0 - smoothstep(0.0, 3.0, in_ - INLAY.y)), 1.0) + vec3(0.0, p.y * 0.085, 0.0)), r = vec3(2.0 * n.z * n.xy, 2.0 * n.z * n.z - 1.0);
        vec3 its = mix(pink, blue, cover(in_ - INLAY.y, uTexel));
        its = its * (0.42 + 0.62 * max(dot(n, LIGHT), 0.0)) + world(r) * 0.10 + vec3(0.9, 0.95, 1.0) * 0.55 * smoothstep(0.24, 0.34, r.y) * (1.0 - smoothstep(0.52, 0.60, r.y));
        // Threads of gold divide the colours, and a round frame of it holds them.
        float wire = min(abs(in_ - INLAY.y), abs(in_ - INLAY.x));
        its = mix(its, metal(vec3(away * clamp((INLAY.y - in_) * 2.0, -0.8, 0.8), 0.6), GOLD), cover(0.26 - wire, uTexel));
        its *= 0.55 + 0.45 * smoothstep(0.0, 1.6, in_ - INLAY.x + 0.4);
        float s = clamp((INLAY.x * 0.5 - in_) / (INLAY.x * 0.5), -1.0, 1.0);
        its = mix(its, metal(vec3(away * s, sqrt(1.0 - s * s)), GOLD), cover(INLAY.x - in_, uTexel));
        c = mix(c, vec4(its, 1.0), cover(in_, uTexel));
    }
    // The star stands before the bar, and throws a soft shadow on it.
    vec2 on = vec2(p.x, uBadge[5] - place.y), fall;
    float deep = starShape(on + vec2(-0.5, 1.2), uBadge[6], 0.46, fall);
    c.rgb *= 1.0 - 0.60 * smoothstep(-3.0, 1.0, deep);
    deep = starShape(on, uBadge[6], 0.46, fall);
    if (deep > -1.0) {
        // Its rim is steel, and its arms have an edge along their middle.
        vec3 inner = metal(normalize(vec3(fall * 0.50, 0.86)), GOLD), rim = metal(normalize(vec3(fall * mix(0.9, -0.5, smoothstep(0.2, 2.2, deep)), 0.8)), STEEL * 1.15);
        vec3 its = mix(rim, inner, cover(deep - 2.35, uTexel)) * (1.0 - 0.75 * (1.0 - smoothstep(0.10, 0.45, abs(deep - 2.35))));
        c = mix(c, vec4(its, 1.0), cover(deep, uTexel));
    }
    return c;
}

void main()
{
    vec4 sum = vec4(0.0);
    for (int i = 0; i < 4 * once(); i++) sum += badge(here() + (vec2(float(i & 1), float(i >> 1)) - 0.5) * 0.5 * uTexel);
    outColour = vec4(sqrt(min(sum.rgb / 4.0, 1.0)), sum.a / 4.0);
}
