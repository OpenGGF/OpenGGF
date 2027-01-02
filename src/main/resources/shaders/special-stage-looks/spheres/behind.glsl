#include "spheres/horizon.glsl"

// The depth of a solid ring or stone measures its distance from the crest.
// Reveal its lower edge through the horizon as it rolls into view.
uniform vec2 uPictureSize;
uniform float uOver;
bool behindCrest()
{
    vec2 at = (gl_FragCoord.xy / uPictureSize - 0.5) * vec2(uWidth, -224.0);
    float room = (0.5 - gl_FragCoord.z) * uOver;
    return insideBall(at) > max(0.0, room);
}
