#include "halfpipe/scene.glsl"
layout(location = 0) in vec3 aPlace;   // out to the side, up and along the track, in pipe radii
layout(location = 1) in vec3 aNormal;
layout(location = 2) in vec2 aWhere;   // side, s
out vec3 vNormal;
out vec3 vAt;
out vec2 vLight;                       // s, lamplight

void main()
{
    vec3 p, r, u, f;
    trackPose(aWhere.y, p, r, u, f);
    r *= aWhere.x;
    vAt = p + r * aPlace.x + u * aPlace.y + f * aPlace.z;
    vNormal = r * aNormal.x + u * aNormal.y + f * aNormal.z;
    vLight = vec2(aWhere.y, lamplight(aWhere.y));
    gl_Position = uViewProjection * vec4(vAt, 1.0);
}
