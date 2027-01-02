// Stage 7's round towers of steel with their rings of windows, and the great pyramid far behind them. CdTowers says where each stands.
#include "modern/light.glsl"
#include "modern/noise.glsl"
#include "cd/plate.glsl"
uniform highp sampler2D uTowers;   // a row for each tower, and in it for each line: the tower's middle, half its width, the line of its roof, and the light of its windows
uniform vec3 uBall;                // the pyramid: its middle, half the width of its top, and the line of that

bool solid(ivec2 c) { return number(c) % 16 != 0; }

// What a round wall of steel mirrors, from its left edge at -1 to its right one at 1: a grey sky, the night, and the light at the horizon.
vec3 steel(float s)
{
    vec3 c = mix(vec3(0.230, 0.380, 0.370), vec3(0.060, 0.140, 0.135), smoothstep(-1.0, -0.66, s));
    c = mix(c, vec3(0.003, 0.055, 0.021), smoothstep(-0.66, -0.25, s));
    c = mix(c, vec3(0.005, 0.160, 0.008), smoothstep(0.10, 0.42, s));
    c = mix(c, vec3(0.080, 0.520, 0.010), smoothstep(0.42, 0.68, s));
    c = mix(c, vec3(0.420, 1.000, 0.020), smoothstep(0.68, 0.90, s));
    return mix(c, vec3(1.0, 1.0, 0.130), smoothstep(0.90, 1.0, s));
}

// The light of a window, some yellow and some white, and many dark.
vec3 pane(vec2 which, float power)
{
    float own = hash(which + 3.0), on = step(0.16, hash(which + 51.0));
    return mix(vec3(0.60, 0.95, 0.08), mix(vec3(1.0, 0.90, 0.20), vec3(1.0, 1.0, 0.80), smoothstep(0.6, 0.9, own)), smoothstep(0.35, 0.8, power)) * (0.10 + on * (0.60 + 0.55 * own) * min(power * 1.5, 1.0));
}

// p: dots to the right of its middle and down from its roof.
vec4 tower(vec2 p, float R, int which)
{
    // The ring of windows that is nearest, and how far up or down from here it lies.
    float ring = 0.0, off = 9.0, y = here().y;
    for (int i = -2; i < 3 * once(); i++) {
        int line = int(floor(y)) + i;
        float its = texelFetch(uTowers, ivec2(line, which), 0).a, far = y - float(line) - 0.5;
        if (its > 0.0 && abs(far) < abs(off)) { ring = its; off = far; }
    }
    // A ledge runs round above and below it.
    float ledge = 1.0 - smoothstep(0.14, 0.24, abs(abs(off) - 0.66)), r = R + 0.25 * ledge, s = clamp(p.x / r, -1.0, 1.0), turn = asin(s) * R;
    // Sheets of steel. No two of them mirror quite the same.
    vec2 sheet = vec2(turn / 3.1 + 64.0, y / 4.4), cell = floor(sheet), in_ = min(fract(sheet), 1.0 - fract(sheet)) * vec2(3.1, 4.4);
    float own = hash(cell + float(which) * 7.0), streak = cloud(vec2(turn * 1.3 + 90.0, y * 0.10), 512.0, 4 * once(), 0.6);
    // Slim ones catch the light on half their width, and a broad one on a third.
    float mirrors = s < 0.0 ? -pow(-s, 1.6) : pow(s, R > 10.0 ? 1.0 : 0.55);
    vec3 c = steel(clamp(mirrors + (own - 0.5) * 0.12, -1.0, 1.0)) * (0.70 + 0.60 * streak) * (1.0 - 0.35 * (1.0 - smoothstep(0.03, 0.14, min(in_.x, in_.y))));
    c = mix(c, c * 1.5 + vec3(0.004, 0.020, 0.012), ledge);
    if (ring > 0.0 && abs(off) < 0.5) {
        float k = turn / 0.98 + 40.5, x = abs(fract(k) - 0.5) * 0.98;
        c = mix(c * 0.25, pane(vec2(floor(k), floor(y)), ring) * (0.60 + 0.40 * sqrt(1.0 - s * s)), cover(min(0.37 - x, 0.38 - abs(off)), uTexel));
    }
    // Their light falls on the steel around.
    c += vec3(0.50, 0.80, 0.10) * ring * 0.22 * exp(-max(abs(off) - 0.6, 0.0) * 1.1) * step(0.5, abs(off));
    float top = R > 10.0 ? 3.2 * sqrt(1.0 - s * s) : 0.0, in2 = min(r - abs(p.x), p.y + top);
    if (p.y < 0.0) c = steel(clamp(s * 0.8 + 0.1, -1.0, 1.0)) * (0.45 + 0.5 * smoothstep(0.0, 3.0, -p.y));
    if (R > 10.0 && y > 97.0) {
        // Its gate, as high as four floors, with light on the ground before it.
        vec2 q = vec2(abs(p.x - 0.5), y - 98.0);
        float in_ = min(3.6 - q.x, q.y), door = min(in_ - 0.8, 9.4 - q.y);
        c = mix(c, mix(vec3(0.50, 0.85, 0.05), vec3(0.030, 0.260, 0.012) + vec3(0.9, 1.0, 0.2) * smoothstep(4.0, 9.0, q.y), cover(door, uTexel)), cover(in_, uTexel));
    }
    return vec4(c, 1.0) * cover(in2, uTexel);
}

// p: dots to the right of the pyramid's middle and down from its top.
vec4 pyramid(vec2 p)
{
    const float TIER = 3.5;
    float x = abs(p.x), right = step(0.0, p.x), down = p.y - 8.0, tier = max(floor(down / TIER), 0.0), in_ = down - tier * TIER;
    // Under a crown with straight walls every tier leans a little, and stands out from the one above it.
    float wide = uBall.y + (down < 0.0 ? 0.0 : tier * TIER + 1.1 + 0.35 * in_), edge = wide - x, there = cover(min(edge, p.y), uTexel);
    if (there <= 0.0) return vec4(0.0);
    vec3 c, light = vec3(0.0);
    float k = p.x / 0.98 + 64.5, off = abs(fract(k) - 0.5) * 0.98, rib = abs(mod(p.x + 2.0, 4.0) - 2.0);
    bool lit = down > 0.0 && mod(tier, 4.0) == 2.0;
    if (down < 0.0) {
        float cornice = smoothstep(4.9, 5.1, p.y);
        c = mix(vec3(0.003, 0.048, 0.019), vec3(0.060, 0.135, 0.128) * (0.6 + 0.9 * smoothstep(5.0, 7.0, p.y)) * (p.y > 7.0 ? 0.45 + 0.55 * step(0.25, off) : 1.0), cornice);
        c = mix(c, vec3(0.006, 0.170, 0.012), 1.0 - smoothstep(0.7, 1.0, p.y));
        light = pane(vec2(floor(k), 1.0), 0.8) * cover(min(0.34 - off, 0.36 - abs(p.y - 3.5)), uTexel);
    } else {
        c = vec3(0.0035, 0.052, 0.020) * (1.25 - 0.45 * in_ / TIER) * (1.0 + 0.45 * (1.0 - smoothstep(0.40, 0.55, rib))) * (0.8 + 0.4 * hash(vec2(floor(p.x / 4.0), tier)));
        // A walk runs along every tier. On every fourth all windows are lit.
        c = mix(c, vec3(0.012, 0.125, 0.045), 1.0 - smoothstep(0.35, 0.50, in_));
        float row = lit ? 1.0 : 2.1, on = lit ? 1.0 : step(0.86, hash(vec2(floor(k), tier + 9.0))) * 0.5;
        light = pane(vec2(floor(k), tier), lit ? 0.9 : 0.4) * on * cover(min(0.33 - off, 0.34 - abs(in_ - row)), uTexel);
        if (lit) light += vec3(0.25, 0.50, 0.04) * 0.22 * exp(-abs(in_ - row) * 1.4);
    }
    c = mix(c, mix(vec3(0.030, 0.095, 0.090), vec3(0.160, 0.700, 0.012), right), 1.0 - smoothstep(0.55, 1.0, edge));
    // A stair leads up to the gate, and comes towards us on the way down. Lamps stand along its walls.
    float t = clamp((p.y - 24.0) / 32.0, 0.0, 1.0), its = 8.0 + 9.0 * pow(t, 1.7), rail = 0.8 + 1.3 * t, inner = its - x;
    if (p.y > 24.0 && inner > 0.0) {
        float steps = pow(t, 0.72) * 17.0, step_ = fract(steps), bright = 0.30 + 0.70 * exp(-max(inner - rail, 0.0) * 0.35);
        vec3 stair = mix(vec3(0.010, 0.070, 0.012), vec3(0.85, 0.88, 0.16), smoothstep(0.35, 0.95, step_) * bright * (0.55 + 0.45 * hash(vec2(floor(p.x / (1.0 + t)), floor(steps)))));
        vec3 wall = mix(vec3(0.060, 0.150, 0.145), vec3(0.800, 0.950, 0.850), smoothstep(0.1, 1.0, t)) * (0.75 + 0.5 * right * step(p.x, 99.0));
        float gate = cover(min(5.6 - x, min(p.y - 26.4, 31.0 - p.y)), uTexel);
        if (p.y < 31.0) stair = mix(vec3(0.045, 0.110, 0.105), mix(vec3(0.60, 0.95, 0.06), vec3(1.0, 0.95, 0.45), 1.0 - smoothstep(0.5, 4.5, x)) * (0.55 + 0.45 * smoothstep(26.0, 30.0, p.y)) * (0.35 + 0.65 * step(0.22, abs(fract(x / 1.9) - 0.5))), gate);
        light = mix(stair, wall, cover(rail - inner, uTexel)) * smoothstep(-0.1, 0.1, inner);
        c = vec3(0.0);
    }
    // Before the gate's roof hangs a balcony, with two straight pylons on it and two that lean.
    float balcony = cover(min(min(8.0 - x, abs(x - 4.5) - 0.45), min(p.y - 20.9, 24.0 - p.y)), uTexel);
    float pylon = cover(min(max(0.42 - abs(x - 5.4 - 0.5 * (p.y - 17.0)), 0.40 - abs(x - 3.0)), min(p.y - 17.2, 21.0 - p.y)), uTexel);
    vec3 pale = mix(vec3(0.340, 0.520, 0.500), vec3(0.060, 0.140, 0.135), smoothstep(21.3, 23.6, p.y));
    c = mix(c, pale, max(balcony, pylon));
    light *= 1.0 - max(balcony, pylon);
    // Its foot is lost in the haze, and only its lights come through.
    float body = there * (1.0 - 0.80 * smoothstep(22.0, 46.0, p.y));
    return vec4(c * body + light * there, max(body, there * max(light.r, light.g)));
}

// What stands on a roof: masts, thinner than a dot, and boxes.
vec4 roof(vec2 at)
{
    ivec2 cell = ivec2(floor(at));
    if (!solid(cell)) return vec4(0.0);
    vec2 in_ = at - vec2(cell);
    int n = number(cell);
    bool left = solid(cell - ivec2(1, 0)), right = solid(cell + ivec2(1, 0));
    if (n == 31) return vec4(vec3(0.004, 0.030, 0.160), 1.0) * cover(0.36 - length(in_ - 0.5), uTexel);
    if (left || right) return vec4(mix(vec3(0.003, 0.055, 0.016), vec3(0.060, 0.420, 0.010), right ? 0.25 * float(!solid(cell - ivec2(0, 1))) : smoothstep(0.2, 0.9, in_.x)), 1.0);
    float x = in_.x - 0.5;
    return vec4(mix(vec3(0.006, 0.090, 0.020), vec3(0.200, 0.800, 0.020), smoothstep(-0.05, 0.15, x)), 1.0) * cover(0.19 - abs(x), uTexel);
}

void main()
{
    vec2 at = here();
    vec4 c = pyramid(vec2(at.x - uBall.x, at.y - uBall.z));
    bool high = at.y < uBall.z;
    for (int i = 0; i < 8 * once(); i++) {
        vec4 its = texelFetch(uTowers, ivec2(0, i), 0);
        vec2 p = vec2(mod(at.x - its.x + 256.0, 512.0) - 256.0, at.y - its.z);
        if (its.y == 0.0 || abs(p.x) > its.y + 1.0) continue;
        high = p.y < 0.0;
        if (p.y > -5.0) c = tower(p, its.y, i);
    }
    if (high && c.a < 1.0) c += roof(at) * (1.0 - c.a);
    outColour = vec4(sqrt(min(c.rgb, 1.0)), c.a);
}
