// Stage 5's city. The disc's dots say what stands where: walls in blue or green light, windows, lamps, and the dark between.
#include "modern/light.glsl"
#include "modern/noise.glsl"
#include "cd/plate.glsl"
#include "cd/built.glsl"

// Below the horizon all is dark.
vec4 dot_(ivec2 c) { return c.y > 127 ? vec4(float(GAP) / 255.0, 0.0, 0.0, 33.0 / 255.0) : texelFetch(uMap, ivec2(c.x & 511, max(c.y, 0)), 0); }

// Blue light falls on some walls, and green light on the others.
vec3 wall(int family, float s)
{
    vec3 c;
    if (family == GAP) return vec3(0.0025, 0.004, 0.011);
    if (family == OTHER) {
        c = mix(vec3(0.004, 0.022, 0.008), vec3(0.010, 0.050, 0.013), clamp(s + 1.0, 0.0, 1.0));
        c = mix(c, vec3(0.034, 0.145, 0.018), clamp(s, 0.0, 1.0));
        c = mix(c, vec3(0.100, 0.380, 0.022), clamp(s - 1.0, 0.0, 1.0));
        c = mix(c, vec3(0.340, 0.680, 0.045), clamp(s - 2.0, 0.0, 1.0));
        c = mix(c, vec3(0.980, 0.900, 0.200), clamp(s - 3.0, 0.0, 1.0));
        return mix(c, vec3(1.0, 1.0, 0.9), clamp(s - 4.0, 0.0, 1.0));
    }
    c = mix(vec3(0.004, 0.007, 0.022), vec3(0.008, 0.014, 0.062), clamp(s + 1.0, 0.0, 1.0));
    c = mix(c, vec3(0.014, 0.034, 0.205), clamp(s, 0.0, 1.0));
    c = mix(c, vec3(0.020, 0.090, 0.500), clamp(s - 1.0, 0.0, 1.0));
    c = mix(c, vec3(0.032, 0.190, 0.820), clamp(s - 2.0, 0.0, 1.0));
    c = mix(c, vec3(0.090, 0.520, 0.980), clamp(s - 3.0, 0.0, 1.0));
    return mix(c, vec3(0.95, 1.0, 1.0), clamp(s - 4.0, 0.0, 1.0));
}

vec3 stuff(vec3 c, vec2 at, vec4 to, int number)
{
    c *= box(to);
    c *= 0.80 + 0.40 * cloud(at * vec2(0.5, 0.12), 256.0, 5 * once(), 0.6);
    // Floors, and the joints of its slabs.
    return to.x + to.y > 5.0 ? c * (1.0 - 0.16 * (1.0 - smoothstep(0.02, 0.14, fract(at.y))) - 0.10 * (1.0 - smoothstep(0.02, 0.14, mod(at.x, 4.0)))) : c;
}

vec3 shining(int n, float s, ivec2 cell, vec2 in_)
{
    vec3 c = n == 35 ? vec3(1.0, 0.80, 0.26) : n == 34 ? vec3(1.0, 0.97, 0.86) : n == 36 ? vec3(0.55, 0.85, 0.14) : wall(n < 40 ? OTHER : WALL, s);
    return c * (0.65 + 0.35 * hash(vec2(cell))) * (1.1 - 0.5 * in_.y);
}

void main()
{
    vec4 c = built(here());
    outColour = vec4(sqrt(c.rgb), c.a);
}
