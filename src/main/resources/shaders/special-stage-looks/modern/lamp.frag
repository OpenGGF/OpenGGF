// An amber glass lamp lit from within, in a metal cap, painted on a disc that faces the camera.
#include "modern/scene.glsl"
uniform float uHalo;
in vec2 vDisc;
flat in float vAlong;
flat in vec2 vUp;
out vec4 outColour;

void main()
{
    float r = length(vDisc);
    vec3 warm = lin(uStripe0);
    float glow = (1.0 - smoothstep(uEnd - 8.0, uEnd, vAlong)) * (1.0 - 0.75 * smoothstep(3.0, 14.0, vAlong - uNow));
    float flare = uWave.y * exp(-sq((vAlong - uWave.x) / 1.4));
    if (uHalo > 0.5) {
        outColour = vec4(sqrt(warm) * exp(-max(r - 0.95, 0.0) * 3.0) * (0.17 + 0.45 * flare) * (1.0 - smoothstep(1.6, 2.8, r)) * glow, 0.0);
        return;
    }
    float w = fwidth(r), z = sqrt(max(1.0 - r * r, 0.0));
    vec3 n = vec3(dot(vDisc, vec2(vUp.y, -vUp.x)), dot(vDisc, vUp), z);
    // The glass is deep in colour at its edge. In its middle burns the light, a little away from the cap.
    vec2 from = n.xy + vec2(0.0, 0.22);
    float heat = exp(-dot(from, from) * 3.4);
    vec3 glass = mix(warm * 0.40, warm, smoothstep(0.0, 0.70, z));
    glass = mix(glass, mix(warm, vec3(1.0, 0.95, 0.70), 0.82), 0.95 * smoothstep(0.30, 1.0, heat));
    // Light gathers again low on the far side of the glass.
    glass += mix(warm, vec3(1.0), 0.35) * smoothstep(0.70, 0.86, r) * (1.0 - smoothstep(0.88, 0.97, r)) * smoothstep(0.1, 0.9, -n.y) * 0.45;
    glass += (warm + 0.35) * flare * 0.9;
    // The cap: a dome that ends in a polished band where it takes the glass.
    float seam = n.y - 0.22 + 0.15 * n.x * n.x - 0.09 * z, cap = cover(seam, w), band = cover(seam, w) - cover(seam - 0.13, w);
    vec3 tint = metalTint(), mirror = reflect(vec3(0.0, 0.0, -1.0), n);
    vec3 dome = metal(mirror, tint, warm) * 0.62;
    dome = mix(dome, metal(normalize(mirror + vec3(0.0, 0.35, 0.0)), tint, warm), band);
    dome *= 1.0 - 0.55 * exp(-sq((seam - 0.145) / max(0.018, w)));
    glass *= 1.0 - 0.70 * exp(-max(-seam, 0.0) * 11.0);
    vec3 colour = mix(glass, dome, cap);
    vec2 spot = vDisc - vec2(-0.40, 0.46);
    colour += exp(-dot(spot, spot) * 42.0) * 0.55;
    colour *= 1.0 - 0.35 * smoothstep(0.86, 1.0, r);
    // They go on burning where the track itself has sunk into the dark.
    float seen = 1.0 - smoothstep(uEnd - 6.0, uEnd, vAlong);
    colour = shown(colour * mix(1.0, 0.55, smoothstep(8.0, 26.0, vAlong - uNow)));
    outColour = uLast > 0.5 ? vec4(colour * seen, seen) : vec4(colour, glow * (1.0 - cap) * (0.08 + 0.42 * heat));
}
