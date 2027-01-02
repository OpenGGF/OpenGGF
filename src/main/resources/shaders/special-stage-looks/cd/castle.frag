// Stage 6's castle of dressed stone, with clipped hedges between its towers. CdCastle says which block stands where, and each is built here.
#include "modern/light.glsl"
#include "modern/noise.glsl"
#include "modern/billows.glsl"
#include "cd/plate.glsl"
uniform highp sampler2D uBlocks;   // 64 blocks of eight dots across, and six lines of them from the disc's line 80 down

const int NONE = 0, HEDGE = 1, DOME = 2, LANTERN = 3, SHAFT = 4, SLABS = 5, TOWER = 6, RAIL = 7, ARCADE = 8, PIER = 9;
const int BATTLEMENT = 10, WALL = 11, GATE = 12, PYLON = 13, PYLON_END = 14;
const vec3 SUN = vec3(0.56, 0.58, 0.59);    // the way to it: on the right, high, and on our side

// What a builder leaves for the light: how far a place lies inside, how it is turned, where it is on the stone's skin, how much
// of the sun gets there, whether the stone is pale, and how dark an opening is there.
float inside, sun, pale, dark;
vec3 n;
vec2 skin;

int block(ivec2 t) { return t.y < 0 || t.y > 5 ? NONE : int(texelFetch(uBlocks, ivec2(t.x & 63, t.y), 0).r + 0.5); }

bool stands(int b) { return b >= DOME && b <= SHAFT || b == TOWER || b >= PYLON; }
bool flat_(int b) { return b == TOWER || b >= BATTLEMENT; }

// A ledge: y lines below its upper edge. It turns up to the light and then down, and what lies under it is in its shade. Returns how far it stands out.
float ledge(float y, float high)
{
    if (y > high) sun *= 1.0 - 0.75 * (1.0 - smoothstep(0.1, 1.9, y - high));
    if (y < 0.0 || y > high) return 0.0;
    float s = 2.0 * y / high - 1.0;
    n = normalize(vec3(n.x, n.y - 1.5 * s, n.z));
    return sqrt(1.0 - s * s);
}

// An upright round body around x = 0.
void round_(float x, float r)
{
    float s = clamp(x / r, -1.0, 1.0);
    n = vec3(s, 0.0, sqrt(1.0 - s * s));
    skin.x = asin(s) * r;
    inside = r - abs(x);
}

// How far a place lies within an opening with a round arch. p: from the middle of the arch, down. r: half its width.
float arch(vec2 p, float r) { return r - (p.y > 0.0 ? abs(p.x) : length(p)); }

// An opening is dark, but for the edge that the sun reaches.
void opening(vec2 p, float in_)
{
    float there = cover(in_, uTexel);
    dark = max(dark, there * (1.0 - 0.55 * (1.0 - smoothstep(0.0, 0.34, in_)) * step(p.x, 0.0)));
}

// A round tower. Every floor has a ring of stone, and small windows right under the next one.
void tower(vec2 p, int b)
{
    float x = p.x - 4.0, y = p.y - (b == LANTERN ? 4.0 : 0.0);
    pale = 1.0;
    if (b == DOME && p.y < 7.0) {
        // A dome, and a pinnacle at either side.
        vec2 q = vec2(x, 7.0 - p.y) / vec2(3.6, 4.1);
        inside = (1.0 - length(q)) * 3.7;
        n = normalize(vec3(q.x, q.y, sqrt(max(1.0 - dot(q, q), 0.0)) + 0.02));
        skin = vec2(atan(n.x, n.z) * 3.6, p.y);
        sun *= 1.0 - 0.35 * (1.0 - smoothstep(0.04, 0.12, abs(mod(skin.x + 0.6, 1.2) - 0.6))) * step(0.1, q.y);
        float side = abs(x) - 3.5, up = 5.2 - p.y, r = up < 1.3 ? 0.47 : 0.36 - 0.095 * (up - 1.3), its = min(r - abs(side), min(up, 4.5 - up));
        if (its > -uTexel && (its > 0.0 || inside < 0.0)) {
            inside = its;
            n = normalize(vec3((x < 0.0 ? -side : side) / r, up > 1.0 && up < 1.3 ? 0.9 : 0.1, 0.7));
            sun = 1.0;
        }
        return;
    }
    round_(x, 3.72);
    if (b == DOME) {
        inside += 0.28;
        ledge(p.y - 7.0, 1.0);
        sun *= 0.7;
        return;
    }
    if (b == LANTERN && p.y < 3.0) {
        // An open room: one column in the middle, a post at either side, and arches from one to the other.
        float side = abs(abs(x) - 1.95), in_ = arch(vec2(side, p.y - 1.1), 1.05);
        sun *= 0.35;
        if (abs(x) < 1.0) { round_(x, 0.95); sun *= 2.6 * smoothstep(0.0, 1.6, p.y); }
        else if (abs(x) > 2.9) { round_((x < 0.0 ? 3.5 : -3.5) + x, 0.5); sun *= 2.0 * smoothstep(0.0, 1.6, p.y); }
        else inside += 0.28;
        inside = min(inside, -in_);
        return;
    }
    inside += 0.28 * (b == LANTERN && p.y < 4.0 ? 1.0 : ledge(y, 1.0));
    if (b == LANTERN && p.y < 4.0) sun *= 0.55;
    // Seven windows go round, and we see five of them.
    float turn = skin.x / 3.72, which = floor(turn / 0.68 + 0.5), off = (turn - which * 0.68) * 3.72;
    opening(vec2(off, 0.0), min(arch(vec2(off, p.y - 7.45), 0.62), 8.1 - p.y));
}

// A tower with eight sides, of which we see three. Two slits to a floor.
void keep(vec2 p, int over_, float joined)
{
    float x = p.x - 4.0;
    inside = 3.95 + joined - abs(x);
    n = abs(x) < 2.35 ? vec3(0.0, 0.0, 1.0) : vec3(sign(x) * 0.72, 0.0, 0.69);
    skin.x = abs(x) < 2.35 ? x : x * 1.4 + 0.3;
    pale = 0.35;
    sun *= 1.0 + 0.5 * (1.0 - smoothstep(0.03, 0.14, abs(abs(x) - 2.35)));
    if (over_ == LANTERN || over_ == SHAFT) ledge(p.y, 0.8);
    float slit = abs(x) - 1.45;
    opening(vec2(x < 0.0 ? -slit : slit, 0.0), min(arch(vec2(slit, p.y - 3.2), 0.36), 5.1 - p.y));
}

// A flat roof: two slabs with a gap between them, on brackets.
void slabs(vec2 p)
{
    float x = p.x - 4.0, y = p.y;
    inside = min(4.0 - abs(x), y - 3.05);
    n = vec3(0.0, 0.0, 1.0);
    pale = 0.45;
    if (y > 4.0 && y < 5.0) {
        float post = abs(mod(x + 0.5, 1.0) - 0.5);
        inside = 3.6 - abs(x);
        sun *= 0.5;
        dark = 0.95 * (1.0 - cover(0.17 - post, uTexel));
    } else if (y > 6.1) {
        float post = abs(mod(x, 1.14) - 0.57);
        inside = 3.92 - abs(x);
        sun *= 0.55 - 0.15 * (y - 6.1);
        dark = 0.85 * (1.0 - cover(min(0.34 - post, 7.75 - y - 1.2 * post), uTexel));
    } else {
        ledge(y < 4.0 ? y - 3.0 : y - 5.0, y < 4.0 ? 1.0 : 1.1);
        sun = 1.0;
    }
}

// The bridge: round columns under round arches. At a pier the last column has only half the room.
void arcade(vec2 p, bool first, bool last)
{
    float x = mod(p.x + 2.0, 4.0) - 2.0, r = 0.78;
    if (first && p.x < 2.0) { x = p.x - 0.45; r = 0.45; }
    if (last && p.x > 6.0) { x = p.x - 7.55; r = 0.45; }
    float in_ = arch(vec2(2.0 - abs(mod(p.x + 2.0, 4.0) - 2.0), p.y - 1.15), 1.06);
    pale = 0.8;
    if (p.y > 7.0) {
        ledge(p.y - 7.0, 1.0);
        inside = 1.0;
        sun *= 0.7;
    } else if (p.y > 1.15) {
        // Its head and its foot are as wide as the arch stands.
        bool foot = p.y > 6.4, head = p.y < 1.65;
        round_(x, foot || head ? r * 1.2 : r);
        if (foot || head) n = normalize(n + vec3(0.0, 0.5, 0.0));
        sun *= smoothstep(0.8, 2.6, p.y);
    } else {
        n = vec3(0.0, 0.0, 1.0);
        inside = -in_;
        sun *= 0.25 + 0.5 * (1.0 - smoothstep(0.22, 0.32, -in_));
    }
}

// What carries the small bridge at its ends.
void pier(vec2 p)
{
    float x = p.x - 4.0;
    n = abs(x) < 1.45 ? vec3(0.0, 0.0, 1.0) : vec3(sign(x) * 0.72, 0.0, 0.69);
    pale = 0.7;
    inside = p.y > 7.0 ? 1.0 : p.y > 1.15 ? 2.0 - abs(x) : -arch(vec2(3.05 - abs(x), p.y - 1.15), 1.06);
    sun *= smoothstep(-0.5, 2.4, p.y);
    if (p.y > 7.0) { n = vec3(0.0, 0.0, 1.0); ledge(p.y - 7.0, 1.0); }
}

// A wall with a ledge on every floor, slits for windows, and battlements on top.
void wall(vec2 p, int b)
{
    n = vec3(0.0, 0.0, 1.0);
    inside = 1.0;
    if (b == BATTLEMENT && p.y < 1.0) {
        // One sees the sunny side of each merlon, and the floor behind them doesn't show.
        float x = mod(p.x, 4.0);
        inside = min(min(x, 2.15 - x), p.y - 0.05);
        if (x > 1.9) n = vec3(0.8, 0.0, 0.6);
        else if (p.y < 0.32) n = vec3(0.0, 0.7, 0.7);
        return;
    }
    ledge(p.y - 2.0, 0.9);
    if (b == GATE && length(vec2(p.x - 4.0, max(4.4 - p.y, 0.0))) < 3.7) {
        // A portal: an arch of stone, a dark recess, and in it a door of old oak.
        vec2 q = vec2(p.x - 4.0, p.y - 4.4);
        float in_ = arch(q, 3.55), deep = arch(q, 2.35), door = arch(q - vec2(0.0, 0.25), 1.75);
        n = normalize(vec3(q.x, -min(q.y, 0.0), 0.0) * (in_ < 0.6 ? 0.35 : -0.25) + vec3(0.0, 0.0, 1.0));
        sun = 1.0;
        pale = 0.4;
        dark = 0.94 * cover(deep, uTexel) - 0.30 * cover(door, uTexel) * (0.55 + 0.45 * smoothstep(0.05, 0.16, abs(mod(q.x, 0.6) - 0.3)));
        return;
    }
    float slit = p.x - 3.9, top = b == WALL ? 3.5 : 5.3;
    if (b != GATE) opening(vec2(slit, 0.0), min(arch(vec2(slit, p.y - top - 0.3), 0.40), top + 2.6 - p.y));
}

// Two blocks wide: a pier with a round shaft at either side, a smooth panel between them, and a low gallery at the foot of each floor.
void pylon(vec2 p, float joined)
{
    float x = abs(p.x - 8.0), side = sign(p.x - 8.0);
    n = vec3(0.0, 0.0, 1.0);
    inside = 7.95 + joined - x;
    pale = x < 4.0 ? 0.45 : 0.1;
    if (abs(x - 5.5) < 0.7) { round_((x - 5.5) * side, 0.7); inside = 1.0; pale = 0.4; }
    if (x < 4.0) sun *= side > 0.0 ? 1.0 - 0.7 * smoothstep(3.3, 3.6, x) : 1.0;
    ledge(p.y, 0.9);
    if (x < 4.0 && p.y > 6.9) {
        float post = abs(mod(p.x, 1.0) - 0.5);
        dark = 0.95 * cover(p.y - 7.0, uTexel) * (1.0 - cover(0.16 - post, uTexel));
    }
}

// Blocks in courses, each of them a little lighter or darker and not quite straight. The joints between them are fine.
vec3 stone()
{
    float course = floor(skin.y), along = skin.x * 0.5 + 0.5 * mod(course, 2.0), which = floor(along);
    vec2 in_ = vec2((along - which) * 2.0, skin.y - course), edge = min(in_, vec2(2.0, 1.0) - in_), own = vec2(hash(vec2(mod(which, 256.0), course)), hash(vec2(mod(which, 256.0) + 77.0, course)));
    float joint = 1.0 - smoothstep(0.01, 0.10, min(edge.x, edge.y)), worn = cloud(skin * vec2(1.0, 0.35), 512.0, 4 * once(), 0.6);
    n = normalize(n + vec3((own - 0.5) * 0.16, 0.0));
    float light = max(dot(n, SUN), 0.0) * sun;
    vec3 c = mix(vec3(0.330, 0.320, 0.440), vec3(0.900, 0.890, 0.930), pale) * (0.86 + 0.28 * own.x) * (0.72 + 0.56 * worn) * (1.0 - 0.34 * joint);
    return c * (vec3(0.120, 0.105, 0.235) * (0.75 + 0.45 * n.y) + vec3(1.42, 1.34, 1.22) * light);
}

vec3 leaf(float s)
{
    vec3 c = mix(vec3(0.005, 0.030, 0.003), vec3(0.060, 0.230, 0.006), clamp(s, 0.0, 1.0));
    c = mix(c, vec3(0.360, 0.560, 0.012), clamp(s - 1.0, 0.0, 1.0));
    return mix(c, vec3(1.0, 0.950, 0.080), clamp(s - 2.0, 0.0, 1.0));
}

// A clipped hedge, round as a tower. p: dots to the right of its middle and down from its top.
vec4 hedge(vec2 p)
{
    float up = max(3.85 - p.y, 0.0) / 3.85, x = p.x / 3.85, all = length(vec2(x, up));
    vec3 to = vec3(x, up, sqrt(max(1.0 - all * all, 0.0)));
    vec2 q = vec2(asin(clamp(x, -1.0, 1.0)) * 3.85, p.y) + here() - p;
    float leaves[2];
    for (int i = 0; i < 2 * once(); i++) {
        // Twigs stand out in tufts, and every tuft is made of leaves.
        vec2 o = q + vec2(0.16, -0.18) * float(i);
        leaves[i] = 0.36 * billow(vec3(o / 16.0, 0.37)) + 0.28 * billow(vec3(o.x + o.y, o.y - o.x, 6.5) / 8.0) + 0.36 * billow(vec3(o.x - o.y * 0.5, o.y + o.x * 0.5, 1.0 + 0.3 * o.y) / 4.0);
    }
    float light = max(dot(to, SUN), 0.0), s = 1.6 * light * light + 2.0 * light + (leaves[0] - leaves[1]) * 4.0 + (leaves[0] - 0.60) * 2.4;
    return vec4(leaf(s), 1.0) * cover((1.0 - all) * 3.85 + (leaves[0] - 0.68) * 0.9, uTexel);
}

void main()
{
    vec2 at = here();
    ivec2 t = ivec2(floor(at / 8.0)) - ivec2(0, 10);
    vec2 p = at - vec2(t * 8 + ivec2(0, 80));
    int b = block(t), over_ = block(t - ivec2(0, 1)), before = block(t - ivec2(1, 0)), after = block(t + ivec2(1, 0));
    vec4 c = vec4(0.0);
    if (b == HEDGE || over_ == HEDGE) {
        int top = b == HEDGE ? t.y : t.y - 1;
        for (int i = 0; i < 4 * once(); i++) if (block(ivec2(t.x, top - 1)) == HEDGE) top--;
        c = hedge(vec2(p.x - 4.0, at.y - float(top * 8 + 81)));
    }
    for (int i = 0; i < 2 * once(); i++) {
        // First the wall behind a round tower, and then what stands here.
        int its = b;
        vec2 q = p;
        if (i == 0) {
            if (b != SHAFT && b != LANTERN) continue;
            its = p.x < 4.0 ? before : after;
            q.x += p.x < 4.0 ? 8.0 : -8.0;
            if (its < BATTLEMENT) continue;
        }
        if (its <= HEDGE) continue;
        n = vec3(0.0, 0.0, 1.0);
        skin = vec2(q.x, at.y);
        inside = pale = dark = 0.0;
        float joined = flat_(p.x < 4.0 ? before : after) ? 0.2 : 0.0;
        // A tower throws its shadow on the wall to its left.
        sun = i == 1 && !stands(its) && its != SLABS && stands(after) ? 0.25 + 0.75 * smoothstep(1.9, 2.3, 8.0 - p.x) : 1.0;
        if (its <= SHAFT) tower(q, its);
        else if (its == SLABS) slabs(q);
        else if (its == TOWER) keep(q, over_, joined);
        else if (its == RAIL) { inside = q.y - 6.05; pale = 0.8; ledge(q.y - 6.0, 0.9); }
        else if (its == ARCADE) arcade(q, before == PIER, after == PIER);
        else if (its == PIER) pier(q);
        else if (its < PYLON) wall(q, its);
        else pylon(its == PYLON ? q : q + vec2(8.0, 0.0), joined);
        skin.x += at.x - q.x;
        vec3 light = mix(stone(), vec3(0.012, 0.010, 0.026), clamp(dark, 0.0, 1.0));
        float there = cover(inside, uTexel);
        c = vec4(light, 1.0) * there + c * (1.0 - there);
    }
    outColour = vec4(sqrt(min(c.rgb, 1.0)), c.a);
}
