// What each dot of stage 7 is. The nearer plane has tanks and pipes at its foot, and the farther one rocks and bushes, with stars high above.
#include "cd/plate.glsl"
#include "cd/kinds.glsl"

int raw(ivec2 c) { return number(ivec2(c.x, min(c.y, 255))); }
bool solid(ivec2 c) { return raw(c) % 16 != 0; }

// A star stands by itself: it has dots on all four sides or on none, and nothing across.
bool star(ivec2 c)
{
    if (!solid(c) || solid(c + 1) || solid(c - 1)) return false;
    bool beside = solid(c + ivec2(1, 0));
    return solid(c - ivec2(1, 0)) == beside && solid(c + ivec2(0, 1)) == beside && solid(c - ivec2(0, 1)) == beside;
}

void main()
{
    ivec2 c = ivec2(floor(here()));
    int n = raw(c), what = NONE;
    float s = 0.0;
    outColour = vec4(0.0, 0.0, 0.0, float(n) / 255.0);
    if (n == 31) {
        what = LAMP;
    } else if (c.y > 127 && c.y < 206) {
        for (int i = 0; i < 121 * once(); i++) {
            ivec2 o = ivec2(i % 11, i / 11) - 5;
            if (c.y + o.y < 129 || !star(c + o)) continue;
            outColour = vec4(float(STAR) / 255.0, vec2(o + 8) / 16.0, float(raw(c + o)) / 255.0);
            return;
        }
    } else if (c.y > 207) {
        int rock = 0, air = 0, grown = 0;
        for (int i = 0; i < 25 * once(); i++) {
            int m = raw(c + ivec2(i % 5, i / 5) - 2);
            rock += m > 44 && m < 48 ? 1 : 0;
            air += m == 36 || m == 39 ? 1 : 0;
            grown += m > 41 && m < 45 ? 1 : 0;
        }
        // The palest rock has the colour of the haze.
        if (n > 44 && n < 48 || n == 41 && rock > air) { what = ROCK; s = n == 41 ? 4.0 : float(48 - n) * 1.5 - 1.6; }
        if (n > 41 && n < 45) { what = LEAVES; s = float(n - 42); }
        // Where light comes through a bush there are leaves too, bright ones.
        if ((n == 36 || n == 39) && grown > 11) { what = LEAVES; s = 2.0; }
        if (n == 33) { what = grown > 0 ? LEAVES : ROCK; s = -1.0; }
    } else if (c.y > 111 && c.y < 128) {
        // Steel in six steps, and brass or green enamel in five.
        if (n == 24 || n == 33) what = GAP;
        else if (n == 20 || n == 35) what = LAMP;
        else if (n == 17 || n == 29 || n == 34 || n > 20 && n < 24) { what = WALL; s = n == 17 ? 5.0 : n == 29 ? 4.0 : n == 34 ? 0.0 : float(24 - n); }
        else if (n % 16 != 0) { what = OTHER; s = n == 36 ? 4.0 : n == 41 ? 3.0 : n > 41 ? float(n - 42) : n == 30 ? 0.0 : float(29 - n); }
    }
    outColour.rg = vec2(float(what) / 255.0, (s + 1.0) / 6.0);
}
