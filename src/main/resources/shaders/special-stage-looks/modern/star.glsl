// A point of light and, on the larger stars, four fine rays.
vec3 starLight(vec2 off, float power, float time, float r, float q, float k)
{
    float twinkle = 0.75 + 0.25 * sin(time * (1.0 + 2.0 * q) + r * 60.0);
    float core = exp(-dot(off, off) * 1.6);
    float cross_ = (exp(-abs(off.x) * 3.5) * exp(-abs(off.y) * 0.75) + exp(-abs(off.y) * 3.5) * exp(-abs(off.x) * 0.75)) * step(0.55, power);
    return mix(vec3(0.75, 0.88, 1.0), vec3(1.0, 0.95, 0.85), k) * (core + 0.55 * cross_) * power * twinkle;
}
