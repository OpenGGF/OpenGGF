const float PI = 3.14159265, DEG = PI / 180.0;

// Light is reckoned with squares and shown by its root, so that it adds up as light does.
vec3 lin(vec3 c) { return c * c; }
float sq(float x) { return x * x; }

// Bright light rolls off towards white instead of clipping.
vec3 shown(vec3 c)
{
    vec3 over = max(c - 0.85, 0.0);
    return sqrt(min(c, 0.85) + 0.15 * (1.0 - exp(-over / 0.15)));
}

float hash(vec2 p)
{
    vec3 q = fract(vec3(p.xyx) * 0.1031);
    q += dot(q, q.yzx + 33.33);
    return fract((q.x + q.y) * q.z);
}

// Coverage of a shape from its signed distance and the size of a pixel, both in the same units.
float cover(float inside, float pixel) { return clamp(inside / pixel + 0.5, 0.0, 1.0); }
