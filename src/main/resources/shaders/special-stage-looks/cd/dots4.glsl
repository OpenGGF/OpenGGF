// What the colour numbers of stage 4's dots stand for. Needs cd/plate.glsl.
int raw(ivec2 c) { return number(ivec2(c.x, clamp(c.y, 0, 255))); }
bool stone(int n) { return n == 34 || n == 42 || n == 47; }
bool wet(int n) { return n == 40 || n == 41; }
bool pale(int n) { return n == 17 || n == 34 || n == 40; }
bool dark(int n) { return n == 33 || n == 43; }

// Nothing is built on the cliffs themselves, or below the observatories.
bool bare(ivec2 c) { return c.y > 80 && c.y < 128 || c.y > 225; }
