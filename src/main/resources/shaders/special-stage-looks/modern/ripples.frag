// Light that waves gather, for water seen from below. It repeats in both directions.
// Red and green: two nets of bright threads, where waves bend the light together. Blue: how high the water stands.
#include "modern/light.glsl"
in vec2 vScreen;
out vec4 outColour;

// So many waves from all sides. First how high the water stands there, then how it is bent.
vec4 waves(vec2 at, float seed, float longest)
{
    vec4 sum = vec4(0.0);
    for (int i = 0; i < (vScreen.x < 2.0 ? 20 : 0); i++) {
        // A whole number of waves each way.
        float a = float(i) * 2.399 + seed, k = longest + 9.0 * hash(vec2(float(i), seed));
        vec2 wave = floor(vec2(cos(a), sin(a)) * k + 0.5);
        float its = sin(2.0 * PI * (dot(wave, at) + hash(vec2(float(i), seed + 8.0)))) / max(dot(wave, wave), 1.0);
        sum += its * vec4(1.0, -wave.x * wave.x, -wave.x * wave.y, -wave.y * wave.y);
    }
    return sum;
}

// Where neighbouring rays meet, the light gets brighter without end.
float threads(vec4 w)
{
    w *= 0.42;
    return 0.11 / (abs((1.0 + w.y) * (1.0 + w.w) - w.z * w.z) + 0.11);
}

void main()
{
    // A thread is thinner than a texel, so each texel is the middle of four places.
    vec3 sum = vec3(0.0, 0.0, 0.5);
    for (int i = 0; i < (vScreen.x < 2.0 ? 8 : 0); i++) {
        bool one = i < 4;
        vec4 its = waves(vScreen + (vec2(float(i & 1), float(i >> 1 & 1)) - 0.5) * 0.5 / 256.0, one ? 3.0 : 5.0, one ? 2.0 : 3.0);
        sum += vec3(one ? vec2(0.25, 0.0) : vec2(0.0, 0.25), 0.0) * threads(its) + vec3(0.0, 0.0, its.x * 0.275);
    }
    outColour = vec4(sum, 1.0);
}
