// A plate is a part of the backdrop that is painted once. Its first line lies at the bottom of the texture.
uniform sampler2D uDots;   // the disc's colour numbers, 512 to a line: the nearer plane in lines 0 to 127, the farther one below
uniform vec4 uPart;        // the first column and line that are painted, and how many of them
uniform vec2 uEnds;        // the plate's own lines. What is painted beyond them repeats them
uniform float uTexel;      // the size of a texel, in dots
in vec2 vScreen;
out vec4 outColour;

// 1. A loop that runs n * once() times stays a loop. A driver that knew the number would write it out, and that takes it long.
int once() { return vScreen.x < 2.0 ? 1 : 0; }

vec2 here()
{
    vec2 at = uPart.xy + vScreen * uPart.zw;
    return vec2(at.x, clamp(at.y, uEnds.x, uEnds.y - 0.01));
}

int number(ivec2 p) { return int(texelFetch(uDots, ivec2(p.x & 511, p.y), 0).r * 255.0 + 0.5); }
