// Stage 5's other side of town: blocks of flats in the haze, far behind what the disc shows.
#include "modern/light.glsl"
#include "modern/noise.glsl"
#include "cd/plate.glsl"

void main()
{
    vec2 at = here();
    float high = 128.0 - at.y;
    vec4 c = vec4(0.0);
    for (int row = 0; row < 3; row++) {
        // Lots of eight dots, and a house in each. Houses nearer to us hide the ones behind them.
        float lot = floor(at.x / 8.0 + float(row) * 0.37), seed = hash(vec2(mod(lot, 64.0), float(row) + 3.0)), more = hash(vec2(mod(lot, 64.0), float(row) + 9.0));
        float x = fract(at.x / 8.0 + float(row) * 0.37) * 8.0, left = more * 2.0, right = 8.0 - seed * 1.5;
        float top = (row == 0 ? 15.0 + 27.0 * seed * seed : row == 1 ? 9.0 + 18.0 * seed * more : 5.0 + 9.0 * more);
        top += x > left + 1.5 && x < right - 2.0 ? 1.5 : 0.0;
        float there = cover(min(min(x - left, right - x), top - high), uTexel);
        if (there <= 0.0) continue;
        vec3 wall = mix(vec3(0.010, 0.022, 0.055), vec3(0.012, 0.050, 0.120), exp(-high / 12.0)) * (0.7 + 0.5 * seed);
        vec2 pane = vec2(x, high) / vec2(0.8, 1.1), in_ = abs(fract(pane) - 0.5);
        float lit = step(0.80, hash(floor(pane) + lot * 7.0 + float(row) * 91.0)) * step(max(in_.x, in_.y), 0.32) * step(high, top - 1.2);
        wall += lit * mix(vec3(0.50, 0.40, 0.16), vec3(0.25, 0.42, 0.55), step(0.7, more)) * 0.55;
        c = vec4(mix(c.rgb, wall, there), max(c.a, there));
    }
    outColour = vec4(sqrt(c.rgb), c.a);
}
