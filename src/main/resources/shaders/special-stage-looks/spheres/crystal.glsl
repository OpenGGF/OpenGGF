// The blue and red spheres: crystals in glass.
#include "modern/crystal.glsl"

precision mediump float;

vec3 crystal(Ball b, vec3 m, vec3 n, float type, float w)
{
    // It keeps its place on the ground. A small one shows the average of what is in it, and turns red all at once.
    float small = smoothstep(0.045, 0.10, w);
    vec2 found = vec2(0.0);
    if (small < 1.0) {
        mat3 own = axes(b) * TIPPED;
        found = inside(m.xy, b.right * own, b.top * own, b.back * own, Lights(b.up * own, LAMP * own, SECOND * own), w);
    }
    // Light, glow and heat. The glass enlarges the crystal, so at its rim we look past the heart at two thirds of the radius.
    float deep = 1.5 * sqrt(-log(clamp(found.y, 0.001, 1.0)) / 12.0);
    Turning t = turning(type, mix(deep, 0.6, small));
    float glow = pow(found.y, 1.0 - 0.6 * t.flare) * (0.55 + 0.45 * found.x);
    vec3 within = mix(vec3(found.x, glow, glow * glow * glow), vec3(0.42, 0.10, 0.18), small);
    vec3 tint = mix(vec3(0.12, 0.32, 1.0), vec3(1.0, 0.14, 0.10), t.red);

    float r = length(m.xy), q = brightness(within.x, dot(n, LAMP), r);
    vec3 c = mix(lit(BLUE, min(q, 1.02)), lit(RED, min(q, 1.02)), t.red)
           + mix(vec3(0.45, 0.80, 1.0), vec3(1.0, 0.42, 0.36), t.red) * 0.75 * max(q - 0.90, 0.0);

    // The glow has the ball's colour and only its heart goes pale.
    c += mix(vec3(0.02, 0.15, 1.0), vec3(1.0, 0.03, 0.012), t.red) * (1.1 * within.y + 0.06 * exp(-2.0 * r * r)) * (1.0 + t.flare);
    c += mix(vec3(0.30, 0.74, 1.0), vec3(1.0, 0.22, 0.03), t.red) * 0.9 * within.z * (1.0 + t.flare);
    c += vec3(1.0, 0.42, 0.30) * t.edge * (0.25 + 0.75 * within.x);

    vec3 mirror = reflect(-b.back, n);
    return glazed(c, tint, m, n, mirror, around(b, n, mirror, 0.05));
}

precision highp float;
