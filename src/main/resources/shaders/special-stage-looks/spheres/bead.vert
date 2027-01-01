// A ball on the ground, or its shadow. Finds where it stands from the middle of its drawing.
#include "modern/light.glsl"
#include "spheres/horizon.glsl"
#include "spheres/ball.glsl"
layout(location = 0) in vec4 aPlace;   // x, y, half-width, half-height, in game pixels from the middle of the stage
layout(location = 1) in vec4 aDetail;  // type, amount visible, depth, the ball's radius
uniform vec2 uScale;
uniform vec2 uShell;                   // radius to the centres, depth range either side of the crest
uniform vec2 uClear;                   // horizontal stretch and rise after the last blue ball
out vec2 vPart, vAt;
flat out vec4 vDetail;
flat out vec3 vCentre;                 // from the camera: right, up, ahead
flat out vec4 vStands;                 // the ground's normal there, and the centre's height above the planet's middle
flat out vec3 vSize;                   // its radius in the world, how far the mark on it has turned, and how high it floats
flat out float vStays;                 // how much is left of its glow and its shadow while it leaves the picture
flat out vec4 vGlow;                   // the colour a crystal lights its surroundings in, and how much of it is over the crest
flat out float vRed;                   // 1 for a red crystal, 0 for a blue one

void main()
{
    vPart = vec2(float(gl_VertexID & 1), float((gl_VertexID >> 1) & 1)) * 2.0 - 1.0;
    vAt = aPlace.xy + aPlace.zw * vPart;
    vDetail = aDetail;
    gl_Position = vec4(vAt * uScale, aDetail.z / uShell.y, 1.0);

    // Where it stood, and from there where it is now.
    float r = aDetail.w;
    vec2 stood = vec2(aPlace.x / uClear.x, aPlace.y + uClear.y) / uEye.z, seen = aPlace.xy / uEye.z;
    vec2 yz = vec2(1.0 + stood.y, 1.0 - stood.y) * sqrt(0.5);
    float facing = uRadius.x - aDetail.z;
    float depth = max(64.0, (dot(uEye.xy, uEye.xy) - uShell.x * facing) / dot(yz, uEye.xy));
    vec3 eye = vec3(0.0, uEye.x, -uEye.y);
    vStands.xyz = normalize(depth * vec3(stood.x, -yz.x, yz.y) + eye);
    vCentre = depth * vec3(seen.x, vec2(-1.0 - seen.y, 1.0 - seen.y) * sqrt(0.5));
    vStands.w = max(uShell.x, dot(vCentre + eye, vStands.xyz));

    // S3kLookHost drops a ball when its middle is 17 pixels outside. Nothing of it may reach inside by then.
    vec2 outside = abs(aPlace.xy) - vec2(0.5 * uWidth, 112.0);
    vStays = clamp(1.0 - max(outside.x, outside.y) / 17.0, 0.0, 1.0);
    // The glow sets beyond the crest together with the top of the ball.
    Turning whole = turning(aDetail.x, 1.0);
    vRed = whole.red;
    vGlow = vec4(glowOf(whole), max(aDetail.y, clamp(-insideBall(aPlace.xy - vec2(0.0, aDetail.w)) / max(aDetail.w, 0.001), 0.0, 1.0)));

    // In the sixteen drawings of Map_SStageSphere (sonic3k.asm:13466-13467) the star's centre descends from about
    // a pixel above the middle to 6.7 below, and faster over the last six radii. Turn the mark without steps.
    float near = max(0.0, min(16.0, r) - 10.0);
    vSize = vec3(r * depth / uEye.z, 0.05 * (min(16.0, r) - 11.0) + 0.0085 * near * near, vStands.w - uShell.x);
}
