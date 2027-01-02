#include "halfpipe/track.glsl"
layout(location = 0) in vec4 aLine;    // degrees around, radius, s, length in pictures
layout(location = 1) in float aLight;
uniform vec2 uLens2;
out vec2 vPart;
flat out float vLight;

void main()
{
    vPart = vec2(float(gl_VertexID & 1), float((gl_VertexID >> 1) & 1) * 2.0 - 1.0);
    float a = radians(aLine.x);
    vec2 across = vec2(sin(a), -cos(a)) * aLine.y;
    vec4 from = uViewProjection * vec4(trackPoint(across, aLine.z), 1.0);
    vec4 to = uViewProjection * vec4(trackPoint(across, aLine.z + aLine.w), 1.0);
    vec2 along = (to.xy / to.w - from.xy / from.w) / uLens2;
    vec2 side = normalize(vec2(-along.y, along.x) + vec2(1e-6, 0.0));
    vec4 at = mix(from, to, vPart.x);
    at.xy += side * vPart.y * 0.0045 * uLens2;
    vLight = aLight;
    gl_Position = at;
}
