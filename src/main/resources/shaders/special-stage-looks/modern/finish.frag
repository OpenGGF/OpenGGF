#include "common/fade.glsl"
uniform sampler2D uPicture;
uniform sampler2D uBloom;
in vec2 vScreen;
out vec4 outColour;

void main()
{
    vec3 c = texture(uPicture, vScreen).rgb;
    vec3 b = texture(uBloom, vScreen).rgb;
    c = 1.0 - (1.0 - c) * (1.0 - min(b * 0.9, 1.0));
    vec2 off = vScreen - 0.5;
    c *= 1.0 - 0.16 * smoothstep(0.25, 0.85, dot(off, off) * 2.0);
    float grain = fract(52.9829189 * fract(dot(floor(gl_FragCoord.xy), vec2(0.06711056, 0.00583715)))) - 0.5;
    outColour = vec4(romFade(clamp(c + grain / 255.0, 0.0, 1.0)), 1.0);
}
