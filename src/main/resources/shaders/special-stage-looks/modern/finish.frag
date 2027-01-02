#include "common/fade.glsl"
uniform sampler2D uPicture;
uniform sampler2D uBloom;
in vec2 vScreen;
out mediump vec4 outColour;

void main()
{
    // Every pixel is a little off, each by its own amount, so that no soft slope has steps.
    float grain = fract(52.9829189 * fract(dot(gl_FragCoord.xy, vec2(0.06711056, 0.00583715)))) - 0.5;
    precision mediump float;
    vec3 c = texture(uPicture, vScreen).rgb;
    c += (1.0 - c) * min(texture(uBloom, vScreen).rgb * 0.9, 1.0);
    vec2 off = vScreen - 0.5;
    c *= 1.0 - 0.16 * smoothstep(0.25, 0.85, dot(off, off) * 2.0);
    outColour = vec4(romFade(clamp(c + grain / 255.0, 0.0, 1.0)), 1.0);
}
