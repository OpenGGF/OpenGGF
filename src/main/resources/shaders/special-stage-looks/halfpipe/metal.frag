// Polished fittings: the arches' rods and what holds the rails.
#include "halfpipe/scene.glsl"
in vec3 vNormal;
in vec3 vAt;
in vec2 vLight;
out vec4 outColour;

void main()
{
    vec3 view = normalize(vAt), n = normalize(vNormal);
    float edge = 1.0 - clamp(-dot(n, view), 0.0, 1.0);
    vec3 colour = metal(reflect(view, n), metalTint(), lin(uPipe0)) * (0.55 + 0.35 * vLight.y);
    colour *= 1.0 - 0.45 * edge * edge;
    outColour = onTrack(colour, 0.0, vLight.x);
}
