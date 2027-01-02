// Stage 4's islands: sandstone split into blocks, leaves and pools on it, and a town of pale stone.
#include "modern/light.glsl"
#include "modern/noise.glsl"
#include "modern/billows.glsl"
#include "cd/plate.glsl"
#include "cd/built.glsl"
uniform vec3 uBall;        // the town's clock, or the pavilion that hovers: its middle, and half its width
uniform float uBalls[8];   // the two observatories: the middle, the line below the deck, and half its width

vec4 dot_(ivec2 c) { return texelFetch(uMap, ivec2(c.x & 511, clamp(c.y, 0, 255)), 0); }

// Pale stone, from the shade into the sun.
vec3 pale(float s)
{
    vec3 c = mix(vec3(0.022, 0.026, 0.055), vec3(0.090, 0.095, 0.170), clamp(s + 1.0, 0.0, 1.0));
    c = mix(c, vec3(0.230, 0.235, 0.310), clamp(s, 0.0, 1.0));
    c = mix(c, vec3(0.520, 0.510, 0.530), clamp(s - 1.0, 0.0, 1.0));
    return mix(c, vec3(1.0, 0.970, 0.890), clamp(s - 2.0, 0.0, 1.0));
}

vec3 gold(float s)
{
    vec3 c = mix(vec3(0.050, 0.016, 0.020), vec3(0.260, 0.090, 0.030), clamp(s, 0.0, 1.0));
    c = mix(c, vec3(0.800, 0.330, 0.060), clamp(s - 1.0, 0.0, 1.0));
    c = mix(c, vec3(1.0, 0.640, 0.160), clamp(s - 2.0, 0.0, 1.0));
    return mix(c, vec3(1.0, 0.950, 0.600), clamp(s - 3.0, 0.0, 1.0));
}

// How much of the sun a round body gets. x: -1 at its left edge, 1 at its right one.
float round_(float x) { return 0.08 + 0.95 * max(0.58 * sqrt(max(1.0 - x * x, 0.0)) + 0.80 * x, 0.0); }

vec3 wall(int family, float s) { return family == GAP ? vec3(0.030, 0.036, 0.075) : vec3(s); }

vec3 stuff(vec3 c, vec2 at, vec4 to, int number)
{
    // Towers are round, and long walls have buttresses.
    bool tower = to.x + to.y < 12.5, slate = number == 33;
    float wide = to.x + to.y, x = 2.0 * to.x / wide - 1.0, lit = tower ? round_(x) : 0.62 + 0.3 * (1.0 - smoothstep(0.3, 0.5, abs(mod(at.x, 4.0) - 2.0)));
    float turn = tower ? asin(clamp(x, -1.0, 1.0)) * wide * 0.5 : at.x, s = -0.1 + (2.2 + 0.4 * c.r) * lit;
    s -= 0.6 * (cloud(vec2(turn * 0.9, at.y * 0.5), 512.0, 4 * once(), 0.6) - 0.5);
    if (slate) return mix(vec3(0.020, 0.028, 0.060), vec3(0.190, 0.270, 0.450), lit) * (0.55 + 0.9 * (1.0 - smoothstep(0.2, 0.5, to.z)));
    // Courses of blocks, a ledge on top, and windows.
    float course = floor(at.y * 2.0), joint = min(fract(at.y * 2.0), fract(turn + 0.5 * mod(course, 2.0)) * 2.0);
    s -= 0.22 * (1.0 - smoothstep(0.02, 0.25, joint));
    if (wide > 2.5 && to.z < 1.0) s += 0.6 * (1.0 - smoothstep(0.3, 0.5, to.z)) - 0.8 * (1.0 - smoothstep(0.05, 0.3, abs(to.z - 0.6)));
    c = pale(s);
    if (number == 36) c = mix(c, gold(s + 0.3), smoothstep(0.15, 0.6, x));
    if (wide > 2.5 && to.z > 1.2 && to.w > 0.3) {
        vec2 pane = abs(vec2(fract(turn / 1.6 + 0.5), fract(to.z / 2.2 - 0.1)) - 0.5) * vec2(1.6, 2.2);
        c = mix(c, mix(vec3(0.015, 0.028, 0.080), vec3(0.090, 0.240, 0.560), lit * 0.5), cover(min(0.30 - pane.x, 0.58 - pane.y), uTexel));
    }
    return c;
}

vec3 shining(int number, float light, ivec2 cell, vec2 in_) { return mix(vec3(0.06, 0.16, 0.34), vec3(0.010, 0.016, 0.040), in_.y); }

// The clouds at the cliffs' feet light them from below.
float extra(vec2 at) { return 0.9 * smoothstep(98.0, 109.0, at.y) * step(uEnds.x, 80.0); }

#include "cd/ground.glsl"

// The ground, with spray before it.
vec4 ground(vec2 at)
{
    vec3 c;
    float haze, there = ground(at, c, haze);
    vec4 mist = vec4(0.0);
    if (haze > 0.0) {
        // Spray in the sun, dense where the water lands and thinning to nothing above. It adds light, so the rock behind it never looks grey.
        float drift = 0.7 * billow(vec3(at / 64.0, 0.13)) + 0.3 * billow(vec3(at.yx / 32.0, 0.61));
        float dense = smoothstep(0.02, 0.55, haze) * (1.0 - smoothstep(-0.1, 0.8, (238.0 - at.y) / 18.0 + 0.9 * (0.62 - drift)));
        mist = vec4(1.0, 0.985, 0.95, 0.8) * dense * smoothstep(0.0, 0.7, dense);
    }
    // Where water comes down it goes up in spray.
    if (uEnds.x < 30.0 && at.y > 90.0) {
        float spray = 0.0;
        for (int i = -9; i < 10 * once(); i++) {
            float far = float(i) + 0.5 - fract(at.x);
            spray += dot_(ivec2(int(floor(at.x)) + i, 100)).b * exp(-far * far * 0.08);
        }
        c = mix(c, vec3(0.94, 0.97, 1.0), min(0.24 * spray, 0.95) * smoothstep(94.0, 108.0, at.y + 7.0 * (billow(vec3(at / 64.0, 0.13)) - 0.5)));
    }
    return vec4(c, 1.0) * there + mist * (1.0 - there);
}

// The town's clock: a ring of stone around dark enamel, twelve marks and two hands of gold.
vec4 clock(vec2 p, float R)
{
    float far = length(p), ring = 0.17 * R, in_ = R - far, turn = atan(p.x, -p.y) * 6.0 / PI, mark = abs(turn - floor(turn + 0.5)) * PI / 6.0 * far;
    float golden = cover(min(0.16 - mark, 0.36 - abs(far - 0.66 * R)), uTexel), s = 3.0;
    for (int i = 0; i < 3 * once(); i++) {
        // The two hands, and what they turn on.
        vec2 way = i == 0 ? vec2(0.0, -1.0) : vec2(0.70, 0.71);
        float along = dot(p, way), aside = p.x * way.y - p.y * way.x;
        float there = cover(i == 2 ? 0.5 - far : min(0.34 - 0.05 * along - abs(aside), min(along + 0.7, (i == 0 ? 0.50 : 0.66) * R - along)), uTexel);
        s = mix(s, i == 2 ? 3.5 : aside < 0.0 ? 3.2 : 1.7, there);
        golden = max(golden, there);
    }
    vec3 face = mix(vec3(0.050, 0.075, 0.150) * (1.0 + 1.6 * (1.0 - smoothstep(-0.9, 0.9, dot(p, vec2(0.5, 0.8)) / R))), gold(s), golden);
    face *= 1.0 - 0.6 * (1.0 - smoothstep(0.0, 0.8, in_ - ring)) * smoothstep(-0.2, 0.8, dot(p, SUN) / R);
    vec3 c = pale(1.9 + 1.3 * cos(PI * clamp(in_ / ring, 0.0, 1.0)) * dot(p / max(far, 0.001), SUN));
    return vec4(mix(c, face, cover(in_ - ring, uTexel)), 1.0) * cover(in_, uTexel);
}

// A round pavilion: a gilded roof on twelve columns, and a floor on two steps. p: dots to the right of its middle and down from its eave.
vec4 pavilion(vec2 p)
{
    vec4 c = vec4(0.0);
    for (int i = 0; i < 15 * once(); i++) {
        // Six of the columns are on our side, and hide the others. Everything else is a slab as round as the roof. The roof swells up to a small ball.
        float a = (float(i) - 2.5) * 30.0 * DEG, top = i < 6 ? 2.0 : i == 6 ? 9.0 : i == 7 ? 8.0 : i == 8 ? 6.0 : i == 9 ? 5.0 : i == 10 ? 4.0 : i == 11 ? 1.0 : i == 12 ? 0.0 : i == 13 ? -4.3 : -5.2;
        float foot = i < 6 ? 4.0 : i == 8 ? 8.0 : i == 13 ? 0.0 : i == 14 ? -4.0 : top + 1.0, wide = i < 6 ? 0.55 : i == 6 ? 4.6 : i == 7 ? 6.0 : i == 8 ? 3.4 : i == 9 ? 5.6 : i == 10 ? 7.2 : i == 11 ? 7.0 : 8.0;
        float high = -p.y / 4.3, x = p.x - (i < 6 ? 6.6 * sin(a) : 0.0);
        if (i == 13) wide *= pow(clamp(1.0 - high, 0.0, 1.0), 0.55);
        if (i == 14) wide = sqrt(max(0.36 - (p.y + 4.6) * (p.y + 4.6), 0.0));
        float there = cover(min((wide - abs(x)) * (i == 13 ? 0.6 : 1.0), min(p.y - top, foot - p.y)), uTexel);
        if (there <= 0.0) continue;
        x /= max(wide, 0.01);
        float turn = asin(clamp(x, -1.0, 1.0)), s = 0.3 + 2.9 * round_(x) * (i < 6 ? 0.6 + 0.4 * round_(sin(a)) : 1.0) - (i == 6 || i == 9 ? 1.6 : 0.0);
        if (i < 13) s += 0.8 * (1.0 - smoothstep(0.1, 0.4, p.y - top));
        if (i == 8) s -= 2.6 * cover(min(0.55 - abs(mod(turn * wide + 1.0, 2.0) - 1.0), 1.5 - (p.y - top)), uTexel);
        if (i == 11) s -= 0.8 * (1.0 - smoothstep(0.2, 0.35, abs(mod(turn * wide, 1.0) - 0.5)));
        // Ribs run down the roof.
        if (i == 13) s += 0.2 + 0.9 * high - 0.9 * smoothstep(0.38, 0.5, abs(fract(turn * 12.0 / PI) - 0.5)) - 0.5 * (1.0 - smoothstep(0.0, 0.3, -p.y))
                + 0.9 * exp(-9.0 * ((x - 0.25) * (x - 0.25) + (high - 0.35) * (high - 0.35)));
        if (i == 14) s = 3.0 + p.x;
        c = vec4(i > 10 ? gold(s + 0.2) : pale(s), 1.0) * there + c * (1.0 - there);
    }
    return c;
}

// An observatory: a dome with a slit over a ring of windows, on a round deck with a mast at either end.
// p: dots to the right of its middle and up from the line below its deck.
vec4 observatory(vec2 p)
{
    vec4 c = vec4(0.0);
    for (int i = 0; i < 7 * once(); i++) {
        float foot = i < 3 ? 0.9 : i == 3 ? 2.3 : i == 4 ? 5.7 : i == 5 ? -0.9 : 0.0, top = i < 2 ? 6.3 : i == 2 ? 2.4 : i == 3 ? 5.9 : i == 4 ? 8.1 : i == 5 ? 0.1 : 1.0;
        float up = clamp((p.y - foot) / (top - foot), 0.0, 1.0), x = p.x - (i == 0 ? -7.5 : i == 1 ? 7.5 : 0.0);
        float wide = i < 2 ? 0.36 - 0.20 * up : i == 2 ? 4.3 : i == 3 ? 5.3 * sqrt(1.0 - up * up) : i == 4 ? 0.62 - 0.42 * up : i == 5 ? 7.0 : 8.0;
        float there = cover(min(wide - abs(x), min(p.y - foot, top - p.y)), uTexel);
        if (there <= 0.0) continue;
        x /= wide;
        float turn = asin(clamp(x, -1.0, 1.0)), s = 0.2 + 3.0 * round_(x);
        if (i == 2) s -= 3.0 * cover(min(0.36 - abs(mod(turn * 4.3, 1.3) - 0.65), 0.45 - abs(p.y - 1.65)), uTexel);
        if (i == 3) {
            vec3 n = normalize(vec3(p.x / 28.0, up / 3.6, sqrt(max(1.0 - x * x, 0.0)) * sqrt(1.0 - up * up) / 5.3));
            s = 0.5 + 2.8 * max(dot(n, vec3(0.56, 0.66, 0.50)), 0.0) - 0.35 * (1.0 - smoothstep(0.05, 0.14, abs(mod(turn * 5.0 / PI, 1.0) - 0.5)));
            s -= 3.0 * cover(min(0.55 - abs(p.x - 1.4), min(up - 0.25, 0.97 - up) * 3.6), uTexel);
        }
        if (i == 5) s -= 2.6;
        if (i == 6) s += 0.9 * smoothstep(0.55, 0.75, p.y) - 0.9 * (1.0 - smoothstep(0.10, 0.25, p.y));
        c = vec4(pale(s), 1.0) * there + c * (1.0 - there);
    }
    return c;
}

// A mast is thinner than a dot, and thinner yet towards its top.
vec4 mast(vec2 at)
{
    ivec2 cell = ivec2(floor(at));
    int up = 0;
    while (up < 9 * once() && kind(cell - ivec2(0, up + 1)) == LATTICE) up++;
    float x = fract(at.x) - 0.5, r = min(0.12 + 0.03 * (float(up) + fract(at.y)), 0.36);
    return vec4(pale(3.4 * round_(x / r)), 1.0) * cover(r - abs(x), uTexel);
}

void main()
{
    vec2 at = here(), p = at - uBall.xy;
    for (int i = 0; i < 2 * once(); i++) if (uBalls[i * 4 + 2] > 0.0 && abs(at.x - uBalls[i * 4]) < 9.0) p = vec2(at.x - uBalls[i * 4], uBalls[i * 4 + 1] - at.y);
    vec4 c = vec4(0.0);
    if (uBall.z > 7.0 && abs(p.x) < 11.0 && p.y < 9.5) {
        c = pavilion(p);
    } else {
        // The clock stands on its tower's top.
        bool clock_ = uBall.z > 1.0 && uBall.z < 7.0 && length(p) < uBall.z + 1.5 && p.y < uBall.z, watch = uBalls[2] > 0.0 && abs(p.x) < 9.0 && p.y > -1.0 && p.y < 9.0;
        vec4 own = clock_ ? clock(p, uBall.z) : watch ? observatory(p) : kind(ivec2(floor(at))) == LATTICE ? mast(at) : built(at);
        c = own;
        if (own.a < 1.0 && !clock_) c += ground(at) * (1.0 - own.a);
    }
    outColour = vec4(sqrt(min(c.rgb, 1.0)), c.a);
}
