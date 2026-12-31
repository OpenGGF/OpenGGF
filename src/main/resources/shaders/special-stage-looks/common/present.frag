#include "common/fade.glsl"
uniform sampler2D uPicture;
in vec2 vScreen;
out vec4 outColour;

void main()
{
    outColour = vec4(romFade(texture(uPicture, vScreen).rgb), 1.0);
}
