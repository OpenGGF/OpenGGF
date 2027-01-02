precision mediump float;

// A point of light and, on the larger stars, four fine rays.
vec3 starLight(vec2 off, float power, highp float time, highp float r, highp float q, float k)
{
    vec2 away = abs(off);
    // Nothing of it gets this far.
    if (min(away.x * 3.5 + away.y * 0.75, away.y * 3.5 + away.x * 0.75) > 9.0) return vec3(0.0);
    float twinkle = 0.75 + 0.25 * sin(time * (1.0 + 2.0 * q) + r * 60.0);
    float core = exp(-dot(off, off) * 1.6);
    float cross_ = (exp(-away.x * 3.5 - away.y * 0.75) + exp(-away.y * 3.5 - away.x * 0.75)) * step(0.55, power);
    return mix(vec3(0.75, 0.88, 1.0), vec3(1.0, 0.95, 0.85), k) * (core + 0.55 * cross_) * power * twinkle;
}

precision highp float;
