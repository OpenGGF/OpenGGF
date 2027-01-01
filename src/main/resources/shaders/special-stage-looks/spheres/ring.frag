#include "modern/gold.glsl"
#include "spheres/horizon.glsl"
uniform float uInset;
out vec4 outColour;

void main()
{
    if (uInset == 0.0) {
        // The strip winds inward. Keep only the back of the larger wire.
        if (!gl_FrontFacing) discard;
        outColour = vec4(0.22, 0.076, 0.012, 0.0);
    } else {
        outColour = gold();
    }
    if (behindCrest()) discard;
}
