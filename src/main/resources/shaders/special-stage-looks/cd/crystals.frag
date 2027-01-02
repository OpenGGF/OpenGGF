// Stage 1's horizon: cut stones with the light of the sky in them. Each is the room inside twelve planes, and a ray is
// followed through the first one that it meets.
#include "modern/light.glsl"
#include "modern/noise.glsl"
#include "cd/plate.glsl"
uniform highp sampler2D uStones;   // a line for each stone: its planes, then how far it reaches. Last, which of them to try in the line's own strip of the picture

const int PLANES = 12;
const float STRIP = 8.0;           // dots
const vec3 KEY = vec3(-0.6183, 0.5485, 0.5585);

// Night above, the lit course below, a big soft light on the left, thin ones on the right and behind.
vec3 world(vec3 d)
{
    vec3 c = mix(vec3(0.004, 0.012, 0.075), vec3(0.012, 0.045, 0.30), smoothstep(-0.3, 1.0, d.y));
    c = mix(c, vec3(0.045, 0.12, 0.36), 1.0 - smoothstep(-0.8, 0.0, d.y));
    c += 3.2 * smoothstep(0.86, 0.95, dot(d, KEY));
    c += vec3(0.35, 0.70, 1.0) * 1.5 * smoothstep(0.88, 0.96, dot(d, vec3(0.9032, 0.2125, 0.3719)));
    c += vec3(0.15, 0.50, 1.0) * 1.2 * smoothstep(0.90, 0.98, dot(d, vec3(-0.2506, 0.3509, -0.9023)));
    return c + vec3(0.5, 0.8, 1.0) * smoothstep(0.93, 0.98, dot(d, vec3(0.4535, 0.6551, -0.6047)));
}

vec4 plane(int stone, int i) { return i < PLANES ? texelFetch(uStones, ivec2(i, stone), 0) : vec4(0.0, -1.0, 0.0, 2.0); }

// Where the ray goes in and comes out again, and the faces that it meets there.
bool through(int stone, vec3 o, vec3 d, out vec2 t, out vec3 into, out vec3 outOf)
{
    t = vec2(-1e9, 1e9);
    into = outOf = vec3(0.0);
    for (int i = 0; i <= PLANES * once(); i++) {
        vec4 p = plane(stone, i);
        float a = dot(p.xyz, d), b = p.w - dot(p.xyz, o);
        if (abs(a) < 1e-7) { if (b < 0.0) return false; continue; }
        float at = b / a;
        if (a < 0.0) { if (at > t.x) { t.x = at; into = p.xyz; } }
        else if (at < t.y) { t.y = at; outOf = p.xyz; }
        if (t.x > t.y) return false;
    }
    return t.y > 0.0;
}

// The distance along a face to the nearest edge of it.
float edge(int stone, vec3 p, vec3 n)
{
    float e = 1e3;
    for (int i = 0; i < PLANES * once(); i++) {
        vec4 q = plane(stone, i);
        float c = dot(q.xyz, n);
        if (abs(c) < 0.9995) e = min(e, (q.w - dot(q.xyz, p)) / sqrt(1.0 - c * c));
    }
    return e;
}

// The disc's own five blues, dark to white, by how light the crystal is there.
vec3 blue(float l)
{
    vec3 c = mix(vec3(0.0, 0.004, 0.10), vec3(0.0, 0.012, 0.62), clamp(l / 0.22, 0.0, 1.0));
    c = mix(c, vec3(0.02, 0.155, 0.98), clamp((l - 0.22) / 0.23, 0.0, 1.0));
    c = mix(c, vec3(0.15, 0.66, 1.0), clamp((l - 0.45) / 0.27, 0.0, 1.0));
    return mix(c, vec3(1.0), clamp((l - 0.72) / 0.28, 0.0, 1.0));
}

vec4 crystal(vec2 at, ivec2 some)
{
    const vec3 pale = vec3(0.80, 0.93, 1.0);
    vec3 o = vec3(at, 60.0), d = vec3(0.0, 0.03498, -0.99939), n = vec3(0.0), unused;
    float best = 1e9;
    int stone = -1;
    for (int i = some.x; i < some.y; i++) {
        vec4 reach = texelFetch(uStones, ivec2(PLANES, i), 0);
        vec2 t;
        vec3 into;
        if (at.x > reach.x && at.x < reach.y && at.y < reach.z && through(i, o, d, t, into, unused) && t.x > 0.0 && t.x < best) {
            best = t.x;
            stone = i;
            n = into;
        }
    }
    if (stone < 0) return vec4(0.0);
    vec3 p = o + d * best;
    float e = edge(stone, p, n), up = p.y, mark = float(stone), lit = max(dot(n, KEY), 0.0);
    float mirror = 0.04 + 0.96 * pow(1.0 - max(dot(-d, n), 0.0), 5.0);
    float veil = cloud(p.xy / 2.9 + n.xy * 5.6 + mark * 7.3, 1024.0, 4, 0.6), fine = cloud(p.xy / 0.6 + mark * 3.1, 1024.0, 2, 0.6);

    // Into it and about in it, until the light finds a way out.
    vec3 v = refract(d, n, 1.0 / 1.45), q = p + v * 1e-3, tint = vec3(1.0), inside = vec3(0.0);
    float gone = 0.0;
    for (int i = 0; i < 4; i++) {
        vec2 t;
        vec3 far;
        if (!through(stone, q, v, t, unused, far)) break;
        gone += t.y;
        tint = exp(-gone * vec3(0.50, 0.17, 0.020));
        q += v * t.y;
        vec3 away = refract(v, -far, 1.45);
        bool shut = dot(away, away) == 0.0;
        float back = shut ? 1.0 : 0.04 + 0.96 * pow(1.0 - abs(dot(away, far)), 5.0);
        if (!shut) { inside += world(away) * tint * (1.0 - back); break; }
        v = reflect(v, -far);
        q += v * 1e-3;
    }
    vec3 c = (inside + tint * vec3(0.0068, 0.034, 0.255)) * 1.05 + vec3(0.0, 0.0025, 0.03);
    // It's milky towards the root.
    c = mix(c, pale * (0.25 + 0.80 * lit), 0.02 + 0.55 * smoothstep(0.52, 0.76, veil) * (1.0 - smoothstep(1.0, 13.0, up)) + 0.30 * lit * lit);
    c += mirror * world(reflect(d, n)) + lit * vec3(0.012, 0.042, 0.12);
    c += mix(vec3(0.25, 0.60, 1.0), pale, lit) * (exp(-e * e / 0.0256) * (0.14 + 0.75 * lit) + exp(-e / 0.9) * (0.04 + 0.10 * lit));
    c += pow(max(dot(n, normalize(KEY - d)), 0.0), 60.0) * (0.54 + 0.54 * fine);
    c = mix(c, vec3(0.05, 0.16, 0.70), 0.60 * (1.0 - smoothstep(0.0, 3.0, up)));               // the haze they stand in
    float l = clamp(dot(c, vec3(0.40, 0.45, 0.15)) * 1.20 * (0.80 + 0.35 * smoothstep(0.0, 26.0, up)), 0.0, 1.0);
    return vec4(mix(c, blue(pow(l, 0.74)), 0.78), 1.0);
}

void main()
{
    vec2 at = here();
    at.y = 128.0 - at.y;
    ivec2 some = ivec2(texelFetch(uStones, ivec2(PLANES + 1, int(at.x / STRIP)), 0).xy);
    vec4 sum = vec4(0.0);
    for (int i = 0; i < 9 * once(); i++) {
        vec4 c = crystal(at + (vec2(i % 3, i / 3) - 1.0) / 3.0 * uTexel, some);
        sum += vec4(lin(shown(c.rgb)), c.a);
    }
    outColour = vec4(sqrt(sum.rgb / 9.0), sum.a / 9.0);
}
