// What people have built, out of the disc's dots. Every surface is the side of a body: it has a lit and a dark side, and edges.
// A map says what each dot is: red the kind, green how much light falls on it, alpha its number on the disc (cd/cells3.frag
// and the like). Needs modern/light.glsl, modern/noise.glsl and cd/plate.glsl, and every place has to add the four below.
#include "cd/kinds.glsl"

uniform sampler2D uMap;

// Reads the map.
vec4 dot_(ivec2 c);

// A wall in so much light, from -1 where there's none up to the brightest of its steps.
vec3 wall(int family, float light);
// The same wall with its shape and its material. to: how far it is to its left, right, upper and lower edge. number: the disc's.
vec3 stuff(vec3 c, vec2 at, vec4 to, int number);
// The light of a window or a lamp, at a place within its dot. number: the disc's. light: how bright it is, as for a wall.
vec3 shining(int number, float light, ivec2 cell, vec2 in_);

int kind(vec4 its) { return int(its.r * 255.0 + 0.5); }
float light(vec4 its) { return its.g * 6.0 - 1.0; }
int kind(ivec2 c) { return kind(dot_(c)); }

// Whether two dots belong to one surface.
bool alike(vec4 a, vec4 b)
{
    int i = kind(a), k = kind(b);
    return i == k && (i == NONE || i == GAP || abs(light(a) - light(b)) < 1.5) || i + k == GAP;
}

#include "cd/slant.glsl"

// A box, lit from the left: how bright it is so far from its edges. What is narrow and tall is a pipe.
float box(vec4 to)
{
    float wide = to.x + to.y, round_ = 2.0 * to.x / wide - 1.0;
    if (wide < 3.5 && to.z + to.w > 7.5) return 0.35 + 1.05 * max(0.83 * sqrt(1.0 - round_ * round_) - 0.55 * round_, 0.0);
    if (wide < 2.5) return 1.0;
    float its = (0.95 - 0.17 * round_) * (1.0 + 0.7 * (1.0 - smoothstep(0.14, 0.34, to.x)) - 0.4 * (1.0 - smoothstep(0.1, 0.55, to.y)));
    return wide > 3.5 && to.z < 3.0 ? its * (1.0 + 0.6 * (1.0 - smoothstep(0.14, 0.34, to.z))) : its;
}

// How many dots a surface runs on from here: to the left, to the right, up and down.
ivec4 runs(ivec2 c, vec4 its)
{
    ivec4 out_ = ivec4(12, 12, 8, 8);
    bool pane = kind(its) >= WINDOW;
    for (int i = 0; i < 40 * once(); i++) {
        int way = i < 12 ? 0 : i < 24 ? 1 : i < 32 ? 2 : 3, far = (way < 2 ? i % 12 : i % 8) + 1;
        if (out_[way] < far) continue;
        vec4 next = dot_(c + far * ivec2(way == 0 ? -1 : way == 1 ? 1 : 0, way == 2 ? -1 : way == 3 ? 1 : 0));
        int k = kind(next);
        if (k == NONE || k == GAP || k > LAMP || k < WINDOW && !pane && !alike(next, its)) out_[way] = far - 1;
    }
    return out_;
}

// The light of a dot's own surface at a place, and whether there is anything.
vec4 surface(ivec2 cell, vec2 at)
{
    vec2 in_ = at - vec2(cell);
    vec4 its = dot_(cell);
    int what = kind(its), family = what;
    if (what == NONE || what > LAMP) return vec4(0.0);
    // The light on the wall here, and for a window the light on the wall around it.
    float own = light(its), sum = 0.0, all = 0.0;
    if (what > OTHER) {
        own = -1.0;
        family = WALL;
        float best = 9.0;
        for (int i = 0; i < 25 * once(); i++) {
            ivec2 o = ivec2(i % 5, i / 5) - 2;
            vec4 next = dot_(cell + o);
            int k = kind(next);
            float far = float(o.x * o.x) * 1.4 + float(o.y * o.y);
            if ((k == WALL || k == OTHER) && far < best) { best = far; own = light(next); family = k; }
        }
    }
    if (what != GAP) for (int i = 0; i < 49 * once(); i++) {
        ivec2 p = cell + ivec2(i % 7, i / 7) - 3;
        vec4 next = dot_(p);
        float s = light(next);
        if (kind(next) != family || abs(s - own) > 1.1) continue;
        vec2 off = (vec2(p) + 0.5 - at) * 0.5;
        float weight = exp(-dot(off, off));
        sum += s * weight;
        all += weight;
    }
    vec3 c = wall(family, all > 0.0 ? sum / all : own);
    if (what == GAP) return vec4(c, 1.0);
    vec4 to = vec4(runs(cell, its)) + vec4(in_.x, 1.0 - in_.x, in_.y, 1.0 - in_.y);
    c = stuff(c, at, to, int(its.a * 255.0 + 0.5));
    if (what > OTHER) {
        vec2 q = abs(in_ - 0.5) - vec2(0.38, 0.30);
        c = mix(c * 0.55, shining(int(its.a * 255.0 + 0.5), light(its), cell, in_), cover(-max(q.x, q.y), uTexel));
    }
    return vec4(min(c, 1.0), 1.0);
}

// What stands at a place. Its light is multiplied by how much it hides.
vec4 built(vec2 at)
{
    ivec2 cell = ivec2(floor(at));
    float beyond = at.y < uEnds.y - 4.0 ? slant(at, cell) : 0.0;
    vec4 sum = vec4(0.0);
    for (int i = 0; i < 2 * once(); i++) {
        // First what lies beyond a slanted edge, then the dot itself.
        float part = i == 0 ? beyond : 1.0 - beyond;
        if (i == 1) cell = ivec2(floor(at));
        if (part > 0.0) sum += surface(cell, at) * part;
    }
    return sum;
}
