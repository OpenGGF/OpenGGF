#include "halfpipe/scene.glsl"
#include "spheres/ball.glsl"
#include "modern/crystal.glsl"
layout(location = 0) in vec2 aCorner;  // on the unit circle
layout(location = 1) in vec4 aPlace;   // x, y, s, and the way the rod runs there, in radians from the right
uniform vec2 uLens2;                   // clip space per unit at distance 1, for what is to be round on the screen
uniform float uGrow;
out vec2 vDisc;
flat out float vAlong;
flat out vec3 vIn, vOut;               // where the rod goes in and comes out: to the right, up and towards us
flat out vec3 vRight, vTop, vBack;     // how we see the crystal, in its own axes
flat out vec3 vGround, vLamp, vSecond; // its Lights

const float RADIUS = 0.125;

void main()
{
    vDisc = aCorner * uGrow;
    vAlong = aPlace.z;
    vec3 p, r, u, f;
    trackPose(aPlace.z, p, r, u, f);
    vec3 at = p + r * aPlace.x + u * aPlace.y;
    gl_Position = uViewProjection * vec4(at, 1.0);
    // Its front stands clear of the rod that runs through it.
    vec4 front = uViewProjection * vec4(at * (1.0 - min(RADIUS * 0.6 / length(at), 0.5)), 1.0);
    if (front.w > 0.01 && gl_Position.w > 0.01) gl_Position.z = front.z / front.w * gl_Position.w;
    gl_Position.xy += vDisc * RADIUS * uLens2;

    vec3 back = -normalize(at), right = vec3(uViewProjection[0].x, uViewProjection[1].x, uViewProjection[2].x);
    right = normalize(right - back * dot(right, back));
    vec3 top = vec3(uViewProjection[0].y, uViewProjection[1].y, uViewProjection[2].y);
    top = normalize(top - back * dot(top, back) - right * dot(top, right));
    vec3 rod = r * cos(aPlace.w) + u * sin(aPlace.w);
    // The lowest two would be half inside the pipe's rim, so they hang a little beside the rod's middle.
    float high = aPlace.y / ARCH_HIGH, aside = (sign(aPlace.x) * ARCH_WIDE * sqrt(max(1.0 - high * high, 0.0)) - aPlace.x) / RADIUS;
    vec3 half_ = rod * sqrt(1.0 - aside * aside);
    vIn = (r * aside - half_) * mat3(right, top, back);
    vOut = (r * aside + half_) * mat3(right, top, back);
    // The crystal keeps its place on the rod, so that it glitters as we pass. Its lamps hang where a blue sphere has them,
    // half above and half behind.
    mat3 own = mat3(rod, u * cos(aPlace.w) - r * sin(aPlace.w), f) * TIPPED;
    vRight = right * own;
    vTop = top * own;
    vBack = back * own;
    vGround = (vTop + vBack) * sqrt(0.5);
    vec3 ahead = (vTop - vBack) * sqrt(0.5);
    vLamp = vRight * LAMP.x + vGround * LAMP.y + ahead * LAMP.z;
    vSecond = vRight * SECOND.x + vGround * SECOND.y + ahead * SECOND.z;
}
