// Stage 4's dots, looked at together with those around them, for cd/cells4.frag: how bright a wall is there, whether water falls, and
// whether it is cloud. Lines 128 to 255 are the farther plane.
#include "cd/plate.glsl"
#include "cd/dots4.glsl"

// The nearer plane's clouds are white down to the water at its foot, with a blue rim. Where they touch a cliff only the rim tells.
bool cloud(ivec2 c)
{
    if (c.y < 86 || c.y > 127) return false;
    if (wet(raw(c)) && c.y > 90 && raw(c - ivec2(0, 2)) % 16 == 0) return true;
    for (int i = 0; i < 6 * once(); i++) if (c.y + i < 117 && !pale(raw(c + ivec2(0, i)))) return false;
    return true;
}

// Water that is narrow and high falls. 1 for a dot of it.
float falls(ivec2 c)
{
    if (!wet(raw(c))) return 0.0;
    int wide = 1;
    for (int way = -1; way < 2; way += 2) for (int i = 1; i < 7 * once(); i++) {
        if (!wet(raw(c + ivec2(i * way, 0)))) break;
        wide++;
    }
    int high = 1;
    for (int way = -1; way < 2; way += 2) for (int i = 1; i < 7 * once(); i++) {
        if (!pale(raw(c + ivec2(0, i * way))) && !wet(raw(c + ivec2(0, i * way)))) break;
        high++;
    }
    return wide < 7 && high > 6 ? 1.0 : 0.0;
}

// How bright a dot of the town is, or -1. Beside white stone yellow and brown are the sunny side of a tower.
float stones(ivec2 c)
{
    if (bare(c)) return -1.0;
    int n = raw(c), left = raw(c - ivec2(1, 0)), before = raw(c - ivec2(2, 0));
    if (stone(n)) return n == 34 ? 3.0 : n == 47 ? 2.0 : 1.0;
    if (n == 39) return 0.0;
    return n > 34 && n < 38 && (stone(left) || left > 34 && left < 38 && stone(before)) ? float(38 - n) : -1.0;
}

// The same, and a wall goes on behind its windows, which are dark dots one or two high.
float wall(ivec2 c)
{
    float s = stones(c);
    if (!dark(raw(c))) return s;
    ivec2 x = ivec2(1, 0), y = ivec2(0, 1);
    bool above = dark(raw(c - y)), below = dark(raw(c + y));
    if (above && below || above && dark(raw(c - 2 * y)) || below && dark(raw(c + 2 * y))) return -1.0;
    float left = stones(c - x), right = stones(c + x);
    return min(left, right) < 0.0 ? -1.0 : (left + right) * 0.5;
}

void main()
{
    ivec2 c = ivec2(floor(here()));
    bool its = cloud(c);
    outColour = vec4((wall(c) + 1.0) / 5.0, its ? 0.0 : falls(c), float(its), 1.0);
}
