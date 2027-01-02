#include "modern/light.glsl"
#include "modern/star.glsl"
#include "spheres/horizon.glsl"
uniform float uTime;
uniform mediump vec3 uDawn, uBright;
in vec2 vPart, vAt;
flat in vec4 vDetail;
out mediump vec4 outColour;

void main()
{
    float r = length(vPart);
    float w = max(fwidth(r), 0.001);
    float seed = vDetail.w;
    float visible = 1.0 - smoothstep(-1.0, 0.0, insideBall(vAt));
    if (vDetail.x < 0.5) {
        vec3 light = starLight(vPart * 5.0, vDetail.y, uTime, seed, fract(seed * 11.0), fract(seed * 17.0));
        outColour = vec4(light * mix(uDawn, uBright, 0.72) * visible * 1.04, 0.0);
    } else {
        // A little world far off in the haze. The sky shows through its night side, for against a bright sky a dark
        // one looks like a hole. It has a belt and no shine, or it would pass for a ball.
        vec3 n = vec3(vPart.x, -vPart.y, sqrt(max(0.0, 1.0 - r * r)));
        float day = 0.94 * smoothstep(-0.55, 0.45, dot(n, vec3(-0.42, 0.76, 0.50)));
        float north = dot(n, vec3(0.62, 0.66, 0.42)), limb = (1.0 - n.z) * (1.0 - n.z);
        float belt = smoothstep(0.50, 0.62, north) * (1.0 - smoothstep(0.86, 0.96, north));
        belt += 0.35 * smoothstep(0.10, 0.18, north) * (1.0 - smoothstep(0.24, 0.32, north));
        vec3 colour = mix(uDawn, uBright, min(1.0, 0.85 * belt + 1.1 * limb));
        outColour = vec4(colour * day, 0.06 + day) * cover(0.94 - r, w) * visible;
    }
}
