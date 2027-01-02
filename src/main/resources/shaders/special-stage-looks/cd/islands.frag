// Stage 4. An island stands in the clouds, and water falls over its edges. All along the horizon a sea pours down.
#include "modern/light.glsl"
#include "cd/behind.glsl"
uniform sampler2D uMap;    // what each dot of the islands is. Blue says how much water falls there
uniform float uBalls[16];  // what hovers by itself: its middle, half its width, and how far to the right and down its drawing lies

// Threads of falling water. Each falls at its own speed. What would be finer than a pixel evens out.
mediump float threads(vec2 p)
{
    mediump float sum = 0.0;
    for (int i = 0; i < 2; i++) {
        float wide = i == 0 ? 1.28 : 0.5, x = p.x / wide, cell = floor(x);
        mediump float two[2], f = x - cell;
        for (int k = 0; k < 2; k++) {
            float column = mod(cell + float(k), 512.0 / wide), its = hash(vec2(column, 3.0 + float(i)));
            float y = (p.y - uTime * (13.0 + 9.0 * its)) * (i == 0 ? 0.13 : 0.24) + its * 90.0, row = floor(y);
            mediump float g = y - row;
            two[k] = mix(hash(vec2(column, mod(row, 512.0))), hash(vec2(column, mod(row + 1.0, 512.0))), g * g * (3.0 - 2.0 * g));
        }
        sum += (mix(two[0], two[1], f * f * (3.0 - 2.0 * f)) - 0.5) * clamp(1.6 - 2.0 * uPixel / wide, 0.0, 1.0) * (i == 0 ? 0.65 : 0.50);
    }
    return sum + 0.5;
}

// What the water hides, and its light. its: a thread of it. much: how much of it there is.
mediump vec4 fall(mediump float its, mediump float much)
{
    mediump float there = max(clamp((its + much * 1.15 - 0.95) * 2.6, 0.0, 1.0), min(0.55 * much, 0.5));
    return vec4(mix(vec3(0.060, 0.360, 0.620), vec3(0.900, 0.980, 1.0), smoothstep(0.30, 0.72, its)) * there, there);
}

// Light on a pool, in the rhythm of the disc's colours: eight steps of 9/60 s. Flat ripples take turns.
mediump float glint(vec2 p)
{
    float at = uTime / 0.6, step_ = floor(at), high = p.y / 0.9, line = floor(high), x = p.x * 176.0 / 512.0 + line * 0.37, cell = floor(x);
    mediump float f = x - cell, now = at - step_;
    f = f * f * (3.0 - 2.0 * f);
    mediump float two[2];
    for (int i = 0; i < 2; i++) {
        vec2 seed = vec2(line, mod(step_ + float(i), 64.0) * 7.0);
        two[i] = mix(hash(vec2(mod(cell, 176.0), 1.0) + seed), hash(vec2(mod(cell + 1.0, 176.0), 1.0) + seed), f);
    }
    high -= line;
    return mix(two[0], two[1], now * now * (3.0 - 2.0 * now)) * (1.0 - sq(2.0 * high - 1.0));
}

void main()
{
    float y = vAt.y;
    mediump float down = y / 128.0;
    mediump vec3 c = mix(vec3(0.004, 0.050, 0.700), vec3(0.120, 0.420, 1.0), down * down * down);
    if (y < 72.0) for (int i = 0; i < 4; i++) {
        float x = mod(vAt.x - uMoved[0] - uBalls[i * 4] + 256.0, 512.0) - 256.0;
        if (abs(x) < uBalls[i * 4 + 1]) c = over(single(vec2(x + uBalls[i * 4 + 2], y + uBalls[i * 4 + 3]), 1.0), c);
    }
    vec2 p = vec2(vAt.x - uMoved[1], y);
    if (y > 24.0 && y < 112.0) c = over(strip(STRIP0, uMoved[1]), c);
    mediump float water = y > 56.0 && y < 108.0 || y > 114.0 ? threads(p) : 0.0;
    if (y > 56.0 && y < 108.0) {
        mediump vec4 its = textureLod(uMap, p / vec2(512.0, 256.0), 0.0);
        if (its.g > 0.86) c += vec3(0.50, 0.24, 0.20) * smoothstep(0.86, 0.98, its.g) * smoothstep(0.45, 0.90, glint(p));
        // It fades into its own spray.
        its.b *= 1.0 - 0.75 * smoothstep(97.0, 107.0, y);
        if (its.b > 0.02) c = over(fall(water, its.b), c);
    }
    // The clouds at the island's feet, which hide where its rock ends.
    c = mix(c, vec3(0.72, 0.84, 1.0), smoothstep(108.5, 111.5, y));
    if (y > 84.0) c = over(strip(STRIP1, uMoved[1]), c);
    if (y > 114.0) {
        mediump vec3 sea = mix(vec3(0.010, 0.060, 0.900), vec3(0.120, 0.620, 1.0), smoothstep(0.25, 0.75, water));
        c = mix(c, mix(sea, vec3(1.0), smoothstep(0.72, 0.95, water)), smoothstep(115.0, 118.0, y + 2.0 * (water - 0.5)));
    }
    // Rocks close by, with a haze between them.
    if (y > 86.0) c = over(strip(STRIP2, uMoved[2]), c);
    outColour = vec4(shown(c), 0.0);
}
