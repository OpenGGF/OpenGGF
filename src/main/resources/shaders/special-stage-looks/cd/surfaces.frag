// Bake four repeating surfaces once, with 32 texels of gutter for the mip levels.
// In the first three, R is tone, GB slope, A height. The fourth holds broad stains.
#include "modern/light.glsl"
uniform int uNeighbours;
out vec4 outColour;

float noiseAt(vec2 uv, vec2 n)
{
    vec2 p = uv * n, a = mod(floor(p), n), b = mod(a + 1.0, n);
    vec2 f = smoothstep(0.0, 1.0, fract(p));
    return mix(mix(hash(a), hash(vec2(b.x, a.y)), f.x), mix(hash(vec2(a.x, b.y)), hash(b), f.x), f.y);
}

float noiseAt(vec2 uv, float n) { return noiseAt(uv, vec2(n)); }

// The two nearest seeds, and a colour for the closer one. Their distances
// meet on the bright threads in water and the worn edges of stone chips.
vec3 grainsAt(vec2 uv, float n)
{
    vec2 p = uv * n;
    vec3 best = vec3(8.0);
    for (int y = -uNeighbours; y <= uNeighbours; ++y) for (int x = -uNeighbours; x <= uNeighbours; ++x) {
        vec2 i = floor(p) + vec2(x, y), cell = mod(i, n);
        vec2 d = p - i - 0.1 - 0.8 * vec2(hash(cell), hash(cell + 37.0));
        float r = dot(d, d);
        best = r < best.x ? vec3(r, best.x, hash(cell + 59.0)) : vec3(best.x, min(best.y, r), best.z);
    }
    return vec3(sqrt(best.xy), best.z);
}

vec4 surface(float tone, float high, float steep)
{
    vec2 slope = vec2(dFdx(high), dFdy(high)) * steep;
    return vec4(tone, 0.5 + 0.5 * normalize(vec3(-slope, 1.0)).xy, high);
}

vec4 stone(vec2 uv)
{
#if defined(STAGE_6) || defined(STAGE_7)
    // In a square of a thousand dots the disc has about 330 pale
    // chips and 90 dark ones. Give the chips flat, polished faces.
    vec3 crystal = grainsAt(uv, 48.0);
    float facet = smoothstep(0.0, 0.21, crystal.y - crystal.x);
    float chip = (smoothstep(0.61, 0.73, crystal.z) + smoothstep(0.04, 0.14, crystal.z) - 1.0) * facet;
    float dust = noiseAt(uv, 281.0) - 0.5;
    return surface(0.5 + 0.44 * chip + 0.18 * dust, 0.57 + 0.064 * chip + 0.042 * dust, 6.0);
#else
    vec3 grain = grainsAt(uv, 72.0);
    float chip = (grain.z - 0.5) * smoothstep(0.0, 0.39, grain.y - grain.x);
    float sand = noiseAt(uv, 286.0) - 0.5, pit = smoothstep(0.82, 1.0, noiseAt(uv, 99.0));
#ifdef STAGE_4
    vec2 bend = uv + vec2(0.0, 0.046 * noiseAt(uv, 4.0));
    float bed = noiseAt(bend, vec2(4, 43)) - 0.5;
    chip = 0.59 * chip + 0.62 * bed + 0.35 * (noiseAt(uv, 220.0) - 0.5);
#endif
    return surface(0.5 + 0.55 * chip + 0.24 * sand - 0.32 * pit, 0.6 + 0.10 * chip + 0.08 * sand - 0.45 * pit, 9.0);
#endif
}

#ifdef STAGE_2
// A rounded crown per stone. The shallows between the stones stay dark.
vec4 gravel(vec2 uv)
{
    vec3 pebble = grainsAt(uv, 38.0);
    float edge = max(0.0, 1.0 - 1.8 * (pebble.y - pebble.x));
    float dome = sqrt(1.0 - edge * edge);
    float grit = noiseAt(uv, 210.0) - 0.5;
    float high = dome * (0.45 + 0.55 * pebble.z) + 0.10 * grit;
    float tone = (0.24 + 0.76 * dome) * (0.56 + 0.51 * pebble.z) + 0.13 * grit;
    return surface(tone, high, 7.0);
}
#elif defined(STAGE_5)
#include "cd/works.glsl"
#else
vec4 turf(vec2 uv)
{
    // Lean together in clumps. Inside a clump each blade bends and tapers to
    // its own tip. Overlapping blades keep the higher one's colour and height.
    vec2 scale = vec2(101.0, 18.0);
    vec2 p = uv * scale;
    p.x += 31.0 * uv.y + 6.5 * noiseAt(uv, 6.0) + 1.1 * noiseAt(uv, 16.0);
    float high = 0.0, light = 0.13;
    for (int i = 0; i < 3; ++i) for (int y = -uNeighbours; y <= uNeighbours; ++y) for (int x = -uNeighbours; x <= uNeighbours; ++x) {
        vec2 at = floor(p) + vec2(x, y), cell = mod(at, scale) + float(i) * 61.0;
        float seed = hash(cell + 25.0);
        vec2 q = p - at - vec2(hash(cell), hash(cell + 9.0));
        float t = 0.5 - q.y * (0.69 + 0.54 * seed);
        float side = q.x - (seed - 0.5) * (t * t * 1.8 - 0.5);
        float halfWidth = 0.32 - 0.25 * t * t;
        float shape = (1.0 - smoothstep(halfWidth - 0.065, halfWidth + 0.065, abs(side))) * step(0.0, t) * step(t, 1.0);
        float h = t * (1.35 - 0.35 * t) * (0.45 + 0.55 * hash(cell + 16.0)) * shape;
        if (h > high) {
            high = h;
            light = (0.2 + 0.72 * t) * (0.75 + 0.48 * seed) * (1.0 - 0.75 * side);
        }
    }
    return surface(light, high, 4.5);
}
#endif

vec4 pool(vec2 uv)
{
    vec3 a = grainsAt(uv, 7.0), b = grainsAt(uv, 11.0);
    float net = max(exp(-12.0 * (a.y - a.x)), 0.56 * exp(-14.0 * (b.y - b.x)));
    float wave = 0.16 + 0.48 * noiseAt(uv, 11.0) + 0.19 * noiseAt(uv, 26.0);
    vec4 water = surface(net, wave, 56.0);
#if defined(STAGE_3) || defined(STAGE_4)
    water.a = 1.0 - smoothstep(0.012, 0.115, b.x);
#endif
    return water;
}

float flecks(vec2 uv, vec2 period)
{
    return 0.59 * noiseAt(uv, period) + 0.29 * noiseAt(uv, period * 3.0) + 0.12 * noiseAt(uv, period * 9.0);
}

void main()
{
    vec2 at = gl_FragCoord.xy, uv = fract((mod(at, 576.0) - 32.0) / 512.0);
    if (at.y < 576.0) {
#ifdef STAGE_2
        outColour = at.x < 576.0 ? stone(uv) : gravel(uv);
#elif defined(STAGE_5)
        outColour = at.x < 576.0 ? stone(uv) : works(uv);
#else
        outColour = at.x < 576.0 ? stone(uv) : turf(uv);
#endif
    }
    else if (at.x < 576.0) outColour = pool(uv);
    else {
        float scrape = max(flecks(uv, vec2(36, 6)), flecks(uv, vec2(6, 36)));
        outColour = vec4(flecks(uv, vec2(9)), flecks(uv, vec2(28)), scrape, noiseAt(uv, 7.0));
    }
}
