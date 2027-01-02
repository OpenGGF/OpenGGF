// Stage 2's banded giant. The disc's seven browns and yellows are steps on one scale, from its dark belts to its white storms.
#include "modern/light.glsl"
#include "modern/noise.glsl"
#include "modern/planet.glsl"
#include "cd/plate.glsl"
uniform vec3 uBall;        // its middle and its radius

vec3 gas(float level)
{
    vec3 c = mix(vec3(0.180, 0.100, 0.035), vec3(0.370, 0.160, 0.055), smoothstep(0.0, 1.3, level));
    c = mix(c, vec3(0.490, 0.260, 0.140), smoothstep(0.8, 2.2, level));
    c = mix(c, vec3(0.680, 0.410, 0.240), smoothstep(1.8, 3.2, level));
    c = mix(c, vec3(0.850, 0.650, 0.400), smoothstep(2.8, 4.2, level));
    c = mix(c, vec3(0.920, 0.830, 0.600), smoothstep(3.8, 5.2, level));
    return mix(c, vec3(0.960, 0.920, 0.840), smoothstep(4.8, 6.1, level));
}

// Which way the gas turns: round the hills and hollows of a noise, so that it curls and never piles up.
vec2 curl(vec2 p)
{
    const float E = 0.07;
    float o = cloud(p, 1024.0, 3, 0.5);
    return vec2(cloud(p + vec2(0.0, E), 1024.0, 3, 0.5) - o, o - cloud(p + vec2(E, 0.0), 1024.0, 3, 0.5)) / E;
}

float step_(int n) { return n == 33 ? 6.0 : n < 45 ? float(n - 39) : float(46 - n); }

void main()
{
    vec2 q = (here() - uBall.xy) / uBall.z;
    float z = sqrt(max(1.0 - dot(q, q), 0.0));
    // Its belts stand upright. Storms curl their borders, and threads run along.
    vec2 on = vec2(asin(clamp(q.x, -1.0, 1.0)), atan(q.y, z + 0.05)) * uBall.z, turned = on;
    for (int i = 0; i < 4 * once(); i++) turned += curl(turned / vec2(5.0, 9.0) + 3.7) * vec2(0.26, 0.60);
    for (int i = 0; i < 4 * once(); i++) turned += curl(turned / vec2(1.7, 2.8) + 61.3) * vec2(0.13, 0.22);
    vec2 dots = uBall.xy + q * uBall.z + (turned - on) * (0.3 + 0.7 * z) - 0.5;
    float level = 0.0, all = 0.0;
    ivec2 corner = ivec2(floor(dots)) - 2;
    for (int k = 0; k < 36 * once(); k++) {
        ivec2 p = corner + ivec2(k % 6, k / 6);
        int n = number(ivec2(p.x, min(p.y, 127) + 128));
        vec2 off = (vec2(p) - dots) * vec2(0.75, 0.50);
        if (n != 33 && (n < 41 || n > 46)) continue;
        float weight = exp(-dot(off, off));
        level += step_(n) * weight;
        all += weight;
    }
    level = all > 0.001 ? level / all : 0.5;
    level += (cloud(vec2(turned.x * 0.7, turned.y * 0.06) + 31.0, 1024.0, 5, 0.65) - 0.5) * 2.0 * smoothstep(-0.5, 1.5, level);
    Sunlight sun = Sunlight(normalize(vec3(-0.36, 0.40, 0.84)), vec2(-0.35, 0.70), vec3(0.14, 0.20, 0.36), vec3(0.20, 0.34, 0.75), 1.2 / uBall.z);
    vec4 ball = planet(q, gas(level) * (0.50 + 0.55 * sqrt(z)), sun, uTexel / uBall.z);
    outColour = vec4(sqrt(min(ball.rgb, 1.0)), ball.a);
}
