// The ground, over what is behind it.
#include "common/crisp.glsl"
#include "common/fade.glsl"
uniform sampler2D uPicture;
uniform float uSmooth; // 0 keeps its pixels square-edged at any size, 1 runs them into each other
in vec2 vScreen;
out vec4 outColour;

void main()
{
    vec2 size = vec2(textureSize(uPicture, 0)), at = vScreen * size;
    vec4 c = texture(uPicture, crisp(at, max(fwidth(at), uSmooth)) / size);
    outColour = vec4(romFade(c.rgb / max(c.a, 0.001)) * c.a, c.a);
}
