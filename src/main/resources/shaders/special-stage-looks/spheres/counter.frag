#include "common/fade.glsl"
#include "modern/light.glsl"
#include "spheres/ball.glsl"

// The ball in a counter lies in the counter: lit enamel below it, a light room above.
vec3 ground() { return vec3(0.2); }
vec3 overhead() { return vec3(0.25); }
mat3 axes(Ball b) { return mat3(0.0, 0.0, -1.0, 0.0, 1.0, 0.0, 1.0, 0.0, 0.0); }   // turned so that it is bright
vec3 around(Ball b, vec3 n, vec3 w, float blur)
{
    vec3 plate = vec3(0.15, 0.32, 0.75) * (0.4 + 0.6 * smoothstep(-0.9, 0.0, w.y));
    return mix(plate, vec3(0.32, 0.46, 0.78) * (0.55 + 0.45 * w.y), smoothstep(-0.05 - blur, 0.05 + blur, w.y));
}
#include "spheres/orb.glsl"
in vec2 vPart;
flat in vec4 vDetail;
out vec4 outColour;

// A sign has to be read at a glance, so its ball is a little brighter than those on the ground, and smoother.
vec3 icon(vec2 p, float type, float w)
{
    float s = sqrt(0.5);
    Ball b = Ball(vec3(0.0, 1.0, 0.0), 1.0, 1.0, 0.0, vec3(1.0, 0.0, 0.0), vec3(0.0, s, s), vec3(0.0, s, -s));
    vec3 c = vec3(0.0);
    for (int i = 0; i < 4; i++) c += 0.25 * orb(b, p + w * (vec2(float(i & 1), float(i >> 1)) - 0.5) * 0.5, type, w, 0.0);
    return min(c * 1.12, 1.0);
}

vec3 iconRing(vec2 p, float w)
{
    float r = length(p), edge = abs(r - 0.755);
    float light = (r - 0.755) * (p.y + 0.32 * p.x);
    vec3 gold = mix(vec3(0.79, 0.34, 0.035), vec3(1.0, 0.80, 0.065), smoothstep(-0.1, 0.06, -light));
    return mix(gold, vec3(1.0, 1.0, 0.66), smoothstep(0.075, 0.13, -light) + 0.16 * (1.0 - smoothstep(0.008, 0.065, edge)));
}

void main()
{
    // The two small red seals underneath the wings move with their respective halves.
    bool seal = vDetail.x > 1.5;
    vec2 unit = vPart * (seal ? vec2(7.5) : vec2(40.0, 12.0));
    float pixel = max(0.001, fwidth(unit.x));
    vec2 delta = abs(unit) - vec2(35.0, 7.7);
    float d = 3.3 - length(max(delta, 0.0)) - min(max(delta.x, delta.y), 0.0);
    vec3 metal = mix(vec3(0.59, 0.67, 0.88), vec3(1.0), smoothstep(-1.0, 0.65, -vPart.y));
    vec3 ink = vec3(0.012, 0.016, 0.069);
    vec3 c = mix(ink, metal, cover(d - 0.85, pixel));
    vec3 back = mix(vec3(0.026, 0.072, 0.22), vec3(0.092, 0.23, 0.53), smoothstep(-0.9, 0.8, -vPart.y));
    c = mix(c, back, cover(d - 2.25, pixel));
    float alpha = cover(d, pixel);
    vec2 p = seal ? unit / 6.4 : (unit - vec2(26.7 * (1.0 - 2.0 * vDetail.x), 0.0)) / 7.45;
    float w = max(0.001, fwidth(p.x));
    if (vDetail.x == 1.0) {
        float edge = abs(length(p) - 0.755);
        c = mix(c, ink, cover(0.295 - edge, w));
        c = mix(c, iconRing(p, w), cover(0.194 - edge, w));
    } else {
        float ball = cover(1.0 - length(p), w);
        if (seal) alpha = ball;
        else c = mix(c, ink, cover(1.12 - length(p), w));
        // The crystal is a lot of work, and the plate around it is much larger.
        if (ball > 0.0) c = mix(c, icon(p, seal ? 1.0 : 2.0, w), seal ? 1.0 : ball);
    }
    outColour = vec4(romFade(c), 1.0) * alpha;
}
