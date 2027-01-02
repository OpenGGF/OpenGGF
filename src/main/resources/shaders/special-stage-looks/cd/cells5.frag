// What each dot of stage 5's city is: red tells the kind, green how much light falls on it, alpha its number.
#include "cd/plate.glsl"

const int NONE = 0, GAP = 1, BLUE = 2, GREEN = 3, WINDOW = 4, LAMP = 5;

int raw(ivec2 c) { return c.y > 127 ? 33 : c.y < 0 ? 0 : number(c); }

// Six steps from dark to white, for walls in blue light and in green. White and yellow are at the end of both.
float light(ivec2 c)
{
    int n = raw(c);
    return n == 34 ? 5.0 : n == 35 ? 4.0 : n >= 40 && n <= 44 ? float(n - 40) : n >= 36 && n <= 39 ? float(39 - n) : n > 44 ? 4.0 : -1.0;
}

// A bright dot is a wall in full light if there are at least two lines of three like it, and a window otherwise.
bool broad(ivec2 c, int n)
{
    for (int i = 0; i < 6 * once(); i++) {
        ivec2 o = c - ivec2(i % 3, i / 3);
        bool all = true;
        for (int k = 0; k < 6 && all; k++) all = raw(o + ivec2(k % 3, k / 3)) == n;
        if (all) return true;
    }
    return false;
}

int kind(ivec2 c, int n)
{
    if (n % 16 == 0) return NONE;
    // Outlines against the sky are the sky's.
    if (n == 33) {
        for (int k = 0; k < 9; k++) if (raw(c + ivec2(k % 3, k / 3) - 1) % 16 == 0) return NONE;
        return GAP;
    }
    if (n > 44) return LAMP;
    ivec2 x = ivec2(1, 0), y = ivec2(0, 1);
    float s = light(c), up = s - light(c - y), down = s - light(c + y), left = s - light(c - x), right = s - light(c + x);
    bool flat_ = broad(c, n), lit = n < 37 && raw(c - y) > 39 && raw(c + y) > 39;
    if (!flat_ && (min(up, down) >= 1.9 || lit || n < 36 && max(up, down) >= 1.9 && min(up, down) > -1.5) && !(n == 44 && left < 1.0 && right < 1.0)) return WINDOW;
    // Where hardly a dot is like its neighbours there's a pane to each. Two colours that take turns are only a shade between them.
    int others = 0, last = 0, far = 0;
    bool woven = true;
    for (int i = 0; i < 4; i++) {
        int m = raw(c + (i == 0 ? x : i == 1 ? -x : i == 2 ? y : -y));
        if (m == n) continue;
        woven = woven && (others == 0 || m == last);
        far += abs(s - light(c + (i == 0 ? x : i == 1 ? -x : i == 2 ? y : -y))) > 1.5 ? 1 : 0;
        last = m;
        others++;
    }
    if (others > 2 && far > 1 && !woven && s > 1.5) return WINDOW;
    if (n > 35) return n < 40 ? GREEN : BLUE;
    int green = n == 35 ? 3 : 0;
    for (int i = 4; i < 24 * once(); i++) {
        int m = raw(c + i / 4 * (i % 4 == 0 ? x : i % 4 == 1 ? -x : i % 4 == 2 ? y : -y));
        green += m >= 35 && m <= 39 ? 1 : m >= 40 && m <= 44 ? -1 : 0;
    }
    return green > 0 ? GREEN : BLUE;
}

void main()
{
    ivec2 c = ivec2(floor(here()));
    int n = raw(c);
    outColour = vec4(float(kind(c, n)) / 255.0, (light(c) + 1.0) / 6.0, 0.0, float(n) / 255.0);
}
