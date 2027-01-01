#include "modern/gold.glsl"
#include "spheres/horizon.glsl"
uniform vec2 uPictureSize;
uniform float uOver;
out vec4 outColour;

void main()
{
    vec2 at = (gl_FragCoord.xy / uPictureSize - 0.5) * vec2(uWidth, -224.0);
    vec4 colour = gold();
    // The camera's depth measures distance from the crest. Raise the visible
    // bottom through it as the ring comes into view, like the beads beside it.
    float room = (0.5 - gl_FragCoord.z) * uOver;
    if (insideBall(at) > max(0.0, room)) discard;
    outColour = colour;
}
