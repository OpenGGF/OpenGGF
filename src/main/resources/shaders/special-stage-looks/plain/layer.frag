// The track or the floor, over the sky.
#include "common/fade.glsl"
uniform sampler2D uPicture;
uniform float uSmooth; // 0 keeps its pixels square-edged at any size, 1 runs them into each other
in vec2 vScreen;
out vec4 outColour;

void main()
{
    vec2 size = vec2(textureSize(uPicture, 0)), at = vScreen * size - 0.5;
    vec2 blend = clamp((fract(at) - 0.5) / max(fwidth(at), uSmooth) + 0.5, 0.0, 1.0);
    vec4 c = texture(uPicture, (floor(at) + 0.5 + blend) / size);
    outColour = vec4(romFade(c.rgb / max(c.a, 0.001)) * c.a, c.a);
}
