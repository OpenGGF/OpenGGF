// Stage 2's banks of cloud. Their outlines are the disc's, and so are the places where a nearer bank stands before a farther one.
#include "modern/light.glsl"
#include "modern/noise.glsl"
#include "cd/plate.glsl"
uniform highp sampler2D uBanks;    // how high each bank stands, far to near, 512 columns
uniform int uBank;

vec2 top(float x)
{
    float i = floor(x - 0.5), f = x - 0.5 - i;
    return mix(texelFetch(uBanks, ivec2(int(i) & 511, uBank), 0).rg, texelFetch(uBanks, ivec2(int(i) + 1 & 511, uBank), 0).rg, f);
}

#include "modern/cumulus.glsl"

void main()
{
    vec2 at = here();
    at.y = 128.0 - at.y;
    vec4 c = cumulus(at, 512.0, vec3(0.86, 0.77, 0.58), vec3(0.24, 0.40, 0.84), vec3(0.18, 0.32, 0.72));
    outColour = vec4(sqrt(min(c.rgb, 1.0)), c.a);
}
