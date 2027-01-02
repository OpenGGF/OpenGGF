// Black lacquer with a blue belly, white steel spikes, and a red eye that watches the player.
#include "halfpipe/scene.glsl"
in vec3 vNormal;
in vec3 vEye;
in vec3 vOwn;
flat in float vSpike;
out vec4 outColour; // alpha is how much it glows

void main()
{
    vec3 n = normalize(vNormal), v = normalize(vEye), r = reflect(-v, n);
    if (dot(n, v) < 0.0) n = -n;
    float edge = max(1.0 - dot(n, v), 0.0), w = fwidth(vOwn.x) + fwidth(vOwn.y) + 1e-4, glow = 0.0;
    vec3 c;
    if (vSpike > 0.5) {
        c = mix(vec3(0.24, 0.36, 0.62), vec3(1.0), smoothstep(-0.35, 0.55, n.y + 0.35 * n.z - 0.25 * n.x));
    } else {
        float beat = 0.86 + 0.14 * sin(uTime * 5.0);
        c = mix(vec3(0.012, 0.014, 0.034), vec3(0.05, 0.08, 0.20), smoothstep(-0.2, 0.9, r.y));
        c = mix(c, vec3(0.05, 0.17, 0.80), smoothstep(0.28, 0.85, -n.y) * 0.85);
        c += (vec3(0.38, 0.51, 0.94) * 0.55 + uPipe0 * 0.20) * pow(edge, 2.6);
        vec2 g = (n.xy - vec2(-0.12, 0.60)) * vec2(1.5, 2.6);
        c += vec3(0.92, 0.97, 1.0) * (1.0 - smoothstep(0.25, 1.0, dot(g, g) * 5.0)) * 0.88;
        // The eye, and a flash that runs out to either side.
        float front = step(0.0, vOwn.z), eye = length(vOwn.xy) / 0.245, out_ = abs(vOwn.x) - 0.33;
        float flash = cover(min(out_, 0.37 - out_), w) * cover(0.13 * (1.0 - out_ / 0.37) - abs(vOwn.y), w);
        c = mix(c, vec3(1.0, 0.045, 0.075) * (0.88 + 0.12 * beat), flash * front);
        c = mix(c, vec3(0.006, 0.008, 0.02), cover(1.24 - eye, w / 0.245) * front * 0.85);
        vec2 look = vOwn.xy / 0.245 - vec2(-0.10, 0.24);
        vec3 iris = mix(vec3(0.62, 0.002, 0.024), vec3(1.0, 0.075, 0.035), (1.0 - smoothstep(0.25, 1.0, length(vOwn.xy / 0.245 + vec2(0.0, 0.25)) * 0.9)) * beat);
        iris += vec3(0.46, 0.17, 0.035) * exp(-sq((eye - 0.78) * 7.0));
        iris = mix(vec3(1.0, 0.95, 0.90), iris, smoothstep(0.10, 0.40, length(look)));
        float seen = cover(1.0 - eye, w / 0.245) * front;
        c = mix(c, iris, seen);
        glow = max(seen * 0.62, flash * front * 0.42) * beat;
    }
    outColour = vec4(min(c, 1.0), glow);
}
