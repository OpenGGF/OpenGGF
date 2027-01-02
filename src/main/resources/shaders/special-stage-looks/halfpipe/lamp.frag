// A ball of amber glass with a burning crystal in it, threaded on the rod of an arch between two metal cups. Painted on a
// disc that faces the camera.
#include "halfpipe/scene.glsl"
#include "spheres/ball.glsl"
#include "modern/crystal.glsl"
uniform float uHalo;
in vec2 vDisc;
flat in float vAlong;
flat in vec3 vIn, vOut;
flat in vec3 vRight, vTop, vBack;
flat in vec3 vGround, vLamp, vSecond;
out vec4 outColour;

void main()
{
    float r = length(vDisc), w = fwidth(vDisc.x);
    vec3 warm = lin(uStripe0), deep = warm * warm;
    float glow = (1.0 - smoothstep(uEnd - 8.0, uEnd, vAlong)) * (1.0 - 0.75 * smoothstep(3.0, 14.0, vAlong - uNow));
    float flare = uWave.y * exp(-sq((vAlong - uWave.x) / 1.4));
    if (uHalo > 0.5) {
        outColour = vec4(sqrt(warm) * exp(-max(r - 0.95, 0.0) * 3.0) * (0.17 + 0.45 * flare) * (1.0 - smoothstep(1.6, 2.8, r)) * glow, 0.0);
        return;
    }
    vec3 m = vec3(vDisc * min(1.0, 0.995 / max(r, 0.01)), 0.0);
    m.z = sqrt(1.0 - dot(m, m));
    r = min(r, 0.995);

    // Light, glow and heat. From afar it is one glowing bead.
    float small = smoothstep(0.045, 0.10, w);
    vec2 found = small < 1.0 ? inside(m.xy, vRight, vTop, vBack, Lights(vGround, vLamp, vSecond), w) : vec2(0.0);
    float heart = pow(found.y, 1.0 - 0.6 * min(flare, 1.0)) * (0.55 + 0.45 * found.x);
    vec3 within = mix(vec3(found.x, heart, heart * heart * heart), vec3(0.55, 0.45 - 0.3 * r, 0.50 * exp(-5.0 * r * r)), small);

    vec3 n = vec3(m.x, vec2(m.y + m.z, m.y - m.z) * sqrt(0.5));
    float q = min(brightness(within.x, dot(n, LAMP), r), 1.02);
    vec3 colour = mix(0.15 * deep * deep, 0.52 * deep, smoothstep(0.00, 0.32, q));
    colour = mix(colour, warm * 0.92, smoothstep(0.20, 0.60, q));
    colour = mix(colour, mix(warm, vec3(1.0, 1.0, 0.45), 0.6), smoothstep(0.74, 1.02, q));
    // Green is bright by itself, and too much of it would hide the crystal's faces.
    colour += deep * (1.0 - 0.45 * deep.g) * (1.2 * within.y + 0.06 * exp(-2.0 * r * r)) * (1.0 + flare);
    colour += mix(warm, vec3(1.0), 0.35) * 0.9 * within.z * (1.0 + flare);

    vec3 mirror = reflect(vec3(0.0, 0.0, -1.0), m), tint = metalTint();
    vec3 around = mix(lin(uPipe0) * 0.8, skyGloss(mirror) + 0.08, smoothstep(-0.05, 0.05, mirror.y));
    colour = glazed(colour, warm, m, n, vec3(mirror.x, vec2(mirror.y + mirror.z, mirror.y - mirror.z) * sqrt(0.5)), around);

    // The cups: where the rod goes in and where it comes out.
    float seam = max(dot(m, vIn), dot(m, vOut)) - 0.84, soft = max(fwidth(seam), 0.001), cup = cover(seam, soft);
    colour *= 1.0 - 0.60 * exp(-max(-seam, 0.0) * 14.0);
    vec3 brass = metal(mirror, tint, warm) * 0.75;
    brass = mix(brass, metal(normalize(mirror + vec3(0.0, 0.35, 0.0)), tint, warm) * 1.1, cup - cover(seam - 0.05, soft));
    brass *= 1.0 - 0.5 * exp(-sq((seam - 0.055) / max(0.010, soft)));
    brass *= 1.0 - 0.35 * smoothstep(0.86, 1.0, r);
    colour = mix(colour, brass, cup);

    // They go on burning where the track itself has sunk into the dark.
    float seen = 1.0 - smoothstep(uEnd - 6.0, uEnd, vAlong);
    colour = shown(colour * mix(1.0, 0.55, smoothstep(8.0, 26.0, vAlong - uNow)));
    outColour = uLast > 0.5 ? vec4(colour * seen, seen) : vec4(colour, glow * (1.0 - cup) * (0.08 + 0.42 * within.y));
}
