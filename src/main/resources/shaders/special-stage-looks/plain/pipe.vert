#include "common/track.glsl"
layout(location = 0) in vec2 aPlace; // pictures past uBase, or 1000 for the wall at the end, and degrees around the pipe
uniform float uBase, uEnd;
out vec2 vPlace;
out vec3 vAt;
out vec2 vWall; // height on the end wall, and 1 there

void main()
{
    float a = radians(aPlace.y);
    vPlace = vec2(min(aPlace.x, uEnd), aPlace.y);
    vWall = vec2(-cos(a), aPlace.x > 999.0 ? 1.0 : 0.0);
    vAt = trackPoint(vec2(sin(a), -cos(a)), uBase + vPlace.x);
    gl_Position = uViewProjection * vec4(vAt, 1.0);
}
