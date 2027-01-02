// Stage 5's city. The disc's dots say what stands where: walls in blue or green light, windows, lamps, and the dark between.
#include "modern/light.glsl"
#include "modern/noise.glsl"
#include "cd/plate.glsl"

const int NONE = 0, GAP = 1, BLUE = 2, GREEN = 3, WINDOW = 4, LAMP = 5;

uniform sampler2D uMap;  // what each dot is

vec4 dot_(ivec2 c) { return c.y > 127 ? vec4(float(GAP) / 255.0, 0.0, 0.0, 33.0 / 255.0) : texelFetch(uMap, ivec2(c.x & 511, max(c.y, 0)), 0); }
int kind(ivec2 c) { return int(dot_(c).r * 255.0 + 0.5); }
float light(ivec2 c) { return dot_(c).g * 6.0 - 1.0; }

bool same(ivec2 a, ivec2 b)
{
    int i = kind(a), k = kind(b);
    return i == k && (i == NONE || i == GAP || abs(light(a) - light(b)) < 1.5) || i + k == GAP;
}

#include "cd/slant.glsl"

vec3 wall(int family, float s)
{
    vec3 c;
    if (family == GREEN) {
        c = mix(vec3(0.004, 0.022, 0.008), vec3(0.010, 0.050, 0.013), clamp(s + 1.0, 0.0, 1.0));
        c = mix(c, vec3(0.034, 0.145, 0.018), clamp(s, 0.0, 1.0));
        c = mix(c, vec3(0.100, 0.380, 0.022), clamp(s - 1.0, 0.0, 1.0));
        c = mix(c, vec3(0.340, 0.680, 0.045), clamp(s - 2.0, 0.0, 1.0));
        c = mix(c, vec3(0.980, 0.900, 0.200), clamp(s - 3.0, 0.0, 1.0));
        return mix(c, vec3(1.0, 1.0, 0.9), clamp(s - 4.0, 0.0, 1.0));
    }
    c = mix(vec3(0.004, 0.007, 0.022), vec3(0.008, 0.014, 0.062), clamp(s + 1.0, 0.0, 1.0));
    c = mix(c, vec3(0.014, 0.034, 0.205), clamp(s, 0.0, 1.0));
    c = mix(c, vec3(0.020, 0.090, 0.500), clamp(s - 1.0, 0.0, 1.0));
    c = mix(c, vec3(0.032, 0.190, 0.820), clamp(s - 2.0, 0.0, 1.0));
    c = mix(c, vec3(0.090, 0.520, 0.980), clamp(s - 3.0, 0.0, 1.0));
    return mix(c, vec3(0.95, 1.0, 1.0), clamp(s - 4.0, 0.0, 1.0));
}

// How many dots a surface runs on from here.
int run(ivec2 c, ivec2 way, int most)
{
    for (int i = 1; i <= most * once(); i++) {
        int k = kind(c + way * i);
        if (k == NONE || k == GAP || k < WINDOW && kind(c) < WINDOW && !same(c + way * i, c)) return i - 1;
    }
    return most;
}

// The light of a dot's own surface at a place, and whether there is anything.
vec4 surface(ivec2 cell, vec2 at)
{
    vec2 in_ = at - vec2(cell);
    int n = int(dot_(cell).a * 255.0 + 0.5), what = kind(cell), family = what;
    if (what == NONE) return vec4(0.0);
    if (what == GAP) return vec4(0.0025, 0.004, 0.011, 1.0);
    // The light on the wall here, and for a window the light on the wall around it.
    float own = light(cell), sum = 0.0, all = 0.0;
    if (what == WINDOW || what == LAMP) {
        own = -1.0;
        family = BLUE;
        float best = 9.0;
        for (int i = 0; i < 25 * once(); i++) {
            ivec2 o = ivec2(i % 5, i / 5) - 2;
            int k = kind(cell + o);
            float far = float(o.x * o.x) * 1.4 + float(o.y * o.y);
            if ((k == BLUE || k == GREEN) && far < best) { best = far; own = light(cell + o); family = k; }
        }
    }
    for (int i = 0; i < 49 * once(); i++) {
        ivec2 p = cell + ivec2(i % 7, i / 7) - 3;
        float s = light(p);
        if (kind(p) != family || abs(s - own) > 1.1) continue;
        vec2 off = (vec2(p) + 0.5 - at) * 0.5;
        float weight = exp(-dot(off, off));
        sum += s * weight;
        all += weight;
    }
    vec3 c = wall(family, all > 0.0 ? sum / all : own) * (0.80 + 0.40 * cloud(at * vec2(0.5, 0.12), 256.0, 5, 0.6));
    // Every surface is the side of a body: it turns away to the right, and has an edge where it ends.
    int left = run(cell, ivec2(-1, 0), 12), right = run(cell, ivec2(1, 0), 12), up = run(cell, ivec2(0, -1), 8);
    float l = float(left) + in_.x, r = float(right) + 1.0 - in_.x, u = float(up) + in_.y;
    if (left + right < 3 && up + run(cell, ivec2(0, 1), 8) > 6) {
        // What is so narrow and tall is a pipe.
        float round_ = 2.0 * l / (l + r) - 1.0;
        c *= 0.35 + 1.05 * max(0.83 * sqrt(1.0 - round_ * round_) - 0.55 * round_, 0.0);
    } else if (left + right > 1) {
        c *= 1.12 - 0.34 * l / (l + r);
        c *= 1.0 + 0.7 * smoothstep(0.34, 0.14, l) - 0.4 * smoothstep(0.55, 0.1, r);
    }
    if (left + right > 2 && up < 3) c *= 1.0 + 0.6 * smoothstep(0.34, 0.14, u);
    // Floors, and the joints of its slabs.
    if (left + right > 3) c *= 1.0 - 0.16 * smoothstep(0.14, 0.02, in_.y) - 0.10 * smoothstep(0.14, 0.02, mod(at.x, 4.0));
    if (what == WINDOW) {
        vec2 q = abs(in_ - 0.5) - vec2(0.38, 0.30);
        float pane = cover(-max(q.x, q.y), uTexel);
        vec3 lit = n == 35 ? vec3(1.0, 0.80, 0.26) : n == 34 ? vec3(1.0, 0.97, 0.86) : n == 36 ? vec3(0.55, 0.85, 0.14) : wall(n < 40 ? GREEN : BLUE, light(cell));
        lit *= (0.65 + 0.35 * hash(vec2(cell))) * (1.1 - 0.5 * in_.y);
        c = mix(c * 0.55, lit, pane);
    }
    return vec4(min(c, 1.0), 1.0);
}

void main()
{
    vec2 at = here();
    ivec2 cell = ivec2(floor(at));
    float beyond = at.y < 124.0 ? slant(at, cell) : 0.0;
    vec4 sum = vec4(0.0);
    for (int i = 0; i < 2 * once(); i++) {
        // First what lies beyond a slanted edge, then the dot itself.
        float part = i == 0 ? beyond : 1.0 - beyond;
        if (i == 1) cell = ivec2(floor(at));
        if (part > 0.0) sum += surface(cell, at) * part;
    }
    outColour = vec4(sqrt(sum.rgb), sum.a);
}
