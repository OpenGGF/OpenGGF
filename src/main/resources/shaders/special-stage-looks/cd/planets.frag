// Stage 1's Earth, its moons and its sun. The disc's dots say what lies where. Noise bends the borders into coasts and clouds.
#include "modern/light.glsl"
#include "modern/noise.glsl"
#include "modern/planet.glsl"
#include "cd/plate.glsl"
uniform float uBalls[16];  // of each: its middle, its radius, and half its width on the disc

const float ROOM = 8.0;    // dots around it for its halo

vec3 ground(int n, bool earth)
{
    if (earth) {
        if (n == 17) return vec3(1.0, 1.0, 1.0);        // clouds and ice
        if (n == 21) return vec3(0.64, 0.61, 0.36);     // desert
        if (n == 22) return vec3(0.36, 0.34, 0.09);
        if (n == 23) return vec3(0.115, 0.13, 0.03);    // woods
        if (n == 26) return vec3(0.30, 0.72, 1.0);      // thin cloud over shallow water
        if (n == 27) return vec3(0.073, 0.31, 0.96);
        if (n == 28) return vec3(0.0064, 0.10, 0.865);
        return vec3(0.0009, 0.012, 0.64);               // deep water
    }
    if (n == 17) return vec3(1.0, 1.0, 1.0);
    if (n == 18) return vec3(1.0, 1.0, 0.0);
    if (n == 19) return vec3(1.0, 0.33, 0.0);
    if (n == 20) return vec3(1.0, 0.02, 0.0);
    if (n == 21) return vec3(0.51, 0.51, 0.33);
    if (n == 22) return vec3(0.33, 0.33, 0.08);
    return vec3(0.08, 0.08, 0.02);
}

void main()
{
    vec2 at = here();
    outColour = vec4(0.0);
    for (int i = 0; i < 4 * once(); i++) {
        float radius = uBalls[i * 4 + 2];
        vec2 q = (at - vec2(uBalls[i * 4], uBalls[i * 4 + 1])) / radius;
        if (radius == 0.0 || max(abs(q.x), abs(q.y)) > 1.0 + ROOM / radius) continue;
        // The sun is the only one that isn't white in the light.
        bool earth = radius > 20.0, sun = !earth && number(ivec2(at - q * radius)) < 21 && number(ivec2(at - q * radius)) > 17;
        float bend = earth ? 1.5 : 0.9;
        vec2 wind = (vec2(cloud(at / 5.0 + 3.7, 1024.0, 6, 0.55), cloud(at / 5.0 + 91.2, 1024.0, 6, 0.55)) - 0.5) * 3.2 * bend;
        vec2 dots = vec2(uBalls[i * 4], uBalls[i * 4 + 1]) + q * vec2(uBalls[i * 4 + 3], radius) + wind - 0.5;
        // Every kind of ground weighs as much as there is of it around, and the one that weighs most wins, softly.
        float share[12];
        for (int k = 0; k < 12; k++) share[k] = 0.0;
        ivec2 corner = ivec2(floor(dots)) - 1;
        for (int k = 0; k < 16 * once(); k++) {
            ivec2 p = corner + ivec2(k & 3, k >> 2);
            vec2 off = vec2(p) - dots;
            share[clamp(number(p) - 17, 0, 11)] += exp(-dot(off, off) * 1.35);
        }
        vec3 colour = vec3(0.0);
        float all = 0.0;
        for (int k = 0; k < 12; k++) {
            float weight = share[k] * share[k] * share[k];
            colour += ground(17 + k, earth) * weight;
            all += weight;
        }
        colour *= (1.0 + (cloud(at / 2.2 + 40.0, 1024.0, 5, 0.55) - 0.5) * (earth ? 0.25 : 0.40)) / all;
        Sunlight light = Sunlight(normalize(vec3(-0.6, 0.5, 0.65)), vec2(-0.15, 0.55), vec3(0.03, 0.03, 0.02), vec3(0.0), 1.0);
        if (sun) light = Sunlight(vec3(0.0, 0.0, 1.0), vec2(-1.6, 0.9), vec3(0.45, 0.07, 0.0), vec3(0.75, 0.13, 0.0), 2.8 / radius);
        if (earth) light = Sunlight(normalize(vec3(-0.75, 0.31, 0.537)), vec2(-0.08, 0.30), vec3(0.10, 0.34, 0.75), vec3(0.05, 0.20, 0.55), 1.6 / radius);
        vec4 ball = planet(q, colour, light, uTexel / radius);
        // The halo fades out before the plate ends.
        ball.rgb *= clamp((ROOM + radius - length(q) * radius) / ROOM, 0.0, 1.0);
        outColour = vec4(sqrt(min(ball.rgb, 1.0)), ball.a);
        return;
    }
}
