// Stage 2's banks of cloud. Their outlines are the disc's, and so are the places where a nearer bank stands before a farther one.
#include "modern/light.glsl"
#include "modern/noise.glsl"
#include "cd/plate.glsl"
uniform highp sampler2D uHeads;    // for every 8 columns of each bank, far to near, the large heads around them
uniform int uBank;

vec4 head(int i) { return i > 39 ? vec4(0.0) : texelFetch(uHeads, ivec2(i, (uBank * 64 + (int(here().x) & 511) / 8) % textureSize(uHeads, 0).y), 0); }

#include "modern/billows.glsl"
#include "modern/cumulus.glsl"

void main()
{
    vec2 at = here();
    at.y = 128.0 - at.y;
    vec3 rim = uBank == 0 ? vec3(0.72, 0.90, 1.0) : uBank == 1 ? vec3(0.95, 0.98, 1.0) : vec3(1.0, 0.99, 0.96);
    vec3 body = uBank == 0 ? vec3(0.36, 0.56, 0.97) : uBank == 1 ? vec3(0.46, 0.64, 0.95) : vec3(0.55, 0.70, 0.93);
    vec3 deep = uBank == 0 ? vec3(0.13, 0.26, 0.88) : uBank == 1 ? vec3(0.17, 0.31, 0.87) : vec3(0.24, 0.40, 0.86);
    vec4 c = cumulus(at, rim, body, deep);
    outColour = vec4(sqrt(min(c.rgb, 1.0)), c.a);
}
