#include "halfpipe/track.glsl"
layout(location = 0) in vec2 aCorner;  // -1..1
layout(location = 1) in vec4 aPlace;   // degrees, half width in degrees, s, half length in pictures
layout(location = 2) in vec4 aLook;    // colour, strength
layout(location = 3) in vec2 aKind;    // 0 a shadow, 1 a ripple, 2 a pool of light; age 0..1
out vec2 vDisc;
flat out vec4 vLook;
flat out vec2 vKind;

void main()
{
    vDisc = aCorner;
    vLook = aLook;
    vKind = aKind;
    float a = radians(clamp(aPlace.x + aCorner.x * aPlace.y, -92.0, 92.0));
    vec3 at = trackPoint(vec2(sin(a), -cos(a)) * 0.994, aPlace.z + aCorner.y * aPlace.w);
    // Its depth is that of a point a little nearer, so that the pipe's curve never cuts through it.
    vec4 lifted = uViewProjection * vec4(at * 0.97, 1.0);
    gl_Position = uViewProjection * vec4(at, 1.0);
    gl_Position.z = lifted.z / lifted.w * gl_Position.w;
}
