// A tube of yellow light, white hot along its middle, with a domed metal cap at each end.
#include "halfpipe/scene.glsl"
in vec3 vNormal;
in vec3 vAlong;
in vec3 vAt;
in vec3 vPart;   // place along the track, thickness, and how much it faces an end: over 1 or over 0 on a cap
out vec4 outColour;

void main()
{
    vec3 view = normalize(vAt), n = normalize(vNormal), along = normalize(vAlong);
    // Measured across the tube, for one mostly looks along it.
    float facing = clamp(-dot(n, normalize(view - along * dot(view, along))), 0.0, 1.0), cap = max(cover(vPart.y - 1.01, max(fwidth(vPart.y), 0.0001)), step(0.01, abs(vPart.z)));
    vec3 yellow = lin(uYellow);
    vec3 tube = mix(yellow * vec3(1.0, 0.42, 0.06), yellow * vec3(1.0, 0.94, 1.0), smoothstep(0.05, 0.62, facing));
    tube = mix(tube, vec3(1.0, 1.0, 0.72), 0.80 * smoothstep(0.70, 1.0, facing));
    vec3 colour = mix(tube, metal(reflect(view, n), metalTint(), lin(uPipe0)) * 0.85, cap);
    outColour = onTrack(colour, 0.50 * (1.0 - cap), vPart.x);
}
