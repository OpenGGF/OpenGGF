// Stage 1's Earth, its moons and its sun, and stars. The disc's dots say what lies where. Noise bends the borders into coasts.
#include "modern/light.glsl"
#include "modern/noise.glsl"
#include "modern/planet.glsl"
#include "cd/plate.glsl"
uniform float uBalls[16];  // of each: its middle, its radius, and half its width on the disc

const float ROOM = 8.0;    // dots around it for its halo
const int WHITE = 17;

// The disc's blues, from thin cloud over the sea to the sea itself.
float veil(int n) { return n == WHITE ? 1.0 : n == 26 ? 0.58 : n == 27 ? 0.27 : 0.0; }

vec3 land(int n) { return n == 21 ? vec3(0.52, 0.46, 0.26) : n == 22 ? vec3(0.27, 0.24, 0.07) : vec3(0.085, 0.105, 0.03); }

vec3 fire(int n) { return n == WHITE ? vec3(1.0) : n == 18 ? vec3(1.0, 1.0, 0.0) : n == 19 ? vec3(1.0, 0.33, 0.0) : vec3(1.0, 0.02, 0.0); }

// How much cloud the disc has around a place.
float veils(vec2 dots)
{
    float sum = 0.0, all = 0.0;
    ivec2 corner = ivec2(floor(dots)) - 2;
    for (int k = 0; k < 36 * once(); k++) {
        ivec2 p = corner + ivec2(k % 6, k / 6);
        vec2 off = vec2(p) - dots;
        float weight = exp(-dot(off, off) * 0.55);
        sum += veil(number(p)) * weight;
        all += weight;
    }
    return sum / all;
}

// Clouds lie where the disc has them, and wind draws their edges out.
float clouds(vec2 dots)
{
    vec2 along = vec2(dots.x * 0.9 + dots.y * 0.45, dots.y * 0.9 - dots.x * 0.45);
    vec2 bent = along + (vec2(cloud(along / 4.5, 1024.0, 3, 0.5), cloud(along / 4.5 + 31.0, 1024.0, 3, 0.5)) - 0.5) * 4.0;
    return smoothstep(0.22, 1.10, veils(dots + (bent - along) * 0.3) * 1.2 + (cloud(bent / vec2(3.4, 1.2), 1024.0, 6, 0.60) - 0.5) * 0.95);
}

// Bowls with a raised rim, by how far it is to the nearest of some scattered middles.
float craters(vec2 p)
{
    vec2 i = floor(p);
    float high = 0.0;
    for (int k = 0; k < 9 * once(); k++) {
        vec2 cell = i + vec2(float(k % 3), float(k / 3)) - 1.0;
        float wide = 0.18 + 0.30 * hash(cell + 7.7), far = length(cell + vec2(hash(cell), hash(cell + 31.0)) - p) / wide;
        high += (far < 1.0 ? far * far - 0.7 : 0.3 * exp(-(far - 1.0) * 5.0)) * wide * step(0.35, hash(cell + 3.1));
    }
    return high;
}

// Only here and there, and never beside a planet.
vec3 stars(vec2 at)
{
    vec2 cell = floor(at / 16.0), seed = vec2(mod(cell.x, 32.0), cell.y);
    float power = hash(seed + 5.1);
    vec2 off = at - (cell + 0.1 + 0.8 * vec2(hash(seed), hash(seed + 71.3))) * 16.0;
    return mix(vec3(0.55, 0.75, 1.0), vec3(1.0, 0.90, 0.72), hash(seed + 13.7)) * exp(-dot(off, off) * 9.0) * power * power * power * 1.3 * step(0.35, power);
}

void main()
{
    vec2 at = here();
    outColour = vec4(sqrt(stars(at)), 0.0);
    for (int i = 0; i < 4 * once(); i++) {
        vec2 middle = vec2(uBalls[i * 4], uBalls[i * 4 + 1]);
        float radius = uBalls[i * 4 + 2];
        vec2 q = (at - middle) / radius;
        if (radius == 0.0 || max(abs(q.x), abs(q.y)) > 1.0 + ROOM / radius) continue;
        // The sun is the only one that isn't white in the light.
        bool earth = radius > 20.0, sun = !earth && number(ivec2(middle)) < 21 && number(ivec2(middle)) > WHITE;
        // The disc's balls are higher than wide. Its dots go round ours.
        vec2 dots = middle + q * vec2(uBalls[i * 4 + 3], radius) - 0.5;
        vec2 wind = (vec2(cloud(at / 5.0 + 3.7, 1024.0, 6, 0.55), cloud(at / 5.0 + 91.2, 1024.0, 6, 0.55)) - 0.5) * (earth ? 4.8 : 2.9);
        // Every colour weighs as much as there is of it around. The sun's fire has borders, and the moons only go from dark to light.
        float share[4], tone = 0.0, all = 0.0, dry = 0.0;
        vec3 colour = vec3(0.0);
        for (int k = 0; k < 4; k++) share[k] = 0.0;
        ivec2 corner = ivec2(floor(dots + wind)) - 1;
        for (int k = 0; k < 16 * once(); k++) {
            ivec2 p = corner + ivec2(k & 3, k >> 2);
            vec2 off = vec2(p) - dots - wind;
            int n = number(p);
            float weight = exp(-dot(off, off) * 1.35);
            tone += weight * (n == WHITE ? 1.0 : n == 21 ? 0.5 : n == 22 ? 0.25 : 0.0);
            all += weight;
            if (n < 21) share[max(n - WHITE, 0)] += weight;
            else if (n < 24) { dry += weight; colour += land(n) * weight; }
        }
        tone /= all;
        vec3 ground_ = colour / max(dry, 0.0001);
        dry /= all;
        if (sun) {
            all = 0.0001;
            colour = vec3(0.0);
            for (int k = 0; k < 4; k++) {
                float weight = share[k] * share[k] * share[k];
                colour += fire(WHITE + k) * weight;
                all += weight;
            }
            colour /= all;
        }
        float fine = cloud(at / 2.2 + 40.0, 1024.0, 5, 0.55) - 0.5;
        if (sun) colour *= 1.0 + fine * 0.40;
        Sunlight light = Sunlight(normalize(vec3(-0.6, 0.5, 0.65)), vec2(-0.15, 0.75), vec3(0.03, 0.03, 0.02), vec3(0.0), 1.0);
        if (sun) light = Sunlight(vec3(0.0, 0.0, 1.0), vec2(-1.6, 0.9), vec3(0.45, 0.07, 0.0), vec3(0.75, 0.13, 0.0), 2.8 / radius);
        // Towards the sun, along the ground. What stands higher is brighter on that side.
        vec2 to = vec2(light.from.x, -light.from.y) * 0.45;
        if (earth) {
            light = Sunlight(normalize(vec3(-0.75, 0.31, 0.537)), vec2(-0.08, 0.34), vec3(0.10, 0.34, 0.75), vec3(0.05, 0.20, 0.55), 1.6 / radius);
            float here_ = clouds(dots), before = clouds(dots + to * 1.6);
            colour = mix(mix(vec3(0.002, 0.030, 0.50), vec3(0.010, 0.120, 0.72), tone + 0.5 + fine), ground_ * (1.0 + fine), smoothstep(0.34, 0.56, dry + fine * 0.25));
            colour *= 1.0 - 0.45 * before;
            colour = mix(colour, vec3(0.93, 0.96, 1.0) * clamp(0.80 + (here_ - before) * 0.9, 0.45, 1.05), here_);
        } else if (!sun) {
            vec2 on = at / 3.1 + q * dot(q, q) * 0.8 + float(i) * 17.0;
            colour = mix(vec3(0.17, 0.165, 0.085), vec3(0.93, 0.92, 0.84), smoothstep(0.05, 0.95, tone + fine * 0.5));
            colour *= clamp(1.0 + 2.4 * (craters(on) - craters(on + to)) + 1.1 * (craters(on * 2.3) - craters((on + to * 0.5) * 2.3)), 0.35, 1.5);
        }
        vec4 ball = planet(q, colour, light, uTexel / radius);
        // The halo fades out before the plate ends.
        ball.rgb *= clamp((ROOM + radius - length(q) * radius) / ROOM, 0.0, 1.0);
        outColour = vec4(sqrt(min(ball.rgb, 1.0)), ball.a);
        return;
    }
}
