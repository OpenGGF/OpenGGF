// Noise reckoned on the spot, for pictures that are painted once. Needs modern/light.glsl.
// All of it runs from 0 to 1 and repeats sideways after "wrap" cells, so a picture may go round without a seam.

float hash(vec3 p)
{
    p = fract(p * vec3(0.1031, 0.1030, 0.0973));
    p += dot(p, p.yxz + 33.33);
    return fract((p.x + p.y) * p.z);
}

float noise(vec2 p, float wrap)
{
    vec2 i = floor(p), f = p - i;
    f = f * f * f * (f * (f * 6.0 - 15.0) + 10.0);
    float l = mod(i.x, wrap), r = mod(i.x + 1.0, wrap);
    return mix(mix(hash(vec2(l, i.y)), hash(vec2(r, i.y)), f.x), mix(hash(vec2(l, i.y + 1.0)), hash(vec2(r, i.y + 1.0)), f.x), f.y);
}

float noise(vec3 p, float wrap)
{
    vec3 i = floor(p), f = p - i;
    f = f * f * (3.0 - 2.0 * f);
    float l = mod(i.x, wrap), r = mod(i.x + 1.0, wrap);
    vec4 near = vec4(hash(vec3(l, i.yz)), hash(vec3(r, i.yz)), hash(vec3(l, i.y + 1.0, i.z)), hash(vec3(r, i.y + 1.0, i.z)));
    vec4 far = vec4(hash(vec3(l, i.y, i.z + 1.0)), hash(vec3(r, i.y, i.z + 1.0)), hash(vec3(l, i.yz + 1.0)), hash(vec3(r, i.yz + 1.0)));
    vec4 m = mix(near, far, f.z);
    return mix(mix(m.x, m.y, f.x), mix(m.z, m.w, f.x), f.y);
}

// Each octave is half as large as the one before, and weighs "fall" times as much.
float cloud(vec2 p, float wrap, int octaves, float fall)
{
    float sum = 0.0, weight = 1.0, all = 0.0;
    for (int i = 0; i < octaves; i++) {
        sum += noise(p, wrap) * weight;
        all += weight;
        weight *= fall;
        p = p * 2.0 + vec2(0.0, 17.3);
        wrap *= 2.0;
    }
    return sum / all;
}

// Which way gas turns: round the hills and hollows of a noise, so that it curls and never piles up. Repeats after 1024 cells.
vec2 curl(vec2 p)
{
    const float E = 0.07;
    float o = cloud(p, 1024.0, 3, 0.5);
    return vec2(cloud(p + vec2(0.0, E), 1024.0, 3, 0.5) - o, o - cloud(p + vec2(E, 0.0), 1024.0, 3, 0.5)) / E;
}
