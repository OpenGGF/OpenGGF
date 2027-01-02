// Stage 7's planet, which hangs over half the sky. Its sun stands on the left and behind it, so there's day at its edge only, and it catches the clouds.
#include "modern/light.glsl"
#include "modern/noise.glsl"
#include "cd/plate.glsl"
uniform vec3 uBall;        // its middle and its radius

const vec3 SUN = vec3(-0.880, 0.176, -0.440);

void main()
{
    vec2 q = (here() - uBall.xy) / uBall.z;
    float r = length(q), z = sqrt(max(1.0 - r * r, 0.0));
    vec3 n = vec3(q.x, -q.y, z);
    // The wind blows along its edge, down to the right. Storms turn in it, large ones and small ones.
    vec2 on = vec2(atan(n.x - n.y, 1.414 * z + 0.02), asin(clamp((n.x + n.y) * 0.707, -1.0, 1.0))) * uBall.z;
    for (int i = 0; i < 4 * once(); i++) on += curl(on / vec2(34.0, 17.0) + 5.1) * vec2(3.6, 2.8);
    for (int i = 0; i < 2 * once(); i++) on += curl(on / vec2(12.0, 7.0) + 61.3) * vec2(0.60, 0.45);
    float thick[2];
    for (int i = 0; i < 2 * once(); i++) {
        // Veils that the wind has drawn out, and a little more of them towards the day.
        vec2 p = on + vec2(-0.8, -0.5) * float(i);
        thick[i] = 0.66 * cloud(p * vec2(0.030, 0.15) + 3.0, 1024.0, 3, 0.5) + 0.34 * cloud(p * vec2(0.07, 0.40) + 40.0, 1024.0, 2, 0.5);
    }
    float high = dot(n, SUN), day = smoothstep(-0.05, 0.42, high), veil = smoothstep(0.38, 0.66, thick[0]), relief = (thick[0] - thick[1]) * 3.5;
    vec3 night = vec3(0.014, 0.205, 0.004) * (0.72 + 0.50 * z) * (0.95 + 0.14 * veil);
    vec3 ground = vec3(0.020, 0.200, 0.004), white = mix(vec3(0.260, 0.850, 0.012), vec3(1.0, 1.0, 0.060), smoothstep(0.22, 0.60, high));
    vec3 c = night + day * mix(ground, white * clamp(0.80 + relief, 0.45, 1.4), veil);
    // Air glows along the edge that the day is on.
    c += vec3(0.55, 1.0, 0.03) * pow(1.0 - z, 3.0) * smoothstep(-0.15, 0.5, high);
    float there = cover((1.0 - r) * uBall.z, uTexel), beyond = max(r - 1.0, 0.0) * uBall.z;
    vec3 halo = vec3(0.20, 0.75, 0.03) * exp(-beyond / 1.3) * smoothstep(0.0, 0.6, high) * 0.6;
    outColour = vec4(sqrt(min(c, 1.0) * there + halo * (1.0 - there)), there);
}
