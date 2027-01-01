#include "modern/light.glsl"
#include "modern/star.glsl"
#include "spheres/horizon.glsl"
uniform float uTime;
uniform vec3 uDawn, uBright;
in vec2 vPart, vAt;
flat in vec4 vDetail;
out vec4 outColour;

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
        vec3 n = vec3(vPart.x, -vPart.y, sqrt(max(0.0, 1.0 - r * r)));
        float key = dot(n, normalize(vec3(-0.75, 0.65, 0.18)));
        float edge = pow(1.0 - n.z, 2.0);
        vec3 colour = mix(vec3(0.026, 0.036, 0.11), uDawn, smoothstep(-0.32, 0.66, key));
        colour = mix(colour, uBright, (0.6 * edge + 0.16) * smoothstep(0.05, 0.8, key));
        outColour = vec4(colour * 0.82, 1.0) * cover(0.94 - r, w) * visible;
    }
}
