#include "modern/scene.glsl"
layout(location = 0) in vec2 aCorner;  // on the unit circle
layout(location = 1) in vec4 aPlace;   // x, y, s, and the way its cap points, in radians from the right
uniform vec2 uLens2;                   // clip space per unit at distance 1, for what is to be round on the screen
uniform float uGrow;
out vec2 vDisc;
flat out float vAlong;
flat out vec2 vUp;

const float SIZE = 0.125;

void main()
{
    vDisc = aCorner * uGrow;
    vec3 p, r, u, f;
    trackPose(aPlace.z, p, r, u, f);
    vec3 at = p + r * aPlace.x + u * aPlace.y;
    vUp = normalize((uViewProjection * vec4(r * cos(aPlace.w) + u * sin(aPlace.w), 0.0)).xy / uLens2 + vec2(0.0, 1e-4));
    gl_Position = uViewProjection * vec4(at, 1.0);
    // Its front stands clear of the rod that runs through its cap.
    vec4 front = uViewProjection * vec4(at * (1.0 - min(SIZE * 0.6 / length(at), 0.5)), 1.0);
    if (front.w > 0.01 && gl_Position.w > 0.01) gl_Position.z = front.z / front.w * gl_Position.w;
    gl_Position.xy += vDisc * SIZE * uLens2;
    vAlong = aPlace.z;
}
