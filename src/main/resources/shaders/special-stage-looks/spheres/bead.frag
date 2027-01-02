#include "modern/light.glsl"
#include "spheres/around.glsl"
#include "spheres/orb.glsl"
in vec2 vPart, vAt;
flat in vec4 vDetail;
flat in vec3 vCentre;
flat in vec4 vStands;
flat in vec3 vSize;
flat in float vStays;
out vec4 outColour;

void main()
{
    bool glows = vDetail.x < 3.0;
    vec2 p = vPart * (glows ? 2.8 : 1.12);
    float r = length(p), w = max(0.001, fwidth(p.x)), covered = cover(1.0 - r, w);
    vec4 c = vec4(0.0);
    // A few pixels more than we need, because orb() compares neighbours.
    if (r < 1.0 + 3.0 * w) {
        Ball b;
        b.up = vStands.xyz;
        b.tall = vStands.w;
        b.radius = vSize.x;
        b.lift = vSize.z;
        b.back = -normalize(vCentre);
        b.right = normalize(vec3(1.0, 0.0, 0.0) - b.back * b.back.x);
        b.top = cross(b.right, b.back);
        c = vec4(orb(b, p, vDetail.x, w, vSize.y), 1.0) * covered;
    }
    if (glows) {
        // The air around a crystal. It hides a little of what is behind, or on a pale floor the glow would be white.
        // Beyond the crest it sets together with the top of the ball.
        float near = clamp((2.8 - r) / 1.8, 0.0, 1.0);
        float top = clamp(-insideBall(vAt - (p + vec2(0.0, 1.0)) * vDetail.w) / vDetail.w, 0.0, 1.0);
        c += (1.0 - covered) * near * near * near * max(vDetail.y, top) * vStays * vec4(0.45 * glowOf(turning(vDetail.x, r)), 0.20);
    }
    float past = 1.0 - smoothstep(-0.20, 0.20, insideBall(vAt));
    c *= mix(vDetail.y, 1.0, past);
    if (c.a <= 0.001) discard;
    outColour = c;
}
