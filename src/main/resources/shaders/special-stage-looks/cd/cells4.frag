// What each dot of stage 4 is. Blue says how much water falls there. Lines 128 to 255 are the farther plane.
#include "cd/plate.glsl"
#include "cd/kinds.glsl"
#include "cd/dots4.glsl"
uniform sampler2D uMap;    // what cd/dots4.frag found

vec4 seen(ivec2 c) { return texelFetch(uMap, ivec2(c.x & 511, clamp(c.y, 0, 255)), 0); }
// How bright a wall is there, or -1.
float wall(ivec2 c) { return floor(seen(c).r * 255.0 + 0.5) / 51.0 - 1.0; }

// A round body gets brighter towards its middle and then darker. Where it gets brighter again, the next one begins.
bool ends(ivec2 c)
{
    float s = wall(c), next = wall(c + ivec2(1, 0));
    if (next <= s) return next < 0.0;
    for (int i = 1; i < 6 * once(); i++) {
        float before = wall(c - ivec2(i, 0));
        if (before != s) return before > s;
    }
    return false;
}

// Whether there's sky beside a dot, maybe behind an outline.
bool open_(ivec2 c, int way)
{
    int n = raw(c + ivec2(way, 0));
    return n % 16 == 0 || dark(n) && raw(c + ivec2(2 * way, 0)) % 16 == 0;
}

void main()
{
    ivec2 c = ivec2(floor(here()));
    int n = raw(c), what = NONE, built = 0, grown = 0, rocky = 0, water = 0, free = 0, white = 0, near = 0;
    for (int i = 0; i < 25 * once(); i++) {
        ivec2 o = ivec2(i % 5, i / 5) - 2;
        int m = raw(c + o);
        built += m == 42 || m == 47 ? 1 : 0;
        white += m == 34 ? 1 : 0;
        near += stone(m) && max(abs(o.x), abs(o.y)) < 2 ? 1 : 0;
        grown += m > 43 && m < 47 ? 1 : 0;
        rocky += m > 34 && m < 39 ? 1 : 0;
        water += wet(m) && seen(c + o).b < 0.5 ? 1 : 0;
        free += max(abs(o.x), abs(o.y)) < 2 && m % 16 == 0 ? 1 : 0;
    }
    float s = 0.0, fall = 0.0;
    for (int i = -1; i < 2 * once(); i++) fall += seen(c + ivec2(i, 0)).g / 3.0;
    // Water comes over the edge in one piece, and tears on its way down.
    if (fall > 0.0) for (int i = 1; i < 9 * once(); i++) if (raw(c - ivec2(0, i)) == 34) { fall += 0.5 - 0.06 * float(i); break; }
    if (water == 0) built += white;
    bool town = built > grown + rocky && !bare(c), mast = open_(c, -1) && open_(c, 1);
    if (seen(c).b > 0.5) {
        // The cliffs go on below the clouds.
        for (int i = 1; i < 10 * once(); i++) {
            int m = raw(c - ivec2(0, i));
            if (pale(m)) continue;
            if (m % 16 != 0 && c.y > 100) { what = ROCK; s = 3.0; }
            break;
        }
    } else if (wet(n)) {
        what = seen(c).g > 0.0 ? PLAIN : POOL;
        // No wall is as bright as that. So the picture knows a pool by its light.
        s = what == POOL ? 5.0 : 0.0;
    } else if (n == 34 && water > 1) {
        // Where a pool runs over, and where water falls into one. Anywhere else it is a fall that something breaks.
        what = PLAIN;
        for (int i = -4; i < 5 * once(); i++) if (wet(raw(c + ivec2(0, i))) && seen(c + ivec2(0, i)).g == 0.0) what = FOAM;
        fall = 0.8;
    } else if (n == 34 && c.y > 212 && free > 2 && built - white < 1) {
        // White dots with gaps between them are a haze of cloud.
        what = HAZE;
    } else if (n == 34 && c.y > 86 && c.y < 128) {
        // Light between the rocks, or the edge of a cloud.
        bool edge = pale(raw(c - ivec2(3, 0)));
        for (int i = -3; i < 4 * once(); i += 6) edge = edge || raw(c + ivec2(i, 0)) % 16 == 0 || seen(c + ivec2(i, 0)).b > 0.5;
        what = edge ? NONE : ROCK;
        s = 4.0;
    } else if ((stone(n) || n == 39 && c.y < 48) && mast) {
        what = LATTICE;
        s = wall(c);
    } else if (stone(n) && (near < 2 || wall(c) < 0.0)) {
        what = PLAIN;
    } else if (built > 3 && wall(c) >= 0.0 && (n != 39 || town || c.y < 48 || raw(c - ivec2(1, 0)) < 38 && wall(c - ivec2(1, 0)) > 0.0)) {
        // All of a body has one light. Its shape does the rest. Two that touch take turns with their families.
        float sum = 0.0, all = 0.0;
        int bodies = 0;
        for (int i = 0; i < 16 * once(); i++) {
            ivec2 at = c - ivec2(i, 0);
            if (wall(at) < 0.0) break;
            if (i > 0 && ends(at)) bodies++;
            if (bodies > 0) continue;
            sum += wall(at);
            all += 1.0;
            if (raw(at) > 34 && raw(at) < 37) n = 36;
        }
        for (int i = 1; i < 16 * once(); i++) {
            ivec2 at = c + ivec2(i, 0);
            if (ends(at - ivec2(1, 0))) break;
            sum += wall(at);
            all += 1.0;
            if (raw(at) > 34 && raw(at) < 37) n = 36;
        }
        s = sum / all;
        what = bodies % 2 == 0 ? WALL : OTHER;
    } else if (n > 34 && n < 39) {
        what = ROCK;
        s = float(39 - n);
    } else if (n > 43 && n < 47) {
        what = LEAVES;
        s = float(n - 44);
    } else if (n == 33 || n == 43 || n == 39) {
        int wide = 1;
        for (int way = -1; way < 2; way += 2) for (int i = 1; i < 5 * once(); i++) {
            if (raw(c + ivec2(i * way, 0)) != n) break;
            wide++;
        }
        s = n == 39 ? 0.0 : -1.0;
        // The dark line around things is the sky's. A long one in the town is a ledge of slate.
        if (town) {
            what = wide > 3 ? WALL : free > 0 ? NONE : GAP;
            if (what == WALL) { s = 2.0; n = 33; }
        } else if (grown > 2 && n != 39) what = LEAVES;
        else what = free > 0 ? PLAIN : ROCK;
    }
    outColour = vec4(float(what) / 255.0, (s + 1.0) / 6.0, fall, float(n) / 255.0);
}
