// A bank of cumulus clouds, for a picture that is painted once. Light is followed through it on its way to us.
// Needs vec2 top(float x): how high the bank stands at each column, and how steep it is there.

// High and on the left: heads are bright, edges let light through, and what faces us lies half in the shade.
const vec3 SUN = vec3(-0.560, 0.820, -0.120);

vec3 scattered(vec3 p)
{
    p = fract(p * vec3(0.1031, 0.1030, 0.0973));
    p += dot(p, p.yxz + 33.33);
    return fract((p.xxy + p.yxx) * p.zyx);
}

// How far it is to the nearest of many scattered points. Round them lie balls, with sharp valleys in between.
float balls(vec3 p, float wrap)
{
    vec3 i = floor(p - 0.5);
    float near = 9.0;
    for (int k = 0; k < 8; k++) {
        vec3 cell = i + vec3(float(k & 1), float(k >> 1 & 1), float(k >> 2));
        vec3 to = cell + 0.22 + 0.56 * scattered(vec3(mod(cell.x, wrap), cell.yz)) - p;
        near = min(near, dot(to, to));
    }
    return sqrt(near);
}

// How deep a place lies inside, in the same units as the outline. Below 0 it is outside. Heaps of balls carry smaller balls.
float inCloud(vec3 p, float wrap, int octaves)
{
    vec2 up = top(p.x);
    float h = max(up.x, 1.0), size = 16.0, rough = min(0.3 + h * 0.02, 0.95), bumps = 0.0;
    vec2 wide = vec2(10.0 + 0.5 * h, h), to = p.zy / wide;
    float heap = (1.0 - length(to)) * length(to) / max(length(to / wide), 0.0001), rest = clamp(1.0 + heap / 9.0, 0.0, 1.0);
    vec3 q = p;
    for (int i = 0; i < octaves; i++) {
        // None of them lies square to the picture, or to the one before.
        q = vec3(q.x, q.y * 0.8 - q.z * 0.6, q.y * 0.6 + q.z * 0.8 + 5.3);
        float lean = i % 2 == 0 ? 0.45 : -0.35;
        bumps += (0.52 - balls(vec3(q.x + q.y * lean, q.yz) / size, wrap / size)) * size * rough;
        size *= 0.5;
        rough *= 0.85;
        // What is left can't bring it back to the surface.
        if (heap + bumps < -2.0 * size) break;
    }
    // No ball floats far above the bank.
    return heap / min(sqrt(1.0 + sq(up.y)), 3.0) + bumps * rest;
}

// at: column and height. Gives its light, multiplied by how much it hides.
vec4 cumulus(vec2 at, float wrap, vec3 sunlight, vec3 skylight, vec3 below)
{
    float h = top(at.x).x, deep = 10.0 + 0.5 * h, seen = 1.0, last = 0.0, ahead = 0.0;
    if (at.y > h + 8.0) return vec4(0.0);
    vec3 light = vec3(0.0);
    float z = deep * sqrt(max(1.0 - sq(max(at.y - 6.0, 0.0) / max(h, 1.0)), 0.0)) + 8.0;
    for (int i = 0; i < 48 && z > -deep && seen > 0.02; i++) {
        vec3 p = vec3(at, z);
        float in_ = inCloud(p, wrap, 5);
        if (in_ <= 0.0) {
            last = in_;
            ahead = max(0.5, -in_ * 0.6);
            z -= ahead;
            continue;
        }
        if (last < 0.0) {
            // Just past its skin. Every ray starts there, whatever steps have led to it.
            z += ahead * in_ / (in_ - last) - 0.35;
            last = 0.0;
            continue;
        }
        // Towards the sun, in longer and longer steps.
        float shade = 0.0, far = 0.6;
        for (int k = 0; k < 5; k++) {
            shade += clamp(inCloud(p + SUN * far, wrap, 4 - k / 2) * 0.7, 0.0, 1.0) * far;
            far *= 1.9;
        }
        float sun = 0.75 * exp(-shade * 0.60) + 0.25 * exp(-shade * 0.10);
        float open = exp(-in_ * 0.5 - shade * 0.05), high = clamp(p.y / 40.0 + 0.2, 0.0, 1.0);
        vec3 here_ = sunlight * sun + mix(below, skylight, high) * (0.3 + 0.7 * open);
        float taken = 1.0 - exp(-min(in_ * 1.6, 1.4));
        light += here_ * taken * seen;
        seen *= 1.0 - taken;
        z -= 0.7;
    }
    return vec4(light, 1.0 - seen);
}
