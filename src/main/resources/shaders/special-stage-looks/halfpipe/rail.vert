#include "halfpipe/scene.glsl"
layout(location = 0) in vec3 aPlace;  // which end 0..1, pictures from there, around 0..1
layout(location = 1) in vec2 aShape;  // thickness, and the end it faces
layout(location = 2) in vec3 aRail;   // side, and where the rail starts and ends
out vec3 vNormal;
out vec3 vAlong;
out vec3 vAt;
out vec3 vPart;

// As in Shapes: the middle of a rail, and half its width and height.
const vec2 MIDDLE = vec2(0.920, 0.058), SIZE = vec2(0.034, 0.040);

void main()
{
    float a = aPlace.z * 2.0 * PI, s = mix(aRail.y, aRail.z, aPlace.x) + aPlace.y;
    vec2 n = vec2(cos(a), sin(a)), across = vec2(aRail.x * MIDDLE.x, MIDDLE.y) + n * SIZE * aShape.x;
    vec3 p, r, u, f;
    trackPose(s, p, r, u, f);
    vAt = p + r * across.x + u * across.y;
    vNormal = normalize(r * n.x / SIZE.x + u * n.y / SIZE.y) * sqrt(max(1.0 - aShape.y * aShape.y, 0.0)) + f * aShape.y;
    vAlong = f;
    vPart = vec3(s, aShape);
    gl_Position = uViewProjection * vec4(vAt, 1.0);
}
