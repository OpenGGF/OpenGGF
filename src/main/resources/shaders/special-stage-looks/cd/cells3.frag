// What each dot of stage 3's base is, for cd/built.glsl. Blue says which of a strut cell's eight by eight dots it is.
#include "cd/plate.glsl"
#include "cd/kinds.glsl"

int raw(ivec2 c) { return c.y < 0 || c.y > 127 ? 0 : number(c); }

// Two struts cross there. A dome has the same colour around its lamp.
bool crossing(ivec2 c) { return raw(c) == 42 && raw(c - ivec2(1, 0)) == 45 && raw(c + ivec2(1, 0)) % 16 == 0; }

// Where a dot lies in the cell of struts that it belongs to, or less than 0.
int strut(ivec2 c)
{
    for (int i = 0; i < 64 * once(); i++) {
        ivec2 o = ivec2(i & 7, i >> 3), at = c - o + 4;
        // A cell doesn't reach from one row of things into the other.
        if (at.y / 8 == c.y / 8 && crossing(at)) return i;
    }
    return -1;
}

void main()
{
    ivec2 c = ivec2(floor(here()));
    int n = raw(c), at = strut(c), what = n == 46 || n == 47 ? LAMP : n > 39 && n != 42 ? WALL : NONE;
    // A dome's own lamp is ours.
    if (n == 40 && (raw(c + ivec2(1, 0)) == 42 || raw(c - ivec2(1, 0)) == 42)) what = NONE;
    float light = n == 40 ? 3.0 : n > 42 ? float(45 - n) : -1.0;
    outColour = vec4(float(at < 0 ? what : LATTICE) / 255.0, (light + 1.0) / 6.0, float(max(at, 0)) / 255.0, float(n) / 255.0);
}
