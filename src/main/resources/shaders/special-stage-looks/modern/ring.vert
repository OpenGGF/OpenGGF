#include "modern/round.glsl"
layout(location = 0) in vec3 aPoint;   // on a ring of radius 1 that faces z
layout(location = 1) in vec3 aNormal;
layout(location = 2) in vec4 aPlace;   // middle from the eye, radius
layout(location = 3) in vec3 aTurn;    // about its upright axis, then tipped, in radians; how near its depth is pulled, 1 for not at all
uniform float uInset;  // draw the wire inside an outline, zero for a bare ring
out vec3 vNormal;
out vec3 vAt;

// Every ring stands upright on the screen, whatever the pipe does, so that its round is always seen.
vec3 stood(vec3 v)
{
    float c = cos(aTurn.x), s = sin(aTurn.x), d = cos(aTurn.y), e = sin(aTurn.y);
    v = vec3(v.x * c + v.z * s, v.y, v.z * c - v.x * s);
    v = vec3(v.x, v.y * d - v.z * e, v.y * e + v.z * d);
    return uRight * v.x + uUp * v.y - uForward * v.z;
}

void main()
{
    vNormal = stood(aNormal);
    vec3 off = stood(aPoint - uInset * aNormal) * aPlace.w;
    vAt = roundAt(off, aPlace.xyz);
    gl_Position = roundPlace(off, aPlace.xyz);
    vec4 pulled = uViewProjection * vec4(vAt * aTurn.z, 1.0);
    gl_Position.z = pulled.z / pulled.w * gl_Position.w;
}
