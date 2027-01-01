#include "modern/light.glsl"
#include "spheres/horizon.glsl"
#include "spheres/orb.glsl"
in vec2 vPart, vAt;
flat in vec4 vDetail;
out vec4 outColour;

void main()
{
    vec2 p = vPart * 1.12;
    float w = max(0.001, fwidth(p.x));
    float seen = cover(1.0 - length(p), w);
    float past = 1.0 - smoothstep(-0.20, 0.20, insideBall(vAt));
    seen *= mix(vDetail.y, 1.0, past);
    if (seen <= 0.001) discard;
    outColour = vec4(orb(p, vDetail.x, w, vDetail.w), 1.0) * seen;
}
