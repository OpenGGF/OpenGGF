#include "modern/round.glsl"
layout(location = 0) in vec4 aPoint;   // place on the shell or a spike, 1 for a spike
layout(location = 1) in vec3 aNormal;
layout(location = 2) in vec4 aPlace;   // middle from the eye, radius
layout(location = 3) in vec4 aUp;      // which way it stands, how far it rocks
out vec3 vNormal;                      // to the right, up and towards the camera, as it stands there
out vec3 vEye;
out vec3 vOwn;
flat out float vSpike;

void main()
{
    // It faces the camera, upright on the pipe.
    vec3 z = -uForward, up = normalize(aUp.xyz - z * dot(aUp.xyz, z)), side = cross(up, z);
    float c = cos(aUp.w), s = sin(aUp.w);
    vec3 x = side * c + up * s, y = up * c - side * s;
    vec3 off = (x * aPoint.x + y * aPoint.y + z * aPoint.z) * aPlace.w, at = roundAt(off, aPlace.xyz);
    vNormal = aNormal;
    vEye = -vec3(dot(at, x), dot(at, y), dot(at, z));
    vOwn = aPoint.xyz;
    vSpike = aPoint.w;
    gl_Position = roundPlace(off, aPlace.xyz);
}
