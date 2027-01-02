// The ROM's stars. They repeat both ways.
#include "common/crisp.glsl"
#include "common/fade.glsl"
uniform sampler2D uStars;
uniform vec2 uScroll;
uniform float uWidth, uAspect; // of the screen and of a dot, in lines
in vec2 vScreen;
out vec4 outColour;

void main()
{
    vec2 at = vec2((vScreen.x - 0.5) * uWidth / uAspect + 160.0 / uAspect - uScroll.x, (1.0 - vScreen.y) * 224.0 + uScroll.y);
    outColour = vec4(romFade(texture(uStars, crisp(at, fwidth(at)) / vec2(textureSize(uStars, 0))).rgb), 1.0);
}
