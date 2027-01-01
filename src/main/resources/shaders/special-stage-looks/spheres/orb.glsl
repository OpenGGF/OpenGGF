// The spheres, on the ground and in the counter, each of its own stuff: crystal in glass, blasted steel, and rubber.
// Needs modern/light.glsl, spheres/ball.glsl, around(), ground(), overhead() and axes().

// The ROM draws each ball in four shades. Run through them from the dark side to the lamp.
struct Shades { vec3 deep, dim, body, bright; };
const Shades BLUE = Shades(vec3(0, 0, 73), vec3(0, 30, 150), vec3(28, 73, 255), vec3(73, 160, 255));
const Shades RED = Shades(vec3(62, 0, 8), vec3(146, 0, 8), vec3(250, 10, 14), vec3(255, 92, 73));
const Shades YELLOW = Shades(vec3(104, 34, 0), vec3(196, 104, 0), vec3(255, 190, 8), vec3(255, 236, 96));
vec3 lit(Shades s, float k)
{
    vec3 c = mix(s.deep, s.dim, smoothstep(0.00, 0.32, k));
    c = mix(c, s.body, smoothstep(0.20, 0.60, k));
    return lin(mix(c, s.bright, smoothstep(0.74, 1.02, k)) / 255.0);
}

// Undo the tilt and project from the back of the ball onto the face of the mark. y runs down.
vec2 onBall(vec3 m, float tilt)
{
    float c = cos(tilt), s = sin(tilt);
    return vec2(m.x, -m.y * c - m.z * s) * (1.74 / (1.0 + m.z * c - m.y * s));
}

float box(vec2 p, vec2 b, float r) { vec2 q = abs(p) - b + r; return r - length(max(q, 0.0)) - min(max(q.x, q.y), 0.0); }
float wire(vec2 p, vec2 from, vec2 to) { vec2 d = to - from, q = p - from; return length(q - d * clamp(dot(q, d) / dot(d, d), 0.0, 1.0)); }
float gleam(vec3 n, vec3 back) { return max(dot(n, normalize(LAMP + back)), 0.0); }

#include "spheres/crystal.glsl"
#include "spheres/rubber.glsl"
#include "spheres/steel.glsl"

// p runs from -1 to 1 with y down. Type numbers are the stage's cells. w is a pixel.
vec3 orb(Ball b, vec2 p, float type, float w, float tilt)
{
    vec3 m = vec3(p.x, -p.y, sqrt(max(0.0, 1.0 - dot(p, p))));   // right, up, towards us
    vec3 n = b.right * m.x + b.top * m.y + b.back * m.z;
    return shown(type == 3.0 ? steel(b, m, n, w, tilt) : type == 5.0 ? rubber(b, m, n, w, tilt) : crystal(b, m, n, type == 1.0, w));
}
