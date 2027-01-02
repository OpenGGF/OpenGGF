// Stage 7's tanks and pipes, close by at the horizon: steel, drums of brass, and a hall with a green dome.
#include "modern/light.glsl"
#include "modern/noise.glsl"
#include "cd/plate.glsl"
#include "cd/built.glsl"
uniform highp sampler2D uWorks;    // what stands where, and what each kind is built of (CdWorks)

const int STEEL = 0, BRASS = 1, ENAMEL = 2, DARK = 3, PALE = 4, RED = 5, CYAN = 6, GLASS = 7;
const int UPRIGHT = 0, LYING = 1, DOME = 2, FLAT = 3, STRUTS = 4;

vec4 dot_(ivec2 c) { return c.y > 127 ? vec4(float(GAP) / 255.0, 0.0, 0.0, 33.0 / 255.0) : texelFetch(uMap, ivec2(c.x & 511, max(c.y, 111)), 0); }

vec3 wall(int family, float s)
{
    vec3 c;
    if (family == OTHER) {
        c = mix(vec3(0.004, 0.012, 0.002), vec3(0.022, 0.060, 0.003), clamp(s + 1.0, 0.0, 1.0));
        c = mix(c, vec3(0.085, 0.220, 0.006), clamp(s, 0.0, 1.0));
        c = mix(c, vec3(0.330, 0.440, 0.015), clamp(s - 1.0, 0.0, 1.0));
        c = mix(c, vec3(1.0, 0.740, 0.190), clamp(s - 2.0, 0.0, 1.0));
        return mix(c, vec3(1.0, 1.0, 0.850), clamp(s - 3.0, 0.0, 1.0));
    }
    c = mix(vec3(0.002, 0.004, 0.005), vec3(0.016, 0.022, 0.024), clamp(s + 1.0, 0.0, 1.0));
    c = mix(c, vec3(0.020, 0.072, 0.070), clamp(s, 0.0, 1.0));
    c = mix(c, vec3(0.070, 0.165, 0.160), clamp(s - 1.0, 0.0, 1.0));
    c = mix(c, vec3(0.170, 0.320, 0.310), clamp(s - 2.0, 0.0, 1.0));
    c = mix(c, vec3(0.350, 0.530, 0.510), clamp(s - 3.0, 0.0, 1.0));
    return mix(c, vec3(1.0, 1.0, 0.920), clamp(s - 4.0, 0.0, 1.0));
}

// Only pipes and masts are left to cd/built.glsl. They are round.
vec3 stuff(vec3 c, vec2 at, vec4 to, int number)
{
    float wide = to.x + to.y, high = to.z + to.w, s = (wide < high ? to.x / wide : 1.0 - to.z / high) * 2.0 - 1.0;
    return min(wide, high) < 2.5 ? c * (0.30 + 1.10 * max(0.80 * sqrt(1.0 - s * s) + 0.45 * s, 0.0)) : c * (1.0 + 0.5 * (1.0 - smoothstep(0.12, 0.34, to.z)));
}

vec3 shining(int number, float light, ivec2 cell, vec2 in_) { return number == 20 ? vec3(1.0, 0.060, 0.012) : number == 35 ? vec3(0.010, 0.740, 1.0) : vec3(0.004, 0.030, 0.160); }

// One piece of a tank. p: dots to the right of its part's middle and down from line 112. its: its middle, half its width, its first
// and its last line. Gives its light, multiplied by how much it hides.
vec4 piece(vec2 p, vec4 its, int stuff_, int shape, float seed)
{
    float x = p.x - its.x, high = its.w - its.z, down = (p.y - its.z) / high, side = clamp(x / its.y, -1.0, 1.0), in_ = min(its.y - abs(x), min(p.y - its.z, its.w - p.y)), tone;
    if (shape == STRUTS) {
        // Two posts, and struts that cross between them.
        float cell = mod(p.y, 3.5) / 3.5 * 2.0 - 1.0, across = min(abs(x - cell * 1.5), abs(x + cell * 1.5)) * 0.76, post = abs(abs(x) - 1.6), bar = min(mod(p.y, 3.5), 3.5 - mod(p.y, 3.5));
        float d = min(min(post - 0.30, across - 0.16), max(bar - 0.14, abs(x) - 1.6));
        return vec4(wall(WALL, post < 0.30 ? 3.3 : 2.2), 1.0) * cover(min(-d, in_ + 0.1), uTexel);
    }
    vec3 n = vec3(side, 0.0, sqrt(1.0 - side * side));
    if (shape == LYING) { float up = clamp(1.0 - 2.0 * down, -1.0, 1.0); n = vec3(0.0, up, sqrt(1.0 - up * up)); }
    if (shape == FLAT) n = vec3(0.0, 0.0, 1.0);
    if (shape == DOME) {
        float up = max(1.0 - down, 0.0), far = length(vec2(side, up));
        in_ = min((1.0 - far) * min(its.y, high), its.w - p.y);
        n = vec3(side, up, sqrt(max(1.0 - far * far, 0.0)));
    }
    float there = cover(in_, uTexel);
    if (there <= 0.0) return vec4(0.0);
    vec3 c;
    if (stuff_ == RED || stuff_ == CYAN || stuff_ == GLASS || stuff_ == PALE && shape == FLAT) {
        // What is long is a row of windows.
        there *= its.y < 2.0 ? 1.0 : cover(abs(fract(x * 0.5) - 0.5) * 2.0 - 0.35, uTexel);
        c = stuff_ == PALE ? its.y < 2.0 ? vec3(1.0, 1.0, 0.86) : vec3(1.0, 0.90, 0.24) : stuff_ == RED ? vec3(1.0, 0.060, 0.012) : stuff_ == CYAN ? vec3(0.010, 0.740, 1.0) : vec3(0.004, 0.030, 0.160);
    } else {
        // The light comes from the right, and from the bright horizon behind it.
        float light = max(dot(n, vec3(0.42, 0.42, 0.80)), 0.0), worn = cloud(vec2(p.x * 1.1, p.y * (shape == LYING ? 1.3 : 0.22)) + seed, 512.0, 4 * once(), 0.6);
        light = light * light * (0.75 + 0.5 * worn) + 0.5 * pow(max(side, 0.0), 6.0) * float(shape == UPRIGHT);
        float rim = shape == UPRIGHT ? 1.0 - smoothstep(0.10, 0.30, p.y - its.z) : 0.0;
        if (stuff_ == DARK) c = vec3(0.006, 0.008, 0.007) + vec3(0.030, 0.040, 0.030) * light;
        else if (stuff_ == STEEL) c = wall(WALL, 0.1 + 3.9 * light + rim);
        else if (stuff_ == PALE) c = wall(WALL, 2.2 + 3.0 * light);
        else if (stuff_ == BRASS) c = wall(OTHER, shape == FLAT ? 1.9 - 1.5 * down + rim : -0.4 + 3.9 * light + 0.7 * rim);
        else {
            // Green glass with the light on inside.
            float ribs = smoothstep(0.03, 0.10, abs(fract(asin(side) * 3.0 / PI + 0.5) - 0.5));
            c = mix(vec3(0.004, 0.120, 0.006), vec3(0.120, 0.720, 0.030), light) * (0.45 + 0.55 * ribs) + vec3(0.9, 1.0, 0.7) * exp(-side * side * 14.0) * (0.35 + 0.65 * ribs);
        }
    }
    return vec4(c, 1.0) * there;
}

void main()
{
    vec2 at = here();
    vec4 c = vec4(0.0);
    bool ours = false;
    for (int i = 0; i < 16 * once(); i++) {
        vec4 part = texelFetch(uWorks, ivec2(i, 0), 0);
        vec2 p = vec2(at.x - part.x, at.y - 112.0);
        if (part.y == 0.0 || p.x < -part.z || p.x > part.w) continue;
        ours = true;
        for (int k = 0; k < 16 * once(); k++) {
            vec4 its = texelFetch(uWorks, ivec2(k, int(part.y) * 2 - 1), 0), of = texelFetch(uWorks, ivec2(k, int(part.y) * 2), 0);
            if (of.z == 0.0) break;
            if (abs(p.x - its.x) > its.y + 1.0) continue;
            vec4 top = piece(p, its, int(of.x + 0.5), int(of.y + 0.5), float(i) * 37.0);
            c = top + c * (1.0 - top.a);
        }
    }
    if (!ours) c = built(at);
    outColour = vec4(sqrt(min(c.rgb, 1.0)), c.a);
}
