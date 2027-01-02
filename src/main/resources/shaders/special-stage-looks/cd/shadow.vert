#include "modern/round.glsl"
layout(location = 0) in vec3 aCentre;
layout(location = 1) in vec2 aSize;
uniform vec3 uEye;
out vec2 vAt;
flat out float vStrength;
void main()
{
    vAt = (vec2(gl_VertexID & 1, gl_VertexID >> 1) - 0.5) * 3.4;
    vStrength = aSize.y;
    gl_Position = uViewProjection * vec4(aCentre - uEye + vec3(vAt * aSize.x, 0.0), 1.0);
}
