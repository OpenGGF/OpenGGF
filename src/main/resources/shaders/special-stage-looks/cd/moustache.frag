// Stage 8's moustache: locks of hair that lie over each other. They begin under the nose, sweep outwards and meet in three points on each side.
#include "modern/light.glsl"
#include "modern/noise.glsl"
#include "cd/plate.glsl"
#include "cd/doctor.glsl"

// The points on a side and the gaps between them: how far out, and the line.
#define POINT(n) vec2(uFace[28 + 4 * n], uFace[29 + 4 * n])
#define GAP(n) vec2(uFace[30 + 4 * n], uFace[31 + 4 * n])

// Where the three parts of a side lie, so far out: their upper edges and their lower ones. As far as the gaps they lie close together.
void sharp(float u, out vec3 upper, out vec3 lower)
{
    float top = edge(u), a = GAP(0).y + (top - edge(GAP(0).x)) * 0.62, b = GAP(1).y + (top - edge(GAP(1).x)) * 0.25;
    upper = vec3(top, a, b);
    lower = vec3(a, b, 141.0);
    vec3 t = (u - vec3(GAP(0).x, GAP(0).x, GAP(1).x)) / (vec3(POINT(0).x, POINT(1).x, POINT(2).x) - vec3(GAP(0).x, GAP(0).x, GAP(1).x));
    if (t.x > 0.0) {
        upper.x = mix(top, POINT(0).y, t.x * t.x * t.x);
        lower.x = mix(GAP(0).y, POINT(0).y, t.x);
        upper.y = mix(GAP(0).y, POINT(1).y, pow(t.y, 1.5));
    }
    if (t.z > 0.0) {
        lower.y = mix(GAP(1).y, POINT(1).y, (u - GAP(1).x) / (POINT(1).x - GAP(1).x));
        upper.z = mix(GAP(1).y, POINT(2).y, pow(t.z, 1.4));
    }
}

// They part softly.
void parts(float u, out vec3 upper, out vec3 lower)
{
    vec3 a, b;
    upper = lower = vec3(0.0);
    for (int i = -2; i < 3 * once(); i++) {
        sharp(u + 3.6 * float(i), a, b);
        float weight = i == 0 ? 0.375 : abs(i) == 1 ? 0.25 : 0.0625;
        upper += a * weight;
        lower += b * weight;
    }
}

vec4 hair(vec2 p)
{
    float u = abs(p.x);
    vec3 upper, lower, before, after;
    parts(u, upper, lower);
    vec3 in_ = min(p.y - upper, lower - p.y);
    float inside = max(in_.x, max(in_.y, in_.z));
    int part = inside == in_.x ? 0 : inside == in_.y ? 1 : 2;
    // Single hairs leave the outline at a small angle, so it is fringed where the parts lie apart.
    vec2 open = upper.yz - lower.xy;
    bool low = p.y > 0.5 * (upper[part] + lower[part]);
    float free = smoothstep(0.0, 2.2, low ? (part == 2 ? 9.0 : open[part]) : (part == 0 ? 9.0 : open[part - 1]));
    inside += (noise(vec2(u * 0.06 + 40.0, (inside + 0.17 * u) * 3.4 + 50.0 * float(part) + (low ? 90.0 : 0.0)), 4096.0) - 0.60) * 1.10 * free * smoothstep(40.0, 92.0, u) * (1.0 - smoothstep(0.3, 1.6, inside));
    // Two parts that touch leave no slit, only a dark crease.
    float crease = smoothstep(-0.1, 0.9, inside + (part == 0 && !low ? 9.0 : 0.0));
    inside = max(inside, max(min(0.4 - 2.0 * open.x, 1.0 - abs(p.y - lower.x)), min(0.4 - 2.0 * open.y, 1.0 - abs(p.y - lower.y))));
    float there = smoothstep(-0.10, 0.14, inside);
    if (there <= 0.0) return vec4(0.0);
    float v = clamp((p.y - upper[part]) / max(lower[part] - upper[part], 0.01), 0.0, 1.0);
    parts(u - 0.5, before, lower);
    parts(u + 0.5, after, lower);
    float steep = mix(after[part] - before[part], part == 2 ? 0.0 : after[part + 1] - before[part + 1], v), side = p.x < 0.0 ? -1.0 : 1.0;
    // Near the root it is one thick roll, and further out three.
    float split = smoothstep(GAP(0).x - 55.0, GAP(0).x - 4.0, u), down = p.y - upper.x;
    float roll = mix(0.9 - min(down / 24.0, 1.3), 0.95 - 1.9 * v, split * (part == 2 ? 0.5 : 1.0));
    vec3 c = vec3(0.012, 0.0045, 0.0015), look = normalize(LIGHT + vec3(0.0, 0.0, 1.0));
    for (int i = 0; i < 18 * once(); i++) {
        // Six layers from below, and in each of them the lock that lies here and its two neighbours.
        float layer = float(i / 3), across = float(part) * 4.0 + v * (part == 2 ? 7.5 : 4.0) + layer * 0.37 + (hash(vec2(layer, 3.0)) - 0.5) * u / 38.0 + 0.5 * (noise(vec2(u / 18.0, layer * 9.0), 4096.0) - 0.5);
        float row = floor(across) + float(i % 3) - 1.0, own = hash(vec2(row, layer * 7.0 + 1.0)), along = u / (38.0 + 30.0 * own) + hash(vec2(row, layer + 31.0)) * 3.0, l = fract(along);
        float id = hash(vec2(row + 17.0 * floor(along), layer + 0.5)), wide = (0.75 + 0.75 * id) * smoothstep(0.0, 0.25, l) * (1.0 - pow(max(l - 0.4, 0.0) / 0.6, 1.7));
        float q = ((across - row - 0.5) * 2.0 + 1.6 * (id - 0.5) * (l - 0.35)) / max(wide, 0.01);
        if (abs(q) > 1.7) continue;
        // It throws a shadow on what lies below.
        c *= mix(0.42, 1.0, smoothstep(0.9, 1.7, abs(q)));
        if (abs(q) > 1.0) continue;
        float thread = 0.5 * noise(vec2(q * 3.2 * wide + 30.0 * id + 20.0, u * 0.05 + layer), 4096.0) + 0.5 * noise(vec2(q * 8.5 * wide + 90.0 * id + 50.0, u * 0.09 + layer), 4096.0);
        thread = smoothstep(0.18, 0.82, thread);
        // It bulges towards us halfway out, and there its threads shine.
        vec3 along_ = normalize(vec3(side, -steep, 0.75 - 0.0165 * u + 0.45 * (0.42 - l) + 0.25 * (own - 0.5))), n = normalize(vec3(0.0, roll * 1.0 - q * 0.55, 0.75));
        float lit = max(dot(n, LIGHT), 0.0), turn = dot(along_, LIGHT), glance = dot(along_, look) + (thread - 0.5) * 0.30;
        vec3 its = mix(vec3(0.030, 0.0092, 0.0018), vec3(0.080, 0.0250, 0.0052), clamp(0.13 * layer + 0.6 * id - 0.15, 0.0, 1.0)) * (0.30 + 1.5 * thread);
        its *= (0.16 + 1.25 * lit) * sqrt(1.0 - turn * turn);
        its += (vec3(0.300, 0.138, 0.052) * exp(-sq(glance / 0.15)) + vec3(0.165, 0.052, 0.012) * exp(-sq((glance + 0.25) / 0.22))) * lit * lit * thread * (0.45 + 0.9 * own) * 1.5;
        c = mix(its, c, smoothstep(0.80, 1.0, abs(q)));
    }
    // The bright horizon behind him shines along its edges and through its thin ends.
    float thread = noise(vec2(p.x * 0.10 + 90.0, (p.y - upper.x) * 2.2), 4096.0), thin = smoothstep(GAP(0).x - 6.0, POINT(0).x, u);
    c *= 0.25 + 0.75 * crease;
    c += vec3(0.90, 0.46, 0.19) * exp(-max(down, 0.0) / 0.8) * (0.2 + 0.9 * thread) * 0.42;
    c += vec3(0.42, 0.24, 0.13) * exp(-max(inside, 0.0) / 0.6) * thin * 0.4;
    // Under the nose it is dark.
    float nose = length(vec2(p.x, p.y - TIP.x - 1.0) / (TIP.yz + 0.5));
    c *= mix(0.15, 1.0, smoothstep(0.95, 2.1, nose)) * (0.15 + 0.85 * smoothstep(0.0, 3.0, u));
    there *= smoothstep(0.97, 1.03, nose + step(p.y, TIP.x - 6.0));
    return vec4(c * there, there);
}

void main()
{
    vec4 sum = vec4(0.0);
    for (int i = 0; i < 4 * once(); i++) sum += hair(here() - vec2(128.0, 0.0) + (vec2(float(i & 1), float(i >> 1)) - 0.5) * 0.5 * uTexel);
    outColour = vec4(sqrt(min(sum.rgb / 4.0, 1.0)), sum.a / 4.0);
}
