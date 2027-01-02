// Stage 7's rocks and bushes, which stand before the light at the horizon.
#include "modern/light.glsl"
#include "modern/noise.glsl"
#include "modern/billows.glsl"
#include "cd/plate.glsl"
#include "cd/kinds.glsl"
uniform sampler2D uMap;

vec4 dot_(ivec2 c) { return texelFetch(uMap, ivec2(c.x & 511, clamp(c.y, 208, 255)), 0); }

float extra(vec2 at) { return 0.0; }

#include "cd/ground.glsl"

void main()
{
    vec3 c;
    float haze, there = ground(here(), c, haze);
    // The stone is redder here, and its shade deeper.
    c *= c.r > c.g ? vec3(1.12, 0.84, 0.42) : vec3(1.15, 1.15, 0.7);
    outColour = vec4(sqrt(min(c, 1.0) * there), there);
}
