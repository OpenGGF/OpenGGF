// Everything that sparkles, burns or shines: 0 a star, 1 a soft glow, 2 fire, 3 rays, 4 a halo.
#include "modern/light.glsl"
uniform sampler2D uNoise;
uniform float uTime;
in vec2 vDisc;
flat in vec4 vColour;
flat in vec3 vKind;
out vec4 outColour;

float billow(vec2 at) { return texture(uNoise, at).r * 0.7 + texture(uNoise, at * 2.1 + 0.3).r * 0.3; }

void main()
{
    float r = length(vDisc), age = vKind.y, hide = vColour.a;
    vec3 c = vColour.rgb;
    float a = 0.0;
    if (vKind.x < 0.5) {
        vec2 p = sqrt(abs(vDisc));
        float in_ = 1.0 - p.x - p.y;
        float heart = exp(-r * r * 26.0);
        a = cover(in_, fwidth(in_));
        c = mix(c, vec3(1.0), clamp(heart + in_ * 1.6, 0.0, 1.0)) * a;
    } else if (vKind.x < 1.5) {
        float far = max(1.0 - r, 0.0);
        c *= far * far;
    } else if (vKind.x < 2.5) {
        // A ball of fire, white hot within and smoke without, its billows rounded by the light above.
        vec2 at = vDisc * 0.24 + vKind.z * vec2(0.37, 0.71) + vec2(0.0, -age * 0.12);
        float n = billow(at);
        vec2 slope = vec2(billow(at + vec2(0.01, 0.0)) - n, billow(at + vec2(0.0, 0.01)) - n) * 9.0;
        float thick = 0.92 - r * r + (n - 0.5) * 2.6 - 1.1 * smoothstep(0.35, 1.0, age);
        a = smoothstep(0.0, 0.20, thick) * (1.0 - smoothstep(0.80, 1.0, r)) * (1.0 - smoothstep(0.50, 1.0, age));
        float up = normalize(vec3(vDisc * 0.8 - slope, 0.75)).y;
        float heat = thick * 0.8 + 0.55 - age * 1.15;
        c = vec3(0.16, 0.055, 0.045) * (0.45 + 0.8 * max(up, 0.0));
        c = mix(c, vec3(0.75, 0.075, 0.010) * (0.8 + 0.6 * up), smoothstep(-0.20, 0.25, heat));
        c = mix(c, vec3(1.10, 0.33, 0.020) * (0.95 + 0.35 * up), smoothstep(0.15, 0.60, heat));
        c = mix(c, vec3(1.20, 0.78, 0.13), smoothstep(0.50, 0.95, heat));
        c = mix(c, vec3(1.25, 1.15, 0.80), smoothstep(0.90, 1.35, heat));
        c = shown(c) * a;
        hide = a;
    } else if (vKind.x > 3.5) {
        c *= exp(-sq((r - 0.80) / 0.055)) + 0.30 * smoothstep(0.35, 0.80, r) * (1.0 - smoothstep(0.80, 0.84, r));
    } else {
        float turn = atan(vDisc.y, vDisc.x), far = max(1.0 - r, 0.0);
        float beams = pow(0.5 + 0.5 * sin(turn * 5.0 + uTime * 0.9), 3.0) + pow(0.5 + 0.5 * sin(turn * 8.0 - uTime * 0.6 + 1.0), 4.0);
        c *= far * far * (0.25 + 0.75 * beams) * smoothstep(0.02, 0.25, r);
    }
    outColour = vec4(c, hide);
}
