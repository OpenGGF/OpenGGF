// Stage 8. The doctor rises over the horizon, with a bar of enamel above him and six stars of light around him.
#include "modern/light.glsl"
#include "modern/star.glsl"
#include "cd/behind.glsl"
uniform float uBalls[16];  // three stars: how far out, their line and their radius

precision mediump float;

void main()
{
    highp float y = vAt.y, left = uMoved[0] + 128.0 - SHEET.x * 0.5;
    vec3 c = mix(vec3(0.002, 0.008, 0.260), vec3(0.006, 0.030, 0.680), smoothstep(0.0, 92.0, y));
    c = mix(c, vec3(0.070, 0.240, 1.0), smoothstep(76.0, 109.0, y));
    c = mix(c, vec3(0.240, 0.840, 1.0), smoothstep(101.0, 118.0, y));
    c = mix(c, vec3(1.0), smoothstep(108.0, 124.0, y));
    // He comes up like a sun, with a little light around him.
    highp vec2 round_ = vec2(vAt.x - uMoved[0] - 128.0, y - 128.0);
    c += vec3(0.020, 0.085, 0.300) * exp(-length(round_ * vec2(0.9, 1.0)) / 34.0) * 3.0;
    float shine = 0.0;
    for (int i = 0; i < 3; i++) {
        highp vec2 on = vec2(abs(vAt.x - uMoved[0] - 128.0) - uBalls[4 * i], uBalls[4 * i + 1] - y), away;
        highp float r = uBalls[4 * i + 2];
        if (max(abs(on.x), abs(on.y)) > 2.6 * r) continue;
        float deep = starShape(on, r, 0.44, away), glow = exp(-max(-deep, 0.0) / (0.30 * r));
        c += vec3(0.05, 0.36, 1.0) * glow * glow * 0.9;
        float there = cover(deep, uPixel);
        c = mix(c, mix(vec3(0.20, 0.80, 1.0), vec3(1.0), smoothstep(0.0, 1.3, deep)), there);
        shine += there * 0.5;
    }
    if (abs(vAt.x - uMoved[0] - 128.0) < SHEET.x * 0.5) {
        c = over(strip(STRIP0, left), c);
        c = over(strip(STRIP1, left), c);
        if (y < STRIP2.y) c = over(strip(STRIP2, left), c);
    }
    // A little of the light at the horizon lies in the air before him.
    c = mix(c, vec3(0.78, 0.93, 1.0), 0.10 * exp((y - 128.0) / 1.5));
    outColour = vec4(shown(c), shine);
}
