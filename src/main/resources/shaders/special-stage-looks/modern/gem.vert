#include "modern/round.glsl"
layout(location = 0) in vec3 aPoint;
layout(location = 1) in vec3 aNormal;
layout(location = 2) in vec3 aEdge;    // 0 on each cut edge of the facet
uniform vec4 uGemPlace;    // middle from the eye, radius
uniform vec3 uGemRight, uGemUp, uGemFront;
out vec3 vPoint;
out vec3 vAt;
out vec3 vEdge;
flat out vec3 vNormal;

void main()
{
    vPoint = aPoint;
    vNormal = aNormal;
    vEdge = aEdge;
    vec3 off = (uGemRight * aPoint.x + uGemUp * aPoint.y + uGemFront * aPoint.z) * uGemPlace.w;
    vAt = roundAt(off, uGemPlace.xyz);
    gl_Position = roundPlace(off, uGemPlace.xyz);
}
