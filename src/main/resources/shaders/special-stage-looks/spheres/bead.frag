#include "modern/light.glsl"
#include "spheres/around.glsl"
#include "spheres/orb.glsl"
in vec2 vPart, vAt;
flat in vec4 vDetail;
flat in vec3 vCentre;
flat in vec4 vStands;
flat in vec3 vSize;
out vec4 outColour;

void main()
{
    vec2 p = vPart * 1.12;
    float w = max(0.001, fwidth(p.x));
    float seen = cover(1.0 - length(p), w);
    float past = 1.0 - smoothstep(-0.20, 0.20, insideBall(vAt));
    seen *= mix(vDetail.y, 1.0, past);
    Ball b;
    b.up = vStands.xyz;
    b.tall = vStands.w;
    b.radius = vSize.x;
    b.lift = vSize.z;
    b.back = -normalize(vCentre);
    b.right = normalize(vec3(1.0, 0.0, 0.0) - b.back * b.back.x);
    b.top = cross(b.right, b.back);
    vec3 c = orb(b, p, vDetail.x, w, vSize.y);
    if (seen <= 0.001) discard;
    outColour = vec4(c, 1.0) * seen;
}
