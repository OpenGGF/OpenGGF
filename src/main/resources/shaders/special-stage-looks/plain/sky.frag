#include "common/fade.glsl"
uniform sampler2D uSky;      // palette entries, 256 x 256
uniform sampler2D uColours;  // 64 colours
uniform vec2 uScroll;
uniform float uWidth;
in vec2 vScreen;
out vec4 outColour;

void main()
{
    vec2 at = vec2((vScreen.x - 0.5) * uWidth / 1.25 + 128.0 - uScroll.x, (1.0 - vScreen.y) * 224.0 + uScroll.y);
    int entry = int(texelFetch(uSky, ivec2(mod(floor(at), 256.0)), 0).r * 255.0 + 0.5);
    outColour = vec4(romFade(texelFetch(uColours, ivec2(entry, 0), 0).rgb), 1.0);
}
