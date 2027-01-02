const float PI = 3.14159265, DEG = PI / 180.0;

// Colours and light are mediump: a phone's chip reckons with those twice as fast, and they need no more. Places do.
// A precision statement stands outside the functions, because some drivers let one inside a function go on after it.
precision mediump float;

float sq(float x) { return x * x; }

// Light is reckoned with squares and shown by its root, so that it adds up as light does.
vec3 lin(vec3 c) { return c * c; }

// Bright light rolls off towards white instead of clipping. Little of a picture is that bright.
vec3 shown(vec3 c)
{
    if (max(c.r, max(c.g, c.b)) > 0.85) c = min(c, 0.85) + 0.15 * (1.0 - exp(-max(c - 0.85, 0.0) / 0.15));
    return sqrt(c);
}

// Coverage of a shape from its signed distance and the size of a pixel, both in the same units.
float cover(highp float inside, highp float pixel) { return clamp(inside / pixel + 0.5, 0.0, 1.0); }

precision highp float;

float hash(vec2 p)
{
    vec3 q = fract(vec3(p.xyx) * 0.1031);
    q += dot(q, q.yzx + 33.33);
    return fract((q.x + q.y) * q.z);
}
