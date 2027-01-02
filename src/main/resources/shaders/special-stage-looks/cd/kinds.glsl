// What a dot can be. First what people have built (cd/built.glsl): a dark gap, a wall of one family or of another, a window or
// a lamp, or a part of a tower of struts. Then ground: rock, leaves, a pool, foam, a solid dot without a colour of its own, and haze.
const int NONE = 0, GAP = 1, WALL = 2, OTHER = 3, WINDOW = 4, LAMP = 5, LATTICE = 6;
const int ROCK = 7, LEAVES = 8, POOL = 9, FOAM = 10, PLAIN = 11, HAZE = 12;
// A star: blue and green are the way to its middle.
const int STAR = 13;

// A map has the kind in red, and in green how much light falls on a dot, from -1 where there's none (cd/cells3.frag and the like).
int kind(vec4 its) { return int(its.r * 255.0 + 0.5); }
float light(vec4 its) { return its.g * 6.0 - 1.0; }
