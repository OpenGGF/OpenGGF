#include "modern/stone.glsl"
#include "spheres/horizon.glsl"
out vec4 outColour;

void main()
{
    outColour = stone();
    if (behindCrest()) discard;
}
